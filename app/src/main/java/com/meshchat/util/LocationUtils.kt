package com.meshchat.util

import kotlin.math.*

/**
 * Pure offline mathematical algorithms for GPS location.
 */
object LocationUtils {
    private const val EARTH_RADIUS_M = 6371000.0 // Earth's mean radius in meters

    /**
     * Calculates the great-circle distance between two points on a sphere
     * given their longitudes and latitudes.
     */
    fun calculateHaversineDistance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
                sin(dLon / 2).pow(2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return EARTH_RADIUS_M * c
    }

    /**
     * Calculates initial bearing (forward azimuth) from point 1 to point 2
     * Returns absolute bearing in degrees 0-360.
     */
    fun calculateBearing(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val phi1 = Math.toRadians(lat1)
        val phi2 = Math.toRadians(lat2)
        val dL = Math.toRadians(lon2 - lon1)

        val x = cos(phi1) * sin(phi2) - sin(phi1) * cos(phi2) * cos(dL)
        val y = sin(dL) * cos(phi2)
        
        var bearing = Math.toDegrees(atan2(y, x))
        if (bearing < 0) {
            bearing += 360
        }
        return bearing
    }

    /**
     * Converts a 0-360 degree bearing into a 16-point compass rose direction.
     */
    fun getCompassDirection(bearing: Double): String {
        val directions = arrayOf("N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE", 
                                 "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW")
        val index = ((bearing + 11.25) / 22.5).toInt() % 16
        return directions[index]
    }

    /**
     * Calculates a simple pseudo grid position like N3-E5 based off GPS bounds.
     * Uses 0.01 degree increments (approx 1.1km boxes).
     */
    fun getGridPosition(lat: Double, lon: Double): String {
        // Normalize against negative boundaries
        val latC = (lat + 90.0) % 90.0
        val lonC = (lon + 180.0) % 180.0
        
        // Extract 2-digit grid identifiers for localized routing
        val gridLat = (latC * 100).toInt() % 100
        val gridLon = (lonC * 100).toInt() % 100
        
        return "N$gridLat-E$gridLon"
    }

    /**
     * Helper to wrap all details into a clean readable string exactly as requested.
     */
    fun formatLocationString(
        peerName: String,
        myLat: Double, myLon: Double,
        peerLat: Double, peerLon: Double
    ): String {
        val distMeters = calculateHaversineDistance(myLat, myLon, peerLat, peerLon)
        val bearing = calculateBearing(myLat, myLon, peerLat, peerLon)
        val compass = getCompassDirection(bearing)
        val grid = getGridPosition(peerLat, peerLon)
        
        val distStr = if (distMeters >= 1000) {
            String.format("%.1fkm", distMeters / 1000.0)
        } else {
            "${distMeters.toInt()}m"
        }
        
        val rangeStatus = if (distMeters <= 5000) "In Range" else "Out of Mesh Range"
        
        // Example output: 🧭 person name A: 450m | 32° NNE | Grid N3-E5
        return "🧭 $peerName: $distStr | ${bearing.toInt()}° $compass | Grid $grid\n($rangeStatus)"
    }
}
