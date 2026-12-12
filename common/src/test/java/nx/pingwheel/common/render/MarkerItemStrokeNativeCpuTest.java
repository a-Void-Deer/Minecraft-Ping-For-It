package nx.pingwheel.common.render;

import java.util.List;
import java.util.Objects;

import com.mojang.blaze3d.vertex.PoseStack;
import nx.pingwheel.common.render.MarkerItemStrokeMask.Plane;
import org.jetbrains.annotations.NotNullByDefault;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * CPU contracts the recorded marker-item batches never execute: the native
 * item pose and the marker-plane projection. These run without a window, item
 * renderer or GL call; no GUI, framebuffer or texture state is initialized.
 */
@NotNullByDefault
class MarkerItemStrokeNativeCpuTest {

	// The native item model's own unit scale, which the GUI item transform applies.
	private static final float NATIVE_ITEM_SCALE = 16f;
	private static final int VIEWPORT_WIDTH = 200;
	private static final int VIEWPORT_HEIGHT = 100;
	private static final float STROKE_WIDTH = 2f;

	@Test
	void withNativePoseCentersTheNativeItemOnTheOriginalMarkerPlane() {
		var pose = new PoseStack();
		pose.pushPose();
		pose.translate(12f, -4f, 0.25f);
		pose.scale(2f, 3f, 5f);
		var caller = pose.last();
		var callerMatrix = new Matrix4f(caller.pose());
		var captured = new Matrix4f();

		MarkerItemStrokeRenderer.withNativePose(pose, () -> captured.set(pose.last().pose()));

		var expected = new Matrix4f(callerMatrix).scale(NATIVE_ITEM_SCALE, -NATIVE_ITEM_SCALE, NATIVE_ITEM_SCALE);
		assertMatrixEquals(expected, captured);
		var callerOrigin = callerMatrix.transformPosition(new Vector3f(0f, 0f, 0f));
		var nativeOrigin = captured.transformPosition(new Vector3f(0f, 0f, 0f));
		assertEquals(callerOrigin.z, nativeOrigin.z, 1e-4f,
			"the GUI item lift must be canceled so the native body keeps the marker Z");
		assertSame(caller, pose.last(), "a balanced native render must leave the caller frame on top");
		assertTrue(callerMatrix.equals(pose.last().pose()));
	}

	@Test
	void withNativePoseRestoresFramesLeakedByAFailingNativeRender() {
		var pose = new PoseStack();
		pose.pushPose();
		pose.translate(3f, 4f, 5f);
		var caller = pose.last();
		var callerMatrix = new Matrix4f(caller.pose());

		assertThrows(IllegalStateException.class, () -> MarkerItemStrokeRenderer.withNativePose(pose, () -> {
			pose.pushPose();
			pose.translate(1f, 2f, 3f);
			pose.pushPose();
			pose.scale(7f, 8f, 9f);
			throw new IllegalStateException("native model failure");
		}));

		assertSame(caller, pose.last());
		assertTrue(callerMatrix.equals(pose.last().pose()));
		pose.pushPose();
		pose.translate(1f, 1f, 1f);
		pose.popPose();
		assertSame(caller, pose.last(), "the restored stack must remain usable");

		// A caller at the root must not be popped by the cleanup loop.
		var root = new PoseStack();
		var rootPose = root.last();
		var rootMatrix = new Matrix4f(rootPose.pose());

		assertThrows(IllegalStateException.class, () -> MarkerItemStrokeRenderer.withNativePose(root, () -> {
			root.pushPose();
			root.scale(2f, 2f, 2f);
			throw new IllegalStateException("native model failure");
		}));

		assertTrue(root.clear(), "only the root frame may remain after cleanup");
		assertSame(rootPose, root.last());
		assertTrue(rootMatrix.equals(root.last().pose()));
	}

	@Test
	void projectAdmitsAPhysicalNeighborAtSubpixelScalesWithProportionalAlpha() {
		var plane = project(new Matrix4f().translation(0f, 0f, 0.25f).scale(0.002f, 0.002f, 1f));

		assertEquals(1, plane.radiusX());
		assertEquals(1, plane.radiusY());
		assertEquals(0.2f, plane.opacity(), 1e-4f);
		assertEquals(0.25f, plane.originZ(), 1e-4f);
		assertEquals(0f, plane.xSlope(), 1e-4f);
		assertEquals(0f, plane.ySlope(), 1e-4f);
		// One physical pixel lands inside the normalized stroke radius, while a
		// second pixel stays outside.
		assertTrue(localDistanceSquared(plane, 1f, 0f) <= 1.00001f);
		assertTrue(localDistanceSquared(plane, 0f, 1f) <= 1.00001f);
		assertTrue(localDistanceSquared(plane, 2f, 0f) > 1.00001f);
	}

	@Test
	void projectKeepsTheInverseStrokeBasisAndFullCoverageAtNormalScales() {
		var plane = project(new Matrix4f().scale(0.0125f, 0.015f, 1f));

		assertEquals(3, plane.radiusX());
		assertEquals(2, plane.radiusY());
		assertEquals(1f, plane.opacity());
		assertEquals(1f / 2.5f, plane.a(), 1e-5f);
		assertEquals(0f, plane.b(), 1e-5f);
		assertEquals(0f, plane.c(), 1e-5f);
		assertEquals(1f / 1.5f, plane.d(), 1e-5f);
	}

	@Test
	void projectCoversTheSameBoundaryPixelsAtEveryGuiTranslation() {
		// A 3840x2160 window at GUI Scale 4 leaves 960x540 GUI units, and a 150%
		// ping at the reference distance is scaled 0.75, so its one-unit stroke is
		// a circle with a three-physical-pixel radius: an offset is admitted exactly
		// when x*x + y*y <= 9, including the boundary, at either GUI X position.
		int width = 3840, height = 2160;
		float guiScale = 4f;
		for (float guiX : List.of(120f, 480f)) {
			// GameRenderer's HUD projection, its GUI depth lift, and the marker pose.
			var projection = new Matrix4f().setOrtho(0f, width / guiScale, height / guiScale, 0f, 1000f, 21000f);
			var pose = new PoseStack();
			pose.translate(guiX, height / guiScale * .5f, 0f);
			pose.scale(0.75f, 0.75f, 1f);
			var anchor = new Matrix4f(projection).translate(0f, 0f, 10000f - 21000f).mul(pose.last().pose());
			var plane = Objects.requireNonNull(Plane.project(anchor, width, height, 1f),
				"the HUD marker plane must be representable");

			for (int y = -3; y <= 3; y++) {
				for (int x = -3; x <= 3; x++) {
					boolean inside = x * x + y * y <= 9;
					// 1.00001 is the mask's own inclusive boundary allowance.
					assertEquals(inside, localDistanceSquared(plane, x, y) <= 1.00001f,
						"GUI X=" + guiX + " pixel offset (" + x + ", " + y + ") must keep the same stroke");
				}
			}
		}
	}

	private static Plane project(Matrix4f transform) {
		return Objects.requireNonNull(Plane.project(transform, VIEWPORT_WIDTH, VIEWPORT_HEIGHT, STROKE_WIDTH),
			"the marker plane must be representable");
	}

	private static float localDistanceSquared(Plane plane, float x, float y) {
		float localX = plane.a() * x + plane.b() * y;
		float localY = plane.c() * x + plane.d() * y;
		return localX * localX + localY * localY;
	}

	private static void assertMatrixEquals(Matrix4f expected, Matrix4f actual) {
		for (int column = 0; column < 4; column++) {
			for (int row = 0; row < 4; row++) {
				assertEquals(expected.get(column, row), actual.get(column, row), 1e-4f,
					"matrix element " + column + "," + row);
			}
		}
	}
}
