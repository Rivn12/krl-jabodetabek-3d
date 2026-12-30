package id.krlsim.bogor3d.gl

import id.krlsim.bogor3d.model.GraphicsPreset
import id.krlsim.bogor3d.model.Station
import id.krlsim.bogor3d.model.StationStyle
import id.krlsim.bogor3d.simulation.BogorLineRoute
import id.krlsim.bogor3d.simulation.TrackPose
import id.krlsim.bogor3d.simulation.TrackSpline
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

import kotlin.math.sqrt

enum class CustomSignKind {
    JAKK_FACADE_SIGN,
    JAKK_TRACK_BOGOR,
    JAKK_TRACK_PRIUK,
    JAKK_TRACK_CIKARANG,
    JAKK_CONCOURSE_PID,
    JAYAKARTA_FACADE_SIGN,
    JAYAKARTA_TRACK_BOGOR,
    JAYAKARTA_TRACK_JAKK,
    SF_8,
    SF_10,
    SF_12
}

data class CustomSignInstance(
    val kind: CustomSignKind,
    val distanceMeters: Float,
    val lateralMeters: Float,
    val heightMeters: Float,
    val width: Float,
    val height: Float,
    val yawOffsetDeg: Float = 0f,
    val alwaysEmissive: Boolean = false
)

enum class ParkedTrainLivery {
    KRL_JR205,
    KRL_TM6000,
    KAI_INTERCITY
}

data class StationSignInstance(
    val station: Station,
    val distanceMeters: Float,
    val lateralMeters: Float,
    val heightMeters: Float
)

data class StopMarkerInstance(
    val distanceMeters: Float,
    val lateralMeters: Float,
    val heightMeters: Float
)

data class SpeedSignInstance(
    val distanceMeters: Float,
    val limitKmh: Int,
    val lateralMeters: Float
)

data class WorldChunkData(
    val mesh: LitMesh,
    val centerS: Float,
    val startS: Float,
    val endS: Float,
    val isNightLit: Boolean,
    val preset: GraphicsPreset,
    val stationSigns: List<StationSignInstance>,
    val stopMarkers: List<StopMarkerInstance>,
    val speedSigns: List<SpeedSignInstance>,
    val customSigns: List<CustomSignInstance> = emptyList()
) {
    fun delete() = mesh.delete()
}

/**
 * Red Line (Lin Bogor) Authentic 3D World & Station Builder:
 * Models real-world satellite-verified Red Line station architectures and corridor landmarks:
 * - B01 Jakarta Kota (Beos, F.J.L. Ghijsels 1929): 10 parallel stub-end bay tracks, 4 wide island + 2 outer side
 *   platforms with signature V-shaped butterfly cantilevered steel canopies, hydraulic buffer stops (sepur badug),
 *   transverse soaring ribbed Art Deco barrel-vault Concourse Hall (Hall Utama Beos) with teal ceramic dado &
 *   tap-in gates, stepped Art Deco west facade + Kota Tua plaza, eastern switch throat & colonial Rumah Sinyal T1
 * - B02–B08 Elevated 1992 stations: Signature color panels (Jayakarta pink, Mangga Besar orange,
 *   Sawah Besar lilac, Juanda blue + Istiqlal dome, Gondangdia green, Cikini brown) + mezzanine decks
 * - GMR Gambir (non-stop): 4-track twin-island elevated station with Javanese Joglo terracotta-green roofs + Monas West
 * - B09 Manggarai: 2-level Stasiun Sentral white ribbed mega-vault over L2 tracks above L1 Cikarang/Bandara tracks
 * - B11 Cawang: MT Haryono Inner Ring Road toll bridge + LRT Jabodebek concrete viaduct crossing overhead
 * - B15 Tanjung Barat: Tol JORR overpass + white JPO skybridge + Samesta Mahata TOD (West) & AEON Mall (East)
 * - B18 Univ. Indonesia & B19 Pondok Cina: UI yellow canopy + forest (West) vs Margonda towers (East) + over-track concourse
 * - B21 Depok: 4-track station + Dipo KRL Depok multi-track fan yard with parked KRLs & maintenance hangars (West)
 * - B22 Citayam: Nambo branch railway diverging smoothly to the East
 * - B26 Bogor: Multi-track colonial terminus + white neoclassical Dutch portico building + Mount Salak skyline
 */
object WorldChunkBuilder {

    const val ONCOMING_TRACK_LATERAL = -3.9f
    private const val RAIL_HALF_GAUGE = 0.5335f // 1,067 mm Cape gauge
    private const val JAKK_BUFFER_STOP_S = -168.5f

    internal data class RawWorldChunkData(
        val vertices: FloatArray,
        val centerS: Float,
        val startS: Float,
        val endS: Float,
        val isNightLit: Boolean,
        val preset: GraphicsPreset,
        val stationSigns: List<StationSignInstance>,
        val stopMarkers: List<StopMarkerInstance>,
        val speedSigns: List<SpeedSignInstance>,
        val customSigns: List<CustomSignInstance>
    )

    internal fun buildChunkRaw(
        centerS: Float,
        preset: GraphicsPreset,
        isNightLit: Boolean
    ): RawWorldChunkData {
        val backRange = 260f
        val fwdRange = preset.drawDistanceMeters
        val startS = max(-256f, centerS - backRange)
        val endS = min(BogorLineRoute.TOTAL_LENGTH_METERS + 260f, centerS + fwdRange)

        val mb = LitMeshBuilder(420_000)
        val stationSigns = mutableListOf<StationSignInstance>()
        val stopMarkers = mutableListOf<StopMarkerInstance>()
        val speedSigns = mutableListOf<SpeedSignInstance>()
        val customSigns = mutableListOf<CustomSignInstance>()

        // 1. Continuous longitudinal track corridor (terrain, ground/ramp/viaduct, gleaming 3D rails, LAA wires)
        buildTrackCorridorStrips(mb, startS, endS, preset)

        // 2. Concrete sleepers along both tracks (terminating cleanly at Jakarta Kota buffer stops)
        val sleeperStep = when (preset) {
            GraphicsPreset.LITE -> 4.0f
            GraphicsPreset.BALANCED -> 2.4f
            GraphicsPreset.HIGH -> 1.7f
            GraphicsPreset.ULTRA -> 1.35f
        }
        buildSleepers(mb, max(JAKK_BUFFER_STOP_S + 0.5f, startS), endS, sleeperStep)

        // 3. Detailed LAA catenary portal gantries + ceramic insulators + dropper wires
        buildCatenaryPortals(mb, startS, endS, isNightLit)

        // 4. All 24 Red Line stations + Gambir pass-through with authentic per-station 3D shapes!
        for (st in BogorLineRoute.allTrackStructures) {
            if (st.distanceMeters in (startS - 210f)..(endS + 210f)) {
                buildAuthenticStation(mb, st, isNightLit, stationSigns, stopMarkers, customSigns)
            }
        }

        // 5. Special corridor mega-landmarks outside station footprints
        buildSpecialCorridorLandmarks(mb, startS, endS, isNightLit)

        // 6. Speed limit zone sign posts
        for (zone in BogorLineRoute.speedZones) {
            if (zone.startMeters > 50f && zone.startMeters in startS..endS) {
                val pose = TrackSpline.sample(zone.startMeters)
                val px = pose.x + pose.rightX * 2.35f
                val pz = pose.z + pose.rightZ * 2.35f
                mb.addVerticalCylinder(px, pose.y, pz, 0.055f, 0.055f, 2.35f, 6, 0.58f, 0.62f, 0.66f, roughness = 0.30f, matId = ShaderLibrary.MAT_METAL)
                speedSigns += SpeedSignInstance(zone.startMeters, zone.limitKmh, 2.35f)
            }
        }

        // 7. PJL Level Crossings (road deck, Pos PJL, waiting cars, beacons)
        for (pjl in BogorLineRoute.levelCrossings) {
            if (pjl.distanceMeters in startS..endS) {
                buildLevelCrossingBase(mb, pjl.distanceMeters, isNightLit)
            }
        }

        // 8. Context-aware Jakarta -> UI Forest/Margonda -> Depok -> Bogor scenery + Mount Salak
        buildCorridorScenery(mb, startS, endS, centerS, preset, isNightLit)

        return RawWorldChunkData(
            vertices = mb.toFloatArray(),
            centerS = centerS,
            startS = startS,
            endS = endS,
            isNightLit = isNightLit,
            preset = preset,
            stationSigns = stationSigns,
            stopMarkers = stopMarkers,
            speedSigns = speedSigns,
            customSigns = customSigns
        )
    }

    fun buildChunk(
        centerS: Float,
        preset: GraphicsPreset,
        isNightLit: Boolean
    ): WorldChunkData {
        val raw = buildChunkRaw(centerS, preset, isNightLit)
        val mb = LitMeshBuilder(raw.vertices.size)
        var i = 0
        val v = raw.vertices
        while (i + 11 < v.size) {
            mb.addVertex(v[i], v[i + 1], v[i + 2], v[i + 3], v[i + 4], v[i + 5], v[i + 6], v[i + 7], v[i + 8], v[i + 9], v[i + 10], v[i + 11])
            i += 12
        }
        return WorldChunkData(
            mesh = mb.uploadToGpu(),
            centerS = raw.centerS,
            startS = raw.startS,
            endS = raw.endS,
            isNightLit = raw.isNightLit,
            preset = raw.preset,
            stationSigns = raw.stationSigns,
            stopMarkers = raw.stopMarkers,
            speedSigns = raw.speedSigns,
            customSigns = raw.customSigns
        )
    }

    private fun buildTrackCorridorStrips(
        mb: LitMeshBuilder,
        startS: Float,
        endS: Float,
        preset: GraphicsPreset
    ) {
        val rampUpStart = BogorLineRoute.viaductStartMeters - 280f
        val rampUpEnd = BogorLineRoute.viaductStartMeters
        val rampDownStart = BogorLineRoute.viaductEndMeters
        val rampDownEnd = BogorLineRoute.viaductEndMeters + 570f

        val step = if (preset == GraphicsPreset.LITE) 24f else 16f
        var s = floor(startS / step) * step
        while (s < endS) {
            val sNext = min(endS, s + step)
            val p0 = TrackSpline.sample(s)
            val p1 = TrackSpline.sample(sNext)
            val midS = (s + sNext) * 0.5f
            val elevated = BogorLineRoute.isElevatedAt(midS)
            val isRampUp = midS in rampUpStart..rampUpEnd
            val isRampDown = midS in rampDownStart..rampDownEnd
            val suburbanFactor = ((s - 15_000f) / 34_000f).coerceIn(0f, 1f)

            val groundDrop = when {
                elevated -> -7.6f
                isRampUp -> -0.42f - ((midS - rampUpStart) / (rampUpEnd - rampUpStart)) * 7.18f
                isRampDown -> -0.42f - ((rampDownEnd - midS) / (rampDownEnd - rampDownStart)) * 7.18f
                else -> -0.42f
            }
            val gR = if (midS < 230f) 0.30f else 0.24f - suburbanFactor * 0.06f
            val gG = if (midS < 230f) 0.31f else 0.34f + suburbanFactor * 0.16f
            val gB = if (midS < 230f) 0.30f else 0.20f - suburbanFactor * 0.04f
            addStripQuad(mb, p0, p1, -230f, 230f, groundDrop, groundDrop, gR, gG, gB, roughness = 0.90f, matId = ShaderLibrary.MAT_FOLIAGE)

            // Stub-end terminal: tracks, ballast, and LAA wires start cleanly at Jakarta Kota buffer stops!
            if (sNext > JAKK_BUFFER_STOP_S) {
                val trackS0 = max(s, JAKK_BUFFER_STOP_S)
                val tp0 = if (trackS0 > s) TrackSpline.sample(trackS0) else p0
                val tp1 = p1

                if (elevated || isRampUp || isRampDown) {
                    if (elevated) {
                        addStripQuad(mb, tp0, tp1, -16f, 12f, groundDrop + 0.06f, groundDrop + 0.06f, 0.22f, 0.23f, 0.26f, roughness = 0.82f)
                        addStripQuad(mb, tp0, tp1, -2.5f, -1.5f, groundDrop + 0.12f, groundDrop + 0.12f, 0.22f, 0.44f, 0.20f, roughness = 0.85f, matId = ShaderLibrary.MAT_FOLIAGE)
                    }
                    addStripQuad(mb, tp0, tp1, ONCOMING_TRACK_LATERAL - 2.35f, 2.35f, -0.18f, -0.18f, 0.40f, 0.38f, 0.35f, roughness = 0.92f, matId = ShaderLibrary.MAT_BALLAST)
                    addExtrudedWall(mb, tp0, tp1, 2.32f, -0.2f, 1.02f, 0.26f, 0.65f, 0.66f, 0.68f)
                    addExtrudedWall(mb, tp0, tp1, ONCOMING_TRACK_LATERAL - 2.32f, -0.2f, 1.02f, 0.26f, 0.65f, 0.66f, 0.68f)
                    addExtrudedWall(mb, tp0, tp1, 2.32f, -1.35f, -0.18f, 0.32f, 0.50f, 0.52f, 0.55f)
                    addExtrudedWall(mb, tp0, tp1, ONCOMING_TRACK_LATERAL - 2.32f, -1.35f, -0.18f, 0.32f, 0.50f, 0.52f, 0.55f)

                    if (elevated) {
                        val pierInterval = 32f
                        if (floor(s / pierInterval) != floor(sNext / pierInterval)) {
                            val mid = TrackSpline.sample(midS)
                            val cx = mid.x + mid.rightX * (ONCOMING_TRACK_LATERAL * 0.5f)
                            val cz = mid.z + mid.rightZ * (ONCOMING_TRACK_LATERAL * 0.5f)
                            mb.addOrientedBox(cx, mid.y - 1.55f, cz, mid.rightX, mid.rightZ, mid.fwdX, 0f, mid.fwdZ, 7.2f, 0.95f, 1.65f, 0.54f, 0.55f, 0.58f, roughness = 0.78f)
                            mb.addOrientedBox(cx, mid.y - 4.8f, cz, mid.rightX, mid.rightZ, mid.fwdX, 0f, mid.fwdZ, 3.0f, 6.0f, 1.45f, 0.50f, 0.52f, 0.54f, roughness = 0.80f)
                        }
                    }
                } else {
                    addStripQuad(mb, tp0, tp1, ONCOMING_TRACK_LATERAL - 2.25f, 2.25f, -0.11f, -0.11f, 0.42f, 0.39f, 0.36f, roughness = 0.94f, matId = ShaderLibrary.MAT_BALLAST)
                    if (midS > 210f) {
                        addStripQuad(mb, tp0, tp1, 2.25f, 3.75f, -0.11f, -0.42f, 0.37f, 0.34f, 0.31f, roughness = 0.94f, matId = ShaderLibrary.MAT_BALLAST)
                        addStripQuad(mb, tp0, tp1, ONCOMING_TRACK_LATERAL - 3.75f, ONCOMING_TRACK_LATERAL - 2.25f, -0.42f, -0.11f, 0.37f, 0.34f, 0.31f, roughness = 0.94f, matId = ShaderLibrary.MAT_BALLAST)
                    }

                    // Twin flanking main roads (Jl. Lenteng Agung Raya & Jl. Raya Tanjung Barat)
                    if (midS in BogorLineRoute.lentengStartMeters..BogorLineRoute.lentengEndMeters) {
                        addStripQuad(mb, tp0, tp1, 5.2f, 13.5f, -0.35f, -0.35f, 0.21f, 0.22f, 0.25f, roughness = 0.86f)
                        addStripQuad(mb, tp0, tp1, ONCOMING_TRACK_LATERAL - 13.5f, ONCOMING_TRACK_LATERAL - 5.2f, -0.35f, -0.35f, 0.21f, 0.22f, 0.25f, roughness = 0.86f)
                    }

                    val nearJakartaKota = midS < 230f
                    val nearCrossing = BogorLineRoute.levelCrossings.any { abs(it.distanceMeters - s) < 28f }
                    val nearStation = BogorLineRoute.allTrackStructures.any { abs(it.distanceMeters - s) < 115f }
                    val nearDepokYard = midS in (BogorLineRoute.dipoDepokStartMeters - 120f)..(BogorLineRoute.dipoDepokEndMeters + 180f)
                    val nearNamboSplit = midS in (BogorLineRoute.namboSplitMeters - 80f)..(BogorLineRoute.namboSplitMeters + 570f)
                    if (!nearJakartaKota && !nearCrossing && !nearStation && !nearDepokYard && !nearNamboSplit) {
                        addExtrudedWall(mb, tp0, tp1, 4.55f, -0.4f, 1.42f, 0.16f, 0.64f, 0.63f, 0.60f)
                        addExtrudedWall(mb, tp0, tp1, ONCOMING_TRACK_LATERAL - 4.55f, -0.4f, 1.42f, 0.16f, 0.64f, 0.63f, 0.60f)
                    }
                }

                // Twin gleaming steel rails + overhead LAA wires for BOTH main tracks
                for (trackOffset in floatArrayOf(0f, ONCOMING_TRACK_LATERAL)) {
                    for (railSign in floatArrayOf(-1f, 1f)) {
                        val lat = trackOffset + railSign * RAIL_HALF_GAUGE
                        addStripQuad(mb, tp0, tp1, lat - 0.044f, lat + 0.044f, 0.095f, 0.095f, 0.84f, 0.87f, 0.92f, roughness = 0.14f, matId = ShaderLibrary.MAT_METAL)
                        addStripQuad(mb, tp0, tp1, lat - 0.085f, lat + 0.085f, 0.025f, 0.025f, 0.34f, 0.28f, 0.24f, roughness = 0.72f)
                    }
                    addStripQuad(mb, tp0, tp1, trackOffset - 0.022f, trackOffset + 0.022f, 5.35f, 5.35f, 0.16f, 0.18f, 0.21f, roughness = 0.28f, matId = ShaderLibrary.MAT_METAL)
                    addStripQuad(mb, tp0, tp1, trackOffset - 0.018f, trackOffset + 0.018f, 6.18f, 6.18f, 0.20f, 0.22f, 0.25f, roughness = 0.32f, matId = ShaderLibrary.MAT_METAL)
                }
            }

            s = sNext
        }
    }

    private fun buildSleepers(mb: LitMeshBuilder, startS: Float, endS: Float, step: Float) {
        var s = floor(startS / step) * step
        if (s < startS) s += step
        while (s < endS) {
            val pose = TrackSpline.sample(s)
            for (trackOffset in floatArrayOf(0f, ONCOMING_TRACK_LATERAL)) {
                val cx = pose.x + pose.rightX * trackOffset
                val cz = pose.z + pose.rightZ * trackOffset
                mb.addOrientedBox(
                    cx, pose.y - 0.02f, cz,
                    pose.rightX, pose.rightZ, pose.fwdX, pose.fwdY, pose.fwdZ,
                    2.02f, 0.12f, 0.25f,
                    0.56f, 0.55f, 0.53f,
                    roughness = 0.85f
                )
            }
            s += step
        }
    }

    private fun buildCatenaryPortals(
        mb: LitMeshBuilder,
        startS: Float,
        endS: Float,
        isNightLit: Boolean
    ) {
        val mriS = BogorLineRoute.stations[7].distanceMeters
        val spacing = 50f
        var s = floor(startS / spacing) * spacing
        while (s < endS) {
            // Skip standard 2-track gantries inside Jakarta Kota terminal/throat (uses bespoke cross-span & yard gantries) and Manggarai hall
            val insideSpecialHall = (s < 175f) || (s in (mriS - 180f)..(mriS + 40f))
            if (!insideSpecialHall) {
                val pose = TrackSpline.sample(s)
                val rightMastLat = 2.75f
                val leftMastLat = ONCOMING_TRACK_LATERAL - 2.75f
                val midLat = (rightMastLat + leftMastLat) * 0.5f
                val spanWidth = rightMastLat - leftMastLat

                for (lat in floatArrayOf(rightMastLat, leftMastLat)) {
                    val mx = pose.x + pose.rightX * lat
                    val mz = pose.z + pose.rightZ * lat
                    mb.addOrientedBox(mx, pose.y + 0.35f, mz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 0.44f, 0.72f, 0.44f, 0.58f, 0.59f, 0.60f, roughness = 0.82f)
                    mb.addOrientedBox(mx, pose.y + 3.65f, mz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 0.24f, 7.1f, 0.24f, 0.58f, 0.62f, 0.66f, roughness = 0.32f, matId = ShaderLibrary.MAT_METAL)
                }

                val cx = pose.x + pose.rightX * midLat
                val cz = pose.z + pose.rightZ * midLat
                mb.addOrientedBox(cx, pose.y + 6.72f, cz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, spanWidth + 0.35f, 0.16f, 0.18f, 0.60f, 0.64f, 0.68f, roughness = 0.32f, matId = ShaderLibrary.MAT_METAL)
                mb.addOrientedBox(cx, pose.y + 6.22f, cz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, spanWidth + 0.35f, 0.14f, 0.16f, 0.58f, 0.62f, 0.66f, roughness = 0.32f, matId = ShaderLibrary.MAT_METAL)

                for (trackOffset in floatArrayOf(0f, ONCOMING_TRACK_LATERAL)) {
                    val tx = pose.x + pose.rightX * trackOffset
                    val tz = pose.z + pose.rightZ * trackOffset
                    mb.addOrientedBox(tx, pose.y + 5.82f, tz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 0.08f, 0.96f, 0.08f, 0.48f, 0.52f, 0.56f, roughness = 0.30f, matId = ShaderLibrary.MAT_METAL)
                    mb.addVerticalCylinder(tx, pose.y + 6.08f, tz, 0.12f, 0.12f, 0.18f, 6, 0.88f, 0.90f, 0.92f, roughness = 0.25f)
                }

                if (isNightLit && (s.toInt() / 50) % 2 == 0) {
                    mb.addBox(cx, pose.y + 6.10f, cz, 0.50f, 0.14f, 0.24f, 1.0f, 0.92f, 0.72f, emissive = 1.0f)
                }
            }
            s += spacing
        }
    }

    /**
     * Dispatches each Red Line station to its authentic satellite-verified 3D architectural model!
     */
    private fun buildAuthenticStation(
        mb: LitMeshBuilder,
        station: Station,
        isNightLit: Boolean,
        stationSigns: MutableList<StationSignInstance>,
        stopMarkers: MutableList<StopMarkerInstance>,
        customSigns: MutableList<CustomSignInstance>
    ) {
        when (station.style) {
            StationStyle.JAKARTA_KOTA_TERMINUS -> buildJakartaKotaTerminus(mb, station, isNightLit, customSigns)
            StationStyle.ELEVATED_1992 -> {
                if (station.code == "B02") {
                    buildJayakartaElevatedStation(mb, station, isNightLit, customSigns)
                } else {
                    buildElevated1992Station(mb, station, isNightLit)
                }
            }
            StationStyle.GAMBIR_JOGLO -> buildGambirJogloStation(mb, station, isNightLit)
            StationStyle.MANGGARAI_MEGA_HUB -> buildManggaraiMegaHub(mb, station, isNightLit)
            StationStyle.CAWANG_OVERPASS -> {
                buildStandardAtGradePlatforms(mb, station, isNightLit, hasCentralIsland = false, extraSideTracks = false)
                buildOverheadHighwayAndLrtAtCawang(mb, station.distanceMeters + 45f, isNightLit)
                buildPedestrianSkybridge(mb, station.distanceMeters - 12f, spanWidth = 22f, isNightLit = isNightLit)
            }
            StationStyle.TANJUNG_BARAT_TOD -> {
                buildStandardAtGradePlatforms(mb, station, isNightLit, hasCentralIsland = false, extraSideTracks = false)
                buildPedestrianSkybridge(mb, station.distanceMeters - 145f, spanWidth = 34f, isNightLit = isNightLit)
                buildTanjungBaratTodComplex(mb, station.distanceMeters, isNightLit)
            }
            StationStyle.UI_CAMPUS_FOREST -> {
                buildStandardAtGradePlatforms(mb, station, isNightLit, hasCentralIsland = false, extraSideTracks = false)
                buildPedestrianSkybridge(mb, station.distanceMeters - 78f, spanWidth = 24f, isNightLit = isNightLit, accentRgb = station.accentRgb)
            }
            StationStyle.PONDOK_CINA_CONCOURSE -> {
                buildStandardAtGradePlatforms(mb, station, isNightLit, hasCentralIsland = false, extraSideTracks = false)
                buildOverTrackConcourseHall(mb, station.distanceMeters - 74f, isNightLit)
            }
            StationStyle.MULTI_TRACK_ISLAND -> {
                buildStandardAtGradePlatforms(mb, station, isNightLit, hasCentralIsland = true, extraSideTracks = station.trackCount >= 3)
            }
            StationStyle.DEPOK_HUB_YARD -> {
                buildStandardAtGradePlatforms(mb, station, isNightLit, hasCentralIsland = true, extraSideTracks = true)
                buildPedestrianSkybridge(mb, station.distanceMeters - 82f, spanWidth = 24f, isNightLit = isNightLit)
            }
            StationStyle.CITAYAM_JUNCTION -> {
                buildStandardAtGradePlatforms(mb, station, isNightLit, hasCentralIsland = true, extraSideTracks = true)
                buildPedestrianSkybridge(mb, station.distanceMeters - 135f, spanWidth = 20f, isNightLit = isNightLit)
            }
            StationStyle.AT_GRADE_JPO -> {
                buildStandardAtGradePlatforms(mb, station, isNightLit, hasCentralIsland = false, extraSideTracks = station.trackCount >= 3)
                buildPedestrianSkybridge(mb, station.distanceMeters - 28f, spanWidth = 26f, isNightLit = isNightLit)
            }
            StationStyle.AT_GRADE_SIDE_MODERN -> {
                buildStandardAtGradePlatforms(mb, station, isNightLit, hasCentralIsland = false, extraSideTracks = false)
                if (station.code == "B10") {
                    buildTebetIntegrationShelter(mb, station.distanceMeters - 80f, isNightLit)
                } else if (station.code == "B13" || station.code == "B17") {
                    buildUnderpassLiftTowers(mb, station.distanceMeters - 80f, isNightLit)
                }
            }
            StationStyle.BOGOR_COLONIAL_TERMINUS -> buildBogorColonialTerminus(mb, station, isNightLit)
        }

        // Station nameboards on right side facing driver (Jakarta Kota uses wider platform center +4.10m)
        val signLat = if (station.style == StationStyle.JAKARTA_KOTA_TERMINUS) 3.45f else 2.25f
        val signH = if (station.style == StationStyle.JAKARTA_KOTA_TERMINUS) 4.15f else 3.65f
        stationSigns += StationSignInstance(station, station.distanceMeters - 36f, signLat, signH)
        stationSigns += StationSignInstance(station, station.distanceMeters - 108f, signLat, signH)

        // Yellow-Black 'S' stopping marker + SF 8 / SF 10 / SF 12 boards along platform (skip pass-through Gambir)
        if (!station.isPassThrough) {
            val sPose = TrackSpline.sample(station.distanceMeters)
            val sx = sPose.x + sPose.rightX * 1.92f
            val sz = sPose.z + sPose.rightZ * 1.92f
            mb.addVerticalCylinder(sx, sPose.y + 0.95f, sz, 0.05f, 0.05f, 1.65f, 6, 0.25f, 0.27f, 0.30f, roughness = 0.35f, matId = ShaderLibrary.MAT_METAL)
            stopMarkers += StopMarkerInstance(station.distanceMeters, 1.92f, 2.65f)

            val sfItems = listOf(
                Triple(CustomSignKind.SF_8, 0f, 3.24f),
                Triple(CustomSignKind.SF_10, 18.0f, 2.92f),
                Triple(CustomSignKind.SF_12, 36.0f, 2.92f)
            )
            for ((kind, offsetS, hY) in sfItems) {
                val sfS = station.distanceMeters + offsetS
                if (offsetS > 0.5f) {
                    val sfPose = TrackSpline.sample(sfS)
                    val px = sfPose.x + sfPose.rightX * 1.98f
                    val pz = sfPose.z + sfPose.rightZ * 1.98f
                    mb.addVerticalCylinder(px, sfPose.y + 0.95f, pz, 0.045f, 0.045f, 1.85f, 6, 0.25f, 0.27f, 0.30f, roughness = 0.35f, matId = ShaderLibrary.MAT_METAL)
                }
                customSigns += CustomSignInstance(
                    kind = kind,
                    distanceMeters = sfS,
                    lateralMeters = 1.98f,
                    heightMeters = hY,
                    width = 0.62f,
                    height = 0.42f,
                    yawOffsetDeg = 180f,
                    alwaysEmissive = false
                )
            }
        }
    }

    /**
     * B01 STASIUN JAKARTA KOTA (Beos — F.J.L. Ghijsels, 1929, Het Indische Bouwen Art Deco):
     * - 10 parallel stub-end bay tracks (Jalur 2..11; Player on Jalur 6 = 0m, Oncoming on Jalur 7 = -3.9m)
     * - 4 wide island platforms + 2 outer side platforms with yellow tactile strips, KAI red benches & bins
     * - Signature longitudinal V-shaped (butterfly) cantilevered steel-truss canopies on single central riveted
     *   columns with beveled concrete plinths (umpak) & sunlit gaps between paired bays
     * - Hydraulic steel A-frame buffer stops (sepur badug) with yellow/black hazard beams & red stop beacons
     * - Soaring transverse ribbed concrete barrel-vault Concourse Hall (Hall Utama Beos) perpendicular across
     *   all 10 tracks, featuring teal-green ceramic dado wainscoting, arched gridded-glass lunette windows,
     *   hanging Art Deco globe chandeliers, and KAI Commuter red-white e-ticketing turnstile gates
     * - Monumental stepped Art Deco West Main Facade with 3 grand portals, station clock, flanking 2-story
     *   colonial terracotta-roofed wings, Kota Tua front plaza & Halte TransJakarta Stasiun Kota
     * - Eastern switch throat (Emplasemen Timur) converging into main double track & Tanjung Priuk line,
     *   multi-track yard catenary portals, historic 2-story Dutch brick Rumah Sinyal T1, and Kota Tua shophouses
     */
    private fun buildJakartaKotaTerminus(
        mb: LitMeshBuilder,
        station: Station,
        isNightLit: Boolean,
        customSigns: MutableList<CustomSignInstance>
    ) {
        val hallStart = JAKK_BUFFER_STOP_S + 0.5f // -168.0f (right behind buffer stops)
        val hallEnd = station.distanceMeters + 12.0f // +12.0f (just past 'S' stop marker)
        val segCount = 13
        val segLen = (hallEnd - hallStart) / segCount

        // 4 wide island platforms + 2 outer side platforms spanning 10 parallel bay tracks!
        val islandPlatformLats = floatArrayOf(4.10f, -8.00f, 16.10f, -20.00f)
        val islandPlatformWidths = floatArrayOf(5.00f, 5.00f, 4.80f, 4.80f)
        val outerSideLats = floatArrayOf(27.40f, -31.30f)
        val outerSideWidths = floatArrayOf(3.60f, 3.60f)

        // All 10 bay tracks (0f and -3.9f already drawn by buildTrackCorridorStrips; 8 extra bay tracks drawn here!)
        val extraTrackLats = floatArrayOf(8.20f, 12.10f, 20.10f, 24.00f, -12.10f, -16.00f, -24.00f, -27.90f)
        val allTrackLats = floatArrayOf(24.00f, 20.10f, 12.10f, 8.20f, 0.00f, -3.90f, -12.10f, -16.00f, -24.00f, -27.90f)

        // === 1. PLATFORMS, EXTRA BAY TRACKS, BALLAST APRON & OVERHEAD LAA WIRES ===
        for (i in 0 until segCount) {
            val s0 = hallStart + i * segLen
            val s1 = s0 + segLen
            val midS = (s0 + s1) * 0.5f
            val p0 = TrackSpline.sample(s0)
            val p1 = TrackSpline.sample(s1)
            val pose = TrackSpline.sample(midS)

            // Continuous clean gravel ballast bed across the entire 64m-wide station bay
            addStripQuad(mb, p0, p1, -34.0f, 30.2f, -0.14f, -0.14f, 0.37f, 0.35f, 0.33f, roughness = 0.94f, matId = ShaderLibrary.MAT_BALLAST)

            // 4 wide Island Platforms (double-sided tactile safety strips + warm terrazzo heritage paving)
            for (idx in islandPlatformLats.indices) {
                val pLat = islandPlatformLats[idx]
                val pW = islandPlatformWidths[idx]
                val halfW = pW * 0.5f
                val px = pose.x + pose.rightX * pLat
                val pz = pose.z + pose.rightZ * pLat
                mb.addOrientedBox(
                    px, pose.y + 0.48f, pz,
                    pose.rightX, pose.rightZ, pose.fwdX, pose.fwdY, pose.fwdZ,
                    pW, 1.02f, segLen + 0.25f,
                    0.80f, 0.78f, 0.73f, roughness = 0.66f, matId = ShaderLibrary.MAT_PLATFORM_TILE
                )
                // Dark coping trim & yellow tactile strips along BOTH platform faces
                for (edgeSign in floatArrayOf(-1f, 1f)) {
                    val edgeLat = pLat + edgeSign * (halfW - 0.16f)
                    mb.addOrientedBox(
                        pose.x + pose.rightX * edgeLat, pose.y + 1.015f, pose.z + pose.rightZ * edgeLat,
                        pose.rightX, pose.rightZ, pose.fwdX, pose.fwdY, pose.fwdZ,
                        0.28f, 0.035f, segLen + 0.05f,
                        0.98f, 0.82f, 0.14f, roughness = 0.52f
                    )
                    val curbLat = pLat + edgeSign * (halfW - 0.02f)
                    mb.addOrientedBox(
                        pose.x + pose.rightX * curbLat, pose.y + 0.94f, pose.z + pose.rightZ * curbLat,
                        pose.rightX, pose.rightZ, pose.fwdX, pose.fwdY, pose.fwdZ,
                        0.12f, 0.12f, segLen + 0.05f,
                        0.32f, 0.34f, 0.36f, roughness = 0.75f
                    )
                }
            }

            // 2 Outer Side Platforms along North (Jl. Lada Dalam) & South (Jl. Pantura) colonial wings
            for (idx in outerSideLats.indices) {
                val pLat = outerSideLats[idx]
                val pW = outerSideWidths[idx]
                val px = pose.x + pose.rightX * pLat
                val pz = pose.z + pose.rightZ * pLat
                mb.addOrientedBox(
                    px, pose.y + 0.48f, pz,
                    pose.rightX, pose.rightZ, pose.fwdX, pose.fwdY, pose.fwdZ,
                    pW, 1.02f, segLen + 0.25f,
                    0.79f, 0.77f, 0.72f, roughness = 0.68f, matId = ShaderLibrary.MAT_PLATFORM_TILE
                )
                val innerEdgeLat = if (pLat > 0) pLat - (pW * 0.5f - 0.16f) else pLat + (pW * 0.5f - 0.16f)
                mb.addOrientedBox(
                    pose.x + pose.rightX * innerEdgeLat, pose.y + 1.015f, pose.z + pose.rightZ * innerEdgeLat,
                    pose.rightX, pose.rightZ, pose.fwdX, pose.fwdY, pose.fwdZ,
                    0.28f, 0.035f, segLen + 0.05f,
                    0.98f, 0.82f, 0.14f, roughness = 0.52f
                )
            }

            // 8 Extra Bay Tracks (rails + overhead contact & messenger LAA wires!)
            for (tLat in extraTrackLats) {
                for (rs in floatArrayOf(-RAIL_HALF_GAUGE, RAIL_HALF_GAUGE)) {
                    val rLat = tLat + rs
                    addStripQuad(mb, p0, p1, rLat - 0.045f, rLat + 0.045f, 0.095f, 0.095f, 0.82f, 0.85f, 0.90f, roughness = 0.16f, matId = ShaderLibrary.MAT_METAL)
                    addStripQuad(mb, p0, p1, rLat - 0.080f, rLat + 0.080f, 0.025f, 0.025f, 0.34f, 0.28f, 0.24f, roughness = 0.74f)
                }
                addStripQuad(mb, p0, p1, tLat - 0.020f, tLat + 0.020f, 5.35f, 5.35f, 0.16f, 0.18f, 0.21f, roughness = 0.28f, matId = ShaderLibrary.MAT_METAL)
                addStripQuad(mb, p0, p1, tLat - 0.016f, tLat + 0.016f, 6.18f, 6.18f, 0.20f, 0.22f, 0.25f, roughness = 0.32f, matId = ShaderLibrary.MAT_METAL)
            }

            // Cross sleepers on extra tracks (every 3.5 m inside station bays for crisp realism without bloat)
            var slS = s0 + 1.2f
            while (slS < s1) {
                val sp = TrackSpline.sample(slS)
                for (tLat in extraTrackLats) {
                    mb.addOrientedBox(
                        sp.x + sp.rightX * tLat, sp.y - 0.03f, sp.z + sp.rightZ * tLat,
                        sp.rightX, sp.rightZ, sp.fwdX, sp.fwdY, sp.fwdZ,
                        1.98f, 0.11f, 0.24f, 0.52f, 0.50f, 0.48f, roughness = 0.88f
                    )
                }
                slS += 3.5f
            }
        }

        // === 2. SIGNATURE V-SHAPED (BUTTERFLY) CANTILEVERED STEEL-TRUSS CANOPIES ===
        // Real Jakarta Kota platforms are covered by longitudinal V-shaped butterfly canopies on single
        // central rows of riveted steel columns with beveled stone plinths (umpak) & open daylight slots!
        val canopyBayCount = 13
        val canopyStart = hallStart - 1.5f
        val canopyEnd = hallEnd - 2.0f
        val bayLen = (canopyEnd - canopyStart) / canopyBayCount

        for (b in 0..canopyBayCount) {
            val sBay = canopyStart + b * bayLen
            val pose = TrackSpline.sample(sBay)
            val nextS = min(canopyEnd, sBay + bayLen)
            val nextPose = TrackSpline.sample(nextS)
            val midPose = TrackSpline.sample((sBay + nextS) * 0.5f)

            // A) 4 Wide Island Platforms — Twin-Wing V-Butterfly Steel Canopies
            for ((pIdx, pLat) in islandPlatformLats.withIndex()) {
                val px = pose.x + pose.rightX * pLat
                val pz = pose.z + pose.rightZ * pLat

                // Beveled heritage concrete/stone plinth (umpak) at column base
                mb.addOrientedBox(px, pose.y + 1.15f, pz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 0.68f, 0.34f, 0.68f, 0.32f, 0.34f, 0.36f, roughness = 0.78f)
                mb.addOrientedBox(px, pose.y + 1.54f, pz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 0.52f, 0.46f, 0.52f, 0.88f, 0.86f, 0.80f, roughness = 0.62f)
                // Central riveted heritage dark slate-green steel I-column + KAI red identification collar
                mb.addOrientedBox(px, pose.y + 3.60f, pz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 0.30f, 3.72f, 0.30f, 0.20f, 0.26f, 0.25f, roughness = 0.36f, matId = ShaderLibrary.MAT_METAL)
                mb.addOrientedBox(px, pose.y + 2.28f, pz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 0.34f, 0.28f, 0.34f, 0.84f, 0.14f, 0.18f, roughness = 0.38f)
                // Capital bracket plate at valley gutter
                mb.addOrientedBox(px, pose.y + 5.36f, pz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 0.76f, 0.22f, 0.54f, 0.22f, 0.28f, 0.27f, roughness = 0.36f, matId = ShaderLibrary.MAT_METAL)

                // Diagonal riveted Y-truss cantilever struts supporting BOTH butterfly wings!
                val wingSpan = 3.85f
                val yValley = 5.45f
                val yEave = 6.58f
                for (wSign in floatArrayOf(-1f, 1f)) {
                    val braceOutLat = pLat + wSign * 2.85f
                    val braceTopY = yValley + (yEave - yValley) * (2.85f / wingSpan) - 0.12f
                    // Lower inclined diagonal strut
                    addPointToPointStrut(
                        mb,
                        px, pose.y + 4.30f, pz,
                        pose.x + pose.rightX * braceOutLat, pose.y + braceTopY, pose.z + pose.rightZ * braceOutLat,
                        0.15f, 0.22f, 0.27f, 0.26f, roughness = 0.34f, matId = ShaderLibrary.MAT_METAL
                    )
                    // Upper cantilevered rafter beam along underside of butterfly slope
                    val rafterOutLat = pLat + wSign * wingSpan
                    addPointToPointStrut(
                        mb,
                        px, pose.y + yValley - 0.10f, pz,
                        pose.x + pose.rightX * rafterOutLat, pose.y + yEave - 0.12f, pose.z + pose.rightZ * rafterOutLat,
                        0.14f, 0.24f, 0.29f, 0.28f, roughness = 0.34f, matId = ShaderLibrary.MAT_METAL
                    )
                }

                // Continuous V-shaped butterfly roof slabs, central gutter beam, eaves, lights & benches between bays!
                if (b < canopyBayCount) {
                    val mx = midPose.x + midPose.rightX * pLat
                    val mz = midPose.z + midPose.rightZ * pLat

                    // Central rainwater drainage valley spine box
                    mb.addOrientedBox(mx, midPose.y + yValley - 0.04f, mz, midPose.rightX, midPose.rightZ, midPose.fwdX, 0f, midPose.fwdZ, 0.56f, 0.24f, bayLen + 0.12f, 0.24f, 0.30f, 0.29f, roughness = 0.36f, matId = ShaderLibrary.MAT_METAL)

                    // Left (-right) and Right (+right) upward-sloping solid butterfly roof wings!
                    addSlopedCanopySlab(
                        mb, pose, nextPose,
                        latA = pLat - wingSpan, yA = yEave,
                        latB = pLat - 0.18f, yB = yValley,
                        thickness = 0.13f,
                        topR = 0.77f, topG = 0.79f, topB = 0.81f,
                        botR = 0.89f, botG = 0.89f, botB = 0.86f
                    )
                    addSlopedCanopySlab(
                        mb, pose, nextPose,
                        latA = pLat + 0.18f, yA = yValley,
                        latB = pLat + wingSpan, yB = yEave,
                        thickness = 0.13f,
                        topR = 0.77f, topG = 0.79f, topB = 0.81f,
                        botR = 0.89f, botG = 0.89f, botB = 0.86f
                    )

                    // Crisp dark heritage-green fascia trim boards along both outer V-eaves
                    for (wSign in floatArrayOf(-1f, 1f)) {
                        val eLat = pLat + wSign * wingSpan
                        mb.addOrientedBox(
                            midPose.x + midPose.rightX * eLat, midPose.y + yEave - 0.05f, midPose.z + midPose.rightZ * eLat,
                            midPose.rightX, midPose.rightZ, midPose.fwdX, 0f, midPose.fwdZ,
                            0.12f, 0.30f, bayLen + 0.08f,
                            0.18f, 0.29f, 0.26f, roughness = 0.38f, matId = ShaderLibrary.MAT_METAL
                        )
                    }

                    // Dual bright overhead platform LED luminaire bars flanking the center valley
                    for (lSign in floatArrayOf(-1f, 1f)) {
                        val lLat = pLat + lSign * 0.95f
                        mb.addOrientedBox(
                            midPose.x + midPose.rightX * lLat, midPose.y + yValley + 0.14f, midPose.z + midPose.rightZ * lLat,
                            midPose.rightX, midPose.rightZ, midPose.fwdX, 0f, midPose.fwdZ,
                            0.18f, 0.08f, 3.6f,
                            1.0f, 0.96f, 0.86f, emissive = if (isNightLit) 1.0f else 0.42f
                        )
                    }

                    // Authentic KAI Commuter red-and-silver waiting benches + sorting trash bins on central platforms
                    if (pIdx <= 1 && b % 2 == 1 && b in 1..11) {
                        // Stainless steel & red slatted bench centered between columns
                        mb.addOrientedBox(mx, midPose.y + 1.44f, mz, midPose.rightX, midPose.rightZ, midPose.fwdX, 0f, midPose.fwdZ, 1.05f, 0.09f, 3.2f, 0.82f, 0.14f, 0.18f, roughness = 0.36f)
                        mb.addOrientedBox(mx, midPose.y + 1.76f, mz, midPose.rightX, midPose.rightZ, midPose.fwdX, 0f, midPose.fwdZ, 0.12f, 0.56f, 3.2f, 0.82f, 0.14f, 0.18f, roughness = 0.36f)
                        for (legOff in floatArrayOf(-1.2f, 1.2f)) {
                            val lp = TrackSpline.sample((sBay + nextS) * 0.5f + legOff)
                            mb.addOrientedBox(lp.x + lp.rightX * pLat, lp.y + 1.22f, lp.z + lp.rightZ * pLat, lp.rightX, lp.rightZ, lp.fwdX, 0f, lp.fwdZ, 0.92f, 0.42f, 0.10f, 0.65f, 0.68f, 0.72f, roughness = 0.30f, matId = ShaderLibrary.MAT_METAL)
                        }
                    } else if (pIdx <= 1 && b % 3 == 0 && b in 2..10) {
                        // Twin green/yellow organic-inorganic station trash bins
                        val binP = TrackSpline.sample((sBay + nextS) * 0.5f)
                        mb.addOrientedBox(binP.x + binP.rightX * (pLat - 0.32f), binP.y + 1.40f, binP.z + binP.rightZ * (pLat - 0.32f), binP.rightX, binP.rightZ, binP.fwdX, 0f, binP.fwdZ, 0.42f, 0.78f, 0.42f, 0.18f, 0.58f, 0.26f, roughness = 0.45f)
                        mb.addOrientedBox(binP.x + binP.rightX * (pLat + 0.32f), binP.y + 1.40f, binP.z + binP.rightZ * (pLat + 0.32f), binP.rightX, binP.rightZ, binP.fwdX, 0f, binP.fwdZ, 0.42f, 0.78f, 0.42f, 0.92f, 0.74f, 0.14f, roughness = 0.45f)
                    }
                }
            }

            // B) 2 Outer Side Platforms — Single-Wing Sloped Heritage Canopies cantilevered off the Colonial Wings
            for (oIdx in outerSideLats.indices) {
                val pLat = outerSideLats[oIdx]
                val inwardSign = if (pLat > 0) -1f else 1f
                val px = pose.x + pose.rightX * pLat
                val pz = pose.z + pose.rightZ * pLat
                mb.addOrientedBox(px, pose.y + 3.45f, pz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 0.28f, 4.9f, 0.28f, 0.22f, 0.28f, 0.27f, roughness = 0.36f, matId = ShaderLibrary.MAT_METAL)
                if (b < canopyBayCount) {
                    val latIn = pLat + inwardSign * 2.85f
                    val latOut = pLat - inwardSign * 1.95f
                    addSlopedCanopySlab(
                        mb, pose, nextPose,
                        latA = min(latIn, latOut), yA = if (latIn < latOut) 6.35f else 5.55f,
                        latB = max(latIn, latOut), yB = if (latIn < latOut) 5.55f else 6.35f,
                        thickness = 0.13f,
                        topR = 0.76f, topG = 0.78f, topB = 0.80f,
                        botR = 0.88f, botG = 0.88f, botB = 0.85f
                    )
                }
            }

            // C) Cross-span overhead LAA catenary tie-bars & porcelain insulators between opposing butterfly eaves (every 2 bays)
            if (b % 2 == 1 && b < canopyBayCount) {
                val pairCenters = floatArrayOf(-1.95f, 10.15f, -14.05f, 22.05f, -25.95f)
                for (pc in pairCenters) {
                    mb.addOrientedBox(
                        pose.x + pose.rightX * pc, pose.y + 6.36f, pose.z + pose.rightZ * pc,
                        pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ,
                        4.8f, 0.08f, 0.08f, 0.28f, 0.32f, 0.35f, roughness = 0.32f, matId = ShaderLibrary.MAT_METAL
                    )
                }
                for (tLat in allTrackLats) {
                    val tx = pose.x + pose.rightX * tLat
                    val tz = pose.z + pose.rightZ * tLat
                    mb.addOrientedBox(tx, pose.y + 5.86f, tz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 0.07f, 0.98f, 0.07f, 0.38f, 0.42f, 0.46f, roughness = 0.30f, matId = ShaderLibrary.MAT_METAL)
                    mb.addVerticalCylinder(tx, pose.y + 6.10f, tz, 0.11f, 0.11f, 0.18f, 6, 0.90f, 0.91f, 0.93f, roughness = 0.24f)
                }
            }
        }

        // === 3. HYDRAULIC STEEL BUFFER STOPS (SEPUR BADUG) AT WEST END OF EVERY BAY TRACK ===
        val bufPose = TrackSpline.sample(JAKK_BUFFER_STOP_S)
        for (tLat in allTrackLats) {
            val bx = bufPose.x + bufPose.rightX * tLat
            val bz = bufPose.z + bufPose.rightZ * tLat
            // Concrete stop foundation block
            mb.addOrientedBox(bx, bufPose.y + 0.18f, bz, bufPose.rightX, bufPose.rightZ, bufPose.fwdX, 0f, bufPose.fwdZ, 2.25f, 0.40f, 2.4f, 0.56f, 0.55f, 0.53f, roughness = 0.84f)
            // Twin steel A-frame inclined legs along left & right rails
            for (rSign in floatArrayOf(-0.62f, 0.62f)) {
                val rLat = tLat + rSign
                val fBaseX = bufPose.x + bufPose.rightX * rLat + bufPose.fwdX * 1.15f
                val fBaseZ = bufPose.z + bufPose.rightZ * rLat + bufPose.fwdZ * 1.15f
                val rBaseX = bufPose.x + bufPose.rightX * rLat - bufPose.fwdX * 0.95f
                val rBaseZ = bufPose.z + bufPose.rightZ * rLat - bufPose.fwdZ * 0.95f
                val topX = bufPose.x + bufPose.rightX * rLat + bufPose.fwdX * 0.28f
                val topZ = bufPose.z + bufPose.rightZ * rLat + bufPose.fwdZ * 0.28f
                addPointToPointStrut(mb, fBaseX, bufPose.y + 0.12f, fBaseZ, topX, bufPose.y + 1.05f, topZ, 0.14f, 0.26f, 0.28f, 0.30f, roughness = 0.36f, matId = ShaderLibrary.MAT_METAL)
                addPointToPointStrut(mb, rBaseX, bufPose.y + 0.12f, rBaseZ, topX, bufPose.y + 1.05f, topZ, 0.14f, 0.26f, 0.28f, 0.30f, roughness = 0.36f, matId = ShaderLibrary.MAT_METAL)
            }
            // Bold yellow-black striped impact buffer beam + twin steel buffer discs facing east (+fwd)
            val beamX = bx + bufPose.fwdX * 0.34f
            val beamZ = bz + bufPose.fwdZ * 0.34f
            mb.addOrientedBox(beamX, bufPose.y + 0.98f, beamZ, bufPose.rightX, bufPose.rightZ, bufPose.fwdX, 0f, bufPose.fwdZ, 1.88f, 0.34f, 0.26f, 0.96f, 0.78f, 0.10f, roughness = 0.42f)
            mb.addOrientedBox(beamX, bufPose.y + 0.98f, beamZ, bufPose.rightX, bufPose.rightZ, bufPose.fwdX, 0f, bufPose.fwdZ, 0.56f, 0.36f, 0.28f, 0.12f, 0.13f, 0.15f, roughness = 0.48f)
            for (bSign in floatArrayOf(-0.62f, 0.62f)) {
                mb.addOrientedBox(
                    beamX + bufPose.rightX * bSign + bufPose.fwdX * 0.22f, bufPose.y + 0.98f, beamZ + bufPose.rightZ * bSign + bufPose.fwdZ * 0.22f,
                    bufPose.rightX, bufPose.rightZ, bufPose.fwdX, 0f, bufPose.fwdZ,
                    0.34f, 0.34f, 0.16f, 0.20f, 0.22f, 0.25f, roughness = 0.32f, matId = ShaderLibrary.MAT_METAL
                )
            }
            // Glowing red terminal stop beacon lamp on top of every buffer stop!
            mb.addOrientedBox(beamX, bufPose.y + 1.38f, beamZ, bufPose.rightX, bufPose.rightZ, bufPose.fwdX, 0f, bufPose.fwdZ, 0.10f, 0.44f, 0.10f, 0.24f, 0.26f, 0.28f, roughness = 0.35f, matId = ShaderLibrary.MAT_METAL)
            mb.addBox(beamX + bufPose.fwdX * 0.08f, bufPose.y + 1.56f, beamZ + bufPose.fwdZ * 0.08f, 0.24f, 0.24f, 0.22f, 1.0f, 0.14f, 0.12f, emissive = 1.0f)
        }

        // === 4. TRANSVERSE GRAND BARREL-VAULTED ART DECO CONCOURSE HALL (HALL UTAMA BEOS) ===
        // Anchor local straight coordinate helper at bufPose (s = -168.5f, strictly straight & level!)
        fun wx(sOffset: Float, lat: Float) = bufPose.x + bufPose.fwdX * sOffset + bufPose.rightX * lat
        fun wz(sOffset: Float, lat: Float) = bufPose.z + bufPose.fwdZ * sOffset + bufPose.rightZ * lat
        val baseY = bufPose.y

        // Transverse span covers all 10 tracks from North Wing (-35.6m) to South Wing (+31.8m) -> 67.4m wide!
        val hallNorthLat = -35.6f
        val hallSouthLat = 31.8f
        val hallMidLat = (hallNorthLat + hallSouthLat) * 0.5f // -1.90f
        val hallWidth = hallSouthLat - hallNorthLat            // 67.4f

        // Vault runs perpendicular across platforms: sOff from -4.0m (East wall, s=-172.5) to -34.0m (West wall, s=-202.5)
        val vaultEastOff = -4.0f
        val vaultWestOff = -34.0f
        val vaultMidOff = (vaultEastOff + vaultWestOff) * 0.5f // -19.0f
        val vaultHalfChord = (vaultEastOff - vaultWestOff) * 0.5f // 15.0f
        val vaultSpringY = 8.0f
        val vaultRise = 10.6f // Soaring crown at +18.6m above rail level!

        // Grand Heritage Concourse Floor Deck (seamless flush connection with all 6 platform decks at y = +1.0m!)
        mb.addOrientedBox(
            wx(-19.5f, hallMidLat), baseY + 0.48f, wz(-19.5f, hallMidLat),
            bufPose.rightX, bufPose.rightZ, bufPose.fwdX, 0f, bufPose.fwdZ,
            hallWidth + 1.0f, 1.02f, 36.5f,
            0.86f, 0.83f, 0.76f, roughness = 0.55f, matId = ShaderLibrary.MAT_PLATFORM_TILE
        )
        // Heritage decorative dark-terracotta tiled concourse walkway border strip
        mb.addOrientedBox(
            wx(-19.0f, hallMidLat), baseY + 1.01f, wz(-19.0f, hallMidLat),
            bufPose.rightX, bufPose.rightZ, bufPose.fwdX, 0f, bufPose.fwdZ,
            hallWidth - 4.0f, 0.03f, 2.2f,
            0.54f, 0.28f, 0.20f, roughness = 0.48f
        )

        // A) Soaring Double-Sided Ribbed Concrete Barrel Vault Shell + Skylight Rib Panels
        val vaultArchSegs = 12
        val ribCount = 10
        val ribStepLat = hallWidth / ribCount
        val shellThick = 0.55f

        for (rIdx in 0..ribCount) {
            val lat0 = hallNorthLat + rIdx * ribStepLat
            val lat1 = min(hallSouthLat, lat0 + ribStepLat)

            // Interior & Exterior heavy Art Deco Concrete Vault Ribs every ~6.7m
            for (seg in 0 until vaultArchSegs) {
                val a0 = (PI * seg / vaultArchSegs).toFloat()
                val a1 = (PI * (seg + 1) / vaultArchSegs).toFloat()
                val aMid = (a0 + a1) * 0.5f

                // Outer arch coordinates
                val off0 = vaultMidOff + cos(a0) * vaultHalfChord
                val y0 = baseY + vaultSpringY + sin(a0) * vaultRise
                val off1 = vaultMidOff + cos(a1) * vaultHalfChord
                val y1 = baseY + vaultSpringY + sin(a1) * vaultRise

                // Inner ceiling arch coordinates (offset inward toward hall interior)
                val inOff0 = vaultMidOff + cos(a0) * (vaultHalfChord - shellThick)
                val inY0 = baseY + vaultSpringY + sin(a0) * (vaultRise - shellThick)
                val inOff1 = vaultMidOff + cos(a1) * (vaultHalfChord - shellThick)
                val inY1 = baseY + vaultSpringY + sin(a1) * (vaultRise - shellThick)

                // Protruding Art Deco concrete arch rib beam inside the hall
                val ribOff0 = vaultMidOff + cos(a0) * (vaultHalfChord - shellThick - 0.38f)
                val ribY0 = baseY + vaultSpringY + sin(a0) * (vaultRise - shellThick - 0.38f)
                val ribOff1 = vaultMidOff + cos(a1) * (vaultHalfChord - shellThick - 0.38f)
                val ribY1 = baseY + vaultSpringY + sin(a1) * (vaultRise - shellThick - 0.38f)
                addPointToPointStrut(
                    mb,
                    wx(ribOff0, lat0), ribY0, wz(ribOff0, lat0),
                    wx(ribOff1, lat0), ribY1, wz(ribOff1, lat0),
                    0.58f, 0.90f, 0.87f, 0.78f, roughness = 0.62f
                )

                // Vault shell bay panels between lat0 and lat1 (BOTH outer roof & inner illuminated ceiling!)
                if (rIdx < ribCount) {
                    val isClerestoryGlass = (seg == 2 || seg == 9)
                    // Outer weathered Art Deco concrete / clerestory skylight roof
                    val outR = if (isClerestoryGlass) 0.52f else 0.78f
                    val outG = if (isClerestoryGlass) 0.64f else 0.76f
                    val outB = if (isClerestoryGlass) 0.72f else 0.70f
                    val outMat = if (isClerestoryGlass) ShaderLibrary.MAT_GLASS else ShaderLibrary.MAT_CONCRETE
                    mb.addQuad(
                        wx(off0, lat0), y0, wz(off0, lat0),
                        wx(off1, lat0), y1, wz(off1, lat0),
                        wx(off1, lat1), y1, wz(off1, lat1),
                        wx(off0, lat1), y0, wz(off0, lat1),
                        outR, outG, outB,
                        emissive = if (isClerestoryGlass) (if (isNightLit) 0.38f else 0.24f) else 0f,
                        roughness = if (isClerestoryGlass) 0.14f else 0.74f,
                        matId = outMat
                    )

                    // Inner warm-cream ribbed coffered concourse ceiling (normal facing DOWN into hall!)
                    val inEmissive = when {
                        isClerestoryGlass -> if (isNightLit) 0.35f else 0.52f
                        isNightLit -> 0.24f
                        else -> 0.10f
                    }
                    val inR = if (isClerestoryGlass) 0.76f else 0.94f
                    val inG = if (isClerestoryGlass) 0.86f else 0.91f
                    val inB = if (isClerestoryGlass) 0.92f else 0.83f
                    mb.addQuad(
                        wx(inOff0, lat0), inY0, wz(inOff0, lat0),
                        wx(inOff0, lat1), inY0, wz(inOff0, lat1),
                        wx(inOff1, lat1), inY1, wz(inOff1, lat1),
                        wx(inOff1, lat0), inY1, wz(inOff1, lat0),
                        inR, inG, inB,
                        emissive = inEmissive,
                        roughness = if (isClerestoryGlass) 0.16f else 0.64f,
                        matId = if (isClerestoryGlass) ShaderLibrary.MAT_GLASS else ShaderLibrary.MAT_CONCRETE
                    )

                    // Horizontal cream concrete purlin ridge along the center vault crown
                    if (seg == vaultArchSegs / 2 && aMid > 0f) {
                        mb.addOrientedBox(
                            wx(vaultMidOff, (lat0 + lat1) * 0.5f), baseY + vaultSpringY + vaultRise - shellThick - 0.16f, wz(vaultMidOff, (lat0 + lat1) * 0.5f),
                            bufPose.rightX, bufPose.rightZ, bufPose.fwdX, 0f, bufPose.fwdZ,
                            ribStepLat, 0.36f, 0.62f, 0.89f, 0.86f, 0.77f, roughness = 0.64f
                        )
                    }
                }
            }

            // Hanging Art Deco Heritage Brass-and-Opal Globe Chandeliers inside Hall Utama Beos!
            if (rIdx in 1 until ribCount) {
                val cLat = lat0
                for (cOff in floatArrayOf(-12.5f, -25.5f)) {
                    val cx = wx(cOff, cLat)
                    val cz = wz(cOff, cLat)
                    // Suspension rod from vault down to y = 11.4m
                    mb.addVerticalCylinder(cx, baseY + 11.4f, cz, 0.055f, 0.055f, 6.2f, 6, 0.24f, 0.22f, 0.18f, roughness = 0.32f, matId = ShaderLibrary.MAT_METAL)
                    // Art Deco brass finial ring + glowing warm opal glass globe!
                    mb.addVerticalCylinder(cx, baseY + 11.45f, cz, 0.42f, 0.20f, 0.25f, 8, 0.78f, 0.64f, 0.28f, roughness = 0.26f, matId = ShaderLibrary.MAT_METAL)
                    mb.addVerticalCylinder(cx, baseY + 10.75f, cz, 0.44f, 0.44f, 0.72f, 8, 1.0f, 0.94f, 0.76f, emissive = if (isNightLit) 1.0f else 0.58f, roughness = 0.18f)
                }
            }
        }

        // B) East Platform-Facing Concourse Colonnade Wall (sOff = -4.0m) with Open Portals + Teal Ceramic Dado + Transom Glass!
        // Upper lintel beam & Art Deco terracotta/cream cornice spanning across all platforms (y = 5.4m .. 8.2m)
        mb.addOrientedBox(
            wx(vaultEastOff, hallMidLat), baseY + 6.95f, wz(vaultEastOff, hallMidLat),
            bufPose.rightX, bufPose.rightZ, bufPose.fwdX, 0f, bufPose.fwdZ,
            hallWidth, 2.70f, 1.15f,
            0.93f, 0.90f, 0.82f, roughness = 0.60f
        )
        // Gridded dark-bronze clerestory glass transom strip along platform-facing concourse facade
        mb.addOrientedBox(
            wx(vaultEastOff + 0.08f, hallMidLat), baseY + 6.70f, wz(vaultEastOff + 0.08f, hallMidLat),
            bufPose.rightX, bufPose.rightZ, bufPose.fwdX, 0f, bufPose.fwdZ,
            hallWidth - 3.0f, 1.45f, 1.25f,
            0.16f, 0.30f, 0.34f, emissive = if (isNightLit) 0.70f else 0.16f, roughness = 0.10f, matId = ShaderLibrary.MAT_GLASS
        )
        // Bold Art Deco cream & dark-green projecting cornice trim at vault spring line
        mb.addOrientedBox(
            wx(vaultEastOff + 0.45f, hallMidLat), baseY + 8.15f, wz(vaultEastOff + 0.45f, hallMidLat),
            bufPose.rightX, bufPose.rightZ, bufPose.fwdX, 0f, bufPose.fwdZ,
            hallWidth + 0.8f, 0.48f, 1.65f,
            0.95f, 0.92f, 0.84f, roughness = 0.56f
        )
        // Monumental Art Deco piers framing open concourse portals directly onto EVERY platform!
        val eastPierLats = floatArrayOf(-35.2f, -26.0f, -14.0f, -1.95f, 10.15f, 22.05f, 31.4f)
        for (pLat in eastPierLats) {
            val px = wx(vaultEastOff, pLat)
            val pz = wz(vaultEastOff, pLat)
            // Lower Iconic Beos Dark Teal-Green Glazed Ceramic Wainscoting (Dado) y = 1.0..3.4m!
            mb.addOrientedBox(px, baseY + 2.20f, pz, bufPose.rightX, bufPose.rightZ, bufPose.fwdX, 0f, bufPose.fwdZ, 2.30f, 2.40f, 1.35f, 0.11f, 0.34f, 0.31f, roughness = 0.24f)
            // Upper Cream Art Deco Fluted Column Pier y = 3.4..8.0m
            mb.addOrientedBox(px, baseY + 5.70f, pz, bufPose.rightX, bufPose.rightZ, bufPose.fwdX, 0f, bufPose.fwdZ, 2.15f, 4.60f, 1.25f, 0.93f, 0.90f, 0.82f, roughness = 0.58f)
        }

        // KAI Commuter E-Ticketing Tap-In / Tap-Out Gate Bank inside Concourse Hall (sOff = -9.5m)
        var gateLat = -24.0f
        while (gateLat <= 20.0f) {
            // Leave central walking aisle clear around hallMidLat
            if (abs(gateLat - hallMidLat) > 1.2f) {
                val gx = wx(-9.5f, gateLat)
                val gz = wz(-9.5f, gateLat)
                // Metallic stainless gate pedestal + KAI red side panel + glowing green card tap top!
                mb.addOrientedBox(gx, baseY + 1.50f, gz, bufPose.rightX, bufPose.rightZ, bufPose.fwdX, 0f, bufPose.fwdZ, 0.28f, 1.02f, 1.45f, 0.80f, 0.83f, 0.86f, roughness = 0.28f, matId = ShaderLibrary.MAT_METAL)
                mb.addOrientedBox(gx, baseY + 1.55f, gz, bufPose.rightX, bufPose.rightZ, bufPose.fwdX, 0f, bufPose.fwdZ, 0.31f, 0.36f, 1.20f, 0.84f, 0.14f, 0.18f, roughness = 0.35f)
                mb.addBox(gx + bufPose.fwdX * 0.55f, baseY + 2.02f, gz + bufPose.fwdZ * 0.55f, 0.18f, 0.06f, 0.18f, 0.16f, 0.94f, 0.42f, emissive = 0.95f)
            }
            gateLat += 1.45f
        }

        // C) Monumental North & South Semi-Circular Gridded-Glass Lunette End-Walls closing the Transverse Barrel Vault!
        for (endLat in floatArrayOf(hallNorthLat, hallSouthLat)) {
            // Lower solid cream wall + interior dark teal-green ceramic dado
            mb.addOrientedBox(
                wx(vaultMidOff, endLat), baseY + 4.5f, wz(vaultMidOff, endLat),
                bufPose.rightX, bufPose.rightZ, bufPose.fwdX, 0f, bufPose.fwdZ,
                1.10f, 7.1f, 30.2f, 0.92f, 0.89f, 0.80f, roughness = 0.62f
            )
            val dadoShift = if (endLat < 0) 0.58f else -0.58f
            mb.addOrientedBox(
                wx(vaultMidOff, endLat + dadoShift), baseY + 2.2f, wz(vaultMidOff, endLat + dadoShift),
                bufPose.rightX, bufPose.rightZ, bufPose.fwdX, 0f, bufPose.fwdZ,
                0.14f, 2.4f, 29.0f, 0.11f, 0.34f, 0.31f, roughness = 0.24f
            )
            // Iconic stepped semi-circular Art Deco gridded glass lunette arch filling y = 8.0m .. 18.2m!
            val lunetteCols = 9
            for (c in 0 until lunetteCols) {
                val u = (c + 0.5f) / lunetteCols // 0..1
                val a = (PI * u).toFloat()
                val off = vaultMidOff + cos(a) * (vaultHalfChord - 0.6f)
                val colH = (sin(a) * (vaultRise - 0.6f)).coerceAtLeast(1.2f)
                val sliceLen = (29.2f / lunetteCols)
                // Glass pane
                mb.addOrientedBox(
                    wx(off, endLat), baseY + vaultSpringY + colH * 0.5f, wz(off, endLat),
                    bufPose.rightX, bufPose.rightZ, bufPose.fwdX, 0f, bufPose.fwdZ,
                    0.35f, colH, sliceLen - 0.24f,
                    0.22f, 0.38f, 0.44f, emissive = if (isNightLit) 0.72f else 0.22f, roughness = 0.10f, matId = ShaderLibrary.MAT_GLASS
                )
                // Vertical Art Deco cream concrete fin mullion dividing lunette panes
                mb.addOrientedBox(
                    wx(off + sliceLen * 0.48f, endLat), baseY + vaultSpringY + colH * 0.5f, wz(off + sliceLen * 0.48f, endLat),
                    bufPose.rightX, bufPose.rightZ, bufPose.fwdX, 0f, bufPose.fwdZ,
                    0.78f, colH + 0.2f, 0.36f, 0.93f, 0.90f, 0.82f, roughness = 0.60f
                )
            }
        }

        // === 5. ICONIC STEPPED ART DECO WEST MAIN ENTRANCE FACADE & FLANKING COLONIAL WINGS (sOff = -34m .. -46m) ===
        val facadeOff = -36.5f
        // Central Monumental Stepped Art Deco Entry Pavilion (24m wide centered on hallMidLat)
        mb.addOrientedBox(
            wx(facadeOff, hallMidLat), baseY + 13.8f, wz(facadeOff, hallMidLat),
            bufPose.rightX, bufPose.rightZ, bufPose.fwdX, 0f, bufPose.fwdZ,
            24.0f, 11.4f, 5.4f, 0.94f, 0.91f, 0.83f, roughness = 0.58f
        )
        // Stepped Art Deco Crown Parapet rising majestically to +20.8m!
        mb.addOrientedBox(
            wx(facadeOff - 0.5f, hallMidLat), baseY + 20.1f, wz(facadeOff - 0.5f, hallMidLat),
            bufPose.rightX, bufPose.rightZ, bufPose.fwdX, 0f, bufPose.fwdZ,
            15.6f, 2.2f, 4.6f, 0.95f, 0.92f, 0.85f, roughness = 0.56f
        )
        mb.addOrientedBox(
            wx(facadeOff - 0.5f, hallMidLat), baseY + 21.6f, wz(facadeOff - 0.5f, hallMidLat),
            bufPose.rightX, bufPose.rightZ, bufPose.fwdX, 0f, bufPose.fwdZ,
            8.4f, 1.4f, 3.8f, 0.95f, 0.92f, 0.85f, roughness = 0.56f
        )
        // Twin Iconic Stepped Art Deco Corner Turret Piers flanking the central entrance!
        for (tSign in floatArrayOf(-1f, 1f)) {
            val tLat = hallMidLat + tSign * 12.6f
            mb.addOrientedBox(wx(facadeOff - 1.2f, tLat), baseY + 10.6f, wz(facadeOff - 1.2f, tLat), bufPose.rightX, bufPose.rightZ, bufPose.fwdX, 0f, bufPose.fwdZ, 3.6f, 21.2f, 6.2f, 0.93f, 0.90f, 0.81f, roughness = 0.58f)
            mb.addOrientedBox(wx(facadeOff - 1.2f, tLat), baseY + 21.8f, wz(facadeOff - 1.2f, tLat), bufPose.rightX, bufPose.rightZ, bufPose.fwdX, 0f, bufPose.fwdZ, 2.5f, 1.6f, 4.6f, 0.74f, 0.30f, 0.18f, roughness = 0.72f)
            // Vertical dark-green Art Deco recessed slot window on turret face
            mb.addOrientedBox(wx(facadeOff - 4.32f, tLat), baseY + 12.2f, wz(facadeOff - 4.32f, tLat), bufPose.rightX, bufPose.rightZ, bufPose.fwdX, 0f, bufPose.fwdZ, 0.85f, 12.4f, 0.25f, 0.14f, 0.28f, 0.28f, emissive = if (isNightLit) 0.55f else 0.08f, roughness = 0.14f, matId = ShaderLibrary.MAT_GLASS)
        }
        // 3 Grand Recessed Entrance Portals + Tall Upper Clerestory Fin Windows + Heritage Station Clock
        for (pIdx in -1..1) {
            val pLat = hallMidLat + pIdx * 6.8f
            // Warm recessed grand entrance doorway opening
            mb.addOrientedBox(wx(facadeOff - 2.2f, pLat), baseY + 3.7f, wz(facadeOff - 2.2f, pLat), bufPose.rightX, bufPose.rightZ, bufPose.fwdX, 0f, bufPose.fwdZ, 4.4f, 6.6f, 1.2f, 0.18f, 0.24f, 0.26f, emissive = if (isNightLit) 0.82f else 0.25f, roughness = 0.14f, matId = ShaderLibrary.MAT_GLASS)
            // Upper tall Art Deco vertical stained/gridded window panel
            mb.addOrientedBox(wx(facadeOff - 2.75f, pLat), baseY + 12.2f, wz(facadeOff - 2.75f, pLat), bufPose.rightX, bufPose.rightZ, bufPose.fwdX, 0f, bufPose.fwdZ, 4.2f, 6.2f, 0.28f, 0.18f, 0.34f, 0.42f, emissive = if (isNightLit) 0.72f else 0.14f, roughness = 0.10f, matId = ShaderLibrary.MAT_GLASS)
            // Cream masonry pier between entrance portals
            if (pIdx < 1) {
                val mLat = pLat + 3.4f
                mb.addOrientedBox(wx(facadeOff - 1.6f, mLat), baseY + 4.1f, wz(facadeOff - 1.6f, mLat), bufPose.rightX, bufPose.rightZ, bufPose.fwdX, 0f, bufPose.fwdZ, 2.2f, 8.2f, 4.2f, 0.94f, 0.91f, 0.83f, roughness = 0.58f)
            }
        }
        // Circular Illuminated Heritage Station Clock centered on West Art Deco Crown with dark bronze hands!
        mb.addOrientedBox(wx(facadeOff - 2.95f, hallMidLat), baseY + 17.6f, wz(facadeOff - 2.95f, hallMidLat), bufPose.rightX, bufPose.rightZ, bufPose.fwdX, 0f, bufPose.fwdZ, 2.4f, 2.4f, 0.36f, 0.18f, 0.22f, 0.22f, roughness = 0.35f, matId = ShaderLibrary.MAT_METAL)
        mb.addOrientedBox(wx(facadeOff - 3.16f, hallMidLat), baseY + 17.6f, wz(facadeOff - 3.16f, hallMidLat), bufPose.rightX, bufPose.rightZ, bufPose.fwdX, 0f, bufPose.fwdZ, 1.95f, 1.95f, 0.12f, 1.0f, 0.96f, 0.84f, emissive = if (isNightLit) 1.0f else 0.42f)
        // Clock hour & minute hands + center hub
        mb.addOrientedBox(wx(facadeOff - 3.24f, hallMidLat + 0.28f), baseY + 17.55f, wz(facadeOff - 3.24f, hallMidLat + 0.28f), bufPose.rightX, bufPose.rightZ, bufPose.fwdX, 0f, bufPose.fwdZ, 0.62f, 0.11f, 0.08f, 0.12f, 0.14f, 0.16f, roughness = 0.35f)
        mb.addOrientedBox(wx(facadeOff - 3.24f, hallMidLat - 0.12f), baseY + 17.92f, wz(facadeOff - 3.24f, hallMidLat - 0.12f), bufPose.rightX, bufPose.rightZ, bufPose.fwdX, 0f, bufPose.fwdZ, 0.11f, 0.78f, 0.08f, 0.12f, 0.14f, 0.16f, roughness = 0.35f)

        // Projecting Art Deco Concrete Main Entrance Canopy + Grand Granite Front Steps down to Kota Tua Plaza!
        mb.addOrientedBox(wx(facadeOff - 5.2f, hallMidLat), baseY + 5.25f, wz(facadeOff - 5.2f, hallMidLat), bufPose.rightX, bufPose.rightZ, bufPose.fwdX, 0f, bufPose.fwdZ, 22.8f, 0.55f, 5.2f, 0.91f, 0.88f, 0.80f, roughness = 0.58f)
        mb.addOrientedBox(wx(facadeOff - 7.82f, hallMidLat), baseY + 5.25f, wz(facadeOff - 7.82f, hallMidLat), bufPose.rightX, bufPose.rightZ, bufPose.fwdX, 0f, bufPose.fwdZ, 22.9f, 0.26f, 0.18f, 0.12f, 0.34f, 0.30f, roughness = 0.35f)
        for (stepIdx in 0 until 4) {
            val stepY = baseY + 0.72f - stepIdx * 0.28f
            val stepOff = facadeOff - 4.2f - stepIdx * 0.85f
            mb.addOrientedBox(wx(stepOff, hallMidLat), stepY, wz(stepOff, hallMidLat), bufPose.rightX, bufPose.rightZ, bufPose.fwdX, 0f, bufPose.fwdZ, 22.0f + stepIdx * 1.0f, 0.28f, 0.90f, 0.74f, 0.72f, 0.68f, roughness = 0.72f)
        }

        // Flanking 2-Story Dutch Colonial Wing Buildings (North & South of main pavilion + extending along station flanks!)
        for (wSign in floatArrayOf(-1f, 1f)) {
            val wingLat = if (wSign < 0) -25.2f else 21.4f
            // West-facing colonial wing flanking the Art Deco entrance (shifted slightly west so roof stays clear of lunettes!)
            mb.addOrientedBox(wx(facadeOff - 1.4f, wingLat), baseY + 4.8f, wz(facadeOff - 1.4f, wingLat), bufPose.rightX, bufPose.rightZ, bufPose.fwdX, 0f, bufPose.fwdZ, 21.0f, 9.6f, 6.8f, 0.93f, 0.90f, 0.82f, roughness = 0.62f)
            mb.addHippedRoof(wx(facadeOff - 1.4f, wingLat), baseY + 9.6f, wz(facadeOff - 1.4f, wingLat), bufPose.rightX, bufPose.rightZ, bufPose.fwdX, bufPose.fwdZ, 22.2f, 7.8f, 3.4f, 0.74f, 0.29f, 0.16f)
            // Colonial double-tier dark-green framed windows & molding cornice along West Wing facade!
            mb.addOrientedBox(wx(facadeOff - 4.9f, wingLat), baseY + 4.85f, wz(facadeOff - 4.9f, wingLat), bufPose.rightX, bufPose.rightZ, bufPose.fwdX, 0f, bufPose.fwdZ, 21.3f, 0.34f, 0.32f, 0.95f, 0.92f, 0.84f, roughness = 0.56f)
            for (winIdx in -2..2) {
                val wLat = wingLat + winIdx * 3.6f
                // Upper & lower Dutch colonial arched-feel shuttered windows
                mb.addOrientedBox(wx(facadeOff - 4.85f, wLat), baseY + 7.2f, wz(facadeOff - 4.85f, wLat), bufPose.rightX, bufPose.rightZ, bufPose.fwdX, 0f, bufPose.fwdZ, 1.75f, 2.55f, 0.22f, 0.14f, 0.30f, 0.30f, emissive = if (isNightLit) 0.65f else 0.12f, roughness = 0.14f, matId = ShaderLibrary.MAT_GLASS)
                mb.addOrientedBox(wx(facadeOff - 4.85f, wLat), baseY + 2.6f, wz(facadeOff - 4.85f, wLat), bufPose.rightX, bufPose.rightZ, bufPose.fwdX, 0f, bufPose.fwdZ, 1.75f, 2.55f, 0.22f, 0.14f, 0.30f, 0.30f, emissive = if (isNightLit) 0.65f else 0.12f, roughness = 0.14f, matId = ShaderLibrary.MAT_GLASS)
            }
            // Long 2-story Dutch colonial station office/ticketing wings bordering Jl. Lada Dalam (North) & Jl. Pantura (South)
            val sideWingLat = if (wSign < 0) -36.2f else 32.4f
            mb.addOrientedBox(wx(46f, sideWingLat), baseY + 4.4f, wz(46f, sideWingLat), bufPose.rightX, bufPose.rightZ, bufPose.fwdX, 0f, bufPose.fwdZ, 6.2f, 8.8f, 102f, 0.92f, 0.89f, 0.81f, roughness = 0.64f)
            mb.addHippedRoof(wx(46f, sideWingLat), baseY + 8.8f, wz(46f, sideWingLat), bufPose.rightX, bufPose.rightZ, bufPose.fwdX, bufPose.fwdZ, 7.8f, 104f, 3.0f, 0.74f, 0.29f, 0.16f)
            // Heritage dark-green colonnade window strips along side wings
            mb.addOrientedBox(wx(46f, sideWingLat + (if (wSign < 0) 3.16f else -3.16f)), baseY + 5.6f, wz(46f, sideWingLat + (if (wSign < 0) 3.16f else -3.16f)), bufPose.rightX, bufPose.rightZ, bufPose.fwdX, 0f, bufPose.fwdZ, 0.18f, 2.2f, 94f, 0.14f, 0.30f, 0.28f, emissive = if (isNightLit) 0.55f else 0.08f, roughness = 0.14f, matId = ShaderLibrary.MAT_GLASS)
        }

        // === 6. KOTA TUA FRONT PLAZA, ROYAL PALMS & HALTE TRANSJAKARTA STASIUN KOTA (sOff = -44m .. -80m) ===
        // Andesite/cobblestone front pedestrian plaza
        mb.addOrientedBox(wx(-62f, hallMidLat), baseY - 0.36f, wz(-62f, hallMidLat), bufPose.rightX, bufPose.rightZ, bufPose.fwdX, 0f, bufPose.fwdZ, 92f, 0.14f, 38f, 0.56f, 0.54f, 0.50f, roughness = 0.78f, matId = ShaderLibrary.MAT_PLATFORM_TILE)
        // Jl. Stasiun Kota arterial asphalt road across front plaza
        mb.addOrientedBox(wx(-74f, hallMidLat), baseY - 0.32f, wz(-74f, hallMidLat), bufPose.rightX, bufPose.rightZ, bufPose.fwdX, 0f, bufPose.fwdZ, 110f, 0.10f, 13f, 0.21f, 0.22f, 0.25f, roughness = 0.86f)
        // Ornamental Royal Palms & colonial lamp posts framing the Art Deco facade!
        for (pLat in floatArrayOf(-26f, -16f, 12f, 22f)) {
            mb.addPalmTree(wx(-54f, pLat), baseY - 0.30f, wz(-54f, pLat), 9.5f, pLat * 0.2f)
            mb.addVerticalCylinder(wx(-49f, pLat + 2.5f), baseY - 0.30f, wz(-49f, pLat + 2.5f), 0.10f, 0.07f, 4.6f, 6, 0.16f, 0.18f, 0.20f, roughness = 0.36f, matId = ShaderLibrary.MAT_METAL)
            mb.addBox(wx(-49f, pLat + 2.5f), baseY + 4.45f, wz(-49f, pLat + 2.5f), 0.42f, 0.42f, 0.42f, 1.0f, 0.92f, 0.72f, emissive = if (isNightLit) 1.0f else 0.32f)
        }
        // Iconic Halte TransJakarta Stasiun Kota (Corridor 1 blue-white shelter on front street!)
        mb.addOrientedBox(wx(-68f, hallMidLat), baseY + 3.45f, wz(-68f, hallMidLat), bufPose.rightX, bufPose.rightZ, bufPose.fwdX, 0f, bufPose.fwdZ, 28f, 0.32f, 4.8f, 0.92f, 0.94f, 0.96f, roughness = 0.34f, matId = ShaderLibrary.MAT_METAL)
        mb.addOrientedBox(wx(-68f, hallMidLat), baseY + 3.18f, wz(-68f, hallMidLat), bufPose.rightX, bufPose.rightZ, bufPose.fwdX, 0f, bufPose.fwdZ, 28.2f, 0.30f, 4.9f, 0.10f, 0.42f, 0.84f, emissive = if (isNightLit) 0.55f else 0.10f)
        mb.addOrientedBox(wx(-68f, hallMidLat), baseY + 0.32f, wz(-68f, hallMidLat), bufPose.rightX, bufPose.rightZ, bufPose.fwdX, 0f, bufPose.fwdZ, 26f, 1.05f, 3.6f, 0.76f, 0.78f, 0.82f, roughness = 0.65f)

        // === 7. EASTERN SWITCH THROAT (EMPLASEMEN TIMUR), CONVERGING BAY TURNOUTS & RUMAH SINYAL T1 ===
        val throatStart = hallEnd
        val throatEnd = hallEnd + 175f
        val throatSteps = 8
        val tStepLen = (throatEnd - throatStart) / throatSteps
        for (k in 0 until throatSteps) {
            val s0 = throatStart + k * tStepLen
            val s1 = s0 + tStepLen
            val u0 = k.toFloat() / throatSteps
            val u1 = (k + 1).toFloat() / throatSteps
            val p0 = TrackSpline.sample(s0)
            val p1 = TrackSpline.sample(s1)

            val leftApron0 = -32f + u0 * 24f
            val rightApron0 = 26f - u0 * 20f
            addStripQuad(mb, p0, p1, leftApron0, rightApron0, -0.14f, -0.14f, 0.39f, 0.37f, 0.34f, roughness = 0.94f, matId = ShaderLibrary.MAT_BALLAST)

            for (srcLat in extraTrackLats) {
                val targetLat = when {
                    srcLat > 0f -> 0f
                    srcLat >= -16.5f -> ONCOMING_TRACK_LATERAL
                    else -> -12.1f
                }
                val lat0 = srcLat + (targetLat - srcLat) * (u0 * u0)
                val lat1 = srcLat + (targetLat - srcLat) * (u1 * u1)
                for (rs in floatArrayOf(-RAIL_HALF_GAUGE, RAIL_HALF_GAUGE)) {
                    val x0L = p0.x + p0.rightX * (lat0 + rs - 0.045f); val z0L = p0.z + p0.rightZ * (lat0 + rs - 0.045f)
                    val x0R = p0.x + p0.rightX * (lat0 + rs + 0.045f); val z0R = p0.z + p0.rightZ * (lat0 + rs + 0.045f)
                    val x1R = p1.x + p1.rightX * (lat1 + rs + 0.045f); val z1R = p1.z + p1.rightZ * (lat1 + rs + 0.045f)
                    val x1L = p1.x + p1.rightX * (lat1 + rs - 0.045f); val z1L = p1.z + p1.rightZ * (lat1 + rs - 0.045f)
                    mb.addQuad(x0L, p0.y + 0.092f, z0L, x0R, p0.y + 0.092f, z0R, x1R, p1.y + 0.092f, z1R, x1L, p1.y + 0.092f, z1L, 0.82f, 0.85f, 0.90f, roughness = 0.16f, matId = ShaderLibrary.MAT_METAL)
                }
            }
        }

        // Wide Multi-Track Steel LAA Yard Catenary Portal Bridges spanning Emplasemen Timur!
        for (gS in floatArrayOf(42f, 92f, 142f)) {
            val gPose = TrackSpline.sample(gS)
            val spanHalf = if (gS < 60f) 24f else if (gS < 110f) 17f else 11f
            val midLat = -2.0f
            for (sideSign in floatArrayOf(-1f, 1f)) {
                val mLat = midLat + sideSign * spanHalf
                mb.addOrientedBox(gPose.x + gPose.rightX * mLat, gPose.y + 3.8f, gPose.z + gPose.rightZ * mLat, gPose.rightX, gPose.rightZ, gPose.fwdX, 0f, gPose.fwdZ, 0.36f, 7.6f, 0.36f, 0.42f, 0.46f, 0.50f, roughness = 0.34f, matId = ShaderLibrary.MAT_METAL)
            }
            mb.addOrientedBox(gPose.x + gPose.rightX * midLat, gPose.y + 7.25f, gPose.z + gPose.rightZ * midLat, gPose.rightX, gPose.rightZ, gPose.fwdX, 0f, gPose.fwdZ, spanHalf * 2f + 0.6f, 0.30f, 0.32f, 0.46f, 0.50f, 0.54f, roughness = 0.34f, matId = ShaderLibrary.MAT_METAL)
            mb.addOrientedBox(gPose.x + gPose.rightX * midLat, gPose.y + 6.45f, gPose.z + gPose.rightZ * midLat, gPose.rightX, gPose.rightZ, gPose.fwdX, 0f, gPose.fwdZ, spanHalf * 2f + 0.6f, 0.22f, 0.24f, 0.44f, 0.48f, 0.52f, roughness = 0.34f, matId = ShaderLibrary.MAT_METAL)
            for (tLat in floatArrayOf(0f, ONCOMING_TRACK_LATERAL)) {
                mb.addOrientedBox(gPose.x + gPose.rightX * tLat, gPose.y + 5.90f, gPose.z + gPose.rightZ * tLat, gPose.rightX, gPose.rightZ, gPose.fwdX, 0f, gPose.fwdZ, 0.08f, 1.05f, 0.08f, 0.44f, 0.48f, 0.52f, roughness = 0.30f, matId = ShaderLibrary.MAT_METAL)
            }
        }

        // Historic 2-Story Dutch Colonial RUMAH SINYAL T1 (North Signal Box watching the eastern switch yard!)
        val sigPose = TrackSpline.sample(64f)
        val sigX = sigPose.x + sigPose.rightX * -23.5f
        val sigZ = sigPose.z + sigPose.rightZ * -23.5f
        mb.addOrientedBox(sigX, sigPose.y + 1.75f, sigZ, sigPose.rightX, sigPose.rightZ, sigPose.fwdX, 0f, sigPose.fwdZ, 5.4f, 3.5f, 10.6f, 0.64f, 0.30f, 0.22f, roughness = 0.78f)
        mb.addOrientedBox(sigX, sigPose.y + 4.95f, sigZ, sigPose.rightX, sigPose.rightZ, sigPose.fwdX, 0f, sigPose.fwdZ, 5.8f, 3.0f, 11.0f, 0.93f, 0.90f, 0.82f, roughness = 0.60f)
        mb.addOrientedBox(sigX, sigPose.y + 5.15f, sigZ, sigPose.rightX, sigPose.rightZ, sigPose.fwdX, 0f, sigPose.fwdZ, 5.98f, 1.55f, 9.8f, 0.16f, 0.28f, 0.34f, emissive = if (isNightLit) 0.88f else 0.18f, roughness = 0.10f, matId = ShaderLibrary.MAT_GLASS)
        mb.addOrientedBox(sigX + sigPose.rightX * 3.15f, sigPose.y + 3.65f, sigZ + sigPose.rightZ * 3.15f, sigPose.rightX, sigPose.rightZ, sigPose.fwdX, 0f, sigPose.fwdZ, 0.75f, 0.95f, 10.4f, 0.16f, 0.32f, 0.26f, roughness = 0.42f, matId = ShaderLibrary.MAT_METAL)
        mb.addHippedRoof(sigX, sigPose.y + 6.45f, sigZ, sigPose.rightX, sigPose.rightZ, sigPose.fwdX, sigPose.fwdZ, 7.6f, 12.6f, 2.75f, 0.74f, 0.28f, 0.16f)

        // Flanking Kota Tua Perimeter Roads (Jl. Lada Dalam North & Jl. Pantura South) + Colonial Shophouses!
        for (k in 0 until 10) {
            val roadS = -150f + k * 34f
            val rPose = TrackSpline.sample(roadS)
            for (sideSign in floatArrayOf(-1f, 1f)) {
                val roadLat = if (sideSign < 0) -44.5f else 41.0f
                mb.addOrientedBox(rPose.x + rPose.rightX * roadLat, rPose.y - 0.34f, rPose.z + rPose.rightZ * roadLat, rPose.rightX, rPose.rightZ, rPose.fwdX, 0f, rPose.fwdZ, 9.5f, 0.10f, 34.4f, 0.22f, 0.23f, 0.26f, roughness = 0.86f)
                val shopLat = if (sideSign < 0) -56.5f else 53.0f
                val hVar = 8.5f + ((k * 3) % 4) * 1.8f
                mb.addOrientedBox(rPose.x + rPose.rightX * shopLat, rPose.y + hVar * 0.5f - 0.3f, rPose.z + rPose.rightZ * shopLat, rPose.rightX, rPose.rightZ, rPose.fwdX, 0f, rPose.fwdZ, 12.0f, hVar, 28.0f, 0.90f, 0.87f, 0.80f, roughness = 0.65f, matId = ShaderLibrary.MAT_BUILDING_FACADE)
                mb.addHippedRoof(rPose.x + rPose.rightX * shopLat, rPose.y + hVar - 0.3f, rPose.z + rPose.rightZ * shopLat, rPose.rightX, rPose.rightZ, rPose.fwdX, rPose.fwdZ, 13.4f, 29.0f, 3.0f, 0.72f, 0.28f, 0.16f)
            }
        }

        // === 8. COUPLED PARKED TRAINS ON ADJACENT BAY TRACKS (ZERO GAPS!) ===
        addStaticParkedKrl(mb, station.distanceMeters - 16f, 8.20f, carCount = 6, livery = ParkedTrainLivery.KRL_JR205)
        addStaticParkedKrl(mb, station.distanceMeters - 24f, -12.10f, carCount = 6, livery = ParkedTrainLivery.KRL_TM6000)
        addStaticParkedKrl(mb, station.distanceMeters - 36f, 20.10f, carCount = 5, livery = ParkedTrainLivery.KAI_INTERCITY)
        addStaticParkedKrl(mb, station.distanceMeters - 46f, -24.00f, carCount = 5, livery = ParkedTrainLivery.KRL_JR205)

        // === 9. AUTHENTIC JAKARTA KOTA HERITAGE SIGNAGE & HANGING PLATFORM TRACK BLADES ===
        customSigns += CustomSignInstance(
            kind = CustomSignKind.JAKK_FACADE_SIGN,
            distanceMeters = JAKK_BUFFER_STOP_S - 39.6f,
            lateralMeters = hallMidLat,
            heightMeters = 15.6f,
            width = 13.6f,
            height = 2.05f,
            yawOffsetDeg = 0f,
            alwaysEmissive = true
        )
        customSigns += CustomSignInstance(
            kind = CustomSignKind.JAKK_FACADE_SIGN,
            distanceMeters = JAKK_BUFFER_STOP_S - 3.20f,
            lateralMeters = hallMidLat,
            heightMeters = 7.45f,
            width = 11.8f,
            height = 1.75f,
            yawOffsetDeg = 180f,
            alwaysEmissive = true
        )
        customSigns += CustomSignInstance(
            kind = CustomSignKind.JAKK_CONCOURSE_PID,
            distanceMeters = JAKK_BUFFER_STOP_S - 3.18f,
            lateralMeters = hallMidLat,
            heightMeters = 4.95f,
            width = 6.8f,
            height = 1.95f,
            yawOffsetDeg = 180f,
            alwaysEmissive = true
        )
        customSigns += CustomSignInstance(
            kind = CustomSignKind.JAKK_CONCOURSE_PID,
            distanceMeters = JAKK_BUFFER_STOP_S - 32.5f,
            lateralMeters = hallMidLat,
            heightMeters = 5.45f,
            width = 8.2f,
            height = 2.35f,
            yawOffsetDeg = 180f,
            alwaysEmissive = true
        )

        // Hanging Double-Sided KAI Platform Track Signs (east face = 180 deg, west face = 0 deg so BOTH read left-to-right!)
        fun addHangingTrackSign(kind: CustomSignKind, sPos: Float, pLat: Float) {
            val sp = TrackSpline.sample(sPos)
            for (rodOff in floatArrayOf(-1.15f, 1.15f)) {
                mb.addVerticalCylinder(sp.x + sp.rightX * (pLat + rodOff), sp.y + 4.74f, sp.z + sp.rightZ * (pLat + rodOff), 0.035f, 0.035f, 0.78f, 5, 0.24f, 0.28f, 0.30f, roughness = 0.35f, matId = ShaderLibrary.MAT_METAL)
            }
            customSigns += CustomSignInstance(kind, sPos + 0.03f, pLat, 4.42f, 3.15f, 0.74f, yawOffsetDeg = 180f, alwaysEmissive = isNightLit)
            customSigns += CustomSignInstance(kind, sPos - 0.03f, pLat, 4.42f, 3.15f, 0.74f, yawOffsetDeg = 0f, alwaysEmissive = isNightLit)
        }
        for (sMark in floatArrayOf(-16f, -68f, -124f)) {
            addHangingTrackSign(CustomSignKind.JAKK_TRACK_BOGOR, sMark, 4.10f)
            addHangingTrackSign(CustomSignKind.JAKK_TRACK_PRIUK, sMark, -8.00f)
        }
        addHangingTrackSign(CustomSignKind.JAKK_TRACK_CIKARANG, -42f, 16.10f)
        addHangingTrackSign(CustomSignKind.JAKK_TRACK_CIKARANG, -110f, 16.10f)
    }

    /**
     * B02 STASIUN JAYAKARTA (Ultra-Detailed 1992 Elevated 2-Floor Station):
     * - Heavy concrete viaduct piers & street-level concourse lobby tucked beneath the double track
     *   with signature magenta-pink facade bands, glass curtain walls & entrance portico
     * - Twin elevated side platforms (MAT_PLATFORM_TILE) with bright yellow tactile safety lines
     * - Iconic magenta-pink angled wing canopies with exposed steel roof trusses, concrete plinths,
     *   column collars, and warm ceiling LED strips
     * - Acoustic parapet back walls with 1992 fluted magenta-pink panels, breeze openings & end railings
     * - Staircase/escalator headhouses, benches, recycling bins, waiting commuters, and crisp
     *   hanging `JALUR 1 / 2` & `STASIUN JAYAKARTA` signs!
     */
    private fun buildJayakartaElevatedStation(
        mb: LitMeshBuilder,
        station: Station,
        isNightLit: Boolean,
        customSigns: MutableList<CustomSignInstance>
    ) {
        val segCount = 10
        val segLen = 16.8f
        val startS = station.distanceMeters - 154f
        val pr = 0.90f; val pg = 0.16f; val pb = 0.48f // Signature Jayakarta magenta-pink
        val midLat = ONCOMING_TRACK_LATERAL * 0.5f

        val platformLats = floatArrayOf(3.35f, ONCOMING_TRACK_LATERAL - 3.35f)
        val edgeLats = floatArrayOf(1.64f, ONCOMING_TRACK_LATERAL - 1.64f)

        // Passenger shirt palette for lively waiting commuters on both platforms
        val shirtPalette = arrayOf(
            floatArrayOf(0.92f, 0.93f, 0.95f),
            floatArrayOf(0.18f, 0.46f, 0.80f),
            floatArrayOf(0.88f, 0.62f, 0.18f),
            floatArrayOf(0.24f, 0.58f, 0.42f),
            floatArrayOf(0.76f, 0.24f, 0.30f),
            floatArrayOf(0.28f, 0.36f, 0.56f)
        )

        for (i in 0 until segCount) {
            val midS = startS + (i + 0.5f) * segLen
            val pose = TrackSpline.sample(midS)
            val mx = pose.x + pose.rightX * midLat
            val mz = pose.z + pose.rightZ * midLat

            // 1. Heavy elevated concrete viaduct deck & twin cylindrical piers down to street level
            mb.addOrientedBox(mx, pose.y - 0.55f, mz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 12.6f, 0.85f, segLen + 0.3f, 0.68f, 0.69f, 0.70f, roughness = 0.78f)
            if (i % 2 == 0) {
                for (pierLat in floatArrayOf(3.2f, ONCOMING_TRACK_LATERAL - 3.2f)) {
                    val px = pose.x + pose.rightX * pierLat
                    val pz = pose.z + pose.rightZ * pierLat
                    mb.addVerticalCylinder(px, pose.y - 9.0f, pz, 0.82f, 0.74f, 8.2f, 10, 0.64f, 0.65f, 0.66f, roughness = 0.82f)
                    mb.addBox(px, pose.y - 1.15f, pz, 1.95f, 0.75f, 1.95f, 0.60f, 0.61f, 0.63f, roughness = 0.80f)
                }
            }

            // 2. Authentic 2-floor Jayakarta concourse lobby tucked beneath the elevated viaduct
            if (i in 2..7) {
                // Concrete ground slab & street sidewalk apron
                mb.addOrientedBox(mx, pose.y - 8.7f, mz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 15.6f, 0.55f, segLen + 0.3f, 0.72f, 0.72f, 0.71f, roughness = 0.82f)
                // Main concourse building body
                mb.addOrientedBox(mx, pose.y - 4.7f, mz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 11.8f, 7.6f, segLen + 0.1f, 0.90f, 0.89f, 0.86f, roughness = 0.62f)
                // Signature magenta-pink 1992 mezzanine fascia band & crisp white trim
                mb.addOrientedBox(mx, pose.y - 1.35f, mz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 12.3f, 0.78f, segLen, pr, pg, pb, roughness = 0.38f)
                mb.addOrientedBox(mx, pose.y - 4.85f, mz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 12.1f, 0.36f, segLen, pr, pg, pb, roughness = 0.38f)
                // Recessed tinted glass curtain wall strip along street-level entrance
                mb.addOrientedBox(mx, pose.y - 6.6f, mz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 12.02f, 2.2f, segLen - 2.4f, 0.12f, 0.22f, 0.32f, emissive = if (isNightLit) 0.55f else 0.10f, roughness = 0.10f, matId = ShaderLibrary.MAT_GLASS)
                // Entrance canopy overhang on central bays
                if (i == 4 || i == 5) {
                    for (sideSign in floatArrayOf(-1f, 1f)) {
                        val cLat = if (sideSign > 0f) 7.2f else ONCOMING_TRACK_LATERAL - 7.2f
                        mb.addOrientedBox(pose.x + pose.rightX * cLat, pose.y - 5.1f, pose.z + pose.rightZ * cLat, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 3.4f, 0.24f, segLen - 1.2f, pr, pg, pb, roughness = 0.36f)
                    }
                }
            }

            // 3. Elevated Side Platforms, Parapet Walls, Wing Canopies, Trusses & Platform Furniture
            for (sideIdx in platformLats.indices) {
                val pLat = platformLats[sideIdx]
                val eLat = edgeLats[sideIdx]
                val sideSign = if (sideIdx == 0) 1f else -1f
                val px = pose.x + pose.rightX * pLat
                val pz = pose.z + pose.rightZ * pLat

                // Tiled concrete side platform deck + dark safety edge fascia
                mb.addOrientedBox(px, pose.y + 0.48f, pz, pose.rightX, pose.rightZ, pose.fwdX, pose.fwdY, pose.fwdZ, 3.55f, 1.02f, segLen + 0.3f, 0.78f, 0.78f, 0.79f, roughness = 0.68f, matId = ShaderLibrary.MAT_PLATFORM_TILE)
                mb.addOrientedBox(pose.x + pose.rightX * eLat, pose.y + 1.015f, pose.z + pose.rightZ * eLat, pose.rightX, pose.rightZ, pose.fwdX, pose.fwdY, pose.fwdZ, 0.28f, 0.04f, segLen, 0.98f, 0.82f, 0.12f)
                mb.addOrientedBox(pose.x + pose.rightX * (eLat - sideSign * 0.16f), pose.y + 0.96f, pose.z + pose.rightZ * (eLat - sideSign * 0.16f), pose.rightX, pose.rightZ, pose.fwdX, pose.fwdY, pose.fwdZ, 0.06f, 0.14f, segLen, 0.18f, 0.19f, 0.22f, roughness = 0.75f)

                // Detailed back acoustic parapet wall (lower concrete dado + fluted magenta-pink panels + breeze strip)
                val wallLat = pLat + sideSign * 1.72f
                val wx = pose.x + pose.rightX * wallLat
                val wz = pose.z + pose.rightZ * wallLat
                mb.addOrientedBox(wx, pose.y + 1.62f, wz, pose.rightX, pose.rightZ, pose.fwdX, pose.fwdY, pose.fwdZ, 0.22f, 1.24f, segLen + 0.1f, 0.88f, 0.87f, 0.84f, roughness = 0.65f)
                mb.addOrientedBox(wx, pose.y + 2.52f, wz, pose.rightX, pose.rightZ, pose.fwdX, pose.fwdY, pose.fwdZ, 0.28f, 0.68f, segLen, pr, pg, pb, roughness = 0.38f)
                // Vertical concrete rib pilasters framing each bay
                mb.addOrientedBox(wx, pose.y + 2.40f, wz, pose.rightX, pose.rightZ, pose.fwdX, pose.fwdY, pose.fwdZ, 0.38f, 2.85f, 0.38f, 0.82f, 0.82f, 0.80f, roughness = 0.68f)
                // Upper glazed/louvered breeze screen
                mb.addOrientedBox(wx, pose.y + 3.22f, wz, pose.rightX, pose.rightZ, pose.fwdX, pose.fwdY, pose.fwdZ, 0.12f, 0.78f, segLen - 0.4f, 0.22f, 0.30f, 0.38f, emissive = if (isNightLit) 0.28f else 0.04f, roughness = 0.12f, matId = ShaderLibrary.MAT_GLASS)

                // End-of-platform safety railings on outermost bays
                if (i == 0 || i == segCount - 1) {
                    val railEndS = if (i == 0) midS - segLen * 0.46f else midS + segLen * 0.46f
                    val rPose = TrackSpline.sample(railEndS)
                    mb.addOrientedBox(rPose.x + rPose.rightX * pLat, rPose.y + 1.56f, rPose.z + rPose.rightZ * pLat, rPose.rightX, rPose.rightZ, rPose.fwdX, 0f, rPose.fwdZ, 3.2f, 0.07f, 0.07f, 0.96f, 0.80f, 0.14f, roughness = 0.35f, matId = ShaderLibrary.MAT_METAL)
                    mb.addOrientedBox(rPose.x + rPose.rightX * pLat, rPose.y + 1.24f, rPose.z + rPose.rightZ * pLat, rPose.rightX, rPose.rightZ, rPose.fwdX, 0f, rPose.fwdZ, 3.2f, 0.05f, 0.05f, 0.72f, 0.74f, 0.78f, roughness = 0.38f, matId = ShaderLibrary.MAT_METAL)
                }

                // Signature Magenta-Pink Sloped Wing Canopies + Exposed Steel Trusses + Columns
                if (i in 1..8) {
                    mb.addOrientedBox(px, pose.y + 4.65f, pz, pose.rightX, pose.rightZ, pose.fwdX, pose.fwdY, pose.fwdZ, 4.35f, 0.18f, segLen + 0.3f, 0.84f, 0.85f, 0.88f, roughness = 0.36f, matId = ShaderLibrary.MAT_METAL)
                    // Magenta-pink outer fascia lip
                    val fasciaLat = pLat - sideSign * 2.12f
                    mb.addOrientedBox(pose.x + pose.rightX * fasciaLat, pose.y + 4.46f, pose.z + pose.rightZ * fasciaLat, pose.rightX, pose.rightZ, pose.fwdX, pose.fwdY, pose.fwdZ, 0.16f, 0.44f, segLen + 0.2f, pr, pg, pb, roughness = 0.36f)
                    // Exposed steel truss rib under canopy every segment
                    mb.addOrientedBox(px, pose.y + 4.42f, pz, pose.rightX, pose.rightZ, pose.fwdX, pose.fwdY, pose.fwdZ, 4.10f, 0.14f, 0.22f, 0.28f, 0.31f, 0.36f, roughness = 0.42f, matId = ShaderLibrary.MAT_METAL)
                    // Glowing warm-white overhead LED strip lamps
                    mb.addOrientedBox(px, pose.y + 4.48f, pz, pose.rightX, pose.rightZ, pose.fwdX, pose.fwdY, pose.fwdZ, 0.28f, 0.08f, 3.4f, 1.0f, 0.96f, 0.86f, emissive = if (isNightLit) 1.0f else 0.40f)

                    // White/steel canopy columns with concrete plinth & pink collar band
                    if (i % 2 == 1) {
                        val colLat = pLat + sideSign * 0.45f
                        val cx = pose.x + pose.rightX * colLat
                        val cz = pose.z + pose.rightZ * colLat
                        mb.addBox(cx, pose.y + 1.24f, cz, 0.46f, 0.48f, 0.46f, 0.82f, 0.82f, 0.80f, roughness = 0.72f)
                        mb.addVerticalCylinder(cx, pose.y + 1.48f, cz, 0.15f, 0.135f, 3.10f, 8, 0.88f, 0.89f, 0.91f, roughness = 0.34f, matId = ShaderLibrary.MAT_METAL)
                        mb.addVerticalCylinder(cx, pose.y + 2.05f, cz, 0.165f, 0.165f, 0.38f, 8, pr, pg, pb, roughness = 0.36f)
                    }

                    // Staircase/escalator headhouse descending to mezzanine concourse on central bays (i == 4)
                    if (i == 4) {
                        val stLat = pLat + sideSign * 0.78f
                        val sx = pose.x + pose.rightX * stLat
                        val sz = pose.z + pose.rightZ * stLat
                        mb.addOrientedBox(sx, pose.y + 2.35f, sz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 1.75f, 2.75f, 5.2f, 0.84f, 0.84f, 0.82f, roughness = 0.62f)
                        mb.addOrientedBox(sx, pose.y + 3.65f, sz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 1.85f, 0.32f, 5.4f, pr, pg, pb, roughness = 0.38f)
                    }

                    // Waiting benches & twin recycling trash bins
                    if (i == 2 || i == 6 || i == 7) {
                        val bLat = pLat + sideSign * 0.98f
                        val bx = pose.x + pose.rightX * bLat
                        val bz = pose.z + pose.rightZ * bLat
                        mb.addOrientedBox(bx, pose.y + 1.38f, bz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 0.56f, 0.12f, 2.6f, pr, pg, pb, roughness = 0.42f)
                        mb.addOrientedBox(bx + pose.rightX * sideSign * 0.22f, pose.y + 1.66f, bz + pose.rightZ * sideSign * 0.22f, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 0.10f, 0.48f, 2.6f, pr * 0.92f, pg * 0.92f, pb * 0.92f, roughness = 0.42f)
                        // Twin green/yellow trash bin beside bench
                        val tPose = TrackSpline.sample(midS + 2.4f)
                        val tx = tPose.x + tPose.rightX * bLat
                        val tz = tPose.z + tPose.rightZ * bLat
                        mb.addBox(tx, pose.y + 1.36f, tz, 0.34f, 0.68f, 0.34f, 0.18f, 0.56f, 0.30f, roughness = 0.55f)
                        mb.addBox(tx + tPose.fwdX * 0.42f, pose.y + 1.36f, tz + tPose.fwdZ * 0.42f, 0.34f, 0.68f, 0.34f, 0.92f, 0.72f, 0.12f, roughness = 0.55f)
                    }

                    // Lively waiting commuter passengers standing along platform edge
                    if (i == 2 || i == 3 || i == 5 || i == 6 || i == 7) {
                        val paxPose = TrackSpline.sample(midS + (if (i % 2 == 0) -3.2f else 2.8f))
                        val paxLat = pLat - sideSign * 0.72f
                        val cx = paxPose.x + paxPose.rightX * paxLat
                        val cz = paxPose.z + paxPose.rightZ * paxLat
                        val sc = shirtPalette[(i * 3 + sideIdx) % shirtPalette.size]
                        val py = paxPose.y + 1.0f
                        mb.addBox(cx, py + 0.46f, cz, 0.28f, 0.86f, 0.28f, 0.18f, 0.22f, 0.30f, roughness = 0.78f)
                        mb.addBox(cx, py + 1.18f, cz, 0.34f, 0.56f, 0.32f, sc[0], sc[1], sc[2], roughness = 0.68f)
                        mb.addVerticalCylinder(cx, py + 1.48f, cz, 0.11f, 0.10f, 0.22f, 8, 0.82f, 0.64f, 0.50f, roughness = 0.62f)
                    }
                }
            }

            // 4. Flanking Jl. Pangeran Jayakarta urban shophouses (ruko) with terracotta roofs below the viaduct
            if (i % 2 == 0) {
                for (sideSign in floatArrayOf(-1f, 1f)) {
                    val rLat = midLat + sideSign * 22.5f
                    val rx = pose.x + pose.rightX * rLat
                    val rz = pose.z + pose.rightZ * rLat
                    val rH = if ((i + (if (sideSign > 0) 1 else 0)) % 4 == 0) 12.5f else 9.6f
                    val wallTint = if ((i % 4 == 0)) floatArrayOf(0.88f, 0.86f, 0.80f) else floatArrayOf(0.84f, 0.82f, 0.78f)
                    mb.addOrientedBox(rx, pose.y - 9.0f + rH * 0.5f, rz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 12.0f, rH, 26.0f, wallTint[0], wallTint[1], wallTint[2], roughness = 0.72f, matId = ShaderLibrary.MAT_BUILDING_FACADE)
                    mb.addHippedRoof(rx, pose.y - 9.0f + rH, rz, pose.rightX, pose.rightZ, pose.fwdX, pose.fwdZ, 12.8f, 26.6f, 3.0f, 0.72f, 0.30f, 0.17f)
                }
            }
        }

        // 5. Crisp textured `STASIUN JAYAKARTA` facade banners & hanging `JALUR 1 / 2` track blades
        customSigns.add(CustomSignInstance(CustomSignKind.JAYAKARTA_FACADE_SIGN, station.distanceMeters - 72f, 6.22f, -1.4f, 6.6f, 1.45f, yawOffsetDeg = 90f, alwaysEmissive = true))
        customSigns.add(CustomSignInstance(CustomSignKind.JAYAKARTA_FACADE_SIGN, station.distanceMeters - 72f, ONCOMING_TRACK_LATERAL - 6.22f, -1.4f, 6.6f, 1.45f, yawOffsetDeg = -90f, alwaysEmissive = true))
        for (sOff in floatArrayOf(-112f, -56f)) {
            customSigns.add(CustomSignInstance(CustomSignKind.JAYAKARTA_TRACK_BOGOR, station.distanceMeters + sOff, 3.10f, 3.92f, 2.75f, 0.62f, yawOffsetDeg = 180f, alwaysEmissive = true))
            customSigns.add(CustomSignInstance(CustomSignKind.JAYAKARTA_TRACK_JAKK, station.distanceMeters + sOff, ONCOMING_TRACK_LATERAL - 3.10f, 3.92f, 2.75f, 0.62f, yawOffsetDeg = 0f, alwaysEmissive = true))
        }
    }

    /**
     * B03–B08 ELEVATED 1992 CENTRAL JAKARTA STATIONS (Mangga Besar, Sawah Besar,
     * Juanda, Gondangdia, Cikini):
     * Authentic sloped cantilevered wing canopies + EACH station's real color-coded panels
     * + suspended mezzanine concourse tucked underneath the viaduct + Istiqlal dome near Juanda!
     */
    private fun buildElevated1992Station(mb: LitMeshBuilder, station: Station, isNightLit: Boolean) {
        val segCount = 10
        val segLen = 16.8f
        val startS = station.distanceMeters - 154f
        val ac = station.accentRgb

        val platformLats = floatArrayOf(3.25f, ONCOMING_TRACK_LATERAL - 3.25f)
        val edgeLats = floatArrayOf(1.62f, ONCOMING_TRACK_LATERAL - 1.62f)

        for (i in 0 until segCount) {
            val midS = startS + (i + 0.5f) * segLen
            val pose = TrackSpline.sample(midS)

            // Suspended mezzanine concourse level tucked directly under viaduct deck (3-floor elevated design!)
            if (i in 2..7) {
                val mx = pose.x + pose.rightX * (ONCOMING_TRACK_LATERAL * 0.5f)
                val mz = pose.z + pose.rightZ * (ONCOMING_TRACK_LATERAL * 0.5f)
                val concourseH = if (station.code == "B02") 2.6f else 3.8f // Jayakarta has 2 floors; others 3!
                mb.addOrientedBox(mx, pose.y - 2.6f, mz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 12.2f, concourseH, segLen + 0.2f, 0.86f, 0.86f, 0.84f, roughness = 0.65f)
                // Signature station color architectural panel stripe along mezzanine exterior!
                mb.addOrientedBox(mx, pose.y - 1.4f, mz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 12.4f, 0.85f, segLen, ac[0], ac[1], ac[2], roughness = 0.42f)
            }

            for (sideIdx in platformLats.indices) {
                val pLat = platformLats[sideIdx]
                val eLat = edgeLats[sideIdx]
                val px = pose.x + pose.rightX * pLat
                val pz = pose.z + pose.rightZ * pLat

                // Elevated side platform deck
                mb.addOrientedBox(px, pose.y + 0.48f, pz, pose.rightX, pose.rightZ, pose.fwdX, pose.fwdY, pose.fwdZ, 3.25f, 1.02f, segLen + 0.3f, 0.74f, 0.75f, 0.77f, roughness = 0.72f, matId = ShaderLibrary.MAT_PLATFORM_TILE)
                mb.addOrientedBox(pose.x + pose.rightX * eLat, pose.y + 1.015f, pose.z + pose.rightZ * eLat, pose.rightX, pose.rightZ, pose.fwdX, pose.fwdY, pose.fwdZ, 0.28f, 0.04f, segLen, 0.98f, 0.82f, 0.14f)

                // Back concrete parapet wall with iconic 1992 color-coded architectural panels!
                val wallLat = if (sideIdx == 0) pLat + 1.58f else pLat - 1.58f
                val wx = pose.x + pose.rightX * wallLat
                val wz = pose.z + pose.rightZ * wallLat
                mb.addOrientedBox(wx, pose.y + 2.05f, wz, pose.rightX, pose.rightZ, pose.fwdX, pose.fwdY, pose.fwdZ, 0.22f, 2.10f, segLen + 0.1f, 0.88f, 0.88f, 0.86f, roughness = 0.65f)
                mb.addOrientedBox(wx, pose.y + 2.65f, wz, pose.rightX, pose.rightZ, pose.fwdX, pose.fwdY, pose.fwdZ, 0.28f, 0.62f, segLen, ac[0], ac[1], ac[2], roughness = 0.40f)

                // Sloped elevated wing canopy roof + colored fascia & matching painted pillars
                if (i in 1..8) {
                    mb.addOrientedBox(px, pose.y + 4.55f, pz, pose.rightX, pose.rightZ, pose.fwdX, pose.fwdY, pose.fwdZ, 4.1f, 0.18f, segLen + 0.3f, 0.82f, 0.84f, 0.86f, roughness = 0.38f, matId = ShaderLibrary.MAT_METAL)
                    val fasciaLat = if (sideIdx == 0) pLat - 1.98f else pLat + 1.98f
                    mb.addOrientedBox(pose.x + pose.rightX * fasciaLat, pose.y + 4.38f, pose.z + pose.rightZ * fasciaLat, pose.rightX, pose.rightZ, pose.fwdX, pose.fwdY, pose.fwdZ, 0.14f, 0.42f, segLen + 0.2f, ac[0], ac[1], ac[2], roughness = 0.38f)
                    if (i % 2 == 1) {
                        mb.addVerticalCylinder(px, pose.y + 1.0f, pz, 0.16f, 0.14f, 3.55f, 8, ac[0] * 0.85f, ac[1] * 0.85f, ac[2] * 0.85f, roughness = 0.40f, matId = ShaderLibrary.MAT_METAL)
                    }
                    mb.addOrientedBox(px, pose.y + 4.36f, pz, pose.rightX, pose.rightZ, pose.fwdX, pose.fwdY, pose.fwdZ, 0.26f, 0.08f, 2.8f, 1.0f, 0.96f, 0.86f, emissive = if (isNightLit) 1.0f else 0.34f)
                }
            }
        }

        // Iconic Masjid Istiqlal Grand Dome & Minaret visible East (-right) of Stasiun Juanda (B05)!
        if (station.code == "B05") {
            val jPose = TrackSpline.sample(station.distanceMeters - 40f)
            val ix = jPose.x + jPose.rightX * -125f
            val iz = jPose.z + jPose.rightZ * -125f
            val iy = jPose.y - 7.6f
            // Grand white marble main prayer hall
            mb.addBox(ix, iy + 13f, iz, 56f, 26f, 56f, 0.93f, 0.93f, 0.91f, roughness = 0.50f)
            // Iconic gleaming metallic hemispherical Istiqlal dome (stepped cupola)
            mb.addVerticalCylinder(ix, iy + 26f, iz, 20f, 17f, 6f, 12, 0.84f, 0.87f, 0.91f, roughness = 0.20f, matId = ShaderLibrary.MAT_METAL)
            mb.addVerticalCylinder(ix, iy + 32f, iz, 17f, 11f, 6f, 12, 0.86f, 0.89f, 0.93f, roughness = 0.18f, matId = ShaderLibrary.MAT_METAL)
            mb.addVerticalCylinder(ix, iy + 38f, iz, 11f, 2f, 5f, 12, 0.88f, 0.91f, 0.95f, roughness = 0.18f, matId = ShaderLibrary.MAT_METAL)
            // Tall slender Istiqlal marble minaret (66.6 m)
            mb.addVerticalCylinder(ix - 36f, iy, iz + 24f, 2.4f, 1.8f, 64f, 10, 0.95f, 0.95f, 0.94f, roughness = 0.40f)
            mb.addVerticalCylinder(ix - 36f, iy + 64f, iz + 24f, 1.6f, 0.1f, 10f, 8, 0.90f, 0.92f, 0.95f, emissive = if (isNightLit) 0.7f else 0.15f, roughness = 0.20f, matId = ShaderLibrary.MAT_METAL)
        }
    }

    /**
     * GMR STASIUN GAMBIR (Elevated Non-Stop Monumental Station overlooking Monas!):
     * - 4 elevated tracks + twin wide central island platforms!
     * - Signature Javanese Joglo / Limasan multi-tiered terracotta roofs with heritage green fascia trim!
     */
    private fun buildGambirJogloStation(mb: LitMeshBuilder, station: Station, isNightLit: Boolean) {
        val segCount = 10
        val segLen = 19.5f
        val startS = station.distanceMeters - 100f

        // Twin wide platforms flanking our tracks + 2 outer intercity KAJJ express tracks!
        val platformLats = floatArrayOf(3.45f, ONCOMING_TRACK_LATERAL - 3.45f)
        val outerTrackLats = floatArrayOf(7.15f, ONCOMING_TRACK_LATERAL - 7.15f)

        for (i in 0 until segCount) {
            val midS = startS + (i + 0.5f) * segLen
            val pose = TrackSpline.sample(midS)

            // Wide monumental 4-track elevated deck + lower ground hall underneath
            val mx = pose.x + pose.rightX * (ONCOMING_TRACK_LATERAL * 0.5f)
            val mz = pose.z + pose.rightZ * (ONCOMING_TRACK_LATERAL * 0.5f)
            mb.addOrientedBox(mx, pose.y - 3.6f, mz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 21f, 6.8f, segLen + 0.2f, 0.91f, 0.89f, 0.83f, roughness = 0.62f)
            // Heritage green window & cornice bands on Gambir ground concourse
            mb.addOrientedBox(mx, pose.y - 0.6f, mz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 21.4f, 0.72f, segLen, 0.12f, 0.48f, 0.28f, roughness = 0.45f)

            for (pLat in platformLats) {
                val px = pose.x + pose.rightX * pLat
                val pz = pose.z + pose.rightZ * pLat
                mb.addOrientedBox(px, pose.y + 0.48f, pz, pose.rightX, pose.rightZ, pose.fwdX, pose.fwdY, pose.fwdZ, 3.6f, 1.02f, segLen + 0.3f, 0.80f, 0.78f, 0.74f, roughness = 0.68f, matId = ShaderLibrary.MAT_PLATFORM_TILE)

                // Iconic Javanese Joglo / multi-tier terracotta pitched pavilion roofs with green trim!
                mb.addVerticalCylinder(px, pose.y + 1.0f, pz, 0.22f, 0.20f, 3.9f, 8, 0.92f, 0.91f, 0.87f, roughness = 0.55f)
                mb.addOrientedBox(px, pose.y + 4.95f, pz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 4.8f, 0.36f, segLen + 0.2f, 0.12f, 0.48f, 0.28f, roughness = 0.45f)
                mb.addHippedRoof(px, pose.y + 5.15f, pz, pose.rightX, pose.rightZ, pose.fwdX, pose.fwdZ, 5.2f, segLen - 0.8f, 2.4f, 0.74f, 0.30f, 0.17f)
                mb.addOrientedBox(px, pose.y + 4.72f, pz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 0.35f, 0.10f, 3.2f, 1.0f, 0.95f, 0.82f, emissive = if (isNightLit) 1.0f else 0.35f)
            }

            // Outer express tracks (Jalur 1 & 4)
            for (tLat in outerTrackLats) {
                for (rs in floatArrayOf(-RAIL_HALF_GAUGE, RAIL_HALF_GAUGE)) {
                    mb.addOrientedBox(pose.x + pose.rightX * (tLat + rs), pose.y + 0.08f, pose.z + pose.rightZ * (tLat + rs), pose.rightX, pose.rightZ, pose.fwdX, pose.fwdY, pose.fwdZ, 0.09f, 0.06f, segLen + 0.2f, 0.82f, 0.85f, 0.90f, roughness = 0.16f, matId = ShaderLibrary.MAT_METAL)
                }
            }
        }
    }

    /**
     * B09 STASIUN MANGGARAI (Stasiun Sentral — 2-Level Modern Mega-Hub!):
     * - Lantai 2 (Elevated, Red Line Jalur 9–12): 4 tracks + twin wide island platforms enclosed
     *   inside a huge soaring white curved ribbed barrel-vault mega-hall with longitudinal skylights
     *   & modern glass curtain wall facades!
     * - Lantai 1 (Ground level directly below): Cikarang Blue Line & Airport Rail Link platforms!
     */
    private fun buildManggaraiMegaHub(mb: LitMeshBuilder, station: Station, isNightLit: Boolean) {
        val hallStart = station.distanceMeters - 168f
        val hallEnd = station.distanceMeters + 22f
        val midLat = ONCOMING_TRACK_LATERAL * 0.5f
        val halfSpan = 13.8f
        val ribStep = 15.8f
        val archSegs = 8

        // Lantai 2 platforms: twin wide island platforms + 2 outer elevated Red Line tracks
        val segCount = 12
        val segLen = (hallEnd - hallStart) / segCount
        for (i in 0 until segCount) {
            val midS = hallStart + (i + 0.5f) * segLen
            val pose = TrackSpline.sample(midS)
            val cx = pose.x + pose.rightX * midLat
            val cz = pose.z + pose.rightZ * midLat

            // Wide elevated concrete slab carrying 4 upper-level tracks + Lantai 1 concourse deck beneath
            mb.addOrientedBox(cx, pose.y - 0.55f, cz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 28.5f, 0.95f, segLen + 0.3f, 0.68f, 0.70f, 0.73f, roughness = 0.72f)
            // Lantai 1 ground-level platforms (Cikarang & Bandara tracks below!)
            mb.addOrientedBox(cx, pose.y - 6.8f, cz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 30.0f, 0.85f, segLen + 0.3f, 0.58f, 0.60f, 0.64f, roughness = 0.78f, matId = ShaderLibrary.MAT_PLATFORM_TILE)
            // Lantai 1 warm concourse lighting glow visible beneath viaduct
            mb.addOrientedBox(cx, pose.y - 2.6f, cz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 22.0f, 0.16f, 3.2f, 1.0f, 0.96f, 0.88f, emissive = if (isNightLit) 0.95f else 0.45f)

            // Lantai 2 Twin wide island platforms (+3.6m and -7.5m) + yellow tactile safety borders
            for (pLat in floatArrayOf(3.75f, ONCOMING_TRACK_LATERAL - 3.75f)) {
                val px = pose.x + pose.rightX * pLat
                val pz = pose.z + pose.rightZ * pLat
                mb.addOrientedBox(px, pose.y + 0.48f, pz, pose.rightX, pose.rightZ, pose.fwdX, pose.fwdY, pose.fwdZ, 4.4f, 1.02f, segLen + 0.3f, 0.80f, 0.82f, 0.85f, roughness = 0.66f, matId = ShaderLibrary.MAT_PLATFORM_TILE)
                val edgeSign = if (pLat > 0) -1f else 1f
                mb.addOrientedBox(pose.x + pose.rightX * (pLat + edgeSign * 2.0f), pose.y + 1.015f, pose.z + pose.rightZ * (pLat + edgeSign * 2.0f), pose.rightX, pose.rightZ, pose.fwdX, pose.fwdY, pose.fwdZ, 0.28f, 0.04f, segLen, 0.98f, 0.82f, 0.14f)
            }
            // Outer L2 tracks (Jalur 9 & 12)
            for (tLat in floatArrayOf(7.85f, ONCOMING_TRACK_LATERAL - 7.85f)) {
                for (rs in floatArrayOf(-RAIL_HALF_GAUGE, RAIL_HALF_GAUGE)) {
                    mb.addOrientedBox(pose.x + pose.rightX * (tLat + rs), pose.y + 0.08f, pose.z + pose.rightZ * (tLat + rs), pose.rightX, pose.rightZ, pose.fwdX, pose.fwdY, pose.fwdZ, 0.09f, 0.06f, segLen + 0.2f, 0.82f, 0.85f, 0.90f, roughness = 0.16f, matId = ShaderLibrary.MAT_METAL)
                }
            }
        }

        // Massive white ribbed curved mega-roof spanning ALL 28 meters of Manggarai Lantai 2!
        var s = hallStart
        while (s <= hallEnd) {
            val pose = TrackSpline.sample(s)
            val nextS = min(hallEnd, s + ribStep)
            val nextPose = TrackSpline.sample(nextS)

            // Modern white mega-columns & glass curtain side walls
            for (sideSign in floatArrayOf(-1f, 1f)) {
                val lat = midLat + sideSign * halfSpan
                val px = pose.x + pose.rightX * lat
                val pz = pose.z + pose.rightZ * lat
                mb.addOrientedBox(px, pose.y + 3.2f, pz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 0.72f, 14.2f, 0.72f, 0.88f, 0.90f, 0.93f, roughness = 0.42f, matId = ShaderLibrary.MAT_METAL)
                if (s < hallEnd) {
                    val midP = TrackSpline.sample((s + nextS) * 0.5f)
                    mb.addOrientedBox(
                        midP.x + midP.rightX * lat, midP.y + 3.4f, midP.z + midP.rightZ * lat,
                        midP.rightX, midP.rightZ, midP.fwdX, 0f, midP.fwdZ,
                        0.18f, 5.2f, ribStep - 0.5f,
                        0.18f, 0.34f, 0.48f,
                        emissive = if (isNightLit) 0.55f else 0.12f,
                        roughness = 0.08f,
                        matId = ShaderLibrary.MAT_GLASS
                    )
                }
            }

            // Sweeping white curved arched mega-roof ribs + longitudinal skylight panels
            for (seg in 0 until archSegs) {
                val a0 = (PI * seg / archSegs).toFloat()
                val a1 = (PI * (seg + 1) / archSegs).toFloat()
                val lat0 = midLat - cos(a0) * halfSpan
                val y0 = 6.2f + sin(a0) * 5.6f
                val lat1 = midLat - cos(a1) * halfSpan
                val y1 = 6.2f + sin(a1) * 5.6f

                val midArchLat = (lat0 + lat1) * 0.5f
                val midArchY = (y0 + y1) * 0.5f
                val segW = abs(lat1 - lat0) + 0.55f
                mb.addOrientedBox(
                    pose.x + pose.rightX * midArchLat, pose.y + midArchY - 0.18f, pose.z + pose.rightZ * midArchLat,
                    pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ,
                    segW, 0.38f, 0.45f,
                    0.82f, 0.85f, 0.89f, roughness = 0.32f, matId = ShaderLibrary.MAT_METAL
                )
                if (s < hallEnd) {
                    val isSkylight = seg == 2 || seg == 5
                    val x00 = pose.x + pose.rightX * lat0; val z00 = pose.z + pose.rightZ * lat0
                    val x01 = pose.x + pose.rightX * lat1; val z01 = pose.z + pose.rightZ * lat1
                    val x11 = nextPose.x + nextPose.rightX * lat1; val z11 = nextPose.z + nextPose.rightZ * lat1
                    val x10 = nextPose.x + nextPose.rightX * lat0; val z10 = nextPose.z + nextPose.rightZ * lat0
                    mb.addQuad(
                        x00, pose.y + y0, z00, x01, pose.y + y1, z01,
                        x11, nextPose.y + y1, z11, x10, nextPose.y + y0, z10,
                        if (isSkylight) 0.72f else 0.92f,
                        if (isSkylight) 0.82f else 0.93f,
                        if (isSkylight) 0.92f else 0.95f,
                        emissive = if (isSkylight) 0.30f else 0.04f,
                        roughness = if (isSkylight) 0.12f else 0.36f,
                        matId = if (isSkylight) ShaderLibrary.MAT_GLASS else ShaderLibrary.MAT_METAL
                    )
                }
            }
            // Bright white LED linear overhead bay fixtures
            for (lLat in floatArrayOf(3.75f, ONCOMING_TRACK_LATERAL - 3.75f)) {
                mb.addBox(pose.x + pose.rightX * lLat, pose.y + 8.6f, pose.z + pose.rightZ * lLat, 0.45f, 0.14f, 4.2f, 1.0f, 0.98f, 0.94f, emissive = if (isNightLit) 1.0f else 0.50f)
            }
            s += ribStep
        }
    }

    /**
     * B26 STASIUN BOGOR (Station Buitenzorg 1881 — Grand Colonial Terminus):
     * - 6 parallel tracks + 2 side & 3 island platforms covered by vintage pitched colonial steel sheds!
     * - Iconic white Dutch neoclassical portico entrance building on the EAST (-right) facing Alun-Alun Bogor!
     */
    private fun buildBogorColonialTerminus(mb: LitMeshBuilder, station: Station, isNightLit: Boolean) {
        val segCount = 11
        val segLen = 16.5f
        val startS = station.distanceMeters - 160f

        val platformLats = floatArrayOf(3.30f, -7.25f, 10.90f, -14.80f)
        val extraTracks = floatArrayOf(7.10f, -11.00f)

        for (i in 0 until segCount) {
            val midS = startS + (i + 0.5f) * segLen
            val pose = TrackSpline.sample(midS)

            for ((idx, pLat) in platformLats.withIndex()) {
                val px = pose.x + pose.rightX * pLat
                val pz = pose.z + pose.rightZ * pLat
                mb.addOrientedBox(px, pose.y + 0.48f, pz, pose.rightX, pose.rightZ, pose.fwdX, pose.fwdY, pose.fwdZ, 3.2f, 1.02f, segLen + 0.3f, 0.76f, 0.76f, 0.75f, roughness = 0.72f, matId = ShaderLibrary.MAT_PLATFORM_TILE)
                if (idx == 0) {
                    mb.addOrientedBox(pose.x + pose.rightX * 1.82f, pose.y + 1.015f, pose.z + pose.rightZ * 1.82f, pose.rightX, pose.rightZ, pose.fwdX, pose.fwdY, pose.fwdZ, 0.28f, 0.04f, segLen, 0.98f, 0.82f, 0.14f)
                }
                // Vintage pitched colonial train-shed canopies with dark iron trusses!
                if (i in 1..9) {
                    mb.addVerticalCylinder(px, pose.y + 1.0f, pz, 0.13f, 0.11f, 3.65f, 8, 0.22f, 0.30f, 0.26f, roughness = 0.38f, matId = ShaderLibrary.MAT_METAL)
                    mb.addHippedRoof(px, pose.y + 4.65f, pz, pose.rightX, pose.rightZ, pose.fwdX, pose.fwdZ, 4.1f, segLen + 0.2f, 1.35f, 0.76f, 0.78f, 0.80f)
                    mb.addOrientedBox(px, pose.y + 4.50f, pz, pose.rightX, pose.rightZ, pose.fwdX, pose.fwdY, pose.fwdZ, 0.26f, 0.08f, 2.5f, 1.0f, 0.94f, 0.80f, emissive = if (isNightLit) 1.0f else 0.32f)
                }
            }

            for (tLat in extraTracks) {
                val tx = pose.x + pose.rightX * tLat
                val tz = pose.z + pose.rightZ * tLat
                mb.addOrientedBox(tx, pose.y - 0.08f, tz, pose.rightX, pose.rightZ, pose.fwdX, pose.fwdY, pose.fwdZ, 3.2f, 0.12f, segLen + 0.2f, 0.40f, 0.38f, 0.35f, roughness = 0.92f, matId = ShaderLibrary.MAT_BALLAST)
                for (rs in floatArrayOf(-RAIL_HALF_GAUGE, RAIL_HALF_GAUGE)) {
                    mb.addOrientedBox(pose.x + pose.rightX * (tLat + rs), pose.y + 0.08f, pose.z + pose.rightZ * (tLat + rs), pose.rightX, pose.rightZ, pose.fwdX, pose.fwdY, pose.fwdZ, 0.09f, 0.06f, segLen + 0.2f, 0.82f, 0.85f, 0.90f, roughness = 0.16f, matId = ShaderLibrary.MAT_METAL)
                }
            }
        }

        // Iconic White Dutch Neoclassical Colonial Entrance Portico (East side / -right facing Alun-Alun Bogor!)
        val cPose = TrackSpline.sample(station.distanceMeters - 48f)
        val bx = cPose.x + cPose.rightX * -21.5f
        val bz = cPose.z + cPose.rightZ * -21.5f
        mb.addOrientedBox(bx, cPose.y + 4.4f, bz, cPose.rightX, cPose.rightZ, cPose.fwdX, 0f, cPose.fwdZ, 9.5f, 8.8f, 44f, 0.95f, 0.94f, 0.91f, roughness = 0.56f)
        mb.addHippedRoof(bx, cPose.y + 8.8f, bz, cPose.rightX, cPose.rightZ, cPose.fwdX, cPose.fwdZ, 11.2f, 46f, 3.8f, 0.68f, 0.26f, 0.16f)
        // Grand neoclassical arched portico gable & white columns
        for (colOff in floatArrayOf(-12f, -6f, 0f, 6f, 12f)) {
            val cp = TrackSpline.sample(station.distanceMeters - 48f + colOff)
            mb.addVerticalCylinder(cp.x + cp.rightX * -16.6f, cp.y, cp.z + cp.rightZ * -16.6f, 0.34f, 0.30f, 7.6f, 8, 0.96f, 0.96f, 0.94f, roughness = 0.50f)
        }
        // Parked KRL trains on adjacent Bogor terminal platforms
        addStaticParkedKrl(mb, station.distanceMeters - 12f, 7.10f, carCount = 4)
        addStaticParkedKrl(mb, station.distanceMeters - 18f, -11.00f, carCount = 4)
    }

    /**
     * Standard At-Grade South Jakarta / Depok / Bogor stations with real side-only or island+side platform layout.
     */
    private fun buildStandardAtGradePlatforms(
        mb: LitMeshBuilder,
        station: Station,
        isNightLit: Boolean,
        hasCentralIsland: Boolean,
        extraSideTracks: Boolean
    ) {
        val segCount = 11
        val segLen = 16.0f
        val startS = station.distanceMeters - 160f
        val ac = station.accentRgb

        val sideLats = floatArrayOf(3.25f, ONCOMING_TRACK_LATERAL - 3.25f)
        val edgeLats = floatArrayOf(1.62f, ONCOMING_TRACK_LATERAL - 1.62f)

        for (i in 0 until segCount) {
            val midS = startS + (i + 0.5f) * segLen
            val pose = TrackSpline.sample(midS)

            for (sideIdx in sideLats.indices) {
                val pLat = sideLats[sideIdx]
                val eLat = edgeLats[sideIdx]
                val px = pose.x + pose.rightX * pLat
                val pz = pose.z + pose.rightZ * pLat

                mb.addOrientedBox(px, pose.y + 0.48f, pz, pose.rightX, pose.rightZ, pose.fwdX, pose.fwdY, pose.fwdZ, 3.25f, 1.02f, segLen + 0.3f, 0.75f, 0.76f, 0.78f, roughness = 0.72f, matId = ShaderLibrary.MAT_PLATFORM_TILE)
                mb.addOrientedBox(pose.x + pose.rightX * eLat, pose.y + 1.015f, pose.z + pose.rightZ * eLat, pose.rightX, pose.rightZ, pose.fwdX, pose.fwdY, pose.fwdZ, 0.28f, 0.04f, segLen, 0.98f, 0.82f, 0.14f)

                if (i in 1..9) {
                    // Authentic white pitched Commuter Line roof with station accent fascia
                    mb.addHippedRoof(px, pose.y + 4.42f, pz, pose.rightX, pose.rightZ, pose.fwdX, pose.fwdZ, 3.9f, segLen + 0.2f, 0.85f, 0.84f, 0.86f, 0.89f)
                    val fasciaLat = if (sideIdx == 0) pLat - 1.90f else pLat + 1.90f
                    mb.addOrientedBox(pose.x + pose.rightX * fasciaLat, pose.y + 4.28f, pose.z + pose.rightZ * fasciaLat, pose.rightX, pose.rightZ, pose.fwdX, pose.fwdY, pose.fwdZ, 0.12f, 0.34f, segLen + 0.2f, ac[0], ac[1], ac[2], roughness = 0.38f)
                    if (i % 2 == 1) {
                        mb.addVerticalCylinder(px, pose.y + 1.0f, pz, 0.14f, 0.13f, 3.45f, 8, 0.30f, 0.34f, 0.40f, roughness = 0.32f, matId = ShaderLibrary.MAT_METAL)
                    }
                    mb.addOrientedBox(px, pose.y + 4.28f, pz, pose.rightX, pose.rightZ, pose.fwdX, pose.fwdY, pose.fwdZ, 0.26f, 0.08f, 2.8f, 1.0f, 0.96f, 0.86f, emissive = if (isNightLit) 1.0f else 0.30f)
                }
            }

            // Narrow central island platform between tracks (e.g. Depok Baru, Depok, Citayam, Cilebut!)
            if (hasCentralIsland && i in 1..9) {
                val iLat = ONCOMING_TRACK_LATERAL * 0.5f
                val ix = pose.x + pose.rightX * iLat
                val iz = pose.z + pose.rightZ * iLat
                mb.addOrientedBox(ix, pose.y + 0.44f, iz, pose.rightX, pose.rightZ, pose.fwdX, pose.fwdY, pose.fwdZ, 1.25f, 0.94f, segLen + 0.2f, 0.76f, 0.77f, 0.79f, roughness = 0.72f, matId = ShaderLibrary.MAT_PLATFORM_TILE)
                if (i in 2..8) {
                    mb.addHippedRoof(ix, pose.y + 4.55f, iz, pose.rightX, pose.rightZ, pose.fwdX, pose.fwdZ, 2.2f, segLen + 0.1f, 0.65f, 0.82f, 0.85f, 0.88f)
                    if (i % 2 == 0) {
                        mb.addVerticalCylinder(ix, pose.y + 0.92f, iz, 0.11f, 0.11f, 3.65f, 6, 0.36f, 0.40f, 0.46f, roughness = 0.34f, matId = ShaderLibrary.MAT_METAL)
                    }
                }
            }

            // Extra 3rd/4th passing/turnout track beside multi-track stations (Depok Baru, Depok, Citayam, Bojonggede)
            if (extraSideTracks) {
                val extraLat = 6.95f
                val ex = pose.x + pose.rightX * extraLat
                val ez = pose.z + pose.rightZ * extraLat
                mb.addOrientedBox(ex, pose.y - 0.08f, ez, pose.rightX, pose.rightZ, pose.fwdX, pose.fwdY, pose.fwdZ, 3.0f, 0.12f, segLen + 0.2f, 0.40f, 0.38f, 0.35f, roughness = 0.92f, matId = ShaderLibrary.MAT_BALLAST)
                for (rs in floatArrayOf(-RAIL_HALF_GAUGE, RAIL_HALF_GAUGE)) {
                    mb.addOrientedBox(pose.x + pose.rightX * (extraLat + rs), pose.y + 0.08f, pose.z + pose.rightZ * (extraLat + rs), pose.rightX, pose.rightZ, pose.fwdX, pose.fwdY, pose.fwdZ, 0.09f, 0.06f, segLen + 0.2f, 0.82f, 0.85f, 0.90f, roughness = 0.16f, matId = ShaderLibrary.MAT_METAL)
                }
            }
        }
    }

    /**
     * Special real-world Red Line landmarks between stations:
     * - Tol JORR (Pondok Pinang – TMII / TB Simatupang) elevated 8-lane highway bridge north of Tanjung Barat!
     * - Dipo KRL Depok fan-shaped 8-track stabling yard + parked KRLs + giant white/grey maintenance sheds (West)!
     * - Nambo branch railway diverging smoothly East south of Stasiun Citayam!
     */
    private fun buildSpecialCorridorLandmarks(mb: LitMeshBuilder, startS: Float, endS: Float, isNightLit: Boolean) {
        // 1. Tol JORR (TB Simatupang) Elevated Multi-Lane Toll Overpass ~360 m north of Stasiun Tanjung Barat
        val jorrS = BogorLineRoute.jorrOverpassMeters
        if (jorrS in startS..endS) {
            val pose = TrackSpline.sample(jorrS)
            val cx = pose.x + pose.rightX * (ONCOMING_TRACK_LATERAL * 0.5f)
            val cz = pose.z + pose.rightZ * (ONCOMING_TRACK_LATERAL * 0.5f)
            mb.addOrientedBox(cx, pose.y + 8.6f, cz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 120f, 1.4f, 24f, 0.62f, 0.63f, 0.65f, roughness = 0.78f)
            mb.addOrientedBox(cx, pose.y + 9.45f, cz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 120f, 0.25f, 22f, 0.20f, 0.21f, 0.24f, roughness = 0.86f)
            mb.addOrientedBox(cx, pose.y + 9.9f, cz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 120f, 1.0f, 0.65f, 0.78f, 0.79f, 0.81f, roughness = 0.75f)
            for (pLat in floatArrayOf(-20f, 16f, -44f, 40f)) {
                mb.addOrientedBox(pose.x + pose.rightX * pLat, pose.y + 4.1f, pose.z + pose.rightZ * pLat, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 2.4f, 8.4f, 16f, 0.58f, 0.60f, 0.63f, roughness = 0.80f)
            }
            if (isNightLit) {
                for (lLat in floatArrayOf(-24f, -8f, 8f, 24f)) {
                    mb.addBox(pose.x + pose.rightX * lLat, pose.y + 13.8f, pose.z + pose.rightZ * lLat, 0.7f, 0.25f, 0.7f, 1.0f, 0.90f, 0.65f, emissive = 1.0f)
                }
            }
        }

        // 2. DIPO KRL DEPOK immediately WEST (+right) south of Stasiun Depok!
        val dipoStart = BogorLineRoute.dipoDepokStartMeters
        val dipoEnd = BogorLineRoute.dipoDepokEndMeters
        val dipoMid = (dipoStart + dipoEnd) * 0.5f
        if (dipoMid in (startS - 550f)..(endS + 550f)) {
            val yardStart = max(startS, dipoStart)
            val yardEnd = min(endS, dipoEnd)
            val yardStep = 40f
            var ys = floor(yardStart / yardStep) * yardStep
            while (ys < yardEnd) {
                val pose = TrackSpline.sample(ys + yardStep * 0.5f)
                mb.addOrientedBox(pose.x + pose.rightX * 29f, pose.y - 0.14f, pose.z + pose.rightZ * 29f, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 46f, 0.24f, yardStep + 1f, 0.39f, 0.37f, 0.34f, roughness = 0.94f, matId = ShaderLibrary.MAT_BALLAST)
                for (trackIdx in 0 until 8) {
                    val tLat = 8.5f + trackIdx * 4.8f
                    for (rs in floatArrayOf(-RAIL_HALF_GAUGE, RAIL_HALF_GAUGE)) {
                        mb.addOrientedBox(pose.x + pose.rightX * (tLat + rs), pose.y + 0.08f, pose.z + pose.rightZ * (tLat + rs), pose.rightX, pose.rightZ, pose.fwdX, pose.fwdY, pose.fwdZ, 0.09f, 0.06f, yardStep + 0.5f, 0.80f, 0.83f, 0.88f, roughness = 0.18f, matId = ShaderLibrary.MAT_METAL)
                    }
                }
                ys += yardStep
            }
            val shedS = dipoStart + 760f
            if (shedS in startS..endS) {
                val hPose = TrackSpline.sample(shedS)
                for (shedLat in floatArrayOf(16f, 32f, 46f)) {
                    val sx = hPose.x + hPose.rightX * shedLat
                    val sz = hPose.z + hPose.rightZ * shedLat
                    mb.addOrientedBox(sx, hPose.y + 4.4f, sz, hPose.rightX, hPose.rightZ, hPose.fwdX, 0f, hPose.fwdZ, 12.5f, 8.8f, 165f, 0.82f, 0.84f, 0.87f, roughness = 0.45f, matId = ShaderLibrary.MAT_METAL)
                    mb.addHippedRoof(sx, hPose.y + 8.8f, sz, hPose.rightX, hPose.rightZ, hPose.fwdX, hPose.fwdZ, 13.4f, 168f, 2.8f, 0.68f, 0.72f, 0.76f)
                }
            }
            val parkAnchor = dipoStart + 330f
            if (parkAnchor in startS..endS) {
                addStaticParkedKrl(mb, dipoStart + 300f, 13.3f, carCount = 5, livery = ParkedTrainLivery.KRL_JR205)
                addStaticParkedKrl(mb, dipoStart + 360f, 22.9f, carCount = 5, livery = ParkedTrainLivery.KRL_TM6000)
                addStaticParkedKrl(mb, dipoStart + 280f, 32.5f, carCount = 5, livery = ParkedTrainLivery.KRL_JR205)
                addStaticParkedKrl(mb, dipoStart + 390f, 42.1f, carCount = 4, livery = ParkedTrainLivery.KRL_TM6000)
            }
        }

        // 3. NAMBO BRANCH TURNOUT curving smoothly East (-right) south of Stasiun Citayam!
        val splitStart = BogorLineRoute.namboSplitMeters
        if (splitStart in (startS - 500f)..(endS + 200f)) {
            val steps = 18
            val segLen = 28f
            for (i in 0 until steps) {
                val s0 = splitStart + i * segLen
                val s1 = s0 + segLen
                if (s1 < startS || s0 > endS) continue
                val p0 = TrackSpline.sample(s0)
                val p1 = TrackSpline.sample(s1)
                val u0 = i.toFloat() / steps
                val u1 = (i + 1).toFloat() / steps
                val lat0 = ONCOMING_TRACK_LATERAL - u0 * u0 * 95f
                val lat1 = ONCOMING_TRACK_LATERAL - u1 * u1 * 95f
                addStripQuad(mb, p0, p1, lat0 - 1.5f, lat0 + 1.5f, -0.10f, -0.10f, 0.41f, 0.38f, 0.35f, roughness = 0.94f, matId = ShaderLibrary.MAT_BALLAST)
                for (rs in floatArrayOf(-RAIL_HALF_GAUGE, RAIL_HALF_GAUGE)) {
                    val x0L = p0.x + p0.rightX * (lat0 + rs - 0.05f); val z0L = p0.z + p0.rightZ * (lat0 + rs - 0.05f)
                    val x0R = p0.x + p0.rightX * (lat0 + rs + 0.05f); val z0R = p0.z + p0.rightZ * (lat0 + rs + 0.05f)
                    val x1R = p1.x + p1.rightX * (lat1 + rs + 0.05f); val z1R = p1.z + p1.rightZ * (lat1 + rs + 0.05f)
                    val x1L = p1.x + p1.rightX * (lat1 + rs - 0.05f); val z1L = p1.z + p1.rightZ * (lat1 + rs - 0.05f)
                    mb.addQuad(x0L, p0.y + 0.09f, z0L, x0R, p0.y + 0.09f, z0R, x1R, p1.y + 0.09f, z1R, x1L, p1.y + 0.09f, z1L, 0.84f, 0.87f, 0.92f, roughness = 0.16f, matId = ShaderLibrary.MAT_METAL)
                }
            }
        }
    }

    /**
     * Iconic MT Haryono Inner Ring Road multi-lane elevated highway + LRT Jabodebek concrete viaduct
     * crossing directly overhead at the southern end of Stasiun Cawang (B11)!
     */
    private fun buildOverheadHighwayAndLrtAtCawang(mb: LitMeshBuilder, s: Float, isNightLit: Boolean) {
        val pose = TrackSpline.sample(s)
        val cx = pose.x + pose.rightX * (ONCOMING_TRACK_LATERAL * 0.5f)
        val cz = pose.z + pose.rightZ * (ONCOMING_TRACK_LATERAL * 0.5f)

        mb.addOrientedBox(cx, pose.y + 8.4f, cz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 125f, 1.35f, 22f, 0.62f, 0.64f, 0.66f, roughness = 0.78f)
        mb.addOrientedBox(cx, pose.y + 9.2f, cz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 125f, 0.25f, 20f, 0.20f, 0.21f, 0.24f, roughness = 0.86f)
        for (pLat in floatArrayOf(-16f, 13f, -40f, 38f)) {
            mb.addOrientedBox(pose.x + pose.rightX * pLat, pose.y + 4.0f, pose.z + pose.rightZ * pLat, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 2.2f, 8.2f, 14f, 0.58f, 0.60f, 0.63f, roughness = 0.80f)
        }

        val lrtPose = TrackSpline.sample(s + 16f)
        val lx = lrtPose.x + lrtPose.rightX * (ONCOMING_TRACK_LATERAL * 0.5f)
        val lz = lrtPose.z + lrtPose.rightZ * (ONCOMING_TRACK_LATERAL * 0.5f)
        mb.addOrientedBox(lx, lrtPose.y + 13.4f, lz, lrtPose.rightX, lrtPose.rightZ, lrtPose.fwdX, 0f, lrtPose.fwdZ, 125f, 1.8f, 9.5f, 0.76f, 0.78f, 0.82f, roughness = 0.62f)
        mb.addOrientedBox(lrtPose.x + lrtPose.rightX * -24f, lrtPose.y + 18.2f, lrtPose.z + lrtPose.rightZ * -24f, lrtPose.rightX, lrtPose.rightZ, lrtPose.fwdX, 0f, lrtPose.fwdZ, 52f, 3.6f, 12.5f, 0.88f, 0.90f, 0.93f, roughness = 0.35f, matId = ShaderLibrary.MAT_METAL)
        mb.addOrientedBox(lrtPose.x + lrtPose.rightX * -24f, lrtPose.y + 16.4f, lrtPose.z + lrtPose.rightZ * -24f, lrtPose.rightX, lrtPose.rightZ, lrtPose.fwdX, 0f, lrtPose.fwdZ, 52.4f, 0.65f, 12.7f, 0.84f, 0.14f, 0.18f, emissive = if (isNightLit) 0.55f else 0.08f)
    }

    private fun buildTanjungBaratTodComplex(mb: LitMeshBuilder, stationS: Float, isNightLit: Boolean) {
        val pose = TrackSpline.sample(stationS - 68f)
        val wx = pose.x + pose.rightX * 26f
        val wz = pose.z + pose.rightZ * 26f
        mb.addOrientedBox(wx, pose.y + 24f, wz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 20f, 48f, 44f, 0.84f, 0.86f, 0.88f, roughness = 0.35f, matId = ShaderLibrary.MAT_BUILDING_FACADE)
        mb.addOrientedBox(wx, pose.y + 49f, wz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 20.5f, 1.5f, 44.5f, 0.84f, 0.16f, 0.20f)

        val ex = pose.x + pose.rightX * -34f
        val ez = pose.z + pose.rightZ * -34f
        mb.addOrientedBox(ex, pose.y + 11f, ez, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 30f, 22f, 75f, 0.88f, 0.87f, 0.86f, roughness = 0.48f, matId = ShaderLibrary.MAT_BUILDING_FACADE)
        mb.addOrientedBox(ex, pose.y + 22.4f, ez, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 30.4f, 1.4f, 75.4f, 0.78f, 0.14f, 0.56f, emissive = if (isNightLit) 0.75f else 0.15f)
        mb.addOrientedBox(pose.x + pose.rightX * -48f, pose.y + 34f, pose.z + pose.rightZ * -48f, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 18f, 68f, 26f, 0.68f, 0.74f, 0.82f, roughness = 0.32f, matId = ShaderLibrary.MAT_BUILDING_FACADE)
    }

    /**
     * Iconic elevated 2-story concourse hall spanning directly over the tracks at Stasiun Pondok Cina (B19)!
     */
    private fun buildOverTrackConcourseHall(mb: LitMeshBuilder, s: Float, isNightLit: Boolean) {
        val pose = TrackSpline.sample(s)
        val cx = pose.x + pose.rightX * (ONCOMING_TRACK_LATERAL * 0.5f)
        val cz = pose.z + pose.rightZ * (ONCOMING_TRACK_LATERAL * 0.5f)
        mb.addOrientedBox(cx, pose.y + 7.4f, cz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 22f, 3.6f, 18f, 0.88f, 0.90f, 0.92f, roughness = 0.45f)
        mb.addOrientedBox(cx, pose.y + 7.3f, cz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 22.2f, 1.8f, 15.2f, 0.14f, 0.28f, 0.42f, emissive = if (isNightLit) 0.82f else 0.14f, roughness = 0.08f, matId = ShaderLibrary.MAT_GLASS)
        mb.addOrientedBox(cx, pose.y + 9.3f, cz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 22.6f, 0.45f, 18.4f, 0.84f, 0.14f, 0.18f)
    }

    private fun buildPedestrianSkybridge(
        mb: LitMeshBuilder,
        s: Float,
        spanWidth: Float,
        isNightLit: Boolean,
        accentRgb: FloatArray = floatArrayOf(0.84f, 0.14f, 0.18f)
    ) {
        val pose = TrackSpline.sample(s)
        val cx = pose.x + pose.rightX * (ONCOMING_TRACK_LATERAL * 0.5f)
        val cz = pose.z + pose.rightZ * (ONCOMING_TRACK_LATERAL * 0.5f)
        mb.addOrientedBox(cx, pose.y + 6.95f, cz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, spanWidth, 0.45f, 4.0f, 0.88f, 0.90f, 0.92f, roughness = 0.45f, matId = ShaderLibrary.MAT_METAL)
        mb.addOrientedBox(cx, pose.y + 9.25f, cz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, spanWidth + 0.6f, 0.28f, 4.6f, 0.92f, 0.94f, 0.96f, roughness = 0.35f, matId = ShaderLibrary.MAT_METAL)
        mb.addOrientedBox(cx, pose.y + 8.10f, cz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, spanWidth, 1.45f, 3.8f, 0.22f, 0.36f, 0.48f, emissive = if (isNightLit) 0.72f else 0.12f, roughness = 0.10f, matId = ShaderLibrary.MAT_GLASS)
        mb.addOrientedBox(cx, pose.y + 9.05f, cz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, spanWidth + 0.7f, 0.25f, 4.7f, accentRgb[0], accentRgb[1], accentRgb[2])
        for (sign in floatArrayOf(-1f, 1f)) {
            val tLat = (ONCOMING_TRACK_LATERAL * 0.5f) + sign * (spanWidth * 0.5f - 1.2f)
            mb.addOrientedBox(pose.x + pose.rightX * tLat, pose.y + 4.4f, pose.z + pose.rightZ * tLat, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 3.2f, 8.8f, 4.8f, 0.84f, 0.86f, 0.88f, roughness = 0.55f)
        }
    }

    private fun buildTebetIntegrationShelter(mb: LitMeshBuilder, s: Float, isNightLit: Boolean) {
        val pose = TrackSpline.sample(s)
        val wx = pose.x + pose.rightX * 9.5f
        val wz = pose.z + pose.rightZ * 9.5f
        mb.addOrientedBox(wx, pose.y + 4.2f, wz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 6.2f, 0.28f, 34f, 0.90f, 0.92f, 0.94f, roughness = 0.35f, matId = ShaderLibrary.MAT_METAL)
        mb.addOrientedBox(wx, pose.y + 3.95f, wz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 6.3f, 0.28f, 34f, 0.14f, 0.44f, 0.82f, emissive = if (isNightLit) 0.55f else 0.10f)
        for (off in floatArrayOf(-12f, 0f, 12f)) {
            val p = TrackSpline.sample(s + off)
            mb.addVerticalCylinder(p.x + p.rightX * 9.5f, p.y, p.z + p.rightZ * 9.5f, 0.18f, 0.18f, 4.1f, 6, 0.40f, 0.44f, 0.48f, roughness = 0.32f, matId = ShaderLibrary.MAT_METAL)
        }
    }

    private fun buildUnderpassLiftTowers(mb: LitMeshBuilder, s: Float, isNightLit: Boolean) {
        val pose = TrackSpline.sample(s)
        for (lat in floatArrayOf(4.2f, ONCOMING_TRACK_LATERAL - 4.2f)) {
            val lx = pose.x + pose.rightX * lat
            val lz = pose.z + pose.rightZ * lat
            mb.addOrientedBox(lx, pose.y + 2.8f, lz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 2.2f, 4.2f, 2.2f, 0.16f, 0.30f, 0.44f, emissive = if (isNightLit) 0.65f else 0.12f, roughness = 0.10f, matId = ShaderLibrary.MAT_GLASS)
        }
    }

    /**
     * Places realistic tightly-coupled static parked trains (JR 205, TM 6000, or KAI Intercity)
     * inside terminal bays & Dipo KRL Depok with exact 20.44m car pitch + black rubber gangways!
     */
    private fun addStaticParkedKrl(
        mb: LitMeshBuilder,
        headS: Float,
        lateral: Float,
        carCount: Int,
        livery: ParkedTrainLivery = ParkedTrainLivery.KRL_JR205
    ) {
        val carPitch = 20.44f
        val (bodyR, bodyG, bodyB) = when (livery) {
            ParkedTrainLivery.KRL_JR205 -> Triple(0.80f, 0.83f, 0.87f)
            ParkedTrainLivery.KRL_TM6000 -> Triple(0.85f, 0.87f, 0.90f)
            ParkedTrainLivery.KAI_INTERCITY -> Triple(0.92f, 0.93f, 0.95f)
        }
        val (band1R, band1G, band1B) = when (livery) {
            ParkedTrainLivery.KRL_JR205 -> Triple(0.84f, 0.14f, 0.18f)
            ParkedTrainLivery.KRL_TM6000 -> Triple(0.76f, 0.12f, 0.16f)
            ParkedTrainLivery.KAI_INTERCITY -> Triple(0.10f, 0.30f, 0.66f)
        }
        val (band2R, band2G, band2B) = when (livery) {
            ParkedTrainLivery.KRL_JR205 -> Triple(0.98f, 0.80f, 0.12f)
            ParkedTrainLivery.KRL_TM6000 -> Triple(0.96f, 0.78f, 0.16f)
            ParkedTrainLivery.KAI_INTERCITY -> Triple(0.94f, 0.44f, 0.10f)
        }

        for (c in 0 until carCount) {
            val s = headS - c * carPitch
            val pose = TrackSpline.sample(s)
            val cx = pose.x + pose.rightX * lateral
            val cz = pose.z + pose.rightZ * lateral
            // Underframe + bogies
            mb.addOrientedBox(cx, pose.y + 0.86f, cz, pose.rightX, pose.rightZ, pose.fwdX, pose.fwdY, pose.fwdZ, 2.52f, 0.56f, 19.6f, 0.16f, 0.18f, 0.21f, roughness = 0.68f, matId = ShaderLibrary.MAT_METAL)
            // Stainless/painted car body + livery stripes + dark window band + roof AC pods
            mb.addOrientedBox(cx, pose.y + 2.42f, cz, pose.rightX, pose.rightZ, pose.fwdX, pose.fwdY, pose.fwdZ, 2.82f, 2.58f, 20.0f, bodyR, bodyG, bodyB, roughness = 0.24f, matId = ShaderLibrary.MAT_STAINLESS_CORRUGATED)
            mb.addOrientedBox(cx, pose.y + 1.66f, cz, pose.rightX, pose.rightZ, pose.fwdX, pose.fwdY, pose.fwdZ, 2.86f, 0.44f, 20.02f, band1R, band1G, band1B, roughness = 0.32f)
            mb.addOrientedBox(cx, pose.y + 1.96f, cz, pose.rightX, pose.rightZ, pose.fwdX, pose.fwdY, pose.fwdZ, 2.88f, 0.16f, 20.02f, band2R, band2G, band2B, roughness = 0.32f)
            mb.addOrientedBox(cx, pose.y + 2.76f, cz, pose.rightX, pose.rightZ, pose.fwdX, pose.fwdY, pose.fwdZ, 2.87f, 0.88f, 18.4f, 0.08f, 0.12f, 0.18f, roughness = 0.08f, matId = ShaderLibrary.MAT_GLASS)
            mb.addOrientedBox(cx, pose.y + 3.84f, cz, pose.rightX, pose.rightZ, pose.fwdX, pose.fwdY, pose.fwdZ, 1.92f, 0.34f, 14.8f, 0.72f, 0.75f, 0.79f, roughness = 0.38f, matId = ShaderLibrary.MAT_METAL)

            // Front nose headlights on car 0
            if (c == 0) {
                val noseX = cx + pose.fwdX * 10.05f
                val noseZ = cz + pose.fwdZ * 10.05f
                mb.addOrientedBox(noseX, pose.y + 2.65f, noseZ, pose.rightX, pose.rightZ, pose.fwdX, pose.fwdY, pose.fwdZ, 2.64f, 1.15f, 0.14f, 0.09f, 0.11f, 0.15f, roughness = 0.12f, matId = ShaderLibrary.MAT_GLASS)
                mb.addBox(noseX + pose.rightX * 0.82f, pose.y + 1.72f, noseZ + pose.rightZ * 0.82f, 0.24f, 0.22f, 0.18f, 1.0f, 0.94f, 0.78f, emissive = 0.65f)
                mb.addBox(noseX - pose.rightX * 0.82f, pose.y + 1.72f, noseZ - pose.rightZ * 0.82f, 0.24f, 0.22f, 0.18f, 1.0f, 0.94f, 0.78f, emissive = 0.65f)
            }
            // Black rubber gangway diaphragm tightly connecting car c to car c+1 (zero air gap!)
            if (c < carCount - 1) {
                val gPose = TrackSpline.sample(s - carPitch * 0.5f)
                val gx = gPose.x + gPose.rightX * lateral
                val gz = gPose.z + gPose.rightZ * lateral
                mb.addOrientedBox(gx, gPose.y + 2.30f, gz, gPose.rightX, gPose.rightZ, gPose.fwdX, gPose.fwdY, gPose.fwdZ, 1.88f, 2.18f, 0.78f, 0.11f, 0.12f, 0.14f, roughness = 0.86f)
            }
        }
    }

    private fun buildLevelCrossingBase(mb: LitMeshBuilder, s: Float, isNightLit: Boolean) {
        val pose = TrackSpline.sample(s)
        val midLat = ONCOMING_TRACK_LATERAL * 0.5f
        val cx = pose.x + pose.rightX * midLat
        val cz = pose.z + pose.rightZ * midLat

        mb.addOrientedBox(cx, pose.y - 0.04f, cz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 60f, 0.12f, 8.8f, 0.20f, 0.21f, 0.24f, roughness = 0.88f)
        mb.addOrientedBox(cx, pose.y + 0.03f, cz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 56f, 0.02f, 0.32f, 0.92f, 0.92f, 0.88f, roughness = 0.75f)

        for (lat in floatArrayOf(3.8f, ONCOMING_TRACK_LATERAL - 3.8f)) {
            val gx = pose.x + pose.rightX * lat
            val gz = pose.z + pose.rightZ * lat
            mb.addVerticalCylinder(gx, pose.y, gz, 0.14f, 0.14f, 2.75f, 6, 0.96f, 0.78f, 0.12f, roughness = 0.42f, matId = ShaderLibrary.MAT_METAL)
            mb.addBox(gx, pose.y + 2.55f, gz, 0.42f, 0.20f, 0.20f, 1.0f, 0.16f, 0.14f, emissive = 0.95f)

            val hx = pose.x + pose.rightX * (lat + if (lat > 0) 3.8f else -3.8f)
            val hz = pose.z + pose.rightZ * (lat + if (lat > 0) 3.8f else -3.8f)
            mb.addOrientedBox(hx, pose.y + 1.4f, hz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 2.8f, 2.8f, 2.8f, 0.88f, 0.85f, 0.78f, roughness = 0.72f)
            mb.addHippedRoof(hx, pose.y + 2.8f, hz, pose.rightX, pose.rightZ, pose.fwdX, pose.fwdZ, 3.3f, 3.3f, 1.15f, 0.72f, 0.26f, 0.16f)

            val carLat = lat + if (lat > 0) 7.5f else -7.5f
            val carX = pose.x + pose.rightX * carLat
            val carZ = pose.z + pose.rightZ * carLat
            mb.addOrientedBox(carX, pose.y + 0.65f, carZ, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 4.1f, 0.85f, 1.75f, if (lat > 0) 0.86f else 0.18f, if (lat > 0) 0.88f else 0.30f, if (lat > 0) 0.90f else 0.48f, roughness = 0.24f, matId = ShaderLibrary.MAT_METAL)
            mb.addOrientedBox(carX, pose.y + 1.25f, carZ, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 2.1f, 0.60f, 1.55f, 0.12f, 0.16f, 0.22f, roughness = 0.10f, matId = ShaderLibrary.MAT_GLASS)
            if (isNightLit) {
                val hlLat = carLat + if (lat > 0) -2.1f else 2.1f
                mb.addBox(pose.x + pose.rightX * hlLat, pose.y + 0.68f, pose.z + pose.rightZ * hlLat, 0.2f, 0.22f, 1.2f, 1.0f, 0.94f, 0.76f, emissive = 1.0f)
            }
        }
    }

    private fun buildCorridorScenery(
        mb: LitMeshBuilder,
        startS: Float,
        endS: Float,
        centerS: Float,
        preset: GraphicsPreset,
        isNightLit: Boolean
    ) {
        val spacing = when (preset) {
            GraphicsPreset.LITE -> 52f
            GraphicsPreset.BALANCED -> 36f
            GraphicsPreset.HIGH -> 26f
            GraphicsPreset.ULTRA -> 22f
        }
        var s = floor(startS / spacing) * spacing
        val tjBaratS = BogorLineRoute.stations[13].distanceMeters

        while (s < endS) {
            val slotIndex = (s / spacing).toInt()
            val pose = TrackSpline.sample(s)
            val elevated = BogorLineRoute.isElevatedAt(s)
            val baseY = if (elevated) pose.y - 7.6f else pose.y - 0.4f

            val nearStation = BogorLineRoute.allTrackStructures.any { abs(it.distanceMeters - s) < 110f }
            val nearCrossing = BogorLineRoute.levelCrossings.any { abs(it.distanceMeters - s) < 28f }
            val nearJakartaKota = s < 225f
            val nearMonasPark = abs(s - BogorLineRoute.gambirMeters) < 520f
            val inUiCampusZone = s in BogorLineRoute.uiStartMeters..BogorLineRoute.uiEndMeters
            val nearDepokYard = s in (BogorLineRoute.dipoDepokStartMeters - 100f)..(BogorLineRoute.dipoDepokEndMeters + 120f)
            val nearTanjungBaratTod = abs(s - tjBaratS) < 140f

            for (side in floatArrayOf(1f, -1f)) {
                if (nearJakartaKota) continue
                if (side > 0 && nearDepokYard) continue
                if (nearTanjungBaratTod) continue

                val hash = pseudoHash(slotIndex * 31 + if (side > 0) 17 else 73)
                val hash2 = pseudoHash(slotIndex * 53 + if (side > 0) 41 else 97)
                val hash3 = pseudoHash(slotIndex * 89 + if (side > 0) 13 else 59)

                val minDist = when {
                    nearStation -> 19f
                    s in BogorLineRoute.lentengStartMeters..BogorLineRoute.lentengEndMeters -> 16f
                    else -> 12.0f
                }
                val lateralDist = minDist + hash * 28f
                val lateral = if (side > 0) lateralDist else ONCOMING_TRACK_LATERAL - lateralDist
                val bx = pose.x + pose.rightX * lateral
                val bz = pose.z + pose.rightZ * lateral

                val forceGreenPark = (side > 0 && (nearMonasPark || inUiCampusZone))
                val forceMargondaTowers = (side < 0 && inUiCampusZone)
                val urbanDensity = when {
                    forceGreenPark -> 0.0f
                    forceMargondaTowers -> 0.95f
                    else -> (1f - (s / (BogorLineRoute.TOTAL_LENGTH_METERS * 0.78f))).coerceIn(0.22f, 1.0f)
                }

                if (!nearCrossing && hash2 < urbanDensity) {
                    val isTower = (s < 16_500f && hash3 > 0.65f) || (forceMargondaTowers && hash3 > 0.45f)
                    val width = if (isTower) 13f + hash * 12f else 6.8f + hash * 7.5f
                    val depth = if (isTower) 13f + hash2 * 12f else 7.2f + hash2 * 7.5f
                    val height = when {
                        isTower -> 26f + hash3 * 48f
                        s < 16_000f -> 8f + hash3 * 13f
                        else -> 4.2f + hash3 * 5.2f
                    }

                    val palette = slotIndex.and(3)
                    val (r, g, b) = when (palette) {
                        0 -> Triple(0.76f, 0.75f, 0.72f)
                        1 -> Triple(0.62f, 0.70f, 0.78f)
                        2 -> Triple(0.80f, 0.70f, 0.60f)
                        else -> Triple(0.74f, 0.78f, 0.74f)
                    }

                    mb.addOrientedBox(
                        bx, baseY + height * 0.5f, bz,
                        pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ,
                        width, height, depth,
                        r, g, b,
                        roughness = if (isTower) 0.35f else 0.72f,
                        matId = ShaderLibrary.MAT_BUILDING_FACADE
                    )

                    if (isTower) {
                        mb.addOrientedBox(bx, baseY + height + 1.5f, bz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, width * 0.52f, 3.0f, depth * 0.52f, 0.54f, 0.58f, 0.64f, roughness = 0.50f, matId = ShaderLibrary.MAT_METAL)
                        mb.addVerticalCylinder(bx, baseY + height + 3.0f, bz, 0.16f, 0.06f, 7.5f, 5, 0.76f, 0.78f, 0.82f, roughness = 0.30f, matId = ShaderLibrary.MAT_METAL)
                        mb.addBox(bx, baseY + height + 10.6f, bz, 0.45f, 0.45f, 0.45f, 1.0f, 0.16f, 0.14f, emissive = 1.0f)
                    } else if (height < 11.5f) {
                        val roofR = 0.68f + (hash - 0.5f) * 0.12f
                        val roofG = 0.27f + (hash2 - 0.5f) * 0.06f
                        mb.addHippedRoof(bx, baseY + height, bz, pose.rightX, pose.rightZ, pose.fwdX, pose.fwdZ, width + 1.1f, depth + 1.1f, 2.2f + hash * 1.4f, roofR, roofG, 0.16f)
                    }
                } else {
                    if (hash3 > 0.62f) {
                        mb.addPalmTree(bx, baseY, bz, 7.5f + hash * 4.5f, hash2 * 6.28f)
                    } else {
                        val treeH = if (inUiCampusZone && side > 0) 7.5f + hash3 * 6.5f else 5.2f + hash3 * 5.6f
                        val canopyR = if (inUiCampusZone && side > 0) 3.4f + hash * 2.8f else 2.6f + hash * 2.5f
                        mb.addVerticalCylinder(bx, baseY, bz, 0.36f, 0.22f, treeH * 0.52f, 6, 0.38f, 0.27f, 0.18f, roughness = 0.88f)
                        val gShade = 0.34f + hash2 * 0.22f
                        mb.addVerticalCylinder(bx, baseY + treeH * 0.42f, bz, canopyR, canopyR * 0.62f, treeH * 0.48f, 7, 0.14f, gShade, 0.13f, roughness = 0.82f, matId = ShaderLibrary.MAT_FOLIAGE)
                        mb.addVerticalCylinder(bx, baseY + treeH * 0.78f, bz, canopyR * 0.68f, 0.25f, treeH * 0.36f, 7, 0.18f, gShade + 0.07f, 0.15f, roughness = 0.82f, matId = ShaderLibrary.MAT_FOLIAGE)
                    }
                }

                if (s < 18_000f && !forceGreenPark && preset.detailDensity >= 2 && hash > 0.48f) {
                    val farLat = if (side > 0) 62f + hash2 * 55f else ONCOMING_TRACK_LATERAL - 62f - hash2 * 55f
                    val fx = pose.x + pose.rightX * farLat
                    val fz = pose.z + pose.rightZ * farLat
                    val fh = 32f + hash3 * 64f
                    mb.addOrientedBox(fx, baseY + fh * 0.5f, fz, pose.rightX, pose.rightZ, pose.fwdX, 0f, pose.fwdZ, 18f + hash * 12f, fh, 18f + hash2 * 12f, 0.58f, 0.66f, 0.74f, roughness = 0.35f, matId = ShaderLibrary.MAT_BUILDING_FACADE)
                }

                if (!nearStation && !nearCrossing && s > BogorLineRoute.viaductEndMeters && !forceMargondaTowers && hash > 0.34f) {
                    val closeLat = if (side > 0) 8.4f + hash2 * 3.0f else ONCOMING_TRACK_LATERAL - 8.4f - hash2 * 3.0f
                    val tx = pose.x + pose.rightX * closeLat
                    val tz = pose.z + pose.rightZ * closeLat
                    if (hash2 > 0.76f) {
                        mb.addPalmTree(tx, baseY, tz, 6.2f + hash * 3.0f, hash3 * 6.28f)
                    } else {
                        mb.addVerticalCylinder(tx, baseY, tz, 0.24f, 0.16f, 2.5f, 5, 0.36f, 0.25f, 0.17f, roughness = 0.88f)
                        mb.addVerticalCylinder(tx, baseY + 2.1f, tz, 2.2f, 0.55f, 3.0f, 6, 0.15f, 0.44f, 0.16f, roughness = 0.82f, matId = ShaderLibrary.MAT_FOLIAGE)
                    }
                }
            }

            s += spacing
        }

        // Iconic Monas (Monumen Nasional) directly WEST (+right) of Stasiun Gambir!
        val gmrS = BogorLineRoute.gambirMeters
        if (gmrS in (startS - 500f)..(endS + 500f)) {
            val gPose = TrackSpline.sample(gmrS)
            val mx = gPose.x + gPose.rightX * 155f
            val mz = gPose.z + gPose.rightZ * 155f
            val my = gPose.y - 7.6f
            mb.addBox(mx, my + 8f, mz, 26f, 16f, 26f, 0.90f, 0.90f, 0.88f, roughness = 0.52f)
            mb.addVerticalCylinder(mx, my + 16f, mz, 4.6f, 2.6f, 94f, 4, 0.95f, 0.95f, 0.93f, roughness = 0.42f)
            mb.addVerticalCylinder(mx, my + 110f, mz, 3.2f, 0.2f, 14f, 6, 1.0f, 0.84f, 0.16f, emissive = if (isNightLit) 1.0f else 0.55f, roughness = 0.18f, matId = ShaderLibrary.MAT_METAL)
        }

        // Majestic Mount Salak (southwest) & Mount Gede-Pangrango (southeast) silhouettes approaching Bogor!
        if (centerS > BogorLineRoute.TOTAL_LENGTH_METERS * 0.45f) {
            val anchor = TrackSpline.sample(min(BogorLineRoute.TOTAL_LENGTH_METERS, centerS + preset.drawDistanceMeters * 0.78f))
            val salakX = anchor.x + anchor.fwdX * 380f + anchor.rightX * 290f
            val salakZ = anchor.z + anchor.fwdZ * 380f + anchor.rightZ * 290f
            mb.addVerticalCylinder(salakX, anchor.y - 40f, salakZ, 340f, 26f, 245f, 7, 0.24f, 0.34f, 0.40f, roughness = 0.95f, matId = ShaderLibrary.MAT_FOLIAGE)
            val gedeX = anchor.x + anchor.fwdX * 420f - anchor.rightX * 310f
            val gedeZ = anchor.z + anchor.fwdZ * 420f - anchor.rightZ * 310f
            mb.addVerticalCylinder(gedeX, anchor.y - 40f, gedeZ, 380f, 34f, 285f, 7, 0.22f, 0.31f, 0.42f, roughness = 0.95f, matId = ShaderLibrary.MAT_FOLIAGE)
        }
    }

    /**
     * Adds a solid closed 3D sloped butterfly roof slab between poses p0 -> p1 and lateral edges latA < latB,
     * with crisp corrugated metallic upper surface and bright painted underside + proper outward normals!
     */
    private fun addSlopedCanopySlab(
        mb: LitMeshBuilder,
        p0: TrackPose,
        p1: TrackPose,
        latA: Float,
        yA: Float,
        latB: Float,
        yB: Float,
        thickness: Float,
        topR: Float,
        topG: Float,
        topB: Float,
        botR: Float,
        botG: Float,
        botB: Float
    ) {
        val x0A = p0.x + p0.rightX * latA; val z0A = p0.z + p0.rightZ * latA
        val x0B = p0.x + p0.rightX * latB; val z0B = p0.z + p0.rightZ * latB
        val x1B = p1.x + p1.rightX * latB; val z1B = p1.z + p1.rightZ * latB
        val x1A = p1.x + p1.rightX * latA; val z1A = p1.z + p1.rightZ * latA

        val y0AT = p0.y + yA;             val y0BT = p0.y + yB
        val y1BT = p1.y + yB;             val y1AT = p1.y + yA
        val y0AB = y0AT - thickness;      val y0BB = y0BT - thickness
        val y1BB = y1BT - thickness;      val y1AB = y1AT - thickness

        // Top metallic roof surface (+UP normal)
        mb.addQuad(x0A, y0AT, z0A, x0B, y0BT, z0B, x1B, y1BT, z1B, x1A, y1AT, z1A, topR, topG, topB, roughness = 0.36f, matId = ShaderLibrary.MAT_METAL)
        // Underside bright painted soffit (-UP normal, visible from cab & platforms!)
        mb.addQuad(x0B, y0BB, z0B, x0A, y0AB, z0A, x1A, y1AB, z1A, x1B, y1BB, z1B, botR, botG, botB, roughness = 0.62f, matId = ShaderLibrary.MAT_CONCRETE)
        // Outer B-edge (+right normal) & A-edge (-right normal)
        mb.addQuad(x0B, y0BB, z0B, x1B, y1BB, z1B, x1B, y1BT, z1B, x0B, y0BT, z0B, topR * 0.85f, topG * 0.85f, topB * 0.85f, roughness = 0.42f, matId = ShaderLibrary.MAT_METAL)
        mb.addQuad(x1A, y1AB, z1A, x0A, y0AB, z0A, x0A, y0AT, z0A, x1A, y1AT, z1A, topR * 0.85f, topG * 0.85f, topB * 0.85f, roughness = 0.42f, matId = ShaderLibrary.MAT_METAL)
        // Front (+fwd) & Back (-fwd) end caps
        mb.addQuad(x1B, y1BB, z1B, x1A, y1AB, z1A, x1A, y1AT, z1A, x1B, y1BT, z1B, topR * 0.88f, topG * 0.88f, topB * 0.88f, roughness = 0.42f, matId = ShaderLibrary.MAT_METAL)
        mb.addQuad(x0A, y0AB, z0A, x0B, y0BB, z0B, x0B, y0BT, z0B, x0A, y0AT, z0A, topR * 0.88f, topG * 0.88f, topB * 0.88f, roughness = 0.42f, matId = ShaderLibrary.MAT_METAL)
    }

    /**
     * Adds a clean 3D rectangular structural steel/concrete strut connecting any two world points A -> B
     * (used for diagonal V-butterfly truss braces, hydraulic buffer stop A-frames, and vault arch ribs).
     */
    private fun addPointToPointStrut(
        mb: LitMeshBuilder,
        ax: Float, ay: Float, az: Float,
        bx: Float, by: Float, bz: Float,
        thickness: Float,
        r: Float, g: Float, b: Float,
        roughness: Float = 0.45f,
        matId: Float = ShaderLibrary.MAT_CONCRETE
    ) {
        val dx = bx - ax; val dy = by - ay; val dz = bz - az
        val len = sqrt(dx * dx + dy * dy + dz * dz)
        if (len < 1e-4f) return
        val dirX = dx / len; val dirY = dy / len; val dirZ = dz / len

        // Pick orthogonal right-handed frame (U, V, D) with U x V = D
        var refX = 0f; var refY = 1f; var refZ = 0f
        if (abs(dirY) > 0.92f) {
            refX = 1f; refY = 0f; refZ = 0f
        }
        var ux = dirY * refZ - dirZ * refY
        var uy = dirZ * refX - dirX * refZ
        var uz = dirX * refY - dirY * refX
        val uLen = sqrt(ux * ux + uy * uy + uz * uz).coerceAtLeast(1e-4f)
        ux /= uLen; uy /= uLen; uz /= uLen

        // V = D x U -> verify U x V = D!
        val vx = dirY * uz - dirZ * uy
        val vy = dirZ * ux - dirX * uz
        val vz = dirX * uy - dirY * ux

        val h = thickness * 0.5f
        val uxh = ux * h; val uyh = uy * h; val uzh = uz * h
        val vxh = vx * h; val vyh = vy * h; val vzh = vz * h

        val a00x = ax - uxh - vxh; val a00y = ay - uyh - vyh; val a00z = az - uzh - vzh
        val a10x = ax + uxh - vxh; val a10y = ay + uyh - vyh; val a10z = az + uzh - vzh
        val a11x = ax + uxh + vxh; val a11y = ay + uyh + vyh; val a11z = az + uzh + vzh
        val a01x = ax - uxh + vxh; val a01y = ay - uyh + vyh; val a01z = az - uzh + vzh

        val b00x = bx - uxh - vxh; val b00y = by - uyh - vyh; val b00z = bz - uzh - vzh
        val b10x = bx + uxh - vxh; val b10y = by + uyh - vyh; val b10z = bz + uzh - vzh
        val b11x = bx + uxh + vxh; val b11y = by + uyh + vyh; val b11z = bz + uzh + vzh
        val b01x = bx - uxh + vxh; val b01y = by - uyh + vyh; val b01z = bz - uzh + vzh

        // 4 side faces + 2 end caps with verified outward CCW normals
        mb.addQuad(a10x, a10y, a10z, a11x, a11y, a11z, b11x, b11y, b11z, b10x, b10y, b10z, r, g, b, roughness = roughness, matId = matId)
        mb.addQuad(a01x, a01y, a01z, a00x, a00y, a00z, b00x, b00y, b00z, b01x, b01y, b01z, r * 0.92f, g * 0.92f, b * 0.92f, roughness = roughness, matId = matId)
        mb.addQuad(a11x, a11y, a11z, a01x, a01y, a01z, b01x, b01y, b01z, b11x, b11y, b11z, r * 1.03f, g * 1.03f, b * 1.03f, roughness = roughness, matId = matId)
        mb.addQuad(a00x, a00y, a00z, a10x, a10y, a10z, b10x, b10y, b10z, b00x, b00y, b00z, r * 0.85f, g * 0.85f, b * 0.85f, roughness = roughness, matId = matId)
        mb.addQuad(b00x, b00y, b00z, b10x, b10y, b10z, b11x, b11y, b11z, b01x, b01y, b01z, r * 0.94f, g * 0.94f, b * 0.94f, roughness = roughness, matId = matId)
        mb.addQuad(a01x, a01y, a01z, a11x, a11y, a11z, a10x, a10y, a10z, a00x, a00y, a00z, r * 0.94f, g * 0.94f, b * 0.94f, roughness = roughness, matId = matId)
    }

    private fun addStripQuad(
        mb: LitMeshBuilder,
        p0: TrackPose,
        p1: TrackPose,
        latLeft: Float,
        latRight: Float,
        yOffsetLeft: Float,
        yOffsetRight: Float,
        r: Float,
        g: Float,
        b: Float,
        roughness: Float = 0.75f,
        matId: Float = ShaderLibrary.MAT_CONCRETE
    ) {
        val x0L = p0.x + p0.rightX * latLeft
        val y0L = p0.y + yOffsetLeft
        val z0L = p0.z + p0.rightZ * latLeft

        val x0R = p0.x + p0.rightX * latRight
        val y0R = p0.y + yOffsetRight
        val z0R = p0.z + p0.rightZ * latRight

        val x1R = p1.x + p1.rightX * latRight
        val y1R = p1.y + yOffsetRight
        val z1R = p1.z + p1.rightZ * latRight

        val x1L = p1.x + p1.rightX * latLeft
        val y1L = p1.y + yOffsetLeft
        val z1L = p1.z + p1.rightZ * latLeft

        mb.addQuad(x0L, y0L, z0L, x0R, y0R, z0R, x1R, y1R, z1R, x1L, y1L, z1L, r, g, b, roughness = roughness, matId = matId)
    }

    private fun addExtrudedWall(
        mb: LitMeshBuilder,
        p0: TrackPose,
        p1: TrackPose,
        latCenter: Float,
        yBot: Float,
        yTop: Float,
        thickness: Float,
        r: Float,
        g: Float,
        b: Float
    ) {
        val halfT = thickness * 0.5f
        val latIn = latCenter - halfT
        val latOut = latCenter + halfT
        addStripQuad(mb, p0, p1, latIn, latOut, yTop, yTop, r * 1.04f, g * 1.04f, b * 1.04f, roughness = 0.75f)
        mb.addQuad(
            p0.x + p0.rightX * latIn, p0.y + yBot, p0.z + p0.rightZ * latIn,
            p1.x + p1.rightX * latIn, p1.y + yBot, p1.z + p1.rightZ * latIn,
            p1.x + p1.rightX * latIn, p1.y + yTop, p1.z + p1.rightZ * latIn,
            p0.x + p0.rightX * latIn, p0.y + yTop, p0.z + p0.rightZ * latIn,
            r * 0.92f, g * 0.92f, b * 0.92f, roughness = 0.78f
        )
        mb.addQuad(
            p1.x + p1.rightX * latOut, p1.y + yBot, p1.z + p1.rightZ * latOut,
            p0.x + p0.rightX * latOut, p0.y + yBot, p0.z + p0.rightZ * latOut,
            p0.x + p0.rightX * latOut, p0.y + yTop, p0.z + p0.rightZ * latOut,
            p1.x + p1.rightX * latOut, p1.y + yTop, p1.z + p1.rightZ * latOut,
            r * 0.92f, g * 0.92f, b * 0.92f, roughness = 0.78f
        )
    }

    private fun pseudoHash(seed: Int): Float {
        val s = sin(seed * 12.9898f + 78.233f) * 43758.5453f
        return abs(s - floor(s))
    }
}
