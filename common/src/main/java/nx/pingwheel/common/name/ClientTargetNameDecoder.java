package nx.pingwheel.common.name;

import java.time.Duration;
import java.util.Objects;

import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;

import nx.pingwheel.common.domain.MarkerId;
import nx.pingwheel.common.diagnostics.DiagnosticChannel;
import nx.pingwheel.common.diagnostics.Diagnostics;
import nx.pingwheel.common.util.SafeExceptionReport;
import org.apache.logging.log4j.Level;

/**
 * Client-side decoding of authoritative target name JSON into display
 * components, using the current level's registry access.
 *
 * <p>Malformed or unparseable payloads never crash the HUD: they fall back to
 * the {@link TargetNameComposer#unknown() unknown} display name. Production
 * failures emit lazy, bounded, rate-limited DEBUG diagnostics carrying the
 * marker id and original exception details, without separately attaching JSON.
 *
 * <p>The logger is injectable and defaults to a no-op, so pure tests never
 * initialize the game logger; the client composition root wires
 * {@link Logger#global()} once during initialization.
 */
public final class ClientTargetNameDecoder {

	private static final DiagnosticChannel DECODE_FAILURE =
		DiagnosticChannel.interval("target-name-decode", Duration.ofSeconds(10));

	private ClientTargetNameDecoder() {}

	/**
	 * A tiny, injectable debug logger for name decode failures.
	 */
	@FunctionalInterface
	public interface Logger {

		/**
		 * Emits a debug message with {@code {}} placeholder arguments.
		 */
		void debug(String message, Object... args);

		/** Reports a decode failure without attaching an unbounded logger throwable. */
		default void debugException(MarkerId markerId, Throwable failure) {
			debug(SafeExceptionReport.singleLine(SafeExceptionReport.formatWithContext(
				"The client could not decode the target name JSON for markerId=" + markerId.value()
					+ ", so it will display the unknown target name instead.",
				failure)));
		}

		/**
		 * A logger that discards every record.
		 */
		static Logger noop() {
			return new Logger() {
				@Override
				public void debug(String message, Object... args) {
					// intentionally empty
				}

				@Override
				public void debugException(MarkerId markerId, Throwable failure) {
					// Do not format discarded reports.
				}
			};
		}

		/**
		 * A logger backed by the explicit CLIENT diagnostic side.
		 *
		 * <p>General detail and exception reports are formatted lazily only at the
		 * DEBUG disclosure profile; this factory initializes no platform state.
		 */
		static Logger global() {
			return new Logger() {
				@Override
				public void debug(String message, Object... args) {
					Diagnostics.client().atDebug().debug(() -> format(message, args));
				}

				@Override
				public void debugException(MarkerId markerId, Throwable failure) {
					Diagnostics.client().atDebug().rateLimited(DECODE_FAILURE).report(Level.DEBUG,
						"target-name-decode", "decode-fallback",
						"The client could not decode the target name JSON and will display the unknown target name instead.",
						() -> "markerId=" + markerId.value(), failure);
				}
			};
		}

		private static String format(String message, Object[] args) {
			StringBuilder formatted = new StringBuilder(message);
			for (Object arg : args) {
				int placeholder = formatted.indexOf("{}");
				if (placeholder < 0) break;
				formatted.replace(placeholder, placeholder + 2, String.valueOf(arg));
			}
			return formatted.toString();
		}
	}

	private static volatile Logger logger = Logger.noop();

	/**
	 * Replaces the logger used for decode-failure debug records.
	 */
	public static void setLogger(Logger logger) {
		ClientTargetNameDecoder.logger = Objects.requireNonNull(logger, "logger");
	}

	/**
	 * Decodes an authoritative name payload with the given registry access.
	 *
	 * <p>A parse failure falls back to the unknown display name; it never
	 * propagates to the caller.
	 */
	public static Component decode(MarkerId markerId, TargetNameJson json, HolderLookup.Provider registryAccess) {
		Objects.requireNonNull(markerId, "markerId");
		Objects.requireNonNull(json, "json");
		Objects.requireNonNull(registryAccess, "registryAccess");

		try {
			return Component.Serializer.fromJson(json.value(), registryAccess);
		} catch (RuntimeException e) {
			logger.debugException(markerId, e);
			return TargetNameComposer.unknown();
		}
	}
}
