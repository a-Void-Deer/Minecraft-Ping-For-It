package nx.pingwheel.common.render;

import java.util.List;
import java.util.stream.Stream;

import net.minecraft.client.renderer.RenderType;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Unmodifiable;
import org.joml.Matrix4f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import nx.pingwheel.common.render.RecordingWheelGraphics.Batch;
import nx.pingwheel.common.render.RecordingWheelGraphics.Vertex;

import static nx.pingwheel.common.render.RecordingWheelGraphics.quad;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@NotNullByDefault
class WheelQuadBatchTest {

	private static final int A = 0x66325678;
	private static final int X = 0x88452781;
	private static final int B = 0xAAF1C382;

	@BeforeAll static void bootstrap() { RecordingWheelGraphics.bootstrap(); }

	@Test
	void unmanagedFirstOrdinaryQuadDoesNotMoveTheHostsFixedLayerBehindTheRest() throws ReflectiveOperationException {
		var graphics = new RecordingWheelGraphics();
		graphics.queueMarker(RecordingWheelGraphics.foreignType(), X);
		var batch = new WheelQuadBatch(graphics);
		batch.fill(0, -24, 1, -23, A);
		batch.fill(0, -24, 1, -23, B);
		batch.finish();
		assertEquals(List.of(
			new Batch(RenderType.gui(), quad(0, -24, 1, 1, 0, A), null),
			new Batch(RecordingWheelGraphics.foreignType(), quad(0, -24, 1, 1, 0, X), null),
			new Batch(RenderType.gui(), quad(0, -24, 1, 1, 0, B), null)), graphics.batches(),
			"vanilla's first unmanaged fill submits shared A and then fixed X before later B");
	}

	@Test
	void knownCleanRunKeepsReversedBoundsTransparentAndDegenerateQuadsAcrossPoses() throws ReflectiveOperationException {
		var graphics = new RecordingWheelGraphics();
		var batch = new WheelQuadBatch(graphics);
		batch.hardFlush();
		graphics.pose().translate(3, 7, 5);
		var caller = new Matrix4f(graphics.pose().last().pose());
		batch.fill(4, 5, 1, 2, A);
		graphics.pose().pushPose();
		graphics.pose().translate(8, 9, 2);
		graphics.pose().scale(2, 3, 1);
		batch.fill(2, 4, 2, 1, 0x00123456);
		graphics.pose().popPose();
		batch.finish();
		assertEquals(1, graphics.batches().size(), "both real fills belong to the same compatible run");
		@Unmodifiable List<Vertex> vertices = graphics.batches().getFirst().vertices();
		assertEquals(8, vertices.size());
		RecordingWheelGraphics.assertQuad(vertices, 0, quad(4, 9, 3, 3, 5, A));
		RecordingWheelGraphics.assertQuad(vertices, 1, quad(15, 19, 0, 9, 7, 0x00123456));
		assertEquals(caller, graphics.pose().last().pose());
		assertTrue(graphics.pose().clear());
	}

	@Test
	@SuppressWarnings("deprecation") // Deliberately exercise stock drawManaged.
	void managedOrdinaryTailPaintsInSavedPoseWithoutFlushingBeforeTheHost() throws ReflectiveOperationException {
		var graphics = new RecordingWheelGraphics();
		// The actual vanilla managed entry, not a flag in the recorder. Establish a hard-clean run
		// before queuing its single ordinary fill, so the saved-tail route is exercised.
		graphics.drawManaged(() -> {
			var batch = new WheelQuadBatch(graphics);
			batch.hardFlush();
			graphics.pose().pushPose();
			graphics.pose().translate(10, 30, 4);
			batch.fill(0, 0, 1, 1, A);
			graphics.pose().popPose();
			batch.finish();
			assertTrue(graphics.batches().isEmpty(), "the real managed host still owns submission");
			graphics.fill(15, 20, 16, 21, B);
			assertTrue(graphics.batches().isEmpty());
		});
		assertEquals(List.of(new Batch(RenderType.gui(),
			Stream.concat(quad(10, 30, 1, 1, 4, A).stream(), quad(15, 20, 1, 1, 0, B).stream()).toList(), null)),
			graphics.batches());
	}

	@Test
	void emptyFinishLeavesHostWorkAloneButHardAndSingleGuideBoundariesSeparateIt() throws ReflectiveOperationException {
		var graphics = new RecordingWheelGraphics();
		graphics.queueMarker(RecordingWheelGraphics.foreignType(), X);
		var batch = new WheelQuadBatch(graphics);
		batch.finish();
		assertTrue(graphics.batches().isEmpty(), "an empty frame must not drain a host layer");
		batch.hardFlush();
		batch.guideFill(0, -24, 1, -23, A);
		batch.finish();
		graphics.fill(0, -24, 1, -23, B);
		assertEquals(List.of(
			new Batch(RecordingWheelGraphics.foreignType(), quad(0, -24, 1, 1, 0, X), null),
			new Batch(RenderType.gui(), quad(0, -24, 1, 1, 0, A), null),
			new Batch(RenderType.gui(), quad(0, -24, 1, 1, 0, B), null)), graphics.batches());
	}
}
