package com.breachline.game.gfx

object Shaders {
    const val LIT_VS = """#version 300 es
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNormal;
layout(location = 2) in vec3 aColor;
layout(location = 3) in vec3 aLight;
layout(location = 4) in vec3 aUvl;
uniform mat4 uViewProj;
uniform mat4 uModel;
uniform float uLayer;
out vec3 vWorld;
out vec3 vNormal;
out vec3 vColor;
out vec3 vLight;
out vec3 vUvl;
void main() {
    vec4 w = uModel * vec4(aPos, 1.0);
    vWorld = w.xyz;
    // Correct normals under non-uniform scale (round body parts are squashed spheres).
    vNormal = transpose(inverse(mat3(uModel))) * aNormal;
    vColor = aColor;
    vLight = aLight;
    vUvl = vec3(aUvl.xy, uLayer >= 0.0 ? uLayer : aUvl.z);
    gl_Position = uViewProj * w;
}
"""

    /** Like [LIT_VS], but each vertex is moved by up to four skeleton bones (animated characters). */
    const val SKIN_VS = """#version 300 es
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNormal;
layout(location = 2) in vec2 aUv;
layout(location = 3) in vec4 aJoints;
layout(location = 4) in vec4 aWeights;
uniform mat4 uViewProj;
uniform mat4 uModel;
uniform mat4 uBones[MAX_BONES];
out vec3 vWorld;
out vec3 vNormal;
out vec3 vColor;
out vec3 vLight;
out vec3 vUvl;
void main() {
    mat4 skin = aWeights.x * uBones[int(aJoints.x)] + aWeights.y * uBones[int(aJoints.y)]
              + aWeights.z * uBones[int(aJoints.z)] + aWeights.w * uBones[int(aJoints.w)];
    vec4 w = uModel * (skin * vec4(aPos, 1.0));
    vWorld = w.xyz;
    vNormal = mat3(uModel) * mat3(skin) * aNormal;
    vColor = vec3(1.0);
    vLight = vec3(0.0);
    vUvl = vec3(aUv, 0.0);
    gl_Position = uViewProj * w;
}
"""

    const val LIT_FS = """#version 300 es
precision mediump float;
precision mediump sampler2DArray;
in vec3 vWorld;
in vec3 vNormal;
in vec3 vColor;
in vec3 vLight;
in vec3 vUvl;
uniform sampler2DArray uTex;
uniform vec4 uTint;
uniform vec3 uAmbient;
uniform float uShade;
uniform float uEmissive;
uniform vec3 uEye;
uniform vec3 uFogColor;
uniform float uFogDensity;
uniform int uLightCount;
uniform vec4 uLightPos[8];
uniform vec4 uLightColor[8];
out vec4 frag;
void main() {
    vec4 tex = texture(uTex, vUvl);
    vec3 albedo = tex.rgb * vColor * uTint.rgb;
    vec3 n = normalize(vNormal);
    float form = mix(1.0, 0.68 + 0.32 * n.y + 0.1 * n.x, uShade);
    vec3 light = vLight + uAmbient * form;
    for (int i = 0; i < 8; i++) {
        if (i >= uLightCount) break;
        vec3 d = uLightPos[i].xyz - vWorld;
        float dist = length(d);
        float att = clamp(1.0 - dist / uLightPos[i].w, 0.0, 1.0);
        att *= att;
        light += uLightColor[i].rgb * att * (0.3 + 0.7 * max(dot(n, d / max(dist, 0.001)), 0.0));
    }
    vec3 col = mix(albedo * light, albedo, uEmissive);
    float f = 1.0 - exp(-uFogDensity * length(vWorld - uEye));
    col = mix(col, uFogColor, clamp(f, 0.0, 0.85));
    frag = vec4(col, tex.a * uTint.a);
}
"""

    const val FX_VS = """#version 300 es
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec4 aColor;
layout(location = 2) in vec2 aUv;
uniform mat4 uViewProj;
out vec4 vColor;
out vec2 vUv;
void main() {
    vColor = aColor;
    vUv = aUv;
    gl_Position = uViewProj * vec4(aPos, 1.0);
}
"""

    const val FX_FS = """#version 300 es
precision mediump float;
in vec4 vColor;
in vec2 vUv;
out vec4 frag;
void main() {
    float r = length(vUv);
    float a = vColor.a * (1.0 - smoothstep(0.55, 1.0, r));
    frag = vec4(vColor.rgb, a);
}
"""
}
