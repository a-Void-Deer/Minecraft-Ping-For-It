package nx.pingwheel.common.render;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.server.packs.resources.ResourceManager;
import org.jetbrains.annotations.NotNullByDefault;
import org.joml.Matrix4f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.UncheckedIOException;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

@NotNullByDefault
class DirectionArrowTextureReloadFailureTest {

	@BeforeAll
	static void bootstrap() {
		RecordingWheelGraphics.bootstrap();
	}

	@Test
	void failedFirstReloadPropagatesAndLeavesTheBorrowedArrowMeshReadable() {
		assertThrows(UncheckedIOException.class,
			() -> DirectionArrowTexture.prepareReload(ResourceManager.Empty.INSTANCE).run());

		try (var storage = new ByteBufferBuilder(256); var mesh = arrowMesh(storage)) {
			// No GL context: a normal return proves the missing shader skipped submission.
			DirectionArrowTexture.submit(mesh, 0xFF64B5F6);
			assertDoesNotThrow(() -> { mesh.vertexBuffer().getFloat(0); });
		}
	}

	private static MeshData arrowMesh(ByteBufferBuilder storage) {
		var vertices = new BufferBuilder(storage, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
		DirectionArrowTexture.addQuad(vertices, new Matrix4f().translation(120f, 480f, 0f));
		return vertices.buildOrThrow();
	}
}
