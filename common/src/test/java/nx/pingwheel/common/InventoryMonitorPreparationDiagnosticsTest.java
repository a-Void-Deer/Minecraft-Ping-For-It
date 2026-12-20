package nx.pingwheel.common;

import com.mojang.blaze3d.platform.Window;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.StringSplitter;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.FormattedCharSequence;
import nx.pingwheel.common.client.ClientPingRuntime;
import nx.pingwheel.common.diagnostics.LoggingProfile;
import nx.pingwheel.common.monitor.MonitorSchema.Metric;
import nx.pingwheel.common.render.InventoryMonitorHud;
import nx.pingwheel.common.render.InventoryMonitorHudDiagnostics;
import nx.pingwheel.common.screen.OptionUtils;
import nx.pingwheel.common.testing.DiagnosticLogCapture;
import org.apache.logging.log4j.Level;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

@NotNullByDefault
class InventoryMonitorPreparationDiagnosticsTest {
	@BeforeAll static void bootstrap() { SharedConstants.tryDetectVersion(); Bootstrap.bootStrap(); }

	@Test
	void failureClearsPreparedInvalidatesLayoutAndRecoveryIsDeepOnly() throws Exception {
		InventoryMonitorHudDiagnostics.reset();
		@Nullable var previousGame = CommonClient.Game;
		@Nullable var previousRuntime = getStatic(CommonClient.class, "pingRuntime");
		@Nullable var previousPrepared = getStatic(CommonClient.class, "monitorPrepared");
		@Nullable var previousViewport = getStatic(CommonClient.class, "monitorViewport");
		var prepare = CommonClient.class.getDeclaredMethod("prepareMonitorView");
		prepare.setAccessible(true);
		try {
			var font = new TestFont();
			var game = allocate(Minecraft.class);
			var options = allocate(Options.class);
			var forceUnicode = OptionUtils.ofBool("test.force", () -> true, ignored -> {});
			var japanese = OptionUtils.ofBool("test.japanese", () -> false, ignored -> {});
			setField(Options.class, options, "forceUnicodeFont", forceUnicode);
			setField(Options.class, options, "japaneseGlyphVariants", japanese);
			var window = allocate(Window.class);
			setField(Window.class, window, "guiScaledWidth", 320);
			setField(Window.class, window, "guiScaledHeight", 240);
			setField(Minecraft.class, game, "options", options);
			setField(Minecraft.class, game, "window", window);
			setField(Minecraft.class, game, "font", font);
			CommonClient.Game = game;

			var runtime = ClientPingRuntime.create((key, color) -> {}, packet -> {});
			var monitor = runtime.monitor();
			monitor.configure(true, Metric.defaults());
			setField(CommonClient.class, null, "pingRuntime", runtime);
			prepare.invoke(null);
			assertNotSame(InventoryMonitorHud.Prepared.EMPTY, monitorPrepared());

			setField(Window.class, window, "guiScaledWidth", 280);
			font.failSplitter = true;
			try (var logs = new DiagnosticLogCapture()) {
				prepare.invoke(null);
				assertSame(InventoryMonitorHud.Prepared.EMPTY, monitorPrepared());
				assertEquals(1, logs.events().size());
				var event = logs.operation("handling=prepared-empty").getFirst();
				assertEquals(Level.WARN, event.getLevel());
				var text = event.getMessage().getFormattedMessage();
				assertTrue(text.contains("failure=invalid-state"), text);
				assertFalse(text.contains("stage=fit") || text.contains("private-splitter"), text);
				assertNull(event.getThrown());
				font.failSplitter = false;
				prepare.invoke(null);
				assertNotSame(InventoryMonitorHud.Prepared.EMPTY, monitorPrepared());
				assertEquals(1, logs.events().size());
			}

			try (var logs = new DiagnosticLogCapture(LoggingProfile.DEEP)) {
				setField(Window.class, window, "guiScaledWidth", 320);
				font.failSplitter = true;
				prepare.invoke(null);
				assertSame(InventoryMonitorHud.Prepared.EMPTY, monitorPrepared());
				assertEquals(1, logs.events().size());
				var warning = logs.operation("handling=prepared-empty").getFirst();
				assertEquals(Level.WARN, warning.getLevel());
				var text = warning.getMessage().getFormattedMessage();
				assertTrue(text.contains("stage=fit"), text);
				assertTrue(text.contains("private-splitter"), text);

				font.failSplitter = false;
				prepare.invoke(null);
				assertNotSame(InventoryMonitorHud.Prepared.EMPTY, monitorPrepared(),
					"invalidatePrepared forces a retry even when the same identity is rebuilt");
				var recovered = logs.operation("handling=recovered").getFirst().getMessage().getFormattedMessage();
				assertTrue(recovered.contains("previousStage=fit"), recovered);
				setField(Window.class, window, "guiScaledWidth", 280);
				font.failSplitter = true;
				prepare.invoke(null);
				assertSame(InventoryMonitorHud.Prepared.EMPTY, monitorPrepared());
				font.failSplitter = false;
				prepare.invoke(null);
				assertNotSame(InventoryMonitorHud.Prepared.EMPTY, monitorPrepared());
				assertEquals(2, logs.events().size(), "a rate-limited warning cannot produce a recovery");
			}

			try (var logs = new DiagnosticLogCapture(LoggingProfile.DEEP)) {
				setField(Window.class, window, "guiScaledWidth", 320);
				font.failSplitter = true;
				prepare.invoke(null);
				assertEquals(1, logs.operation("handling=prepared-empty").size());
				monitor.configure(false, Metric.defaults());
				prepare.invoke(null);
				font.failSplitter = false;
				monitor.configure(true, Metric.defaults());
				prepare.invoke(null);
				assertNotSame(InventoryMonitorHud.Prepared.EMPTY, monitorPrepared());
				assertEquals(1, logs.events().size(), "disabling the HUD retires the failure without a recovery");
			}
		} finally {
			setField(CommonClient.class, null, "pingRuntime", null);
			prepare.invoke(null);
			CommonClient.Game = previousGame;
			setField(CommonClient.class, null, "pingRuntime", previousRuntime);
			setField(CommonClient.class, null, "monitorPrepared", previousPrepared);
			setField(CommonClient.class, null, "monitorViewport", previousViewport);
		}
	}

	private static InventoryMonitorHud.Prepared monitorPrepared() throws Exception {
		return (InventoryMonitorHud.Prepared)getStatic(CommonClient.class, "monitorPrepared");
	}

	@NotNullByDefault
	private static final class TestFont extends Font {
		private final StringSplitter splitter = new StringSplitter((codePoint, style) -> 1f);
		boolean failSplitter;

		private TestFont() { super(id -> { throw new AssertionError("no glyph rasterization"); }, false); }
		@Override public StringSplitter getSplitter() {
			if (failSplitter) throw new IllegalStateException("private-splitter");
			return splitter;
		}
		@Override public int width(FormattedText text) { return 20; }
		@Override public int width(FormattedCharSequence text) { return 20; }
	}

	private static @Nullable Object getStatic(Class<?> owner, String name) throws Exception {
		var field = owner.getDeclaredField(name);
		field.setAccessible(true);
		return field.get(null);
	}

	private static void setField(Class<?> owner, @Nullable Object target, String name, @Nullable Object value) throws Exception {
		var field = owner.getDeclaredField(name);
		field.setAccessible(true);
		field.set(target, value);
	}

	@SuppressWarnings("unchecked")
	private static <T> T allocate(Class<T> type) throws Exception {
		var unsafe = Class.forName("sun.misc.Unsafe");
		var field = unsafe.getDeclaredField("theUnsafe");
		field.setAccessible(true);
		return (T)unsafe.getMethod("allocateInstance", Class.class).invoke(field.get(null), type);
	}
}
