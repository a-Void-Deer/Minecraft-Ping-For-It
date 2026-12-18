package nx.pingwheel.common.client;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import com.google.gson.JsonParser;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import nx.pingwheel.common.interaction.state.PingInteractionAction;
import nx.pingwheel.common.testing.DiagnosticLogCapture;
import org.apache.logging.log4j.Level;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

@NotNullByDefault
class WheelFailureNoticeTest {
	private static final @Unmodifiable List<String> LOCALES = List.of(
		"de_de", "en_us", "es_ar", "fr_fr", "pl_pl", "tr_tr", "zh_cn", "zh_tw");

	@Test
	void everyLocaleHasOneWheelFailurePlaceholder() throws IOException {
		for (String locale : LOCALES) {
			try (@Nullable var stream = getClass().getClassLoader().getResourceAsStream(
				"assets/pingforit/lang/" + locale + ".json")) {
				assertNotNull(stream, locale);
				var translations = JsonParser.parseString(new String(stream.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
				assertTrue(translations.has(WheelFailureNotice.MESSAGE_KEY), locale);
				String text = translations.get(WheelFailureNotice.MESSAGE_KEY).getAsString();
				assertFalse(text.isBlank(), locale);
				assertEquals(1, text.split("%s", -1).length - 1, locale);
				assertFalse(text.replace("%s", "").contains("%"), locale);
				assertTrue(text.formatted("IllegalStateException").contains("IllegalStateException"), locale);
			}
		}
	}

	@Test
	void showsLocalizedNoticeWithOnlySimpleTypeOnceAndWithoutReentryOrSecondRecipient() {
		var gate = new AtomicBoolean();
		var first = new ArrayList<Component>();
		var second = new ArrayList<Component>();
		Throwable failure = new IllegalStateException("secret-message", new IOException("secret-cause"));

		WheelFailureNotice.showOnce(failure, gate, () -> message -> {
			WheelFailureNotice.showOnce(new IllegalStateException("reentrant"), gate, () -> nested -> first.add(nested));
			first.add(message);
		});
		WheelFailureNotice.showOnce(new IllegalStateException("second"), gate, () -> message -> second.add(message));

		assertTrue(gate.get());
		assertEquals(1, first.size());
		assertTrue(second.isEmpty());
		Component notice = first.getFirst();
		assertEquals(MinecraftLocalErrorSink.PREFIX_KEY,
			assertInstanceOf(TranslatableContents.class, notice.getContents()).getKey());
		assertEquals(PingInteractionAction.TargetGone.TARGET_GONE_COLOR,
			Objects.requireNonNull(notice.getStyle().getColor()).getValue());
		var sentence = assertInstanceOf(TranslatableContents.class, notice.getSiblings().getFirst().getContents());
		assertEquals(WheelFailureNotice.MESSAGE_KEY, sentence.getKey());
		assertEquals(1, sentence.getArgs().length);
		assertEquals("IllegalStateException", assertInstanceOf(String.class, sentence.getArgs()[0]));
		assertEquals("Throwable", WheelFailureNotice.failureTypeName(null));
		assertEquals("Throwable", WheelFailureNotice.failureTypeName(new RuntimeException("secret") {}));
	}

	@Test
	void unavailablePlayerDoesNotConsumeTheOnceOpportunity() {
		var gate = new AtomicBoolean();
		var delivered = new ArrayList<Component>();

		WheelFailureNotice.showOnce(new IllegalStateException("first"), gate, () -> null);
		assertFalse(gate.get());
		WheelFailureNotice.showOnce(new IllegalStateException("second"), gate, () -> message -> delivered.add(message));
		WheelFailureNotice.showOnce(new IllegalStateException("third"), gate, () -> message -> delivered.add(message));

		assertTrue(gate.get());
		assertEquals(1, delivered.size());
	}

	@Test
	void deliveryFailuresAreLoggedWithoutRetryAndFatalErrorsPropagate() {
		var gate = new AtomicBoolean();
		var attempts = new AtomicInteger();
		Throwable wheelFailure = new IllegalStateException("wheel-sentinel");

		try (var logs = new DiagnosticLogCapture()) {
			assertDoesNotThrow(() -> WheelFailureNotice.showOnce(wheelFailure, gate, () -> message -> {
				attempts.incrementAndGet();
				throw new IllegalStateException("send-sentinel");
			}));
			assertTrue(gate.get());
			assertEquals(1, attempts.get());
			WheelFailureNotice.showOnce(wheelFailure, gate, () -> message -> attempts.incrementAndGet());
			assertEquals(1, attempts.get());

			var event = logs.operation("chat/wheel-failure-notice").getFirst();
			assertEquals(Level.WARN, event.getLevel());
			String report = event.getMessage().getFormattedMessage();
			assertTrue(report.contains("handling=delivery-failed"), report);
			assertFalse(report.contains("wheel-sentinel"), report);
			assertFalse(report.contains("send-sentinel"), report);

			var linkageGate = new AtomicBoolean();
			assertDoesNotThrow(() -> WheelFailureNotice.showOnce(wheelFailure, linkageGate,
				() -> message -> { throw new LinkageError("link-sentinel"); }));
			assertTrue(linkageGate.get());
			assertEquals(2, logs.operation("chat/wheel-failure-notice").size());
		}

		var fatal = new OutOfMemoryError("fatal-sentinel");
		assertSame(fatal, assertThrows(OutOfMemoryError.class, () -> WheelFailureNotice.showOnce(
			wheelFailure, new AtomicBoolean(), () -> message -> { throw fatal; })));
	}
}
