package nx.pingwheel.common.render;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import org.jetbrains.annotations.NotNullByDefault;
import org.joml.Matrix4f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.ByteOrder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@NotNullByDefault
class DirectionArrowTextureQuadTest {

	@BeforeAll
	static void bootstrap() {
		RecordingWheelGraphics.bootstrap();
	}

	@Test
	void tinyQuadsRoundTripOppositeCornersWithoutMovingTheQuad() {
		checkQuad(rotated(), 0.01f, 1, true);
		checkQuad(rotated(), 0.5f, 1, true);
		checkQuad(rotated(), 1.36f, 1, true);
		// Include negative, zero and almost-zero coordinates at a viewport corner.
		checkQuad(new Matrix4f().translation(Math.nextDown(-1f), 1.625f, -32f), 0.5f, 1, true);
		checkQuad(new Matrix4f().translation(Math.nextUp(2.25f), 1.625f, -32f), 0.5f, 1, true);
	}

	@Test
	void ordinaryAndZeroSizeQuadsKeepNativeTextureCoordinates() {
		checkQuad(rotated(), 0f, 1, false);
		checkQuad(rotated(), 1.4f, 1, false);
		checkQuad(rotated(), 1.6f, 2, false);
		checkQuad(rotated(), 3.2f, 2, false);
	}

	private static Matrix4f rotated() {
		return new Matrix4f().translation(300.38052f, 291.28442f, -32f).rotateZ((float)Math.toRadians(185));
	}

	private static void checkQuad(Matrix4f pose, float pingSize, double framebufferScale, boolean grid) {
		float scale = DirectionIndicatorGeometry.ARROW_ICON_SCALE * pingSize;
		float halfSide = DirectionIndicatorGeometry.arrowPaintHalfSide(pingSize, framebufferScale);
		pose.scale(scale, scale, 1f).translate(-DrawContext.ARROW_BODY_HALF_SIDE, 0f, 0f);
		var format = DefaultVertexFormat.POSITION_TEX;
		try (var storage = new ByteBufferBuilder(512)) {
			var vertices = new BufferBuilder(storage, VertexFormat.Mode.QUADS, format);
			DirectionArrowTexture.addQuad(vertices, pose, halfSide);
			// Compare with the ordinary textured quad, including rounded positions
			// at subpixel scales, the depth slot and the degenerate zero-size pose.
			float pad = (halfSide - DrawContext.ARROW_BODY_HALF_SIDE) / DrawContext.ARROW_ICON_SIZE;
			CrosshairIndicatorBatch.texturedQuad(vertices, pose, -halfSide, halfSide, -pad, 1f + pad);
			try (var mesh = vertices.buildOrThrow()) {
				assertEquals(8, mesh.drawState().vertexCount());
				var bytes = mesh.vertexBuffer().order(ByteOrder.nativeOrder());
				int stride = format.getVertexSize();
				int position = format.getOffset(VertexFormatElement.POSITION);
				for (int corner = 0; corner < 4; corner++) {
					int actual = corner * stride + position;
					int reference = actual + 4 * stride;
					assertEquals(bytes.getFloat(reference), bytes.getFloat(actual));
					assertEquals(bytes.getFloat(reference + 4), bytes.getFloat(actual + 4));
					assertEquals(bytes.getFloat(reference + 8), bytes.getFloat(actual + 8));
					int uv = corner * stride + format.getOffset(VertexFormatElement.UV0);
					if (grid) {
						int opposite = (corner ^ 2) * stride + position;
						assertTrue(Math.abs(bytes.getFloat(uv)) <= 1f / 32f);
						assertEquals(bytes.getFloat(opposite), bytes.getFloat(uv) * DirectionArrowTexture.GRID_CORNER_UNIT);
						assertEquals(bytes.getFloat(opposite + 4), bytes.getFloat(uv + 4) * DirectionArrowTexture.GRID_CORNER_UNIT);
					} else {
						assertEquals(bytes.getFloat(uv + 4 * stride), bytes.getFloat(uv));
						assertEquals(bytes.getFloat(uv + 4 * stride + 4), bytes.getFloat(uv + 4));
					}
				}
			}
		}
	}
}
