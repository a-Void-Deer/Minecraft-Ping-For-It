package nx.pingwheel.common.integration.ixeris.client;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import nx.pingwheel.common.diagnostics.DiagnosticChannel;
import nx.pingwheel.common.diagnostics.Diagnostics;
import org.apache.logging.log4j.Level;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/** Optional dispatch of native cursor writes to the thread that owns the GLFW window. */
@NotNullByDefault
public final class IxerisCursorDispatch {
	private static final @NotNull DiagnosticChannel FAILURES =
		DiagnosticChannel.interval("ixeris-cursor", Duration.ofSeconds(10));

	private IxerisCursorDispatch() {}

	@NotNullByDefault
	private static final class Lazy {
		private static final @Nullable Api API = discover(IxerisCursorDispatch.class.getClassLoader());
	}

	/** Returns null for a direct call. Queued operations must not access Minecraft state. */
	public static @Nullable CompletableFuture<@Nullable Void> submit(@NotNull Runnable operation) {
		return submit(operation, Lazy.API);
	}

	static @Nullable CompletableFuture<@Nullable Void> submit(@NotNull Runnable operation, @NotNull ClassLoader loader) {
		return submit(operation, discover(loader));
	}

	private static @Nullable CompletableFuture<@Nullable Void> submit(@NotNull Runnable operation, @Nullable Api api) {
		if (api != null && api.needsDispatch()) {
			@NotNull AtomicBoolean claimed = new AtomicBoolean();
			@NotNull CompletableFuture<@Nullable Void> completion = new CompletableFuture<>();
			@NotNull Runnable task = () -> {
				if (!claimed.compareAndSet(false, true) || completion.isCancelled()) return;
				try {
					operation.run();
					completion.complete(null);
				} catch (@NotNull Throwable failure) {
					completion.completeExceptionally(failure);
				}
			};
			try {
				api.runLater.invokeExact(task);
				return completion;
			} catch (@NotNull Throwable failure) {
				// A throw can follow enqueue. Fence a late callback or keep the already-started write's future.
				boolean started = !claimed.compareAndSet(false, true);
				report("submission-failed", failure, started);
				if (started) return completion;
			}
		}
		operation.run();
		return null;
	}

	@NotNullByDefault
	private record Api(@NotNull MethodHandle initialized, @NotNull MethodHandle onMainThreadOrInit,
		@NotNull MethodHandle runLater) {
		private boolean needsDispatch() {
			try {
				return (boolean) initialized.invokeExact() && !(boolean) onMainThreadOrInit.invokeExact();
			} catch (@NotNull Throwable failure) {
				report("thread-check-failed", failure, false);
				return false;
			}
		}
	}

	private static @Nullable Api discover(@NotNull ClassLoader loader) {
		try {
			@NotNull Class<?> type = Class.forName("me.decce.ixeris.api.IxerisApi", false, loader);
			MethodHandles.@NotNull Lookup lookup = MethodHandles.publicLookup();
			@NotNull MethodType predicate = MethodType.methodType(boolean.class);
			@Nullable Object instance = lookup.findStatic(type, "getInstance", MethodType.methodType(type)).invoke();
			if (instance == null) return null;
			return new Api(lookup.findVirtual(type, "isInitialized", predicate).bindTo(instance),
				lookup.findVirtual(type, "isOnMainThreadOrInit", predicate).bindTo(instance),
				lookup.findVirtual(type, "runLaterOnMainThread", MethodType.methodType(void.class, Runnable.class)).bindTo(instance));
		} catch (@NotNull ClassNotFoundException absent) {
			return null;
		} catch (@NotNull Throwable failure) {
			report("discovery-failed", failure, false);
			return null;
		}
	}

	private static void report(@NotNull String reason, @NotNull Throwable failure, boolean started) {
		if (failure instanceof Error fatal && !(fatal instanceof LinkageError)) throw fatal;
		Diagnostics.client().atNormal().rateLimited(FAILURES).report(Level.WARN, "ixeris/cursor", reason,
			started ? "Ixeris reported a submission failure after the cursor operation started. The wheel will not repeat it."
				: "The wheel could not dispatch a cursor operation through Ixeris and will call GLFW directly.",
			null, failure);
	}
}
