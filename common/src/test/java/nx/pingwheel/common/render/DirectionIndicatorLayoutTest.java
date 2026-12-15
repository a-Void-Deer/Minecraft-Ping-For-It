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

		var right = crosshair(viewport, clip, 1f, 0f, 500f, 2f, 4f, PingIcon.ITEM_WITH_BACKPLATE);
		var left = crosshair(viewport, clip, -1f, 0f, 500f, 2f, 4f, PingIcon.ITEM_WITH_BACKPLATE);
		var down = crosshair(viewport, clip, 0f, 1f, 500f, 2f, 4f, PingIcon.ITEM_WITH_BACKPLATE);
		var up = crosshair(viewport, clip, 0f, -1f, 500f, 2f, 4f, PingIcon.ITEM_WITH_BACKPLATE);

		// At unit arrow scale the rim is one GUI pixel ahead of each cardinal tip.
		assertAnchor(right, 219f, 80.5f);
		assertAnchor(left, 21f, 80.5f);
		assertAnchor(down, 120.5f, 139f);
		assertAnchor(up, 120.5f, 21f);
	}

	@Test
	void shrinkingTheOuterBranchAccountsForEachIconsActualFootprint() {
		var viewport = viewport(190, 240);
		var clip = DirectionIndicatorGeometry.crosshairClip(190, 240);
		// All icons start on the outside branch at radius 38. The right-side
		// space is 75: one pixel of front rim plus each icon's full footprint.
		var diamondHalfWidth = 3.5 * 4 * Math.sqrt(2);
		var diamond = crosshair(viewport, clip, 1f, 0f, 38f, 4f, 4f, PingIcon.DEFAULT);
		assertAnchor(diamond, (float)(170 - 1 - 2 * diamondHalfWidth), 120f);
		assertEquals(1 + diamondHalfWidth, diamond.iconOffset(), TOLERANCE);

		var texture = crosshair(viewport, clip, 1f, 0f, 38f, 4f, 4f, PingIcon.TEXTURE);
		assertAnchor(texture, 170 - 1 - 48, 120f);
		assertEquals(1 + 24, texture.iconOffset(), TOLERANCE);

		var item = crosshair(viewport, clip, 1f, 0f, 38f, 4f, 4f, PingIcon.ITEM_WITH_BACKPLATE);
		assertAnchor(item, 170 - 1 - 72, 120f);
		assertEquals(1 + 36, item.iconOffset(), TOLERANCE);

		var unbackedItem = crosshair(viewport, clip, 1f, 0f, 38f, 4f, 4f, PingIcon.ITEM);
		assertAnchor(unbackedItem, 170 - 1 - 64, 120f);
		assertEquals(1 + 32, unbackedItem.iconOffset(), TOLERANCE);
	}

	@Test
	void aDiagonalFitUsesTheRotatedArrowCornersAndKeepsTheBearing() {
		var layout = crosshair(viewport(90, 90), DirectionIndicatorGeometry.crosshairClip(90, 90),
			1f, 1f, 500f, 1f, 4f, PingIcon.DEFAULT);

		assertEquals(Math.PI / 4, layout.angle(), TOLERANCE);
		// At 45 degrees the front corners (1, +/-6), at unit arrow scale, project
		// (1 + 6) / sqrt(2) ahead on the respective screen axes.
		var limit = 70f - (float)(7 / Math.sqrt(2));
		assertAnchor(layout, limit, limit);
		// The bearing follows the diamond's local axis, so its reach toward the
		// tail is 3.5px and the inward gap must clear the 11px arrow setback.
		assertEquals(-(11f + 3.5f), layout.iconOffset(), TOLERANCE);
	}

	@Test
	void aDiagonalIconUsesScreenAxisExtentsRatherThanItsBearingWidth() {
		var layout = crosshair(viewport(160, 240), DirectionIndicatorGeometry.crosshairClip(160, 240),
			1f, 1f, 70f, 4f, 4f, PingIcon.TEXTURE);

		// Outside placement adds one pixel of front rim and a bearing half-width
		// of 24 * sqrt(2) pixels.
		// Horizontally the square needs only 24 pixels from its center to the clip edge.
		assertEquals(1 + 24 * Math.sqrt(2), layout.iconOffset(), TOLERANCE);
		var frontX = (float)(1 / Math.sqrt(2));
		assertAnchor(layout, 92f - frontX, 132f - frontX);
	}

	@Test
	void theLargerOfTwoDisjointFittingRangesIsUsedOnlyIfItIsWithinTheRequest() {
		var viewport = viewport(216, 240);
		var clip = DirectionIndicatorGeometry.crosshairClip(216, 240);
		var betweenRanges = crosshair(viewport, clip, 1f, 0f, 70f, 4f, 4f, PingIcon.ITEM_WITH_BACKPLATE);
		var beyondBoth = crosshair(viewport, clip, 1f, 0f, 100f, 4f, 4f, PingIcon.ITEM_WITH_BACKPLATE);

		// Right-side space is 88. Outside needs 1 + 72 beyond r; inside needs
		// at least 11 + 72 behind r and 1 ahead, giving separated [0, 15] and [83, 87] ranges.
		assertAnchor(betweenRanges, 123f, 120f);
		assertEquals(37f, betweenRanges.iconOffset(), TOLERANCE);
		assertAnchor(beyondBoth, 195f, 120f);
		assertEquals(-48f, beyondBoth.iconOffset(), TOLERANCE);
	}

	@Test
	void bothRequestedAndReducedRadiiHonorTheOriginalTangencyRule() {
		var viewport = viewport(216, 240);
		var clip = DirectionIndicatorGeometry.crosshairClip(216, 240);
		var twoUlpsBelow = Math.nextDown(Math.nextDown(83f)); // 72px item plus 11px arrow setback.
		var tangent = crosshair(viewport, clip, 1f, 0f, twoUlpsBelow, 4f, 4f, PingIcon.ITEM_WITH_BACKPLATE);
		var outside = crosshair(viewport, clip, 1f, 0f, Math.nextDown(twoUlpsBelow), 4f, 4f, PingIcon.ITEM_WITH_BACKPLATE);

		assertEquals(108f + twoUlpsBelow, tangent.anchor().x);
		assertEquals(120f, tangent.anchor().y);
		// Share the subpixel shortfall equally between the crosshair and the arrow tail.
		assertEquals(-47f + (83f - twoUlpsBelow) / 2f, tangent.iconOffset());
		assertAnchor(outside, 123f, 120f);
		assertEquals(37f, outside.iconOffset(), TOLERANCE);

		// A 36-pixel item plus the 11 pixels behind the arrow tip exactly fit r = 47;
		// the single pixel ahead of the tip uses the remaining space up to the clip.
		// The float cardinal bearing should not cause a jump to the smaller outer branch.
		var reduced = crosshair(viewport(136, 136), DirectionIndicatorGeometry.crosshairClip(136, 136),
			0f, -1f, 50f, 2f, 4f, PingIcon.ITEM_WITH_BACKPLATE);
		assertAnchor(reduced, 68f, 21f);
		assertEquals(-29f, reduced.iconOffset(), TOLERANCE);
	}

	@Test
	void leftFacingArrowAndHeightTangentTextureBothFitAtTheInwardSwitch() {
		// From x = 53 to x = 20 there is exactly room for a 24px texture and
		// a 12-local-unit arrow at scale 3/4, including both ends of its rim.
		var clip = DirectionIndicatorGeometry.crosshairClip(106, 64);
		var layout = Objects.requireNonNull(DirectionIndicatorGeometry.layoutIfRequired(CROSSHAIR,
			new ScreenPos(-947f, 32f, 1f), viewport(106, 64), clip, 100f, 2f, 3f, PingIcon.TEXTURE));

		assertTextureAndArrowVerticesFit(layout, clip, 2f, 3f, 6f);
		assertAnchor(layout, 20.75f, 32f);
		assertEquals(-20.25f, layout.iconOffset(), TOLERANCE);
	}

	@Test
	void boundaryRecoveryDoesNotTreatAClipOneGuiPixelTooShortAsAFullFit() {
		var tangentClip = DirectionIndicatorGeometry.crosshairClip(105, 64);
		var tangent = crosshair(viewport(105, 64), tangentClip, 1f, 0f, 100f, 2f, 3f, PingIcon.TEXTURE);
		assertTextureAndArrowVerticesFit(tangent, tangentClip, 2f, 3f, 6f);
		assertAnchor(tangent, 85f - 0.75f - 24f, 32f);

		var clip = DirectionIndicatorGeometry.crosshairClip(105, 63);
		var layout = crosshair(viewport(105, 63), clip, 1f, 0f, 100f, 2f, 3f, PingIcon.TEXTURE);
		// The 32.5px toward the right edge cannot fit a 33px inward group. Retract
		// for the outward group only if its 24px height fits; a 23px clip must
		// instead keep the arrow at its outermost fitting position.
		assertArrowVerticesFit(layout, clip, 3f, 6f);
		assertAnchor(layout, 84.25f, 31.5f);
		assertEquals(12.75f, layout.iconOffset(), TOLERANCE);
	}

	@Test
	void farthestUpwardPoseFitsAfterTheNegativeDepthMirrorAndFractionalGuiScale() {
		var clip = DirectionIndicatorGeometry.crosshairClip(863 / 2.0, 977 / 2.0);
		var iconScale = 18.341667f;
		var layout = Objects.requireNonNull(DirectionIndicatorGeometry.layoutIfRequired(CROSSHAIR,
			new ScreenPos(216f, 2244.5f, -0.00002f), viewport(432, 489), clip,
			500f, iconScale, 1.36f, PingIcon.TEXTURE, 2.0));

		// The half-GUI-pixel rim (one framebuffer pixel) puts the tip at y = 20.5.
		// The 3.4px body plus 0.5px rear rim and 220.1px texture use the remaining 224px radius.
		assertTextureAndArrowVerticesFit(layout, clip, iconScale, 1.36f, 5 + 0.5f / (1.36f * 0.25f));
		assertAnchor(layout, 216f, 20.5f);
		assertEquals(-Math.PI / 2, layout.angle(), TOLERANCE);
		assertEquals(-(3.9f + 110.05f), layout.iconOffset(), TOLERANCE);
	}

	@Test
	void aQuantizedArrowAnchorCanReachTheInwardSwitchBeyondOneRadiusUlp() {
		var clip = DirectionIndicatorGeometry.crosshairClip(320, 104);
		var iconScale = 1.6666671f;
		var target = new ScreenPos(160f, 1052f, 1f);
		var viewport = viewport(320, 104);
		var layout = Objects.requireNonNull(DirectionIndicatorGeometry.layoutIfRequired(CROSSHAIR,
			target, viewport, clip, 100f, iconScale, 4f, PingIcon.TEXTURE));

		// y = 83 (front rim at 84) is the rounded anchor for r = 31 and its
		// next two floats. The 11px setback plus the texture's bearing width
		// exceed 31 by just over three radius ULPs; only the last float is tangent.
		assertTextureAndArrowVerticesFit(layout, clip, iconScale, 4f, 6f);
		assertEquals(83f, layout.anchor().y);
		assertEquals(-21f, layout.iconOffset(), TOLERANCE);

		// The same visible arrow anchor does not authorize an inward switch at a
		// radius above the request, even by less than a single GUI-coordinate ULP.
		var capped = Objects.requireNonNull(DirectionIndicatorGeometry.layoutIfRequired(CROSSHAIR,
			target, viewport, clip, Math.nextUp(31f), iconScale, 4f, PingIcon.TEXTURE));
		assertTextureAndArrowVerticesFit(capped, clip, iconScale, 4f, 6f);
		assertAnchor(capped, 160f, 84f - 1f - 12f * iconScale);
		assertEquals(1f + 6f * iconScale, capped.iconOffset(), TOLERANCE);
	}

	@Test
	void impossibleIconFitKeepsTheFullArrowAndUnchangedOuterIconScaleForClipping() {
		var clip = DirectionIndicatorGeometry.crosshairClip(120, 100);
		var layout = crosshair(viewport(120, 100), clip, 1f, 0f, 500f, 100f, 4f, PingIcon.ITEM_WITH_BACKPLATE);

		assertArrowVerticesFit(layout, clip, 4f, 6f);
		assertAnchor(layout, 99f, 50f);
		assertEquals(901f, layout.iconOffset(), TOLERANCE);
	}

	@Test
	void movingFarEnoughInwardToFitTheIconMustNotPushTheArrowTailOutside() {
		var clip = DirectionIndicatorGeometry.crosshairClip(58, 240);
		var layout = crosshair(viewport(58, 240), clip, 3f, 4f, 20f, 1f, 4f, PingIcon.DEFAULT);

		// The rotated arrow spans [-11.4, 5.4] relative to the tip on X, so
		// [20, 38] admits 4 <= r <= 6. The outward diamond's rightmost point is
		// 29 + .6(r + 1 + .8 * 3.5 sqrt(2)) + 3.5 sqrt(2); it fits only at r < 2.
		assertArrowVerticesFit(layout, clip, 4f, 6f);
		assertAnchor(layout, 32.6f, 124.8f);
		assertEquals(1 + 0.8 * 3.5 * Math.sqrt(2), layout.iconOffset(), TOLERANCE);
	}

	@Test
	void impossibleFullArrowFitKeepsOnlyTheTipInTheClipWithoutFittingAFalseHeadOnlyRange() {
		var layout = crosshair(viewport(52, 240), DirectionIndicatorGeometry.crosshairClip(52, 240),
			3f, 4f, 20f, 2f, 4f, PingIcon.ITEM_WITH_BACKPLATE);

		// The right corner requires r <= 1; the left corner requires r >= 9.
		// The backed item's projected 25.2px half-width cannot fit a 12px clip.
		// The tip fits at r = 10.
		assertAnchor(layout, 32f, 128f);
		assertEquals(1 + 18 * (0.6 + 0.8), layout.iconOffset(), TOLERANCE);
	}

	@Test
	void unrepresentableDistanceScaleStillFitsTheArrowAndSkipsTheIcon() {
		var viewport = viewport(120, 100);
		var clip = DirectionIndicatorGeometry.crosshairClip(120, 100);
		var atCamera = crosshair(viewport, clip, 0f, -1f, 500f, Float.POSITIVE_INFINITY, 4f, PingIcon.ITEM_WITH_BACKPLATE);
		var tooLarge = crosshair(viewport, clip, 0f, -1f, 500f, Float.MAX_VALUE, 4f, PingIcon.ITEM_WITH_BACKPLATE);

		assertAnchor(atCamera, 60f, 21f);
		assertTrue(Float.isNaN(atCamera.iconOffset()));
		assertAnchor(tooLarge, 60f, 21f);
		assertFalse(Float.isFinite(tooLarge.iconOffset()));
	}

	@Test
	void onePixelClipStillUsesTheProjectionCenterButZeroAreaSuppressesCrosshair() {
		var viewport = viewport(42, 100);
		var target = new ScreenPos(500f, 50f, 1f);
		var onePixel = DirectionIndicatorGeometry.crosshairClip(41.25, 100);
		var empty = DirectionIndicatorGeometry.crosshairClip(40.75, 100);

		assertFalse(onePixel.isEmpty());
		assertAnchor(crosshair(viewport, onePixel, 1f, 0f, 30f, 4f, 4f, PingIcon.ITEM_WITH_BACKPLATE), 21f, 50f);
		assertTrue(empty.isEmpty());
		assertTrue(DirectionIndicatorGeometry.crosshairClip(100, 40.75).isEmpty());
		assertNull(DirectionIndicatorGeometry.layoutIfRequired(CROSSHAIR,
			target, viewport, empty, 30f, 4f, 4f, PingIcon.ITEM_WITH_BACKPLATE));
	}

	@Test
	void recomputingTheLogicalViewportAtAnotherGuiScaleCanShrinkAndThenRestoreTheSameRadius() {
		var wideClip = DirectionIndicatorGeometry.crosshairClip(2161 / 2.0, 1601 / 2.0);
		var narrowClip = DirectionIndicatorGeometry.crosshairClip(2161 / 4.0, 1601 / 4.0);
		var first = crosshair(viewport(1081, 801), wideClip, 1f, 0f, 500f, 2f, 4f, PingIcon.ITEM_WITH_BACKPLATE);
		var shrunk = crosshair(viewport(541, 401), narrowClip, 1f, 0f, 500f, 2f, 4f, PingIcon.ITEM_WITH_BACKPLATE);
		var restored = crosshair(viewport(1081, 801), wideClip, 1f, 0f, 500f, 2f, 4f, PingIcon.ITEM_WITH_BACKPLATE);

		assertAnchor(first, 1040.5f, 400.5f);
		assertAnchor(shrunk, 519f, 200.5f);
		assertAnchor(restored, 1040.5f, 400.5f);
	}

	@Test
	void theFramebufferPixelFloorExpandsArrowAndDiamondButNotItemsOrTheReplacementTexture() {
		var viewport = viewport(48, 100);
		var clip = DirectionIndicatorGeometry.crosshairClip(48, 100);
		var target = new ScreenPos(1024f, 50f, 1f);
		// The arrow is at quarter scale, the icons at eighth scale. At GUI
		// scale 2 the arrow and diamond rims use a .5 GUI-pixel floor instead
		// of their nominal scaled stroke. Both item footprints and the
		// replacement texture keep their exact scaled GUI extents.
		var nominalItem = crosshair(viewport, clip, 1f, 0f, 10f, 0.125f, 1f, PingIcon.ITEM);
		assertAnchor(nominalItem, 28f - 0.25f - 2f, 50f);
		assertEquals(0.25f + 1f, nominalItem.iconOffset(), TOLERANCE);
		var nominalBacked = crosshair(viewport, clip, 1f, 0f, 10f, 0.125f, 1f, PingIcon.ITEM_WITH_BACKPLATE);
		assertAnchor(nominalBacked, 28f - 0.25f - 2.25f, 50f);
		assertEquals(0.25f + 1.125f, nominalBacked.iconOffset(), TOLERANCE);

		var item = Objects.requireNonNull(DirectionIndicatorGeometry.layoutIfRequired(CROSSHAIR,
			target, viewport, clip, 10f, 0.125f, 1f, PingIcon.ITEM, 2.0));
		assertAnchor(item, 28f - 0.5f - 2f, 50f);
		assertEquals(0.5f + 1f, item.iconOffset(), TOLERANCE);

		var backed = Objects.requireNonNull(DirectionIndicatorGeometry.layoutIfRequired(CROSSHAIR,
			target, viewport, clip, 10f, 0.125f, 1f, PingIcon.ITEM_WITH_BACKPLATE, 2.0));
		assertAnchor(backed, 28f - 0.5f - 2.25f, 50f);
		assertEquals(0.5f + 1.125f, backed.iconOffset(), TOLERANCE);

		var diamond = Objects.requireNonNull(DirectionIndicatorGeometry.layoutIfRequired(CROSSHAIR,
			target, viewport, clip, 10f, 0.125f, 1f, PingIcon.DEFAULT, 2.0));
		var diamondExtent = (2.5 * 0.125 + 0.5) * Math.sqrt(2);
		assertAnchor(diamond, (float)(28 - 0.5 - 2 * diamondExtent), 50f);
		assertEquals(0.5 + diamondExtent, diamond.iconOffset(), TOLERANCE);

		var texture = Objects.requireNonNull(DirectionIndicatorGeometry.layoutIfRequired(CROSSHAIR,
			target, viewport, clip, 10f, 0.125f, 1f, PingIcon.TEXTURE, 2.0));
		assertAnchor(texture, 28f - 0.5f - 1.5f, 50f);
		assertEquals(0.5f + 0.75f, texture.iconOffset(), TOLERANCE);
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
		assertAnchor(mirroredRight, 179.75f, 50f);
		assertAnchor(undividedLeft, 20.25f, 50f);
	}

	@Test
	void offAndScreenEdgeIgnoreCrosshairClipAndRadiusConstraints() {
		var viewport = DirectionIndicatorGeometry.viewport(200, 100, 5, 5, 5, 60);
		var emptyCrosshair = DirectionIndicatorGeometry.crosshairClip(38, 38);
		var zeroDepth = new ScreenPos(100f, 80f, 0f);

		assertNull(DirectionIndicatorGeometry.layoutIfRequired(OFF,
			zeroDepth, viewport, emptyCrosshair, 500f, 4f, 4f, PingIcon.ITEM_WITH_BACKPLATE));
		var edge = Objects.requireNonNull(DirectionIndicatorGeometry.layoutIfRequired(SCREEN_EDGE,
			zeroDepth, viewport, emptyCrosshair, 500f, 4f, 4f, PingIcon.ITEM_WITH_BACKPLATE));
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

	/** Checks actual float pose transforms of the texture and the rim-inclusive arrow quad. */
	private static void assertTextureAndArrowVerticesFit(Layout layout, CrosshairClip clip,
		float iconScale, float pingSize, float arrowHalfSide) {
		var pose = new PoseStack();
		pose.translate(layout.anchor().x, layout.anchor().y, 0f);
		pose.translate(Math.cos(layout.angle()) * layout.iconOffset(), Math.sin(layout.angle()) * layout.iconOffset(), 0);
		pose.scale(iconScale, iconScale, 1f);
		assertCornersInClip(pose.last().pose(), clip, 6, "texture", layout);
		assertArrowVerticesFit(layout, clip, pingSize, arrowHalfSide);
	}

	private static void assertArrowVerticesFit(Layout layout, CrosshairClip clip, float pingSize, float halfSide) {
		var pose = new PoseStack();
		pose.translate(layout.anchor().x, layout.anchor().y, 0f);
		pose.mulPose(new Matrix4f().rotateZ(layout.angle()));
		pose.scale(pingSize, pingSize, 1f);
		pose.scale(0.25f, 0.25f, 1f);
		pose.translate(-5f, 0f, 0f);
		assertCornersInClip(pose.last().pose(), clip, halfSide, "arrow", layout);
	}

	private static void assertCornersInClip(Matrix4f transform, CrosshairClip clip, float halfSide, String quad, Layout layout) {
		for (int x = -1; x <= 1; x += 2) {
			for (int y = -1; y <= 1; y += 2) {
				var corner = transform.transformPosition(x * halfSide, y * halfSide, 0f, new Vector3f());
				assertTrue(corner.x >= clip.left() && corner.x <= clip.right()
					&& corner.y >= clip.top() && corner.y <= clip.bottom(),
					() -> quad + " corner " + corner + " outside " + clip + " for " + layout);
			}
		}
	}
}
