package id.krlsim.bogor3d.gl

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.opengl.GLES30
import android.opengl.GLUtils
import id.krlsim.bogor3d.model.Station
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Generates high-resolution mipmapped Canvas textures for railway signs, station nameboards,
 * 'S' stop markers, cab car number plates, high-contrast backlit cab gauges,
 * 12 labeled cab indicator lamps, and the hanging Lin Bogor timetable clipboard.
 */
class TextureSignAtlas {

    val stopMarkerTex: Int
    val speedometerTex: Int
    val pressureGaugeTex: Int
    val timetableTex: Int
    val kaiLogoTex: Int
    val commuterBadgeTex: Int
    val lampTextures: List<Int>
    val quadVao: Int
    private val quadVbo: Int

    private val stationTextures = mutableMapOf<String, Int>()
    private val speedSignTextures = mutableMapOf<Int, Int>()
    private val carPlateTextures = mutableMapOf<String, Int>()
    private val customSignTextures = mutableMapOf<CustomSignKind, Int>()
    private val ledDestTextures = mutableMapOf<String, Int>()

    init {
        val quadVerts = floatArrayOf(
            -0.5f, -0.5f, 0f, 0f, 1f,
            0.5f, -0.5f, 0f, 1f, 1f,
            0.5f, 0.5f, 0f, 1f, 0f,
            -0.5f, -0.5f, 0f, 0f, 1f,
            0.5f, 0.5f, 0f, 1f, 0f,
            -0.5f, 0.5f, 0f, 0f, 0f
        )
        val vao = IntArray(1)
        val vbo = IntArray(1)
        GLES30.glGenVertexArrays(1, vao, 0)
        GLES30.glGenBuffers(1, vbo, 0)
        val buf = ByteBuffer.allocateDirect(quadVerts.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        buf.put(quadVerts).position(0)

        GLES30.glBindVertexArray(vao[0])
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo[0])
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, quadVerts.size * 4, buf, GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 5 * 4, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 2, GLES30.GL_FLOAT, false, 5 * 4, 3 * 4)
        GLES30.glBindVertexArray(0)
        quadVao = vao[0]
        quadVbo = vbo[0]

        stopMarkerTex = createStopMarkerTexture()
        speedometerTex = createSpeedometerTexture()
        pressureGaugeTex = createPressureGaugeTexture()
        timetableTex = createTimetableTexture()
        kaiLogoTex = createKaiLogoTexture()
        commuterBadgeTex = createCommuterBadgeTexture()
        lampTextures = listOf(
            "PINTU", "DAYA", "TRAKSI", "REM",
            "DARURAT", "ATS", "SLIP", "VIG",
            "BAT", "COMP", "MG", "EG"
        ).map { createCabLampTexture(it) }
    }

    fun getLedDestinationTexture(trainNumber: String, destination: String): Int {
        val key = "$trainNumber|$destination"
        return ledDestTextures.getOrPut(key) {
            createLedDestinationTexture(trainNumber, destination)
        }
    }

    fun getStationSignTexture(station: Station): Int {
        return stationTextures.getOrPut(station.code) {
            createStationSignTexture(station)
        }
    }

    fun getSpeedLimitTexture(limitKmh: Int): Int {
        return speedSignTextures.getOrPut(limitKmh) {
            createSpeedLimitTexture(limitKmh)
        }
    }

    fun getCarPlateTexture(carNumber: String): Int {
        return carPlateTextures.getOrPut(carNumber) {
            createCarPlateTexture(carNumber)
        }
    }

    fun getCustomSignTexture(kind: CustomSignKind): Int {
        return customSignTextures.getOrPut(kind) {
            when (kind) {
                CustomSignKind.JAKK_FACADE_SIGN -> createJakartaKotaFacadeSignTexture()
                CustomSignKind.JAKK_TRACK_BOGOR -> createTrackBladeTexture(
                    leftTrack = "JALUR 6",
                    rightTrack = "JALUR 5",
                    subtitle = "COMMUTER LINE BOGOR · JAKK",
                    accentColor = Color.rgb(218, 32, 42)
                )
                CustomSignKind.JAKK_TRACK_PRIUK -> createTrackBladeTexture(
                    leftTrack = "JALUR 7",
                    rightTrack = "JALUR 8",
                    subtitle = "BOGOR (J7) · TANJUNG PRIUK (J8)",
                    accentColor = Color.rgb(224, 58, 128)
                )
                CustomSignKind.JAKK_TRACK_CIKARANG -> createTrackBladeTexture(
                    leftTrack = "JALUR 4",
                    rightTrack = "JALUR 3",
                    subtitle = "COMMUTER LINE · KA ANTAR KOTA",
                    accentColor = Color.rgb(24, 114, 204)
                )
                CustomSignKind.JAKK_CONCOURSE_PID -> createConcoursePidTexture()
                CustomSignKind.JAYAKARTA_FACADE_SIGN -> createStationFacadeBannerTexture("STASIUN JAYAKARTA", "B02 · COMMUTER LINE BOGOR", Color.rgb(228, 42, 128))
                CustomSignKind.JAYAKARTA_TRACK_BOGOR -> createTrackBladeTexture(
                    leftTrack = "JALUR 2",
                    rightTrack = "BOGOR →",
                    subtitle = "STASIUN JAYAKARTA · B02",
                    accentColor = Color.rgb(228, 42, 128)
                )
                CustomSignKind.JAYAKARTA_TRACK_JAKK -> createTrackBladeTexture(
                    leftTrack = "← JAKK",
                    rightTrack = "JALUR 1",
                    subtitle = "STASIUN JAYAKARTA · B02",
                    accentColor = Color.rgb(228, 42, 128)
                )
                CustomSignKind.SF_8 -> createSfMarkerTexture(8)
                CustomSignKind.SF_10 -> createSfMarkerTexture(10)
                CustomSignKind.SF_12 -> createSfMarkerTexture(12)
            }
        }
    }

    fun drawTexturedQuad(
        shaders: ShaderLibrary,
        textureId: Int,
        mvpMatrix: FloatArray,
        modelMatrix: FloatArray,
        emissive: Float,
        fogColor: FloatArray,
        fogDensity: Float,
        cameraPos: FloatArray,
        tintR: Float = 1f,
        tintG: Float = 1f,
        tintB: Float = 1f,
        tintA: Float = 1f
    ) {
        GLES30.glUseProgram(shaders.signProgram)
        GLES30.glUniformMatrix4fv(shaders.sMvp, 1, false, mvpMatrix, 0)
        GLES30.glUniformMatrix4fv(shaders.sModel, 1, false, modelMatrix, 0)
        GLES30.glUniform4f(shaders.sTint, tintR, tintG, tintB, tintA)
        GLES30.glUniform1f(shaders.sEmissive, emissive)
        GLES30.glUniform3fv(shaders.sFogColor, 1, fogColor, 0)
        GLES30.glUniform1f(shaders.sFogDensity, fogDensity)
        GLES30.glUniform3fv(shaders.sCameraPos, 1, cameraPos, 0)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textureId)
        GLES30.glUniform1i(shaders.sTexture, 0)

        GLES30.glBindVertexArray(quadVao)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 6)
        GLES30.glBindVertexArray(0)
    }

    fun release() {
        val ids = mutableListOf(stopMarkerTex, speedometerTex, pressureGaugeTex, timetableTex, kaiLogoTex, commuterBadgeTex)
        ids.addAll(lampTextures)
        ids.addAll(stationTextures.values)
        ids.addAll(speedSignTextures.values)
        ids.addAll(carPlateTextures.values)
        ids.addAll(customSignTextures.values)
        ids.addAll(ledDestTextures.values)
        GLES30.glDeleteTextures(ids.size, ids.toIntArray(), 0)
        GLES30.glDeleteBuffers(1, intArrayOf(quadVbo), 0)
        GLES30.glDeleteVertexArrays(1, intArrayOf(quadVao), 0)
    }

    private fun createCarPlateTexture(carNumber: String): Int {
        val bmp = Bitmap.createBitmap(256, 72, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(24, 28, 36))
        val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(180, 188, 198)
            style = Paint.Style.STROKE
            strokeWidth = 6f
        }
        c.drawRect(4f, 4f, 252f, 68f, border)
        val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(242, 246, 252)
            textSize = 38f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        c.drawText(carNumber, 128f, 49f, txt)
        return uploadBitmap(bmp)
    }

    private fun createCabLampTexture(label: String): Int {
        val bmp = Bitmap.createBitmap(128, 64, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.WHITE)
        val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(24, 28, 36)
            style = Paint.Style.STROKE
            strokeWidth = 7f
        }
        c.drawRect(3f, 3f, 125f, 61f, border)
        val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(15, 19, 25)
            textSize = when {
                label.length >= 7 -> 21f
                label.length >= 5 -> 24f
                else -> 28f
            }
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        c.drawText(label, 64f, 41f, txt)
        return uploadBitmap(bmp)
    }

    private fun uploadBitmap(bmp: Bitmap): Int {
        val tex = IntArray(1)
        GLES30.glGenTextures(1, tex, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex[0])
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bmp, 0)
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
        bmp.recycle()
        return tex[0]
    }

    private fun createStopMarkerTexture(): Int {
        val bmp = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(248, 204, 24))
        val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(20, 22, 26)
            style = Paint.Style.STROKE
            strokeWidth = 22f
        }
        c.drawRect(14f, 14f, 242f, 242f, border)
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(18, 20, 24)
            textSize = 152f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        c.drawText("S", 128f, 164f, text)
        val sub = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(18, 20, 24)
            textSize = 36f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        c.drawText("8 SF", 128f, 218f, sub)
        return uploadBitmap(bmp)
    }

    private fun createStationSignTexture(station: Station): Int {
        val bmp = Bitmap.createBitmap(512, 160, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(14, 24, 44))
        val redPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(216, 32, 42) }
        c.drawRect(0f, 132f, 512f, 160f, redPaint)

        val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (station.isPassThrough) Color.rgb(234, 179, 8) else Color.rgb(216, 32, 42)
        }
        c.drawRoundRect(RectF(18f, 24f, 126f, 114f), 16f, 16f, pillPaint)

        val codePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 44f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        c.drawText(station.code, 72f, 83f, codePaint)

        val namePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = if (station.name.length > 14) 36f else 44f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.LEFT
        }
        c.drawText(station.name.uppercase(), 144f, 75f, namePaint)

        val elevPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(186, 206, 234)
            textSize = 24f
            textAlign = Paint.Align.LEFT
        }
        c.drawText("+${station.elevationMeters.toInt()} m · COMMUTER LIN BOGOR", 146f, 112f, elevPaint)
        return uploadBitmap(bmp)
    }

    private fun createSpeedLimitTexture(limitKmh: Int): Int {
        val bmp = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.TRANSPARENT)
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(246, 246, 243) }
        c.drawCircle(128f, 128f, 118f, bg)
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(214, 34, 42)
            style = Paint.Style.STROKE
            strokeWidth = 22f
        }
        c.drawCircle(128f, 128f, 106f, ring)
        val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(18, 22, 30)
            textSize = 104f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        c.drawText(limitKmh.toString(), 128f, 162f, txt)
        return uploadBitmap(bmp)
    }

    private fun createSpeedometerTexture(): Int {
        val bmp = Bitmap.createBitmap(320, 320, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.TRANSPARENT)
        val face = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(16, 22, 32) }
        c.drawCircle(160f, 160f, 152f, face)
        val outerBezel = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(138, 148, 162)
            style = Paint.Style.STROKE
            strokeWidth = 14f
        }
        c.drawCircle(160f, 160f, 146f, outerBezel)

        // Green normal arc (0..80) + Red high-speed arc (80..120)
        val greenArc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(45, 200, 120)
            style = Paint.Style.STROKE
            strokeWidth = 8f
        }
        val redArc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(235, 64, 64)
            style = Paint.Style.STROKE
            strokeWidth = 8f
        }
        val arcRect = RectF(36f, 36f, 284f, 284f)
        c.drawArc(arcRect, 135f, 180f, false, greenArc)
        c.drawArc(arcRect, 315f, 90f, false, redArc)

        val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(232, 240, 248)
            strokeWidth = 4f
        }
        val numPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(240, 246, 252)
            textSize = 26f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        for (v in 0..120 step 5) {
            val deg = 135f + (v / 120f) * 270f
            val rad = (deg * PI / 180.0).toFloat()
            val isMajor = v % 20 == 0
            val isMid = v % 10 == 0
            val rIn = when {
                isMajor -> 104f
                isMid -> 114f
                else -> 122f
            }
            val rOut = 134f
            tickPaint.strokeWidth = if (isMajor) 5f else 2.5f
            c.drawLine(160f + cos(rad) * rIn, 160f + sin(rad) * rIn, 160f + cos(rad) * rOut, 160f + sin(rad) * rOut, tickPaint)
            if (isMajor) {
                c.drawText(v.toString(), 160f + cos(rad) * 82f, 160f + sin(rad) * 82f + 9f, numPaint)
            }
        }
        val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(160, 178, 198)
            textSize = 24f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        c.drawText("km/h", 160f, 248f, label)
        // Center metallic hub
        c.drawCircle(160f, 160f, 14f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(92, 100, 114) })
        return uploadBitmap(bmp)
    }

    private fun createPressureGaugeTexture(): Int {
        val bmp = Bitmap.createBitmap(320, 320, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.TRANSPARENT)
        val face = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(20, 24, 34) }
        c.drawCircle(160f, 160f, 152f, face)
        val outerBezel = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(138, 148, 162)
            style = Paint.Style.STROKE
            strokeWidth = 14f
        }
        c.drawCircle(160f, 160f, 146f, outerBezel)

        val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(250, 204, 21)
            strokeWidth = 4f
        }
        val numPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 28f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        for (step in 0..12) {
            val v = step * 0.5f
            val deg = 135f + (v / 6f) * 270f
            val rad = (deg * PI / 180.0).toFloat()
            val isMajor = step % 2 == 0
            val rIn = if (isMajor) 106f else 118f
            c.drawLine(160f + cos(rad) * rIn, 160f + sin(rad) * rIn, 160f + cos(rad) * 134f, 160f + sin(rad) * 134f, tickPaint)
            if (isMajor) {
                c.drawText(v.toInt().toString(), 160f + cos(rad) * 84f, 160f + sin(rad) * 84f + 10f, numPaint)
            }
        }
        val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(250, 204, 21)
            textSize = 22f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        c.drawText("BC / MR BAR", 160f, 248f, label)
        c.drawCircle(160f, 160f, 14f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(92, 100, 114) })
        return uploadBitmap(bmp)
    }

    private fun createTimetableTexture(): Int {
        val bmp = Bitmap.createBitmap(256, 384, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(245, 242, 234))
        val headerBg = Paint().apply { color = Color.rgb(208, 32, 42) }
        c.drawRect(0f, 0f, 256f, 52f, headerBg)

        val hTxt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 22f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        c.drawText("LIN BOGOR · KA 1320", 128f, 34f, hTxt)

        val rowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(24, 30, 40)
            textSize = 18f
            typeface = Typeface.MONOSPACE
        }
        val linePaint = Paint().apply { color = Color.rgb(200, 204, 210); strokeWidth = 2f }

        val rows = listOf(
            "B01 JAK KOTA  16:53",
            "B02 JAYAKARTA 16:56",
            "B03 M. BESAR  16:59",
            "B05 JUANDA    17:04",
            "B07 GONDANGDA 17:08",
            "B09 MANGGARAI 17:14",
            "B10 TEBET     17:19",
            "B14 P. MINGGU 17:29",
            "B18 UNIV. IND 17:43",
            "B21 DEPOK     17:52",
            "B22 CITAYAM   18:01",
            "B26 BOGOR     18:22"
        )
        var y = 80f
        for ((idx, r) in rows.withIndex()) {
            if (idx % 2 == 1) {
                c.drawRect(8f, y - 19f, 248f, y + 6f, Paint().apply { color = Color.rgb(233, 230, 220) })
            }
            c.drawText(r, 16f, y, rowPaint)
            c.drawLine(12f, y + 7f, 244f, y + 7f, linePaint)
            y += 25f
        }
        return uploadBitmap(bmp)
    }

    private fun createJakartaKotaFacadeSignTexture(): Int {
        val bmp = Bitmap.createBitmap(1024, 168, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        // Heritage Art Deco Beos dark teal-slate background with warm brass-gold border
        c.drawColor(Color.rgb(18, 44, 46))
        val outerBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(220, 186, 102)
            style = Paint.Style.STROKE
            strokeWidth = 10f
        }
        c.drawRect(6f, 6f, 1018f, 162f, outerBorder)
        val innerBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(168, 138, 70)
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        c.drawRect(16f, 16f, 1008f, 152f, innerBorder)
        // KAI Commuter red accent underline
        c.drawRect(110f, 118f, 914f, 127f, Paint().apply { color = Color.rgb(218, 34, 44) })

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(252, 244, 220)
            textSize = 72f
            letterSpacing = 0.08f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        c.drawText("STASIUN JAKARTA KOTA", 512f, 94f, titlePaint)

        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(226, 198, 126)
            textSize = 24f
            letterSpacing = 0.14f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        c.drawText("BEOS · HERITAGE 1929 · +4m · B01", 512f, 148f, subPaint)
        return uploadBitmap(bmp)
    }

    private fun createTrackBladeTexture(
        leftTrack: String,
        rightTrack: String,
        subtitle: String,
        accentColor: Int
    ): Int {
        val bmp = Bitmap.createBitmap(768, 192, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(14, 26, 48))
        c.drawRect(0f, 0f, 768f, 16f, Paint().apply { color = accentColor })
        c.drawRect(0f, 176f, 768f, 192f, Paint().apply { color = accentColor })

        // Center divider
        c.drawRect(381f, 28f, 387f, 118f, Paint().apply { color = Color.rgb(74, 96, 134) })

        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 54f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        c.drawText("← $leftTrack", 192f, 92f, trackPaint)
        c.drawText("$rightTrack →", 576f, 92f, trackPaint)

        val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentColor }
        c.drawRoundRect(RectF(84f, 122f, 684f, 164f), 14f, 14f, pillPaint)

        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 27f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        c.drawText(subtitle, 384f, 152f, subPaint)
        return uploadBitmap(bmp)
    }

    private fun createConcoursePidTexture(): Int {
        val bmp = Bitmap.createBitmap(1024, 320, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        // High-contrast LED departure board housing
        c.drawColor(Color.rgb(12, 16, 24))
        val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(92, 102, 118)
            style = Paint.Style.STROKE
            strokeWidth = 10f
        }
        c.drawRect(5f, 5f, 1019f, 315f, framePaint)

        // KAI Commuter Red Header Bar
        c.drawRect(12f, 12f, 1012f, 68f, Paint().apply { color = Color.rgb(206, 28, 38) })
        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 31f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.LEFT
        }
        c.drawText("KEBERANGKATAN · STASIUN JAKARTA KOTA (JAKK)", 32f, 50f, headerPaint)
        val clockPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(254, 226, 112)
            textSize = 30f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        c.drawText("16:53 WIB", 992f, 50f, clockPaint)

        // Column header strip
        c.drawRect(12f, 70f, 1012f, 104f, Paint().apply { color = Color.rgb(24, 34, 52) })
        val colPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(174, 196, 224)
            textSize = 21f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        c.drawText("JALUR   NO KA    TUJUAN              BERANGKAT   STATUS", 32f, 94f, colPaint)

        data class PidRow(val text: String, val badgeColor: Int, val statusColor: Int)
        val rows = listOf(
            PidRow("  6    KA 1320   BOGOR (LIN MERAH)    16:53      PERSIAPAN", Color.rgb(218, 32, 42), Color.rgb(74, 240, 134)),
            PidRow("  7    KA 1322   BOGOR (LIN MERAH)    17:01      8 MENIT", Color.rgb(218, 32, 42), Color.rgb(252, 206, 68)),
            PidRow("  8    KA 2214   TANJUNG PRIUK        17:05      12 MENIT", Color.rgb(226, 56, 132), Color.rgb(252, 206, 68)),
            PidRow("  5    KA 1324   NAMBO                17:12      19 MENIT", Color.rgb(218, 32, 42), Color.rgb(252, 206, 68)),
            PidRow("  4    KA 1326   BOGOR (LIN MERAH)    17:18      25 MENIT", Color.rgb(218, 32, 42), Color.rgb(252, 206, 68))
        )
        val rowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 26f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val sepPaint = Paint().apply { color = Color.rgb(34, 44, 60); strokeWidth = 2f }
        var rowY = 142f
        for ((idx, r) in rows.withIndex()) {
            if (idx % 2 == 1) {
                c.drawRect(12f, rowY - 28f, 1012f, rowY + 11f, Paint().apply { color = Color.rgb(18, 24, 36) })
            }
            c.drawRoundRect(RectF(26f, rowY - 24f, 88f, rowY + 6f), 8f, 8f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = r.badgeColor })
            rowPaint.color = r.statusColor
            c.drawText(r.text, 30f, rowY, rowPaint)
            c.drawLine(14f, rowY + 12f, 1010f, rowY + 12f, sepPaint)
            rowY += 41f
        }
        return uploadBitmap(bmp)
    }

    /**
     * Authentic modern KAI Commuter transparent white nose logo painted directly onto the
     * crimson-maroon JR 205 front band (matching real-world KRL Commuter Line livery).
     */
    private fun createKaiLogoTexture(): Int {
        val bmp = Bitmap.createBitmap(512, 192, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.TRANSPARENT)

        // Bold italic crisp white "KAI" monogram
        val kaiPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 112f
            letterSpacing = 0.05f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD_ITALIC)
            textAlign = Paint.Align.CENTER
            setShadowLayer(6f, 0f, 3f, Color.argb(140, 0, 0, 0))
        }
        c.drawText("KAI", 214f, 114f, kaiPaint)

        // Dynamic orange-amber speed chevron accent cutting subtly at lower edge of "A/I"
        val orangePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(245, 130, 32) }
        val swoosh = android.graphics.Path().apply {
            moveTo(106f, 124f)
            lineTo(318f, 116f)
            lineTo(340f, 127f)
            lineTo(106f, 132f)
            close()
        }
        c.drawPath(swoosh, orangePaint)

        // Crisp italic white "Commuter" sub-word aligned to the right under KAI
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(245, 255, 255, 255)
            textSize = 44f
            letterSpacing = 0.03f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD_ITALIC)
            textAlign = Paint.Align.LEFT
            setShadowLayer(4f, 0f, 2f, Color.argb(140, 0, 0, 0))
        }
        c.drawText("Commuter", 206f, 166f, subPaint)
        return uploadBitmap(bmp)
    }

    /**
     * Compact side-body "KAI Commuter" red-white-blue livery badge placed beside the cab doors.
     */
    private fun createCommuterBadgeTexture(): Int {
        val bmp = Bitmap.createBitmap(512, 128, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.TRANSPARENT)

        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(252, 252, 254) }
        c.drawRoundRect(RectF(8f, 12f, 504f, 116f), 20f, 20f, bg)
        // Left KAI blue tab
        c.drawRoundRect(RectF(8f, 12f, 186f, 116f), 20f, 20f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(15, 47, 100) })
        c.drawRect(156f, 12f, 186f, 116f, Paint().apply { color = Color.rgb(15, 47, 100) })
        // Orange diagonal speed stripe separating blue & white
        c.drawRect(184f, 12f, 198f, 116f, Paint().apply { color = Color.rgb(243, 111, 33) })

        val kaiTxt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 68f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD_ITALIC)
            textAlign = Paint.Align.CENTER
        }
        c.drawText("KAI", 98f, 88f, kaiTxt)

        val comTxt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(206, 26, 38)
            textSize = 44f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        c.drawText("COMMUTER", 352f, 80f, comTxt)
        return uploadBitmap(bmp)
    }

    /**
     * Authentic JR East 205 Series wide front black LED dot-matrix header with dual recessed boxes:
     * left red-orange train number (e.g. "B 1246") and right warm amber-orange destination ("BOGOR").
     */
    private fun createLedDestinationTexture(trainNumber: String, destination: String): Int {
        val bmp = Bitmap.createBitmap(768, 128, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(12, 13, 17))

        val slotBg = Paint().apply { color = Color.rgb(20, 14, 14) }
        val slotBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(42, 46, 54)
            style = Paint.Style.STROKE
            strokeWidth = 4f
        }
        // Left train-number LED box & right destination LED box
        c.drawRect(14f, 14f, 250f, 114f, slotBg)
        c.drawRect(14f, 14f, 250f, 114f, slotBorder)
        c.drawRect(274f, 14f, 754f, 114f, slotBg)
        c.drawRect(274f, 14f, 754f, 114f, slotBorder)

        // Subtle dot-matrix grid lines
        val dotBg = Paint().apply { color = Color.rgb(34, 20, 16) }
        var gx = 24f
        while (gx < 748f) {
            var gy = 22f
            while (gy < 108f) {
                c.drawRect(gx, gy, gx + 4f, gy + 4f, dotBg)
                gy += 12f
            }
            gx += 12f
        }

        val numPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(255, 118, 42)
            textSize = 62f
            letterSpacing = 0.04f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val numClean = trainNumber.replace("KA ", "").trim().ifEmpty { "1246" }
        c.drawText(numClean, 132f, 84f, numPaint)

        val destPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(255, 146, 36)
            textSize = 72f
            letterSpacing = 0.08f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val destClean = destination.uppercase().take(11)
        c.drawText(destClean, 514f, 88f, destPaint)
        return uploadBitmap(bmp)
    }

    /**
     * Reusable crisp facade entrance sign banner for elevated KAI Commuter stations (e.g. B02 Jayakarta).
     */
    private fun createStationFacadeBannerTexture(title: String, subtitle: String, accentColor: Int): Int {
        val bmp = Bitmap.createBitmap(1024, 224, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(18, 28, 48))

        // Signature station accent bar along bottom & left edge
        val accentPaint = Paint().apply { color = accentColor }
        c.drawRect(0f, 186f, 1024f, 224f, accentPaint)
        c.drawRect(0f, 0f, 24f, 224f, accentPaint)

        val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(180, 255, 255, 255)
            style = Paint.Style.STROKE
            strokeWidth = 5f
        }
        c.drawRect(8f, 8f, 1016f, 216f, border)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 84f
            letterSpacing = 0.05f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        c.drawText(title, 524f, 106f, titlePaint)

        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(248, 214, 72)
            textSize = 36f
            letterSpacing = 0.08f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        c.drawText(subtitle, 524f, 162f, subPaint)
        return uploadBitmap(bmp)
    }

    /**
     * Indonesian KRL stamformasi stopping board (SF 8, SF 10, SF 12).
     */
    private fun createSfMarkerTexture(cars: Int): Int {
        val bmp = Bitmap.createBitmap(256, 176, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.rgb(246, 246, 244))

        val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = when (cars) {
                8 -> Color.rgb(214, 34, 42)
                10 -> Color.rgb(24, 114, 204)
                else -> Color.rgb(22, 138, 68)
            }
            style = Paint.Style.STROKE
            strokeWidth = 18f
        }
        c.drawRect(9f, 9f, 247f, 167f, border)

        val sfPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(18, 22, 28)
            textSize = 94f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        c.drawText("SF $cars", 128f, 118f, sfPaint)
        return uploadBitmap(bmp)
    }
}
