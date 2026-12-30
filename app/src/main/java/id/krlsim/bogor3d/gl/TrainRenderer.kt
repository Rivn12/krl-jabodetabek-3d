package id.krlsim.bogor3d.gl

import android.content.res.AssetManager
import android.opengl.GLES30
import android.opengl.Matrix
import id.krlsim.bogor3d.model.SimSnapshot
import id.krlsim.bogor3d.model.TrainSpec
import id.krlsim.bogor3d.simulation.TrackSpline
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Upgraded Graphics v2 3D Rolling Stock & Cab Renderer:
 * - Articulated 8-car KRL consist supporting BOTH:
 *   1) Real-world high-detail glTF 2.0 Binary (.glb) models placed in `assets/models/`
 *      (`<trainId>_lead.glb`, `<trainId>_mid.glb`, `<trainId>_tail.glb`, or `<trainId>.glb`), AND
 *   2) Automatic fallback to our procedural corrugated stainless-steel JR 205 mesh.
 * - Detailed JR 205 / Commuter 3D Driver Cab Interior with multi-tier dashboard, locomotive radio,
 *   12 backlit labeled indicator lamps, high-res gauges with dual rotating needles, chrome Master
 *   Controller handle, overhead car ID plate, sun visor, wiper arm, and hanging Lin Bogor timetable.
 */
class TrainRenderer(private val assetManager: AssetManager? = null) {

    private val cabStaticMesh: LitMesh
    private val needleRedMesh: LitMesh
    private val needleWhiteMesh: LitMesh
    private val darkMetalBarMesh: LitMesh
    private val chromeKnobMesh: LitMesh
    private val leadCarMeshes = mutableMapOf<String, LitMesh>()
    private val midCarMeshes = mutableMapOf<String, LitMesh>()
    private val tailCarMeshes = mutableMapOf<String, LitMesh>()
    private val doorLeafMeshes = mutableMapOf<String, LitMesh>()

    // Optional real-world .glb models loaded from assets/models/ (null entry = checked & absent)
    private val glbLeadModels = mutableMapOf<String, GlbGpuModel?>()
    private val glbMidModels = mutableMapOf<String, GlbGpuModel?>()
    private val glbTailModels = mutableMapOf<String, GlbGpuModel?>()

    private val modelMat = FloatArray(16)
    private val doorMat = FloatArray(16)
    private val mvpMat = FloatArray(16)
    private val localMat = FloatArray(16)

    init {
        cabStaticMesh = buildCabStaticMesh()
        needleRedMesh = LitMeshBuilder(512).apply {
            addBox(0f, 0.35f, 0f, 1f, 1f, 1f, 1.0f, 0.24f, 0.18f, emissive = 0.90f, roughness = 0.3f)
        }.uploadToGpu()
        needleWhiteMesh = LitMeshBuilder(512).apply {
            addBox(0f, 0.35f, 0f, 1f, 1f, 1f, 0.95f, 0.97f, 1.0f, emissive = 0.85f, roughness = 0.3f)
        }.uploadToGpu()
        darkMetalBarMesh = LitMeshBuilder(512).apply {
            addBox(0f, 0.32f, 0f, 1f, 1f, 1f, 0.16f, 0.18f, 0.22f, roughness = 0.35f, matId = ShaderLibrary.MAT_METAL)
        }.uploadToGpu()
        chromeKnobMesh = LitMeshBuilder(512).apply {
            addBox(0f, 0f, 0f, 1f, 1f, 1f, 0.78f, 0.82f, 0.86f, roughness = 0.18f, matId = ShaderLibrary.MAT_METAL)
        }.uploadToGpu()
    }

    fun hasGlbModel(trainId: String): Boolean {
        if (assetManager == null) return false
        return getOrLoadGlb(glbLeadModels, trainId, "models/${trainId}_lead.glb", "models/${trainId}.glb") != null
    }

    private fun getOrLoadGlb(
        cache: MutableMap<String, GlbGpuModel?>,
        trainId: String,
        vararg candidates: String
    ): GlbGpuModel? {
        if (cache.containsKey(trainId)) return cache[trainId]
        val am = assetManager ?: return null
        val loaded = GlbGpuModel.loadFromAssets(am, *candidates)
        cache[trainId] = loaded
        return loaded
    }

    fun release() {
        cabStaticMesh.delete()
        needleRedMesh.delete()
        needleWhiteMesh.delete()
        darkMetalBarMesh.delete()
        chromeKnobMesh.delete()
        leadCarMeshes.values.forEach { it.delete() }
        midCarMeshes.values.forEach { it.delete() }
        tailCarMeshes.values.forEach { it.delete() }
        doorLeafMeshes.values.forEach { it.delete() }
        leadCarMeshes.clear()
        midCarMeshes.clear()
        tailCarMeshes.clear()
        doorLeafMeshes.clear()
        val deletedGlb = mutableSetOf<GlbGpuModel>()
        (glbLeadModels.values + glbMidModels.values + glbTailModels.values).forEach { m ->
            if (m != null && deletedGlb.add(m)) m.delete()
        }
        glbLeadModels.clear()
        glbMidModels.clear()
        glbTailModels.clear()
    }

    internal enum class CarRole { LEAD, MIDDLE, TAIL }

    /**
     * Renders a tightly coupled articulated KRL consist using exact 3D arc-length TrackSpline sampling.
     * Uses `.glb` model from `assets/models/` when available; otherwise seamlessly renders procedural mesh
     * with animated 3D sliding passenger doors driven by [doorOpenProgress] (0 closed .. 1 open).
     */
    fun drawConsist(
        shaders: ShaderLibrary,
        viewProjOrLightSpace: FloatArray,
        headDistanceMeters: Float,
        direction: Int,
        lateralOffsetMeters: Float,
        trainSpec: TrainSpec,
        carCount: Int,
        depthOnly: Boolean = false,
        doorOpenProgress: Float = 0f,
        leftDoorOpenProgress: Float = doorOpenProgress,
        rightDoorOpenProgress: Float = doorOpenProgress,
        bindGltfUniforms: (() -> Unit)? = null
    ) {
        val glbLead = getOrLoadGlb(glbLeadModels, trainSpec.id, "models/${trainSpec.id}_lead.glb", "models/${trainSpec.id}.glb")
        val glbMid = getOrLoadGlb(glbMidModels, trainSpec.id, "models/${trainSpec.id}_mid.glb", "models/${trainSpec.id}.glb")
        val glbTail = getOrLoadGlb(glbTailModels, trainSpec.id, "models/${trainSpec.id}_tail.glb", "models/${trainSpec.id}.glb")
        val usingAnyGlb = glbLead != null || glbMid != null || glbTail != null

        val leadMesh = if (glbLead == null) leadCarMeshes.getOrPut(trainSpec.id) { buildTrainCarMesh(trainSpec, CarRole.LEAD) } else null
        val midMesh = if (glbMid == null) midCarMeshes.getOrPut(trainSpec.id) { buildTrainCarMesh(trainSpec, CarRole.MIDDLE) } else null
        val tailMesh = if (glbTail == null) tailCarMeshes.getOrPut(trainSpec.id) { buildTrainCarMesh(trainSpec, CarRole.TAIL) } else null
        val doorLeaf = if (!usingAnyGlb) doorLeafMeshes.getOrPut(trainSpec.id) { buildDoorLeafMesh(trainSpec) } else null
        val carPitch = trainSpec.carLengthMeters + 0.44f
        val leftDoorSlideOffset = leftDoorOpenProgress.coerceIn(0f, 1f) * 0.62f
        val rightDoorSlideOffset = rightDoorOpenProgress.coerceIn(0f, 1f) * 0.62f

        if (!depthOnly && usingAnyGlb) {
            GLES30.glUseProgram(shaders.gltfProgram)
            bindGltfUniforms?.invoke()
        }
        var currentProg = if (depthOnly) shaders.shadowProgram else if (usingAnyGlb) shaders.gltfProgram else shaders.worldProgram
        GLES30.glUseProgram(currentProg)

        for (carIdx in 0 until carCount) {
            val carCenterS = headDistanceMeters - direction * (trainSpec.carLengthMeters * 0.5f + carIdx * carPitch)
            val frontBogieS = carCenterS + direction * 6.8f
            val rearBogieS = carCenterS - direction * 6.8f

            val pf = TrackSpline.sample(frontBogieS)
            val pr = TrackSpline.sample(rearBogieS)

            val fx = pf.x + pf.rightX * lateralOffsetMeters
            val fy = pf.y
            val fz = pf.z + pf.rightZ * lateralOffsetMeters

            val rx = pr.x + pr.rightX * lateralOffsetMeters
            val ry = pr.y
            val rz = pr.z + pr.rightZ * lateralOffsetMeters

            val cx = (fx + rx) * 0.5f
            val cy = (fy + ry) * 0.5f
            val cz = (fz + rz) * 0.5f

            val dx = fx - rx
            val dy = fy - ry
            val dz = fz - rz
            val horizLen = sqrt(dx * dx + dz * dz).coerceAtLeast(0.001f)
            val yawDeg = (atan2(dx, -dz) * 180.0 / PI).toFloat()
            val pitchDeg = (atan2(dy, horizLen) * 180.0 / PI).toFloat()

            Matrix.setIdentityM(modelMat, 0)
            Matrix.translateM(modelMat, 0, cx, cy, cz)
            Matrix.rotateM(modelMat, 0, -yawDeg, 0f, 1f, 0f)
            Matrix.rotateM(modelMat, 0, pitchDeg, 1f, 0f, 0f)
            Matrix.multiplyMM(mvpMat, 0, viewProjOrLightSpace, 0, modelMat, 0)

            val glbModel = when {
                carIdx == 0 -> glbLead
                carIdx == carCount - 1 -> glbTail
                else -> glbMid
            }
            if (glbModel != null) {
                if (depthOnly) {
                    glbModel.drawDepth(shaders, mvpMat)
                } else {
                    if (currentProg != shaders.gltfProgram) {
                        currentProg = shaders.gltfProgram
                        GLES30.glUseProgram(currentProg)
                        bindGltfUniforms?.invoke()
                    }
                    glbModel.drawColor(shaders, modelMat, mvpMat)
                }
            } else {
                if (depthOnly) {
                    GLES30.glUniformMatrix4fv(shaders.shLightMvp, 1, false, mvpMat, 0)
                } else {
                    if (currentProg != shaders.worldProgram) {
                        currentProg = shaders.worldProgram
                        GLES30.glUseProgram(currentProg)
                    }
                    GLES30.glUniformMatrix4fv(shaders.wModel, 1, false, modelMat, 0)
                    GLES30.glUniformMatrix4fv(shaders.wMvp, 1, false, mvpMat, 0)
                }
                val mesh = when {
                    carIdx == 0 -> leadMesh
                    carIdx == carCount - 1 -> tailMesh
                    else -> midMesh
                }
                mesh?.draw()

                // Render animated 3D sliding door leaves (slide smoothly outward along Z when train stops!)
                if (!depthOnly && doorLeaf != null) {
                    val doorCenters = floatArrayOf(-7.15f, -2.38f, 2.38f, 7.15f)
                    val leafHalf = 0.34f
                    val doorSideX = 1.415f // tucked cleanly inside pocket when open
                    for (sideSign in floatArrayOf(-1f, 1f)) {
                        val sideSlide = if (sideSign < 0f) leftDoorSlideOffset else rightDoorSlideOffset
                        for (dz in doorCenters) {
                            for (leafSign in floatArrayOf(-1f, 1f)) {
                                val lz = dz + leafSign * (leafHalf + sideSlide)
                                System.arraycopy(modelMat, 0, doorMat, 0, 16)
                                Matrix.translateM(doorMat, 0, sideSign * doorSideX, 2.24f, lz)
                                if (sideSign < 0f) Matrix.rotateM(doorMat, 0, 180f, 0f, 1f, 0f)
                                Matrix.multiplyMM(mvpMat, 0, viewProjOrLightSpace, 0, doorMat, 0)
                                GLES30.glUniformMatrix4fv(shaders.wModel, 1, false, doorMat, 0)
                                GLES30.glUniformMatrix4fv(shaders.wMvp, 1, false, mvpMat, 0)
                                doorLeaf.draw()
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * Renders crisp textured decals on the articulated KRL consist:
     * - Front & rear wide amber LED destination matrix (e.g. "1246  BOGOR")
     * - Authentic KAI logo centered on the crimson-maroon front & rear nose panels
     * - KAI Commuter side livery badges flanking the cab & passenger doors
     */
    fun drawConsistDecals(
        shaders: ShaderLibrary,
        atlas: TextureSignAtlas,
        viewProj: FloatArray,
        headDistanceMeters: Float,
        direction: Int,
        lateralOffsetMeters: Float,
        trainSpec: TrainSpec,
        carCount: Int,
        trainNumber: String,
        destination: String,
        fogColor: FloatArray,
        fogDensity: Float,
        cameraPos: FloatArray,
        isNightLit: Boolean
    ) {
        val carPitch = trainSpec.carLengthMeters + 0.44f
        val halfLen = trainSpec.carLengthMeters * 0.5f
        val sideHalf = 1.462f
        val ledTex = atlas.getLedDestinationTexture(trainNumber, destination)
        val ledEmissive = if (isNightLit) 1.0f else 0.92f
        val logoEmissive = if (isNightLit) 0.65f else 0.28f

        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glEnable(GLES30.GL_CULL_FACE)

        for (carIdx in 0 until carCount) {
            val carCenterS = headDistanceMeters - direction * (trainSpec.carLengthMeters * 0.5f + carIdx * carPitch)
            val pf = TrackSpline.sample(carCenterS + direction * 6.8f)
            val pr = TrackSpline.sample(carCenterS - direction * 6.8f)

            val fx = pf.x + pf.rightX * lateralOffsetMeters
            val fy = pf.y
            val fz = pf.z + pf.rightZ * lateralOffsetMeters
            val rx = pr.x + pr.rightX * lateralOffsetMeters
            val ry = pr.y
            val rz = pr.z + pr.rightZ * lateralOffsetMeters

            val cx = (fx + rx) * 0.5f
            val cy = (fy + ry) * 0.5f
            val cz = (fz + rz) * 0.5f
            val dx = fx - rx; val dy = fy - ry; val dz = fz - rz
            val horizLen = sqrt(dx * dx + dz * dz).coerceAtLeast(0.001f)
            val yawDeg = (atan2(dx, -dz) * 180.0 / PI).toFloat()
            val pitchDeg = (atan2(dy, horizLen) * 180.0 / PI).toFloat()

            Matrix.setIdentityM(modelMat, 0)
            Matrix.translateM(modelMat, 0, cx, cy, cz)
            Matrix.rotateM(modelMat, 0, -yawDeg, 0f, 1f, 0f)
            Matrix.rotateM(modelMat, 0, pitchDeg, 1f, 0f, 0f)

            fun drawDecal(texId: Int, tx: Float, ty: Float, tz: Float, ryDeg: Float, w: Float, h: Float, em: Float) {
                System.arraycopy(modelMat, 0, localMat, 0, 16)
                Matrix.translateM(localMat, 0, tx, ty, tz)
                Matrix.rotateM(localMat, 0, ryDeg, 0f, 1f, 0f)
                Matrix.scaleM(localMat, 0, w, h, 1f)
                Matrix.multiplyMM(mvpMat, 0, viewProj, 0, localMat, 0)
                atlas.drawTexturedQuad(
                    shaders = shaders,
                    textureId = texId,
                    mvpMatrix = mvpMat,
                    modelMatrix = localMat,
                    emissive = em,
                    fogColor = fogColor,
                    fogDensity = fogDensity,
                    cameraPos = cameraPos
                )
            }

            if (carIdx == 0) {
                // Front LEAD cab face (-Z outward normal -> rotate Y by 180 deg)
                val frontZ = -(halfLen + 0.138f)
                drawDecal(ledTex, 0f, 3.44f, frontZ, 180f, 2.26f, 0.34f, ledEmissive)
                drawDecal(atlas.kaiLogoTex, 0f, 1.94f, frontZ, 180f, 0.92f, 0.34f, if (isNightLit) 0.72f else 0.32f)
            }
            if (carIdx == carCount - 1) {
                // Rear TAIL cab face (+Z outward normal -> rotate Y by 0 deg)
                val rearZ = halfLen + 0.138f
                drawDecal(ledTex, 0f, 3.44f, rearZ, 0f, 2.26f, 0.34f, ledEmissive)
                drawDecal(atlas.kaiLogoTex, 0f, 1.94f, rearZ, 0f, 0.92f, 0.34f, if (isNightLit) 0.72f else 0.32f)
            }
            // Side KAI Commuter livery badge placed cleanly on the passenger waist band (clear of cab access door!)
            if (carIdx == 0 || carIdx == carCount - 1 || carIdx % 3 == 1) {
                val badgeZ = when {
                    carIdx == 0 -> -4.76f
                    carIdx == carCount - 1 -> 4.76f
                    else -> 0f
                }
                drawDecal(atlas.commuterBadgeTex, sideHalf, 1.77f, badgeZ, 90f, 0.96f, 0.24f, logoEmissive)
                drawDecal(atlas.commuterBadgeTex, -sideHalf, 1.77f, badgeZ, -90f, 0.96f, 0.24f, logoEmissive)
            }
        }

        GLES30.glDisable(GLES30.GL_BLEND)
    }

    /**
     * Draws the upgraded JR 205 / Commuter 3D Driver Cab Interior with 12 backlit lamps,
     * locomotive radio, dual-needle brake gauge, car ID plate, animated lever, and wiper.
     */
    fun drawCabInterior(
        shaders: ShaderLibrary,
        atlas: TextureSignAtlas,
        viewProj: FloatArray,
        cabWorldMatrix: FloatArray,
        snapshot: SimSnapshot,
        fogColor: FloatArray,
        fogDensity: Float,
        cameraPos: FloatArray
    ) {
        // 1. Static sculpted metallic cab interior
        GLES30.glUseProgram(shaders.worldProgram)
        Matrix.multiplyMM(mvpMat, 0, viewProj, 0, cabWorldMatrix, 0)
        GLES30.glUniformMatrix4fv(shaders.wModel, 1, false, cabWorldMatrix, 0)
        GLES30.glUniformMatrix4fv(shaders.wMvp, 1, false, mvpMat, 0)
        cabStaticMesh.draw()

        // 2. Textured gauges, 12 labeled indicator lamps, car plate, and hanging timetable
        val lamps = snapshot.cabLamps
        data class LampSpec(val x: Float, val active: Boolean, val r: Float, val g: Float, val b: Float)
        val lampList = listOf(
            // Group 1 (Left): PINTU, DAYA, TRAKSI, REM
            LampSpec(-0.68f, lamps.pintu, 0.22f, 0.96f, 0.42f),
            LampSpec(-0.56f, lamps.daya, 0.98f, 0.78f, 0.16f),
            LampSpec(-0.44f, lamps.traksi, 0.22f, 0.86f, 1.0f),
            LampSpec(-0.32f, lamps.rem, 0.98f, 0.58f, 0.16f),
            // Group 2 (Center): DARURAT, ATS, SLIP, VIG
            LampSpec(-0.14f, lamps.darurat, 1.0f, 0.16f, 0.18f),
            LampSpec(-0.02f, lamps.ats, 1.0f, 0.34f, 0.16f),
            LampSpec(0.10f, lamps.slip, 0.98f, 0.84f, 0.16f),
            LampSpec(0.22f, lamps.vigilance, 1.0f, 0.22f, 0.22f),
            // Group 3 (Right Auxiliary): BAT, COMP, MG, EG
            LampSpec(0.40f, true, 0.36f, 0.84f, 0.42f),
            LampSpec(0.51f, snapshot.brakePressureBar > 1.0f, 0.96f, 0.76f, 0.22f),
            LampSpec(0.62f, true, 0.34f, 0.84f, 0.46f),
            LampSpec(0.73f, false, 0.96f, 0.62f, 0.22f)
        )

        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)

        // Speedometer dial
        drawCabQuad(
            shaders, atlas, atlas.speedometerTex, viewProj, cabWorldMatrix,
            tx = -0.18f, ty = 1.91f, tz = -1.16f,
            rxDeg = -30f, ryDeg = 0f, rzDeg = 0f,
            w = 0.26f, h = 0.26f,
            emissive = 0.92f, fogColor = fogColor, fogDensity = fogDensity, cameraPos = cameraPos
        )
        // Duplex air brake gauge dial
        drawCabQuad(
            shaders, atlas, atlas.pressureGaugeTex, viewProj, cabWorldMatrix,
            tx = 0.16f, ty = 1.91f, tz = -1.16f,
            rxDeg = -30f, ryDeg = 0f, rzDeg = 0f,
            w = 0.24f, h = 0.24f,
            emissive = 0.92f, fogColor = fogColor, fogDensity = fogDensity, cameraPos = cameraPos
        )
        // Overhead car number plate (e.g. 205-46 / 6118 / 125-04)
        drawCabQuad(
            shaders, atlas, atlas.getCarPlateTexture(snapshot.trainSpec.carNumber), viewProj, cabWorldMatrix,
            tx = 0.34f, ty = 3.10f, tz = -1.35f,
            rxDeg = 0f, ryDeg = 0f, rzDeg = 0f,
            w = 0.32f, h = 0.088f,
            emissive = 0.65f, fogColor = fogColor, fogDensity = fogDensity, cameraPos = cameraPos
        )
        // Hanging LIN BOGOR timetable clipboard (flush in front of flat wooden backplate, zero Z-fighting!)
        drawCabQuad(
            shaders, atlas, atlas.timetableTex, viewProj, cabWorldMatrix,
            tx = 0.85f, ty = 2.52f, tz = -1.325f,
            rxDeg = 0f, ryDeg = 0f, rzDeg = 0f,
            w = 0.31f, h = 0.46f,
            emissive = 0.58f, fogColor = fogColor, fogDensity = fogDensity, cameraPos = cameraPos
        )

        // 12 Crisp labeled indicator lamps
        for ((idx, lamp) in lampList.withIndex()) {
            val br = if (lamp.active) 1.0f else 0.24f
            val texId = atlas.lampTextures.getOrElse(idx) { atlas.stopMarkerTex }
            drawCabQuad(
                shaders, atlas, texId, viewProj, cabWorldMatrix,
                tx = lamp.x, ty = 2.11f, tz = -1.21f,
                rxDeg = -16f, ryDeg = 0f, rzDeg = 0f,
                w = 0.105f, h = 0.050f,
                emissive = if (lamp.active) 1.0f else 0.08f,
                fogColor = fogColor, fogDensity = fogDensity, cameraPos = cameraPos,
                tintR = lamp.r * br, tintG = lamp.g * br, tintB = lamp.b * br, tintA = 1f
            )
        }
        GLES30.glDisable(GLES30.GL_BLEND)

        // 3. Rotating 3D Speedometer Needle + Duplex Brake Pressure Needles (MR white + BC red)
        GLES30.glUseProgram(shaders.worldProgram)
        val speedAngleDeg = 135f - (snapshot.speedKmh.coerceIn(0f, 120f) / 120f) * 270f
        drawDynamicMesh(
            shaders, needleRedMesh, viewProj, cabWorldMatrix,
            tx = -0.18f, ty = 1.915f, tz = -1.148f,
            rxDeg = -30f, ryDeg = 0f, rzDeg = speedAngleDeg,
            sx = 0.010f, sy = 0.095f, sz = 0.008f
        )
        // Main reservoir steady ~5.2 bar (white needle)
        val mrAngleDeg = 135f - (5.1f / 6f) * 270f
        drawDynamicMesh(
            shaders, needleWhiteMesh, viewProj, cabWorldMatrix,
            tx = 0.16f, ty = 1.915f, tz = -1.150f,
            rxDeg = -30f, ryDeg = 0f, rzDeg = mrAngleDeg,
            sx = 0.009f, sy = 0.086f, sz = 0.006f
        )
        // Brake cylinder live pressure (red needle)
        val bcAngleDeg = 135f - (snapshot.brakePressureBar.coerceIn(0f, 6f) / 6f) * 270f
        drawDynamicMesh(
            shaders, needleRedMesh, viewProj, cabWorldMatrix,
            tx = 0.16f, ty = 1.915f, tz = -1.146f,
            rxDeg = -30f, ryDeg = 0f, rzDeg = bcAngleDeg,
            sx = 0.011f, sy = 0.082f, sz = 0.008f
        )

        // 4. Animated 3D Master Controller Lever + Chrome T-Grip Handle
        val leverTiltDeg = when {
            snapshot.brakeNotch > 0 -> -snapshot.brakeNotch * 6.5f
            snapshot.powerNotch > 0 -> snapshot.powerNotch * 9.0f
            else -> 0f
        }
        drawDynamicMesh(
            shaders, darkMetalBarMesh, viewProj, cabWorldMatrix,
            tx = -0.58f, ty = 1.82f, tz = -0.96f,
            rxDeg = leverTiltDeg, ryDeg = 0f, rzDeg = 0f,
            sx = 0.038f, sy = 0.24f, sz = 0.038f
        )
        val tiltRad = (leverTiltDeg * PI / 180.0).toFloat()
        drawDynamicMesh(
            shaders, chromeKnobMesh, viewProj, cabWorldMatrix,
            tx = -0.58f,
            ty = 1.82f + cos(tiltRad) * 0.20f,
            tz = -0.96f + sin(tiltRad) * 0.20f,
            rxDeg = leverTiltDeg, ryDeg = 0f, rzDeg = 0f,
            sx = 0.15f, sy = 0.042f, sz = 0.042f
        )

        // 5. Animated Windshield Wiper Arm & Rubber Blade
        val wiperDeg = (snapshot.wiperAngleRad * 180.0 / PI).toFloat()
        drawDynamicMesh(
            shaders, darkMetalBarMesh, viewProj, cabWorldMatrix,
            tx = -0.06f, ty = 2.18f, tz = -1.52f,
            rxDeg = 0f, ryDeg = 0f, rzDeg = wiperDeg,
            sx = 0.022f, sy = 0.68f, sz = 0.022f
        )
    }

    private fun drawDynamicMesh(
        shaders: ShaderLibrary,
        mesh: LitMesh,
        viewProj: FloatArray,
        parentMat: FloatArray,
        tx: Float, ty: Float, tz: Float,
        rxDeg: Float, ryDeg: Float, rzDeg: Float,
        sx: Float, sy: Float, sz: Float
    ) {
        Matrix.setIdentityM(localMat, 0)
        Matrix.translateM(localMat, 0, tx, ty, tz)
        if (rxDeg != 0f) Matrix.rotateM(localMat, 0, rxDeg, 1f, 0f, 0f)
        if (ryDeg != 0f) Matrix.rotateM(localMat, 0, ryDeg, 0f, 1f, 0f)
        if (rzDeg != 0f) Matrix.rotateM(localMat, 0, rzDeg, 0f, 0f, 1f)
        Matrix.scaleM(localMat, 0, sx, sy, sz)
        Matrix.multiplyMM(modelMat, 0, parentMat, 0, localMat, 0)
        Matrix.multiplyMM(mvpMat, 0, viewProj, 0, modelMat, 0)
        GLES30.glUniformMatrix4fv(shaders.wModel, 1, false, modelMat, 0)
        GLES30.glUniformMatrix4fv(shaders.wMvp, 1, false, mvpMat, 0)
        mesh.draw()
    }

    private fun drawCabQuad(
        shaders: ShaderLibrary,
        atlas: TextureSignAtlas,
        texId: Int,
        viewProj: FloatArray,
        parentMat: FloatArray,
        tx: Float, ty: Float, tz: Float,
        rxDeg: Float, ryDeg: Float, rzDeg: Float,
        w: Float, h: Float,
        emissive: Float,
        fogColor: FloatArray,
        fogDensity: Float,
        cameraPos: FloatArray,
        tintR: Float = 1f,
        tintG: Float = 1f,
        tintB: Float = 1f,
        tintA: Float = 1f
    ) {
        Matrix.setIdentityM(localMat, 0)
        Matrix.translateM(localMat, 0, tx, ty, tz)
        if (ryDeg != 0f) Matrix.rotateM(localMat, 0, ryDeg, 0f, 1f, 0f)
        if (rxDeg != 0f) Matrix.rotateM(localMat, 0, rxDeg, 1f, 0f, 0f)
        if (rzDeg != 0f) Matrix.rotateM(localMat, 0, rzDeg, 0f, 0f, 1f)
        Matrix.scaleM(localMat, 0, w, h, 1f)
        Matrix.multiplyMM(modelMat, 0, parentMat, 0, localMat, 0)
        Matrix.multiplyMM(mvpMat, 0, viewProj, 0, modelMat, 0)
        atlas.drawTexturedQuad(
            shaders = shaders,
            textureId = texId,
            mvpMatrix = mvpMat,
            modelMatrix = modelMat,
            emissive = emissive,
            fogColor = fogColor,
            fogDensity = fogDensity * 0.08f,
            cameraPos = cameraPos,
            tintR = tintR, tintG = tintG, tintB = tintB, tintA = tintA
        )
    }

    private fun buildCabStaticMesh(): LitMesh {
        val mb = LitMeshBuilder(16_384)
        // Main sculpted JR 205 metallic olive-slate control desk
        mb.addBox(0f, 1.62f, -1.14f, 2.42f, 0.42f, 0.78f, 0.30f, 0.32f, 0.34f, roughness = 0.45f, matId = ShaderLibrary.MAT_METAL)
        // Padded dark rubber desk front bolster lip
        mb.addBox(0f, 1.84f, -0.78f, 2.38f, 0.08f, 0.12f, 0.14f, 0.15f, 0.17f, roughness = 0.78f)
        // Raised sloped instrument hood cowling
        mb.addBox(0.0f, 1.98f, -1.32f, 1.86f, 0.28f, 0.44f, 0.24f, 0.26f, 0.28f, roughness = 0.48f, matId = ShaderLibrary.MAT_METAL)
        // Top anti-glare flat dashboard shelf
        mb.addBox(0.0f, 2.18f, -1.38f, 1.92f, 0.05f, 0.34f, 0.18f, 0.19f, 0.21f, roughness = 0.85f)

        // Three distinct annunciator lamp bezels (Left, Center, Right auxiliary)
        mb.addBox(-0.50f, 2.11f, -1.24f, 0.54f, 0.095f, 0.08f, 0.11f, 0.12f, 0.15f, roughness = 0.42f)
        mb.addBox(0.04f, 2.11f, -1.24f, 0.54f, 0.095f, 0.08f, 0.11f, 0.12f, 0.15f, roughness = 0.42f)
        mb.addBox(0.56f, 2.11f, -1.24f, 0.48f, 0.095f, 0.08f, 0.11f, 0.12f, 0.15f, roughness = 0.42f)

        // Master Controller notched quadrant base on left desk
        mb.addBox(-0.58f, 1.86f, -0.96f, 0.24f, 0.06f, 0.34f, 0.62f, 0.65f, 0.68f, roughness = 0.25f, matId = ShaderLibrary.MAT_METAL)

        // Locomotive Radio transceiver box (Radio Loko) seated flush on top shelf (y = 2.205)
        mb.addBox(-0.74f, 2.275f, -1.33f, 0.34f, 0.14f, 0.24f, 0.17f, 0.19f, 0.22f, roughness = 0.44f, matId = ShaderLibrary.MAT_METAL)
        mb.addBox(-0.74f, 2.285f, -1.206f, 0.22f, 0.072f, 0.016f, 0.12f, 0.32f, 0.18f, emissive = 0.55f)
        // Speaker grille & tuning knob detail on right face of radio
        mb.addBox(-0.595f, 2.285f, -1.204f, 0.042f, 0.042f, 0.024f, 0.58f, 0.62f, 0.68f, roughness = 0.28f, matId = ShaderLibrary.MAT_METAL)
        mb.addBox(-0.885f, 2.285f, -1.204f, 0.042f, 0.068f, 0.016f, 0.09f, 0.10f, 0.12f, roughness = 0.72f)

        // Slimmed left & right windshield corner pillars + dark rubber window gaskets
        mb.addBox(-1.31f, 2.58f, -1.49f, 0.14f, 1.66f, 0.18f, 0.80f, 0.82f, 0.84f, roughness = 0.52f)
        mb.addBox(1.31f, 2.58f, -1.49f, 0.14f, 1.66f, 0.18f, 0.80f, 0.82f, 0.84f, roughness = 0.52f)
        mb.addBox(-1.22f, 2.58f, -1.50f, 0.045f, 1.54f, 0.055f, 0.12f, 0.13f, 0.15f, roughness = 0.85f)
        mb.addBox(1.22f, 2.58f, -1.50f, 0.045f, 1.54f, 0.055f, 0.12f, 0.13f, 0.15f, roughness = 0.85f)
        // Center-right windshield mullion
        mb.addBox(0.68f, 2.66f, -1.49f, 0.075f, 1.52f, 0.09f, 0.16f, 0.18f, 0.20f, roughness = 0.42f, matId = ShaderLibrary.MAT_METAL)

        // Upper cab roof header, curtain rail, & dark sun visor
        mb.addBox(0f, 3.30f, -1.24f, 2.80f, 0.26f, 0.92f, 0.85f, 0.86f, 0.88f, roughness = 0.55f)
        mb.addBox(0f, 3.12f, -1.46f, 2.60f, 0.12f, 0.20f, 0.16f, 0.18f, 0.21f, roughness = 0.55f)
        // Sun visor translucent dark bar
        mb.addBox(-0.22f, 3.01f, -1.44f, 1.32f, 0.12f, 0.02f, 0.08f, 0.12f, 0.16f, roughness = 0.12f, matId = ShaderLibrary.MAT_GLASS)
        // Overhead fluorescent cab light housing (subtle ambient feel)
        mb.addBox(0.0f, 3.18f, -0.96f, 0.85f, 0.05f, 0.16f, 0.96f, 0.96f, 0.92f, emissive = 0.35f)

        // Left cab wall, flush-mounted vertical grab stanchion (clear of dashboard!) & wall-mounted intercom
        mb.addBox(-1.36f, 2.30f, -0.75f, 0.10f, 2.12f, 1.48f, 0.78f, 0.80f, 0.82f, roughness = 0.55f)
        mb.addVerticalCylinder(-1.24f, 1.84f, -0.96f, 0.026f, 0.026f, 1.34f, 8, 0.72f, 0.75f, 0.79f, roughness = 0.22f, matId = ShaderLibrary.MAT_METAL)
        mb.addBox(-1.28f, 2.34f, -0.96f, 0.10f, 0.30f, 0.14f, 0.18f, 0.19f, 0.21f, roughness = 0.45f)
        // Right cab wall
        mb.addBox(1.36f, 2.30f, -0.75f, 0.10f, 2.12f, 1.48f, 0.78f, 0.80f, 0.82f, roughness = 0.55f)

        // Chrome hanging clipboard bracket & wooden backplate (flush behind timetable quad at z = -1.325)
        mb.addVerticalCylinder(0.85f, 2.77f, -1.36f, 0.014f, 0.014f, 0.38f, 6, 0.78f, 0.82f, 0.86f, roughness = 0.18f, matId = ShaderLibrary.MAT_METAL)
        mb.addBox(0.85f, 2.52f, -1.36f, 0.34f, 0.50f, 0.03f, 0.26f, 0.22f, 0.18f, roughness = 0.72f)
        // Metallic top spring clip holding the paper schedule sheet
        mb.addBox(0.85f, 2.75f, -1.335f, 0.16f, 0.04f, 0.026f, 0.72f, 0.75f, 0.79f, roughness = 0.22f, matId = ShaderLibrary.MAT_METAL)

        return mb.uploadToGpu()
    }

    private fun buildTrainCarMesh(spec: TrainSpec, role: CarRole): LitMesh {
        return buildTrainCarBuilder(spec, role).uploadToGpu()
    }

    companion object {
        internal fun buildTrainCarVertices(spec: TrainSpec, role: CarRole): FloatArray {
            return buildTrainCarBuilder(spec, role).toFloatArray()
        }

        internal fun buildTrainCarBuilder(spec: TrainSpec, role: CarRole): LitMeshBuilder {
            val mb = LitMeshBuilder(96_000)
            val len = spec.carLengthMeters // 20.0 m
            val halfLen = len * 0.5f
            val bodyW = 2.88f
            val halfW = bodyW * 0.5f
            val bodyH = 2.54f
            val floorY = 1.12f

            val sr = spec.bodySilverRgb[0]
            val sg = spec.bodySilverRgb[1]
            val sb = spec.bodySilverRgb[2]
            val pr = spec.frontPrimaryRgb[0]
            val pg = spec.frontPrimaryRgb[1]
            val pb = spec.frontPrimaryRgb[2]

            // 1. Undercarriage chassis, louvered VVVF/inverter/battery boxes & twin cylindrical air reservoirs
            mb.addBox(0f, floorY - 0.22f, 0f, 2.44f, 0.30f, len - 0.5f, 0.13f, 0.14f, 0.17f, roughness = 0.66f, matId = ShaderLibrary.MAT_METAL)
            for (eqZ in floatArrayOf(-3.95f, -1.35f, 1.35f, 3.95f)) {
                val eqLen = if (abs(eqZ) < 2.0f) 2.22f else 1.98f
                mb.addBox(0f, floorY - 0.50f, eqZ, 2.34f, 0.42f, eqLen, 0.12f, 0.13f, 0.16f, roughness = 0.62f, matId = ShaderLibrary.MAT_METAL)
                // Recessed access door frame & horizontal cooling louver slats
                mb.addBox(0f, floorY - 0.48f, eqZ, 2.39f, 0.28f, eqLen - 0.28f, 0.19f, 0.21f, 0.25f, roughness = 0.50f, matId = ShaderLibrary.MAT_METAL)
                for (lv in 0..2) {
                    mb.addBox(0f, floorY - 0.56f + lv * 0.08f, eqZ, 2.41f, 0.024f, eqLen - 0.46f, 0.09f, 0.10f, 0.12f, roughness = 0.68f)
                }
            }
            // Twin horizontal cylindrical main air reservoirs beneath center bay
            mb.addCylinderZ(-0.98f, floorY - 0.52f, 0f, 0.16f, 1.15f, 10, 0.20f, 0.22f, 0.26f, roughness = 0.42f, matId = ShaderLibrary.MAT_METAL)
            mb.addCylinderZ(0.98f, floorY - 0.52f, 0f, 0.16f, 1.15f, 10, 0.20f, 0.22f, 0.26f, roughness = 0.42f, matId = ShaderLibrary.MAT_METAL)

            // Dark floor skirt sill edge
            mb.addBox(0f, floorY + 0.04f, 0f, bodyW - 0.08f, 0.10f, len, 0.16f, 0.17f, 0.20f, roughness = 0.62f, matId = ShaderLibrary.MAT_METAL)

            // 2. High-detail DT50 / TR235 bolsterless bogies (side frames, axleboxes, coil springs, yaw dampers, wheelsets)
            for (bz in floatArrayOf(-6.8f, 6.8f)) {
                mb.addBox(0f, 0.46f, bz, 2.28f, 0.28f, 2.74f, 0.13f, 0.14f, 0.17f, roughness = 0.56f, matId = ShaderLibrary.MAT_METAL)
                for (side in floatArrayOf(-1f, 1f)) {
                    // Sculpted outer side frame beam
                    mb.addBox(side * 1.06f, 0.52f, bz, 0.16f, 0.24f, 2.66f, 0.18f, 0.20f, 0.24f, roughness = 0.48f, matId = ShaderLibrary.MAT_METAL)
                    // Twin secondary air-spring / coil suspension cylinders
                    mb.addVerticalCylinder(side * 1.06f, 0.42f, bz, 0.20f, 0.18f, 0.36f, 8, 0.22f, 0.24f, 0.28f, roughness = 0.44f, matId = ShaderLibrary.MAT_METAL)
                    // Yaw damper horizontal bar
                    mb.addBox(side * 1.14f, 0.54f, bz + 0.36f, 0.06f, 0.07f, 0.72f, 0.28f, 0.30f, 0.34f, roughness = 0.36f, matId = ShaderLibrary.MAT_METAL)
                    // Outer axlebox housings on both axles
                    for (wz in floatArrayOf(bz - 0.96f, bz + 0.96f)) {
                        mb.addBox(side * 1.02f, 0.42f, wz, 0.22f, 0.24f, 0.32f, 0.22f, 0.24f, 0.28f, roughness = 0.42f, matId = ShaderLibrary.MAT_METAL)
                    }
                }
                for (wz in floatArrayOf(bz - 0.96f, bz + 0.96f)) {
                    mb.addWheelCylinderX(-0.56f, 0.42f, wz, 0.42f, 0.14f, 14, 0.36f, 0.38f, 0.42f, roughness = 0.24f)
                    mb.addWheelCylinderX(0.56f, 0.42f, wz, 0.42f, 0.14f, 14, 0.36f, 0.38f, 0.42f, roughness = 0.24f)
                    mb.addWheelCylinderX(0f, 0.42f, wz, 0.10f, 1.32f, 8, 0.20f, 0.22f, 0.25f, roughness = 0.40f)
                }
            }

            // 3. Sculpted Curved-Profile Stainless-Steel Car Body Extrusion (tumblehome + rounded shoulders + arched roof!)
            // Points ordered clockwise around the cross-section (X, Y), facing outward
            val roofBaseY = floorY + bodyH // 3.66 m
            val roofRise = 0.40f
            val profileX = floatArrayOf(
                -halfW + 0.09f, // 0: bottom-left inward tumblehome
                -halfW,         // 1: lower-left skirt crease
                -halfW,         // 2: upper-left wall top
                -halfW + 0.06f, // 3: left cantrail bevel
                -halfW + 0.22f, // 4: left roof shoulder
                -0.88f,         // 5: mid-left roof arch
                -0.32f,         // 6: crown-left roof arch
                0.32f,          // 7: crown-right roof arch
                0.88f,          // 8: mid-right roof arch
                halfW - 0.22f,  // 9: right roof shoulder
                halfW - 0.06f,  // 10: right cantrail bevel
                halfW,          // 11: upper-right wall top
                halfW,          // 12: lower-right skirt crease
                halfW - 0.09f   // 13: bottom-right inward tumblehome
            )
            val profileY = floatArrayOf(
                floorY + 0.06f,
                floorY + 0.26f,
                roofBaseY - 0.12f,
                roofBaseY + 0.02f,
                roofBaseY + 0.15f,
                roofBaseY + 0.30f,
                roofBaseY + roofRise,
                roofBaseY + roofRise,
                roofBaseY + 0.30f,
                roofBaseY + 0.15f,
                roofBaseY + 0.02f,
                roofBaseY - 0.12f,
                floorY + 0.26f,
                floorY + 0.06f
            )
            val z0 = -halfLen + 0.02f
            val z1 = halfLen - 0.02f
            for (i in 0 until profileX.size - 1) {
                if (i == 1 || i == 11) continue // Replaced below by real open-windowed side walls!
                val x0 = profileX[i]; val y0 = profileY[i]
                val x1 = profileX[i + 1]; val y1 = profileY[i + 1]
                val isRoof = i in 3..9
                val cR = if (isRoof) 0.28f else sr
                val cG = if (isRoof) 0.30f else sg
                val cB = if (isRoof) 0.34f else sb
                val rough = if (isRoof) 0.56f else 0.22f
                val matId = if (isRoof) ShaderLibrary.MAT_METAL else ShaderLibrary.MAT_STAINLESS_CORRUGATED
                mb.addQuad(x0, y0, z0, x0, y0, z1, x1, y1, z1, x1, y1, z0, cR, cG, cB, roughness = rough, matId = matId)
            }
            // Close bottom belly plate
            mb.addQuad(profileX.last(), profileY.last(), z0, profileX.last(), profileY.last(), z1, profileX.first(), profileY.first(), z1, profileX.first(), profileY.first(), z0, 0.16f, 0.17f, 0.20f, roughness = 0.68f, matId = ShaderLibrary.MAT_METAL)
            // Open walkthrough end bulkhead on coupled ends (creates a continuous 8-car long hallway / lorong panjang!)
            fun addWalkthroughEndWall(endZ: Float, isCabEnd: Boolean) {
                if (isCabEnd) {
                    val capCenterY = floorY + bodyH * 0.55f
                    for (i in 0 until profileX.size - 1) {
                        val x0 = profileX[i]; val y0 = profileY[i]
                        val x1 = profileX[i + 1]; val y1 = profileY[i + 1]
                        if (endZ < 0f) {
                            mb.addTriangle(0f, capCenterY, endZ, x1, y1, endZ, x0, y0, endZ, sr * 0.88f, sg * 0.89f, sb * 0.91f, roughness = 0.32f, matId = ShaderLibrary.MAT_METAL)
                        } else {
                            mb.addTriangle(0f, capCenterY, endZ, x0, y0, endZ, x1, y1, endZ, sr * 0.88f, sg * 0.89f, sb * 0.91f, roughness = 0.32f, matId = ShaderLibrary.MAT_METAL)
                        }
                    }
                } else {
                    // Coupled end: left/right piers + top header framing a wide open gangway doorway (0.96m x 1.98m)
                    val openHalfW = 0.48f
                    val doorTopY = floorY + 2.06f
                    val sideW = halfW - openHalfW
                    for (side in floatArrayOf(-1f, 1f)) {
                        mb.addBox(side * (openHalfW + sideW * 0.5f), floorY + bodyH * 0.5f, endZ, sideW, bodyH, 0.08f, sr * 0.90f, sg * 0.91f, sb * 0.93f, roughness = 0.32f, matId = ShaderLibrary.MAT_METAL)
                        // Cream inner bulkhead lining facing the hallway
                        mb.addBox(side * (openHalfW + sideW * 0.5f), floorY + bodyH * 0.5f, endZ + (if (endZ < 0f) 0.05f else -0.05f), sideW - 0.08f, bodyH - 0.16f, 0.02f, 0.92f, 0.90f, 0.86f, emissive = 0.25f, roughness = 0.55f)
                    }
                    // Header above open gangway doorway
                    val hdrH = (roofBaseY + roofRise - 0.06f) - doorTopY
                    mb.addBox(0f, doorTopY + hdrH * 0.5f, endZ, openHalfW * 2f + 0.08f, hdrH, 0.08f, sr * 0.90f, sg * 0.91f, sb * 0.93f, roughness = 0.32f, matId = ShaderLibrary.MAT_METAL)
                    // Brushed stainless doorway surround trim
                    mb.addBox(-openHalfW, floorY + 1.06f, endZ, 0.045f, 2.02f, 0.12f, 0.72f, 0.75f, 0.79f, roughness = 0.22f, matId = ShaderLibrary.MAT_METAL)
                    mb.addBox(openHalfW, floorY + 1.06f, endZ, 0.045f, 2.02f, 0.12f, 0.72f, 0.75f, 0.79f, roughness = 0.22f, matId = ShaderLibrary.MAT_METAL)
                }
            }
            addWalkthroughEndWall(z0, isCabEnd = role == CarRole.LEAD)
            addWalkthroughEndWall(z1, isCabEnd = role == CarRole.TAIL)

            // 6 crisp lower corrugated horizontal stainless ribs (broken cleanly at door openings!)
            val doorCenters = floatArrayOf(-7.15f, -2.38f, 2.38f, 7.15f)
            val doorW = 1.38f
            val bayRanges = listOf(
                (-halfLen + 0.06f) to (doorCenters[0] - doorW * 0.5f),
                (doorCenters[0] + doorW * 0.5f) to (doorCenters[1] - doorW * 0.5f),
                (doorCenters[1] + doorW * 0.5f) to (doorCenters[2] - doorW * 0.5f),
                (doorCenters[2] + doorW * 0.5f) to (doorCenters[3] - doorW * 0.5f),
                (doorCenters[3] + doorW * 0.5f) to (halfLen - 0.06f)
            )
            for ((bStart, bEnd) in bayRanges) {
                val bLen = bEnd - bStart
                val bCz = (bStart + bEnd) * 0.5f
                if (bLen > 0.08f) {
                    for (ribIdx in 0..5) {
                        val ribY = floorY + 0.14f + ribIdx * 0.055f
                        mb.addBox(0f, ribY, bCz, bodyW + 0.022f, 0.022f, bLen - 0.02f, sr * 0.80f, sg * 0.82f, sb * 0.85f, roughness = 0.24f, matId = ShaderLibrary.MAT_METAL)
                    }
                }
            }
            // Subtle upper stainless drip rail / rain gutter running along cantrail edge
            mb.addBox(0f, roofBaseY - 0.02f, 0f, bodyW + 0.044f, 0.036f, len - 0.04f, 0.72f, 0.74f, 0.78f, roughness = 0.22f, matId = ShaderLibrary.MAT_METAL)

            // Continuous upper crimson-maroon cantrail stripe + crisp thin white trim
            mb.addBox(0f, floorY + bodyH - 0.18f, 0f, bodyW + 0.028f, 0.14f, len - 0.04f, pr, pg, pb, roughness = 0.28f)
            mb.addBox(0f, floorY + bodyH - 0.27f, 0f, bodyW + 0.030f, 0.036f, len - 0.04f, 0.93f, 0.94f, 0.96f, roughness = 0.28f)

            // Glowing subtle red-pink side LED destination indicator on center bay (just like real photo!)
            mb.addBox(0f, floorY + bodyH - 0.18f, 0f, bodyW + 0.040f, 0.085f, 1.32f, 0.96f, 0.26f, 0.34f, emissive = 0.82f, roughness = 0.18f)

            // 4. Authentic JR 205 Side Layout with REAL OPEN WINDOWS & REAL OPEN DOORWAYS!
            val windowY = floorY + 1.50f
            val winHalfH = 0.56f
            val winBotY = windowY - winHalfH // floorY + 0.94 (right above white pinstripe!)
            val winTopY = windowY + winHalfH // floorY + 2.06
            val wallThick = 0.085f

            // Build lower outer stainless wall + inner cream wall ONLY between doors (leaves doorways 100% open!)
            for (side in floatArrayOf(-1f, 1f)) {
                val wx = side * (halfW - wallThick * 0.5f)
                val innerX = side * (halfW - wallThick - 0.01f)
                for ((bStart, bEnd) in bayRanges) {
                    val bLen = bEnd - bStart
                    val bCz = (bStart + bEnd) * 0.5f
                    if (bLen > 0.04f) {
                        mb.addBox(wx, (floorY + 0.26f + winBotY) * 0.5f, bCz, wallThick, winBotY - (floorY + 0.26f), bLen, sr, sg, sb, roughness = 0.22f, matId = ShaderLibrary.MAT_STAINLESS_CORRUGATED)
                        mb.addBox(innerX, (floorY + 0.12f + winBotY) * 0.5f, bCz, 0.02f, winBotY - (floorY + 0.12f), bLen - 0.04f, 0.92f, 0.90f, 0.85f, emissive = 0.22f, roughness = 0.55f)
                    }
                }
                // Upper outer stainless header wall continuous above windows & doorways
                mb.addBox(wx, (winTopY + roofBaseY - 0.12f) * 0.5f, 0f, wallThick, (roofBaseY - 0.12f) - winTopY, len - 0.04f, sr, sg, sb, roughness = 0.22f, matId = ShaderLibrary.MAT_STAINLESS_CORRUGATED)
            }

            // Build solid vertical stainless side-wall pillars between all window openings & doorway edges!
            val hasFrontCab = role == CarRole.LEAD
            val hasRearCab = role == CarRole.TAIL
            val openIntervals = buildList {
                if (!hasFrontCab) add((-9.56f) to (-8.28f))
                add((-7.84f) to (-6.46f)) // Door 1 opening
                add((-6.20f) to (-5.36f)); add((-5.185f) to (-4.345f)); add((-4.17f) to (-3.33f))
                add((-3.07f) to (-1.69f)) // Door 2 opening
                add((-1.51f) to (-0.13f)); add((0.13f) to (1.51f))
                add((1.69f) to (3.07f))   // Door 3 opening
                add((3.33f) to (4.17f)); add((4.345f) to (5.185f)); add((5.36f) to (6.20f))
                add((6.46f) to (7.84f))   // Door 4 opening
                if (!hasRearCab) add((8.28f) to (9.56f))
            }
            var cursorZ = -halfLen + 0.02f
            for ((a, b) in openIntervals) {
                val pLen = a - cursorZ
                if (pLen > 0.02f) {
                    val pz = (cursorZ + a) * 0.5f
                    for (side in floatArrayOf(-1f, 1f)) {
                        mb.addBox(side * (halfW - wallThick * 0.5f), windowY, pz, wallThick, winTopY - winBotY, pLen, sr, sg, sb, roughness = 0.22f, matId = ShaderLibrary.MAT_STAINLESS_CORRUGATED)
                    }
                }
                cursorZ = b
            }
            if (halfLen - 0.02f > cursorZ) {
                val pz = (cursorZ + halfLen - 0.02f) * 0.5f
                val pLen = (halfLen - 0.02f) - cursorZ
                for (side in floatArrayOf(-1f, 1f)) {
                    mb.addBox(side * (halfW - wallThick * 0.5f), windowY, pz, wallThick, winTopY - winBotY, pLen, sr, sg, sb, roughness = 0.22f, matId = ShaderLibrary.MAT_STAINLESS_CORRUGATED)
                }
            }

            fun addSideBayStripe(zStart: Float, zEnd: Float) {
                val bLen = zEnd - zStart
                if (bLen <= 0.1f) return
                val bz = (zStart + zEnd) * 0.5f
                // Deep crimson-maroon waist band
                mb.addBox(0f, floorY + 0.65f, bz, bodyW + 0.028f, 0.40f, bLen - 0.02f, pr, pg, pb, roughness = 0.28f)
                // Crisp thin white/silver upper accent line along top edge of crimson band
                mb.addBox(0f, floorY + 0.88f, bz, bodyW + 0.032f, 0.045f, bLen - 0.02f, 0.94f, 0.95f, 0.97f, roughness = 0.26f)
            }

            // Authentic JR 205 side driver cab access door (pintu kabin masinis) matching reference photo!
            fun addCabAccessDoor(cabDoorZ: Float) {
                val dW = 0.62f
                val dH = 1.98f
                val dCy = floorY + 1.12f
                for (side in floatArrayOf(-1f, 1f)) {
                    val outX = side * (halfW + 0.018f)
                    // Dark recessed rubber frame gasket
                    mb.addBox(outX, dCy, cabDoorZ, 0.028f, dH + 0.06f, dW + 0.06f, 0.14f, 0.16f, 0.19f, roughness = 0.78f)
                    // Bare brushed-stainless single-leaf crew door
                    mb.addBox(side * (halfW + 0.024f), dCy, cabDoorZ, 0.030f, dH, dW, sr * 0.95f, sg * 0.96f, sb * 0.97f, roughness = 0.19f, matId = ShaderLibrary.MAT_METAL)
                    // Dark rubber window gasket + vertical rectangular crew door glass
                    mb.addBox(side * (halfW + 0.034f), floorY + 1.62f, cabDoorZ, 0.024f, 0.74f, 0.40f, 0.12f, 0.14f, 0.17f, roughness = 0.65f)
                    mb.addBox(side * (halfW + 0.040f), floorY + 1.62f, cabDoorZ, 0.018f, 0.66f, 0.34f, 0.09f, 0.14f, 0.20f, emissive = 0.08f, roughness = 0.06f, matId = ShaderLibrary.MAT_GLASS)
                    // Chrome vertical door handle / latch
                    mb.addBox(side * (halfW + 0.048f), floorY + 1.06f, cabDoorZ - 0.20f, 0.022f, 0.14f, 0.032f, 0.78f, 0.80f, 0.84f, roughness = 0.20f, matId = ShaderLibrary.MAT_METAL)
                    // Lower footstep bracket below cab door
                    mb.addBox(side * (halfW + 0.04f), floorY + 0.08f, cabDoorZ, 0.10f, 0.045f, dW + 0.06f, 0.38f, 0.40f, 0.44f, roughness = 0.36f, matId = ShaderLibrary.MAT_METAL)
                }
            }

            // Internal solid partition bulkhead separating driver cab from passenger saloon
            fun addCabSaloonBulkhead(wallZ: Float) {
                val bulkH = bodyH - 0.14f
                val bulkCy = floorY + bulkH * 0.5f + 0.06f
                mb.addBox(0f, bulkCy, wallZ, bodyW - 0.18f, bulkH, 0.09f, 0.86f, 0.85f, 0.81f, emissive = 0.18f, roughness = 0.58f)
                // Narrow central crew pass-through door frame trim
                mb.addBox(0f, floorY + 1.06f, wallZ, 0.68f, 1.94f, 0.11f, 0.68f, 0.70f, 0.74f, roughness = 0.32f, matId = ShaderLibrary.MAT_METAL)
                mb.addBox(0f, floorY + 1.56f, wallZ, 0.34f, 0.58f, 0.12f, 0.10f, 0.15f, 0.20f, roughness = 0.08f, matId = ShaderLibrary.MAT_GLASS)
            }

            fun addOpenFramedWindow(wz: Float, wLen: Float, wH: Float = 1.12f) {
                val frT = 0.046f
                val fx = bodyW + 0.034f
                // Hollow 4-sided aluminum frame bezel (leaves window OPEN so 3D interior is visible!)
                mb.addBox(0f, windowY + wH * 0.5f, wz, fx, frT, wLen + frT * 2f, 0.66f, 0.68f, 0.72f, roughness = 0.22f, matId = ShaderLibrary.MAT_METAL)
                mb.addBox(0f, windowY - wH * 0.5f, wz, fx, frT, wLen + frT * 2f, 0.66f, 0.68f, 0.72f, roughness = 0.22f, matId = ShaderLibrary.MAT_METAL)
                mb.addBox(0f, windowY, wz - wLen * 0.5f - frT * 0.4f, fx, wH, frT, 0.66f, 0.68f, 0.72f, roughness = 0.22f, matId = ShaderLibrary.MAT_METAL)
                mb.addBox(0f, windowY, wz + wLen * 0.5f + frT * 0.4f, fx, wH, frT, 0.66f, 0.68f, 0.72f, roughness = 0.22f, matId = ShaderLibrary.MAT_METAL)
                // Signature JR 205 horizontal mid-sash stainless bar (thin so passengers stay clearly visible!)
                mb.addBox(0f, windowY + 0.24f, wz, bodyW + 0.046f, 0.034f, wLen, 0.70f, 0.72f, 0.76f, roughness = 0.20f, matId = ShaderLibrary.MAT_METAL)
            }

            // Side waist stripes strictly between doors
            for ((bStart, bEnd) in bayRanges) {
                addSideBayStripe(bStart, bEnd)
            }
            if (hasFrontCab) {
                addCabAccessDoor(-9.05f)
                addCabSaloonBulkhead(-7.96f)
            }
            if (hasRearCab) {
                addCabAccessDoor(9.05f)
                addCabSaloonBulkhead(7.96f)
            }

            // Doorway frames, stainless step sills & bright yellow tactile interior safety strips!
            // (The moving sliding door leaves themselves are drawn separately in drawConsist using doorOpenProgress!)
            val intFloorY = floorY + 0.08f
            for (dz in doorCenters) {
                for (side in floatArrayOf(-1f, 1f)) {
                    // Metallic outer door step threshold sill
                    mb.addBox(side * (halfW - 0.01f), floorY + 0.10f, dz, 0.16f, 0.05f, doorW + 0.06f, 0.44f, 0.46f, 0.50f, roughness = 0.32f, matId = ShaderLibrary.MAT_METAL)
                    // Bright yellow tactile warning strip right inside every open doorway!
                    mb.addBox(side * (halfW - 0.20f), intFloorY + 0.028f, dz, 0.14f, 0.015f, doorW - 0.06f, 0.96f, 0.80f, 0.14f, emissive = 0.28f, roughness = 0.58f)
                    // Thin dark vertical rubber door frame jambs
                    mb.addBox(side * (halfW - 0.02f), floorY + 1.12f, dz - doorW * 0.5f, 0.10f, 2.04f, 0.04f, 0.16f, 0.18f, 0.22f, roughness = 0.75f)
                    mb.addBox(side * (halfW - 0.02f), floorY + 1.12f, dz + doorW * 0.5f, 0.10f, 2.04f, 0.04f, 0.16f, 0.18f, 0.22f, roughness = 0.75f)
                }
            }

            // Open framed passenger windows (exclude the 4 sliding door openings!)
            val doorZSet = setOf(-7.84f, -3.07f, 1.69f, 6.46f)
            for ((a, b) in openIntervals) {
                if (a !in doorZSet) addOpenFramedWindow((a + b) * 0.5f, b - a)
            }

            // 4B. AUTHENTIC JR 205 "LORONG PANJANG" 3D PASSENGER INTERIOR
            fun addStylizedPassenger(px: Float, pz: Float, seated: Boolean, seatFaceSign: Float, shirtR: Float, shirtG: Float, shirtB: Float, hasHijab: Boolean, hasBackpack: Boolean) {
                val baseY = intFloorY
                if (seated) {
                    val legX = px + seatFaceSign * 0.18f
                    mb.addBox(legX, baseY + 0.28f, pz, 0.24f, 0.44f, 0.28f, 0.18f, 0.22f, 0.30f, roughness = 0.78f)
                    mb.addBox(px, baseY + 0.86f, pz, 0.28f, 0.58f, 0.38f, shirtR, shirtG, shirtB, emissive = 0.18f, roughness = 0.68f)
                    val headCol = if (hasHijab) floatArrayOf(0.88f, 0.46f, 0.58f) else floatArrayOf(0.82f, 0.62f, 0.48f)
                    mb.addVerticalCylinder(px, baseY + 1.16f, pz, 0.115f, 0.105f, 0.24f, 8, headCol[0], headCol[1], headCol[2], emissive = 0.16f, roughness = 0.62f)
                    if (!hasHijab) {
                        mb.addVerticalCylinder(px, baseY + 1.32f, pz, 0.108f, 0.095f, 0.10f, 8, 0.10f, 0.09f, 0.10f, roughness = 0.75f)
                    }
                } else {
                    mb.addBox(px, baseY + 0.46f, pz, 0.26f, 0.86f, 0.30f, 0.16f, 0.20f, 0.28f, roughness = 0.78f)
                    mb.addBox(px, baseY + 1.18f, pz, 0.30f, 0.60f, 0.40f, shirtR, shirtG, shirtB, emissive = 0.20f, roughness = 0.68f)
                    if (hasBackpack) {
                        mb.addBox(px - seatFaceSign * 0.19f, baseY + 1.20f, pz, 0.15f, 0.38f, 0.28f, 0.20f, 0.22f, 0.26f, roughness = 0.80f)
                    }
                    val headCol = if (hasHijab) floatArrayOf(0.24f, 0.46f, 0.72f) else floatArrayOf(0.82f, 0.62f, 0.48f)
                    mb.addVerticalCylinder(px, baseY + 1.49f, pz, 0.115f, 0.105f, 0.24f, 8, headCol[0], headCol[1], headCol[2], emissive = 0.16f, roughness = 0.62f)
                }
            }

            // Continuous cool-grey speckled vinyl floor extending seamlessly through coupled gangway doorways!
            mb.addBox(0f, intFloorY, 0f, bodyW - 0.18f, 0.05f, len + 0.04f, 0.56f, 0.57f, 0.59f, roughness = 0.66f)
            // Bright cream-white inner ceiling + twin glowing continuous fluorescent LED light tubes!
            mb.addBox(0f, roofBaseY - 0.06f, 0f, bodyW - 0.26f, 0.04f, len - 0.14f, 0.94f, 0.92f, 0.88f, emissive = 0.52f, roughness = 0.55f)
            for (lx in floatArrayOf(-0.66f, 0.66f)) {
                mb.addBox(lx, roofBaseY - 0.10f, 0f, 0.16f, 0.04f, len - 1.0f, 1.0f, 0.97f, 0.90f, emissive = 0.96f, roughness = 0.25f)
            }
            // Three recessed silver AC air diffuser grilles running along center ceiling (signature JR 205 corridor look!)
            for (acZ in floatArrayOf(-5.8f, 0f, 5.8f)) {
                mb.addBox(0f, roofBaseY - 0.09f, acZ, 0.44f, 0.03f, 3.1f, 0.72f, 0.74f, 0.78f, emissive = 0.18f, roughness = 0.38f, matId = ShaderLibrary.MAT_METAL)
            }

            // Overhead tubular brushed-stainless luggage racks & continuous hanging-strap grab bars (kept inside saloon!)
            val strapMinZ = if (hasFrontCab) -7.4f else -8.4f
            val strapMaxZ = if (hasRearCab) 7.4f else 8.4f
            val rackLen = (strapMaxZ - strapMinZ) + 0.8f
            val rackCz = (strapMinZ + strapMaxZ) * 0.5f
            for (side in floatArrayOf(-1f, 1f)) {
                mb.addBox(side * 1.08f, floorY + 1.98f, rackCz, 0.34f, 0.028f, rackLen, 0.72f, 0.74f, 0.78f, roughness = 0.24f, matId = ShaderLibrary.MAT_METAL)
                mb.addBox(side * 0.62f, floorY + 2.02f, rackCz, 0.036f, 0.036f, rackLen, 0.78f, 0.80f, 0.84f, roughness = 0.20f, matId = ShaderLibrary.MAT_METAL)
                var strapZ = strapMinZ
                while (strapZ <= strapMaxZ) {
                    val isPriority = abs(strapZ) > 7.6f
                    val stR = if (isPriority) 0.98f else 0.96f
                    val stG = if (isPriority) 0.44f else 0.96f
                    val stB = if (isPriority) 0.12f else 0.98f
                    mb.addBox(side * 0.62f, floorY + 1.86f, strapZ, 0.022f, 0.26f, 0.022f, 0.20f, 0.22f, 0.25f, roughness = 0.65f)
                    mb.addBox(side * 0.62f, floorY + 1.69f, strapZ, 0.036f, 0.12f, 0.095f, stR, stG, stB, emissive = 0.38f, roughness = 0.38f)
                    strapZ += 0.68f
                }
            }

            // Longitudinal Bench Seats (vivid crimson-maroon benches + pink priority ends ONLY in passenger saloon!)
            val benchBays = buildList {
                if (!hasFrontCab) add(Triple(-9.60f, -8.10f, true))
                add(Triple(-6.28f, -3.26f, false))
                add(Triple(-1.54f, 1.54f, false))
                add(Triple(3.26f, 6.28f, false))
                if (!hasRearCab) add(Triple(8.10f, 9.60f, true))
            }
            for ((zA, zB, isPriority) in benchBays) {
                val bLen = zB - zA
                val bCenterZ = (zA + zB) * 0.5f
                val cushionR = if (isPriority) 0.92f else 0.68f
                val cushionG = if (isPriority) 0.24f else 0.12f
                val cushionB = if (isPriority) 0.40f else 0.18f
                for (side in floatArrayOf(-1f, 1f)) {
                    mb.addBox(side * 1.12f, intFloorY + 0.22f, bCenterZ, 0.46f, 0.38f, bLen, 0.48f, 0.50f, 0.54f, roughness = 0.48f, matId = ShaderLibrary.MAT_METAL)
                    mb.addBox(side * 1.09f, intFloorY + 0.44f, bCenterZ, 0.48f, 0.12f, bLen, cushionR, cushionG, cushionB, emissive = 0.22f, roughness = 0.70f)
                    mb.addBox(side * 1.28f, intFloorY + 0.82f, bCenterZ, 0.10f, 0.62f, bLen, cushionR * 0.94f, cushionG * 0.94f, cushionB * 0.94f, emissive = 0.22f, roughness = 0.70f)
                    mb.addBox(side * 1.08f, intFloorY + 0.70f, zA, 0.44f, 1.28f, 0.045f, 0.72f, 0.74f, 0.78f, roughness = 0.24f, matId = ShaderLibrary.MAT_METAL)
                    mb.addBox(side * 1.08f, intFloorY + 0.70f, zB, 0.44f, 1.28f, 0.045f, 0.72f, 0.74f, 0.78f, roughness = 0.24f, matId = ShaderLibrary.MAT_METAL)
                    mb.addVerticalCylinder(side * 0.84f, intFloorY, zA, 0.024f, 0.024f, roofBaseY - intFloorY - 0.08f, 8, 0.78f, 0.80f, 0.84f, roughness = 0.20f, matId = ShaderLibrary.MAT_METAL)
                }
            }

            // Overhead glowing route-info LCD screen hanging cleanly near the end bays
            for (lcdZ in floatArrayOf(-5.6f, 5.6f)) {
                mb.addBox(0f, roofBaseY - 0.26f, lcdZ, 0.68f, 0.20f, 0.06f, 0.12f, 0.14f, 0.18f, roughness = 0.35f)
                mb.addBox(0f, roofBaseY - 0.26f, lcdZ, 0.62f, 0.15f, 0.07f, 0.18f, 0.56f, 0.92f, emissive = 0.72f, roughness = 0.20f)
            }

            // Lively Indonesian Commuter Passengers strictly inside passenger saloon (never in driver cab!)
            data class PaxSpec(val x: Float, val z: Float, val seated: Boolean, val faceSign: Float, val r: Float, val g: Float, val b: Float, val hijab: Boolean, val bag: Boolean)
            val passengers = listOf(
                PaxSpec(-1.08f, -8.90f, true, 1f, 0.94f, 0.94f, 0.96f, true, false),
                PaxSpec(-1.08f, -5.78f, true, 1f, 0.18f, 0.46f, 0.82f, false, false),
                PaxSpec(-1.08f, -4.76f, true, 1f, 0.92f, 0.68f, 0.16f, false, false),
                PaxSpec(-1.08f, -0.82f, true, 1f, 0.22f, 0.62f, 0.42f, true, false),
                PaxSpec(-1.08f, 0.82f, true, 1f, 0.92f, 0.93f, 0.95f, false, false),
                PaxSpec(-1.08f, 3.76f, true, 1f, 0.64f, 0.20f, 0.26f, false, false),
                PaxSpec(-1.08f, 5.76f, true, 1f, 0.28f, 0.50f, 0.76f, true, false),
                PaxSpec(1.08f, -8.85f, true, -1f, 0.22f, 0.40f, 0.70f, false, false),
                PaxSpec(1.08f, -5.75f, true, -1f, 0.88f, 0.32f, 0.40f, true, false),
                PaxSpec(1.08f, -3.76f, true, -1f, 0.94f, 0.92f, 0.88f, false, false),
                PaxSpec(1.08f, -0.80f, true, -1f, 0.16f, 0.58f, 0.58f, false, false),
                PaxSpec(1.08f, 0.82f, true, -1f, 0.90f, 0.48f, 0.20f, false, false),
                PaxSpec(1.08f, 4.76f, true, -1f, 0.92f, 0.93f, 0.95f, false, false),
                PaxSpec(1.08f, 8.90f, true, -1f, 0.36f, 0.66f, 0.34f, true, false),
                PaxSpec(-0.58f, -6.95f, false, 1f, 0.18f, 0.36f, 0.66f, false, true),
                PaxSpec(0.58f, -2.55f, false, -1f, 0.90f, 0.88f, 0.92f, true, false),
                PaxSpec(-0.58f, 2.25f, false, 1f, 0.80f, 0.24f, 0.24f, false, true),
                PaxSpec(0.58f, 7.05f, false, -1f, 0.24f, 0.60f, 0.48f, false, true)
            )
            for (p in passengers) {
                if (hasFrontCab && p.z < -7.9f) continue
                if (hasRearCab && p.z > 7.9f) continue
                addStylizedPassenger(p.x, p.z, p.seated, p.faceSign, p.r, p.g, p.b, p.hijab, p.bag)
            }

            // 5. Three Wide Chamfered AU75G Roof AC Pods with Fan Shrouds & 11 Horizontal Louver Slats!
            val acTopY = roofBaseY + roofRise - 0.02f // ~4.04 m
            for (acZ in floatArrayOf(-5.8f, 0f, 5.8f)) {
                val acW = 1.96f
                val acL = 3.52f
                val acH = 0.28f
                // Base mounting flange
                mb.addBox(0f, acTopY + 0.04f, acZ, acW + 0.12f, 0.08f, acL + 0.14f, 0.56f, 0.58f, 0.62f, roughness = 0.44f, matId = ShaderLibrary.MAT_METAL)
                // Main brushed silver-white AU75G shroud
                mb.addBox(0f, acTopY + acH * 0.5f, acZ, acW, acH, acL, 0.82f, 0.84f, 0.88f, roughness = 0.34f, matId = ShaderLibrary.MAT_METAL)
                // Dark recessed fan grille cavity
                mb.addBox(0f, acTopY + acH + 0.008f, acZ, acW - 0.26f, 0.02f, acL - 0.32f, 0.18f, 0.20f, 0.24f, roughness = 0.68f)
                // Twin subtle circular fan shroud rings inside cavity
                mb.addVerticalCylinder(0f, acTopY + acH + 0.005f, acZ - 0.82f, 0.46f, 0.46f, 0.022f, 12, 0.30f, 0.32f, 0.36f, roughness = 0.48f, matId = ShaderLibrary.MAT_METAL)
                mb.addVerticalCylinder(0f, acTopY + acH + 0.005f, acZ + 0.82f, 0.46f, 0.46f, 0.022f, 12, 0.30f, 0.32f, 0.36f, roughness = 0.48f, matId = ShaderLibrary.MAT_METAL)
                // 11 crisp silver horizontal transverse louver slats across top
                val slatCount = 11
                val slatSpan = acL - 0.48f
                for (sl in 0 until slatCount) {
                    val sz = acZ - slatSpan * 0.5f + (sl.toFloat() / (slatCount - 1)) * slatSpan
                    mb.addBox(0f, acTopY + acH + 0.028f, sz, acW - 0.28f, 0.020f, 0.105f, 0.78f, 0.80f, 0.84f, roughness = 0.32f, matId = ShaderLibrary.MAT_METAL)
                }
            }

            // High-voltage roof conduit pipe & white ceramic insulators + radio antenna fin
            mb.addBox(-0.98f, acTopY + 0.03f, 0f, 0.055f, 0.055f, len - 2.4f, 0.42f, 0.44f, 0.48f, roughness = 0.40f, matId = ShaderLibrary.MAT_METAL)
            for (insZ in floatArrayOf(-8.2f, -3.4f, 3.4f, 8.2f)) {
                mb.addVerticalCylinder(-0.98f, acTopY - 0.02f, insZ, 0.075f, 0.065f, 0.14f, 8, 0.88f, 0.89f, 0.90f, roughness = 0.28f)
            }

            // Multi-part Diamond Pantograph on middle motor cars (reaches LAA contact wire at y = 5.35 m)
            if (role == CarRole.MIDDLE) {
                val py = acTopY + 0.02f
                mb.addBox(0f, py + 0.10f, 0f, 1.18f, 0.11f, 1.36f, 0.28f, 0.30f, 0.34f, roughness = 0.45f, matId = ShaderLibrary.MAT_METAL)
                for (ix in floatArrayOf(-0.48f, 0.48f)) {
                    for (iz in floatArrayOf(-0.56f, 0.56f)) {
                        mb.addVerticalCylinder(ix, py - 0.02f, iz, 0.07f, 0.06f, 0.16f, 8, 0.90f, 0.90f, 0.92f, roughness = 0.25f)
                    }
                }
                mb.addOrientedBox(0f, py + 0.46f, -0.35f, 1f, 0f, 0f, 0.72f, -0.69f, 0.72f, 0.06f, 0.82f, 0.58f, 0.62f, 0.66f, roughness = 0.26f, matId = ShaderLibrary.MAT_METAL)
                mb.addOrientedBox(0f, py + 0.46f, 0.35f, 1f, 0f, 0f, 0.72f, 0.69f, 0.72f, 0.06f, 0.82f, 0.58f, 0.62f, 0.66f, roughness = 0.26f, matId = ShaderLibrary.MAT_METAL)
                mb.addOrientedBox(0f, py + 1.00f, -0.35f, 1f, 0f, 0f, 0.72f, 0.69f, 0.52f, 0.055f, 0.84f, 0.58f, 0.62f, 0.66f, roughness = 0.26f, matId = ShaderLibrary.MAT_METAL)
                mb.addOrientedBox(0f, py + 1.00f, 0.35f, 1f, 0f, 0f, 0.72f, -0.69f, 0.52f, 0.055f, 0.84f, 0.58f, 0.62f, 0.66f, roughness = 0.26f, matId = ShaderLibrary.MAT_METAL)
                mb.addBox(0f, 5.32f, -0.10f, 1.50f, 0.05f, 0.07f, 0.20f, 0.22f, 0.25f, roughness = 0.30f, matId = ShaderLibrary.MAT_METAL)
                mb.addBox(0f, 5.32f, 0.10f, 1.50f, 0.05f, 0.07f, 0.20f, 0.22f, 0.25f, roughness = 0.30f, matId = ShaderLibrary.MAT_METAL)
            }

            // 6. Sculpted Real-World JR East 205 "Muka Merah" Cab Face (beveled cheeks, recessed interior, round LED headlamps, V-plow!)
            fun addCabFace(endSign: Float, isHeadlightEnd: Boolean) {
                val faceZ = endSign * (halfLen + 0.03f)
                val out = endSign

                // Radio antenna blade mounted above front cab forehead
                mb.addBox(0f, roofBaseY + roofRise + 0.12f, endSign * (halfLen - 1.2f), 0.06f, 0.24f, 0.42f, 0.86f, 0.88f, 0.90f, roughness = 0.35f, matId = ShaderLibrary.MAT_METAL)

                // Outer brushed-stainless beveled top forehead frame
                mb.addBox(0f, floorY + 2.50f, faceZ, bodyW + 0.01f, 0.13f, 0.13f, sr * 0.94f, sg * 0.95f, sb * 0.96f, roughness = 0.22f, matId = ShaderLibrary.MAT_METAL)
                mb.addBox(0f, floorY + 2.58f, faceZ - out * 0.02f, bodyW - 0.18f, 0.07f, 0.12f, 0.30f, 0.32f, 0.36f, roughness = 0.48f, matId = ShaderLibrary.MAT_METAL)

                // Deep crimson-maroon vertical cheek pillars + seamless corner wrap onto car side
                for (side in floatArrayOf(-1f, 1f)) {
                    mb.addBox(side * 1.33f, floorY + 1.84f, faceZ + out * 0.015f, 0.22f, 1.32f, 0.14f, pr, pg, pb, roughness = 0.28f)
                    mb.addBox(side * (halfW + 0.016f), floorY + 1.84f, endSign * (halfLen - 0.14f), 0.03f, 1.32f, 0.30f, pr, pg, pb, roughness = 0.28f)
                    // Stainless vertical cab-side hand grab rails (pegangan masinis)
                    mb.addVerticalCylinder(side * (halfW + 0.055f), floorY + 0.96f, endSign * (halfLen - 0.32f), 0.016f, 0.016f, 0.92f, 6, 0.84f, 0.86f, 0.90f, roughness = 0.18f, matId = ShaderLibrary.MAT_METAL)
                }

                // Upper recessed jet-black glass surround mask framing windshield + LED display
                mb.addBox(0f, floorY + 1.84f, faceZ - out * 0.01f, 2.48f, 1.28f, 0.11f, 0.06f, 0.07f, 0.09f, roughness = 0.46f, matId = ShaderLibrary.MAT_METAL)
                // Dark LED housing bezel along top of black mask (receives live "1246 | BOGOR" dual-box texture decal!)
                mb.addBox(0f, floorY + 2.32f, faceZ + out * 0.042f, 2.32f, 0.34f, 0.05f, 0.05f, 0.05f, 0.07f, roughness = 0.22f)

                // Recessed Cab Interior visible behind the front windshield
                val winCenterY = floorY + 1.66f
                mb.addBox(0f, winCenterY + 0.02f, faceZ + out * 0.008f, 2.08f, 0.78f, 0.02f, 0.36f, 0.39f, 0.43f, roughness = 0.65f)
                mb.addBox(0f, winCenterY - 0.22f, faceZ + out * 0.024f, 2.08f, 0.26f, 0.03f, 0.12f, 0.14f, 0.17f, roughness = 0.58f)
                mb.addBox(-0.48f, winCenterY - 0.06f, faceZ + out * 0.028f, 0.44f, 0.34f, 0.025f, 0.18f, 0.20f, 0.24f, roughness = 0.65f)
                // Tiny red route/set number plate inside upper-left corner of windshield recess
                mb.addBox(-0.84f, winCenterY + 0.28f, faceZ + out * 0.038f, 0.24f, 0.14f, 0.02f, 0.78f, 0.12f, 0.14f, emissive = 0.35f)

                // 2-Pane Wide Semi-Reflective Windshield + Center Mullion + 2 Articulated Black Wipers
                mb.addBox(0f, winCenterY, faceZ + out * 0.044f, 0.065f, 0.84f, 0.04f, 0.08f, 0.09f, 0.11f, roughness = 0.40f, matId = ShaderLibrary.MAT_METAL)
                for (side in floatArrayOf(-1f, 1f)) {
                    mb.addBox(side * 0.55f, winCenterY + 0.28f, faceZ + out * 0.046f, 0.98f, 0.22f, 0.02f, 0.12f, 0.20f, 0.28f, emissive = 0.08f, roughness = 0.05f, matId = ShaderLibrary.MAT_GLASS)
                    mb.addOrientedBox(side * 0.44f, winCenterY - 0.18f, faceZ + out * 0.078f, 0.92f, 0f, 0f, -side * 0.38f, 0f, 0.034f, 0.48f, 0.028f, 0.08f, 0.09f, 0.11f, roughness = 0.34f, matId = ShaderLibrary.MAT_METAL)
                    mb.addBox(side * 0.52f, winCenterY - 0.38f, faceZ + out * 0.072f, 0.08f, 0.06f, 0.05f, 0.10f, 0.11f, 0.13f, roughness = 0.48f)
                }

                // Crisp bright white/silver pinstripe separating black windshield mask & crimson nose band
                mb.addBox(0f, floorY + 1.18f, faceZ + out * 0.032f, bodyW + 0.03f, 0.052f, 0.12f, 0.94f, 0.95f, 0.97f, roughness = 0.26f)
                // Deep crimson-maroon mid-nose band (receives transparent white "KAI Commuter" logo decal!)
                mb.addBox(0f, floorY + 0.80f, faceZ + out * 0.01f, bodyW + 0.02f, 0.72f, 0.13f, pr, pg, pb, roughness = 0.28f)
                // Thin brushed-chrome divider between crimson band & silver lower bumper
                mb.addBox(0f, floorY + 0.42f, faceZ + out * 0.028f, bodyW + 0.024f, 0.04f, 0.12f, 0.84f, 0.86f, 0.90f, roughness = 0.20f, matId = ShaderLibrary.MAT_METAL)
                // Brushed-silver metallic lower front bumper panel
                mb.addBox(0f, floorY + 0.18f, faceZ + out * 0.015f, bodyW + 0.02f, 0.44f, 0.14f, sr * 0.92f, sg * 0.93f, sb * 0.95f, roughness = 0.22f, matId = ShaderLibrary.MAT_METAL)

                // Twin Glowing ROUND LED Headlamps on crimson band + lower round red tail lights in silver bumper
                for (side in floatArrayOf(-1f, 1f)) {
                    val lampX = side * 0.98f
                    val lampY = floorY + 0.76f
                    mb.addCylinderZ(lampX, lampY, faceZ + out * 0.072f, 0.138f, 0.055f, 14, 0.10f, 0.11f, 0.14f, roughness = 0.34f, matId = ShaderLibrary.MAT_METAL)
                    if (isHeadlightEnd) {
                        mb.addCylinderZ(lampX, lampY, faceZ + out * 0.095f, 0.108f, 0.032f, 14, 1.0f, 0.98f, 0.92f, emissive = 1.0f, roughness = 0.06f)
                    } else {
                        mb.addCylinderZ(lampX, lampY, faceZ + out * 0.095f, 0.108f, 0.032f, 14, 1.0f, 0.14f, 0.14f, emissive = 1.0f, roughness = 0.10f)
                    }

                    val tailX = side * 0.88f
                    val tailY = floorY + 0.22f
                    mb.addCylinderZ(tailX, tailY, faceZ + out * 0.080f, 0.078f, 0.045f, 12, 0.14f, 0.15f, 0.18f, roughness = 0.38f, matId = ShaderLibrary.MAT_METAL)
                    mb.addCylinderZ(tailX, tailY, faceZ + out * 0.098f, 0.058f, 0.025f, 12, 0.92f, 0.12f, 0.14f, emissive = if (isHeadlightEnd) 0.55f else 1.0f, roughness = 0.12f)

                    // Outer metallic front footstep stirrup
                    mb.addBox(side * 1.24f, floorY + 0.02f, faceZ + out * 0.07f, 0.22f, 0.09f, 0.09f, 0.42f, 0.44f, 0.48f, roughness = 0.34f, matId = ShaderLibrary.MAT_METAL)
                }

                // Sculpted Angled Solid Crimson-Red Cowcatcher / V-Plow Skirt
                mb.addBox(0f, floorY - 0.22f, faceZ + out * 0.04f, 2.38f, 0.46f, 0.16f, 0.09f, 0.10f, 0.12f, roughness = 0.72f, matId = ShaderLibrary.MAT_METAL)
                mb.addBox(0f, floorY - 0.42f, faceZ + out * 0.17f, 2.48f, 0.22f, 0.24f, pr, pg, pb, roughness = 0.30f, matId = ShaderLibrary.MAT_METAL)
                for (side in floatArrayOf(-1f, 1f)) {
                    // Angled side cowcatcher wing wrapping slightly backward
                    mb.addOrientedBox(side * 0.88f, floorY - 0.24f, faceZ + out * 0.14f, 0.96f, 0f, -side * 0.26f, 0f, 1f, 0.80f, 0.38f, 0.18f, pr, pg, pb, roughness = 0.30f, matId = ShaderLibrary.MAT_METAL)
                    // Looped black rubber brake air hoses (selang rem) with brass gladhand ends
                    mb.addVerticalCylinder(side * 0.38f, floorY - 0.32f, faceZ + out * 0.18f, 0.032f, 0.032f, 0.34f, 6, 0.09f, 0.10f, 0.12f, roughness = 0.78f)
                    mb.addVerticalCylinder(side * 0.56f, floorY - 0.28f, faceZ + out * 0.16f, 0.028f, 0.028f, 0.30f, 6, 0.09f, 0.10f, 0.12f, roughness = 0.78f)
                    mb.addBox(side * 0.47f, floorY - 0.31f, faceZ + out * 0.17f, 0.22f, 0.055f, 0.06f, 0.09f, 0.10f, 0.12f, roughness = 0.78f)
                    mb.addBox(side * 0.38f, floorY - 0.02f, faceZ + out * 0.19f, 0.07f, 0.07f, 0.07f, 0.76f, 0.62f, 0.28f, roughness = 0.30f, matId = ShaderLibrary.MAT_METAL)
                }

                // Multi-part gunmetal Shibata tightlock coupler + lower electrical contact box
                mb.addBox(0f, floorY - 0.20f, faceZ + out * 0.28f, 0.28f, 0.22f, 0.48f, 0.22f, 0.24f, 0.28f, roughness = 0.38f, matId = ShaderLibrary.MAT_METAL)
                mb.addBox(0f, floorY - 0.18f, faceZ + out * 0.52f, 0.40f, 0.24f, 0.12f, 0.32f, 0.34f, 0.38f, roughness = 0.30f, matId = ShaderLibrary.MAT_METAL)
                mb.addBox(0f, floorY - 0.34f, faceZ + out * 0.48f, 0.30f, 0.14f, 0.16f, 0.16f, 0.18f, 0.21f, roughness = 0.48f, matId = ShaderLibrary.MAT_METAL)
            }

            // 7. Hollow walkthrough pleated rubber gangway bellows + coupler bar on every coupled end
            fun addCoupledGangway(endSign: Float) {
                val zPos = endSign * (halfLen + 0.14f)
                val bellowsDepth = 0.34f
                val openHalfW = 0.56f
                val thick = 0.14f
                // Left & right accordion bellows walls
                mb.addBox(-openHalfW - thick * 0.5f, floorY + 1.14f, zPos, thick, 2.08f, bellowsDepth, 0.13f, 0.14f, 0.16f, roughness = 0.85f)
                mb.addBox(openHalfW + thick * 0.5f, floorY + 1.14f, zPos, thick, 2.08f, bellowsDepth, 0.13f, 0.14f, 0.16f, roughness = 0.85f)
                // Top bellows ceiling
                mb.addBox(0f, floorY + 2.18f, zPos, (openHalfW + thick) * 2f, 0.14f, bellowsDepth, 0.13f, 0.14f, 0.16f, roughness = 0.85f)
                // Metallic walkway bridge plate at floor level
                mb.addBox(0f, floorY + 0.08f, zPos, openHalfW * 2f + 0.10f, 0.06f, bellowsDepth + 0.10f, 0.44f, 0.46f, 0.50f, roughness = 0.42f, matId = ShaderLibrary.MAT_METAL)
                // Coupler bar below gangway
                mb.addBox(0f, floorY - 0.22f, endSign * (halfLen + 0.18f), 0.30f, 0.22f, 0.42f, 0.24f, 0.26f, 0.30f, roughness = 0.42f, matId = ShaderLibrary.MAT_METAL)
            }

            when (role) {
                CarRole.LEAD -> {
                    addCabFace(endSign = -1f, isHeadlightEnd = true)
                    addCoupledGangway(endSign = 1f)
                }
                CarRole.MIDDLE -> {
                    addCoupledGangway(endSign = -1f)
                    addCoupledGangway(endSign = 1f)
                }
                CarRole.TAIL -> {
                    addCoupledGangway(endSign = -1f)
                    addCabFace(endSign = 1f, isHeadlightEnd = false)
                }
            }

            return mb
        }

        /**
         * Builds a single bare brushed-stainless JR 205 sliding door leaf (centered at origin, facing +X).
         */
        private fun buildDoorLeafMesh(spec: TrainSpec): LitMesh {
            val sr = spec.bodySilverRgb[0]
            val sg = spec.bodySilverRgb[1]
            val sb = spec.bodySilverRgb[2]
            val mb = LitMeshBuilder(512)
            // Main bare stainless door panel (width Z = 0.68m, height Y = 1.98m)
            val w = 0.68f
            val h = 1.98f
            val winY = 0.42f
            val winH = 0.88f
            val winW = 0.40f
            // Top, bottom, left, right strips forming a real hollow door window opening!
            val botH = (h * 0.5f + winY - winH * 0.5f)
            val topH = (h * 0.5f - (winY + winH * 0.5f))
            mb.addBox(0f, -h * 0.5f + botH * 0.5f, 0f, 0.042f, botH, w, sr * 0.96f, sg * 0.96f, sb * 0.97f, roughness = 0.18f, matId = ShaderLibrary.MAT_METAL)
            mb.addBox(0f, h * 0.5f - topH * 0.5f, 0f, 0.042f, topH, w, sr * 0.96f, sg * 0.96f, sb * 0.97f, roughness = 0.18f, matId = ShaderLibrary.MAT_METAL)
            val sideStrip = (w - winW) * 0.5f
            mb.addBox(0f, winY, -w * 0.5f + sideStrip * 0.5f, 0.042f, winH, sideStrip, sr * 0.96f, sg * 0.96f, sb * 0.97f, roughness = 0.18f, matId = ShaderLibrary.MAT_METAL)
            mb.addBox(0f, winY, w * 0.5f - sideStrip * 0.5f, 0.042f, winH, sideStrip, sr * 0.96f, sg * 0.96f, sb * 0.97f, roughness = 0.18f, matId = ShaderLibrary.MAT_METAL)
            // Thin rubber door window frame gasket
            mb.addBox(0f, winY + winH * 0.5f, 0f, 0.050f, 0.036f, winW + 0.04f, 0.22f, 0.24f, 0.28f, roughness = 0.52f)
            mb.addBox(0f, winY - winH * 0.5f, 0f, 0.050f, 0.036f, winW + 0.04f, 0.22f, 0.24f, 0.28f, roughness = 0.52f)
            // Black rubber meeting edge seal + bright yellow interior caution strip
            mb.addBox(0f, 0f, -w * 0.5f + 0.015f, 0.048f, h, 0.030f, 0.10f, 0.11f, 0.13f, roughness = 0.85f)
            mb.addBox(-0.024f, -0.05f, -w * 0.5f + 0.055f, 0.008f, h - 0.18f, 0.040f, 0.96f, 0.78f, 0.10f, emissive = 0.22f, roughness = 0.52f)
            return mb.uploadToGpu()
        }
    }
}
