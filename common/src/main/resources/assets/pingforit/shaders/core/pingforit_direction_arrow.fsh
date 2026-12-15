#version 150

uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform vec4 ColorModulator;
uniform vec3 RimColor;
uniform vec2 MaskPadding;
uniform float LocalStrokeUv;

in vec2 texCoord;
flat in vec2 center;
flat in vec2 gridStepX;
flat in float bodySide;
out vec4 fragColor;

vec4 bodyAt(vec2 uv, vec2 stepX, vec2 stepY) {
    // Keep the native arrow's RGB, filtering and alpha, but never wrap its
    // original tile into the expanded quad outside its body bounds.
    if (all(greaterThanEqual(uv, vec2(0.0))) && all(lessThan(uv, vec2(1.0)))) {
        return textureGrad(Sampler0, uv, stepX, stepY);
    }
    return vec4(0.0);
}

vec2 gridStepY() {
    return vec2(gridStepX.y, -gridStepX.x);
}

vec2 gridUv(vec2 pixel) {
    // Same absolute pixel center, same UV on either triangle, including when
    // a rim fragment asks about the body one framebuffer pixel away.
    vec2 offset = pixel - center;
    return vec2(0.5) + offset.x * gridStepX + offset.y * gridStepY();
}

float gridAlpha(vec2 pixel) {
    return bodyAt(gridUv(pixel), gridStepX, gridStepY()).a;
}

vec4 missedBody(vec2 centerPixel, vec2 pixel) {
    // Even at 45 degrees, 3.5 / sqrt(2) + 0.5 < 3 pixels from centerPixel.
    // Only the center and its four neighbors can need this bounded search.
    int radius = bodySide <= 2.0 ? 1 : 2;
    for (int y = -radius; y <= radius; ++y) {
        for (int x = -radius; x <= radius; ++x) {
            vec2 candidate = centerPixel + vec2(x, y);
            vec2 delta = abs(candidate - pixel);
            if (delta.x + delta.y <= 1.0) continue; // Already checked below.
            if (gridAlpha(candidate) != 0.0) return vec4(0.0);
        }
    }
    return textureGrad(Sampler0, vec2(0.5), gridStepX, gridStepY());
}

void sampleGrid(vec2 pixel, inout vec4 body, out float rimAlpha) {
    rimAlpha = max(gridAlpha(pixel + vec2(1, 0)), gridAlpha(pixel - vec2(1, 0)));
    rimAlpha = max(rimAlpha, max(gridAlpha(pixel + vec2(0, 1)), gridAlpha(pixel - vec2(0, 1))));
    if (rimAlpha != 0.0) return;

    vec2 centerPixel = ceil(center) - 0.5;
    vec2 delta = abs(centerPixel - pixel);
    if (delta.x + delta.y <= 1.0) {
        vec4 recovered = missedBody(centerPixel, pixel);
        if (pixel == centerPixel) body = recovered;
        else rimAlpha = recovered.a;
    }
}

void main() {
    // Keep the interpolated UV and its derivatives for ordinary arrows.
    vec2 stepX = dFdx(texCoord);
    vec2 stepY = dFdy(texCoord);
    vec2 uv = texCoord;
    vec2 pixel = floor(gl_FragCoord.xy) + 0.5;
    bool tiny = bodySide > 0.0;
    if (tiny) {
        stepX = gridStepX;
        stepY = gridStepY();
        uv = gridUv(pixel);
    }
    vec4 body = bodyAt(uv, stepX, stepY);
    float rimAlpha = 0.0;
    if (tiny && body.a == 0.0) sampleGrid(pixel, body, rimAlpha);
    if (body.a != 0.0) {
        fragColor = body * ColorModulator;
        return;
    }

    // Only zero-body-alpha fragments can receive a stroke. In particular, an
    // anti-aliased or translucent body pixel must not blend over inverse RGB.
    if (all(greaterThanEqual(uv, vec2(-LocalStrokeUv))) && all(lessThanEqual(uv, vec2(1.0 + LocalStrokeUv)))) {
        vec2 maskScale = 1.0 - 2.0 * MaskPadding;
        vec2 maskCoord = MaskPadding + maskScale * uv;
        rimAlpha = max(rimAlpha, textureGrad(Sampler1, maskCoord, maskScale * stepX, maskScale * stepY).a);
    }

    if (!tiny && rimAlpha < 1.0 && max(length(stepX), length(stepY)) >= LocalStrokeUv) {
        rimAlpha = max(rimAlpha, bodyAt(texCoord + stepX, stepX, stepY).a);
        rimAlpha = max(rimAlpha, bodyAt(texCoord - stepX, stepX, stepY).a);
        rimAlpha = max(rimAlpha, bodyAt(texCoord + stepY, stepX, stepY).a);
        rimAlpha = max(rimAlpha, bodyAt(texCoord - stepY, stepX, stepY).a);
    }
    if (rimAlpha == 0.0) discard;
    fragColor = vec4(RimColor, rimAlpha * ColorModulator.a);
}
