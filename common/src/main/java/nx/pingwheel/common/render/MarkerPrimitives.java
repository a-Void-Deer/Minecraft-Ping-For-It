package nx.pingwheel.common.render;

import org.jetbrains.annotations.NotNullByDefault;
import org.joml.Matrix4f;

/** Flat marker geometry, captured at the caller's current pose. */
@NotNullByDefault
interface MarkerPrimitives {
	/** Establishes draw order for an immediate native item. Zero alpha omits its backplate. */
	void beforeItem(Matrix4f pose, int backplateArgb);
	void fill(Matrix4f pose, float left, float top, float right, float bottom, int color);
	void texture(Matrix4f pose, int size, int color);
	void arrow(Matrix4f pose, int color, float halfSide);
}
