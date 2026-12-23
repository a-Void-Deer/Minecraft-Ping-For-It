package nx.pingwheel.common.render;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.IntStream;

import net.minecraft.client.StringSplitter;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import nx.pingwheel.common.client.spatial.SpatialController;
import nx.pingwheel.common.config.InventoryInteractionMode;
import nx.pingwheel.common.presentation.inventory.InventoryResourceKind;
import nx.pingwheel.common.render.SpatialInventoryView.Row;
import nx.pingwheel.common.render.SpatialInventoryView.Status;
import nx.pingwheel.common.render.SpatialOverlayRenderer.FooterPaint;
import nx.pingwheel.common.render.SpatialOverlayRenderer.HeaderPaint;
import nx.pingwheel.common.render.SpatialOverlayRenderer.Paint;
import nx.pingwheel.common.render.SpatialOverlayRenderer.PanelPaint;
import nx.pingwheel.common.render.SpatialOverlayRenderer.RowPaint;
import nx.pingwheel.common.render.SpatialOverlayRenderer.Style;
import nx.pingwheel.common.render.SpatialOverlayRenderer.VisualKey;
import nx.pingwheel.common.render.SpatialOverlayTransitions.State;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

/** Records the production frame plan and native clipping calls, not framebuffer pixels. */
@NotNullByDefault
class SpatialInventoryMotionTest {
	private static final @NotNull Style ANIMATED = new Style(100, 100, 1, 1, 60, 1, false, false, 8, 100, 0.8, 0.8);
	private static final @NotNull Style REDUCED = new Style(100, 100, 1, 1, 60, 1, false, true, 8, 100, 0.8, 0.8);
	private static final SpatialController.@NotNull Viewport VIEWPORT = new SpatialController.Viewport(1000, 360, 3, -4);

	@BeforeAll static void bootstrap() { RecordingWheelGraphics.bootstrap(); }

	private static @NotNull SpatialInventoryView view(int total, int selected, int first, int count) {
		@NotNull @Unmodifiable List<@NotNull Row> rows = IntStream.range(0, total).mapToObj(i -> new Row("r" + i, "item", 1L,
			null, null, Status.UNCERTAIN, 0x100000 + i, new SpatialInventoryView.RowDisplay(Component.literal("item " + i)))).toList();
		return new SpatialInventoryView("preview", true, rows, selected, first, count, true, Status.READY, 20, -16)
			.withInteraction(InventoryInteractionMode.FREE, false).withNavigation(null, selected >= 0, selected >= 0);
	}

	@NotNullByDefault
	private record Label(@NotNull FormattedText text, double x, double width, int color) {}

	@NotNullByDefault
	private static final class Painter implements SpatialOverlayRenderer.FramePainter {
		private final SpatialOverlayRenderer.@NotNull Session session = new SpatialOverlayRenderer.Session();
		private final @NotNull List<@NotNull State<@NotNull VisualKey, @NotNull Paint>> states = new ArrayList<>();
		private final @NotNull StringSplitter metrics = new StringSplitter((point, style) -> 6);
		@Override public int lineHeight() { return 9; }
		@Override public int width(@NotNull FormattedText text) { return (int) metrics.stringWidth(text); }
		@Override public @NotNull StringSplitter splitter() { return metrics; }
		@Override public boolean paint(@NotNull State<@NotNull VisualKey, @NotNull Paint> state,
			SpatialOverlayRenderer.@Nullable NodeLayout layout, @NotNull Style style) {
			states.add(state);
			return true;
		}
		@Override public void connector(SpatialOverlayRenderer.@NotNull GuideLine line, double alpha) {}

		SpatialOverlayRenderer.@NotNull RowLayout draw(@NotNull SpatialInventoryView view, @NotNull Style style, long time) {
			states.clear();
			var origin = new SpatialController.Point(0, 0);
			var choices = view.retainedRowKey() == null ? List.<SpatialController.ChoiceView>of()
				: List.of(new SpatialController.ChoiceView("back", "Back", null, true, false, false, false, true, 0, 360, null));
			var radial = new SpatialController.Snapshot(true, origin, List.of(origin), null,
				List.of(new SpatialController.MenuView("surface", origin, origin, null, choices)), 12, false);
			return session.drawFrame(radial, view, null, null, style, time, VIEWPORT, VIEWPORT.width(), VIEWPORT.height(), this);
		}

		@NotNull State<@NotNull VisualKey, @NotNull Paint> state(@NotNull Class<? extends Paint> type) {
			return states.stream().filter(s -> type.isInstance(s.data())).findFirst().orElseThrow();
		}
		@NotNull @Unmodifiable List<@NotNull State<@NotNull VisualKey, @NotNull Paint>> rows() {
			return states.stream().filter(s -> s.data() instanceof RowPaint).toList();
		}
		SpatialInventoryMotion.@NotNull Frame motion() {
			return ((PanelPaint) state(PanelPaint.class).data()).geometry().motion();
		}
		@NotNull FormattedText header(double panelWidth) {
			@NotNull HeaderPaint header = (HeaderPaint) state(HeaderPaint.class).data();
			return SpatialOverlayRenderer.inventoryHeader(new HeaderPaint(panelWidth, header.height(), header.position(),
				header.status(), header.geometry()), 1, this::width, metrics).text();
		}
		@NotNull @Unmodifiable List<@NotNull Label> footer(double width) {
			var footer = (FooterPaint) state(FooterPaint.class).data();
			var labels = new ArrayList<Label>();
			SpatialOverlayRenderer.paintFooter(new FooterPaint(width, footer.height(), footer.backLeft(), footer.forwardAvailable(), footer.geometry()),
				1, this::width, metrics, (text, x, y, color) -> labels.add(new Label(text.text(), x, text.width(), color)));
			return List.copyOf(labels);
		}
	}

	@Test void indicatorDescribesTheWindowNotTheSelectionAndNeverDisplacesTheRows() {
		var painter = new Painter();
		painter.draw(view(4, 3, 0, 4), REDUCED, 0);
		assertNull(painter.motion().thumb());
		var before = (RowPaint) painter.state(RowPaint.class).data();
		painter.draw(view(8, 3, 0, 4), REDUCED, 1);
		var row = (RowPaint) painter.state(RowPaint.class).data();
		var panel = (PanelPaint) painter.state(PanelPaint.class).data();
		SpatialInventoryMotion.@Nullable Thumb first = painter.motion().thumb();
		assertNotNull(first);
		assertEquals(0, first.offset());
		assertEquals(2 * row.height(), first.length(), "half the list occupies half the four-row track");
		assertEquals(before.width(), row.width());
		assertTrue(row.width() < panel.width(), "the scrollbar is inside the original panel");
		painter.draw(view(8, 1, 0, 4), REDUCED, 2);
		assertEquals(first, painter.motion().thumb());
		painter.draw(view(8, 7, 4, 4), REDUCED, 3);
		SpatialInventoryMotion.@Nullable Thumb last = painter.motion().thumb();
		assertNotNull(last);
		assertEquals(4 * row.height(), last.offset() + last.length());
		painter.draw(view(300, 299, 299, 1), REDUCED, 4);
		SpatialInventoryMotion.@Nullable Thumb single = painter.motion().thumb();
		assertNotNull(single);
		assertTrue(single.length() > 0 && single.offset() > 0);
		assertEquals(row.height(), single.offset() + single.length(), 1e-9);
		painter.draw(view(300, 299, 299, 1).withInteraction(InventoryInteractionMode.FULL_MAPPING, false), REDUCED, 5);
		assertNull(painter.motion().thumb());
		assertEquals(((PanelPaint) painter.state(PanelPaint.class).data()).width(), ((RowPaint) painter.state(RowPaint.class).data()).width());
	}

	@Test void nativeIndicatorFitsBetweenTheRowsAndPanelEdgeAndEndsAtTheFooter() throws ReflectiveOperationException {
		var painter = new Painter();
		var last = view(8, 7, 4, 4);
		painter.draw(last, REDUCED, 0);
		var panel = painter.state(PanelPaint.class);
		var row = painter.state(RowPaint.class);
		double contentEdge = row.x() + ((RowPaint) row.data()).width() / 2;
		double panelEdge = panel.x() + ((PanelPaint) panel.data()).width() / 2;
		var header = painter.state(HeaderPaint.class);
		var footer = painter.state(FooterPaint.class);
		double top = header.y() + ((HeaderPaint) header.data()).height() / 2;
		double bottom = footer.y() - ((FooterPaint) footer.data()).height() / 2;
		var graphics = new RecordingWheelGraphics();
		var nativePainter = SpatialOverlayRenderer.nativePainter(graphics, RecordingWheelGraphics.markerFont());
		nativePainter.paint(panel, null, REDUCED);
		nativePainter.finish();
		var starts = new ArrayList<Double>();
		for (var batch : graphics.batches()) {
			for (int i = 0; i < batch.vertices().size(); i += 4) {
				var quad = batch.vertices().subList(i, i + 4);
				if (!quad.stream().allMatch(v -> v.x() >= contentEdge && v.x() < panelEdge)) continue;
				starts.add(quad.stream().mapToDouble(RecordingWheelGraphics.Vertex::y).min().orElseThrow());
				assertEquals(bottom, quad.stream().mapToDouble(RecordingWheelGraphics.Vertex::y).max().orElseThrow(), 1e-4);
			}
		}
		assertEquals(2, starts.size(), "the gutter must contain both the track and the thumb, not another panel edge");
		assertEquals(top, Collections.min(starts), 1e-4);
		assertEquals((top + bottom) / 2, Collections.max(starts), 1e-4, "the last half of the list is visible");
		assertTrue(graphics.pose().clear());
	}

	@Test void aRapidRetargetStartsAtTheDisplayedThumbIncludingLengthThenFinishesWithoutAQueue() {
		var painter = new Painter();
		long half = SpatialInventoryMotion.THUMB_NANOS / 2;
		painter.draw(view(8, 0, 0, 4), REDUCED, 0);
		SpatialInventoryMotion.@Nullable Thumb initial = painter.motion().thumb();
		assertNotNull(initial);
		var end = view(16, 15, 12, 4);
		painter.draw(end, ANIMATED, 0);
		assertEquals(initial, painter.motion().thumb());
		painter.draw(end, ANIMATED, half);
		SpatialInventoryMotion.@Nullable Thumb moving = painter.motion().thumb();
		assertNotNull(moving);
		assertTrue(moving.offset() > 0 && moving.length() < initial.length());
		var back = view(8, 0, 0, 4);
		painter.draw(back, ANIMATED, half);
		assertEquals(moving, painter.motion().thumb(), "no jump on retarget");
		painter.draw(back, ANIMATED, 2 * half);
		SpatialInventoryMotion.@Nullable Thumb reversing = painter.motion().thumb();
		assertNotNull(reversing);
		assertTrue(reversing.offset() > 0 && reversing.offset() < moving.offset());
		assertTrue(reversing.length() > moving.length() && reversing.length() < initial.length());
		painter.draw(back, ANIMATED, half + SpatialInventoryMotion.THUMB_NANOS);
		assertEquals(initial, painter.motion().thumb());
	}

	@ParameterizedTest @ValueSource(booleans = {true, false})
	void stepPaintsOnlyCurrentKeysPinsTheNewSelectionAndClipsItsSlidingNeighbor(boolean down) throws ReflectiveOperationException {
		var painter = new Painter();
		var old = down ? view(8, 3, 0, 4) : view(8, 1, 1, 4);
		var next = down ? view(8, 4, 1, 4) : view(8, 0, 0, 4);
		painter.draw(old, REDUCED, 0);
		var result = painter.draw(next, ANIMATED, 1);
		var rows = painter.rows();
		assertEquals(down ? List.of("r1", "r2", "r3", "r4") : List.of("r0", "r1", "r2", "r3"),
			rows.stream().map(s -> ((RowPaint) s.data()).row().key()).toList());
		var selected = down ? rows.getLast() : rows.getFirst();
		var paint = (RowPaint) selected.data();
		assertTrue(paint.selected());
		assertSame(next.rows().get(next.selectedIndex()), paint.row());
		assertEquals(paint.row().outlineColor(), paint.outlineColor());
		assertEquals(1, selected.alpha(), "the new key must not fade in from invisibility");
		assertEquals(1, rows.stream().filter(s -> ((RowPaint) s.data()).outlineColor() != null).count());
		var logical = SpatialOverlayRenderer.inventoryLayout(next, VIEWPORT.width(), VIEWPORT.height(), 9, ANIMATED, painter::width);
		assertEquals(logical.rowCenterY(next.selectedIndex()) + VIEWPORT.viewY(), selected.y());
		assertEquals(selected.y(), result.centerY());
		var neighbor = rows.get(down ? 2 : 1);
		double slot = logical.rowCenterY(old.selectedIndex()) + VIEWPORT.viewY();
		double offset = neighbor.y() - slot;
		assertTrue(down ? offset > 0 : offset < 0);
		assertTrue(Math.abs(offset) <= logical.rowHeight() / 4.0);
		var graphics = new RecordingWheelGraphics();
		var nativePainter = SpatialOverlayRenderer.nativePainter(graphics, RecordingWheelGraphics.markerFont());
		nativePainter.paint(neighbor, null, ANIMATED);
		nativePainter.finish();
		assertFalse(graphics.batches().isEmpty());
		for (var batch : graphics.batches()) {
			RecordingWheelGraphics.@Nullable Clip clip = batch.clip();
			assertNotNull(clip);
			assertTrue(clip.top() >= slot - logical.rowHeight() / 2 && clip.bottom() <= slot + logical.rowHeight() / 2,
				"neither the label nor the quality line may paint through the selected slot");
		}
		assertTrue(graphics.pose().clear());
		painter.draw(next, ANIMATED, 1 + SpatialInventoryMotion.SLIDE_NANOS / 2);
		assertTrue(Math.abs(painter.motion().slide()) < Math.abs(offset));
		painter.draw(next, REDUCED, 1 + SpatialInventoryMotion.SLIDE_NANOS / 2);
		assertEquals(0.0, Math.abs(painter.motion().slide()));
	}

	@Test void directHitsMultiStepJumpsReordersAndSubmenusCannotInheritAnOldSlide() {
		var painter = new Painter();
		var next = view(9, 4, 1, 4);
		var reordered = new ArrayList<>(next.rows());
		Collections.swap(reordered, 1, 2);
		for (var interruption : List.of(view(9, 2, 1, 4), view(9, 7, 4, 4),
			new SpatialInventoryView("preview", true, reordered, 4, 1, 4, true, Status.READY, 20, -16)
				.withInteraction(InventoryInteractionMode.FREE, false), next.withNavigation("r4", false, false))) {
			painter.session.reset();
			painter.draw(view(9, 3, 0, 4), REDUCED, 0);
			painter.draw(next, ANIMATED, 1);
			assertTrue(painter.motion().slide() > 0);
			painter.draw(interruption, ANIMATED, 2);
			assertEquals(0, painter.motion().slide());
			if (interruption.retainedRowKey() != null) {
				assertEquals(1, painter.rows().size());
				assertEquals("r4", ((RowPaint) painter.rows().getFirst().data()).row().key());
				assertNull(painter.motion().thumb());
				assertTrue(painter.footer(600).isEmpty());
				assertTrue(painter.states.stream().noneMatch(s -> s.data() instanceof SpatialOverlayRenderer.InventoryBackPaint
					|| s.data() instanceof SpatialOverlayRenderer.InventoryBackSectorPaint));
			}
		}
	}

	@Test void footerReservesOppositeSidesAndOnlyAdvertisesReselectionWithAnActualFallback() {
		var painter = new Painter();
		var list = view(2, 0, 0, 2);
		painter.draw(list, REDUCED, 0);
		var wide = painter.footer(600);
		assertEquals(2, wide.size(), "a short, non-scrollable list still supports wheel selection");
		assertTrue(wide.getFirst().x() + wide.getFirst().width() <= wide.getLast().x());
		var narrow = painter.footer(80);
		assertTrue(narrow.getFirst().width() < wide.getFirst().width());
		assertTrue(narrow.getFirst().x() + narrow.getFirst().width() <= narrow.getLast().x());
		painter.draw(list.withBackAffordance(true), REDUCED, 1);
		assertNotEquals(wide.getFirst().color(), painter.footer(600).getFirst().color());
		painter.draw(list.withInteraction(InventoryInteractionMode.FREE, true), REDUCED, 2);
		var fallback = (RowPaint) painter.rows().getFirst().data();
		assertTrue(fallback.selected());
		assertNull(fallback.outlineColor());
		assertFalse(((FooterPaint) painter.state(FooterPaint.class).data()).forwardAvailable());
		assertEquals(Component.translatable("pingforit.spatial.inventory.reselect"), painter.footer(600).getLast().text());
		painter.draw(view(0, -1, 0, 2).withInteraction(InventoryInteractionMode.FREE, true), REDUCED, 3);
		assertTrue(painter.footer(600).isEmpty());
		painter.draw(view(1, 0, 0, 2).withInteraction(InventoryInteractionMode.FREE, true), REDUCED, 4);
		assertEquals(1, painter.footer(600).size(), "a single fallback can still be confirmed");
	}

	@Test void narrowScanningTitleRetainsTheProvisionalMarkThroughFinalTextClipping() {
		@NotNull Painter painter = new Painter();
		@NotNull SpatialInventoryView ready = view(300, 122, 120, 4);
		SpatialInventoryView.@NotNull ResourceGroup lane = new SpatialInventoryView.ResourceGroup(InventoryResourceKind.ITEM,
			"items", Status.UPDATING);
		@NotNull SpatialInventoryView scanning = ready.withResourceGroups(List.of(lane));
		painter.draw(scanning, REDUCED, 0);
		// A 20% panel on a 320-unit viewport leaves 56 units for the title. Both the
		// ordinary numeric title and the compact partial title fit, but only one is truthful.
		assertEquals("123/300+", painter.header(64).getString());
		assertEquals(Component.literal("123 / ").append(Component.translatable("pingforit.spatial.inventory.discovered", 300)),
			painter.header(600));
		assertEquals("300+", painter.header(48).getString(), "when even the position cannot fit, retain the discovered count");
		assertEquals("+", painter.header(20).getString(), "never truncate the count into a smaller, apparently final number");
		painter.draw(scanning.withStatusMessage(Component.literal("additional status")), REDUCED, 1);
		assertEquals("123/300+", painter.header(56).getString(), "a trailing ellipsis must not displace the qualifier");
		painter.draw(view(0, -1, 0, 4).withResourceGroups(List.of(lane)), REDUCED, 2);
		assertEquals("0+", painter.header(20).getString(), "an empty scan has no selected position");
		painter.draw(ready, REDUCED, 3);
		assertEquals("123 / 300", painter.header(64).getString());
		painter.draw(scanning.withInteraction(InventoryInteractionMode.FULL_MAPPING, false), REDUCED, 4);
		assertEquals("123 / 300", painter.header(64).getString());
	}

	@Test void anUpdatingLaneQualifiesTheTotalWithoutChangingTheSelectionOrTheFullMappingTitle() {
		var painter = new Painter();
		var ready = view(8, 4, 1, 4);
		var scanning = ready.withResourceGroups(List.of(new SpatialInventoryView.ResourceGroup(InventoryResourceKind.ITEM,
			"items", Status.READY), new SpatialInventoryView.ResourceGroup(InventoryResourceKind.FLUID, "fluids", Status.UPDATING)));
		painter.draw(scanning, REDUCED, 0);
		assertEquals(Component.literal("5 / ").append(Component.translatable("pingforit.spatial.inventory.discovered", 8)), painter.header(600));
		painter.draw(scanning.withInteraction(InventoryInteractionMode.FULL_MAPPING, false), REDUCED, 1);
		assertEquals("5 / 8", painter.header(600).getString());
		assertEquals(1, painter.footer(600).size());
	}
}
