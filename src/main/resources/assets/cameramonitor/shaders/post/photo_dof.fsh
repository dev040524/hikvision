#version 150

uniform sampler2D InSampler;
uniform sampler2D DepthSampler;
uniform sampler2D ParamsSampler;

layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 InSize;
};

in vec2 texCoord;

out vec4 fragColor;

// Глубина резкости. Параметры приходят в текстуре ParamsSampler (пиксель 0):
// R — режим (0 выкл, ~0.5 автофокус по центру кадра, 1 ручной), G — расстояние фокуса (0,4 * 250^G м), B — сила размытия.
float linearDepth(float d) {
    float n = 0.05;
    float f = 512.0;
    float z = d * 2.0 - 1.0;
    return 2.0 * n * f / (f + n - z * (f - n));
}

void main() {
    vec4 p = texture(ParamsSampler, vec2(0.125, 0.5));
    vec3 base = texture(InSampler, texCoord).rgb;
    if (p.r < 0.25 || p.b < 0.02) {
        fragColor = vec4(base, 1.0);
        return;
    }

    float focus;
    if (p.r > 0.75) {
        focus = 0.4 * pow(250.0, p.g); // ручной фокус
    } else { // автофокус: среднее по нескольким точкам вокруг центра кадра
        float s = 0.0;
        for (int i = 0; i < 5; i++) {
            vec2 o = vec2(i == 1 ? 0.012 : i == 2 ? -0.012 : 0.0, i == 3 ? 0.012 : i == 4 ? -0.012 : 0.0);
            s += linearDepth(texture(DepthSampler, vec2(0.5) + o).r);
        }
        focus = s / 5.0;
    }

    float depth = linearDepth(texture(DepthSampler, texCoord).r);
    // размытие растёт с расстоянием от плоскости фокуса (кружок нерезкости)
    float coc = clamp(abs(depth - focus) / max(depth, 0.2) * p.b * 1.6, 0.0, 1.0);
    float radius = coc * 0.022;
    if (radius < 0.0006) {
        fragColor = vec4(base, 1.0);
        return;
    }

    float aspect = OutSize.x / OutSize.y;
    vec3 acc = base;
    float wsum = 1.0;
    for (int i = 0; i < 24; i++) {
        float a = float(i) * 2.399963; // «золотой» угол
        float r = sqrt((float(i) + 0.5) / 24.0) * radius;
        vec2 uv = texCoord + vec2(cos(a) / aspect, sin(a)) * r;
        // соседи, которые резче фокуса и стоят ближе, не должны «протекать» на размытый фон
        float dn = linearDepth(texture(DepthSampler, uv).r);
        float w = (dn < depth - 0.5 && abs(dn - focus) < abs(depth - focus) * 0.5) ? 0.15 : 1.0;
        acc += texture(InSampler, uv).rgb * w;
        wsum += w;
    }
    fragColor = vec4(acc / wsum, 1.0);
}
