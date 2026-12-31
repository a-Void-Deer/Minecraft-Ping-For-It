package nx.pingwheel.common.render;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import com.mojang.blaze3d.vertex.VertexSorting;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.NotNullByDefault;
import org.joml.Vector3f;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Sorts the batch's validated, writable, not-yet-indexed private quads. */
@NotNullByDefault
final class MarkerHudQuadSorting {
	private MarkerHudQuadSorting() {}

	static void sort(@NotNull MeshData mesh, @NotNull ByteBufferBuilder storage) {
		@NotNull var state = mesh.drawState();
		@NotNull var format = state.format();
		int stride = format.getVertexSize(), position = format.getOffset(VertexFormatElement.POSITION);
		// MC 1.21.1 truncates the stride to whole floats and uses the POSITION byte offset as a float index.
		if (stride % Float.BYTES == 0 && position == 0) {
			mesh.sortQuads(storage, VertexSorting.ORTHOGRAPHIC_Z);
			return;
		}

		int quads = state.vertexCount() / 4;
		if (quads < 2) return;
		@NotNull var bytes = mesh.vertexBuffer().order(ByteOrder.nativeOrder());
		int firstZ = bytes.position() + position + 2 * Float.BYTES;
		if (inOrder(bytes, firstZ, stride, quads)) return;

		@NotNull Vector3f @NotNull [] centers = new Vector3f[quads];
		for (int i = 0; i < quads; i++) centers[i] = new Vector3f(0, 0, depth(bytes, firstZ, stride, i));
		// Move whole quads so sequential indices draw the same stable order in one submission.
		permute(bytes, 4 * stride, VertexSorting.ORTHOGRAPHIC_Z.sort(centers));
	}

	private static float depth(@NotNull ByteBuffer bytes, int firstZ, int stride, int quad) {
		int z = firstZ + quad * 4 * stride;
		return (bytes.getFloat(z) + bytes.getFloat(z + 2 * stride)) / 2f;
	}

	private static boolean inOrder(@NotNull ByteBuffer bytes, int firstZ, int stride, int quads) {
		float previous = depth(bytes, firstZ, stride, 0);
		for (int i = 1; i < quads; i++) {
			float next = depth(bytes, firstZ, stride, i);
			// ORTHOGRAPHIC_Z sorts descending by -Z, including signed zero and NaN.
			if (Float.compare(-next, -previous) > 0) return false;
			previous = next;
		}
		return true;
	}

	private static void permute(@NotNull ByteBuffer bytes, int quadBytes, int @NotNull [] order) {
		int base = bytes.position();
		byte @NotNull [] saved = new byte[quadBytes];
		for (int start = 0; start < order.length; start++) {
			if (order[start] == start) continue;
			bytes.get(base + start * quadBytes, saved);
			// Each destination names its source. Mark a destination fixed as we fill it.
			int dest = start;
			while (order[dest] != start) {
				int source = order[dest];
				bytes.put(base + dest * quadBytes, bytes, base + source * quadBytes, quadBytes);
				order[dest] = dest;
				dest = source;
			}
			bytes.put(base + dest * quadBytes, saved);
			order[dest] = dest;
		}
	}
}
