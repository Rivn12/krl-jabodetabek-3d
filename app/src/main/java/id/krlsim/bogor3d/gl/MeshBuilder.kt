package id.krlsim.bogor3d.gl

import android.opengl.GLES30
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * GPU-backed vertex buffer for interleaved WorldLitShader v2 vertices:
 * [posX, posY, posZ, normX, normY, normZ, colR, colG, colB, emissive, roughness, matId] = 12 floats (48 bytes).
 */
class LitMesh(
    private val vboId: Int,
    private val vaoId: Int,
    val vertexCount: Int
) {
    fun draw() {
        if (vertexCount <= 0 || vaoId == 0) return
        GLES30.glBindVertexArray(vaoId)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, vertexCount)
        GLES30.glBindVertexArray(0)
    }

    fun delete() {
        if (vboId != 0) GLES30.glDeleteBuffers(1, intArrayOf(vboId), 0)
        if (vaoId != 0) GLES30.glDeleteVertexArrays(1, intArrayOf(vaoId), 0)
    }
}

/**
 * Fast growable vertex builder supporting rich procedural materials, pitched roofs,
 * arched station halls, horizontal cylinders (wheels/tanks), and multi-frond palm trees.
 */
class LitMeshBuilder(initialFloats: Int = 96_000) {

    private var data = FloatArray(initialFloats)
    private var size = 0

    private fun ensureCapacity(extraFloats: Int) {
        val needed = size + extraFloats
        if (needed <= data.size) return
        var newCap = data.size * 2
        while (newCap < needed) newCap *= 2
        data = data.copyOf(newCap)
    }

    fun addVertex(
        x: Float, y: Float, z: Float,
        nx: Float, ny: Float, nz: Float,
        r: Float, g: Float, b: Float,
        emissive: Float = 0f,
        roughness: Float = 0.65f,
        matId: Float = ShaderLibrary.MAT_CONCRETE
    ) {
        ensureCapacity(12)
        val i = size
        data[i] = x
        data[i + 1] = y
        data[i + 2] = z
        data[i + 3] = nx
        data[i + 4] = ny
        data[i + 5] = nz
        data[i + 6] = r
        data[i + 7] = g
        data[i + 8] = b
        data[i + 9] = emissive
        data[i + 10] = roughness
        data[i + 11] = matId
        size = i + 12
    }

    fun addTriangle(
        x1: Float, y1: Float, z1: Float,
        x2: Float, y2: Float, z2: Float,
        x3: Float, y3: Float, z3: Float,
        r: Float, g: Float, b: Float,
        emissive: Float = 0f,
        roughness: Float = 0.65f,
        matId: Float = ShaderLibrary.MAT_CONCRETE
    ) {
        val ux = x2 - x1; val uy = y2 - y1; val uz = z2 - z1
        val vx = x3 - x1; val vy = y3 - y1; val vz = z3 - z1
        var nx = uy * vz - uz * vy
        var ny = uz * vx - ux * vz
        var nz = ux * vy - uy * vx
        val len = sqrt(nx * nx + ny * ny + nz * nz)
        if (len > 1e-6f) {
            nx /= len; ny /= len; nz /= len
        } else {
            nx = 0f; ny = 1f; nz = 0f
        }
        addVertex(x1, y1, z1, nx, ny, nz, r, g, b, emissive, roughness, matId)
        addVertex(x2, y2, z2, nx, ny, nz, r, g, b, emissive, roughness, matId)
        addVertex(x3, y3, z3, nx, ny, nz, r, g, b, emissive, roughness, matId)
    }

    fun addQuad(
        x0: Float, y0: Float, z0: Float,
        x1: Float, y1: Float, z1: Float,
        x2: Float, y2: Float, z2: Float,
        x3: Float, y3: Float, z3: Float,
        r: Float, g: Float, b: Float,
        emissive: Float = 0f,
        roughness: Float = 0.65f,
        matId: Float = ShaderLibrary.MAT_CONCRETE
    ) {
        val ux = x1 - x0; val uy = y1 - y0; val uz = z1 - z0
        val vx = x2 - x0; val vy = y2 - y0; val vz = z2 - z0
        var nx = uy * vz - uz * vy
        var ny = uz * vx - ux * vz
        var nz = ux * vy - uy * vx
        val len = sqrt(nx * nx + ny * ny + nz * nz)
        if (len > 1e-6f) {
            nx /= len; ny /= len; nz /= len
        } else {
            nx = 0f; ny = 1f; nz = 0f
        }
        addVertex(x0, y0, z0, nx, ny, nz, r, g, b, emissive, roughness, matId)
        addVertex(x1, y1, z1, nx, ny, nz, r, g, b, emissive, roughness, matId)
        addVertex(x2, y2, z2, nx, ny, nz, r, g, b, emissive, roughness, matId)

        addVertex(x0, y0, z0, nx, ny, nz, r, g, b, emissive, roughness, matId)
        addVertex(x2, y2, z2, nx, ny, nz, r, g, b, emissive, roughness, matId)
        addVertex(x3, y3, z3, nx, ny, nz, r, g, b, emissive, roughness, matId)
    }

    fun addBox(
        cx: Float, cy: Float, cz: Float,
        sx: Float, sy: Float, sz: Float,
        r: Float, g: Float, b: Float,
        emissive: Float = 0f,
        roughness: Float = 0.62f,
        matId: Float = ShaderLibrary.MAT_CONCRETE
    ) {
        val hx = sx * 0.5f; val hy = sy * 0.5f; val hz = sz * 0.5f
        val x0 = cx - hx; val x1 = cx + hx
        val y0 = cy - hy; val y1 = cy + hy
        val z0 = cz - hz; val z1 = cz + hz

        addQuad(x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, r, g, b, emissive, roughness, matId)
        addQuad(x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, r, g, b, emissive, roughness, matId)
        addQuad(x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, r * 0.95f, g * 0.95f, b * 0.95f, emissive, roughness, matId)
        addQuad(x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, r * 0.95f, g * 0.95f, b * 0.95f, emissive, roughness, matId)
        addQuad(x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0, (r * 1.04f).coerceAtMost(1f), (g * 1.04f).coerceAtMost(1f), (b * 1.04f).coerceAtMost(1f), emissive, roughness, matId)
        addQuad(x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, r * 0.76f, g * 0.76f, b * 0.76f, emissive, roughness, matId)
    }

    fun addOrientedBox(
        cx: Float, cy: Float, cz: Float,
        rx: Float, rz: Float,
        fx: Float, fy: Float, fz: Float,
        width: Float, height: Float, length: Float,
        r: Float, g: Float, b: Float,
        emissive: Float = 0f,
        roughness: Float = 0.65f,
        matId: Float = ShaderLibrary.MAT_CONCRETE
    ) {
        val hw = width * 0.5f; val hh = height * 0.5f; val hl = length * 0.5f

        fun px(sw: Float, sl: Float) = cx + rx * (sw * hw) + fx * (sl * hl)
        fun py(sh: Float, sl: Float) = cy + (sh * hh) + fy * (sl * hl)
        fun pz(sw: Float, sl: Float) = cz + rz * (sw * hw) + fz * (sl * hl)

        val x000 = px(-1f, -1f); val y000 = py(-1f, -1f); val z000 = pz(-1f, -1f)
        val x100 = px(1f, -1f);  val y100 = py(-1f, -1f); val z100 = pz(1f, -1f)
        val x101 = px(1f, 1f);   val y101 = py(-1f, 1f);  val z101 = pz(1f, 1f)
        val x001 = px(-1f, 1f);  val y001 = py(-1f, 1f);  val z001 = pz(-1f, 1f)

        val x010 = px(-1f, -1f); val y010 = py(1f, -1f);  val z010 = pz(-1f, -1f)
        val x110 = px(1f, -1f);  val y110 = py(1f, -1f);  val z110 = pz(1f, -1f)
        val x111 = px(1f, 1f);   val y111 = py(1f, 1f);   val z111 = pz(1f, 1f)
        val x011 = px(-1f, 1f);  val y011 = py(1f, 1f);   val z011 = pz(-1f, 1f)

        addQuad(x010, y010, z010, x110, y110, z110, x111, y111, z111, x011, y011, z011, r, g, b, emissive, roughness, matId)
        addQuad(x001, y001, z001, x101, y101, z101, x100, y100, z100, x000, y000, z000, r * 0.78f, g * 0.78f, b * 0.78f, emissive, roughness, matId)
        addQuad(x100, y100, z100, x101, y101, z101, x111, y111, z111, x110, y110, z110, r * 0.95f, g * 0.95f, b * 0.95f, emissive, roughness, matId)
        addQuad(x001, y001, z001, x000, y000, z000, x010, y010, z010, x011, y011, z011, r * 0.95f, g * 0.95f, b * 0.95f, emissive, roughness, matId)
        addQuad(x101, y101, z101, x001, y001, z001, x011, y011, z011, x111, y111, z111, r * 0.97f, g * 0.97f, b * 0.97f, emissive, roughness, matId)
        addQuad(x000, y000, z000, x100, y100, z100, x110, y110, z110, x010, y010, z010, r * 0.97f, g * 0.97f, b * 0.97f, emissive, roughness, matId)
    }

    /**
     * Adds an authentic Indonesian pitched/hipped terracotta roof pyramid on top of a house.
     */
    fun addHippedRoof(
        cx: Float, baseY: Float, cz: Float,
        rx: Float, rz: Float,
        fx: Float, fz: Float,
        width: Float, length: Float, roofHeight: Float,
        r: Float, g: Float, b: Float
    ) {
        val hw = width * 0.5f; val hl = length * 0.5f
        val ridgeHalf = (hl * 0.45f)

        val x00 = cx - rx * hw - fx * hl; val z00 = cz - rz * hw - fz * hl
        val x10 = cx + rx * hw - fx * hl; val z10 = cz + rz * hw - fz * hl
        val x11 = cx + rx * hw + fx * hl; val z11 = cz + rz * hw + fz * hl
        val x01 = cx - rx * hw + fx * hl; val z01 = cz - rz * hw + fz * hl

        val rx0 = cx - fx * ridgeHalf; val rz0 = cz - fz * ridgeHalf
        val rx1 = cx + fx * ridgeHalf; val rz1 = cz + fz * ridgeHalf
        val topY = baseY + roofHeight

        // Left & right roof slopes (verified outward CCW normals pointing UP and OUTWARD!)
        addQuad(x00, baseY, z00, rx0, topY, rz0, rx1, topY, rz1, x01, baseY, z01, r, g, b, roughness = 0.78f)
        addQuad(x11, baseY, z11, rx1, topY, rz1, rx0, topY, rz0, x10, baseY, z10, r * 0.93f, g * 0.93f, b * 0.93f, roughness = 0.78f)
        // Front & back hip triangles (outward CCW normals)
        addTriangle(x01, baseY, z01, rx1, topY, rz1, x11, baseY, z11, r * 0.96f, g * 0.96f, b * 0.96f, roughness = 0.78f)
        addTriangle(x10, baseY, z10, rx0, topY, rz0, x00, baseY, z00, r * 0.96f, g * 0.96f, b * 0.96f, roughness = 0.78f)
    }

    /**
     * Adds a horizontal cylinder along the X axis (ideal for realistic train wheels, axles, and brake reservoirs).
     */
    fun addWheelCylinderX(
        cx: Float, cy: Float, cz: Float,
        radius: Float, widthX: Float, segments: Int,
        r: Float, g: Float, b: Float,
        roughness: Float = 0.30f,
        matId: Float = ShaderLibrary.MAT_METAL
    ) {
        val x0 = cx - widthX * 0.5f
        val x1 = cx + widthX * 0.5f
        val step = (2.0 * PI / segments).toFloat()
        for (i in 0 until segments) {
            val a0 = i * step; val a1 = (i + 1) * step
            val y0 = cy + cos(a0) * radius; val z0 = cz + sin(a0) * radius
            val y1 = cy + cos(a1) * radius; val z1 = cz + sin(a1) * radius
            // Tread
            addQuad(x0, y0, z0, x0, y1, z1, x1, y1, z1, x1, y0, z0, r, g, b, roughness = roughness, matId = matId)
            // Side discs
            addTriangle(x1, cy, cz, x1, y0, z0, x1, y1, z1, r * 0.88f, g * 0.88f, b * 0.88f, roughness = roughness, matId = matId)
            addTriangle(x0, cy, cz, x0, y1, z1, x0, y0, z0, r * 0.88f, g * 0.88f, b * 0.88f, roughness = roughness, matId = matId)
        }
    }

    /**
     * Adds a horizontal cylinder along the Z axis (ideal for round LED headlamps, tail lights & couplers).
     */
    fun addCylinderZ(
        cx: Float, cy: Float, cz: Float,
        radius: Float, depthZ: Float, segments: Int,
        r: Float, g: Float, b: Float,
        emissive: Float = 0f,
        roughness: Float = 0.25f,
        matId: Float = ShaderLibrary.MAT_METAL
    ) {
        val z0 = cz - depthZ * 0.5f
        val z1 = cz + depthZ * 0.5f
        val step = (2.0 * PI / segments).toFloat()
        for (i in 0 until segments) {
            val a0 = i * step; val a1 = (i + 1) * step
            val x0 = cx + cos(a0) * radius; val y0 = cy + sin(a0) * radius
            val x1 = cx + cos(a1) * radius; val y1 = cy + sin(a1) * radius
            // Outer barrel
            addQuad(x0, y0, z0, x0, y0, z1, x1, y1, z1, x1, y1, z0, r * 0.86f, g * 0.86f, b * 0.86f, emissive = emissive, roughness = roughness, matId = matId)
            // Front & back circular caps
            addTriangle(cx, cy, z1, x0, y0, z1, x1, y1, z1, r, g, b, emissive = emissive, roughness = roughness, matId = matId)
            addTriangle(cx, cy, z0, x1, y1, z0, x0, y0, z0, r, g, b, emissive = emissive, roughness = roughness, matId = matId)
        }
    }

    fun addVerticalCylinder(
        cx: Float, bottomY: Float, cz: Float,
        radiusBottom: Float, radiusTop: Float, height: Float,
        segments: Int,
        r: Float, g: Float, b: Float,
        emissive: Float = 0f,
        roughness: Float = 0.72f,
        matId: Float = ShaderLibrary.MAT_CONCRETE
    ) {
        val topY = bottomY + height
        val step = (2.0 * PI / segments).toFloat()
        for (i in 0 until segments) {
            val a0 = i * step
            val a1 = (i + 1) * step
            val c0 = cos(a0); val s0 = sin(a0)
            val c1 = cos(a1); val s1 = sin(a1)

            val bx0 = cx + c0 * radiusBottom; val bz0 = cz + s0 * radiusBottom
            val bx1 = cx + c1 * radiusBottom; val bz1 = cz + s1 * radiusBottom
            val tx0 = cx + c0 * radiusTop;    val tz0 = cz + s0 * radiusTop
            val tx1 = cx + c1 * radiusTop;    val tz1 = cz + s1 * radiusTop

            addQuad(bx0, bottomY, bz0, bx1, bottomY, bz1, tx1, topY, tz1, tx0, topY, tz0, r, g, b, emissive, roughness, matId)
            if (radiusTop > 0.01f) {
                addTriangle(cx, topY, cz, tx0, topY, tz0, tx1, topY, tz1, r * 1.04f, g * 1.04f, b * 1.04f, emissive, roughness, matId)
            }
        }
    }

    /**
     * Adds an iconic Indonesian tropical coconut/royal palm tree with smooth tapered trunk and radial palm fronds.
     */
    fun addPalmTree(cx: Float, baseY: Float, cz: Float, height: Float, leanAngle: Float) {
        addVerticalCylinder(cx, baseY, cz, 0.25f, 0.16f, height * 0.52f, 6, 0.44f, 0.35f, 0.26f, roughness = 0.85f)
        addVerticalCylinder(cx, baseY + height * 0.50f, cz, 0.16f, 0.11f, height * 0.50f, 6, 0.48f, 0.39f, 0.30f, roughness = 0.85f)
        val topX = cx
        val topY = baseY + height
        val topZ = cz
        val frondCount = 7
        for (i in 0 until frondCount) {
            val a = leanAngle + i * (2.0 * PI / frondCount).toFloat()
            val dx = cos(a); val dz = sin(a)
            val px = -dz * 0.44f; val pz = dx * 0.44f
            val midX = topX + dx * 1.50f; val midY = topY + 0.60f; val midZ = topZ + dz * 1.50f
            val tipX = topX + dx * 3.05f; val tipY = topY - 0.65f; val tipZ = topZ + dz * 3.05f
            addTriangle(topX, topY, topZ, midX + px, midY, midZ + pz, tipX, tipY, tipZ, 0.16f, 0.48f, 0.16f, roughness = 0.72f, matId = ShaderLibrary.MAT_FOLIAGE)
            addTriangle(topX, topY, topZ, tipX, tipY, tipZ, midX - px, midY, midZ - pz, 0.14f, 0.42f, 0.14f, roughness = 0.72f, matId = ShaderLibrary.MAT_FOLIAGE)
        }
    }

    fun toFloatArray(): FloatArray = data.copyOf(size)

    fun uploadToGpu(): LitMesh {
        val vertexCount = size / 12
        if (vertexCount == 0) return LitMesh(0, 0, 0)

        val vao = IntArray(1)
        val vbo = IntArray(1)
        GLES30.glGenVertexArrays(1, vao, 0)
        GLES30.glGenBuffers(1, vbo, 0)

        val byteBuf = ByteBuffer.allocateDirect(size * 4).order(ByteOrder.nativeOrder())
        val floatBuf: FloatBuffer = byteBuf.asFloatBuffer()
        floatBuf.put(data, 0, size)
        floatBuf.position(0)

        GLES30.glBindVertexArray(vao[0])
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo[0])
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, size * 4, floatBuf, GLES30.GL_STATIC_DRAW)

        val stride = 12 * 4
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, stride, 3 * 4)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 3, GLES30.GL_FLOAT, false, stride, 6 * 4)
        GLES30.glEnableVertexAttribArray(3)
        GLES30.glVertexAttribPointer(3, 3, GLES30.GL_FLOAT, false, stride, 9 * 4)

        GLES30.glBindVertexArray(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        return LitMesh(vbo[0], vao[0], vertexCount)
    }
}
