package id.krlsim.bogor3d.gl

import android.content.res.AssetManager
import android.graphics.BitmapFactory
import android.opengl.GLES30
import android.opengl.GLUtils
import android.opengl.Matrix
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

/**
 * Clean-room glTF 2.0 Binary (.glb) Parser & OpenGL ES 3.0 PBR-lite Renderer.
 *
 * Allows dropping real-world high-detail Blender / CC0 / Sketchfab `.glb` 3D models
 * into `app/src/main/assets/models/`:
 *   - `<trainId>_lead.glb` (e.g. `jr205_lead.glb`)
 *   - `<trainId>_mid.glb`  (e.g. `jr205_mid.glb`)
 *   - `<trainId>_tail.glb` (e.g. `jr205_tail.glb`)
 *   - or single fallback `<trainId>.glb` (e.g. `jr205.glb`)
 *
 * Supports:
 * - glTF 2.0 binary header, JSON + BIN chunks
 * - Full scene node hierarchy (matrix, translation, quaternion rotation, scale)
 * - TRIANGLES primitives with POSITION, NORMAL (auto-generated if absent), TEXCOORD_0
 * - Indexed (UNSIGNED_BYTE / UNSIGNED_SHORT / UNSIGNED_INT) & non-indexed geometry
 * - PBR Metallic-Roughness materials: baseColorFactor, embedded baseColorTexture (PNG/JPEG),
 *   metallicFactor, roughnessFactor, emissiveFactor, alphaMode (OPAQUE/MASK/BLEND), doubleSided
 * - Automatic rail-top grounding (minY -> 0.0) & center alignment along X/Z!
 */
data class GlbMaterial(
    val baseColor: FloatArray = floatArrayOf(1f, 1f, 1f, 1f),
    val baseColorImageIndex: Int = -1,
    val metallicFactor: Float = 0.2f,
    val roughnessFactor: Float = 0.5f,
    val emissiveFactor: FloatArray = floatArrayOf(0f, 0f, 0f),
    val alphaCutoff: Float = -1f, // < 0 means OPAQUE/no discard
    val isBlend: Boolean = false,
    val doubleSided: Boolean = false
)

data class GlbPrimitive(
    /** Interleaved vertex buffer: px, py, pz, nx, ny, nz, u, v (8 floats / vertex). */
    val vertices: FloatArray,
    val vertexCount: Int,
    val material: GlbMaterial
)

data class ParsedGlbModel(
    val primitives: List<GlbPrimitive>,
    val images: List<ByteArray>,
    val minX: Float,
    val maxX: Float,
    val minY: Float,
    val maxY: Float,
    val minZ: Float,
    val maxZ: Float
)

/**
 * Pure-Kotlin glTF 2.0 Binary (.glb) parser (no Android/GL dependencies, directly unit-testable).
 */
object GlbParser {
    private const val GLB_MAGIC = 0x46546C67 // "glTF"
    private const val CHUNK_JSON = 0x4E4F534A // "JSON"
    private const val CHUNK_BIN = 0x004E4942  // "BIN\0"

    private const val COMP_BYTE = 5120
    private const val COMP_UBYTE = 5121
    private const val COMP_SHORT = 5122
    private const val COMP_USHORT = 5123
    private const val COMP_UINT = 5125
    private const val COMP_FLOAT = 5126

    fun parse(
        bytes: ByteArray,
        groundToZeroY: Boolean = true,
        centerXZ: Boolean = true
    ): ParsedGlbModel {
        require(bytes.size >= 12) { "GLB file too small (${bytes.size} bytes)" }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val magic = buf.int
        val version = buf.int
        val totalLen = buf.int
        require(magic == GLB_MAGIC) { "Invalid GLB magic: 0x${magic.toString(16)}" }
        require(version == 2) { "Unsupported glTF version: $version (expected 2)" }
        require(totalLen <= bytes.size) { "Truncated GLB file: header=$totalLen, actual=${bytes.size}" }

        var jsonText: String? = null
        var binOffset = 0
        var binLength = 0

        while (buf.position() + 8 <= totalLen) {
            val chunkLen = buf.int
            val chunkType = buf.int
            val dataPos = buf.position()
            require(dataPos + chunkLen <= bytes.size) { "Corrupt GLB chunk length: $chunkLen" }
            when (chunkType) {
                CHUNK_JSON -> jsonText = String(bytes, dataPos, chunkLen, Charsets.UTF_8)
                CHUNK_BIN -> {
                    binOffset = dataPos
                    binLength = chunkLen
                }
            }
            buf.position(dataPos + chunkLen)
        }
        val rawJson = requireNotNull(jsonText) { "Missing JSON chunk in GLB" }
        val root = MiniJson(rawJson).parseObject()
        val binBuf = ByteBuffer.wrap(bytes, binOffset, binLength).slice().order(ByteOrder.LITTLE_ENDIAN)

        val bufferViews = root.arr("bufferViews")
        val accessors = root.arr("accessors")
        val imagesArr = root.arr("images")
        val texturesArr = root.arr("textures")
        val materialsArr = root.arr("materials")
        val meshesArr = root.arr("meshes")
        val nodesArr = root.arr("nodes")
        val scenesArr = root.arr("scenes")

        // Extract embedded image byte slices
        val images = imagesArr.mapNotNull { imgAny ->
            val img = imgAny as? Map<*, *> ?: return@mapNotNull null
            val bvIdx = img.intOr("bufferView", -1)
            if (bvIdx < 0 || bvIdx >= bufferViews.size) return@mapNotNull null
            val bv = bufferViews[bvIdx] as Map<*, *>
            val off = bv.intOr("byteOffset", 0)
            val len = bv.intOr("byteLength", 0)
            if (off < 0 || len <= 0 || off + len > binLength) return@mapNotNull null
            bytes.copyOfRange(binOffset + off, binOffset + off + len)
        }
        val imageIndexMap = mutableMapOf<Int, Int>()
        var nextImgOut = 0
        for (i in imagesArr.indices) {
            val img = imagesArr[i] as? Map<*, *> ?: continue
            val bvIdx = img.intOr("bufferView", -1)
            if (bvIdx >= 0 && bvIdx < bufferViews.size) {
                val bv = bufferViews[bvIdx] as Map<*, *>
                val off = bv.intOr("byteOffset", 0)
                val len = bv.intOr("byteLength", 0)
                if (off >= 0 && len > 0 && off + len <= binLength) {
                    imageIndexMap[i] = nextImgOut++
                }
            }
        }

        // Parse materials
        fun parseMaterial(matIdx: Int): GlbMaterial {
            if (matIdx < 0 || matIdx >= materialsArr.size) return GlbMaterial()
            val m = materialsArr[matIdx] as Map<*, *>
            val pbr = m["pbrMetallicRoughness"] as? Map<*, *>
            val bcfList = pbr?.get("baseColorFactor") as? List<*>
            val baseColor = floatArrayOf(
                bcfList.floatAt(0, 1f),
                bcfList.floatAt(1, 1f),
                bcfList.floatAt(2, 1f),
                bcfList.floatAt(3, 1f)
            )
            val texInfo = pbr?.get("baseColorTexture") as? Map<*, *>
            val texIdx = texInfo?.intOr("index", -1) ?: -1
            val rawImgIdx = if (texIdx in texturesArr.indices) {
                (texturesArr[texIdx] as? Map<*, *>)?.intOr("source", -1) ?: -1
            } else -1
            val mappedImgIdx = imageIndexMap[rawImgIdx] ?: -1

            val metallic = pbr?.floatOr("metallicFactor", 1f) ?: 0.2f
            val roughness = pbr?.floatOr("roughnessFactor", 1f) ?: 0.5f
            val emList = m["emissiveFactor"] as? List<*>
            val emissive = floatArrayOf(
                emList.floatAt(0, 0f),
                emList.floatAt(1, 0f),
                emList.floatAt(2, 0f)
            )
            val alphaMode = (m["alphaMode"] as? String) ?: "OPAQUE"
            val alphaCutoff = if (alphaMode == "MASK") m.floatOr("alphaCutoff", 0.5f) else -1f
            val doubleSided = (m["doubleSided"] as? Boolean) ?: false
            return GlbMaterial(
                baseColor = baseColor,
                baseColorImageIndex = mappedImgIdx,
                metallicFactor = metallic,
                roughnessFactor = roughness,
                emissiveFactor = emissive,
                alphaCutoff = alphaCutoff,
                isBlend = alphaMode == "BLEND",
                doubleSided = doubleSided
            )
        }

        fun readFloatAccessor(accIdx: Int, expectedComps: Int): FloatArray? {
            if (accIdx < 0 || accIdx >= accessors.size) return null
            val acc = accessors[accIdx] as Map<*, *>
            val bvIdx = acc.intOr("bufferView", -1)
            if (bvIdx < 0 || bvIdx >= bufferViews.size) return null
            val bv = bufferViews[bvIdx] as Map<*, *>
            val count = acc.intOr("count", 0)
            val compType = acc.intOr("componentType", COMP_FLOAT)
            val accOff = acc.intOr("byteOffset", 0)
            val bvOff = bv.intOr("byteOffset", 0)
            val compSize = when (compType) {
                COMP_FLOAT, COMP_UINT -> 4
                COMP_SHORT, COMP_USHORT -> 2
                COMP_BYTE, COMP_UBYTE -> 1
                else -> 4
            }
            val defaultStride = compSize * expectedComps
            val stride = bv.intOr("byteStride", defaultStride).let { if (it <= 0) defaultStride else it }
            val out = FloatArray(count * expectedComps)
            for (i in 0 until count) {
                val base = bvOff + accOff + i * stride
                for (c in 0 until expectedComps) {
                    val p = base + c * compSize
                    out[i * expectedComps + c] = when (compType) {
                        COMP_FLOAT -> binBuf.getFloat(p)
                        COMP_USHORT -> (binBuf.getShort(p).toInt() and 0xFFFF) / 65535f
                        COMP_UBYTE -> (binBuf.get(p).toInt() and 0xFF) / 255f
                        else -> binBuf.getFloat(p)
                    }
                }
            }
            return out
        }

        fun readIndexAccessor(accIdx: Int): IntArray {
            val acc = accessors[accIdx] as Map<*, *>
            val bvIdx = acc.intOr("bufferView", -1)
            val bv = bufferViews[bvIdx] as Map<*, *>
            val count = acc.intOr("count", 0)
            val compType = acc.intOr("componentType", COMP_USHORT)
            val accOff = acc.intOr("byteOffset", 0)
            val bvOff = bv.intOr("byteOffset", 0)
            val base = bvOff + accOff
            val out = IntArray(count)
            for (i in 0 until count) {
                out[i] = when (compType) {
                    COMP_UBYTE -> binBuf.get(base + i).toInt() and 0xFF
                    COMP_USHORT -> binBuf.getShort(base + i * 2).toInt() and 0xFFFF
                    COMP_UINT -> binBuf.getInt(base + i * 4)
                    else -> binBuf.getShort(base + i * 2).toInt() and 0xFFFF
                }
            }
            return out
        }

        val collected = mutableListOf<GlbPrimitive>()
        var minX = Float.POSITIVE_INFINITY; var maxX = Float.NEGATIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY; var maxY = Float.NEGATIVE_INFINITY
        var minZ = Float.POSITIVE_INFINITY; var maxZ = Float.NEGATIVE_INFINITY

        fun emitMesh(meshIdx: Int, worldMat: FloatArray) {
            if (meshIdx < 0 || meshIdx >= meshesArr.size) return
            val mesh = meshesArr[meshIdx] as Map<*, *>
            val prims = mesh.arr("primitives")
            for (primAny in prims) {
                val prim = primAny as? Map<*, *> ?: continue
                val mode = prim.intOr("mode", 4) // 4 = TRIANGLES
                if (mode != 4) continue
                val attrs = prim["attributes"] as? Map<*, *> ?: continue
                val posIdx = attrs.intOr("POSITION", -1)
                val posArr = readFloatAccessor(posIdx, 3) ?: continue
                val nrmArr = readFloatAccessor(attrs.intOr("NORMAL", -1), 3)
                val uvArr = readFloatAccessor(attrs.intOr("TEXCOORD_0", -1), 2)
                val indicesIdx = prim.intOr("indices", -1)
                val idxArr = if (indicesIdx >= 0) readIndexAccessor(indicesIdx) else IntArray(posArr.size / 3) { it }
                if (idxArr.size < 3) continue

                val triVertCount = (idxArr.size / 3) * 3
                val outVerts = FloatArray(triVertCount * 8)

                for (t in 0 until triVertCount step 3) {
                    val i0 = idxArr[t]; val i1 = idxArr[t + 1]; val i2 = idxArr[t + 2]
                    val p0 = mulPoint(worldMat, posArr, i0 * 3)
                    val p1 = mulPoint(worldMat, posArr, i1 * 3)
                    val p2 = mulPoint(worldMat, posArr, i2 * 3)

                    // Update global bounds
                    for (p in arrayOf(p0, p1, p2)) {
                        if (p[0] < minX) minX = p[0]; if (p[0] > maxX) maxX = p[0]
                        if (p[1] < minY) minY = p[1]; if (p[1] > maxY) maxY = p[1]
                        if (p[2] < minZ) minZ = p[2]; if (p[2] > maxZ) maxZ = p[2]
                    }

                    // Fallback flat face normal if mesh lacks NORMAL attribute
                    val e1x = p1[0] - p0[0]; val e1y = p1[1] - p0[1]; val e1z = p1[2] - p0[2]
                    val e2x = p2[0] - p0[0]; val e2y = p2[1] - p0[1]; val e2z = p2[2] - p0[2]
                    var fnx = e1y * e2z - e1z * e2y
                    var fny = e1z * e2x - e1x * e2z
                    var fnz = e1x * e2y - e1y * e2x
                    val flen = sqrt(fnx * fnx + fny * fny + fnz * fnz).coerceAtLeast(1e-6f)
                    fnx /= flen; fny /= flen; fnz /= flen

                    val ids = intArrayOf(i0, i1, i2)
                    val pts = arrayOf(p0, p1, p2)
                    for (k in 0..2) {
                        val vi = ids[k]
                        val pt = pts[k]
                        val o = (t + k) * 8
                        outVerts[o] = pt[0]
                        outVerts[o + 1] = pt[1]
                        outVerts[o + 2] = pt[2]
                        if (nrmArr != null && vi * 3 + 2 < nrmArr.size) {
                            val nn = mulDir(worldMat, nrmArr, vi * 3)
                            outVerts[o + 3] = nn[0]
                            outVerts[o + 4] = nn[1]
                            outVerts[o + 5] = nn[2]
                        } else {
                            outVerts[o + 3] = fnx
                            outVerts[o + 4] = fny
                            outVerts[o + 5] = fnz
                        }
                        if (uvArr != null && vi * 2 + 1 < uvArr.size) {
                            outVerts[o + 6] = uvArr[vi * 2]
                            outVerts[o + 7] = uvArr[vi * 2 + 1]
                        } else {
                            outVerts[o + 6] = 0f
                            outVerts[o + 7] = 0f
                        }
                    }
                }

                val mat = parseMaterial(prim.intOr("material", -1))
                collected.add(GlbPrimitive(outVerts, triVertCount, mat))
            }
        }

        fun visitNode(nodeIdx: Int, parentMat: FloatArray) {
            if (nodeIdx < 0 || nodeIdx >= nodesArr.size) return
            val node = nodesArr[nodeIdx] as Map<*, *>
            val local = nodeLocalMatrix(node)
            val world = mulMat4(parentMat, local)
            val meshIdx = node.intOr("mesh", -1)
            if (meshIdx >= 0) emitMesh(meshIdx, world)
            val children = node.arr("children")
            for (c in children) {
                val ci = (c as? Number)?.toInt() ?: continue
                visitNode(ci, world)
            }
        }

        val identity = floatArrayOf(
            1f, 0f, 0f, 0f,
            0f, 1f, 0f, 0f,
            0f, 0f, 1f, 0f,
            0f, 0f, 0f, 1f
        )
        val sceneIdx = root.intOr("scene", 0)
        if (scenesArr.isNotEmpty() && sceneIdx in scenesArr.indices) {
            val scene = scenesArr[sceneIdx] as Map<*, *>
            for (n in scene.arr("nodes")) {
                val ni = (n as? Number)?.toInt() ?: continue
                visitNode(ni, identity)
            }
        } else {
            for (i in nodesArr.indices) visitNode(i, identity)
        }

        if (collected.isEmpty()) {
            return ParsedGlbModel(emptyList(), images, 0f, 0f, 0f, 0f, 0f, 0f)
        }

        // Automatically ground wheels to rail top (y = 0) and center X/Z so Blender models sit cleanly!
        val shiftX = if (centerXZ) -(minX + maxX) * 0.5f else 0f
        val shiftY = if (groundToZeroY) -minY else 0f
        val shiftZ = if (centerXZ) -(minZ + maxZ) * 0.5f else 0f
        if (shiftX != 0f || shiftY != 0f || shiftZ != 0f) {
            for (p in collected) {
                var i = 0
                while (i < p.vertices.size) {
                    p.vertices[i] += shiftX
                    p.vertices[i + 1] += shiftY
                    p.vertices[i + 2] += shiftZ
                    i += 8
                }
            }
            minX += shiftX; maxX += shiftX
            minY += shiftY; maxY += shiftY
            minZ += shiftZ; maxZ += shiftZ
        }

        return ParsedGlbModel(collected, images, minX, maxX, minY, maxY, minZ, maxZ)
    }

    private fun nodeLocalMatrix(node: Map<*, *>): FloatArray {
        val mList = node["matrix"] as? List<*>
        if (mList != null && mList.size == 16) {
            return FloatArray(16) { i -> mList.floatAt(i, 0f) }
        }
        val tList = node["translation"] as? List<*>
        val tx = tList.floatAt(0, 0f); val ty = tList.floatAt(1, 0f); val tz = tList.floatAt(2, 0f)
        val rList = node["rotation"] as? List<*>
        val qx = rList.floatAt(0, 0f); val qy = rList.floatAt(1, 0f); val qz = rList.floatAt(2, 0f); val qw = rList.floatAt(3, 1f)
        val sList = node["scale"] as? List<*>
        val sx = sList.floatAt(0, 1f); val sy = sList.floatAt(1, 1f); val sz = sList.floatAt(2, 1f)

        val xx = qx * qx; val yy = qy * qy; val zz = qz * qz
        val xy = qx * qy; val xz = qx * qz; val yz = qy * qz
        val wx = qw * qx; val wy = qw * qy; val wz = qw * qz

        return floatArrayOf(
            (1f - 2f * (yy + zz)) * sx, (2f * (xy + wz)) * sx, (2f * (xz - wy)) * sx, 0f,
            (2f * (xy - wz)) * sy, (1f - 2f * (xx + zz)) * sy, (2f * (yz + wx)) * sy, 0f,
            (2f * (xz + wy)) * sz, (2f * (yz - wx)) * sz, (1f - 2f * (xx + yy)) * sz, 0f,
            tx, ty, tz, 1f
        )
    }

    private fun mulMat4(a: FloatArray, b: FloatArray): FloatArray {
        val out = FloatArray(16)
        for (col in 0..3) {
            for (row in 0..3) {
                out[col * 4 + row] =
                    a[0 * 4 + row] * b[col * 4 + 0] +
                    a[1 * 4 + row] * b[col * 4 + 1] +
                    a[2 * 4 + row] * b[col * 4 + 2] +
                    a[3 * 4 + row] * b[col * 4 + 3]
            }
        }
        return out
    }

    private fun mulPoint(m: FloatArray, arr: FloatArray, off: Int): FloatArray {
        val x = arr[off]; val y = arr[off + 1]; val z = arr[off + 2]
        return floatArrayOf(
            m[0] * x + m[4] * y + m[8] * z + m[12],
            m[1] * x + m[5] * y + m[9] * z + m[13],
            m[2] * x + m[6] * y + m[10] * z + m[14]
        )
    }

    private fun mulDir(m: FloatArray, arr: FloatArray, off: Int): FloatArray {
        val x = arr[off]; val y = arr[off + 1]; val z = arr[off + 2]
        val rx = m[0] * x + m[4] * y + m[8] * z
        val ry = m[1] * x + m[5] * y + m[9] * z
        val rz = m[2] * x + m[6] * y + m[10] * z
        val len = sqrt(rx * rx + ry * ry + rz * rz).coerceAtLeast(1e-6f)
        return floatArrayOf(rx / len, ry / len, rz / len)
    }

    private fun Map<*, *>.arr(key: String): List<*> = (this[key] as? List<*>) ?: emptyList<Any>()
    private fun Map<*, *>.intOr(key: String, def: Int): Int = (this[key] as? Number)?.toInt() ?: def
    private fun Map<*, *>.floatOr(key: String, def: Float): Float = (this[key] as? Number)?.toFloat() ?: def
    private fun List<*>?.floatAt(idx: Int, def: Float): Float =
        if (this != null && idx in indices) (this[idx] as? Number)?.toFloat() ?: def else def
}

/**
 * Tiny pure-Kotlin JSON parser so GlbParser works on both Android & headless JVM unit tests.
 */
private class MiniJson(private val src: String) {
    private var pos = 0

    fun parseObject(): Map<String, Any?> {
        skipWs()
        val res = parseValue()
        return res as? Map<String, Any?> ?: throw IllegalArgumentException("Root JSON must be an object")
    }

    private fun skipWs() {
        while (pos < src.length && src[pos].isWhitespace()) pos++
    }

    private fun parseValue(): Any? {
        skipWs()
        if (pos >= src.length) throw IllegalArgumentException("Unexpected end of JSON")
        return when (src[pos]) {
            '{' -> parseObj()
            '[' -> parseArr()
            '"' -> parseStr()
            't' -> { pos += 4; true }
            'f' -> { pos += 5; false }
            'n' -> { pos += 4; null }
            else -> parseNum()
        }
    }

    private fun parseObj(): Map<String, Any?> {
        pos++ // '{'
        val map = LinkedHashMap<String, Any?>()
        skipWs()
        if (pos < src.length && src[pos] == '}') { pos++; return map }
        while (pos < src.length) {
            skipWs()
            val key = parseStr()
            skipWs()
            if (pos < src.length && src[pos] == ':') pos++
            map[key] = parseValue()
            skipWs()
            if (pos < src.length && src[pos] == ',') { pos++; continue }
            if (pos < src.length && src[pos] == '}') { pos++; break }
        }
        return map
    }

    private fun parseArr(): List<Any?> {
        pos++ // '['
        val list = ArrayList<Any?>()
        skipWs()
        if (pos < src.length && src[pos] == ']') { pos++; return list }
        while (pos < src.length) {
            list.add(parseValue())
            skipWs()
            if (pos < src.length && src[pos] == ',') { pos++; continue }
            if (pos < src.length && src[pos] == ']') { pos++; break }
        }
        return list
    }

    private fun parseStr(): String {
        pos++ // '"'
        val sb = StringBuilder()
        while (pos < src.length) {
            val ch = src[pos++]
            if (ch == '"') break
            if (ch == '\\' && pos < src.length) {
                val esc = src[pos++]
                when (esc) {
                    '"' -> sb.append('"')
                    '\\' -> sb.append('\\')
                    '/' -> sb.append('/')
                    'b' -> sb.append('\b')
                    'f' -> sb.append('\u000C')
                    'n' -> sb.append('\n')
                    'r' -> sb.append('\r')
                    't' -> sb.append('\t')
                    'u' -> {
                        if (pos + 4 <= src.length) {
                            sb.append(src.substring(pos, pos + 4).toInt(16).toChar())
                            pos += 4
                        }
                    }
                    else -> sb.append(esc)
                }
            } else {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun parseNum(): Number {
        val start = pos
        while (pos < src.length && src[pos] in "-+0123456789.eE") pos++
        val token = src.substring(start, pos)
        return if (token.contains('.') || token.contains('e') || token.contains('E')) {
            token.toDouble()
        } else {
            token.toLong()
        }
    }
}

/**
 * OpenGL ES 3.0 GPU representation of a loaded glTF 2.0 `.glb` model.
 */
class GlbGpuModel private constructor(
    private val draws: List<GpuDraw>,
    private val textureIds: IntArray
) {
    private class GpuDraw(
        val vao: Int,
        val vbo: Int,
        val vertexCount: Int,
        val material: GlbMaterial,
        val texId: Int
    )

    fun drawDepth(shaders: ShaderLibrary, mvp: FloatArray) {
        GLES30.glUniformMatrix4fv(shaders.shLightMvp, 1, false, mvp, 0)
        for (d in draws) {
            if (d.material.doubleSided) GLES30.glDisable(GLES30.GL_CULL_FACE)
            else GLES30.glEnable(GLES30.GL_CULL_FACE)
            GLES30.glBindVertexArray(d.vao)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, d.vertexCount)
        }
        GLES30.glBindVertexArray(0)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
    }

    fun drawColor(shaders: ShaderLibrary, modelMat: FloatArray, mvpMat: FloatArray) {
        GLES30.glUniformMatrix4fv(shaders.gModel, 1, false, modelMat, 0)
        GLES30.glUniformMatrix4fv(shaders.gMvp, 1, false, mvpMat, 0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glUniform1i(shaders.gBaseColorTex, 1)

        // Opaque & MASK first, then BLEND translucent glass
        for (passBlend in booleanArrayOf(false, true)) {
            if (passBlend) {
                GLES30.glEnable(GLES30.GL_BLEND)
                GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
            } else {
                GLES30.glDisable(GLES30.GL_BLEND)
            }
            for (d in draws) {
                if (d.material.isBlend != passBlend) continue
                val m = d.material
                if (m.doubleSided) GLES30.glDisable(GLES30.GL_CULL_FACE)
                else GLES30.glEnable(GLES30.GL_CULL_FACE)

                GLES30.glUniform4f(shaders.gBaseColorFactor, m.baseColor[0], m.baseColor[1], m.baseColor[2], m.baseColor[3])
                GLES30.glUniform1f(shaders.gMetallicFactor, m.metallicFactor)
                GLES30.glUniform1f(shaders.gRoughnessFactor, m.roughnessFactor)
                GLES30.glUniform3f(shaders.gEmissiveFactor, m.emissiveFactor[0], m.emissiveFactor[1], m.emissiveFactor[2])
                GLES30.glUniform1f(shaders.gAlphaCutoff, m.alphaCutoff)

                if (d.texId != 0) {
                    GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, d.texId)
                    GLES30.glUniform1f(shaders.gHasBaseColorTex, 1f)
                } else {
                    GLES30.glUniform1f(shaders.gHasBaseColorTex, 0f)
                }

                GLES30.glBindVertexArray(d.vao)
                GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, d.vertexCount)
            }
        }
        GLES30.glBindVertexArray(0)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
    }

    fun delete() {
        for (d in draws) {
            GLES30.glDeleteBuffers(1, intArrayOf(d.vbo), 0)
            GLES30.glDeleteVertexArrays(1, intArrayOf(d.vao), 0)
        }
        if (textureIds.isNotEmpty()) {
            GLES30.glDeleteTextures(textureIds.size, textureIds, 0)
        }
    }

    companion object {
        private const val TAG = "GlbModelLoader"

        fun loadFromAssets(assets: AssetManager, vararg candidates: String): GlbGpuModel? {
            for (path in candidates) {
                val bytes = try {
                    assets.open(path).use { it.readBytes() }
                } catch (_: Exception) {
                    null
                } ?: continue
                return try {
                    val parsed = GlbParser.parse(bytes, groundToZeroY = true, centerXZ = true)
                    if (parsed.primitives.isEmpty()) null
                    else upload(parsed).also {
                        Log.i(TAG, "Loaded .glb model '$path' (${parsed.primitives.size} prims, ${parsed.images.size} textures)")
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to parse .glb '$path': ${e.message}")
                    null
                }
            }
            return null
        }

        fun upload(parsed: ParsedGlbModel): GlbGpuModel {
            val texIds = IntArray(parsed.images.size)
            for (i in parsed.images.indices) {
                val imgBytes = parsed.images[i]
                val bmp = BitmapFactory.decodeByteArray(imgBytes, 0, imgBytes.size) ?: continue
                val t = IntArray(1)
                GLES30.glGenTextures(1, t, 0)
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, t[0])
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_REPEAT)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_REPEAT)
                GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bmp, 0)
                GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
                bmp.recycle()
                texIds[i] = t[0]
            }

            val draws = parsed.primitives.map { prim ->
                val vao = IntArray(1)
                val vbo = IntArray(1)
                GLES30.glGenVertexArrays(1, vao, 0)
                GLES30.glGenBuffers(1, vbo, 0)
                val byteBuf = ByteBuffer.allocateDirect(prim.vertices.size * 4)
                    .order(ByteOrder.nativeOrder())
                    .asFloatBuffer()
                byteBuf.put(prim.vertices).position(0)

                val stride = 8 * 4
                GLES30.glBindVertexArray(vao[0])
                GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo[0])
                GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, prim.vertices.size * 4, byteBuf, GLES30.GL_STATIC_DRAW)
                GLES30.glEnableVertexAttribArray(0)
                GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0)
                GLES30.glEnableVertexAttribArray(1)
                GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, stride, 3 * 4)
                GLES30.glEnableVertexAttribArray(2)
                GLES30.glVertexAttribPointer(2, 2, GLES30.GL_FLOAT, false, stride, 6 * 4)
                GLES30.glBindVertexArray(0)

                val texId = if (prim.material.baseColorImageIndex in texIds.indices) {
                    texIds[prim.material.baseColorImageIndex]
                } else 0
                GpuDraw(vao[0], vbo[0], prim.vertexCount, prim.material, texId)
            }

            return GlbGpuModel(draws, texIds)
        }
    }
}
