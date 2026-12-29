package nx.pingwheel.common.integration.ixeris.client;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Consumer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import static org.junit.jupiter.api.Assertions.*;

@NotNullByDefault
class IxerisCursorDispatchTest {
	private final @NotNull ApiLoader loader = new ApiLoader();
	private int writes;

	@Test void absentApiWritesOnceInline() {
		assertNull(IxerisCursorDispatch.submit(() -> writes++, ClassLoader.getPlatformClassLoader()));
		assertEquals(1, writes);
	}

	@Test void singletonWithoutDispatchMethodsWritesOnceInline() throws ReflectiveOperationException {
		loader.install(Object.class);
		assertNull(IxerisCursorDispatch.submit(() -> writes++, loader));
		assertEquals(1, writes);
	}

	@ParameterizedTest @CsvSource({"true, true", "false, false", "false, true"})
	void disabledOrCurrentThreadWritesOnceInline(boolean initialized, boolean onMain) throws ReflectiveOperationException {
		@NotNull Api api = loader.install(Api.class);
		api.initialized = initialized;
		api.onMain = onMain;
		assertNull(IxerisCursorDispatch.submit(() -> writes++, loader));
		assertEquals(1, writes);
		assertTrue(api.queue.isEmpty());
	}

	@Test void laterThreadNoticesCompletionOnlyAfterTheWrite() throws ReflectiveOperationException {
		@NotNull Api api = loader.install(Api.class);
		@NotNull List<@NotNull String> events = new ArrayList<>();
		@NotNull var future = submitDeferred(() -> events.add("write"));
		future.thenRun(() -> events.add("complete"));
		assertTrue(events.isEmpty());
		assertEquals(1, api.queue.size());
		api.queue.remove().run();
		assertEquals(List.of("write", "complete"), events);
	}

	@Test void cancellingBeforeTheQueueDrainsPreventsAStaleWarp() throws ReflectiveOperationException {
		@NotNull Api api = loader.install(Api.class);
		@NotNull var future = submitDeferred(() -> writes++);
		assertTrue(future.cancel(false));
		api.queue.remove().run();
		assertEquals(0, writes);
		assertTrue(future.isCancelled());
	}

	@ParameterizedTest @ValueSource(booleans = {false, true})
	void dispatchFailureAfterEnqueueOrExecutionNeverWritesTwice(boolean alreadyRan) throws ReflectiveOperationException {
		@NotNull Api api = loader.install(Api.class);
		api.dispatch = operation -> {
			if (alreadyRan) operation.run(); else api.queue.add(operation);
			throw new IllegalStateException("dispatch failed after accepting the callback");
		};
		IxerisCursorDispatch.submit(() -> writes++, loader);
		assertEquals(1, writes);
		if (!alreadyRan) {
			api.queue.remove().run();
			assertEquals(1, writes);
		}
	}

	@Test void queuedWriteFailureCompletesTheFutureExceptionally() throws ReflectiveOperationException {
		@NotNull Api api = loader.install(Api.class);
		@NotNull var failure = new IllegalStateException("write failed");
		@NotNull var future = submitDeferred(() -> { throw failure; });
		api.queue.remove().run();
		assertTrue(future.isCompletedExceptionally());
		assertSame(failure, assertThrows(CompletionException.class, future::join).getCause());
	}

	private @NotNull CompletableFuture<@Nullable Void> submitDeferred(@NotNull Runnable operation) {
		@Nullable CompletableFuture<@Nullable Void> future = IxerisCursorDispatch.submit(operation, loader);
		assertNotNull(future);
		assertFalse(future.isDone());
		return future;
	}

	@NotNullByDefault
	public static class Api {
		boolean initialized = true, onMain;
		final @NotNull ArrayDeque<@NotNull Runnable> queue = new ArrayDeque<>();
		@NotNull Consumer<@NotNull Runnable> dispatch = queue::add;
		public boolean isInitialized() { return initialized; }
		public boolean isOnMainThreadOrInit() { return onMain; }
		public void runLaterOnMainThread(@NotNull Runnable operation) { dispatch.accept(operation); }
	}

	/** Only this loader sees the optional binary name. The generated singleton inherits the selected API. */
	@NotNullByDefault
	private static final class ApiLoader extends ClassLoader {
		private ApiLoader() { super(Api.class.getClassLoader()); }

		private <T> @NotNull T install(@NotNull Class<@NotNull T> base) throws ReflectiveOperationException {
			@NotNull String name = "me/decce/ixeris/api/IxerisApi";
			@NotNull String descriptor = "L" + name + ";";
			@NotNull var writer = new ClassWriter(0);
			writer.visit(Opcodes.V21, Opcodes.ACC_PUBLIC, name, null, Type.getInternalName(base), null);
			writer.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "instance", descriptor, null, null).visitEnd();
			@NotNull var constructor = writer.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
			constructor.visitCode();
			constructor.visitVarInsn(Opcodes.ALOAD, 0);
			constructor.visitMethodInsn(Opcodes.INVOKESPECIAL, Type.getInternalName(base), "<init>", "()V", false);
			constructor.visitInsn(Opcodes.RETURN);
			constructor.visitMaxs(1, 1);
			constructor.visitEnd();
			@NotNull var getter = writer.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "getInstance", "()" + descriptor, null, null);
			getter.visitCode();
			getter.visitFieldInsn(Opcodes.GETSTATIC, name, "instance", descriptor);
			getter.visitInsn(Opcodes.ARETURN);
			getter.visitMaxs(1, 0);
			getter.visitEnd();
			writer.visitEnd();
			byte @NotNull @Unmodifiable [] bytes = writer.toByteArray();
			@NotNull var type = defineClass(name.replace('/', '.'), bytes, 0, bytes.length).asSubclass(base);
			@NotNull T instance = type.getConstructor().newInstance();
			type.getField("instance").set(null, instance);
			return instance;
		}
	}
}
