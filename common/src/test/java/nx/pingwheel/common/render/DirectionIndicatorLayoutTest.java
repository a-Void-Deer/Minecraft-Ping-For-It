package nx.pingwheel.common.render;

import java.util.Objects;

import com.mojang.blaze3d.vertex.PoseStack;
import nx.pingwheel.common.math.ScreenPos;
import nx.pingwheel.common.render.DirectionIndicatorGeometry.CrosshairClip;
import nx.pingwheel.common.render.DirectionIndicatorGeometry.Layout;
import nx.pingwheel.common.render.DirectionIndicatorGeometry.Viewport;
import nx.pingwheel.common.render.DrawContext.PingIcon;
import org.jetbrains.annotations.NotNullByDefault;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static nx.pingwheel.common.config.DirectionIndicatorPosition.CROSSHAIR;
import static nx.pingwheel.common.config.DirectionIndicatorPosition.OFF;
import static nx.pingwheel.common.config.DirectionIndicatorPosition.SCREEN_EDGE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Tests the headless layout consumed by the renderer, not framebuffer or scissor state. */
@NotNullByDefault
class DirectionIndicatorLayoutTest {

	private static final float TOLERANCE = 1e-4f;

	@Test
	void actualLogicalClipShrinksAllSidesWithoutMovingTheOddProjectionCenter() {
		var clip = DirectionIndicatorGeometry.crosshairClip(240.25, 160.25);
		assertEquals(new CrosshairClip(20, 20, 220, 140), clip);
		// The rounded-up projection center is (120.5, 80.5), not the clip center (120, 80).
		var viewport = viewport(241, 161);

		var right = crosshair(viewport, clip, 1f, 0f, 500f, 2f, 4f, PingIcon.ITEM);
		var left = crosshair(viewport, clip, -1f, 0f, 500f, 2f, 4f, PingIcon.ITEM);
		var down = crosshair(viewport, clip, 0f, 1f, 500f, 2f, 4f, PingIcon.ITEM);
		var up = crosshair(viewport, clip, 0f, -1f, 500f, 2f, 4f, PingIcon.ITEM);

		assertAnchor(right, 220f, 80.5f);
		assertAnchor(left, 20f, 80.5f);
		assertAnchor(down, 120.5f, 140f);
		assertAnchor(up, 120.5f, 20f);
	}

	@Test
	void shrinkingTheOuterBranchAccountsForEachIconsActualFootprint() {
		var viewport = viewport(170, 240);
		var clip = DirectionIndicatorGeometry.crosshairClip(170, 240);
		// All three start on the outside branch at radius 38. The right-side
		// space from the center is 65; each icon needs its full horizontal width.
		var diamond = crosshair(viewport, clip, 1f, 0f, 38f, 4f, 4f, PingIcon.DEFAULT);
		assertAnchor(diamond, 150f - 20f * (float)Math.sqrt(2), 120f);
		assertEquals(10f * Math.sqrt(2), diamond.iconOffset(), TOLERANCE);

		var texture = crosshair(viewport, clip, 1f, 0f, 38f, 4f, 4f, PingIcon.TEXTURE);
		assertAnchor(texture, 150f - 48f, 120f);
		assertEquals(24f, texture.iconOffset(), TOLERANCE);

		var item = crosshair(viewport, clip, 1f, 0f, 38f, 4f, 4f, PingIcon.ITEM);
		assertAnchor(item, 150f - 64f, 120f);
		assertEquals(32f, item.iconOffset(), TOLERANCE);
	}

	@Test
	void aDiagonalFitUsesTheRotatedArrowCornersAndKeepsTheBearing() {
		var layout = crosshair(viewport(90, 90), DirectionIndicatorGeometry.crosshairClip(90, 90),
			1f, 1f, 500f, 1f, 4f, PingIcon.DEFAULT);

		assertEquals(Math.PI / 4, layout.angle(), TOLERANCE);
		// The 10-pixel arrow's front edge extends by 5 / sqrt(2) on each GUI axis.
		assertAnchor(layout, 70f - (float)(5 / Math.sqrt(2)), 70f - (float)(5 / Math.sqrt(2)));
		assertEquals(-12.5f, layout.iconOffset(), TOLERANCE);
	}

	@Test
	void aDiagonalIconUsesScreenAxisExtentsRatherThanItsBearingWidth() {
		var layout = crosshair(viewport(160, 240), DirectionIndicatorGeometry.crosshairClip(160, 240),
			1f, 1f, 70f, 4f, 4f, PingIcon.TEXTURE);

		// Outside placement adds a bearing half-width of 24 * sqrt(2) pixels.
		// Horizontally the square needs only 24 pixels from its center to the clip edge.
		assertEquals(24 * Math.sqrt(2), layout.iconOffset(), TOLERANCE);
		assertAnchor(layout, 92f, 132f);
	}

	@Test
	void theLargerOfTwoDisjointFittingRangesIsUsedOnlyIfItIsWithinTheRequest() {
		var viewport = viewport(200, 240);
		var clip = DirectionIndicatorGeometry.crosshairClip(200, 240);
		var betweenRanges = crosshair(viewport, clip, 1f, 0f, 70f, 4f, 4f, PingIcon.ITEM);
		var beyondBoth = crosshair(viewport, clip, 1f, 0f, 100f, 4f, 4f, PingIcon.ITEM);

		// Relative to the crosshair: r <= 16 fits the outward item; 74 <= r <= 80 fits it inward.
		assertAnchor(betweenRanges, 116f, 120f);
		assertEquals(32f, betweenRanges.iconOffset(), TOLERANCE);
		assertAnchor(beyondBoth, 180f, 120f);
		assertEquals(-48f, beyondBoth.iconOffset(), TOLERANCE);
	}

	@Test
	void bothRequestedAndReducedRadiiHonorTheOriginalTangencyRule() {
		var viewport = viewport(200, 240);
		var clip = DirectionIndicatorGeometry.crosshairClip(200, 240);
		var twoUlpsBelow = Math.nextDown(Math.nextDown(74f));
		var tangent = crosshair(viewport, clip, 1f, 0f, twoUlpsBelow, 4f, 4f, PingIcon.ITEM);
		var outside = crosshair(viewport, clip, 1f, 0f, Math.nextDown(twoUlpsBelow), 4f, 4f, PingIcon.ITEM);

		assertAnchor(tangent, 100f + twoUlpsBelow, 120f);
		assertEquals(-42f, tangent.iconOffset(), TOLERANCE);
		assertAnchor(outside, 116f, 120f);
		assertEquals(32f, outside.iconOffset(), TOLERANCE);

		// A 32-pixel item plus a 10-pixel arrow exactly fits the 42-pixel radius.
		// The float cardinal bearing should not cause a jump to the smaller outer branch.
		var reduced = crosshair(viewport(124, 124), DirectionIndicatorGeometry.crosshairClip(124, 124),
			0f, -1f, 50f, 2f, 4f, PingIcon.ITEM);
		assertAnchor(reduced, 62f, 20f);
		assertEquals(-26f, reduced.iconOffset(), TOLERANCE);
	}

	@Test
	void leftFacingArrowAndHeightTangentTextureBothFitAtTheInwardSwitch() {
		var clip = DirectionIndicatorGeometry.crosshairClip(103, 64);
		var layout = Objects.requireNonNull(DirectionIndicatorGeometry.layoutIfRequired(CROSSHAIR,
			new ScreenPos(-948.5f, 32f, 1f), viewport(103, 64), clip, 100f, 2f, 3f, PingIcon.TEXTURE));

		assertTextureAndArrowVerticesFit(layout, clip, 2f, 3f);
		assertAnchor(layout, 20f, 32f);
		assertEquals(-19.5f, layout.iconOffset(), TOLERANCE);
	}

	@Test
	void boundaryRecoveryDoesNotTreatAClipOneGuiPixelTooShortAsAFullFit() {
		var clip = DirectionIndicatorGeometry.crosshairClip(103, 63);
		var layout = Objects.requireNonNull(DirectionIndicatorGeometry.layoutIfRequired(CROSSHAIR,
			new ScreenPos(-948.5f, 31.5f, 1f), viewport(103, 63), clip, 100f, 2f, 3f, PingIcon.TEXTURE));

		// No 24px-high texture fits the 23px-high clip, regardless of placement.
		// Keep the full arrow and its original offset rule for the clippable icon.
		assertAnchor(layout, 20f, 31.5f);
		assertEquals(12f, layout.iconOffset(), TOLERANCE);
	}

	@Test
	void farthestUpwardPoseFitsAfterTheNegativeDepthMirrorAndFractionalGuiScale() {
		var clip = DirectionIndicatorGeometry.crosshairClip(863 / 2.0, 977 / 2.0);
		var layout = Objects.requireNonNull(DirectionIndicatorGeometry.layoutIfRequired(CROSSHAIR,
			new ScreenPos(216f, 2244.5f, -0.00002f), viewport(432, 489), clip,
			500f, 18.425001f, 1.36f, PingIcon.TEXTURE));

		assertTextureAndArrowVerticesFit(layout, clip, 18.425001f, 1.36f);
		assertAnchor(layout, 216f, 20f);
		assertEquals(-Math.PI / 2, layout.angle(), TOLERANCE);
		assertEquals(-113.95f, layout.iconOffset(), TOLERANCE);
	}

	@Test
	void aQuantizedArrowAnchorCanReachTheInwardSwitchBeyondOneRadiusUlp() {
		var clip = DirectionIndicatorGeometry.crosshairClip(320, 108);
		var iconScale = Float.intBitsToFloat(0x40000003);
		var target = new ScreenPos(160f, 1054f, 1f);
		var viewport = viewport(320, 108);
		var layout = Objects.requireNonNull(DirectionIndicatorGeometry.layoutIfRequired(CROSSHAIR,
			target, viewport, clip, 100f, iconScale, 4f, PingIcon.TEXTURE));

		assertTextureAndArrowVerticesFit(layout, clip, iconScale, 4f);
		assertAnchor(layout, 160f, 88f);
		assertEquals(-22.000002f, layout.iconOffset());

		// The same visible arrow anchor does not authorize an inward switch at a
		// radius above the request, even by less than a single GUI-coordinate ULP.
		var capped = Objects.requireNonNull(DirectionIndicatorGeometry.layoutIfRequired(CROSSHAIR,
			target, viewport, clip, 34f, iconScale, 4f, PingIcon.TEXTURE));
		assertTextureAndArrowVerticesFit(capped, clip, iconScale, 4f);
		assertAnchor(capped, 160f, 64f);
		assertEquals(12f, capped.iconOffset(), TOLERANCE);
	}

	@Test
	void impossibleIconFitKeepsTheFullArrowAndUnchangedOuterIconScaleForClipping() {
		var layout = crosshair(viewport(120, 100), DirectionIndicatorGeometry.crosshairClip(120, 100),
			1f, 0f, 500f, 100f, 4f, PingIcon.ITEM);

		assertAnchor(layout, 100f, 50f);
		assertEquals(800f, layout.iconOffset(), TOLERANCE);
	}

	@Test
	void movingFarEnoughInwardToFitTheIconMustNotPushTheArrowTailOutside() {
		var layout = crosshair(viewport(56, 240), DirectionIndicatorGeometry.crosshairClip(56, 240),
			3f, 4f, 20f, 1.3f, 4f, PingIcon.DEFAULT);

		// The outer diamond fits at r < 2, but that would put the arrow's back
		// left corner past x = 20. Keep the arrow at r = 6 2/3 and clip the icon.
		assertAnchor(layout, 32f, 120f + 16f / 3f);
		assertEquals(2 * Math.sqrt(2) * 1.3, layout.iconOffset(), TOLERANCE);
	}

	@Test
	void impossibleFullArrowFitKeepsOnlyTheTipInTheClipWithoutFittingAFalseHeadOnlyRange() {
		var layout = crosshair(viewport(52, 240), DirectionIndicatorGeometry.crosshairClip(52, 240),
			3f, 4f, 20f, 2f, 4f, PingIcon.ITEM);

		// The head's right corner requires r <= 3 1/3; the tail's left corner
		// requires r >= 6 2/3. Neither can be fixed by sliding a 14px-wide
		// rotated arrow across the 12px-wide clip. The tip is fine at r = 10.
		assertAnchor(layout, 32f, 128f);
		assertEquals(22.4f, layout.iconOffset(), TOLERANCE);
	}

	@Test
	void unrepresentableDistanceScaleStillFitsTheArrowAndSkipsTheIcon() {
		var viewport = viewport(120, 100);
		var clip = DirectionIndicatorGeometry.crosshairClip(120, 100);
		var atCamera = crosshair(viewport, clip, 0f, -1f, 500f, Float.POSITIVE_INFINITY, 4f, PingIcon.ITEM);
		var tooLarge = crosshair(viewport, clip, 0f, -1f, 500f, Float.MAX_VALUE, 4f, PingIcon.ITEM);

		assertAnchor(atCamera, 60f, 20f);
		assertTrue(Float.isNaN(atCamera.iconOffset()));
		assertAnchor(tooLarge, 60f, 20f);
		assertFalse(Float.isFinite(tooLarge.iconOffset()));
	}

	@Test
	void onePixelClipStillUsesTheProjectionCenterButZeroAreaSuppressesCrosshair() {
		var viewport = viewport(42, 100);
		var target = new ScreenPos(500f, 50f, 1f);
		var onePixel = DirectionIndicatorGeometry.crosshairClip(41.25, 100);
		var empty = DirectionIndicatorGeometry.crosshairClip(40.75, 100);

		assertFalse(onePixel.isEmpty());
		assertAnchor(crosshair(viewport, onePixel, 1f, 0f, 30f, 4f, 4f, PingIcon.ITEM), 21f, 50f);
		assertTrue(empty.isEmpty());
		assertTrue(DirectionIndicatorGeometry.crosshairClip(100, 40.75).isEmpty());
		assertNull(DirectionIndicatorGeometry.layoutIfRequired(CROSSHAIR,
			target, viewport, empty, 30f, 4f, 4f, PingIcon.ITEM));
	}

	@Test
	void recomputingTheLogicalViewportAtAnotherGuiScaleCanShrinkAndThenRestoreTheSameRadius() {
		var wideClip = DirectionIndicatorGeometry.crosshairClip(2161 / 2.0, 1601 / 2.0);
		var narrowClip = DirectionIndicatorGeometry.crosshairClip(2161 / 4.0, 1601 / 4.0);
		var first = crosshair(viewport(1081, 801), wideClip, 1f, 0f, 500f, 2f, 4f, PingIcon.ITEM);
		var shrunk = crosshair(viewport(541, 401), narrowClip, 1f, 0f, 500f, 2f, 4f, PingIcon.ITEM);
		var restored = crosshair(viewport(1081, 801), wideClip, 1f, 0f, 500f, 2f, 4f, PingIcon.ITEM);

		assertAnchor(first, 1040.5f, 400.5f);
		assertAnchor(shrunk, 520f, 200.5f);
		assertAnchor(restored, 1040.5f, 400.5f);
	}

	@Test
	void crosshairStillUsesCompleteViewportAndSeparatesMirroredAndUndividedTargets() {
		var viewport = viewport(200, 100);
		var clip = DirectionIndicatorGeometry.crosshairClip(200, 100);
		assertNull(DirectionIndicatorGeometry.layoutIfRequired(CROSSHAIR,
			new ScreenPos(200f, 50f, 1f), viewport, clip, 500f, 1f, 1f, PingIcon.DEFAULT));
		var mirroredRight = Objects.requireNonNull(DirectionIndicatorGeometry.layoutIfRequired(CROSSHAIR,
			new ScreenPos(80f, 50f, -1f), viewport, clip, 500f, 1f, 1f, PingIcon.DEFAULT));
		var undividedLeft = Objects.requireNonNull(DirectionIndicatorGeometry.layoutIfRequired(CROSSHAIR,
			new ScreenPos(80f, 50f, 0f), viewport, clip, 500f, 1f, 1f, PingIcon.DEFAULT));
		assertAnchor(mirroredRight, 180f, 50f);
		assertAnchor(undividedLeft, 20f, 50f);
	}

	@Test
	void offAndScreenEdgeIgnoreCrosshairClipAndRadiusConstraints() {
		var viewport = DirectionIndicatorGeometry.viewport(200, 100, 5, 5, 5, 60);
		var emptyCrosshair = DirectionIndicatorGeometry.crosshairClip(38, 38);
		var zeroDepth = new ScreenPos(100f, 80f, 0f);

		assertNull(DirectionIndicatorGeometry.layoutIfRequired(OFF,
			zeroDepth, viewport, emptyCrosshair, 500f, 4f, 4f, PingIcon.ITEM));
		var edge = Objects.requireNonNull(DirectionIndicatorGeometry.layoutIfRequired(SCREEN_EDGE,
			zeroDepth, viewport, emptyCrosshair, 500f, 4f, 4f, PingIcon.ITEM));
		assertAnchor(edge, 100f, 60f);
		assertEquals(-48f, edge.iconOffset(), TOLERANCE);
	}

	private static Viewport viewport(float width, float height) {
		return DirectionIndicatorGeometry.viewport(width, height, 40, 5, 10, 60);
	}

	private static Layout crosshair(Viewport viewport, CrosshairClip clip, float dx, float dy,
		float radius, float iconScale, float pingSize, PingIcon icon) {
		var target = new ScreenPos(viewport.screenSize().x * 0.5f + 1000f * dx,
			viewport.screenSize().y * 0.5f + 1000f * dy, 1f);
		return Objects.requireNonNull(DirectionIndicatorGeometry.layoutIfRequired(CROSSHAIR,
			target, viewport, clip, radius, iconScale, pingSize, icon));
	}

	private static void assertAnchor(Layout layout, float x, float y) {
		assertEquals(x, layout.anchor().x, TOLERANCE);
		assertEquals(y, layout.anchor().y, TOLERANCE);
	}

	/** Checks actual float pose transforms of all eight textured-quad vertices. */
	private static void assertTextureAndArrowVerticesFit(Layout layout, CrosshairClip clip, float iconScale, float pingSize) {
		var pose = new PoseStack();
		pose.translate(layout.anchor().x, layout.anchor().y, 0f);
		pose.pushPose();
		pose.translate(Math.cos(layout.angle()) * layout.iconOffset(), Math.sin(layout.angle()) * layout.iconOffset(), 0);
		pose.scale(iconScale, iconScale, 1f);
		assertCornersInClip(pose.last().pose(), clip, 6, "texture", layout);
		pose.popPose();

		pose.mulPose(new Matrix4f().rotateZ(layout.angle()));
		pose.scale(pingSize, pingSize, 1f);
		pose.scale(0.25f, 0.25f, 1f);
		pose.translate(-5f, 0f, 0f);
		assertCornersInClip(pose.last().pose(), clip, 5, "arrow", layout);
	}

	private static void assertCornersInClip(Matrix4f transform, CrosshairClip clip, int halfSide, String quad, Layout layout) {
		for (int x = -halfSide; x <= halfSide; x += 2 * halfSide) {
			for (int y = -halfSide; y <= halfSide; y += 2 * halfSide) {
				var corner = transform.transformPosition(x, y, 0f, new Vector3f());
				assertTrue(corner.x >= clip.left() && corner.x <= clip.right()
					&& corner.y >= clip.top() && corner.y <= clip.bottom(),
					() -> quad + " corner " + corner + " outside " + clip + " for " + layout);
			}
		}
	}
}
