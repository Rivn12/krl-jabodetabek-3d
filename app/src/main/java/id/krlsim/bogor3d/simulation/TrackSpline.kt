package id.krlsim.bogor3d.simulation

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sqrt

data class TrackPose(
    val distanceMeters: Float,
    val x: Float,
    val y: Float,
    val z: Float,
    val fwdX: Float,
    val fwdY: Float,
    val fwdZ: Float,
    val rightX: Float,
    val rightZ: Float,
    val grade: Float,
    val headingRad: Float,
    val curvature: Float
)

data class MinimapPoint(val x: Float, val z: Float, val distanceMeters: Float)

/**
 * True 3D Arc-Length Parameterized Catmull-Rom Spline for the KAI Commuter Red Line
 * (B01 Jakarta Kota -> B26 Bogor) built directly from verified GPS coordinates.
 *
 * Guarantees exact 1:1 world-meter scaling everywhere along the route:
 *   ||sample(s + L) - sample(s)|| == L (within curvature chord tolerance)
 * so articulated 8-car KRL consists NEVER separate or overlap on any segment!
 *
 * Coordinate convention (true North-Up map alignment):
 *   +X = East (Timur), -X = West (Barat)
 *   +Z = South (Selatan), -Z = North (Utara)
 *   +Y = Elevation (meters)
 */
object TrackSpline {

    private const val STEP_METERS = 10f
    private const val MIN_S = -260f

    private const val ORIGIN_LAT = -6.13761
    private const val ORIGIN_LON = 106.81319
    private const val METERS_PER_DEG_LAT = 110_574.0
    private val METERS_PER_DEG_LON = 111_320.0 * cos(ORIGIN_LAT * PI / 180.0)

    private data class GpsWaypoint(
        val code: String?, // non-null for stations / landmarks
        val lat: Double,
        val lon: Double,
        val elev: Float
    )

    // Ordered GPS waypoints from B01 Jakarta Kota -> B26 Bogor including real map curve anchors
    private val gpsWaypoints: List<GpsWaypoint> = listOf(
        // Straight terminal approach inside Jakarta Kota (0m = 'S' marker near eastern throat of platform)
        GpsWaypoint("B01", -6.13761, 106.81319, 4f),
        // Jakarta Kota eastern switch throat curving ENE before turning SSE up viaduct ramp
        GpsWaypoint(null, -6.13708, 106.81800, 6.2f),
        GpsWaypoint("B02", -6.14129, 106.82313, 13f),   // Jayakarta
        GpsWaypoint("B03", -6.14968, 106.82703, 14f),   // Mangga Besar
        GpsWaypoint("B04", -6.16067, 106.82764, 15f),   // Sawah Besar
        GpsWaypoint("B05", -6.16663, 106.83045, 15f),   // Juanda
        GpsWaypoint("GMR", -6.17657, 106.83059, 16f),   // Gambir (non-stop)
        GpsWaypoint("B07", -6.18574, 106.83115, 17f),   // Gondangdia
        GpsWaypoint("B08", -6.19850, 106.84130, 20f),   // Cikini
        GpsWaypoint("B09", -6.20990, 106.85022, 24f),   // Manggarai L2
        // Ramp descent south of Manggarai L2 toward Tebet ground level
        GpsWaypoint(null, -6.21680, 106.85320, 18f),
        GpsWaypoint("B10", -6.22611, 106.85611, 17f),   // Tebet
        GpsWaypoint("B11", -6.24240, 106.85880, 20f),   // Cawang
        GpsWaypoint("B12", -6.25361, 106.85306, 26f),   // Duren Kalibata
        GpsWaypoint("B13", -6.26306, 106.85160, 29f),   // Pasar Minggu Baru
        GpsWaypoint("B14", -6.28421, 106.84457, 36f),   // Pasar Minggu
        GpsWaypoint("B15", -6.30791, 106.83882, 44f),   // Tanjung Barat
        // Lenteng Agung subtle S-curve anchor
        GpsWaypoint(null, -6.31820, 106.83590, 51f),
        GpsWaypoint("B16", -6.32667, 106.83222, 57f),   // Lenteng Agung
        GpsWaypoint("B17", -6.33583, 106.83417, 57f),   // Univ. Pancasila
        GpsWaypoint("B18", -6.36075, 106.83174, 69f),   // Univ. Indonesia
        GpsWaypoint("B19", -6.36906, 106.83208, 74f),   // Pondok Cina
        GpsWaypoint("B20", -6.39104, 106.82168, 93f),   // Depok Baru
        GpsWaypoint("B21", -6.40481, 106.81704, 93f),   // Depok
        // Dipo KRL Depok straight corridor south of Stasiun Depok
        GpsWaypoint(null, -6.41650, 106.81340, 101f),
        GpsWaypoint("B22", -6.44882, 106.80245, 120f),  // Citayam
        GpsWaypoint("B23", -6.49320, 106.79506, 140f),  // Bojonggede
        GpsWaypoint("B24", -6.53058, 106.80061, 171f),  // Cilebut
        // Gentle climb sweep between Cilebut & Bogor
        GpsWaypoint(null, -6.56400, 106.79800, 209f),
        GpsWaypoint("B26", -6.59558, 106.79043, 246f)   // Bogor
    )

    private val stationDistances = HashMap<String, Float>()
    val totalLengthMeters: Float
    private val maxS: Float
    private val sampleCount: Int

    private val xs: FloatArray
    private val ys: FloatArray
    private val zs: FloatArray
    private val fwdXs: FloatArray
    private val fwdYs: FloatArray
    private val fwdZs: FloatArray
    private val rightXs: FloatArray
    private val rightZs: FloatArray
    private val headings: FloatArray
    private val grades: FloatArray
    private val curvatures: FloatArray

    init {
        // 1. Project GPS waypoints to North-Up metric world space
        val ptsX = FloatArray(gpsWaypoints.size)
        val ptsY = FloatArray(gpsWaypoints.size)
        val ptsZ = FloatArray(gpsWaypoints.size)
        for (i in gpsWaypoints.indices) {
            val wp = gpsWaypoints[i]
            ptsX[i] = ((wp.lon - ORIGIN_LON) * METERS_PER_DEG_LON).toFloat()
            ptsY[i] = wp.elev
            ptsZ[i] = ((ORIGIN_LAT - wp.lat) * METERS_PER_DEG_LAT).toFloat()
        }

        // 2. Build dense Catmull-Rom polyline and accumulate exact 3D Euclidean arc-length
        val subSteps = 60
        val segCount = gpsWaypoints.size - 1
        val denseCount = segCount * subSteps + 1
        val denseX = FloatArray(denseCount)
        val denseY = FloatArray(denseCount)
        val denseZ = FloatArray(denseCount)
        val denseArc = FloatArray(denseCount)

        var cursor = 0
        var cumArc = 0f
        for (seg in 0 until segCount) {
            val i0 = (seg - 1).coerceAtLeast(0)
            val i1 = seg
            val i2 = seg + 1
            val i3 = (seg + 2).coerceAtMost(gpsWaypoints.lastIndex)

            val stepsThisSeg = if (seg == segCount - 1) subSteps + 1 else subSteps
            for (k in 0 until stepsThisSeg) {
                val t = k.toFloat() / subSteps
                val x = catmullRom(ptsX[i0], ptsX[i1], ptsX[i2], ptsX[i3], t)
                val z = catmullRom(ptsZ[i0], ptsZ[i1], ptsZ[i2], ptsZ[i3], t)
                val rawY = catmullRom(ptsY[i0], ptsY[i1], ptsY[i2], ptsY[i3], t)
                val y = rawY.coerceIn(minOf(ptsY[i1], ptsY[i2]), maxOf(ptsY[i1], ptsY[i2]))

                if (cursor > 0) {
                    val dx = x - denseX[cursor - 1]
                    val dy = y - denseY[cursor - 1]
                    val dz = z - denseZ[cursor - 1]
                    cumArc += sqrt(dx * dx + dy * dy + dz * dz)
                }
                denseX[cursor] = x
                denseY[cursor] = y
                denseZ[cursor] = z
                denseArc[cursor] = cumArc

                if (k == 0) {
                    gpsWaypoints[seg].code?.let { stationDistances[it] = cumArc }
                }
                if (seg == segCount - 1 && k == subSteps) {
                    gpsWaypoints.last().code?.let { stationDistances[it] = cumArc }
                }
                cursor++
            }
        }

        totalLengthMeters = cumArc
        maxS = totalLengthMeters + 260f
        sampleCount = ((maxS - MIN_S) / STEP_METERS).toInt() + 1

        xs = FloatArray(sampleCount)
        ys = FloatArray(sampleCount)
        zs = FloatArray(sampleCount)
        fwdXs = FloatArray(sampleCount)
        fwdYs = FloatArray(sampleCount)
        fwdZs = FloatArray(sampleCount)
        rightXs = FloatArray(sampleCount)
        rightZs = FloatArray(sampleCount)
        headings = FloatArray(sampleCount)
        grades = FloatArray(sampleCount)
        curvatures = FloatArray(sampleCount)

        // Start & end unit tangents for straight terminal bays (Jakarta Kota s < 0, Bogor s > totalLength)
        val startDx = denseX[3] - denseX[0]
        val startDz = denseZ[3] - denseZ[0]
        val startLen = sqrt(startDx * startDx + startDz * startDz).coerceAtLeast(1e-4f)
        val startTx = startDx / startLen
        val startTz = startDz / startLen

        val lastIdx = denseCount - 1
        val endDx = denseX[lastIdx] - denseX[lastIdx - 3]
        val endDz = denseZ[lastIdx] - denseZ[lastIdx - 3]
        val endLen = sqrt(endDx * endDx + endDz * endDz).coerceAtLeast(1e-4f)
        val endTx = endDx / endLen
        val endTz = endDz / endLen

        // 3. Uniformly resample at EXACT STEP_METERS = 10.0m arc-length intervals!
        var densePtr = 0
        for (i in 0 until sampleCount) {
            val s = MIN_S + i * STEP_METERS
            when {
                s <= 0f -> {
                    // Perfectly straight level terminal tracks inside Stasiun Jakarta Kota!
                    xs[i] = denseX[0] + startTx * s
                    ys[i] = denseY[0]
                    zs[i] = denseZ[0] + startTz * s
                }
                s >= totalLengthMeters -> {
                    val over = s - totalLengthMeters
                    xs[i] = denseX[lastIdx] + endTx * over
                    ys[i] = denseY[lastIdx]
                    zs[i] = denseZ[lastIdx] + endTz * over
                }
                else -> {
                    while (densePtr < lastIdx - 1 && denseArc[densePtr + 1] < s) {
                        densePtr++
                    }
                    val a0 = denseArc[densePtr]
                    val a1 = denseArc[densePtr + 1]
                    val frac = if (a1 > a0) ((s - a0) / (a1 - a0)).coerceIn(0f, 1f) else 0f
                    xs[i] = denseX[densePtr] + (denseX[densePtr + 1] - denseX[densePtr]) * frac
                    ys[i] = denseY[densePtr] + (denseY[densePtr + 1] - denseY[densePtr]) * frac
                    zs[i] = denseZ[densePtr] + (denseZ[densePtr + 1] - denseZ[densePtr]) * frac
                }
            }
        }

        // 4. Compute exact orthonormal frame vectors, grade, heading, and curvature
        for (i in 0 until sampleCount) {
            val prev = (i - 1).coerceAtLeast(0)
            val next = (i + 1).coerceAtMost(sampleCount - 1)
            val dx = xs[next] - xs[prev]
            val dy = ys[next] - ys[prev]
            val dz = zs[next] - zs[prev]
            val horizLen = sqrt(dx * dx + dz * dz).coerceAtLeast(1e-4f)
            val len3 = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(1e-4f)

            fwdXs[i] = dx / len3
            fwdYs[i] = dy / len3
            fwdZs[i] = dz / len3

            val hfx = dx / horizLen
            val hfz = dz / horizLen
            // Right vector in XZ plane (fwd x up): (-hfz, 0, hfx) -> West when facing South
            rightXs[i] = -hfz
            rightZs[i] = hfx

            grades[i] = dy / ((next - prev) * STEP_METERS).coerceAtLeast(1f)
            headings[i] = atan2(hfx, -hfz)
        }

        for (i in 0 until sampleCount) {
            val prev = (i - 1).coerceAtLeast(0)
            val next = (i + 1).coerceAtMost(sampleCount - 1)
            var dh = headings[next] - headings[prev]
            while (dh > PI) dh -= (2.0 * PI).toFloat()
            while (dh < -PI) dh += (2.0 * PI).toFloat()
            curvatures[i] = dh / ((next - prev) * STEP_METERS).coerceAtLeast(1f)
        }
    }

    fun distanceForCode(code: String): Float = stationDistances[code] ?: 0f

    private fun catmullRom(p0: Float, p1: Float, p2: Float, p3: Float, t: Float): Float {
        val t2 = t * t
        val t3 = t2 * t
        return 0.5f * (
            (2f * p1) +
                (-p0 + p2) * t +
                (2f * p0 - 5f * p1 + 4f * p2 - p3) * t2 +
                (-p0 + 3f * p1 - 3f * p2 + p3) * t3
            )
    }

    fun sample(distanceMeters: Float): TrackPose {
        val clampedS = distanceMeters.coerceIn(MIN_S, maxS - 0.01f)
        val rawIndex = (clampedS - MIN_S) / STEP_METERS
        val idx = floor(rawIndex).toInt().coerceIn(0, sampleCount - 2)
        val frac = (rawIndex - idx).coerceIn(0f, 1f)

        val x = xs[idx] + (xs[idx + 1] - xs[idx]) * frac
        val y = ys[idx] + (ys[idx + 1] - ys[idx]) * frac
        val z = zs[idx] + (zs[idx + 1] - zs[idx]) * frac

        val rawFx = fwdXs[idx] + (fwdXs[idx + 1] - fwdXs[idx]) * frac
        val rawFy = fwdYs[idx] + (fwdYs[idx + 1] - fwdYs[idx]) * frac
        val rawFz = fwdZs[idx] + (fwdZs[idx + 1] - fwdZs[idx]) * frac
        val invF = 1f / sqrt(rawFx * rawFx + rawFy * rawFy + rawFz * rawFz).coerceAtLeast(1e-4f)
        val fx = rawFx * invF
        val fy = rawFy * invF
        val fz = rawFz * invF

        val rawRx = rightXs[idx] + (rightXs[idx + 1] - rightXs[idx]) * frac
        val rawRz = rightZs[idx] + (rightZs[idx + 1] - rightZs[idx]) * frac
        val invR = 1f / sqrt(rawRx * rawRx + rawRz * rawRz).coerceAtLeast(1e-4f)
        val rx = rawRx * invR
        val rz = rawRz * invR

        val g = grades[idx] + (grades[idx + 1] - grades[idx]) * frac
        val k = curvatures[idx] + (curvatures[idx + 1] - curvatures[idx]) * frac
        val h = atan2(fx, -fz)

        return TrackPose(
            distanceMeters = clampedS,
            x = x,
            y = y,
            z = z,
            fwdX = fx,
            fwdY = fy,
            fwdZ = fz,
            rightX = rx,
            rightZ = rz,
            grade = g,
            headingRad = h,
            curvature = k
        )
    }

    fun offsetPosition(pose: TrackPose, lateralOffsetMeters: Float, verticalOffsetMeters: Float): FloatArray {
        return floatArrayOf(
            pose.x + pose.rightX * lateralOffsetMeters,
            pose.y + verticalOffsetMeters,
            pose.z + pose.rightZ * lateralOffsetMeters
        )
    }

    fun sampleMinimapWindow(centerS: Float, halfRangeMeters: Float, stepMeters: Float = 80f): List<MinimapPoint> {
        val start = (centerS - halfRangeMeters).coerceAtLeast(0f)
        val end = (centerS + halfRangeMeters).coerceAtMost(totalLengthMeters)
        val points = ArrayList<MinimapPoint>()
        var s = start
        while (s <= end) {
            val p = sample(s)
            points += MinimapPoint(p.x, p.z, s)
            s += stepMeters
        }
        val pEnd = sample(end)
        points += MinimapPoint(pEnd.x, pEnd.z, end)
        return points
    }

    fun fullRouteOverview(stepMeters: Float = 320f): List<MinimapPoint> {
        return sampleMinimapWindow(
            centerS = totalLengthMeters * 0.5f,
            halfRangeMeters = totalLengthMeters * 0.5f,
            stepMeters = stepMeters
        )
    }
}
