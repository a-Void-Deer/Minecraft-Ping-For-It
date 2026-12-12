#version 150

in vec3 Position;
in vec2 UV0;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec2 ScreenSize;
uniform float LocalStrokeUv;
uniform float GridCornerUnit;

out vec2 texCoord;
flat out vec2 center;
flat out vec2 gridStepX;
flat out float bodySide;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    texCoord = UV0;
    bodySide = 0.0;
    // Ordinary corners have |U| >= LocalStrokeUv. Only the tiny-arrow
    // encoding falls inside the gap around zero, including off-screen corners.
    if (abs(UV0.x) >= 0.5 * LocalStrokeUv) return;

    // QUADS indices 012 / 230: both provoking vertices see the same ordered
    // diagonal, with the opposite corner in UV0. The HUD is orthographic.
    vec2 opposite = UV0 * GridCornerUnit;
    bool left = (gl_VertexID & 2) == 0;
    vec2 start = left ? Position.xy : opposite;
    vec2 end = left ? opposite : Position.xy;
    vec4 mid = ProjMat * ModelViewMat * vec4((start + end) * 0.5, Position.z, 1.0);
    center = (mid.xy / mid.w + 1.0) * (0.5 * ScreenSize);
    vec2 diagonal = (ProjMat * ModelViewMat * vec4(end - start, 0.0, 0.0)).xy * (0.5 * ScreenSize / mid.w);

    // Undo the square's diagonal in bottom-left framebuffer coordinates.
    float direction = (gl_VertexID & 1) == 0 ? 1.0 : -1.0;
    vec2 axis = 0.5 * (diagonal + direction * vec2(-diagonal.y, diagonal.x));
    float paddedSide = length(axis);
    bodySide = paddedSide - 2.0; // Tiny arrows have a one-pixel rim on each side.
    gridStepX = bodySide > 0.0 ? axis / (paddedSide * bodySide) : vec2(0.0);
}
