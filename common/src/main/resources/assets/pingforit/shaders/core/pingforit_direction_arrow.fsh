#version 150

uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform vec4 ColorModulator;
uniform vec3 RimColor;
uniform vec2 MaskPadding;
uniform float LocalStrokeUv;

in vec2 texCoord;
out vec4 fragColor;

vec4 bodyAt(vec2 uv, vec2 stepX, vec2 stepY) {
    // Keep the native arrow's RGB, filtering and alpha, but never wrap its
    // original tile into the expanded quad outside its body bounds.
    if (all(greaterThanEqual(uv, vec2(0.0))) && all(lessThan(uv, vec2(1.0)))) {
        return textureGrad(Sampler0, uv, stepX, stepY);
    }
    return vec4(0.0);
}

void main() {
    vec2 stepX = dFdx(texCoord);
    vec2 stepY = dFdy(texCoord);
    vec4 body = bodyAt(texCoord, stepX, stepY);
    if (body.a != 0.0) {
        fragColor = body * ColorModulator;
        return;
    }

    // Only zero-body-alpha fragments can receive a stroke. In particular, an
    // anti-aliased or translucent body pixel must not blend over inverse RGB.
    float rimAlpha = 0.0;
    if (all(greaterThanEqual(texCoord, vec2(-LocalStrokeUv))) && all(lessThanEqual(texCoord, vec2(1.0 + LocalStrokeUv)))) {
        vec2 maskScale = 1.0 - 2.0 * MaskPadding;
        vec2 maskCoord = MaskPadding + maskScale * texCoord;
        rimAlpha = textureGrad(Sampler1, maskCoord, maskScale * stepX, maskScale * stepY).a;
    }

    // A local-width dilation can hit the same pixel centers as the original
    // sprite at small scales. Look one framebuffer pixel in each cardinal
    // direction as well, without adding any color underneath body samples.
    if (rimAlpha < 1.0 && max(length(stepX), length(stepY)) >= LocalStrokeUv) {
        rimAlpha = max(rimAlpha, bodyAt(texCoord + stepX, stepX, stepY).a);
        rimAlpha = max(rimAlpha, bodyAt(texCoord - stepX, stepX, stepY).a);
        rimAlpha = max(rimAlpha, bodyAt(texCoord + stepY, stepX, stepY).a);
        rimAlpha = max(rimAlpha, bodyAt(texCoord - stepY, stepX, stepY).a);
    }
    if (rimAlpha == 0.0) discard;
    fragColor = vec4(RimColor, rimAlpha * ColorModulator.a);
}
