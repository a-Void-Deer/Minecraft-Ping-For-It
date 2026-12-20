package nx.pingwheel.neoforge.integration.create;

import net.minecraft.world.level.BlockGetter;
import nx.pingwheel.common.diagnostics.DiagnosticLogger;
import nx.pingwheel.common.diagnostics.DiagnosticChannel;
import java.time.Duration;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/** Create-free reflective boundary; unavailable native bounds never authorize coarse picking. */
@NotNullByDefault
final class CreateContraptionNativeBounds {
	private static final DiagnosticChannel REPORTS = DiagnosticChannel.interval("create-contraption-native-bounds", Duration.ofSeconds(10));

	private CreateContraptionNativeBounds() {}

	static @Nullable BlockGetter lookup(Class<?> contraptionType, Object contraption, DiagnosticLogger diagnostics) {
		try {
			Method method = contraptionType.getMethod("getContraptionWorld");
			@Nullable Object value = method.invoke(contraption);
			return value instanceof BlockGetter blockGetter ? blockGetter : null;
		} catch (NoSuchMethodException | IllegalAccessException failure) {
			report(contraptionType, failure, diagnostics);
			return null;
		} catch (InvocationTargetException failure) {
			@Nullable Throwable cause = failure.getCause();
			if (cause instanceof RuntimeException runtimeFailure) {
				throw runtimeFailure;
			}
			if (cause instanceof Error error) {
				throw error;
			}
			report(contraptionType, failure, diagnostics);
			return null;
		}
	}

	private static void report(Class<?> type, Throwable failure, DiagnosticLogger diagnostics) {
		diagnostics.atNormal().rateLimited(REPORTS).report(org.apache.logging.log4j.Level.WARN, "create-contraption-native-bounds",
			"native-bounds-unavailable",
			switch (failure) {
				case NoSuchMethodException ignored -> "The Create contraption world getter was missing, so the exact raycast could not read native bounds.";
				case IllegalAccessException ignored -> "Access to the Create contraption world getter was denied, so the exact raycast could not read native bounds.";
				default -> "The Create contraption world getter threw an exception, so the exact raycast could not read native bounds.";
			},
			() -> "class=" + type.getName(), failure);
	}
}
