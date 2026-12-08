#version 150

uniform sampler2D InSampler;

layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 InSize;
};

// Фильтры фотоаппарата. Применяются только к картинке мира: интерфейс рисуется после пост-эффекта.
// Grade: x = экспозиция (EV), y = контраст, z = насыщенность, w = виньетка
// Tint:  rgb = множитель цвета, a = сила тонировки
// WB:    rgb = множители баланса белого
// Fx:    x = зерно, y = помехи VHS, z = выцветание чёрного, w = режим (2 — cinematic, 3 — VHS)
layout(std140) uniform PhotoConfig {
    vec4 Grade;
    vec4 Tint;
    vec4 Fx;
    vec4 WB;
};

in vec2 texCoord;

out vec4 fragColor;

float hash11(float n) { return fract(sin(n * 91.3458) * 47453.5453); }

void main() {
    vec2 uv = texCoord;
    float mode = Fx.w;
    vec3 c;

    if (mode > 2.5) {
        // VHS: дрожание строк, цветовое расслоение, сдвиг по горизонтали
        float row = floor(uv.y * 240.0);
        float tear = step(0.965, hash11(row + 17.0));
        float shift = (hash11(row) - 0.5) * 0.0035 + tear * (hash11(row + 3.0) - 0.5) * 0.05;
        float split = 0.0035 * Fx.y;
        vec2 p = vec2(uv.x + shift, uv.y);
        c = vec3(texture(InSampler, p + vec2(split, 0.0)).r,
                 texture(InSampler, p).g,
                 texture(InSampler, p - vec2(split, 0.0)).b);
    } else {
        c = texture(InSampler, uv).rgb;
    }

    // экспозиция и контраст
    c *= exp2(Grade.x);
    c *= WB.rgb; // баланс белого
    c = (c - 0.5) * Grade.y + 0.5;

    // насыщенность
    float l = dot(c, vec3(0.299, 0.587, 0.114));
    c = mix(vec3(l), c, Grade.z);

    if (mode > 1.5 && mode < 2.5) {
        // cinematic: тени в бирюзовый, света в тёплый
        float k = clamp(l, 0.0, 1.0);
        vec3 cool = c * vec3(0.84, 1.0, 1.16);
        vec3 warm = c * vec3(1.12, 1.0, 0.86);
        c = mix(c, mix(cool, warm, k), Tint.a);
    } else {
        c = mix(c, c * Tint.rgb, Tint.a);
    }

    // выцветание чёрного (плёнка, кассета)
    c = c * (1.0 - Fx.z) + vec3(Fx.z);

    // виньетка
    vec2 d = uv - 0.5;
    c *= 1.0 - Grade.w * smoothstep(0.25, 0.85, dot(d, d) * 2.0);

    // зерно
    float n = fract(sin(dot(uv * InSize, vec2(12.9898, 78.233))) * 43758.5453);
    c += (n - 0.5) * Fx.x;

    // VHS: строчная развёртка и яркие полосы помех
    if (mode > 2.5) {
        c *= 1.0 - 0.10 * Fx.y * (0.5 + 0.5 * sin(uv.y * InSize.y * 3.14159));
        float band = smoothstep(0.0, 0.02, fract(uv.y * 1.0 - 0.37)) * (1.0 - smoothstep(0.02, 0.05, fract(uv.y - 0.37)));
        c += band * 0.05 * Fx.y;
    }

    // cinematic: чёрные полосы 2.39:1
    if (mode > 1.5 && mode < 2.5) {
        float visible = clamp((OutSize.x / 2.39) / OutSize.y, 0.0, 1.0);
        if (abs(uv.y - 0.5) > visible * 0.5) c = vec3(0.0);
    }

    fragColor = vec4(clamp(c, 0.0, 1.0), 1.0);
}
