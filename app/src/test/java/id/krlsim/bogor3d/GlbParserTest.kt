package id.krlsim.bogor3d

import id.krlsim.bogor3d.gl.GlbParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class GlbParserTest {

    @Test
    fun parsesValidGlbWithNodeTransformMaterialAndGrounding() {
        // Build a minimal valid glTF 2.0 binary (.glb) containing 1 indexed triangle
        // shifted up by y = +2.5 via node translation, with a crimson metallic material.
        val posFloats = floatArrayOf(
            -1.0f, 1.0f, 0.0f,
            1.0f, 1.0f, 0.0f,
            0.0f, 3.0f, 0.0f
        )
        val uvFloats = floatArrayOf(
            0f, 0f,
            1f, 0f,
            0.5f, 1f
        )
        val indices = shortArrayOf(0, 1, 2)

        val posBytes = posFloats.size * 4 // 36
        val uvBytes = uvFloats.size * 4   // 24
        val idxBytes = indices.size * 2   // 6
        val binLen = ((posBytes + uvBytes + idxBytes + 3) / 4) * 4 // 4-byte aligned

        val bin = ByteBuffer.allocate(binLen).order(ByteOrder.LITTLE_ENDIAN)
        posFloats.forEach { bin.putFloat(it) }
        uvFloats.forEach { bin.putFloat(it) }
        indices.forEach { bin.putShort(it) }

        val json = """
            {
              "asset": { "version": "2.0" },
              "scene": 0,
              "scenes": [{ "nodes": [0] }],
              "nodes": [{ "mesh": 0, "translation": [2.0, 2.5, -4.0] }],
              "buffers": [{ "byteLength": $binLen }],
              "bufferViews": [
                { "buffer": 0, "byteOffset": 0, "byteLength": $posBytes },
                { "buffer": 0, "byteOffset": $posBytes, "byteLength": $uvBytes },
                { "buffer": 0, "byteOffset": ${posBytes + uvBytes}, "byteLength": $idxBytes }
              ],
              "accessors": [
                { "bufferView": 0, "componentType": 5126, "count": 3, "type": "VEC3" },
                { "bufferView": 1, "componentType": 5126, "count": 3, "type": "VEC2" },
                { "bufferView": 2, "componentType": 5123, "count": 3, "type": "SCALAR" }
              ],
              "materials": [{
                "pbrMetallicRoughness": {
                  "baseColorFactor": [0.6, 0.1, 0.15, 1.0],
                  "metallicFactor": 0.8,
                  "roughnessFactor": 0.25
                },
                "emissiveFactor": [0.1, 0.0, 0.0],
                "doubleSided": true
              }],
              "meshes": [{
                "primitives": [{
                  "attributes": { "POSITION": 0, "TEXCOORD_0": 1 },
                  "indices": 2,
                  "material": 0,
                  "mode": 4
                }]
              }]
            }
        """.trimIndent()

        val jsonRaw = json.toByteArray(Charsets.UTF_8)
        val jsonPaddedLen = ((jsonRaw.size + 3) / 4) * 4
        val totalLen = 12 + 8 + jsonPaddedLen + 8 + binLen

        val glb = ByteBuffer.allocate(totalLen).order(ByteOrder.LITTLE_ENDIAN)
        glb.putInt(0x46546C67) // "glTF"
        glb.putInt(2)          // version 2
        glb.putInt(totalLen)
        // JSON chunk
        glb.putInt(jsonPaddedLen)
        glb.putInt(0x4E4F534A) // "JSON"
        glb.put(jsonRaw)
        repeat(jsonPaddedLen - jsonRaw.size) { glb.put(' '.code.toByte()) }
        // BIN chunk
        glb.putInt(binLen)
        glb.putInt(0x004E4942) // "BIN\0"
        glb.put(bin.array())

        val parsed = GlbParser.parse(glb.array(), groundToZeroY = true, centerXZ = true)
        assertEquals(1, parsed.primitives.size)
        val prim = parsed.primitives[0]
        assertEquals(3, prim.vertexCount)
        assertEquals(24, prim.vertices.size)

        // Grounded to rail top y = 0.0, height = 2.0
        assertEquals(0.0f, parsed.minY, 0.001f)
        assertEquals(2.0f, parsed.maxY, 0.001f)
        // Centered on X and Z
        assertEquals(-1.0f, parsed.minX, 0.001f)
        assertEquals(1.0f, parsed.maxX, 0.001f)
        assertEquals(0.0f, parsed.minZ, 0.001f)

        // Auto-computed +Z normal
        assertEquals(0.0f, prim.vertices[3], 0.001f)
        assertEquals(0.0f, prim.vertices[4], 0.001f)
        assertEquals(1.0f, prim.vertices[5], 0.001f)

        // Material PBR values
        assertEquals(0.6f, prim.material.baseColor[0], 0.001f)
        assertEquals(0.8f, prim.material.metallicFactor, 0.001f)
        assertEquals(0.25f, prim.material.roughnessFactor, 0.001f)
        assertTrue(prim.material.doubleSided)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidMagicHeader() {
        GlbParser.parse(ByteArray(24) { 0x11 })
    }
}
