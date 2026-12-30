package id.krlsim.bogor3d.gl

import android.opengl.GLES30
import android.util.Log

/**
 * OpenGL ES 3.00 Shader Suite (Graphics Engine v2):
 * 1. ShadowProgram: Fast depth-only sun shadow map pass.
 * 2. WorldLitProgram: Physically-inspired PBR-lite shader with:
 *    - 3x3 PCF soft directional sun shadow mapping
 *    - Procedural multi-material micro-shading (concrete, volcanic gravel ballast,
 *      brushed corrugated KRL stainless steel & rails with Fresnel sky reflections,
 *      tinted reflective glass, lush foliage, tiled platforms, and procedural multi-story
 *      building window facades that glow warmly at dusk/night!)
 *    - Mie forward-scattering atmospheric fog + dynamic night headlight beam
 *    - ACES Filmic tone mapping
 * 3. SignProgram: Crisp mipmapped textured quads (station signs, 'S' boards, cab dials & lamps).
 * 4. SkyProgram: Rayleigh/Mie gradient sky dome + glowing sun corona + lit 3D clouds + night stars.
 * 5. RainProgram: Translucent 3D rain streaks.
 */
class ShaderLibrary {

    val shadowProgram: Int
    val worldProgram: Int
    val signProgram: Int
    val skyProgram: Int
    val rainProgram: Int
    val gltfProgram: Int

    // Shadow pass uniforms
    val shLightMvp: Int

    // WorldLit uniforms
    val wMvp: Int
    val wModel: Int
    val wLightSpaceMat: Int
    val wShadowMap: Int
    val wShadowsEnabled: Int
    val wReflectionsEnabled: Int
    val wNightFactor: Int
    val wSunDir: Int
    val wSunColor: Int
    val wSkyAmbient: Int
    val wGroundAmbient: Int
    val wFogColor: Int
    val wFogDensity: Int
    val wCameraPos: Int
    val wHeadlightPos: Int
    val wHeadlightDir: Int
    val wHeadlightStrength: Int

    // TexturedSign uniforms
    val sMvp: Int
    val sModel: Int
    val sTexture: Int
    val sTint: Int
    val sEmissive: Int
    val sFogColor: Int
    val sFogDensity: Int
    val sCameraPos: Int

    // SkyDome uniforms
    val skyInvViewProj: Int
    val skyZenithColor: Int
    val skyHorizonColor: Int
    val skySunDir: Int
    val skySunColor: Int
    val skyCloudCover: Int
    val skyNightFactor: Int
    val skyTime: Int

    // Rain uniforms
    val rainMvp: Int
    val rainColor: Int

    // glTF 2.0 (.glb) PBR-lite uniforms
    val gMvp: Int
    val gModel: Int
    val gLightSpaceMat: Int
    val gShadowMap: Int
    val gShadowsEnabled: Int
    val gReflectionsEnabled: Int
    val gNightFactor: Int
    val gSunDir: Int
    val gSunColor: Int
    val gSkyAmbient: Int
    val gGroundAmbient: Int
    val gFogColor: Int
    val gFogDensity: Int
    val gCameraPos: Int
    val gBaseColorTex: Int
    val gHasBaseColorTex: Int
    val gBaseColorFactor: Int
    val gMetallicFactor: Int
    val gRoughnessFactor: Int
    val gEmissiveFactor: Int
    val gAlphaCutoff: Int

    init {
        shadowProgram = linkProgram(SHADOW_VERT, SHADOW_FRAG)
        worldProgram = linkProgram(WORLD_VERT, WORLD_FRAG)
        signProgram = linkProgram(SIGN_VERT, SIGN_FRAG)
        skyProgram = linkProgram(SKY_VERT, SKY_FRAG)
        rainProgram = linkProgram(RAIN_VERT, RAIN_FRAG)
        gltfProgram = linkProgram(GLTF_VERT, GLTF_FRAG)

        shLightMvp = GLES30.glGetUniformLocation(shadowProgram, "uLightMvp")

        wMvp = GLES30.glGetUniformLocation(worldProgram, "uMvp")
        wModel = GLES30.glGetUniformLocation(worldProgram, "uModel")
        wLightSpaceMat = GLES30.glGetUniformLocation(worldProgram, "uLightSpaceMat")
        wShadowMap = GLES30.glGetUniformLocation(worldProgram, "uShadowMap")
        wShadowsEnabled = GLES30.glGetUniformLocation(worldProgram, "uShadowsEnabled")
        wReflectionsEnabled = GLES30.glGetUniformLocation(worldProgram, "uReflectionsEnabled")
        wNightFactor = GLES30.glGetUniformLocation(worldProgram, "uNightFactor")
        wSunDir = GLES30.glGetUniformLocation(worldProgram, "uSunDir")
        wSunColor = GLES30.glGetUniformLocation(worldProgram, "uSunColor")
        wSkyAmbient = GLES30.glGetUniformLocation(worldProgram, "uSkyAmbient")
        wGroundAmbient = GLES30.glGetUniformLocation(worldProgram, "uGroundAmbient")
        wFogColor = GLES30.glGetUniformLocation(worldProgram, "uFogColor")
        wFogDensity = GLES30.glGetUniformLocation(worldProgram, "uFogDensity")
        wCameraPos = GLES30.glGetUniformLocation(worldProgram, "uCameraPos")
        wHeadlightPos = GLES30.glGetUniformLocation(worldProgram, "uHeadlightPos")
        wHeadlightDir = GLES30.glGetUniformLocation(worldProgram, "uHeadlightDir")
        wHeadlightStrength = GLES30.glGetUniformLocation(worldProgram, "uHeadlightStrength")

        sMvp = GLES30.glGetUniformLocation(signProgram, "uMvp")
        sModel = GLES30.glGetUniformLocation(signProgram, "uModel")
        sTexture = GLES30.glGetUniformLocation(signProgram, "uTexture")
        sTint = GLES30.glGetUniformLocation(signProgram, "uTint")
        sEmissive = GLES30.glGetUniformLocation(signProgram, "uEmissive")
        sFogColor = GLES30.glGetUniformLocation(signProgram, "uFogColor")
        sFogDensity = GLES30.glGetUniformLocation(signProgram, "uFogDensity")
        sCameraPos = GLES30.glGetUniformLocation(signProgram, "uCameraPos")

        skyInvViewProj = GLES30.glGetUniformLocation(skyProgram, "uInvViewProj")
        skyZenithColor = GLES30.glGetUniformLocation(skyProgram, "uZenithColor")
        skyHorizonColor = GLES30.glGetUniformLocation(skyProgram, "uHorizonColor")
        skySunDir = GLES30.glGetUniformLocation(skyProgram, "uSunDir")
        skySunColor = GLES30.glGetUniformLocation(skyProgram, "uSunColor")
        skyCloudCover = GLES30.glGetUniformLocation(skyProgram, "uCloudCover")
        skyNightFactor = GLES30.glGetUniformLocation(skyProgram, "uNightFactor")
        skyTime = GLES30.glGetUniformLocation(skyProgram, "uTime")

        rainMvp = GLES30.glGetUniformLocation(rainProgram, "uMvp")
        rainColor = GLES30.glGetUniformLocation(rainProgram, "uColor")

        gMvp = GLES30.glGetUniformLocation(gltfProgram, "uMvp")
        gModel = GLES30.glGetUniformLocation(gltfProgram, "uModel")
        gLightSpaceMat = GLES30.glGetUniformLocation(gltfProgram, "uLightSpaceMat")
        gShadowMap = GLES30.glGetUniformLocation(gltfProgram, "uShadowMap")
        gShadowsEnabled = GLES30.glGetUniformLocation(gltfProgram, "uShadowsEnabled")
        gReflectionsEnabled = GLES30.glGetUniformLocation(gltfProgram, "uReflectionsEnabled")
        gNightFactor = GLES30.glGetUniformLocation(gltfProgram, "uNightFactor")
        gSunDir = GLES30.glGetUniformLocation(gltfProgram, "uSunDir")
        gSunColor = GLES30.glGetUniformLocation(gltfProgram, "uSunColor")
        gSkyAmbient = GLES30.glGetUniformLocation(gltfProgram, "uSkyAmbient")
        gGroundAmbient = GLES30.glGetUniformLocation(gltfProgram, "uGroundAmbient")
        gFogColor = GLES30.glGetUniformLocation(gltfProgram, "uFogColor")
        gFogDensity = GLES30.glGetUniformLocation(gltfProgram, "uFogDensity")
        gCameraPos = GLES30.glGetUniformLocation(gltfProgram, "uCameraPos")
        gBaseColorTex = GLES30.glGetUniformLocation(gltfProgram, "uBaseColorTex")
        gHasBaseColorTex = GLES30.glGetUniformLocation(gltfProgram, "uHasBaseColorTex")
        gBaseColorFactor = GLES30.glGetUniformLocation(gltfProgram, "uBaseColorFactor")
        gMetallicFactor = GLES30.glGetUniformLocation(gltfProgram, "uMetallicFactor")
        gRoughnessFactor = GLES30.glGetUniformLocation(gltfProgram, "uRoughnessFactor")
        gEmissiveFactor = GLES30.glGetUniformLocation(gltfProgram, "uEmissiveFactor")
        gAlphaCutoff = GLES30.glGetUniformLocation(gltfProgram, "uAlphaCutoff")
    }

    fun release() {
        GLES30.glDeleteProgram(shadowProgram)
        GLES30.glDeleteProgram(worldProgram)
        GLES30.glDeleteProgram(signProgram)
        GLES30.glDeleteProgram(skyProgram)
        GLES30.glDeleteProgram(rainProgram)
        GLES30.glDeleteProgram(gltfProgram)
    }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, source)
        GLES30.glCompileShader(shader)
        val status = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GLES30.glGetShaderInfoLog(shader)
            Log.e("KrlShaders", "Shader compile error:\n$log")
            GLES30.glDeleteShader(shader)
            throw RuntimeException("OpenGL shader compile failed: $log")
        }
        return shader
    }

    private fun linkProgram(vertSrc: String, fragSrc: String): Int {
        val vs = compileShader(GLES30.GL_VERTEX_SHADER, vertSrc)
        val fs = compileShader(GLES30.GL_FRAGMENT_SHADER, fragSrc)
        val prog = GLES30.glCreateProgram()
        GLES30.glAttachShader(prog, vs)
        GLES30.glAttachShader(prog, fs)
        GLES30.glLinkProgram(prog)
        val status = IntArray(1)
        GLES30.glGetProgramiv(prog, GLES30.GL_LINK_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GLES30.glGetProgramInfoLog(prog)
            Log.e("KrlShaders", "Program link error:\n$log")
            GLES30.glDeleteProgram(prog)
            throw RuntimeException("OpenGL program link failed: $log")
        }
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)
        return prog
    }

    companion object {
        // Material IDs encoded into vertex attribute aMat.z
        const val MAT_CONCRETE = 0f
        const val MAT_BALLAST = 1f
        const val MAT_METAL = 2f
        const val MAT_GLASS = 3f
        const val MAT_FOLIAGE = 4f
        const val MAT_PLATFORM_TILE = 5f
        const val MAT_BUILDING_FACADE = 6f
        const val MAT_STAINLESS_CORRUGATED = 7f

        private const val SHADOW_VERT = """#version 300 es
precision highp float;

layout(location = 0) in vec3 aPos;
uniform mat4 uLightMvp;

void main() {
    gl_Position = uLightMvp * vec4(aPos, 1.0);
}
"""

        private const val SHADOW_FRAG = """#version 300 es
precision mediump float;
void main() {
    // Depth written automatically to shadow FBO depth attachment
}
"""

        private const val WORLD_VERT = """#version 300 es
precision highp float;

layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNormal;
layout(location = 2) in vec3 aColor;
layout(location = 3) in vec3 aMat; // x=emissive, y=roughness, z=materialId

uniform mat4 uMvp;
uniform mat4 uModel;
uniform mat4 uLightSpaceMat;

out vec3 vWorldPos;
out vec3 vLocalPos;
out vec3 vNormal;
out vec3 vColor;
out vec3 vMat;
out vec4 vLightSpacePos;

void main() {
    vec4 wp = uModel * vec4(aPos, 1.0);
    vWorldPos = wp.xyz;
    vLocalPos = aPos;
    vNormal = normalize(mat3(uModel) * aNormal);
    vColor = aColor;
    vMat = aMat;
    vLightSpacePos = uLightSpaceMat * wp;
    gl_Position = uMvp * vec4(aPos, 1.0);
}
"""

        private const val WORLD_FRAG = """#version 300 es
precision highp float;

in vec3 vWorldPos;
in vec3 vLocalPos;
in vec3 vNormal;
in vec3 vColor;
in vec3 vMat;
in vec4 vLightSpacePos;

uniform sampler2D uShadowMap;
uniform float uShadowsEnabled;
uniform float uReflectionsEnabled;
uniform float uNightFactor;
uniform vec3 uSunDir;
uniform vec3 uSunColor;
uniform vec3 uSkyAmbient;
uniform vec3 uGroundAmbient;
uniform vec3 uFogColor;
uniform float uFogDensity;
uniform vec3 uCameraPos;
uniform vec3 uHeadlightPos;
uniform vec3 uHeadlightDir;
uniform float uHeadlightStrength;

out vec4 fragColor;

float hash21(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float valueNoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(
        mix(hash21(i), hash21(i + vec2(1.0, 0.0)), f.x),
        mix(hash21(i + vec2(0.0, 1.0)), hash21(i + vec2(1.0, 1.0)), f.x),
        f.y
    );
}

float fbm2(vec2 p) {
    float v = 0.0;
    float a = 0.52;
    mat2 rot = mat2(0.80, -0.60, 0.60, 0.80);
    for (int i = 0; i < 3; i++) {
        v += a * valueNoise(p);
        p = rot * p * 2.07 + vec2(13.7, 29.3);
        a *= 0.48;
    }
    return v;
}

float distributionGGX(float nDotH, float roughness) {
    float a = roughness * roughness;
    float a2 = a * a;
    float denom = nDotH * nDotH * (a2 - 1.0) + 1.0;
    return a2 / max(3.14159265 * denom * denom, 0.0001);
}

float geometrySmith(float nDotV, float nDotL, float roughness) {
    float r = roughness + 1.0;
    float k = (r * r) / 8.0;
    float gv = nDotV / max(nDotV * (1.0 - k) + k, 0.0001);
    float gl = nDotL / max(nDotL * (1.0 - k) + k, 0.0001);
    return gv * gl;
}

vec3 fresnelSchlick(float cosTheta, vec3 F0) {
    return F0 + (1.0 - F0) * pow(clamp(1.0 - cosTheta, 0.0, 1.0), 5.0);
}

float computePcfShadow(vec4 lightSpacePos, vec3 N, vec3 L) {
    if (uShadowsEnabled < 0.5) return 0.0;
    vec3 proj = lightSpacePos.xyz / lightSpacePos.w;
    proj = proj * 0.5 + 0.5;
    if (proj.z > 0.999 || proj.x < 0.01 || proj.x > 0.99 || proj.y < 0.01 || proj.y > 0.99) {
        return 0.0;
    }
    // Fade shadow gently near frustum edges to avoid hard border clipping
    vec2 edge = min(proj.xy, 1.0 - proj.xy);
    float edgeFade = smoothstep(0.01, 0.08, min(edge.x, edge.y));

    float bias = max(0.0020 * (1.0 - max(dot(N, L), 0.0)), 0.00048);
    vec2 texelSize = 1.0 / vec2(textureSize(uShadowMap, 0));
    float shadow = 0.0;
    for (int x = -1; x <= 1; x++) {
        for (int y = -1; y <= 1; y++) {
            float closestDepth = texture(uShadowMap, proj.xy + vec2(float(x), float(y)) * texelSize * 1.15).r;
            shadow += (proj.z - bias > closestDepth) ? 1.0 : 0.0;
        }
    }
    return (shadow / 9.0) * edgeFade;
}

vec3 acesToneMap(vec3 x) {
    const float a = 2.51;
    const float b = 0.03;
    const float c = 2.43;
    const float d = 0.59;
    const float e = 0.14;
    return clamp((x * (a * x + b)) / (x * (c * x + d) + e), 0.0, 1.0);
}

void main() {
    vec3 N = normalize(vNormal);
    vec3 L = normalize(uSunDir);
    vec3 V = normalize(uCameraPos - vWorldPos);
    float dist = length(uCameraPos - vWorldPos);

    float emissive = vMat.x;
    float roughness = clamp(vMat.y, 0.05, 1.0);
    int matId = int(vMat.z + 0.5);

    // Subtle filmic desaturation on non-emissive surfaces so colors read natural, not toy-like
    float luma = dot(vColor, vec3(0.299, 0.587, 0.114));
    vec3 baseColor = mix(vec3(luma), vColor, mix(0.84, 1.0, clamp(emissive, 0.0, 1.0)));
    float metallic = 0.0;
    float detailFade = smoothstep(130.0, 8.0, dist);
    float nearFade = smoothstep(55.0, 3.0, dist);
    float cavityAo = 1.0;

    // Procedural per-material micro-textures, weathering & bump normals (zero extra texture binds)
    if (matId == 1) {
        // Compacted volcanic Indonesian crushed-stone andesite ballast with iron-oxide dust
        vec2 bp = vWorldPos.xz;
        float gFine = valueNoise(bp * 28.0);
        float gMid = valueNoise(bp * 12.5 + vec2(17.3, 9.1));
        float gCoarse = fbm2(bp * 2.3 + vec2(4.2, 7.8));
        float pebble = smoothstep(0.14, 0.88, gFine * 0.60 + gMid * 0.40);
        float rustPatch = smoothstep(0.45, 0.80, fbm2(bp * 0.42 + vec2(11.1, 3.7)));
        float oilDark = smoothstep(0.56, 0.90, valueNoise(bp * 0.25 + vec2(2.4, 19.6)));

        vec3 warmRust = vec3(0.30, 0.22, 0.17);
        float stoneVar = (pebble - 0.5) * 0.16 * detailFade + (gCoarse - 0.5) * 0.10;
        baseColor = clamp(baseColor * mix(0.84, 1.11, pebble) + vec3(stoneVar), 0.08, 0.86);
        baseColor = mix(baseColor, warmRust, rustPatch * 0.28);
        baseColor *= mix(1.0, 0.79, oilDark * 0.48);
        roughness = clamp(mix(0.95, 0.80, oilDark * 0.42), 0.74, 0.98);
        cavityAo = mix(1.0, mix(0.82, 1.03, pebble), detailFade);

        // Analytical gravel bump normal for raking sunlight relief
        float bx = (valueNoise(bp * 22.0 + vec2(0.18, 0.0)) - valueNoise(bp * 22.0 - vec2(0.18, 0.0))) * 0.36 * nearFade;
        float bz = (valueNoise(bp * 22.0 + vec2(0.0, 0.18)) - valueNoise(bp * 22.0 - vec2(0.0, 0.18))) * 0.36 * nearFade;
        N = normalize(N + vec3(bx, 0.0, bz));
    } else if (matId == 2) {
        // Anisotropic brushed steel & weathered rail/gantry iron
        metallic = 0.86;
        vec2 mp = vWorldPos.xz + vec2(vWorldPos.y * 0.7, -vWorldPos.y * 0.4);
        float brush = (valueNoise(vec2(mp.x * 22.0, mp.y * 3.0)) - 0.5) * 0.08 * detailFade;
        float patina = smoothstep(0.44, 0.84, fbm2(mp * 0.85 + vec2(5.1, 13.4)));
        vec3 rustTint = vec3(0.32, 0.21, 0.14);
        baseColor = clamp(baseColor + vec3(brush), 0.04, 1.0);
        // Keep bright rail tops clean; lightly weather darker painted/structural steel
        float isDarkMetal = 1.0 - smoothstep(0.55, 0.82, luma);
        baseColor = mix(baseColor, rustTint, patina * 0.18 * isDarkMetal);
        roughness = clamp(mix(roughness * 0.82, 0.58, patina * 0.42 * isDarkMetal), 0.14, 0.72);
    } else if (matId == 3) {
        // Crisp tinted reflective architectural & KRL glass
        metallic = 0.28;
        roughness = 0.045;
        float tintShift = valueNoise(vWorldPos.xy * 0.6 + vWorldPos.z * 0.6) * 0.04;
        baseColor = clamp(baseColor * vec3(0.90, 0.96, 1.02) + vec3(tintShift), 0.02, 0.95);
    } else if (matId == 4) {
        // Organic tropical grass, soil variation & layered foliage (no blocky squares!)
        vec2 gp = vWorldPos.xz + vec2(vWorldPos.y * 0.35, -vWorldPos.y * 0.25);
        float macro = fbm2(gp * 0.18 + vec2(3.1, 8.7));
        float mid = fbm2(gp * 1.35 + vec2(12.4, 5.2));
        float blades = valueNoise(gp * 16.0);
        vec3 dryEarth = baseColor * vec3(1.12, 0.88, 0.56);
        vec3 deepGreen = baseColor * vec3(0.68, 0.86, 0.64);
        baseColor = mix(deepGreen, dryEarth, smoothstep(0.52, 0.86, macro) * 0.42);
        baseColor *= mix(0.80, 1.16, mid) * mix(0.92, 1.08, blades * detailFade + (1.0 - detailFade) * 0.5);
        roughness = clamp(mix(0.76, 0.92, macro), 0.68, 0.96);
        // Soft sunlit leaf subsurface scattering translucency
        float sss = pow(max(dot(-V, L), 0.0), 3.0) * 0.14 * max(N.y + 0.3, 0.0);
        baseColor += vec3(0.08, 0.12, 0.02) * (max(dot(N, L), 0.0) * 0.35 + sss);
        float bx = (valueNoise(gp * 10.0 + vec2(0.15, 0.0)) - valueNoise(gp * 10.0 - vec2(0.15, 0.0))) * 0.20 * nearFade;
        float bz = (valueNoise(gp * 10.0 + vec2(0.0, 0.15)) - valueNoise(gp * 10.0 - vec2(0.0, 0.15))) * 0.20 * nearFade;
        N = normalize(N + vec3(bx, 0.0, bz));
    } else if (matId == 5) {
        // Station platform terrazzo / granite tiles with subtle chamfered grout & speckle
        vec2 tCoord = vWorldPos.xz * 1.10;
        vec2 tId = floor(tCoord);
        vec2 tUv = fract(tCoord);
        float edgeDist = min(min(tUv.x, 1.0 - tUv.x), min(tUv.y, 1.0 - tUv.y));
        float seamMask = smoothstep(0.015, 0.042, edgeDist);
        float tileTone = (hash21(tId) - 0.5) * 0.055 * detailFade;
        float speckle = (valueNoise(vWorldPos.xz * 26.0) - 0.5) * 0.045 * nearFade;
        float footGrime = fbm2(vWorldPos.xz * 0.28 + vec2(6.3, 2.9));
        baseColor = baseColor * mix(0.84, 1.0, mix(1.0, seamMask, detailFade * 0.85)) + vec3(tileTone + speckle);
        baseColor *= mix(0.90, 1.04, footGrime);
        roughness = clamp(mix(0.82, mix(0.42, 0.62, footGrime), mix(1.0, seamMask, detailFade)), 0.34, 0.90);
        cavityAo = mix(1.0, mix(0.90, 1.0, seamMask), detailFade);
    } else if (matId == 6) {
        // Multi-story Jakarta building facades: anti-aliased recessed windows, mullions, cornices & rain streaks
        if (abs(N.y) < 0.45) {
            float horizCoord = (abs(N.x) > abs(N.z)) ? vWorldPos.z : vWorldPos.x;
            vec2 winCell = vec2(horizCoord * 0.34, vWorldPos.y * 0.30);
            vec2 f = fract(winCell);
            vec2 cid = floor(winCell);

            float wx = smoothstep(0.15, 0.19, f.x) * (1.0 - smoothstep(0.81, 0.85, f.x));
            float wy = smoothstep(0.22, 0.26, f.y) * (1.0 - smoothstep(0.78, 0.82, f.y));
            float isWin = wx * wy * step(1.5, vWorldPos.y);

            // Concrete floor slab cornice lines and subtle tropical rain streaks
            float cornice = 1.0 - smoothstep(0.0, 0.075, abs(f.y - 0.04));
            float rainStreak = fbm2(vec2(horizCoord * 1.45, vWorldPos.y * 0.18 + 3.2));
            float stucco = (fbm2(winCell * 2.2) - 0.5) * 0.07 * detailFade;
            vec3 wallCol = clamp(baseColor * mix(0.90, 1.04, rainStreak) + vec3(stucco), 0.04, 0.95);
            wallCol *= mix(1.0, 0.84, cornice * 0.58 * detailFade);

            if (isWin > 0.05) {
                float litRand = hash21(cid + floor(vWorldPos.xz * 0.08));
                float isWarmLit = step(0.45, litRand) * uNightFactor;
                float hueShift = hash21(cid * 1.7 + 9.3);
                float curtain = smoothstep(0.35, 0.65, hash21(cid + vec2(3.0, 7.0)));
                vec3 dayGlass = mix(vec3(0.09, 0.14, 0.20), vec3(0.20, 0.27, 0.34), clamp(f.y * 0.9 + curtain * 0.25, 0.0, 1.0));
                vec3 nightGlass = mix(vec3(1.00, 0.82, 0.48), vec3(0.82, 0.92, 1.00), step(0.72, hueShift));
                vec3 paneCol = mix(dayGlass, nightGlass, isWarmLit);

                // Recessed frame border & center aluminum mullion
                float mullionV = 1.0 - smoothstep(0.015, 0.042, abs(f.x - 0.5));
                float mullionH = 1.0 - smoothstep(0.015, 0.042, abs(f.y - 0.52));
                float frameMask = clamp(max(mullionV, mullionH) * detailFade, 0.0, 1.0);
                paneCol = mix(paneCol, vec3(0.11, 0.12, 0.14), frameMask * (1.0 - isWarmLit * 0.65));

                // Top window recess shadow
                float topRecess = smoothstep(0.64, 0.82, f.y) * (1.0 - isWarmLit);
                paneCol *= mix(1.0, 0.58, topRecess * 0.7);

                baseColor = mix(wallCol, paneCol, isWin);
                roughness = mix(0.84, mix(0.09, 0.55, isWarmLit), isWin);
                metallic = mix(0.0, mix(0.45, 0.0, isWarmLit), isWin);
                emissive = max(emissive, isWarmLit * isWin * 0.86);
            } else {
                baseColor = wallCol;
                roughness = clamp(0.86 - cornice * 0.08, 0.70, 0.94);
            }
        } else {
            float roofGrain = (fbm2(vWorldPos.xz * 0.65) - 0.5) * 0.09;
            baseColor = clamp(baseColor + vec3(roofGrain), 0.04, 0.92);
        }
    } else if (matId == 7) {
        // Iconic JR East 205 brushed corrugated stainless steel carbody
        metallic = 0.84;
        roughness = 0.22;
        float horizGrain = (valueNoise(vec2(vLocalPos.z * 3.8, vLocalPos.y * 46.0)) - 0.5) * 0.06 * detailFade;
        float ribWave = sin(vLocalPos.y * 62.0);
        float ribAo = ribWave * 0.038 * detailFade;
        // Subtle rain grime near lower skirt / under-window crease
        float lowerGrime = smoothstep(1.45, 0.72, vLocalPos.y) * fbm2(vec2(vLocalPos.z * 0.8, vLocalPos.y * 2.5));
        baseColor = clamp(baseColor + vec3(horizGrain + ribAo), 0.06, 0.98);
        baseColor = mix(baseColor, baseColor * vec3(0.78, 0.74, 0.70), lowerGrime * 0.22);
        roughness = clamp(0.22 + lowerGrime * 0.16, 0.16, 0.42);
        // Analytical corrugation normal slope so sunlight sweeps physically across horizontal ribs
        if (abs(N.x) > 0.45) {
            float ribSlope = cos(vLocalPos.y * 62.0) * 0.14 * detailFade;
            N = normalize(N + vec3(0.0, ribSlope, 0.0));
        }
    } else {
        // General concrete, colonial stucco walls, viaduct piers, asphalt & terracotta clay roofs
        bool isTerracotta = (baseColor.r > baseColor.b * 1.38 && baseColor.r > baseColor.g * 1.12 && N.y > 0.20);
        bool isAsphalt = (max(baseColor.r, max(baseColor.g, baseColor.b)) < 0.34 && N.y > 0.72);
        if (isTerracotta) {
            // Corrugated Indonesian clay roof tiles (genteng) with moss & tropical soot weathering
            float u = (abs(N.x) > abs(N.z)) ? vWorldPos.z : vWorldPos.x;
            float v = (abs(N.x) > abs(N.z)) ? vWorldPos.x : vWorldPos.z;
            float ridge = sin(u * 14.0);
            float tileRow = smoothstep(0.08, 0.22, fract(v * 2.1));
            float moss = smoothstep(0.48, 0.82, fbm2(vWorldPos.xz * 0.52 + vec2(8.3, 4.1)));
            baseColor *= mix(0.80, 1.12, (ridge * 0.5 + 0.5) * detailFade + (1.0 - detailFade) * 0.5);
            baseColor *= mix(0.78, 1.0, mix(1.0, tileRow, detailFade));
            baseColor = mix(baseColor, vec3(0.20, 0.17, 0.13), moss * 0.32);
            roughness = clamp(mix(0.76, 0.94, moss), 0.70, 0.96);
            cavityAo = mix(1.0, mix(0.82, 1.0, tileRow * (0.72 + 0.28 * (ridge * 0.5 + 0.5))), detailFade);
            float bRidge = cos(u * 14.0) * 0.18 * nearFade;
            N = normalize(N + ((abs(N.x) > abs(N.z)) ? vec3(0.0, 0.0, bRidge) : vec3(bRidge, 0.0, 0.0)));
        } else if (isAsphalt) {
            // Weathered Jakarta asphalt with fine mineral aggregate & tire-path sheen
            float agg = (valueNoise(vWorldPos.xz * 22.0) - 0.5) * 0.10 * detailFade;
            float patchNoise = fbm2(vWorldPos.xz * 0.32 + vec2(5.7, 1.9));
            baseColor = clamp(baseColor * mix(0.86, 1.12, patchNoise) + vec3(agg), 0.04, 0.46);
            roughness = clamp(mix(0.62, 0.92, patchNoise), 0.54, 0.95);
        } else {
            // Concrete / viaduct / heritage plaster with subtle fBm stucco grain & soft rain streaks
            float stucco = (fbm2(vec2(vWorldPos.x * 0.75 + vWorldPos.z * 0.75, vWorldPos.y * 0.85)) - 0.5) * 0.075 * detailFade;
            float finePore = (valueNoise(vWorldPos.xz * 7.5 + vWorldPos.y * 4.8) - 0.5) * 0.038 * nearFade;
            baseColor = clamp(baseColor + vec3(stucco + finePore), 0.04, 0.96);
            if (abs(N.y) < 0.45) {
                float horiz = (abs(N.x) > abs(N.z)) ? vWorldPos.z : vWorldPos.x;
                float streak = fbm2(vec2(horiz * 0.65, vWorldPos.y * 0.16));
                float groundSplash = smoothstep(1.15, 0.0, vWorldPos.y);
                baseColor *= mix(0.92, 1.04, streak);
                baseColor *= mix(1.0, 0.84, groundSplash * 0.38);
            }
            roughness = clamp(max(roughness, 0.72) + stucco * 0.25, 0.45, 0.96);
        }
    }

    // Underside & overhang ambient occlusion grounding (gentle so canopy undersides remain readable)
    float underAo = mix(1.0, 0.82, smoothstep(0.05, -0.55, N.y));
    float totalAo = cavityAo * underAo;

    // Real-time PCF 3x3 soft directional shadow
    float shadow = computePcfShadow(vLightSpacePos, N, L);

    // Split-tone hemisphere sky-ground ambient with lifted tropical sky bounce in shadows
    float hemi = N.y * 0.5 + 0.5;
    vec3 ambient = mix(uGroundAmbient, uSkyAmbient, hemi) * totalAo * (1.0 - shadow * 0.20);

    // Sun diffuse light attenuated by shadow (lower wrapDiff for crisper, non-flat shading)
    float nDotL = max(dot(N, L), 0.0);
    float nDotV = max(dot(N, V), 0.001);
    float wrapDiff = max((dot(N, L) + 0.15) / 1.15, 0.0) * 0.10;
    vec3 kD = vec3(mix(1.0, 0.28, metallic));
    vec3 diffuse = uSunColor * (nDotL * 1.02 + wrapDiff) * (1.0 - shadow * 0.78) * kD;

    // Cook-Torrance GGX microfacet specular
    vec3 H = normalize(L + V);
    float nDotH = max(dot(N, H), 0.0);
    float hDotV = max(dot(H, V), 0.0);
    vec3 F0 = mix(vec3(0.04), baseColor, metallic);
    vec3 F = fresnelSchlick(hDotV, F0);
    float D = distributionGGX(nDotH, roughness);
    float G = geometrySmith(nDotV, max(nDotL, 0.001), roughness);
    vec3 specular = (D * G * F) / max(4.0 * nDotV * max(nDotL, 0.001), 0.001);
    specular *= uSunColor * nDotL * (1.0 - shadow * 0.88) * 1.15;

    // Fresnel environment sky-horizon-ground reflection on metallic steel, rails, KRL body & glass
    vec3 envReflect = vec3(0.0);
    if (uReflectionsEnabled > 0.5 && (metallic > 0.18 || roughness < 0.32)) {
        vec3 Fenv = fresnelSchlick(nDotV, F0);
        vec3 R = reflect(-V, N);
        vec3 horizonBand = mix(uFogColor, uSkyAmbient * 1.25, 0.38);
        vec3 skyBand = mix(horizonBand, uSkyAmbient * 1.65, clamp(pow(max(R.y, 0.0), 0.65), 0.0, 1.0));
        vec3 reflCol = mix(uGroundAmbient * 0.95, skyBand, smoothstep(-0.18, 0.22, R.y));
        float roughFade = (1.0 - roughness * 0.82);
        envReflect = reflCol * Fenv * roughFade * mix(0.55, 1.15, metallic) * (1.0 - shadow * 0.25);
    }

    // Dynamic Train Headlight Spotlight Beam (strong at dusk/night/rain)
    vec3 headlightContrib = vec3(0.0);
    if (uHeadlightStrength > 0.01) {
        vec3 toFrag = vWorldPos - uHeadlightPos;
        float hlDist = length(toFrag);
        if (hlDist > 0.5 && hlDist < 195.0) {
            vec3 hlDir = toFrag / hlDist;
            float cone = smoothstep(0.89, 0.985, dot(hlDir, normalize(uHeadlightDir)));
            float atten = 1.0 / (1.0 + 0.00095 * hlDist * hlDist);
            float facing = max(dot(N, -hlDir), 0.18);
            headlightContrib = vec3(1.0, 0.93, 0.76) * cone * atten * facing * uHeadlightStrength * 2.8;
        }
    }

    vec3 lit = baseColor * (ambient + diffuse + headlightContrib) + specular + envReflect;
    vec3 color = mix(lit, baseColor * 1.28, clamp(emissive, 0.0, 1.0));

    // Atmospheric fog with subtle warm Mie sun in-scattering toward the sun
    float fogFactor = 1.0 - exp(-pow(dist * uFogDensity, 1.48));
    fogFactor = clamp(fogFactor * mix(1.0, 0.36, emissive), 0.0, 1.0);
    float sunAlign = max(dot(-V, L), 0.0);
    vec3 scatterFog = mix(uFogColor, uSunColor * 0.88 + uFogColor * 0.28, pow(sunAlign, 5.0) * 0.38 * (1.0 - uNightFactor));
    vec3 finalRgb = mix(color, scatterFog, fogFactor);

    // ACES Filmic Tone Mapping with gentle grounding contrast
    finalRgb = acesToneMap(finalRgb * 1.06);
    fragColor = vec4(finalRgb, 1.0);
}
"""

        private const val SIGN_VERT = """#version 300 es
precision highp float;

layout(location = 0) in vec3 aPos;
layout(location = 1) in vec2 aUv;

uniform mat4 uMvp;
uniform mat4 uModel;

out vec2 vUv;
out vec3 vWorldPos;

void main() {
    vUv = aUv;
    vWorldPos = (uModel * vec4(aPos, 1.0)).xyz;
    gl_Position = uMvp * vec4(aPos, 1.0);
}
"""

        private const val SIGN_FRAG = """#version 300 es
precision highp float;

in vec2 vUv;
in vec3 vWorldPos;

uniform sampler2D uTexture;
uniform vec4 uTint;
uniform float uEmissive;
uniform vec3 uFogColor;
uniform float uFogDensity;
uniform vec3 uCameraPos;

out vec4 fragColor;

void main() {
    vec4 tex = texture(uTexture, vUv) * uTint;
    if (tex.a < 0.05) discard;
    float dist = length(uCameraPos - vWorldPos);
    float fogFactor = 1.0 - exp(-pow(dist * uFogDensity, 1.55));
    fogFactor = clamp(fogFactor * mix(1.0, 0.22, uEmissive), 0.0, 1.0);
    vec3 rgb = mix(tex.rgb, uFogColor, fogFactor);
    fragColor = vec4(rgb, tex.a);
}
"""

        private const val SKY_VERT = """#version 300 es
precision highp float;

layout(location = 0) in vec2 aNdc;
out vec2 vNdc;

void main() {
    vNdc = aNdc;
    gl_Position = vec4(aNdc, 0.9999, 1.0);
}
"""

        private const val SKY_FRAG = """#version 300 es
precision highp float;

in vec2 vNdc;

uniform mat4 uInvViewProj;
uniform vec3 uZenithColor;
uniform vec3 uHorizonColor;
uniform vec3 uSunDir;
uniform vec3 uSunColor;
uniform float uCloudCover;
uniform float uNightFactor;
uniform float uTime;

out vec4 fragColor;

float hash(vec2 p) {
    return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453123);
}

float noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = hash(i);
    float b = hash(i + vec2(1.0, 0.0));
    float c = hash(i + vec2(0.0, 1.0));
    float d = hash(i + vec2(1.0, 1.0));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

float fbm(vec2 p) {
    float v = 0.0;
    float a = 0.52;
    for (int i = 0; i < 4; i++) {
        v += a * noise(p);
        p = p * 2.03 + vec2(17.1, 31.7);
        a *= 0.48;
    }
    return v;
}

void main() {
    vec4 farPt = uInvViewProj * vec4(vNdc, 1.0, 1.0);
    vec4 nearPt = uInvViewProj * vec4(vNdc, -1.0, 1.0);
    vec3 rayDir = normalize(farPt.xyz / farPt.w - nearPt.xyz / nearPt.w);

    float elev = clamp(rayDir.y, 0.0, 1.0);
    vec3 sky = mix(uHorizonColor, uZenithColor, pow(elev, 0.48));

    // Warm horizon Mie band
    float horizonBand = exp(-abs(rayDir.y) * 9.5);
    sky = mix(sky, uHorizonColor * 1.15, horizonBand * 0.35);

    // Sun glow + crisp solar corona
    vec3 sunD = normalize(uSunDir);
    float sunDot = max(dot(rayDir, sunD), 0.0);
    float sunWide = pow(sunDot, 5.0) * 0.28 * (1.0 - uCloudCover * 0.6) * (1.0 - uNightFactor);
    float sunHalo = pow(sunDot, 36.0) * 0.65 * (1.0 - uCloudCover * 0.72) * (1.0 - uNightFactor);
    float sunDisc = smoothstep(0.9985, 0.9995, sunDot) * 1.8 * (1.0 - uCloudCover * 0.85) * (1.0 - uNightFactor);
    sky += uSunColor * (sunWide + sunHalo + sunDisc);

    // Crisp twinkling night stars above horizon
    if (uNightFactor > 0.15 && rayDir.y > 0.08) {
        vec2 starCell = floor((rayDir.xz / (rayDir.y + 0.35)) * 115.0);
        float sVal = hash(starCell);
        if (sVal > 0.993) {
            float twinkle = 0.65 + 0.35 * sin(uTime * 3.0 + sVal * 200.0);
            sky += vec3(0.85, 0.92, 1.0) * twinkle * uNightFactor * smoothstep(0.08, 0.32, rayDir.y) * (1.0 - uCloudCover * 0.8);
        }
    }

    // Layered volumetric-look tropical cumulus clouds with sunlit rims & shaded bases
    if (rayDir.y > 0.025) {
        vec2 cloudUv = rayDir.xz / (rayDir.y + 0.14) * 0.42 + vec2(uTime * 0.006, uTime * 0.0025);
        float c1 = fbm(cloudUv * 2.1);
        float c2 = fbm(cloudUv * 2.1 + sunD.xz * 0.12);
        float thresh = 0.56 - uCloudCover * 0.26;
        float cloudMask = smoothstep(thresh, thresh + 0.24, c1) * smoothstep(0.025, 0.22, rayDir.y);
        float litEdge = clamp((c1 - c2) * 3.2 + 0.55, 0.0, 1.0);
        vec3 shadowCloud = mix(uHorizonColor * 0.68, uZenithColor * 0.85, 0.35);
        vec3 brightCloud = mix(uHorizonColor * 1.18, uSunColor * 1.05 + vec3(0.18), 0.55);
        vec3 cloudCol = mix(shadowCloud, brightCloud, litEdge * (1.0 - uNightFactor * 0.72));
        sky = mix(sky, cloudCol, cloudMask * (0.45 + uCloudCover * 0.42));
    }

    fragColor = vec4(clamp(sky, 0.0, 1.0), 1.0);
}
"""

        private const val RAIN_VERT = """#version 300 es
precision highp float;

layout(location = 0) in vec3 aPos;
uniform mat4 uMvp;

void main() {
    gl_Position = uMvp * vec4(aPos, 1.0);
}
"""

        private const val RAIN_FRAG = """#version 300 es
precision highp float;

uniform vec4 uColor;
out vec4 fragColor;

void main() {
    fragColor = uColor;
}
"""

        private const val GLTF_VERT = """#version 300 es
precision highp float;

layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNormal;
layout(location = 2) in vec2 aUv;

uniform mat4 uMvp;
uniform mat4 uModel;
uniform mat4 uLightSpaceMat;

out vec3 vWorldPos;
out vec3 vNormal;
out vec2 vUv;
out vec4 vLightSpacePos;

void main() {
    vec4 wp = uModel * vec4(aPos, 1.0);
    vWorldPos = wp.xyz;
    vNormal = normalize(mat3(uModel) * aNormal);
    vUv = aUv;
    vLightSpacePos = uLightSpaceMat * wp;
    gl_Position = uMvp * vec4(aPos, 1.0);
}
"""

        private const val GLTF_FRAG = """#version 300 es
precision highp float;

in vec3 vWorldPos;
in vec3 vNormal;
in vec2 vUv;
in vec4 vLightSpacePos;

uniform sampler2D uShadowMap;
uniform float uShadowsEnabled;
uniform float uReflectionsEnabled;
uniform float uNightFactor;

uniform vec3 uSunDir;
uniform vec3 uSunColor;
uniform vec3 uSkyAmbient;
uniform vec3 uGroundAmbient;
uniform vec3 uFogColor;
uniform float uFogDensity;
uniform vec3 uCameraPos;

uniform sampler2D uBaseColorTex;
uniform float uHasBaseColorTex;
uniform vec4 uBaseColorFactor;
uniform float uMetallicFactor;
uniform float uRoughnessFactor;
uniform vec3 uEmissiveFactor;
uniform float uAlphaCutoff;

out vec4 fragColor;

float computePcfShadow(vec4 lightSpacePos, vec3 N, vec3 L) {
    if (uShadowsEnabled < 0.5) return 0.0;
    vec3 proj = lightSpacePos.xyz / lightSpacePos.w;
    proj = proj * 0.5 + 0.5;
    if (proj.z > 0.999 || proj.x < 0.01 || proj.x > 0.99 || proj.y < 0.01 || proj.y > 0.99) {
        return 0.0;
    }
    vec2 edge = min(proj.xy, 1.0 - proj.xy);
    float edgeFade = smoothstep(0.01, 0.08, min(edge.x, edge.y));
    float bias = max(0.0020 * (1.0 - max(dot(N, L), 0.0)), 0.0005);
    vec2 texelSize = 1.0 / vec2(textureSize(uShadowMap, 0));
    float shadow = 0.0;
    for (int x = -1; x <= 1; x++) {
        for (int y = -1; y <= 1; y++) {
            float closestDepth = texture(uShadowMap, proj.xy + vec2(float(x), float(y)) * texelSize * 1.15).r;
            shadow += (proj.z - bias > closestDepth) ? 1.0 : 0.0;
        }
    }
    return (shadow / 9.0) * edgeFade;
}

vec3 acesToneMap(vec3 x) {
    const float a = 2.51, b = 0.03, c = 2.43, d = 0.59, e = 0.14;
    return clamp((x * (a * x + b)) / (x * (c * x + d) + e), 0.0, 1.0);
}

float distributionGGX(float nDotH, float roughness) {
    float a = roughness * roughness;
    float a2 = a * a;
    float denom = nDotH * nDotH * (a2 - 1.0) + 1.0;
    return a2 / max(3.14159265 * denom * denom, 0.0001);
}

float geometrySmith(float nDotV, float nDotL, float roughness) {
    float r = roughness + 1.0;
    float k = (r * r) / 8.0;
    float gv = nDotV / max(nDotV * (1.0 - k) + k, 0.0001);
    float gl = nDotL / max(nDotL * (1.0 - k) + k, 0.0001);
    return gv * gl;
}

vec3 fresnelSchlick(float cosTheta, vec3 F0) {
    return F0 + (1.0 - F0) * pow(clamp(1.0 - cosTheta, 0.0, 1.0), 5.0);
}

void main() {
    vec4 tex = (uHasBaseColorTex > 0.5) ? texture(uBaseColorTex, vUv) : vec4(1.0);
    vec4 base = tex * uBaseColorFactor;
    if (uAlphaCutoff >= 0.0 && base.a < uAlphaCutoff) discard;

    vec3 N = normalize(vNormal);
    if (!gl_FrontFacing) N = -N;
    vec3 L = normalize(uSunDir);
    vec3 V = normalize(uCameraPos - vWorldPos);
    float dist = length(uCameraPos - vWorldPos);

    float metallic = clamp(uMetallicFactor, 0.0, 1.0);
    float roughness = clamp(uRoughnessFactor, 0.05, 1.0);
    float shadow = computePcfShadow(vLightSpacePos, N, L);
    float underAo = mix(1.0, 0.72, smoothstep(0.05, -0.55, N.y));

    float hemi = N.y * 0.5 + 0.5;
    vec3 ambient = mix(uGroundAmbient, uSkyAmbient, hemi) * underAo * (1.0 - shadow * 0.30);
    float nDotL = max(dot(N, L), 0.0);
    float nDotV = max(dot(N, V), 0.001);
    float wrapDiff = max((dot(N, L) + 0.12) / 1.12, 0.0) * 0.07;
    vec3 kD = vec3(mix(1.0, 0.24, metallic));
    vec3 diffuse = uSunColor * (nDotL * 1.04 + wrapDiff) * (1.0 - shadow * 0.78) * kD;

    vec3 H = normalize(L + V);
    float nDotH = max(dot(N, H), 0.0);
    float hDotV = max(dot(H, V), 0.0);
    vec3 F0 = mix(vec3(0.04), base.rgb, metallic);
    vec3 F = fresnelSchlick(hDotV, F0);
    float D = distributionGGX(nDotH, roughness);
    float G = geometrySmith(nDotV, max(nDotL, 0.001), roughness);
    vec3 specular = (D * G * F) / max(4.0 * nDotV * max(nDotL, 0.001), 0.001);
    specular *= uSunColor * nDotL * (1.0 - shadow * 0.88) * 1.15;

    vec3 envReflect = vec3(0.0);
    if (uReflectionsEnabled > 0.5 && (metallic > 0.15 || roughness < 0.34)) {
        vec3 Fenv = fresnelSchlick(nDotV, F0);
        vec3 R = reflect(-V, N);
        vec3 horizonBand = mix(uFogColor, uSkyAmbient * 1.25, 0.38);
        vec3 skyBand = mix(horizonBand, uSkyAmbient * 1.65, clamp(pow(max(R.y, 0.0), 0.65), 0.0, 1.0));
        vec3 reflCol = mix(uGroundAmbient * 0.95, skyBand, smoothstep(-0.18, 0.22, R.y));
        envReflect = reflCol * Fenv * (1.0 - roughness * 0.82) * mix(0.55, 1.15, metallic) * (1.0 - shadow * 0.25);
    }

    vec3 lit = base.rgb * (ambient + diffuse) + specular + envReflect + uEmissiveFactor * (0.75 + 0.55 * uNightFactor);

    float fogFactor = 1.0 - exp(-pow(dist * uFogDensity, 1.48));
    float emMag = clamp(max(uEmissiveFactor.r, max(uEmissiveFactor.g, uEmissiveFactor.b)), 0.0, 1.0);
    fogFactor = clamp(fogFactor * mix(1.0, 0.36, emMag), 0.0, 1.0);
    float sunAlign = max(dot(-V, L), 0.0);
    vec3 scatterFog = mix(uFogColor, uSunColor * 0.88 + uFogColor * 0.28, pow(sunAlign, 5.0) * 0.38 * (1.0 - uNightFactor));
    vec3 finalRgb = acesToneMap(mix(lit, scatterFog, fogFactor) * 1.06);
    fragColor = vec4(finalRgb, base.a);
}
"""
    }
}
