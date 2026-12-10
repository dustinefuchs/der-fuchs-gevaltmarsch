package com.example.derfuchsgevaltmarsch.core.calculations

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

data class SpherePoint3D(
    val x: Float,
    val y: Float,
    val z: Float,
)

/**
 * Shared recognizable real-world continent coastlines (longitudeDeg, latitudeDeg) and
 * 3D orthographic spherical projection utilities used by both the Phone and Wear
 * Fox-chasing-Satellite GPS lock animations.
 */
object EarthGlobeProjection {

    val northAmerica: List<Pair<Float, Float>> = listOf(
        -165f to 66f, -155f to 70f, -135f to 69f, -110f to 68f, -94f to 63f,
        -82f to 63f, -79f to 52f, -64f to 59f, -55f to 52f, -66f to 44f,
        -75f to 36f, -81f to 25f, -84f to 30f, -90f to 29f, -97f to 26f,
        -96f to 19f, -87f to 21f, -83f to 10f, -78f to 8f, -85f to 11f,
        -93f to 15f, -105f to 20f, -112f to 28f, -117f to 33f, -124f to 42f,
        -125f to 49f, -136f to 58f, -152f to 60f, -162f to 56f, -166f to 60f,
    )

    val greenland: List<Pair<Float, Float>> = listOf(
        -52f to 60f, -42f to 60f, -22f to 70f, -18f to 81f, -38f to 83f,
        -60f to 80f, -68f to 76f, -54f to 68f,
    )

    val southAmerica: List<Pair<Float, Float>> = listOf(
        -78f to 9f, -71f to 11f, -61f to 10f, -50f to 1f, -35f to -6f,
        -38f to -14f, -41f to -23f, -52f to -33f, -62f to -40f, -68f to -54f,
        -73f to -52f, -72f to -37f, -71f to -18f, -81f to -5f, -79f to 2f,
    )

    val europe: List<Pair<Float, Float>> = listOf(
        -9f to 37f, -9f to 43f, -2f to 43f, -4f to 48f, 2f to 51f,
        8f to 55f, 11f to 58f, 5f to 61f, 15f to 69f, 30f to 70f,
        42f to 67f, 60f to 68f, 56f to 52f, 44f to 46f, 38f to 45f,
        29f to 41f, 23f to 37f, 18f to 40f, 12f to 44f, 16f to 38f,
        12f to 41f, 5f to 43f, 0f to 39f, -5f to 36f,
    )

    val britishIsles: List<Pair<Float, Float>> = listOf(
        -6f to 50f, 1f to 51f, -2f to 58f, -6f to 58f,
    )

    val africa: List<Pair<Float, Float>> = listOf(
        -17f to 15f, -13f to 28f, -6f to 36f, 10f to 37f, 12f to 33f,
        25f to 32f, 32f to 31f, 39f to 21f, 43f to 12f, 51f to 11f,
        41f to -2f, 40f to -15f, 33f to -26f, 20f to -35f, 15f to -26f,
        12f to -15f, 9f to -1f, 9f to 4f, 2f to 6f, -8f to 5f, -15f to 11f,
    )

    val madagascar: List<Pair<Float, Float>> = listOf(
        49f to -12f, 50f to -18f, 47f to -25f, 44f to -25f, 44f to -18f,
    )

    val asia: List<Pair<Float, Float>> = listOf(
        35f to 36f, 42f to 42f, 52f to 46f, 60f to 68f, 88f to 73f,
        125f to 72f, 162f to 68f, 174f to 64f, 160f to 56f, 142f to 54f,
        135f to 44f, 126f to 36f, 121f to 31f, 114f to 22f, 107f to 16f,
        104f to 2f, 98f to 15f, 90f to 22f, 80f to 13f, 77f to 8f,
        72f to 21f, 66f to 25f, 56f to 26f, 59f to 22f, 52f to 16f,
        44f to 13f, 35f to 29f,
    )

    val japan: List<Pair<Float, Float>> = listOf(
        131f to 32f, 136f to 34f, 141f to 36f, 144f to 43f, 140f to 42f, 134f to 35f,
    )

    val australia: List<Pair<Float, Float>> = listOf(
        114f to -22f, 129f to -14f, 136f to -12f, 142f to -11f, 153f to -26f,
        150f to -37f, 140f to -38f, 130f to -32f, 115f to -34f, 113f to -26f,
    )

    val landPolygons: List<List<Pair<Float, Float>>> = listOf(
        northAmerica,
        southAmerica,
        europe,
        britishIsles,
        africa,
        madagascar,
        asia,
        japan,
        australia,
    )

    val iceCapPolygons: List<List<Pair<Float, Float>>> = listOf(
        greenland,
    )

    /**
     * Projects a geographic (lonDeg, latDeg) onto the unit sphere centered at [centerLonDeg]
     * with camera latitude tilt [viewLatDeg]. Front hemisphere has `z >= 0f`.
     */
    fun projectLonLat(
        lonDeg: Float,
        latDeg: Float,
        centerLonDeg: Float,
        viewLatDeg: Float = 18f,
    ): SpherePoint3D {
        val dLon = (lonDeg - centerLonDeg) * (PI / 180.0)
        val lat = latDeg * (PI / 180.0)
        val tilt = viewLatDeg * (PI / 180.0)

        val cosLat = cos(lat)
        val x0 = (cosLat * sin(dLon)).toFloat()
        val y0 = sin(lat).toFloat()
        val z0 = (cosLat * cos(dLon)).toFloat()

        val cosT = cos(tilt).toFloat()
        val sinT = sin(tilt).toFloat()
        val y = y0 * cosT - z0 * sinT
        val z = y0 * sinT + z0 * cosT
        return SpherePoint3D(x = x0, y = y, z = z)
    }

    /**
     * Clips a 3D spherical polygon to the visible front hemisphere (`z >= 0`),
     * projecting limb intersections onto the unit circle (`x^2 + y^2 = 1`).
     */
    fun clipPolygonToFrontHemisphere(points: List<SpherePoint3D>): List<SpherePoint3D> {
        if (points.size < 3) return emptyList()
        val out = ArrayList<SpherePoint3D>(points.size + 8)
        for (i in points.indices) {
            val a = points[i]
            val b = points[(i + 1) % points.size]
            val aIn = a.z >= 0f
            val bIn = b.z >= 0f
            when {
                aIn && bIn -> out.add(b)
                aIn && !bIn -> {
                    val t = a.z / (a.z - b.z)
                    val ix = a.x + t * (b.x - a.x)
                    val iy = a.y + t * (b.y - a.y)
                    val len = hypot(ix.toDouble(), iy.toDouble()).toFloat().coerceAtLeast(1e-4f)
                    out.add(SpherePoint3D(ix / len, iy / len, 0f))
                }
                !aIn && bIn -> {
                    val t = a.z / (a.z - b.z)
                    val ix = a.x + t * (b.x - a.x)
                    val iy = a.y + t * (b.y - a.y)
                    val len = hypot(ix.toDouble(), iy.toDouble()).toFloat().coerceAtLeast(1e-4f)
                    out.add(SpherePoint3D(ix / len, iy / len, 0f))
                    out.add(b)
                }
            }
        }
        return out
    }
}
