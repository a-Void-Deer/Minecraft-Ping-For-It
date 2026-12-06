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

/** Real overlay dispatch, layout and CPU meshes; only the final GUI/GL operations are recorded. */
@NotNullByDefault
class CrosshairIndicatorBatchTest {

	private static final String DIMENSION = "minecraft:overworld";
	private static final int CALLER_DEPTH_FUNCTION = GL11.GL_GREATER;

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
		assertEquals(List.of(8, 8), graphics.verticesPerSubmission);
		assertEquals(List.of(-64f, -32f, -64f, -32f), graphics.pointerQuadDepths);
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
		var resourceStackSize = ResourceReloadListener.class.getDeclaredField("numCustomTextures");
		resourceStackSize.setAccessible(true);
		var original = resourceStackSize.getInt(null);
		try {
			resourceStackSize.setInt(null, 2);
			graphics.draw(List.of(left, right, behind), frame(400, 240));
		} finally {
			resourceStackSize.setInt(null, original);
		}
		assertEquals(List.of("read-depth-enable", "read-depth-function", "flush:parent", "push", "texture:child", "texture:child",
			"texture:child", "texture:child", "flush:child", "pop", "restore-depth:parent", "marker:parent", "marker:parent"),
			graphics.events);
		assertEquals(List.of(8, 4, 8, 4), graphics.verticesPerSubmission);
		assertEquals(List.of(left.getPingColor(), right.getPingColor(), left.getPingColor(), right.getPingColor()), graphics.tints);
		assertEquals(2, graphics.materials.stream().distinct().count());
		assertTrue(graphics.formats.stream().allMatch(format -> format == DefaultVertexFormat.POSITION_TEX));
		graphics.assertDepth(true);
	}

	@Test
	void exceptionalNativeItemRestoresParentClipAndUnwindsItsLeakedPoses() throws Exception {
		var graphics = new RecordingGraphics();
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
	void nativeGuiItemOriginUsesTheFarMarkerSlotForFlatAndGui3dModels() throws Exception {
		for (boolean gui3d : List.of(false, true)) {
			var nativeItem = new ItemPoseProbe(gui3d);
			var graphics = new RecordingGraphics(false, nativeItem);
			var far = marker(1, DIMENSION, new ScreenPos(450, 120, 1));
			var near = marker(2, DIMENSION, new ScreenPos(218, 120, 1));
			var stack = new ItemStack(Items.STICK);
			setViewField(far, "itemStack", stack);
			graphics.pose().pushPose();
			graphics.pose().translate(0f, 0f, 13f);
			var callerPose = graphics.pose().last();
			var transform = new Matrix4f(callerPose.pose());

			graphics.draw(List.of(far, near), frame(400, 240));

			assertEquals(1, nativeItem.poses.size());
			var effectiveOrigin = nativeItem.poses.getFirst().m32();
			assertEquals(graphics.pointerQuadDepths.getFirst(), effectiveOrigin, "Same slot as the far arrow; gui3d=" + gui3d);
			assertEquals(graphics.markerDepths.getFirst(), effectiveOrigin, "Same slot as the far marker; gui3d=" + gui3d);
			assertTrue(effectiveOrigin < graphics.markerDepths.getLast(), "Behind the near marker; gui3d=" + gui3d);

			// Exercise the shared entry outside the overlay's outer pose cleanup.
			new DrawContext(graphics).renderGuiItemModel(stack);
			assertEquals(transform.m32(), nativeItem.poses.getLast().m32());
			assertSame(callerPose, graphics.pose().last());
			assertEquals(transform, graphics.pose().last().pose());
		}
	}

	@Test
	void failedItemDrawRestoresItsCallerPoseWithoutOuterOverlayCleanup() throws Exception {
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
	}

	@Test
	void failedEntrySubmissionOrManagedPopStillRestoresDepthAfterNativeCleanup() throws Exception {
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

	@NotNullByDefault
	private enum Failure { NONE, ENTRY_FLUSH, MESH, EXIT_FLUSH, MANAGED_POP }

	@NotNullByDefault
	private static final class RecordingGraphics extends GuiGraphics implements CrosshairIndicatorBatch.DepthAccess {
		private final ArrayDeque<String> clips = new ArrayDeque<>();
		private final List<String> events = new ArrayList<>();
		private final List<RenderType> materials = new ArrayList<>();
		private final List<Integer> tints = new ArrayList<>();
		private final List<VertexFormat> formats = new ArrayList<>();
		private final List<Integer> verticesPerSubmission = new ArrayList<>();
		private final List<Float> pointerQuadDepths = new ArrayList<>();
		private final List<Float> markerDepths = new ArrayList<>();
		private final List<MarkerView> markers = new ArrayList<>();
		private final boolean useNativeItem;
		private Failure failure = Failure.NONE;
		private boolean depthEnabled;
		private int depthFunction = CALLER_DEPTH_FUNCTION;

		RecordingGraphics() throws ReflectiveOperationException {
			this(false);
		}

		RecordingGraphics(boolean depthEnabled) throws ReflectiveOperationException {
			this(depthEnabled, null);
		}

		RecordingGraphics(boolean depthEnabled, @Nullable ItemPoseProbe nativeItem) throws ReflectiveOperationException {
			super(headlessMinecraft(nativeItem), null); // All buffer submission calls are overridden in this fixture.
			clips.push("parent");
			this.depthEnabled = depthEnabled;
			this.useNativeItem = nativeItem != null;
		}

		void draw(@Unmodifiable List<MarkerView> views, DirectionIndicatorRenderer.Frame frame) {
			OverlayRenderer.draw(this, views, DIMENSION, frame, this::marker, this::mesh, this);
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

		@Override public void renderItem(ItemStack stack, int x, int y, int seed, int z) {
			events.add("item:" + clips.getFirst());
			if (useNativeItem) {
				super.renderItem(stack, x, y, seed, z);
				return;
			}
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

		private void mesh(RenderType type, MeshData mesh, int tint) {
			events.add((type == RenderType.gui() ? "solid:" : "texture:") + clips.getFirst());
			depthEnabled = false;
			depthFunction = GL11.GL_LEQUAL;
			if (failure == Failure.MESH) throw new IllegalStateException(failure.name());
			materials.add(type);
			tints.add(tint);
			var state = mesh.drawState();
			formats.add(state.format());
			verticesPerSubmission.add(state.vertexCount());
			var bytes = mesh.vertexBuffer().order(ByteOrder.nativeOrder());
			for (int i = 0; i < state.vertexCount(); i += 4) {
				pointerQuadDepths.add(bytes.getFloat(i * state.format().getVertexSize()
					+ state.format().getOffset(VertexFormatElement.POSITION) + 8));
			}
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
