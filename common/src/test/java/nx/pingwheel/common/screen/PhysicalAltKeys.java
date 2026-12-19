package nx.pingwheel.common.screen;

import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.CallbackI;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.Pointer;
import org.lwjgl.system.libffi.FFICIF;
import org.lwjgl.system.libffi.LibFFI;

import java.lang.reflect.Field;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_ALT;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT_ALT;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_UNKNOWN;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;

/** Let native Screen modifier checks read a headless keyboard and count physical Alt samples. */
@NotNullByDefault
final class PhysicalAltKeys implements AutoCloseable {
	// The JVM can inline GLFW's final GetKey address. Even tests that only need released
	// Shift must install this same long-lived callback. Only the current scope owns state.
	private static final GetKeyCallback CALLBACK = new GetKeyCallback();
	private static volatile @Nullable PhysicalAltKeys active;

	private final @Nullable PhysicalAltKeys previousScope;
	private final Class<?> unsafeClass = Class.forName("sun.misc.Unsafe");
	private final Object unsafe;
	private final Object functionBase;
	private final long functionOffset;
	private final long previousFunction;
	private int heldKey = GLFW_KEY_UNKNOWN;
	private int leftReads;
	private int rightReads;

	PhysicalAltKeys() throws ReflectiveOperationException {
		var unsafeField = this.unsafeClass.getDeclaredField("theUnsafe");
		unsafeField.setAccessible(true);
		this.unsafe = Objects.requireNonNull(unsafeField.get(null));
		var function = Class.forName("org.lwjgl.glfw.GLFW$Functions").getDeclaredField("GetKey");
		this.functionBase = Objects.requireNonNull(this.unsafeClass.getMethod("staticFieldBase", Field.class)
			.invoke(this.unsafe, function));
		this.functionOffset = (long) this.unsafeClass.getMethod("staticFieldOffset", Field.class)
			.invoke(this.unsafe, function);
		this.previousFunction = function.getLong(null);
		this.previousScope = active;
		this.writeFunction(CALLBACK.address);
		active = this;
	}

	static void hold(int key) {
		Objects.requireNonNull(active).heldKey = key;
	}

	static void release() {
		hold(GLFW_KEY_UNKNOWN);
	}

	static void assertReads(int openings) {
		var keys = Objects.requireNonNull(active);
		// Screen.hasAltDown short-circuits the two physical keys. The first is
		// queried once per sample; counting both together would double-count releases.
		assertEquals(openings, Math.max(keys.leftReads, keys.rightReads),
			"one physical Alt/Option sample per successful opening, never while browsing or confirming");
	}

	private boolean isPressed(int key) {
		if (key == GLFW_KEY_LEFT_ALT) this.leftReads++;
		if (key == GLFW_KEY_RIGHT_ALT) this.rightReads++;
		return key != GLFW_KEY_UNKNOWN && this.heldKey == key;
	}

	private void writeFunction(long address) throws ReflectiveOperationException {
		this.unsafeClass.getMethod("putLongVolatile", Object.class, long.class, long.class)
			.invoke(this.unsafe, this.functionBase, this.functionOffset, address);
	}

	@Override
	public void close() throws ReflectiveOperationException {
		active = this.previousScope;
		this.writeFunction(this.previousFunction);
	}

	@NotNullByDefault
	private static final class GetKeyCallback implements CallbackI {
		private final FFICIF callInterface = FFICIF.calloc();
		private final PointerBuffer argumentTypes = MemoryUtil.memAllocPointer(2);
		private final long address;

		private GetKeyCallback() {
			this.argumentTypes.put(0, LibFFI.ffi_type_pointer.address())
				.put(1, LibFFI.ffi_type_sint32.address());
			assertEquals(LibFFI.FFI_OK,
				LibFFI.ffi_prep_cif(this.callInterface, LibFFI.FFI_DEFAULT_ABI, LibFFI.ffi_type_sint32,
					this.argumentTypes));
			this.address = CallbackI.super.address();
		}

		@Override
		public FFICIF getCallInterface() {
			return this.callInterface;
		}

		@Override
		public void callback(long result, long arguments) {
			int key = MemoryUtil.memGetInt(MemoryUtil.memGetAddress(arguments + Pointer.POINTER_SIZE));
			@Nullable var keys = active;
			MemoryUtil.memPutInt(result, keys != null && keys.isPressed(key) ? GLFW_PRESS : GLFW_RELEASE);
		}
	}
}
