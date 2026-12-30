package id.krlsim.bogor3d.gl

import android.content.res.AssetManager
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import id.krlsim.bogor3d.model.AppScreen
import id.krlsim.bogor3d.model.CameraMode
import id.krlsim.bogor3d.model.GraphicsPreset
import id.krlsim.bogor3d.model.SignalAspect
import id.krlsim.bogor3d.model.SimSnapshot
import id.krlsim.bogor3d.model.WeatherType
import id.krlsim.bogor3d.simulation.BogorLineRoute
import id.krlsim.bogor3d.simulation.TrackPose
import id.krlsim.bogor3d.simulation.TrackSpline
import id.krlsim.bogor3d.simulation.TrainSimulation
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Upgraded Graphics v2 OpenGL ES 3.0 Renderer:
 * - Real-time Directional Sun Shadow Map FBO (1024/1536/2048 px) with PCF 3x3 soft filtering
 *   and texel-snapped orthographic frustum to eliminate shadow shimmer!
 * - Procedural Rayleigh/Mie sky dome with sunlit clouds & night stars
 * - PBR-lite world lighting with Fresnel metallic/glass reflections & ACES Filmic tone mapping
 * - Streaming Lin Bogor chunks, articulated 8-car trains (.glb or procedural fallback), 3D cab, signals/PJL, and rain.
 */
class KrlGlRenderer(
    private val simulation: TrainSimulation,
    private val assetManager: AssetManager? = null,
    private val onSnapshotUpdated: (SimSnapshot) -> Unit
) : GLSurfaceView.Renderer {

    private lateinit var shaders: ShaderLibrary
    private lateinit var atlas: TextureSignAtlas
    private lateinit var trainRenderer: TrainRenderer

    private var skyVao = 0
    private var skyVbo = 0
    private var rainVao = 0
    private var rainVbo = 0
    private val rainVertexCount = 620 * 2
    private var rainFloatBuf: java.nio.FloatBuffer? = null

    // Directional Sun Shadow Map FBO resources
    private var shadowFbo = 0
    private var shadowDepthTex = 0
    private var allocatedShadowSize = 0

    private var signalMastMesh: LitMesh? = null
    private var signalGreenMesh: LitMesh? = null
    private var signalYellowMesh: LitMesh? = null
    private var signalRedMesh: LitMesh? = null
    private var crossingGateMesh: LitMesh? = null

    private var worldChunk: WorldChunkData? = null

    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val viewProjMatrix = FloatArray(16)
    private val invViewProjMatrix = FloatArray(16)
    private val lightProjMatrix = FloatArray(16)
    private val lightViewMatrix = FloatArray(16)
    private val lightSpaceMatrix = FloatArray(16)
    private val identityMatrix = FloatArray(16)
    private val tempModel = FloatArray(16)
    private val tempMvp = FloatArray(16)
    private val cabMatrix = FloatArray(16)

    private val cameraPos = FloatArray(3)
    private val sunDir = FloatArray(3)
    private val sunColor = FloatArray(3)
    private val skyAmbient = FloatArray(3)
    private val groundAmbient = FloatArray(3)
    private val skyZenith = FloatArray(3)
    private val skyHorizon = FloatArray(3)
    private val fogColor = FloatArray(3)
    private val headlightPos = FloatArray(3)
    private val headlightDir = FloatArray(3)

    private var viewportWidth = 1280
    private var viewportHeight = 720
    private var lastFrameNano = 0L
    private var elapsedSec = 0f
    private var fpsFrameCount = 0
    private var fpsTimerSec = 0f
    private var uiPushTimer = 0f
    private var shadowFrameCounter = 0
    private var lastShadowTrainS = -99999f
    private var lastShadowSize = -1
    private var lastShadowHourBucket = -1
    private val camFwd = FloatArray(3)

    @Volatile var lookYawOffsetRad: Float = 0f
    @Volatile var lookPitchOffsetRad: Float = 0f
    @Volatile var orbitYawRad: Float = 0.55f
    @Volatile var orbitPitchRad: Float = 0.24f
    @Volatile var orbitDistance: Float = 26f
    @Volatile var cameraZoomFovScale: Float = 1.0f

    fun resetCameraLook() {
        lookYawOffsetRad = 0f
        lookPitchOffsetRad = 0f
        orbitYawRad = 0.55f
        orbitPitchRad = 0.24f
        orbitDistance = 26f
        cameraZoomFovScale = 1.0f
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthFunc(GLES30.GL_LEQUAL)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        GLES30.glCullFace(GLES30.GL_BACK)
        GLES30.glClearColor(0.06f, 0.11f, 0.20f, 1f)

        Matrix.setIdentityM(identityMatrix, 0)
        Matrix.setIdentityM(lightSpaceMatrix, 0)

        shaders = ShaderLibrary()
        atlas = TextureSignAtlas()
        trainRenderer = TrainRenderer(assetManager)

        initSkyQuad()
        initRainBuffer()
        initSignalAndGateMeshes()

        allocatedShadowSize = 0
        shadowFbo = 0
        shadowDepthTex = 0
        worldChunk = null
        lastFrameNano = System.nanoTime()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewportWidth = width.coerceAtLeast(1)
        viewportHeight = height.coerceAtLeast(1)
        GLES30.glViewport(0, 0, viewportWidth, viewportHeight)
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        val dt = if (lastFrameNano == 0L) 0.016f else ((now - lastFrameNano) / 1_000_000_000.0).toFloat().coerceIn(0.001f, 0.05f)
        lastFrameNano = now
        elapsedSec += dt

        fpsFrameCount++
        fpsTimerSec += dt
        if (fpsTimerSec >= 0.5f) {
            val fps = (fpsFrameCount / fpsTimerSec).toInt().coerceIn(1, 144)
            simulation.reportFps(fps)
            fpsFrameCount = 0
            fpsTimerSec = 0f
        }

        simulation.step(dt)
        val snap = simulation.snapshot()
        val settings = simulation.getSettings()

        uiPushTimer += dt
        if (uiPushTimer >= 0.032f) {
            uiPushTimer = 0f
            onSnapshotUpdated(snap)
        }

        // Dynamic atmosphere & day-to-night progression
        val hourOfDay = (((snap.simTimeSeconds % 86400f) + 86400f) % 86400f) / 3600f
        val nightFactor = computeNightFactor(hourOfDay)
        val isNightLit = nightFactor > 0.35f
        val fogDensity = computeAtmosphere(hourOfDay, nightFactor, snap.weather)

        // Ensure streaming world chunk covers current train position & preset
        val chunk = worldChunk
        val needRebuild = chunk == null ||
            abs(snap.distanceMeters - chunk.centerS) > 165f ||
            chunk.isNightLit != isNightLit ||
            chunk.preset != settings.graphicsPreset
        if (needRebuild) {
            chunk?.delete()
            worldChunk = WorldChunkBuilder.buildChunk(
                centerS = snap.distanceMeters,
                preset = settings.graphicsPreset,
                isNightLit = isNightLit
            )
        }

        val trainPose = TrackSpline.sample(snap.distanceMeters)

        // === PASS 0: DIRECTIONAL SUN SHADOW MAP FBO (intelligently throttled for 60 FPS) ===
        val desiredShadowSize = if (settings.shadowsEnabled && nightFactor < 0.75f && snap.weather != WeatherType.HUJAN) {
            settings.graphicsPreset.shadowMapSize
        } else 0
        val useShadows = desiredShadowSize > 0
        if (useShadows) {
            ensureShadowFbo(desiredShadowSize)
            if (shadowFbo != 0) {
                shadowFrameCounter++
                val hourBucket = (hourOfDay * 60f).toInt()
                val stride = if (settings.graphicsPreset == GraphicsPreset.ULTRA) 2 else 3
                val mustUpdateShadow = lastShadowSize != desiredShadowSize ||
                    lastShadowHourBucket != hourBucket ||
                    abs(snap.distanceMeters - lastShadowTrainS) > 2.2f ||
                    (shadowFrameCounter % stride == 0 && (snap.speedMps > 0.25f || snap.npcTrains.isNotEmpty()))
                if (mustUpdateShadow) {
                    renderShadowPass(snap, trainPose, desiredShadowSize)
                    lastShadowSize = desiredShadowSize
                    lastShadowHourBucket = hourBucket
                    lastShadowTrainS = snap.distanceMeters
                }
            }
        }

        // === PASS 1: MAIN VIEWPORT ===
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, viewportWidth, viewportHeight)
        GLES30.glCullFace(GLES30.GL_BACK)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

        val aspect = viewportWidth.toFloat() / viewportHeight.toFloat()
        val fov = (58f * cameraZoomFovScale).coerceIn(32f, 78f)
        Matrix.perspectiveM(projMatrix, 0, fov, aspect, 0.14f, settings.graphicsPreset.drawDistanceMeters + 320f)

        setupCameraAndHeadlight(snap, trainPose)
        // Extract world-space camera forward vector from OpenGL column-major lookAt view matrix
        camFwd[0] = -viewMatrix[2]
        camFwd[1] = -viewMatrix[6]
        camFwd[2] = -viewMatrix[10]
        Matrix.multiplyMM(viewProjMatrix, 0, projMatrix, 0, viewMatrix, 0)
        Matrix.invertM(invViewProjMatrix, 0, viewProjMatrix, 0)

        // 1. Upgraded Sky Dome (Rayleigh/Mie + sunlit clouds + night stars)
        drawSkyDome(snap.weather, nightFactor)

        // 2. Streaming PBR World Chunk (with real-time PCF soft shadows!)
        val headlightStrength = (nightFactor * 1.15f + when (snap.weather) {
            WeatherType.HUJAN -> 0.42f
            WeatherType.KABUT -> 0.35f
            WeatherType.CERAH -> 0.10f
        }).coerceIn(0f, 1.25f)

        bindWorldUniforms(
            fogDensity = fogDensity,
            headlightStrength = headlightStrength,
            shadowsActive = useShadows && shadowFbo != 0,
            reflectionsActive = settings.reflectionsEnabled,
            nightFactor = nightFactor
        )

        worldChunk?.let { ch ->
            GLES30.glUniformMatrix4fv(shaders.wModel, 1, false, identityMatrix, 0)
            GLES30.glUniformMatrix4fv(shaders.wMvp, 1, false, viewProjMatrix, 0)
            ch.mesh.draw()
        }

        // 3. Dynamic 3D Block Signals & Animated Level Crossing Gates
        drawDynamicSignalsAndCrossings(snap, settings.graphicsPreset.drawDistanceMeters)

        // 4. Articulated KRL Consists (NPC oncoming + player train in menu/exterior/freecam)
        val shadowsActive = useShadows && shadowFbo != 0
        val gltfUniformBinder: () -> Unit = {
            GLES30.glUniformMatrix4fv(shaders.gLightSpaceMat, 1, false, lightSpaceMatrix, 0)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, shadowDepthTex)
            GLES30.glUniform1i(shaders.gShadowMap, 0)
            GLES30.glUniform1f(shaders.gShadowsEnabled, if (shadowsActive) 1f else 0f)
            GLES30.glUniform1f(shaders.gReflectionsEnabled, if (settings.reflectionsEnabled) 1f else 0f)
            GLES30.glUniform1f(shaders.gNightFactor, nightFactor)
            GLES30.glUniform3fv(shaders.gSunDir, 1, sunDir, 0)
            GLES30.glUniform3fv(shaders.gSunColor, 1, sunColor, 0)
            GLES30.glUniform3fv(shaders.gSkyAmbient, 1, skyAmbient, 0)
            GLES30.glUniform3fv(shaders.gGroundAmbient, 1, groundAmbient, 0)
            GLES30.glUniform3fv(shaders.gFogColor, 1, fogColor, 0)
            GLES30.glUniform1f(shaders.gFogDensity, fogDensity)
            GLES30.glUniform3fv(shaders.gCameraPos, 1, cameraPos, 0)
        }
        val npcMaxDist = settings.graphicsPreset.drawDistanceMeters + 160f
        for (npc in snap.npcTrains) {
            if (abs(npc.distanceMeters - snap.distanceMeters) < npcMaxDist) {
                val npcPose = TrackSpline.sample(npc.distanceMeters)
                if (!isPointVisible(npcPose.x, npcPose.y, npcPose.z, npcMaxDist, nearKeepRadius = 190f)) continue
                trainRenderer.drawConsist(
                    shaders = shaders,
                    viewProjOrLightSpace = viewProjMatrix,
                    headDistanceMeters = npc.distanceMeters,
                    direction = npc.direction,
                    lateralOffsetMeters = WorldChunkBuilder.ONCOMING_TRACK_LATERAL,
                    trainSpec = npc.trainSpec,
                    carCount = npc.carCount,
                    depthOnly = false,
                    bindGltfUniforms = gltfUniformBinder
                )
            }
        }
        if (snap.screen == AppScreen.MENU || snap.cameraMode != CameraMode.CAB) {
            trainRenderer.drawConsist(
                shaders = shaders,
                viewProjOrLightSpace = viewProjMatrix,
                headDistanceMeters = snap.distanceMeters,
                direction = snap.direction,
                lateralOffsetMeters = 0f,
                trainSpec = snap.trainSpec,
                carCount = snap.trainSpec.carCount,
                depthOnly = false,
                doorOpenProgress = snap.doorOpenProgress,
                leftDoorOpenProgress = snap.leftDoorOpenProgress,
                rightDoorOpenProgress = snap.rightDoorOpenProgress,
                bindGltfUniforms = gltfUniformBinder
            )
        }

        // 5. Crisp Textured Station Nameboards, 'S' Stop Markers, Speed Limit Signs & KRL KAI Decals
        for (npc in snap.npcTrains) {
            if (!trainRenderer.hasGlbModel(npc.trainSpec.id) &&
                abs(npc.distanceMeters - snap.distanceMeters) < settings.graphicsPreset.drawDistanceMeters + 160f
            ) {
                trainRenderer.drawConsistDecals(
                    shaders = shaders,
                    atlas = atlas,
                    viewProj = viewProjMatrix,
                    headDistanceMeters = npc.distanceMeters,
                    direction = npc.direction,
                    lateralOffsetMeters = WorldChunkBuilder.ONCOMING_TRACK_LATERAL,
                    trainSpec = npc.trainSpec,
                    carCount = npc.carCount,
                    trainNumber = if (npc.direction >= 0) "1248" else "1245",
                    destination = if (npc.direction >= 0) "BOGOR" else "JAK KOTA",
                    fogColor = fogColor,
                    fogDensity = fogDensity,
                    cameraPos = cameraPos,
                    isNightLit = isNightLit
                )
            }
        }
        if ((snap.screen == AppScreen.MENU || snap.cameraMode != CameraMode.CAB) && !trainRenderer.hasGlbModel(snap.trainSpec.id)) {
            val destName = if (snap.direction >= 0) "BOGOR" else "JAK KOTA"
            trainRenderer.drawConsistDecals(
                shaders = shaders,
                atlas = atlas,
                viewProj = viewProjMatrix,
                headDistanceMeters = snap.distanceMeters,
                direction = snap.direction,
                lateralOffsetMeters = 0f,
                trainSpec = snap.trainSpec,
                carCount = snap.trainSpec.carCount,
                trainNumber = snap.trainNumber,
                destination = destName,
                fogColor = fogColor,
                fogDensity = fogDensity,
                cameraPos = cameraPos,
                isNightLit = isNightLit
            )
        }
        worldChunk?.let { ch ->
            drawWorldSigns(ch, snap.direction, fogDensity, isNightLit)
        }

        // 6. High-Detail 3D Driver Cab Interior (drawn in CAB mode)
        if (snap.screen == AppScreen.DRIVING && snap.cameraMode == CameraMode.CAB) {
            bindWorldUniforms(
                fogDensity = fogDensity * 0.18f,
                headlightStrength = 0f,
                shadowsActive = false,
                reflectionsActive = settings.reflectionsEnabled,
                nightFactor = nightFactor
            )
            trainRenderer.drawCabInterior(
                shaders = shaders,
                atlas = atlas,
                viewProj = viewProjMatrix,
                cabWorldMatrix = cabMatrix,
                snapshot = snap,
                fogColor = fogColor,
                fogDensity = fogDensity,
                cameraPos = cameraPos
            )
        }

        // 7. 3D Falling Rain Streaks when weather is HUJAN
        if (snap.weather == WeatherType.HUJAN) {
            drawRain()
        }
    }

    private fun ensureShadowFbo(size: Int) {
        if (allocatedShadowSize == size && shadowFbo != 0) return
        if (shadowFbo != 0) GLES30.glDeleteFramebuffers(1, intArrayOf(shadowFbo), 0)
        if (shadowDepthTex != 0) GLES30.glDeleteTextures(1, intArrayOf(shadowDepthTex), 0)

        val fbo = IntArray(1)
        val tex = IntArray(1)
        GLES30.glGenFramebuffers(1, fbo, 0)
        GLES30.glGenTextures(1, tex, 0)

        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex[0])
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D, 0, GLES30.GL_DEPTH_COMPONENT24,
            size, size, 0, GLES30.GL_DEPTH_COMPONENT, GLES30.GL_UNSIGNED_INT, null
        )
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_NEAREST)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo[0])
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_ATTACHMENT, GLES30.GL_TEXTURE_2D, tex[0], 0)
        GLES30.glDrawBuffers(1, intArrayOf(GLES30.GL_NONE), 0)
        GLES30.glReadBuffer(GLES30.GL_NONE)

        val status = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)

        if (status == GLES30.GL_FRAMEBUFFER_COMPLETE) {
            shadowFbo = fbo[0]
            shadowDepthTex = tex[0]
            allocatedShadowSize = size
        } else {
            GLES30.glDeleteFramebuffers(1, fbo, 0)
            GLES30.glDeleteTextures(1, tex, 0)
            shadowFbo = 0
            shadowDepthTex = 0
            allocatedShadowSize = 0
        }
    }

    private fun renderShadowPass(snap: SimSnapshot, trainPose: TrackPose, shadowSize: Int) {
        val halfExtent = 92f
        val dir = snap.direction.toFloat()
        // Anchor shadow box slightly ahead of train nose, snapped to coarse 2m grid to eliminate shimmer
        val rawFocusX = trainPose.x + trainPose.fwdX * dir * 32f
        val rawFocusY = trainPose.y + 4f
        val rawFocusZ = trainPose.z + trainPose.fwdZ * dir * 32f
        val snapUnit = 2f
        val fx = floor(rawFocusX / snapUnit) * snapUnit
        val fy = floor(rawFocusY / snapUnit) * snapUnit
        val fz = floor(rawFocusZ / snapUnit) * snapUnit

        val sLen = sqrt(sunDir[0] * sunDir[0] + sunDir[1] * sunDir[1] + sunDir[2] * sunDir[2]).coerceAtLeast(0.001f)
        val sx = sunDir[0] / sLen
        val sy = sunDir[1].coerceAtLeast(0.28f) / sLen
        val sz = sunDir[2] / sLen

        val lightDist = 130f
        Matrix.setLookAtM(
            lightViewMatrix, 0,
            fx + sx * lightDist, fy + sy * lightDist, fz + sz * lightDist,
            fx, fy, fz,
            0f, 1f, 0f
        )
        Matrix.orthoM(lightProjMatrix, 0, -halfExtent, halfExtent, -halfExtent, halfExtent, 15f, 290f)
        Matrix.multiplyMM(lightSpaceMatrix, 0, lightProjMatrix, 0, lightViewMatrix, 0)

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, shadowFbo)
        GLES30.glViewport(0, 0, shadowSize, shadowSize)
        GLES30.glClear(GLES30.GL_DEPTH_BUFFER_BIT)
        // Front-face culling during shadow pass prevents self-shadowing acne cleanly
        GLES30.glCullFace(GLES30.GL_FRONT)

        GLES30.glUseProgram(shaders.shadowProgram)
        GLES30.glUniformMatrix4fv(shaders.shLightMvp, 1, false, lightSpaceMatrix, 0)
        worldChunk?.mesh?.draw()

        // Cast real-time shadows from player KRL consist & nearby oncoming NPC trains!
        if (snap.screen == AppScreen.MENU || snap.cameraMode != CameraMode.CAB) {
            trainRenderer.drawConsist(
                shaders, lightSpaceMatrix, snap.distanceMeters, snap.direction, 0f,
                snap.trainSpec, snap.trainSpec.carCount, depthOnly = true
            )
        }
        for (npc in snap.npcTrains) {
            if (abs(npc.distanceMeters - snap.distanceMeters) < 160f) {
                trainRenderer.drawConsist(
                    shaders, lightSpaceMatrix, npc.distanceMeters, npc.direction,
                    WorldChunkBuilder.ONCOMING_TRACK_LATERAL, npc.trainSpec, npc.carCount, depthOnly = true
                )
            }
        }
    }

    private fun setupCameraAndHeadlight(snap: SimSnapshot, pose: TrackPose) {
        val dir = snap.direction.toFloat()
        val fwdX = pose.fwdX * dir
        val fwdY = pose.fwdY * dir
        val fwdZ = pose.fwdZ * dir
        val yawDeg = (atan2(fwdX, -fwdZ) * 180.0 / PI).toFloat()
        val pitchDeg = (atan2(fwdY, sqrt(fwdX * fwdX + fwdZ * fwdZ).coerceAtLeast(0.001f)) * 180.0 / PI).toFloat()

        headlightPos[0] = pose.x + fwdX * 0.5f
        headlightPos[1] = pose.y + 1.85f
        headlightPos[2] = pose.z + fwdZ * 0.5f
        headlightDir[0] = fwdX
        headlightDir[1] = fwdY - 0.042f
        headlightDir[2] = fwdZ

        Matrix.setIdentityM(cabMatrix, 0)
        Matrix.translateM(cabMatrix, 0, pose.x, pose.y, pose.z)
        Matrix.rotateM(cabMatrix, 0, -yawDeg, 0f, 1f, 0f)
        Matrix.rotateM(cabMatrix, 0, pitchDeg + (snap.cabPitchRad * 180.0 / PI).toFloat(), 1f, 0f, 0f)
        Matrix.rotateM(cabMatrix, 0, (snap.cabSwayRollRad * 180.0 / PI).toFloat(), 0f, 0f, 1f)

        if (snap.screen == AppScreen.MENU) {
            // Iconic Jakarta Kota (Beos) platform-edge 3/4 showcase clear of foreground columns,
            // framing the JR 205 lead car on Jalur 6, V-butterfly steel canopies, parked trains & Hall Utama Beos!
            val sway = sin(elapsedSec * 0.22f)
            val drift = cos(elapsedSec * 0.16f)
            val camFwd = 13.4f + sway * 1.4f
            val camLat = 2.65f + drift * 0.55f
            cameraPos[0] = pose.x + fwdX * camFwd + pose.rightX * camLat
            cameraPos[1] = pose.y + 3.25f + sin(elapsedSec * 0.28f) * 0.24f
            cameraPos[2] = pose.z + fwdZ * camFwd + pose.rightZ * camLat

            val targetX = pose.x - fwdX * 18.0f + pose.rightX * -1.2f
            val targetY = pose.y + 2.95f
            val targetZ = pose.z - fwdZ * 18.0f + pose.rightZ * -1.2f
            Matrix.setLookAtM(viewMatrix, 0, cameraPos[0], cameraPos[1], cameraPos[2], targetX, targetY, targetZ, 0f, 1f, 0f)
            return
        }

        when (snap.cameraMode) {
            CameraMode.CAB -> {
                val eyeLocal = floatArrayOf(-0.08f, 2.66f, -0.36f, 1f)
                val eyeWorld = FloatArray(4)
                Matrix.multiplyMV(eyeWorld, 0, cabMatrix, 0, eyeLocal, 0)
                cameraPos[0] = eyeWorld[0]
                cameraPos[1] = eyeWorld[1]
                cameraPos[2] = eyeWorld[2]

                val lookYaw = lookYawOffsetRad.coerceIn(-1.05f, 1.05f)
                val lookPitch = (lookPitchOffsetRad - 0.06f).coerceIn(-0.45f, 0.38f)
                val lookLocal = floatArrayOf(
                    -0.08f + sin(lookYaw) * 14f,
                    2.66f + sin(lookPitch) * 14f,
                    -0.36f - cos(lookYaw) * cos(lookPitch) * 14f,
                    1f
                )
                val lookWorld = FloatArray(4)
                Matrix.multiplyMV(lookWorld, 0, cabMatrix, 0, lookLocal, 0)

                val upLocal = floatArrayOf(0f, 1f, 0f, 0f)
                val upWorld = FloatArray(4)
                Matrix.multiplyMV(upWorld, 0, cabMatrix, 0, upLocal, 0)
                Matrix.setLookAtM(
                    viewMatrix, 0,
                    cameraPos[0], cameraPos[1], cameraPos[2],
                    lookWorld[0], lookWorld[1], lookWorld[2],
                    upWorld[0], upWorld[1], upWorld[2]
                )
            }

            CameraMode.EXTERIOR, CameraMode.FREECAM -> {
                val baseAngle = atan2(fwdX, -fwdZ) + orbitYawRad
                val elev = orbitPitchRad.coerceIn(0.06f, 1.15f)
                val dist = if (snap.cameraMode == CameraMode.FREECAM) orbitDistance * 1.45f else orbitDistance
                val targetX = pose.x - fwdX * 14f
                val targetY = pose.y + 2.6f
                val targetZ = pose.z - fwdZ * 14f

                cameraPos[0] = targetX + sin(baseAngle) * cos(elev) * dist
                cameraPos[1] = targetY + sin(elev) * dist
                cameraPos[2] = targetZ - cos(baseAngle) * cos(elev) * dist
                Matrix.setLookAtM(viewMatrix, 0, cameraPos[0], cameraPos[1], cameraPos[2], targetX, targetY, targetZ, 0f, 1f, 0f)
            }
        }
    }

    private fun computeNightFactor(hour: Float): Float {
        return when {
            hour < 5.3f || hour > 18.8f -> 1.0f
            hour in 5.3f..6.4f -> 1.0f - (hour - 5.3f) / 1.1f
            hour in 17.6f..18.8f -> (hour - 17.6f) / 1.2f
            else -> 0.0f
        }.coerceIn(0f, 1f)
    }

    private fun computeAtmosphere(hour: Float, nightFactor: Float, weather: WeatherType): Float {
        val dayPhase = ((hour - 6.0f) / 12.1f).coerceIn(0f, 1f)
        val sunElev = sin(dayPhase * PI).toFloat()
        val isGolden = (hour in 5.75f..7.25f) || (hour in 16.15f..18.25f)

        val sunAngleAz = 0.55f + dayPhase * 1.95f
        sunDir[0] = cos(sunAngleAz) * (1f - sunElev * 0.35f)
        sunDir[1] = if (nightFactor > 0.7f) 0.38f else (0.16f + sunElev * 0.82f)
        sunDir[2] = sin(sunAngleAz) * 0.65f

        when {
            nightFactor > 0.7f -> {
                setRgb(sunColor, 0.20f, 0.27f, 0.44f)
                setRgb(skyAmbient, 0.12f, 0.17f, 0.28f)
                setRgb(groundAmbient, 0.06f, 0.065f, 0.09f)
                setRgb(skyZenith, 0.018f, 0.04f, 0.10f)
                setRgb(skyHorizon, 0.10f, 0.13f, 0.21f)
                setRgb(fogColor, 0.07f, 0.095f, 0.15f)
            }
            isGolden -> {
                setRgb(sunColor, 1.16f, 0.82f, 0.50f)
                setRgb(skyAmbient, 0.45f, 0.48f, 0.60f)
                setRgb(groundAmbient, 0.28f, 0.24f, 0.20f)
                setRgb(skyZenith, 0.19f, 0.36f, 0.62f)
                setRgb(skyHorizon, 0.86f, 0.68f, 0.52f)
                setRgb(fogColor, 0.78f, 0.67f, 0.58f)
            }
            else -> {
                setRgb(sunColor, 1.14f, 1.07f, 0.96f)
                setRgb(skyAmbient, 0.46f, 0.54f, 0.66f)
                setRgb(groundAmbient, 0.28f, 0.26f, 0.23f)
                setRgb(skyZenith, 0.17f, 0.40f, 0.68f)
                setRgb(skyHorizon, 0.70f, 0.77f, 0.84f)
                setRgb(fogColor, 0.70f, 0.75f, 0.81f)
            }
        }

        return when (weather) {
            WeatherType.CERAH -> 0.00108f
            WeatherType.KABUT -> {
                desaturateTo(skyZenith, 0.60f, 0.64f, 0.68f, 0.72f)
                desaturateTo(skyHorizon, 0.70f, 0.73f, 0.76f, 0.85f)
                desaturateTo(fogColor, 0.70f, 0.73f, 0.76f, 0.88f)
                sunColor[0] *= 0.55f; sunColor[1] *= 0.55f; sunColor[2] *= 0.55f
                0.0034f
            }
            WeatherType.HUJAN -> {
                desaturateTo(skyZenith, 0.20f, 0.24f, 0.32f, 0.82f)
                desaturateTo(skyHorizon, 0.34f, 0.38f, 0.46f, 0.86f)
                desaturateTo(fogColor, 0.34f, 0.38f, 0.44f, 0.88f)
                sunColor[0] *= 0.40f; sunColor[1] *= 0.43f; sunColor[2] *= 0.50f
                0.0025f
            }
        }
    }

    private fun bindWorldUniforms(
        fogDensity: Float,
        headlightStrength: Float,
        shadowsActive: Boolean,
        reflectionsActive: Boolean,
        nightFactor: Float
    ) {
        GLES30.glUseProgram(shaders.worldProgram)
        GLES30.glUniformMatrix4fv(shaders.wLightSpaceMat, 1, false, lightSpaceMatrix, 0)
        GLES30.glUniform1f(shaders.wShadowsEnabled, if (shadowsActive) 1f else 0f)
        GLES30.glUniform1f(shaders.wReflectionsEnabled, if (reflectionsActive) 1f else 0f)
        GLES30.glUniform1f(shaders.wNightFactor, nightFactor)
        GLES30.glUniform3fv(shaders.wSunDir, 1, sunDir, 0)
        GLES30.glUniform3fv(shaders.wSunColor, 1, sunColor, 0)
        GLES30.glUniform3fv(shaders.wSkyAmbient, 1, skyAmbient, 0)
        GLES30.glUniform3fv(shaders.wGroundAmbient, 1, groundAmbient, 0)
        GLES30.glUniform3fv(shaders.wFogColor, 1, fogColor, 0)
        GLES30.glUniform1f(shaders.wFogDensity, fogDensity)
        GLES30.glUniform3fv(shaders.wCameraPos, 1, cameraPos, 0)
        GLES30.glUniform3fv(shaders.wHeadlightPos, 1, headlightPos, 0)
        GLES30.glUniform3fv(shaders.wHeadlightDir, 1, headlightDir, 0)
        GLES30.glUniform1f(shaders.wHeadlightStrength, headlightStrength)

        if (shadowsActive && shadowDepthTex != 0) {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, shadowDepthTex)
            GLES30.glUniform1i(shaders.wShadowMap, 1)
        }
    }

    private fun drawSkyDome(weather: WeatherType, nightFactor: Float) {
        GLES30.glDepthMask(false)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glUseProgram(shaders.skyProgram)
        GLES30.glUniformMatrix4fv(shaders.skyInvViewProj, 1, false, invViewProjMatrix, 0)
        GLES30.glUniform3fv(shaders.skyZenithColor, 1, skyZenith, 0)
        GLES30.glUniform3fv(shaders.skyHorizonColor, 1, skyHorizon, 0)
        GLES30.glUniform3fv(shaders.skySunDir, 1, sunDir, 0)
        GLES30.glUniform3fv(shaders.skySunColor, 1, sunColor, 0)
        val cloudCover = when (weather) {
            WeatherType.CERAH -> 0.30f
            WeatherType.KABUT -> 0.74f
            WeatherType.HUJAN -> 0.94f
        }
        GLES30.glUniform1f(shaders.skyCloudCover, cloudCover)
        GLES30.glUniform1f(shaders.skyNightFactor, nightFactor)
        GLES30.glUniform1f(shaders.skyTime, elapsedSec)

        GLES30.glBindVertexArray(skyVao)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 6)
        GLES30.glBindVertexArray(0)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        GLES30.glDepthMask(true)
    }

    private fun isPointVisible(
        x: Float,
        y: Float,
        z: Float,
        maxDist: Float,
        nearKeepRadius: Float = 28f
    ): Boolean {
        val dx = x - cameraPos[0]
        val dy = y - cameraPos[1]
        val dz = z - cameraPos[2]
        val d2 = dx * dx + dy * dy + dz * dz
        if (d2 > maxDist * maxDist) return false
        if (d2 <= nearKeepRadius * nearKeepRadius) return true
        val dot = dx * camFwd[0] + dy * camFwd[1] + dz * camFwd[2]
        return dot >= -nearKeepRadius
    }

    private fun drawDynamicSignalsAndCrossings(snap: SimSnapshot, drawDist: Float) {
        GLES30.glUseProgram(shaders.worldProgram)

        for (sig in BogorLineRoute.signals) {
            if (abs(sig.distanceMeters - snap.distanceMeters) > drawDist) continue
            val pose = TrackSpline.sample(sig.distanceMeters)
            val sx = pose.x + pose.rightX * 2.48f
            val sz = pose.z + pose.rightZ * 2.48f
            if (!isPointVisible(sx, pose.y + 3f, sz, drawDist, nearKeepRadius = 35f)) continue
            val yawDeg = (atan2(pose.fwdX * snap.direction, -pose.fwdZ * snap.direction) * 180.0 / PI).toFloat()

            Matrix.setIdentityM(tempModel, 0)
            Matrix.translateM(tempModel, 0, sx, pose.y, sz)
            Matrix.rotateM(tempModel, 0, -yawDeg, 0f, 1f, 0f)
            Matrix.multiplyMM(tempMvp, 0, viewProjMatrix, 0, tempModel, 0)

            GLES30.glUniformMatrix4fv(shaders.wModel, 1, false, tempModel, 0)
            GLES30.glUniformMatrix4fv(shaders.wMvp, 1, false, tempMvp, 0)
            signalMastMesh?.draw()

            val isNextSig = abs((sig.distanceMeters - snap.distanceMeters) * snap.direction - snap.distanceToNextSignalMeters) < 12f
            val lensMesh = when {
                isNextSig && snap.nextSignalAspect == SignalAspect.RED -> signalRedMesh
                isNextSig && snap.nextSignalAspect == SignalAspect.YELLOW -> signalYellowMesh
                else -> signalGreenMesh
            }
            lensMesh?.draw()
        }

        for (pjl in BogorLineRoute.levelCrossings) {
            val dist = abs(pjl.distanceMeters - snap.distanceMeters)
            if (dist > drawDist) continue
            val pose = TrackSpline.sample(pjl.distanceMeters)
            if (!isPointVisible(pose.x, pose.y + 1.5f, pose.z, drawDist, nearKeepRadius = 40f)) continue
            val yawDeg = (atan2(pose.fwdX, -pose.fwdZ) * 180.0 / PI).toFloat()
            val closeFactor = ((440f - dist) / 90f).coerceIn(0f, 1f)
            val armAngleDeg = (1f - closeFactor) * 78f

            for (side in floatArrayOf(1f, -1f)) {
                val lat = if (side > 0) 3.8f else WorldChunkBuilder.ONCOMING_TRACK_LATERAL - 3.8f
                val gx = pose.x + pose.rightX * lat
                val gz = pose.z + pose.rightZ * lat
                Matrix.setIdentityM(tempModel, 0)
                Matrix.translateM(tempModel, 0, gx, pose.y + 1.15f, gz)
                Matrix.rotateM(tempModel, 0, -yawDeg + if (side > 0) 0f else 180f, 0f, 1f, 0f)
                Matrix.rotateM(tempModel, 0, armAngleDeg, 0f, 0f, 1f)
                Matrix.multiplyMM(tempMvp, 0, viewProjMatrix, 0, tempModel, 0)
                GLES30.glUniformMatrix4fv(shaders.wModel, 1, false, tempModel, 0)
                GLES30.glUniformMatrix4fv(shaders.wMvp, 1, false, tempMvp, 0)
                crossingGateMesh?.draw()
            }
        }
    }

    private fun drawWorldSigns(
        chunk: WorldChunkData,
        direction: Int,
        fogDensity: Float,
        isNightLit: Boolean
    ) {
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glDisable(GLES30.GL_CULL_FACE)

        val signEmissive = if (isNightLit) 0.88f else 0.25f

        for (stSign in chunk.stationSigns) {
            val pose = TrackSpline.sample(stSign.distanceMeters)
            val px = pose.x + pose.rightX * stSign.lateralMeters
            val pz = pose.z + pose.rightZ * stSign.lateralMeters
            if (!isPointVisible(px, pose.y + stSign.heightMeters, pz, 340f, nearKeepRadius = 18f)) continue
            val yawDeg = (atan2(pose.fwdX * direction, -pose.fwdZ * direction) * 180.0 / PI).toFloat()

            Matrix.setIdentityM(tempModel, 0)
            Matrix.translateM(tempModel, 0, px, pose.y + stSign.heightMeters, pz)
            Matrix.rotateM(tempModel, 0, -yawDeg, 0f, 1f, 0f)
            Matrix.scaleM(tempModel, 0, 2.75f, 0.86f, 1f)
            Matrix.multiplyMM(tempMvp, 0, viewProjMatrix, 0, tempModel, 0)
            atlas.drawTexturedQuad(
                shaders, atlas.getStationSignTexture(stSign.station),
                tempMvp, tempModel, signEmissive, fogColor, fogDensity, cameraPos
            )
        }

        for (marker in chunk.stopMarkers) {
            val pose = TrackSpline.sample(marker.distanceMeters)
            val px = pose.x + pose.rightX * marker.lateralMeters
            val pz = pose.z + pose.rightZ * marker.lateralMeters
            if (!isPointVisible(px, pose.y + marker.heightMeters, pz, 260f, nearKeepRadius = 16f)) continue
            val yawDeg = (atan2(pose.fwdX * direction, -pose.fwdZ * direction) * 180.0 / PI).toFloat()

            Matrix.setIdentityM(tempModel, 0)
            Matrix.translateM(tempModel, 0, px, pose.y + marker.heightMeters, pz)
            Matrix.rotateM(tempModel, 0, -yawDeg, 0f, 1f, 0f)
            Matrix.scaleM(tempModel, 0, 0.72f, 0.72f, 1f)
            Matrix.multiplyMM(tempMvp, 0, viewProjMatrix, 0, tempModel, 0)
            atlas.drawTexturedQuad(
                shaders, atlas.stopMarkerTex,
                tempMvp, tempModel, if (isNightLit) 0.92f else 0.35f, fogColor, fogDensity, cameraPos
            )
        }

        for (sp in chunk.speedSigns) {
            val pose = TrackSpline.sample(sp.distanceMeters)
            val px = pose.x + pose.rightX * sp.lateralMeters
            val pz = pose.z + pose.rightZ * sp.lateralMeters
            if (!isPointVisible(px, pose.y + 2.38f, pz, 280f, nearKeepRadius = 16f)) continue
            val yawDeg = (atan2(pose.fwdX * direction, -pose.fwdZ * direction) * 180.0 / PI).toFloat()

            Matrix.setIdentityM(tempModel, 0)
            Matrix.translateM(tempModel, 0, px, pose.y + 2.38f, pz)
            Matrix.rotateM(tempModel, 0, -yawDeg, 0f, 1f, 0f)
            Matrix.scaleM(tempModel, 0, 0.80f, 0.80f, 1f)
            Matrix.multiplyMM(tempMvp, 0, viewProjMatrix, 0, tempModel, 0)
            atlas.drawTexturedQuad(
                shaders, atlas.getSpeedLimitTexture(sp.limitKmh),
                tempMvp, tempModel, signEmissive, fogColor, fogDensity, cameraPos
            )
        }

        // Keep back-face culling ON for customSigns so single-sided plaques/PID boards never render mirrored from behind!
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        for (cs in chunk.customSigns) {
            val pose = TrackSpline.sample(cs.distanceMeters)
            val px = pose.x + pose.rightX * cs.lateralMeters
            val pz = pose.z + pose.rightZ * cs.lateralMeters
            if (!isPointVisible(px, pose.y + cs.heightMeters, pz, 380f, nearKeepRadius = 22f)) continue
            val baseYawDeg = (atan2(pose.fwdX, -pose.fwdZ) * 180.0 / PI).toFloat()

            Matrix.setIdentityM(tempModel, 0)
            Matrix.translateM(tempModel, 0, px, pose.y + cs.heightMeters, pz)
            Matrix.rotateM(tempModel, 0, -baseYawDeg + cs.yawOffsetDeg, 0f, 1f, 0f)
            Matrix.scaleM(tempModel, 0, cs.width, cs.height, 1f)
            Matrix.multiplyMM(tempMvp, 0, viewProjMatrix, 0, tempModel, 0)
            val csEmissive = if (cs.alwaysEmissive) (if (isNightLit) 0.96f else 0.68f) else signEmissive
            atlas.drawTexturedQuad(
                shaders, atlas.getCustomSignTexture(cs.kind),
                tempMvp, tempModel, csEmissive, fogColor, fogDensity, cameraPos
            )
        }

        GLES30.glDisable(GLES30.GL_BLEND)
    }

    private fun drawRain() {
        val buf = rainFloatBuf ?: return
        buf.position(0)
        val cx = cameraPos[0]
        val cy = cameraPos[1]
        val cz = cameraPos[2]
        val fallShift = (elapsedSec * 24f) % 18f

        var i = 0
        val count = rainVertexCount / 2
        while (i < count) {
            val h1 = ((i * 73 % 997) / 997f - 0.5f) * 34f
            val h2 = ((i * 151 % 991) / 991f) * 18f
            val h3 = ((i * 227 % 983) / 983f - 0.5f) * 34f
            var ry = h2 - fallShift
            if (ry < -4f) ry += 18f

            val x = cx + h1
            val y = cy + ry - 2f
            val z = cz + h3
            buf.put(x).put(y).put(z)
            buf.put(x + 0.08f).put(y - 0.68f).put(z + 0.08f)
            i++
        }
        buf.position(0)

        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glUseProgram(shaders.rainProgram)
        GLES30.glUniformMatrix4fv(shaders.rainMvp, 1, false, viewProjMatrix, 0)
        GLES30.glUniform4f(shaders.rainColor, 0.80f, 0.88f, 0.98f, 0.44f)

        GLES30.glBindVertexArray(rainVao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, rainVbo)
        GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, rainVertexCount * 3 * 4, buf)
        GLES30.glDrawArrays(GLES30.GL_LINES, 0, rainVertexCount)
        GLES30.glBindVertexArray(0)
        GLES30.glDisable(GLES30.GL_BLEND)
    }

    private fun initSkyQuad() {
        val verts = floatArrayOf(
            -1f, -1f,  1f, -1f,  1f, 1f,
            -1f, -1f,  1f,  1f, -1f, 1f
        )
        val vao = IntArray(1)
        val vbo = IntArray(1)
        GLES30.glGenVertexArrays(1, vao, 0)
        GLES30.glGenBuffers(1, vbo, 0)
        val buf = ByteBuffer.allocateDirect(verts.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        buf.put(verts).position(0)
        GLES30.glBindVertexArray(vao[0])
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo[0])
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, verts.size * 4, buf, GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 2 * 4, 0)
        GLES30.glBindVertexArray(0)
        skyVao = vao[0]
        skyVbo = vbo[0]
    }

    private fun initRainBuffer() {
        val byteBuf = ByteBuffer.allocateDirect(rainVertexCount * 3 * 4).order(ByteOrder.nativeOrder())
        rainFloatBuf = byteBuf.asFloatBuffer()
        val vao = IntArray(1)
        val vbo = IntArray(1)
        GLES30.glGenVertexArrays(1, vao, 0)
        GLES30.glGenBuffers(1, vbo, 0)
        GLES30.glBindVertexArray(vao[0])
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo[0])
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, rainVertexCount * 3 * 4, null, GLES30.GL_DYNAMIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 3 * 4, 0)
        GLES30.glBindVertexArray(0)
        rainVao = vao[0]
        rainVbo = vbo[0]
    }

    private fun initSignalAndGateMeshes() {
        val mast = LitMeshBuilder(2048)
        mast.addVerticalCylinder(0f, 0f, 0f, 0.085f, 0.075f, 4.15f, 8, 0.46f, 0.50f, 0.54f, roughness = 0.34f, matId = ShaderLibrary.MAT_METAL)
        // Concrete base plinth
        mast.addBox(0f, 0.16f, 0f, 0.34f, 0.32f, 0.34f, 0.56f, 0.58f, 0.60f, roughness = 0.82f)
        // Slimmer rounded-look signal target board with crisp white outer trim
        mast.addBox(0f, 3.85f, 0.02f, 0.48f, 1.24f, 0.06f, 0.88f, 0.89f, 0.90f, roughness = 0.48f)
        mast.addBox(0f, 3.85f, 0.04f, 0.42f, 1.18f, 0.10f, 0.09f, 0.10f, 0.12f, roughness = 0.52f)
        // Rear individual cylindrical lamp housings + rear conduit pipe + junction box (authentic rear view!)
        for (ly in floatArrayOf(4.18f, 3.85f, 3.52f)) {
            mast.addBox(0f, ly, -0.09f, 0.28f, 0.26f, 0.20f, 0.18f, 0.20f, 0.23f, roughness = 0.46f, matId = ShaderLibrary.MAT_METAL)
            mast.addBox(0f, ly + 0.10f, 0.24f, 0.28f, 0.045f, 0.22f, 0.12f, 0.13f, 0.15f, roughness = 0.55f)
        }
        // Rear vertical cable conduit & lower grey relay box
        mast.addVerticalCylinder(0.11f, 0.95f, -0.08f, 0.022f, 0.022f, 2.55f, 6, 0.34f, 0.36f, 0.40f, roughness = 0.40f, matId = ShaderLibrary.MAT_METAL)
        mast.addBox(0f, 1.35f, -0.14f, 0.30f, 0.42f, 0.20f, 0.52f, 0.55f, 0.58f, roughness = 0.48f, matId = ShaderLibrary.MAT_METAL)
        // Front white identification number plate
        mast.addBox(0f, 2.55f, 0.08f, 0.22f, 0.65f, 0.04f, 0.94f, 0.94f, 0.92f)
        signalMastMesh = mast.uploadToGpu()

        signalGreenMesh = LitMeshBuilder(512).apply {
            addBox(0f, 4.18f, 0.21f, 0.24f, 0.24f, 0.06f, 0.16f, 1.0f, 0.45f, emissive = 1.0f)
        }.uploadToGpu()
        signalYellowMesh = LitMeshBuilder(512).apply {
            addBox(0f, 3.85f, 0.21f, 0.24f, 0.24f, 0.06f, 1.0f, 0.84f, 0.14f, emissive = 1.0f)
        }.uploadToGpu()
        signalRedMesh = LitMeshBuilder(512).apply {
            addBox(0f, 3.52f, 0.21f, 0.24f, 0.24f, 0.06f, 1.0f, 0.18f, 0.18f, emissive = 1.0f)
        }.uploadToGpu()

        val gate = LitMeshBuilder(1024)
        for (seg in 0 until 6) {
            val isRed = seg % 2 == 0
            gate.addBox(
                0.45f + seg * 0.72f, 0f, 0f,
                0.70f, 0.11f, 0.09f,
                if (isRed) 0.94f else 0.98f,
                if (isRed) 0.14f else 0.98f,
                if (isRed) 0.16f else 0.96f,
                emissive = 0.18f,
                roughness = 0.42f
            )
        }
        crossingGateMesh = gate.uploadToGpu()
    }

    private fun setRgb(arr: FloatArray, r: Float, g: Float, b: Float) {
        arr[0] = r; arr[1] = g; arr[2] = b
    }

    private fun desaturateTo(arr: FloatArray, tr: Float, tg: Float, tb: Float, factor: Float) {
        arr[0] = arr[0] + (tr - arr[0]) * factor
        arr[1] = arr[1] + (tg - arr[1]) * factor
        arr[2] = arr[2] + (tb - arr[2]) * factor
    }
}
