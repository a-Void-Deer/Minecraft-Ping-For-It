package nx.pingwheel.common.render;

import java.util.List;
import java.util.Objects;

import net.minecraft.world.phys.Vec2;
import nx.pingwheel.common.config.DirectionIndicatorPosition;
import nx.pingwheel.common.math.ScreenPos;
import nx.pingwheel.common.render.DirectionIndicatorGeometry.Layout;
import nx.pingwheel.common.render.DirectionIndicatorGeometry.Viewport;
import nx.pingwheel.common.render.DrawContext.PingIcon;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * CPU checks for indicator gating, bearings and frame-local viewport geometry.
 * Behind-camera samples come from a real perspective projection, so their
 * negative depth and mirrored screen position exercise the same input contract
 * as the overlay renderer. No live rendering, GUI scaling or framebuffer output
 * is exercised here.
 */
@NotNullByDefault
class DirectionIndicatorGeometryTest {

	private static final float GUI_WIDTH = 427f;
	private static final float GUI_HEIGHT = 240f;
	private static final float FOV_DEGREES = 70f;
	private static final Vec2 SCREEN = new Vec2(GUI_WIDTH, GUI_HEIGHT);
	private static final float SCREEN_CENTER_X = GUI_WIDTH * 0.5f;
	private static final float SCREEN_CENTER_Y = GUI_HEIGHT * 0.5f;
	private static final float SIDE_INSET = 5f;
	private static final float TOP_INSET = 5f;
	// The asymmetric bottom inset separates the safe-area center from the crosshair.
	private static final float FIXTURE_BOTTOM_INSET = 60f;
	private static final float CROSSHAIR_RADIUS = 24f;

	@Test
	void offSuppressesTheIndicatorForBehindOutsideAndOnScreenTargets() {
		var viewport = fixtureViewport();

		assertNull(layout(
			DirectionIndicatorPosition.OFF, project(0f, -1f, 10f), viewport, CROSSHAIR_RADIUS));
		assertNull(layout(
			DirectionIndicatorPosition.OFF, new ScreenPos(500f, 120f, 1f), viewport, CROSSHAIR_RADIUS));
		assertNull(layout(
			DirectionIndicatorPosition.OFF, new ScreenPos(SCREEN_CENTER_X, SCREEN_CENTER_Y, 1f), viewport, CROSSHAIR_RADIUS));
	}

	@Test
	void onScreenAndViewportBoundaryTargetsDoNotGetAnIndicator() {
		var viewport = fixtureViewport();

		assertNull(layout(
			DirectionIndicatorPosition.SCREEN_EDGE, new ScreenPos(SCREEN_CENTER_X, SCREEN_CENTER_Y, 1f), viewport, CROSSHAIR_RADIUS));
		assertNull(layout(
			DirectionIndicatorPosition.CROSSHAIR,
			new ScreenPos(SCREEN_CENTER_X + 50f, SCREEN_CENTER_Y + 50f, 1f), viewport, CROSSHAIR_RADIUS));
		assertNull(layout(
			DirectionIndicatorPosition.CROSSHAIR, new ScreenPos(0f, 0f, 1f), viewport, CROSSHAIR_RADIUS));
		assertNull(layout(
			DirectionIndicatorPosition.SCREEN_EDGE, new ScreenPos(GUI_WIDTH, GUI_HEIGHT, 1f), viewport, CROSSHAIR_RADIUS));
		assertNotNull(layout(
			DirectionIndicatorPosition.SCREEN_EDGE, new ScreenPos(-0.01f, SCREEN_CENTER_Y, 1f), viewport, CROSSHAIR_RADIUS));
		assertNotNull(layout(
			DirectionIndicatorPosition.CROSSHAIR, new ScreenPos(SCREEN_CENTER_X, GUI_HEIGHT + 0.01f, 1f), viewport, CROSSHAIR_RADIUS));
	}

	@Test
	void behindBelowLandsOnTheBottomEdgeOfTheFixtureAsymmetricSafeZone() {
		var projected = project(0f, -1f, 10f);

		assertTrue(projected.isBehindCamera());
		assertEquals(102.862f, projected.y, 0.001f);
		assertEdgeLanding(projected, fixtureViewport(),
			(float)(Math.PI / 2.0), 213.5f, 180f);
	}

	@Test
	void behindAboveLandsOnTheTopEdgeOfTheFixtureAsymmetricSafeZone() {
		var projected = project(0f, 1f, 10f);

		assertTrue(projected.isBehindCamera());
		assertEquals(137.138f, projected.y, 0.001f);
		assertEdgeLanding(projected, fixtureViewport(),
			(float)(-Math.PI / 2.0), 213.5f, 5f);
	}

	@Test
	void behindHorizontalTargetsMirrorAroundTheProjectionCenterWithAsymmetricSideInsets() {
		var viewport = DirectionIndicatorGeometry.viewport(GUI_WIDTH, GUI_HEIGHT, 40f, 5f, 5f, 60f);

		var behindRight = project(1f, 0f, 10f);
		assertTrue(behindRight.isBehindCamera());
		assertEquals(196.362f, behindRight.x, 0.001f);
		assertEdgeLanding(behindRight, viewport, 0f, 422f, 92.5f);

		var behindLeft = project(-1f, 0f, 10f);
		assertTrue(behindLeft.isBehindCamera());
		assertEdgeLanding(behindLeft, viewport, (float)Math.PI, 40f, 92.5f);
	}

	@Test
	void behindRightAboveKeepsItsDiagonalBearingOnTheTopEdge() {
		var projected = project(1f, 1f, 10f);
		var viewport = DirectionIndicatorGeometry.viewport(GUI_WIDTH, GUI_HEIGHT, 40f, 5f, 5f, 60f);

		assertTrue(projected.isBehindCamera());
		assertEdgeLanding(projected, viewport,
			(float)(-Math.PI / 4.0), 318.5f, 5f);
	}

	@Test
	void forwardOffscreenTargetsKeepTheirEstablishedSafeZoneCenterBearing() {
		var viewport = fixtureViewport();

		assertEdgeLanding(new ScreenPos(500f, 120f, 1f), viewport,
			0.0956929f, 422f, 112.513f);
		assertEdgeLanding(new ScreenPos(213.5f, 260f, 1f), viewport,
			(float)(Math.PI / 2.0), 213.5f, 180f);
	}

	@Test
	void symmetricInsetsPreserveTheBehindBearing() {
		var viewport = DirectionIndicatorGeometry.viewport(GUI_WIDTH, GUI_HEIGHT, 5f, 5f, 5f, 5f);

		assertEdgeLanding(project(0f, -1f, 10f), viewport,
			(float)(Math.PI / 2.0), 213.5f, 235f);
	}

	@Test
	void crosshairForwardBearingUsesTheProjectionCenterInsteadOfTheSafeZoneCenter() {
		var asymmetricViewport = DirectionIndicatorGeometry.viewport(GUI_WIDTH, GUI_HEIGHT, 40f, 5f, 5f, 60f);
		var centeredViewport = fixtureViewport();
		var forward = new ScreenPos(500f, 120f, 1f);

		var placement = requireLayout(
			DirectionIndicatorPosition.CROSSHAIR, forward, asymmetricViewport, CROSSHAIR_RADIUS);
		assertEquals(0f, placement.angle(), 1e-5f);
		assertEquals(SCREEN_CENTER_X + CROSSHAIR_RADIUS, placement.anchor().x, 1e-4f);
		assertEquals(SCREEN_CENTER_Y, placement.anchor().y, 1e-4f);

		// The same target and radius produce the same crosshair anchor without
		// the asymmetric insets, while the screen-edge bearing does use them.
		var centeredPlacement = requireLayout(
			DirectionIndicatorPosition.CROSSHAIR, forward, centeredViewport, CROSSHAIR_RADIUS);
		assertEquals(centeredPlacement.angle(), placement.angle(), 1e-6f);
		assertEquals(centeredPlacement.anchor().x, placement.anchor().x, 1e-4f);
		assertEquals(centeredPlacement.anchor().y, placement.anchor().y, 1e-4f);

		var edgePlacement = requireLayout(
			DirectionIndicatorPosition.SCREEN_EDGE, forward, asymmetricViewport, CROSSHAIR_RADIUS);
		assertEquals((float)Math.atan2(27.5f, 269f), edgePlacement.angle(), 1e-5f);
		assertNotEquals(edgePlacement.angle(), placement.angle());
	}

	@Test
	void crosshairDiagonalKeepsTheRequestedGuiRadius() {
		// 200 pixels right and down from the center stays at a 45-degree bearing
		// while the projected point is below the 240-pixel viewport.
		var forward = new ScreenPos(SCREEN_CENTER_X + 200f, SCREEN_CENTER_Y + 200f, 1f);
		assertTrue(forward.y > GUI_HEIGHT);
		var placement = requireLayout(
			DirectionIndicatorPosition.CROSSHAIR, forward, fixtureViewport(), 30f);
		var offset = 30f / (float)Math.sqrt(2.0);

		assertEquals((float)(Math.PI / 4.0), placement.angle(), 1e-5f);
		assertEquals(SCREEN_CENTER_X + offset, placement.anchor().x, 1e-4f);
		assertEquals(SCREEN_CENTER_Y + offset, placement.anchor().y, 1e-4f);
		assertEquals(30f, new Vec2(
			placement.anchor().x - SCREEN_CENTER_X,
			placement.anchor().y - SCREEN_CENTER_Y).length(), 1e-4f);
	}

	@Test
	void closeLargeCrosshairIconsMoveOutsideWithoutMovingTheArrow() {
		// At one block the icon scales are 3 and 4 for these settings. The old
		// icon centers on the target axis were 20 - 36 and 20 - 48.
		for (int side : List.of(-1, 1)) {
			var cardinal = new ScreenPos(SCREEN_CENTER_X + side * 500f, SCREEN_CENTER_Y, 1f);
			for (float scale : List.of(3f, 4f)) {
				var placement = Objects.requireNonNull(layout(
					DirectionIndicatorPosition.CROSSHAIR, cardinal, fixtureViewport(), 20f, scale, scale, PingIcon.DEFAULT));
				assertEquals(SCREEN_CENTER_X + side * 20f, placement.anchor().x, 1e-4f);
				assertEquals(SCREEN_CENTER_Y, placement.anchor().y, 1e-4f);
				assertEquals(side < 0 ? (float)Math.PI : 0f, placement.angle(), 1e-5f);
				assertEquals(scale == 3f ? 10.6066f : 14.1421f, placement.iconOffset(), 1e-4f);
			}

			var diagonal = Objects.requireNonNull(layout(DirectionIndicatorPosition.CROSSHAIR,
				new ScreenPos(SCREEN_CENTER_X + side * 500f, SCREEN_CENTER_Y + side * 500f, 1f),
				fixtureViewport(), 20f, 4f, 4f, PingIcon.DEFAULT));
			assertEquals(SCREEN_CENTER_X + side * 14.1421f, diagonal.anchor().x, 1e-4f);
			assertEquals(SCREEN_CENTER_Y + side * 14.1421f, diagonal.anchor().y, 1e-4f);
			// On the diagonal the default icon projects one edge length (5 * 4),
			// and the whole 20-GUI-pixel width must start at the arrow tip.
			assertEquals(10f, diagonal.iconOffset(), 1e-4f);
		}
	}

	@Test
	void exactInsideFitMovesTheIconWithoutCrossingTheCrosshairOrCoveringTheArrow() {
		// The 15-pixel texture fits exactly before the 5-pixel arrow. Its old
		// center was 5; the only non-overlapping center inside the ring is 7.5.
		assertEquals(-12.5f, crosshairIconOffset(20f, 0f, 1.25f, 2f, PingIcon.TEXTURE), 1e-4f);
		assertEquals(7.56f, crosshairIconOffset(20f, 0f, 1.26f, 2f, PingIcon.TEXTURE), 1e-4f);

		// At 400% and far scale 2, the 32-pixel item and 10-pixel arrow fit
		// exactly at radius 42 on every cardinal bearing, even with float angles.
		for (float angle : List.of(0f, (float)Math.PI, (float)(Math.PI / 2.0), (float)(-Math.PI / 2.0))) {
			assertEquals(-26f, crosshairIconOffset(42f, angle, 2f, 4f, PingIcon.ITEM), 1e-4f);
			assertEquals(16f, crosshairIconOffset(41f, angle, 2f, 4f, PingIcon.ITEM), 1e-4f);
		}

		// A smaller footprint can still fit when even the old center crossed.
		assertEquals(-13.8128f, crosshairIconOffset(20f, 0f, 1.75f, 2f, PingIcon.DEFAULT), 1e-4f);

		// When the old icon is too close to the arrow instead, shift it inward
		// just enough for its outer edge to touch the back of the arrow.
		assertEquals(-19.5f, crosshairIconOffset(50f, 0f, 1.5f, 3f, PingIcon.ITEM), 1e-4f);
	}

	@Test
	void actualIconFootprintAndBearingDetermineInsideFit() {
		// 18.5 pixels are available behind the arrow. A flat 18-pixel texture
		// fits, while the 24-pixel item or a diagonal through the texture does not.
		assertEquals(-18f, crosshairIconOffset(26f, 0f, 1.5f, 3f, PingIcon.DEFAULT), 1e-4f);
		assertEquals(-17f, crosshairIconOffset(26f, 0f, 1.5f, 3f, PingIcon.TEXTURE), 1e-4f);
		assertEquals(12f, crosshairIconOffset(26f, 0f, 1.5f, 3f, PingIcon.ITEM), 1e-4f);
		assertEquals(12.7279f, crosshairIconOffset(26f, (float)(Math.PI / 4.0), 1.5f, 3f, PingIcon.TEXTURE), 1e-4f);
	}

	@Test
	void distanceScaleKeepsTheFarIconAtItsOldGapButMovesTheVeryNearIconOutside() {
		// At 200% the far marker has scale 1, while a very near marker can
		// exceed the configured size multiplier without changing the arrow.
		assertEquals(-12f, crosshairIconOffset(30f, 0f, 1f, 2f, PingIcon.DEFAULT), 1e-4f);
		assertEquals(21.2132f, crosshairIconOffset(30f, 0f, 6f, 2f, PingIcon.DEFAULT), 1e-4f);
	}

	@Test
	void screenEdgeKeepsTheLegacyScaledInwardOffset() {
		var placement = Objects.requireNonNull(layout(DirectionIndicatorPosition.SCREEN_EDGE,
			project(1f, 1f, 10f), fixtureViewport(), 20f, 4f, 4f, PingIcon.ITEM));
		assertEquals(-48f, placement.iconOffset(), 1e-4f);
	}

	@Test
	void unrepresentableIconOffsetsAreNotDrawable() {
		var target = new ScreenPos(SCREEN_CENTER_X + 500f, SCREEN_CENTER_Y, 1f);
		for (var position : List.of(DirectionIndicatorPosition.CROSSHAIR, DirectionIndicatorPosition.SCREEN_EDGE)) {
			for (float scale : List.of(Float.NaN, Float.POSITIVE_INFINITY, Float.MAX_VALUE)) {
				var placement = Objects.requireNonNull(layout(position, target, fixtureViewport(), 20f, scale, 4f, PingIcon.DEFAULT));
				assertFalse(Float.isFinite(placement.iconOffset()));
			}
		}
	}

	@Test
	void crosshairBehindCorrectsThePerspectiveMirror() {
		var behindRight = project(1f, 0f, 10f);

		assertTrue(behindRight.isBehindCamera());
		assertTrue(behindRight.x < SCREEN_CENTER_X);
		var rightPlacement = requireLayout(
			DirectionIndicatorPosition.CROSSHAIR, behindRight, fixtureViewport(), CROSSHAIR_RADIUS);
		assertEquals(0f, rightPlacement.angle(), 1e-5f);
		assertEquals(SCREEN_CENTER_X + CROSSHAIR_RADIUS, rightPlacement.anchor().x, 1e-4f);
		assertEquals(SCREEN_CENTER_Y, rightPlacement.anchor().y, 1e-4f);

		var behindDiagonal = project(1f, 1f, 10f);
		var diagonalPlacement = requireLayout(
			DirectionIndicatorPosition.CROSSHAIR, behindDiagonal, fixtureViewport(), CROSSHAIR_RADIUS);
		var offset = CROSSHAIR_RADIUS / (float)Math.sqrt(2.0);
		assertEquals((float)(-Math.PI / 4.0), diagonalPlacement.angle(), 1e-5f);
		assertEquals(SCREEN_CENTER_X + offset, diagonalPlacement.anchor().x, 1e-4f);
		assertEquals(SCREEN_CENTER_Y - offset, diagonalPlacement.anchor().y, 1e-4f);
	}

	@Test
	void zeroDepthKeepsItsUnmirroredBearingForBothIndicatorModes() {
		var rightBehind = project(1f, 0f, 0.5f);
		var rightOnPlane = project(1f, 0f, 0f);
		var rightFront = project(1f, 0f, -0.5f);
		var leftBehind = project(-1f, 0f, 0.5f);
		var leftOnPlane = project(-1f, 0f, 0f);
		var leftFront = project(-1f, 0f, -0.5f);

		assertTrue(rightBehind.depth < 0f);
		assertEquals(0f, rightOnPlane.depth, 0f);
		assertTrue(rightFront.depth > 0f);
		assertTrue(rightBehind.x < SCREEN_CENTER_X);
		assertTrue(rightOnPlane.x > SCREEN_CENTER_X);
		assertTrue(rightFront.x > SCREEN_CENTER_X);
		assertTrue(leftBehind.x > SCREEN_CENTER_X);
		assertTrue(leftOnPlane.x < SCREEN_CENTER_X);
		assertTrue(leftFront.x < SCREEN_CENTER_X);

		var right = List.of(rightBehind, rightOnPlane, rightFront);
		var left = List.of(leftBehind, leftOnPlane, leftFront);

		// Symmetric insets keep both the behind bearing center (the projection
		// center) and the forward bearing center (the safe-area center) equal so
		// this check isolates the depth-boundary mirror correction.
		for (var position : List.of(
			DirectionIndicatorPosition.SCREEN_EDGE,
			DirectionIndicatorPosition.CROSSHAIR)) {
			assertBearing(position, right, 0f);
			assertBearing(position, left, (float)Math.PI);
		}
	}

	@Test
	void fixtureBottomInsetFitsUnderTheFortyPercentCap() {
		var viewport = fixtureViewport();

		// 0.4 * 240 = 96, so the fixture's 60-pixel bottom inset is retained.
		assertEquals(5f, viewport.safeZoneTopLeft().x, 1e-5f);
		assertEquals(5f, viewport.safeZoneTopLeft().y, 1e-5f);
		assertEquals(422f, viewport.safeZoneBottomRight().x, 1e-5f);
		assertEquals(180f, viewport.safeZoneBottomRight().y, 1e-5f);
	}

	@Test
	void tinyViewportClampsHorizontalAndVerticalInsetsIndependently() {
		var viewport = DirectionIndicatorGeometry.viewport(100f, 51f, 60f, 60f, 60f, 60f);

		assertEquals(40f, viewport.safeZoneTopLeft().x, 1e-5f);
		assertEquals(20.4f, viewport.safeZoneTopLeft().y, 1e-5f);
		assertEquals(60f, viewport.safeZoneBottomRight().x, 1e-5f);
		assertEquals(30.6f, viewport.safeZoneBottomRight().y, 1e-5f);
	}

	@Test
	void oddViewportKeepsFractionalFortyPercentInsets() {
		var viewport = DirectionIndicatorGeometry.viewport(101f, 51f, 99f, 99f, 99f, 99f);

		assertEquals(40.4f, viewport.safeZoneTopLeft().x, 1e-4f);
		assertEquals(60.6f, viewport.safeZoneBottomRight().x, 1e-4f);
		assertEquals(20.4f, viewport.safeZoneTopLeft().y, 1e-4f);
		assertEquals(30.6f, viewport.safeZoneBottomRight().y, 1e-4f);
	}

	@Test
	void asymmetricInsetsClampPerSideWithoutChangingTheOtherSides() {
		var viewport = DirectionIndicatorGeometry.viewport(1000f, 400f, 450f, 50f, 5f, 300f);

		assertEquals(400f, viewport.safeZoneTopLeft().x, 1e-5f);
		assertEquals(5f, viewport.safeZoneTopLeft().y, 1e-5f);
		assertEquals(950f, viewport.safeZoneBottomRight().x, 1e-5f);
		assertEquals(240f, viewport.safeZoneBottomRight().y, 1e-5f);
	}

	@Test
	void perFrameViewportReflectsResizeWithoutReusingThePreviousRect() {
		var small = DirectionIndicatorGeometry.viewport(200f, 100f, 60f, 60f, 60f, 60f);
		assertEquals(60f, small.safeZoneTopLeft().x, 1e-5f);
		assertEquals(40f, small.safeZoneTopLeft().y, 1e-5f);
		assertEquals(140f, small.safeZoneBottomRight().x, 1e-5f);
		assertEquals(60f, small.safeZoneBottomRight().y, 1e-5f);

		var resized = DirectionIndicatorGeometry.viewport(400f, 200f, 60f, 60f, 60f, 60f);
		assertEquals(60f, resized.safeZoneTopLeft().x, 1e-5f);
		assertEquals(60f, resized.safeZoneTopLeft().y, 1e-5f);
		assertEquals(340f, resized.safeZoneBottomRight().x, 1e-5f);
		assertEquals(140f, resized.safeZoneBottomRight().y, 1e-5f);

		assertEquals(140f, small.safeZoneBottomRight().x, 1e-5f);
		assertEquals(60f, small.safeZoneBottomRight().y, 1e-5f);
	}

	@Test
	void edgePlacementUsesTheClampedBottomInsetOnATinyViewport() {
		var screen = new Vec2(200f, 100f);
		var viewport = DirectionIndicatorGeometry.viewport(200f, 100f, 5f, 5f, 5f, 60f);
		var projected = project(0f, -1f, 10f, screen);

		assertTrue(projected.isBehindCamera());
		assertEdgeLanding(projected, viewport, (float)(Math.PI / 2.0), 100f, 60f);
	}

	private static Viewport fixtureViewport() {
		return DirectionIndicatorGeometry.viewport(
			GUI_WIDTH, GUI_HEIGHT, SIDE_INSET, SIDE_INSET, TOP_INSET, FIXTURE_BOTTOM_INSET);
	}

	private static float crosshairIconOffset(float radius, float angle, float scale, float pingSize, PingIcon icon) {
		var target = new ScreenPos(SCREEN_CENTER_X + (float)(500 * Math.cos(angle)),
			SCREEN_CENTER_Y + (float)(500 * Math.sin(angle)), 1f);
		return Objects.requireNonNull(layout(
			DirectionIndicatorPosition.CROSSHAIR, target, fixtureViewport(), radius, scale, pingSize, icon)).iconOffset();
	}

	private static Viewport symmetricViewport() {
		return DirectionIndicatorGeometry.viewport(
			GUI_WIDTH, GUI_HEIGHT, SIDE_INSET, SIDE_INSET, TOP_INSET, TOP_INSET);
	}

	private static void assertBearing(
		DirectionIndicatorPosition position,
		List<ScreenPos> samples,
		float expectedAngle) {
		for (var sample : samples) {
			var placement = requireLayout(position, sample, symmetricViewport(), CROSSHAIR_RADIUS);
			assertEquals(expectedAngle, placement.angle(), 1e-5f,
				position + " depth=" + sample.depth);
		}
	}

	private static void assertEdgeLanding(
		ScreenPos screenPos,
		Viewport viewport,
		float expectedAngle,
		float expectedX,
		float expectedY) {
		var placement = requireLayout(
			DirectionIndicatorPosition.SCREEN_EDGE, screenPos, viewport, 0f);

		assertEquals(expectedAngle, placement.angle(), 1e-5f);
		assertEquals(expectedX, placement.anchor().x, 1e-3f);
		assertEquals(expectedY, placement.anchor().y, 1e-3f);
	}

	private static Layout requireLayout(DirectionIndicatorPosition position, ScreenPos screenPos, Viewport viewport, float radius) {
		return Objects.requireNonNull(layout(position, screenPos, viewport, radius));
	}

	private static @Nullable Layout layout(DirectionIndicatorPosition position, ScreenPos screenPos, Viewport viewport, float radius) {
		return layout(position, screenPos, viewport, radius, 1f, 1f, PingIcon.DEFAULT);
	}

	private static @Nullable Layout layout(DirectionIndicatorPosition position, ScreenPos screenPos, Viewport viewport,
		float radius, float iconScale, float pingSize, PingIcon icon) {
		var clip = DirectionIndicatorGeometry.crosshairClip(viewport.screenSize().x, viewport.screenSize().y);
		return DirectionIndicatorGeometry.layoutIfRequired(position, screenPos, viewport, clip, radius, iconScale, pingSize, icon);
	}

	private static ScreenPos project(float x, float y, float z) {
		return project(x, y, z, SCREEN);
	}

	private static ScreenPos project(float x, float y, float z, Vec2 screen) {
		var projection = new Matrix4f().perspective((float)Math.toRadians(FOV_DEGREES),
			screen.x / screen.y, 0.05f, 512f);
		var clip = projection.transform(new Vector4f(x, y, z, 1f));
		var depth = clip.w;

		if (depth != 0f) {
			clip.div(depth);
		}

		return new ScreenPos(
			screen.x * (0.5f + clip.x * 0.5f),
			screen.y * (0.5f - clip.y * 0.5f),
			depth);
	}
}
