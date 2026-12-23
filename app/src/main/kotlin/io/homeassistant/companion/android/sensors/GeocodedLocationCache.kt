package io.homeassistant.companion.android.sensors

import android.location.Address
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 上一次成功地理编码（坐标 → 地址）的结果，进程级保存。
 *
 * [GeocodeSensorManager.updateGeocodedLocation] 挂在每一次传感器扫描后面（亮/灭屏、充电、Wi-Fi 变化、
 * 15 分钟周期……），而 `Geocoder.getFromLocation` 是一次系统服务 IPC（有的机型背后还会联网）。
 * 静止不动时每轮扫描拿到的坐标一模一样，原来每轮都要重新查一次——这里记住最近一次成功的结果：
 * 只要离上次的位置不到 [SAME_PLACE_METERS] 且还没过期（[MAX_AGE_MS]），就直接复用，不再调 Geocoder。
 *
 * 存进程级对象而不是 receiver 字段：manifest 注册的 receiver 每条广播都是新实例（原因见
 * `LocationRuntimeState` 的注释）。进程重启后缓存为空，最多就是再查一次，无副作用。
 */
internal object GeocodedLocationCache {

    /** 与上次成功查询的位置相差不超过这个距离（米）就算"还是同一个地方"。 */
    const val SAME_PLACE_METERS = 50.0

    /** 超过这个时长就重新查一次，不把旧地址一直用下去。 */
    const val MAX_AGE_MS = 6 * 60 * 60 * 1000L

    private const val EARTH_RADIUS_METERS = 6371000.0

    private class Entry(val latitude: Double, val longitude: Double, val epochMillis: Long, val address: Address)

    @Volatile
    private var last: Entry? = null

    fun cachedAddress(latitude: Double, longitude: Double, nowMillis: Long): Address? {
        val entry = last ?: return null
        if (!isReusable(entry.latitude, entry.longitude, entry.epochMillis, latitude, longitude, nowMillis)) {
            return null
        }
        return entry.address
    }

    fun put(latitude: Double, longitude: Double, nowMillis: Long, address: Address) {
        last = Entry(latitude, longitude, nowMillis, address)
    }

    /** Test seam. */
    fun reset() {
        last = null
    }

    fun isReusable(
        lastLatitude: Double,
        lastLongitude: Double,
        lastEpochMillis: Long,
        latitude: Double,
        longitude: Double,
        nowMillis: Long,
    ): Boolean {
        if (nowMillis - lastEpochMillis > MAX_AGE_MS) return false
        if (lastLatitude.isNaN() || lastLongitude.isNaN() || latitude.isNaN() || longitude.isNaN()) return false
        return distanceMeters(lastLatitude, lastLongitude, latitude, longitude) <= SAME_PLACE_METERS
    }

    /**
     * 球面距离（米，haversine）。不用 `Location.distanceTo` 是为了让它能在 JVM 单测里直接跑——
     * `isReturnDefaultValues = true` 下框架方法只会返回 0。
     */
    fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * EARTH_RADIUS_METERS * asin(min(1.0, sqrt(a)))
    }
}
