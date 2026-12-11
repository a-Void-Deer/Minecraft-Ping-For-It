package nx.pingwheel.common.render;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.SimpleBakedModel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import nx.pingwheel.common.client.marker.ClientMarker;
import nx.pingwheel.common.client.marker.MarkerView;
import nx.pingwheel.common.config.DirectionIndicatorPosition;
import nx.pingwheel.common.domain.MarkerId;
import nx.pingwheel.common.domain.Target;
import nx.pingwheel.common.marker.MarkerAnchor;
import nx.pingwheel.common.marker.MarkerSnapshot;
import nx.pingwheel.common.math.ScreenPos;
import nx.pingwheel.common.resource.ResourceReloadListener;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.joml.Matrix4f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.lwjgl.opengl.GL11;

import java.nio.ByteOrder;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Real overlay dispatch, production marker drawing and CPU meshes; only the final GUI/GL operations are recorded. */
@NotNullByDefault
class CrosshairIndicatorBatchTest {

	private static final String DIMENSION = "minecraft:overworld";
	private static final int CALLER_DEPTH_FUNCTION = GL11.GL_GREATER;
	// The batch's own flat material names, used to tell the two recorded textured lanes apart.
	private static final String ICON_MATERIAL = "pingforit_crosshair_icons";
	private static final String ARROW_MATERIAL = "pingforit_crosshair_arrows";

	@BeforeAll
	static void bootstrap() {
		RecordingWheelGraphics.bootstrap();
	}

	@Test
	void offscreenPointersShareClipAndTwoFlatSubmissionsAtTheirOriginalDepths() throws Exception {
		var graphics = new RecordingGraphics();
		var outside = marker(1, DIMENSION, new ScreenPos(450, 120, 1));
		var wrongDimension = marker(2, "minecraft:the_nether", new ScreenPos(450, 120, 1));
		var inside = marker(3, DIMENSION, new ScreenPos(200, 120, 1));
		var unprojected = marker(4, DIMENSION, null);
		var behind = marker(5, DIMENSION, new ScreenPos(200, 50, -1));
		var views = List.of(outside, wrongDimension, inside, unprojected, behind);
		graphics.draw(views, frame(400, 240));

		assertEquals(List.of("read-depth-enable", "read-depth-function", "flush:parent", "push", "solid:child",
			"texture:child", "flush:child", "pop", "restore-depth:parent", "marker:parent", "marker:parent"), graphics.events);
		var solid = graphics.only("solid");
		var arrow = graphics.only("arrow");
		assertEquals(40, solid.vertexCount(), "one five-quad default diamond and rim for each pointer");
		assertEquals(8, arrow.vertexCount(), "one arrow quad for each pointer");
		assertEquals(List.of(-64f, -64f, -64f, -64f, -64f, -32f, -32f, -32f, -32f, -32f), solid.quadDepths());
		assertEquals(List.of(-64f, -32f), arrow.quadDepths());
		assertEquals(List.of(outside, inside), graphics.markers);
		assertEquals(List.of(-64f, -48f), graphics.markerDepths);
		assertEquals("parent", graphics.clips.getFirst());
		graphics.assertDepth(false);
		assertTrue(graphics.pose().clear());
	}

	@Test
	void onscreenTargetsAndAnEmptyClipOpenNoBatch() throws Exception {
		var inside = marker(1, DIMENSION, new ScreenPos(200, 120, 1));
		var insideGraphics = new RecordingGraphics();
		insideGraphics.draw(List.of(inside), frame(400, 240));
		assertEquals(List.of("marker:parent"), insideGraphics.events);
		assertTrue(insideGraphics.submissions.isEmpty());
		insideGraphics.assertDepth(false);

		var outside = marker(2, DIMENSION, new ScreenPos(50, 60, 1));
		var behind = marker(3, DIMENSION, new ScreenPos(20, 60, -1));
		var emptyGraphics = new RecordingGraphics();
		emptyGraphics.draw(List.of(outside, behind), frame(40, 120));
		assertEquals(List.of("marker:parent"), emptyGraphics.events);
		assertEquals(List.of(outside), emptyGraphics.markers);
		assertEquals(List.of(-16f), emptyGraphics.markerDepths);
		emptyGraphics.assertDepth(false);
	}

	@Test
	void resourcePackIconsAndArrowsGroupByActualTintWithoutChangingNativeBlitFormat() throws Exception {
		var graphics = new RecordingGraphics(true);
		var left = marker(1, DIMENSION, new ScreenPos(-50, 120, 1));
		var right = marker(2, DIMENSION, new ScreenPos(450, 120, 1), "danger");
		var behind = marker(3, DIMENSION, new ScreenPos(200, 50, -1));
		withCustomTextures(2, () -> graphics.draw(List.of(left, right, behind), frame(400, 240)));
		assertEquals(List.of("read-depth-enable", "read-depth-function", "flush:parent", "push", "texture:child", "texture:child",
			"texture:child", "texture:child", "flush:child", "pop", "restore-depth:parent", "marker:parent", "marker:parent"),
			graphics.events);
		assertEquals(List.of(8, 4, 8, 4), graphics.submissions.stream().map(Submission::vertexCount).toList());
		assertEquals(List.of(left.getPingColor(), right.getPingColor(), left.getPingColor(), right.getPingColor()),
			graphics.submissions.stream().map(Submission::tint).toList());
		assertEquals(2, graphics.submissions.stream().map(Submission::type).distinct().count());
		assertTrue(graphics.submissions.stream().allMatch(submission -> submission.format() == DefaultVertexFormat.POSITION_TEX));
		assertEquals(2, graphics.lanes("icon").size());
		assertEquals(2, graphics.lanes("arrow").size());
		assertTrue(graphics.fills.isEmpty(), "a replacement ping texture keeps its prior immediate behavior");
		graphics.assertDepth(true);
	}

	@Test
	void defaultDiamondBodyUsesThePingArgbAndItsRimUsesOnlyTheComplementedRgb() throws Exception {
		var graphics = new RecordingGraphics();
		var far = marker(1, DIMENSION, new ScreenPos(450, 120, 1), "danger");
		var near = marker(2, DIMENSION, new ScreenPos(-50, 120, 1));
		graphics.draw(List.of(far, near), frame(400, 240));

		var solid = graphics.only("solid");
		assertEquals(1, graphics.lanes("solid").size(), "every default diamond shares the one flat lane");
		assertEquals(40, solid.vertexCount());
		for (var view : List.of(far, near)) {
			var body = solid.quadsWithColor(view.getPingColor());
			assertEquals(1, body.size(), "one body quad keeps the original ping ARGB");
			var rim = solid.quadsWithColor(RenderColorPolicy.inverseMarkerColor(view.getPingColor()));
			assertEquals(4, rim.size(), "four rim strips keep the complemented RGB");
			assertTrue(rim.stream().noneMatch(quad -> quad.containsPoint(body.getFirst().centerX(), body.getFirst().centerY())),
				"no rim strip may paint the complemented RGB under its own body");
			assertEquals(body.getFirst().z(), rim.getFirst().z(), "body and rim share the marker's depth slot");
		}
		var farArrow = graphics.onlyLane("arrow", far.getPingColor());
		var nearArrow = graphics.onlyLane("arrow", near.getPingColor());
		assertEquals(solid.quadsWithColor(far.getPingColor()).getFirst().z(), farArrow.quadDepths().getFirst());
		assertEquals(solid.quadsWithColor(near.getPingColor()).getFirst().z(), nearArrow.quadDepths().getFirst());
		assertTrue(farArrow.quadDepths().getFirst() < nearArrow.quadDepths().getFirst(), "each pointer keeps its own Z slot");
		graphics.assertDepth(false);
		assertTrue(graphics.pose().clear());
	}

	@Test
	void translucentDefaultDiamondRimNeverPaintsUnderTheBody() throws Exception {
		for (int color : new int[] {0xFF64B5F6, 0x80FF6B6B}) {
			var graphics = new RecordingGraphics();
			var rim = RenderColorPolicy.inverseMarkerColor(color);
			new DrawContext(graphics).renderDefaultPingIcon(color);

			var body = graphics.fillsWithColor(color);
			assertEquals(1, body.size(), "0x" + Integer.toHexString(color));
			var bodyFill = body.getFirst();
			assertEquals(0, bodyFill.left());
			assertEquals(0, bodyFill.top());
			assertTrue(bodyFill.right() > 0 && bodyFill.right() == bodyFill.bottom(),
				"the body keeps the original ARGB over the whole square icon");
			assertEquals(color, bodyFill.color());
			var rims = graphics.fillsWithColor(rim);
			assertEquals(4, rims.size(), "four rim strips, as a ring rather than a filled background");
			assertEquals(color >>> 24, rim >>> 24, "the rim keeps the marker's alpha");
			assertTrue(rims.stream().noneMatch(fill -> fill.overlaps(body.getFirst())),
				"a translucent body must not reveal the complemented RGB underneath it");

			var routed = new RecordingGraphics();
			new DrawContext(routed).renderPing(null, false, color);
			assertEquals(5, routed.fills.size(), "the ping selector routes a plain marker through the diamond");
		}
	}

	@Test
	void itemPointerRoutesThePingArgbToTheItemPainterAndKeepsTheArrowOnTheMarkerSlot() throws Exception {
		var graphics = new RecordingGraphics();
		var stack = new ItemStack(Items.STICK);
		var far = marker(1, DIMENSION, new ScreenPos(450, 120, 1), "danger");
		setViewField(far, "itemStack", stack);
		var near = marker(2, DIMENSION, new ScreenPos(218, 120, 1));
		// An available replacement texture proves the authorized item model wins over a textured slot.
		withCustomTextures(2, () -> graphics.draw(List.of(far, near), frame(400, 240)));

		assertEquals(1, graphics.painterCalls.size(), "only the item marker paints through the native item seam");
		var call = graphics.painterCalls.getFirst();
		assertSame(stack, call.stack());
		assertEquals(far.getPingColor(), call.argb(), "the native item painter receives the original ping ARGB");
		assertEquals(graphics.onlyLane("arrow", far.getPingColor()).quadDepths().getFirst(), call.z(),
			"the item icon shares its pointer's depth slot");
		assertTrue(call.z() < graphics.markerDepths.getLast(), "the far item stays behind the near marker");
		assertTrue(graphics.lanes("icon").isEmpty(), "the item marker must not paint the 12-pixel texture slot");
		assertTrue(graphics.lanes("solid").isEmpty(), "the item marker must not paint a slot-shaped rim");
		assertEquals(far.getPingColor(), graphics.onlyLane("arrow", far.getPingColor()).tint(),
			"the arrow body keeps the original ping ARGB even for an item");
		assertTrue(graphics.fills.isEmpty());

		// The same seam keeps the exact ARGB, including a non-opaque value, on the direct path.
		var direct = new RecordingGraphics();
		new DrawContext(direct, direct::paintItem).renderPing(stack, true, 0x80112233);
		assertEquals(1, direct.painterCalls.size());
		assertEquals(0x80112233, direct.painterCalls.getFirst().argb());
		direct.assertDepth(false);
		assertTrue(direct.fills.isEmpty());
	}

	@Test
	void everyArrowBodyKeepsThePingArgbAndBatchesByFullTint() throws Exception {
		var graphics = new RecordingGraphics();
		var first = marker(1, DIMENSION, new ScreenPos(450, 120, 1), "danger");
		var second = marker(2, DIMENSION, new ScreenPos(-50, 120, 1), "danger");
		var third = marker(3, DIMENSION, new ScreenPos(450, 60, 1));
		for (var view : List.of(first, second, third)) setViewField(view, "itemStack", new ItemStack(Items.STICK));
		graphics.draw(List.of(first, second, third), frame(400, 240));

		var arrows = graphics.lanes("arrow");
		assertEquals(2, arrows.size(), "equal ARGB markers share one arrow lane; a different color gets its own");
		assertEquals(List.of(first.getPingColor(), third.getPingColor()), arrows.stream().map(Submission::tint).toList());
		assertEquals(List.of(2, 1), arrows.stream().map(submission -> submission.quads().size()).toList(),
			"each sharing marker adds one genuine arrow quad to the lane");
		assertEquals(List.of(-32f, -16f), arrows.getFirst().quadDepths(), "each marker keeps its own Z slot inside the lane");
		assertTrue(graphics.lanes("solid").isEmpty(), "no pointer without a default diamond may paint a rim");
		assertTrue(graphics.lanes("icon").isEmpty());
		assertEquals(3, graphics.painterCalls.size());
		assertTrue(graphics.painterCalls.stream().allMatch(call -> call.argb() == first.getPingColor()
			|| call.argb() == third.getPingColor()));
		graphics.assertDepth(false);
	}

	@Test
	void onscreenMarkersPaintTheRimOnTheDirectPathAndShareThePingArgbWithTheItemPainter() throws Exception {
		var graphics = new RecordingGraphics();
		var defaultMarker = marker(1, DIMENSION, new ScreenPos(200, 120, 1));
		var itemMarker = marker(2, DIMENSION, new ScreenPos(210, 120, 1), "danger");
		setViewField(itemMarker, "itemStack", new ItemStack(Items.STICK));
		graphics.drawThroughMarkers(List.of(defaultMarker, itemMarker), frame(400, 240));

		assertEquals(List.of("fill:parent", "fill:parent", "fill:parent", "fill:parent", "fill:parent", "item:parent"),
			graphics.events);
		var body = graphics.fillsWithColor(defaultMarker.getPingColor());
		assertEquals(1, body.size());
		var bodyFill = body.getFirst();
		assertEquals(0, bodyFill.left());
		assertEquals(0, bodyFill.top());
		assertTrue(bodyFill.right() > 0 && bodyFill.right() == bodyFill.bottom());
		assertEquals(-16f, bodyFill.z(), "the direct path uses the marker's own depth slot");
		var rims = graphics.fillsWithColor(RenderColorPolicy.inverseMarkerColor(defaultMarker.getPingColor()));
		assertEquals(4, rims.size());
		assertTrue(rims.stream().noneMatch(fill -> fill.overlaps(body.getFirst())),
			"the direct path paints the same ring around the body");
		assertEquals(1, graphics.painterCalls.size());
		assertEquals(itemMarker.getPingColor(), graphics.painterCalls.getFirst().argb());
		assertEquals(0f, graphics.painterCalls.getFirst().z());
		assertTrue(graphics.submissions.isEmpty(), "on-screen markers do not open the pointer batch");
		graphics.assertDepth(false);
		assertTrue(graphics.pose().clear());
	}

	@Test
	void exceptionalItemPainterRestoresParentClipAndUnwindsItsLeakedPoses() throws Exception {
		var graphics = new RecordingGraphics();
		graphics.failItemDraw = true;
		graphics.pose().pushPose();
		graphics.pose().translate(5, 10, 11);
		var callerPose = graphics.pose().last();
		var transform = new Matrix4f(callerPose.pose());
		var flat = marker(1, DIMENSION, new ScreenPos(450, 120, 1));
		var item = marker(2, DIMENSION, new ScreenPos(450, 120, 1));
		setViewField(item, "itemStack", new ItemStack(Items.STICK));
		var views = List.of(flat, item);

		var error = assertThrows(IllegalStateException.class, () -> graphics.draw(views, frame(400, 240)));
		assertEquals("native item failure", error.getMessage());
		assertEquals(List.of("read-depth-enable", "read-depth-function", "flush:parent", "push", "item:child",
			"flush:child", "pop", "restore-depth:parent"), graphics.events);
		assertEquals("parent", graphics.clips.getFirst());
		graphics.assertDepth(false);
		assertSame(callerPose, graphics.pose().last());
		assertEquals(transform, graphics.pose().last().pose());
		graphics.pose().popPose();
		assertTrue(graphics.pose().clear());
	}

	@Test
	void guiItemModelCancelsTheNativeDepthOffsetForFlatAndGui3dModels() throws Exception {
		for (boolean gui3d : List.of(false, true)) {
			var nativeItem = new ItemPoseProbe(gui3d);
			var graphics = new RecordingGraphics(nativeItem);
			var stack = new ItemStack(Items.STICK);
			graphics.pose().pushPose();
			graphics.pose().translate(0f, 0f, 13f);
			var callerPose = graphics.pose().last();
			var transform = new Matrix4f(callerPose.pose());

			new DrawContext(graphics).renderGuiItemModel(stack);

			assertEquals(1, nativeItem.poses.size(), "gui3d=" + gui3d);
			assertEquals(transform.m32(), nativeItem.poses.getFirst().m32(),
				"The marker's -150 lift must cancel the native +150 so the icon keeps the caller's depth; gui3d=" + gui3d);
			assertSame(callerPose, graphics.pose().last());
			assertEquals(transform, graphics.pose().last().pose());
			graphics.pose().popPose();
			assertTrue(graphics.pose().clear());
		}
	}

	@Test
	void failedGuiItemModelRestoresItsCallerPoseWithoutOuterOverlayCleanup() throws Exception {
		var graphics = new RecordingGraphics();
		graphics.pose().pushPose();
		graphics.pose().translate(5f, 10f, 11f);
		var callerPose = graphics.pose().last();
		var transform = new Matrix4f(callerPose.pose());

		var error = assertThrows(IllegalStateException.class,
			() -> new DrawContext(graphics).renderGuiItemModel(new ItemStack(Items.STICK)));

		assertEquals("native item failure", error.getMessage());
		assertSame(callerPose, graphics.pose().last());
		assertEquals(transform, graphics.pose().last().pose());
		graphics.pose().popPose();
		assertTrue(graphics.pose().clear());
	}

	@Test
	void failedEntrySubmissionOrManagedPopStillRestoresDepthAfterItemCleanup() throws Exception {
		var behind = marker(1, DIMENSION, new ScreenPos(200, 50, -1));
		for (var failure : List.of(Failure.ENTRY_FLUSH, Failure.MESH, Failure.EXIT_FLUSH, Failure.MANAGED_POP)) {
			var graphics = new RecordingGraphics();
			graphics.failure = failure;
			var error = assertThrows(IllegalStateException.class, () -> graphics.draw(List.of(behind), frame(400, 240)));
			assertEquals(failure.name(), error.getMessage());
			assertEquals("restore-depth:parent", graphics.events.getLast());
			if (failure == Failure.ENTRY_FLUSH) {
				assertEquals(List.of("read-depth-enable", "read-depth-function", "flush:parent", "restore-depth:parent"),
					graphics.events);
			} else {
				assertEquals("pop", graphics.events.get(graphics.events.size() - 2));
			}
			assertTrue(graphics.pose().clear());
			graphics.assertDepth(false);
		}
	}

	private static DirectionIndicatorRenderer.Frame frame(int width, int height) {
		return new DirectionIndicatorRenderer.Frame(DirectionIndicatorPosition.CROSSHAIR, 30, 1, true,
			DirectionIndicatorGeometry.viewport(width, height, 0, 0, 0, 0), DirectionIndicatorGeometry.crosshairClip(width, height));
	}

	private static MarkerView marker(long id, String dimension, @Nullable ScreenPos screenPos) throws ReflectiveOperationException {
		return marker(id, dimension, screenPos, "attention");
	}

	private static MarkerView marker(long id, String dimension, @Nullable ScreenPos screenPos, String pingType)
		throws ReflectiveOperationException {
		var target = new Target.LocationTarget(dimension, 0, 0, 0);
		var snapshot = new MarkerSnapshot(new MarkerId(id), new UUID(0L, 1L), target, "block", pingType,
			new MarkerAnchor(0, 0, 0), 0, 100);
		var constructor = MarkerView.class.getDeclaredConstructor(ClientMarker.class);
		constructor.setAccessible(true);
		var view = constructor.newInstance(ClientMarker.withLocalDuration(snapshot, 0, 1, 100));
		setViewField(view, "screenPos", screenPos);
		setViewField(view, "scale", 1f);
		return view;
	}

	private static void setViewField(MarkerView view, String name, @Nullable Object value) throws ReflectiveOperationException {
		var field = MarkerView.class.getDeclaredField(name);
		field.setAccessible(true);
		field.set(view, value);
	}

	private static void withCustomTextures(int count, Runnable action) {
		try {
			var field = ResourceReloadListener.class.getDeclaredField("numCustomTextures");
			field.setAccessible(true);
			var original = field.getInt(null);
			try {
				field.setInt(null, count);
				action.run();
			} finally {
				field.setInt(null, original);
			}
		} catch (ReflectiveOperationException failure) {
			throw new AssertionError("Cannot set the replacement ping texture count", failure);
		}
	}

	@NotNullByDefault
	private enum Failure { NONE, ENTRY_FLUSH, MESH, EXIT_FLUSH, MANAGED_POP }

	@NotNullByDefault
	private record Corner(float x, float y, float z, @Nullable Integer argb) {}

	@NotNullByDefault
	private record Fill(int left, int top, int right, int bottom, int color, float z) {
		boolean overlaps(Fill other) {
			return left < other.right && other.left < right && top < other.bottom && other.top < bottom;
		}
	}

	@NotNullByDefault
	private record Quad(@Unmodifiable List<Corner> corners) {
		float z() {
			return corners.getFirst().z();
		}

		float centerX() {
			return (corners.get(0).x() + corners.get(1).x() + corners.get(2).x() + corners.get(3).x()) / 4f;
		}

		float centerY() {
			return (corners.get(0).y() + corners.get(1).y() + corners.get(2).y() + corners.get(3).y()) / 4f;
		}

		boolean containsPoint(float x, float y) {
			var sign = 0;
			for (int i = 0; i < 4; i++) {
				var from = corners.get(i);
				var to = corners.get((i + 1) % 4);
				var cross = (to.x() - from.x()) * (y - from.y()) - (to.y() - from.y()) * (x - from.x());
				if (cross == 0) continue;
				var next = cross > 0 ? 1 : -1;
				if (sign == 0) sign = next;
				else if (sign != next) return false;
			}
			return true;
		}
	}

	@NotNullByDefault
	private record Submission(RenderType type, int tint, VertexFormat format, @Unmodifiable List<Corner> vertices) {
		String role() {
			if (type == RenderType.gui()) return "solid";
			if (type.toString().equals(ICON_MATERIAL)) return "icon";
			if (type.toString().equals(ARROW_MATERIAL)) return "arrow";
			return type.toString();
		}

		int vertexCount() {
			return vertices.size();
		}

		@Unmodifiable List<Quad> quads() {
			var quads = new ArrayList<Quad>();
			for (int i = 0; i + 4 <= vertices.size(); i += 4) quads.add(new Quad(vertices.subList(i, i + 4)));
			return List.copyOf(quads);
		}

		@Unmodifiable List<Float> quadDepths() {
			return quads().stream().map(Quad::z).toList();
		}

		@Unmodifiable List<Quad> quadsWithColor(int color) {
			return quads().stream().filter(quad -> quad.corners().getFirst().argb() != null
				&& quad.corners().getFirst().argb() == color).toList();
		}
	}

	@NotNullByDefault
	private record PainterCall(ItemStack stack, int argb, float z) {}

	@NotNullByDefault
	private static final class RecordingGraphics extends GuiGraphics implements CrosshairIndicatorBatch.DepthAccess {
		private final ArrayDeque<String> clips = new ArrayDeque<>();
		private final List<String> events = new ArrayList<>();
		private final List<Submission> submissions = new ArrayList<>();
		private final List<MarkerView> markers = new ArrayList<>();
		private final List<Float> markerDepths = new ArrayList<>();
		private final List<Fill> fills = new ArrayList<>();
		private final List<PainterCall> painterCalls = new ArrayList<>();
		private final boolean useNativeItem;
		private Failure failure = Failure.NONE;
		private boolean failItemDraw;
		private boolean depthEnabled;
		private int depthFunction = CALLER_DEPTH_FUNCTION;

		RecordingGraphics() throws ReflectiveOperationException {
			this(false, null);
		}

		RecordingGraphics(boolean depthEnabled) throws ReflectiveOperationException {
			this(depthEnabled, null);
		}

		/** Replace the native item model submission with {@link ItemPoseProbe}'s pose observation. */
		RecordingGraphics(ItemPoseProbe nativeItem) throws ReflectiveOperationException {
			this(false, nativeItem);
		}

		private RecordingGraphics(boolean depthEnabled, @Nullable ItemPoseProbe nativeItem) throws ReflectiveOperationException {
			super(headlessMinecraft(nativeItem), null); // All buffer submission and item calls are overridden in this fixture.
			clips.push("parent");
			this.depthEnabled = depthEnabled;
			this.useNativeItem = nativeItem != null;
		}

		void draw(@Unmodifiable List<MarkerView> views, DirectionIndicatorRenderer.Frame frame) {
			OverlayRenderer.draw(this, views, DIMENSION, frame, this::marker, this::mesh, this, this::paintItem);
		}

		/** Drive the ordinary pass with the production ping primitives, as PingLocationRenderer does. */
		void drawThroughMarkers(@Unmodifiable List<MarkerView> views, DirectionIndicatorRenderer.Frame frame) {
			OverlayRenderer.draw(this, views, DIMENSION, frame,
				(ctx, view) -> ctx.renderPing(view.getItemStack(), true, RenderColorPolicy.markerColor(view.getPingColor())),
				this::mesh, this, this::paintItem);
		}

		@Unmodifiable List<Submission> lanes(String role) {
			return submissions.stream().filter(submission -> submission.role().equals(role)).toList();
		}

		Submission only(String role) {
			var lanes = lanes(role);
			assertEquals(1, lanes.size(), () -> "expected one " + role + " submission: " + submissions);
			return lanes.getFirst();
		}

		Submission onlyLane(String role, int tint) {
			var lanes = lanes(role).stream().filter(submission -> submission.tint() == tint).toList();
			assertEquals(1, lanes.size(), () -> "expected one " + role + " lane tinted 0x" + Integer.toHexString(tint));
			return lanes.getFirst();
		}

		@Unmodifiable List<Fill> fillsWithColor(int color) {
			return fills.stream().filter(fill -> fill.color() == color).toList();
		}

		@Override public boolean enabled() { events.add("read-depth-enable"); return depthEnabled; }
		@Override public int function() { events.add("read-depth-function"); return depthFunction; }
		@Override public void restore(boolean enabled, int function) {
			events.add("restore-depth:" + clips.getFirst());
			depthEnabled = enabled;
			depthFunction = function;
		}

		void assertDepth(boolean enabled) {
			assertEquals(enabled, depthEnabled);
			assertEquals(CALLER_DEPTH_FUNCTION, depthFunction);
		}

		@Override public void enableScissor(int left, int top, int right, int bottom) {
			assertTrue(right > left && bottom > top);
			clips.push("child");
			events.add("push");
		}

		@Override public void disableScissor() {
			assertEquals("child", clips.pop());
			events.add("pop");
			if (failure == Failure.MANAGED_POP) {
				// Managed GuiGraphics pops its logical stack before the implicit flush.
				depthEnabled = true;
				depthFunction = GL11.GL_LEQUAL;
				throw new IllegalStateException(failure.name());
			}
		}

		@Override public void flush() {
			var parent = clips.getFirst().equals("parent");
			events.add("flush:" + clips.getFirst());
			depthEnabled = true; // Even vanilla's empty flush enables depth testing.
			if (failure == (parent ? Failure.ENTRY_FLUSH : Failure.EXIT_FLUSH)) {
				depthFunction = GL11.GL_LEQUAL;
				throw new IllegalStateException(failure.name());
			}
		}

		@Override public void fill(int left, int top, int right, int bottom, int color) {
			events.add("fill:" + clips.getFirst());
			fills.add(new Fill(left, top, right, bottom, color, pose().last().pose().m32()));
		}

		@Override public void renderItem(ItemStack stack, int x, int y, int seed, int z) {
			if (useNativeItem) {
				super.renderItem(stack, x, y, seed, z);
				return;
			}
			// Vanilla can push its own pose before failing; the caller must unwind it.
			depthFunction = GL11.GL_LEQUAL;
			pose().pushPose();
			pose().translate(9, 8, 7);
			throw new IllegalStateException("native item failure");
		}

		private void marker(DrawContext ctx, MarkerView view) {
			events.add("marker:" + clips.getFirst());
			markers.add(view);
			markerDepths.add(ctx.getMatrices().last().pose().m32());
		}

		private void paintItem(GuiGraphics graphics, ItemStack stack, int argb) {
			events.add("item:" + clips.getFirst());
			painterCalls.add(new PainterCall(stack, argb, graphics.pose().last().pose().m32()));
			if (failItemDraw) {
				graphics.pose().pushPose();
				graphics.pose().translate(9, 8, 7);
				throw new IllegalStateException("native item failure");
			}
		}

		private void mesh(RenderType type, MeshData mesh, int tint) {
			events.add((type == RenderType.gui() ? "solid:" : "texture:") + clips.getFirst());
			depthEnabled = false;
			depthFunction = GL11.GL_LEQUAL;
			if (failure == Failure.MESH) throw new IllegalStateException(failure.name());
			var state = mesh.drawState();
			var format = state.format();
			var stride = format.getVertexSize();
			var position = format.getOffset(VertexFormatElement.POSITION);
			var color = format.contains(VertexFormatElement.COLOR) ? format.getOffset(VertexFormatElement.COLOR) : -1;
			var bytes = mesh.vertexBuffer().order(ByteOrder.nativeOrder());
			var vertices = new ArrayList<Corner>();
			for (int i = 0; i < state.vertexCount(); i++) {
				var base = i * stride;
				vertices.add(new Corner(
					bytes.getFloat(base + position),
					bytes.getFloat(base + position + 4),
					bytes.getFloat(base + position + 8),
					color < 0 ? null : ((bytes.get(base + color + 3) & 0xFF) << 24)
						| ((bytes.get(base + color) & 0xFF) << 16)
						| ((bytes.get(base + color + 1) & 0xFF) << 8)
						| (bytes.get(base + color + 2) & 0xFF)));
			}
			submissions.add(new Submission(type, tint, format, List.copyOf(vertices)));
		}

		private static Minecraft headlessMinecraft(@Nullable ItemPoseProbe nativeItem) throws ReflectiveOperationException {
			// GuiGraphics's super-constructor reads only the unused sprite manager.
			var unsafe = Class.forName("sun.misc.Unsafe");
			var field = unsafe.getDeclaredField("theUnsafe");
			field.setAccessible(true);
			var game = Minecraft.class.cast(unsafe.getMethod("allocateInstance", Class.class).invoke(field.get(null), Minecraft.class));
			if (nativeItem != null) {
				var renderer = Minecraft.class.getDeclaredField("itemRenderer");
				renderer.setAccessible(true);
				renderer.set(game, nativeItem);
			}
			return game;
		}
	}

	/** Observe the pose only after the real GuiGraphics has applied its native item transform. */
	@NotNullByDefault
	private static final class ItemPoseProbe extends ItemRenderer {
		private final BakedModel model;
		private final List<Matrix4f> poses = new ArrayList<>();

		ItemPoseProbe(boolean gui3d) {
			super(null, null, null, null, null); // The probe replaces both model lookup and geometry submission.
			// Block lighting is independent of isGui3d; it avoids a lighting call in this headless test.
			model = new SimpleBakedModel(List.of(), Map.of(), false, true, gui3d, null, ItemTransforms.NO_TRANSFORMS, ItemOverrides.EMPTY);
		}

		@Override public BakedModel getModel(ItemStack stack, @Nullable Level level, @Nullable LivingEntity entity, int seed) {
			return model;
		}

		@Override public void render(ItemStack stack, ItemDisplayContext context, boolean leftHand, PoseStack pose,
			@Nullable MultiBufferSource buffers, int light, int overlay, BakedModel model) {
			poses.add(new Matrix4f(pose.last().pose()));
		}
	}
}
