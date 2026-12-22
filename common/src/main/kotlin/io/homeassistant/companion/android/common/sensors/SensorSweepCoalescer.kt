package io.homeassistant.companion.android.common.sensors

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import timber.log.Timber

/**
 * Collapses a burst of sensor sweeps into "the one in flight + at most one trailing run".
 *
 * Why this exists: one full sweep touches every `SensorManager`, reads every sensor row and posts to every
 * server, so it takes noticeably longer than the interval between two system broadcasts. A charger being
 * plugged in, a power-save flip and a Wi-Fi state change can land within the same second and each request
 * a sweep of its own - N concurrent sweeps doing the same collection, with only the last one's result
 * actually differing.
 *
 * Coalescing keeps every guarantee that matters for detection: any request that arrives while a sweep is
 * running is remembered and served by a trailing run, and that run re-reads the live values, so no state
 * change is dropped or served from stale data. Sequential requests still each get their own sweep - the
 * only thing removed is *redundant work performed concurrently*, exactly like the dedupe gate does for
 * identical location reports.
 */
internal object SensorSweepCoalescer {

    private val lock = Any()
    private var running = false
    private var pendingWhileRunning = false

    /**
     * Hard ceiling for one sweep. A manager that never resumes (a location callback the platform simply
     * does not deliver, for example) must not be able to hold the coalescer open forever: without this the
     * first hung sweep would silently turn every later broadcast into a no-op - a functional regression
     * dressed up as a power saving.
     */
    internal val SWEEP_TIMEOUT: Duration = 60.seconds

    /** Number of sweeps actually executed. Exposed for tests and for the debug log. */
    @Volatile
    var executed = 0
        private set

    /**
     * Runs [sweep], or returns immediately if an identical sweep is already in flight (in which case this
     * caller is covered by the guaranteed trailing run).
     */
    suspend fun run(sweep: suspend () -> Unit) {
        val startNow = synchronized(lock) {
            if (running) {
                pendingWhileRunning = true
                Timber.v("Sweep already running, trailing run scheduled")
                false
            } else {
                running = true
                true
            }
        }
        if (!startNow) return

        try {
            while (true) {
                executed++
                val completedNormally = try {
                    withTimeout(SWEEP_TIMEOUT) { sweep() }
                    true
                } catch (e: TimeoutCancellationException) {
                    Timber.e("Sensor sweep exceeded ${SWEEP_TIMEOUT} and was abandoned; later sweeps continue")
                    false
                }
                val runAgain = synchronized(lock) {
                    val again = pendingWhileRunning
                    pendingWhileRunning = false
                    if (!again) running = false
                    again
                }
                if (!completedNormally) {
                    // 超时被放弃的一轮：不管有没有挂起的补跑，都必须把状态放掉。只在"没有挂起补跑"时
                    // 复位 running 的写法，在挂起请求为真时会带着 running=true 返回——之后每条广播
                    // 都变成 `pending=true; return` 的空操作，而且再没有任何路径能复位它（正好是
                    // v0.1.7 想堵的那条"卡死"的另一个入口，而且更容易触发：挂起的 60 秒里几乎一定
                    // 有别的广播到达）。
                    resetState()
                    return
                }
                if (!runAgain) return
                Timber.d("Catching up one sweep requested while the previous one was running")
            }
        } catch (e: CancellationException) {
            resetState()
            throw e
        } catch (e: Exception) {
            resetState()
            throw e
        }
    }

    /**
     * A sweep that dies with an unexpected error must not wedge the coalescer: without this, `running`
     * would stay true forever and every later broadcast would silently do nothing.
     */
    private fun resetState() {
        synchronized(lock) {
            running = false
            pendingWhileRunning = false
        }
    }

    /** Test seam. */
    fun resetForTests() {
        resetState()
        executed = 0
    }
}
