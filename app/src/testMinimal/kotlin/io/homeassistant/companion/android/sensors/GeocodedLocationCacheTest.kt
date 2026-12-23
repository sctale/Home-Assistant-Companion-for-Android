package io.homeassistant.companion.android.sensors

import android.location.Address
import java.util.Locale
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Covers the "same place, already geocoded" cache.
 *
 * `updateGeocodedLocation` runs after every sensor sweep (screen on/off, charging, Wi-Fi changes, the
 * 15-minute worker) and each round used to call `Geocoder.getFromLocation` again even though the
 * phone had not moved - a system-service IPC (network-backed on some devices) for an identical answer.
 */
class GeocodedLocationCacheTest {

    @AfterEach
    fun tearDown() {
        GeocodedLocationCache.reset()
    }

    @Test
    fun `Given the same coordinates when checking reuse then it is reusable`() {
        assertTrue(
            GeocodedLocationCache.isReusable(31.2304, 121.4737, NOW, 31.2304, 121.4737, NOW + 1_000L),
        )
    }

    @Test
    fun `Given coordinates a few metres away when checking reuse then it is still the same place`() {
        // ~11 m north
        assertTrue(
            GeocodedLocationCache.isReusable(31.2304, 121.4737, NOW, 31.2305, 121.4737, NOW),
        )
    }

    @Test
    fun `Given coordinates moved beyond the threshold when checking reuse then it is not reusable`() {
        // ~111 m north - a different street block
        assertFalse(
            GeocodedLocationCache.isReusable(31.2304, 121.4737, NOW, 31.2314, 121.4737, NOW),
        )
    }

    @Test
    fun `Given the cached entry is older than the max age when checking reuse then it is not reusable`() {
        assertFalse(
            GeocodedLocationCache.isReusable(
                31.2304,
                121.4737,
                NOW,
                31.2304,
                121.4737,
                NOW + GeocodedLocationCache.MAX_AGE_MS + 1,
            ),
        )
        assertTrue(
            GeocodedLocationCache.isReusable(
                31.2304,
                121.4737,
                NOW,
                31.2304,
                121.4737,
                NOW + GeocodedLocationCache.MAX_AGE_MS,
            ),
        )
    }

    @Test
    fun `Given non-finite coordinates when checking reuse then it is not reusable`() {
        assertFalse(GeocodedLocationCache.isReusable(Double.NaN, 121.4737, NOW, 31.2304, 121.4737, NOW))
        assertFalse(GeocodedLocationCache.isReusable(31.2304, 121.4737, NOW, Double.NaN, 121.4737, NOW))
    }

    @Test
    fun `Given a stored address when asked for the same place then it is returned`() {
        val address = Address(Locale.US)
        GeocodedLocationCache.put(31.2304, 121.4737, NOW, address)

        assertNotNull(GeocodedLocationCache.cachedAddress(31.2304, 121.4737, NOW + 1_000L))
        assertNull(
            GeocodedLocationCache.cachedAddress(31.2400, 121.4737, NOW + 1_000L),
            "a different place must go back to the geocoder",
        )
        assertNull(
            GeocodedLocationCache.cachedAddress(31.2304, 121.4737, NOW + GeocodedLocationCache.MAX_AGE_MS + 1),
            "an expired cache entry must go back to the geocoder",
        )
    }

    @Test
    fun `Given nothing stored yet when asked for a cached address then there is none`() {
        assertNull(GeocodedLocationCache.cachedAddress(31.2304, 121.4737, NOW))
    }

    @Test
    fun `Given two coordinates one degree of latitude apart when measuring distance then it is about 111 km`() {
        val d = GeocodedLocationCache.distanceMeters(0.0, 0.0, 1.0, 0.0)
        assertEquals(111_195.0, d, 100.0)
        assertEquals(0.0, GeocodedLocationCache.distanceMeters(31.2304, 121.4737, 31.2304, 121.4737), 1e-6)
    }

    private companion object {
        const val NOW = 1_700_000_000_000L
    }
}
