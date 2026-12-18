package nx.pingwheel.common.render;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.server.packs.resources.ResourceManager;
import nx.pingwheel.common.diagnostics.LoggingProfile;
import nx.pingwheel.common.testing.DiagnosticLogCapture;
import org.apache.logging.log4j.Level;
import org.jetbrains.annotations.NotNullByDefault;
import org.joml.Matrix4f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.UncheckedIOException;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

@NotNullByDefault
class DirectionArrowTextureReloadFailureTest {

	@BeforeAll
	static void bootstrap() {
		RecordingWheelGraphics.bootstrap();
	}

	@Test
	void failedFirstReloadPropagatesAndLeavesTheBorrowedArrowMeshReadable() {
		try (var logs = new DiagnosticLogCapture()) {
			Runnable publish = DirectionArrowTexture.prepareReload(ResourceManager.Empty.INSTANCE);
			assertEquals(1, logs.operation("handling=transparent-mask").size());
			assertEquals(Level.WARN, logs.operation("site=marker-arrow/mask").getFirst().getLevel());
			assertTrue(logs.operation("site=marker-arrow/reload").isEmpty());
			assertThrows(UncheckedIOException.class, publish::run);
			assertEquals(1, logs.operation("handling=publish-failed").size());
			var event = logs.operation("site=marker-arrow/reload").getFirst();
			assertEquals(Level.ERROR, event.getLevel());
			assertFalse(event.getMessage().getFormattedMessage().contains("pingforit_direction_arrow"));
		}

		try (var storage = new ByteBufferBuilder(256); var mesh = arrowMesh(storage);
			var logs = new DiagnosticLogCapture(LoggingProfile.DEEP)) {
			// No GL context: a normal return proves the missing shader skipped submission.
			DirectionArrowTexture.submit(mesh, 0xFF64B5F6);
			DirectionArrowTexture.submit(mesh, 0xFF64B5F6);
			assertEquals(1, logs.operation("site=marker-arrow/pass").size());
			assertTrue(logs.operation("handling=no-shader").getFirst().getMessage().getFormattedMessage()
				.contains("pingforit_direction_arrow"));
			assertDoesNotThrow(() -> { mesh.vertexBuffer().getFloat(0); });
		}
	}

	private static MeshData arrowMesh(ByteBufferBuilder storage) {
		var vertices = new BufferBuilder(storage, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
		DirectionArrowTexture.addQuad(vertices, new Matrix4f().translation(120f, 480f, 0f));
		return vertices.buildOrThrow();
	}
}
