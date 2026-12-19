package nx.pingwheel.common.render;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.SharedConstants;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import nx.pingwheel.common.diagnostics.LoggingProfile;
import nx.pingwheel.common.testing.DiagnosticLogCapture;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Native type/shard selection and lifecycle seams, not rendered pixels or a GL context. */
class SpatialItemIconRendererTest {

	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	@Test
	void stoneCutoutAndTranslucentSheetsInstallAlphaStateAfterNativeState() {
		RenderType stone = ItemBlockRenderTypes.getRenderType(new ItemStack(Items.STONE), true);
		assertSame(Sheets.cutoutBlockSheet(), stone, "exercise the actual stone GUI item route");
		for (RenderType nativeType : List.of(stone, Sheets.translucentCullBlockSheet(), Sheets.translucentItemSheet())) {
			var host = new RecordingState();
			var route = new SpatialItemIconRenderer.AlphaType(nativeType, 0.025f, 0.65f, host);
			assertSame(nativeType, route.original());
			assertSame(nativeType.format(), route.format());
			assertSame(nativeType.mode(), route.mode());
			assertFalse(route.isGlintRoute());
			assertSame(ShardAccess.alphaBlend(), route.alphaBlend());
			assertSame(ShardAccess.alphaShader(), route.alphaShader());
			route.setupRenderState();
			assertEquals("native setup", host.events.getFirst());
			assertTrue(host.setupShards.contains(ShardAccess.alphaBlend()), "cutout's disabled blend is replaced inside route setup");
			assertEquals("color", host.events.getLast());
			assertEquals(0.025f, host.alpha, "sub-cutoff alpha remains modulation, not discard");
			assertEquals(0.65f, host.rgb);
			route.clearRenderState();
			assertTrue(host.clearShards.contains(ShardAccess.alphaBlend()));
		}
	}

	@Test
	void actualBufferAdapterRemapsEveryRequestedTypeBeforeDelegationAndPreparesItOnlyOnce() {
		var prepared = new ArrayList<SpatialItemIconRenderer.AlphaType>();
		var delegated = new ArrayList<RenderType>();
		var adapter = SpatialItemIconRenderer.alphaBuffers(type -> { delegated.add(type); return null; },
			0.37f, 0.65f, prepared::add);
		adapter.getBuffer(Sheets.cutoutBlockSheet());
		adapter.getBuffer(Sheets.translucentCullBlockSheet());
		adapter.getBuffer(Sheets.cutoutBlockSheet());
		assertEquals(2, prepared.size());
		assertEquals(3, delegated.size());
		assertSame(prepared.getFirst(), delegated.getFirst());
		assertSame(prepared.getFirst(), delegated.getLast());
		assertSame(Sheets.cutoutBlockSheet(), prepared.getFirst().original());
		assertSame(Sheets.translucentCullBlockSheet(), prepared.getLast().original());
		assertSame(ShardAccess.alphaBlend(), prepared.getFirst().alphaBlend());
	}

	@Test
	void baseDepthIsSubmittedBeforeGlintRegardlessOfNativeRequestOrder() {
		var glint = new SpatialItemIconRenderer.AlphaType(RenderType.glint(), 0.37f, 1.0f);
		var base = new SpatialItemIconRenderer.AlphaType(Sheets.cutoutBlockSheet(), 0.37f, 1.0f);
		var otherBase = new SpatialItemIconRenderer.AlphaType(Sheets.bedSheet(), 0.37f, 1.0f);
		var flushed = new ArrayList<RenderType>();
		SpatialItemIconRenderer.flushRoutes(List.of(glint, base, otherBase), flushed::add);
		assertEquals(List.of(base, otherBase, glint), flushed);
	}

	@Test
	void nativeSpecialItemSurfaceRoutesRetainGeometryAndGetTheSameAlphaCompatibleShader() {
		ResourceLocation skull = ResourceLocation.withDefaultNamespace("textures/entity/creeper/creeper.png");
		for (RenderType nativeType : List.of(Sheets.bedSheet(), Sheets.chestSheet(), Sheets.shulkerBoxSheet(),
			Sheets.bannerSheet(), Sheets.shieldSheet(), Sheets.solidBlockSheet(),
			RenderType.entityCutoutNoCullZOffset(skull), RenderType.entityTranslucent(skull))) {
			var host = new RecordingState();
			var route = new SpatialItemIconRenderer.AlphaType(nativeType, 0.37f, 1.0f, host);
			route.setupRenderState();
			assertSame(nativeType.format(), route.format());
			assertSame(nativeType.mode(), route.mode());
			assertEquals(nativeType.sortOnUpload(), route.sortOnUpload());
			assertSame(ShardAccess.alphaShader(), host.setupShards.getFirst());
			assertSame(ShardAccess.alphaBlend(), host.setupShards.getLast());
			assertEquals(0.37f, host.alpha);
			route.clearRenderState();
		}
	}

	@Test
	void glintKeepsItsNativeBlendButItsRgbContributionFadesWithoutAlphaCutoff() {
		for (RenderType glint : List.of(RenderType.glint(), RenderType.glintTranslucent(), RenderType.entityGlint(),
			RenderType.entityGlintDirect(), RenderType.armorEntityGlint())) {
			var host = new RecordingState();
			var route = new SpatialItemIconRenderer.AlphaType(glint, 0.25f, 1.0f, host);
			assertTrue(route.isGlintRoute());
			route.setupRenderState();
			assertTrue(host.setupShards.isEmpty(), "glint shader/texturing/depth/blend remain native");
			assertEquals(1.0f, host.alpha);
			assertEquals(0.5f, host.rgb, "SRC_COLOR blending squares RGB, so half RGB is quarter contribution");
			route.clearRenderState();
			assertTrue(host.clearShards.isEmpty());
		}
	}

	@Test
	void boostedRowFadeNeverBrightensBaseTextureOrGlintBeyondFullStrength() {
		var normal = new SpatialOverlayRenderer.Style(100, 100, 1, 1, true, false);
		var boosted = new SpatialOverlayRenderer.Style(100, 150, 1, 1, true, false);
		assertItemAndGlint((float) SpatialOverlayRenderer.targetAlpha(0.5, normal), 0.5f);
		assertItemAndGlint((float) SpatialOverlayRenderer.targetAlpha(0.5, boosted), 0.75f);
		assertItemAndGlint((float) SpatialOverlayRenderer.targetAlpha(1, normal), 1);
		assertItemAndGlint((float) SpatialOverlayRenderer.targetAlpha(1, boosted), 1);
	}

	private static void assertItemAndGlint(float fade, float expectedAlpha) {
		float tint = 0.65f;
		var base = new RecordingState();
		new SpatialItemIconRenderer.AlphaType(Sheets.cutoutBlockSheet(), fade, tint, base).setupRenderState();
		assertEquals(tint, base.rgb, "opacity does not modify the grey-row tint");
		assertEquals(expectedAlpha, base.alpha);

		var glint = new RecordingState();
		new SpatialItemIconRenderer.AlphaType(RenderType.glint(), fade, tint, glint).setupRenderState();
		assertEquals(1.0f, glint.alpha, "native glint still avoids its alpha cutoff");
		float rgbRatio = glint.rgb / tint;
		assertEquals(expectedAlpha, rgbRatio * rgbRatio, 1.0e-6f, "additive contribution follows the bounded fade");
	}

	@Test
	void nativeClearFailureStillClearsTheInjectedAlphaState() {
		var host = new RecordingState();
		host.failClear = true;
		var route = new SpatialItemIconRenderer.AlphaType(Sheets.cutoutBlockSheet(), 0.37f, 1.0f, host);
		assertThrows(IllegalStateException.class, route::clearRenderState);
		assertTrue(host.clearShards.contains(ShardAccess.alphaBlend()));
	}

	@Test
	void iconPoseMatchesNativeGuiTransformWithoutMutatingOrSharingCallerPose() {
		var gui = new PoseStack();
		gui.translate(50.0f, 70.0f, 3.0f);
		gui.scale(0.8f, 1.2f, 1.0f);
		gui.mulPose(new Quaternionf().rotationZ(0.2f));
		var beforePose = new Matrix4f(gui.last().pose());
		var beforeNormal = new Matrix3f(gui.last().normal());
		var icon = SpatialItemIconRenderer.iconPose(gui, 12, 20);
		var expected = new Matrix4f(beforePose).translate(20.0f, 28.0f, 150.0f).scale(16.0f, -16.0f, 16.0f);
		assertEquals(expected, icon.last().pose());
		assertEquals(1.0f, icon.last().transformNormal(1, 1, 1, new Vector3f()).length(), 1.0e-6f);
		icon.pushPose(); // Simulate a renderer throwing without balancing its push.
		icon.scale(2.0f, 2.0f, 2.0f);
		assertEquals(beforePose, gui.last().pose());
		assertEquals(beforeNormal, gui.last().normal());
		assertTrue(gui.clear());
	}

	@Test
	void successfulPassFlushesBeforeDisposalAndStateRestoration() {
		var events = new ArrayList<String>();
		SpatialItemIconRenderer.runPass(() -> events.add("render"), () -> events.add("flush"),
			() -> events.add("dispose"), () -> events.add("restore color/light/depth"));
		assertEquals(List.of("render", "flush", "dispose", "restore color/light/depth"), events);
	}

	@Test
	void renderAndFlushFailuresStillDisposeAndRestoreAndPartialRenderIsNeverSubmitted() {
		for (boolean failRender : List.of(true, false)) {
			var events = new ArrayList<String>();
			var failure = new IllegalStateException("item failure");
			var thrown = assertThrows(IllegalStateException.class, () -> SpatialItemIconRenderer.runPass(() -> {
				events.add("render");
				if (failRender) throw failure;
			}, () -> { events.add("flush"); throw failure; }, () -> events.add("dispose"), () -> events.add("restore")));
			assertSame(failure, thrown);
			assertEquals(failRender ? List.of("render", "dispose", "restore")
				: List.of("render", "flush", "dispose", "restore"), events);
		}
	}

	@Test
	void disposalFailureCannotSkipShaderColorRestoration() {
		var events = new ArrayList<String>();
		assertThrows(IllegalStateException.class, () -> SpatialItemIconRenderer.runPass(() -> events.add("render"),
			() -> events.add("flush"), () -> { events.add("dispose"); throw new IllegalStateException(); },
			() -> events.add("restore")));
		assertEquals(List.of("render", "flush", "dispose", "restore"), events);
	}

	@ParameterizedTest @ValueSource(strings = {"item-render", "item-flush", "item-dispose", "item-restore"})
	void itemPassKeepsTheFirstFailureAndItsStageEvenWhenCleanupAlsoFails(String stage) {
		var first = new IllegalStateException(stage);
		var events = new ArrayList<String>();
		var attempt = new WheelRenderAttempt();
		var thrown = assertThrows(IllegalStateException.class, () -> SpatialItemIconRenderer.runPass(attempt,
			() -> { events.add("render"); if (stage.equals("item-render")) throw first; },
			() -> { events.add("flush"); if (stage.equals("item-flush")) throw first; },
			() -> {
				events.add("dispose");
				if (stage.equals("item-dispose")) throw first;
				if (!stage.equals("item-restore")) throw new IllegalArgumentException("also-dispose");
			}, () -> {
				events.add("restore");
				if (stage.equals("item-restore")) throw first;
				throw new IllegalArgumentException("also-restore");
			}));
		assertSame(first, thrown);
		assertEquals(stage, attempt.stage.code);
		assertEquals(stage.equals("item-render") ? List.of("render", "dispose", "restore")
			: List.of("render", "flush", "dispose", "restore"), events);
		assertEquals(stage.equals("item-restore") ? 0 : stage.equals("item-dispose") ? 1 : 2, thrown.getSuppressed().length);
	}

	@ParameterizedTest @CsvSource({"render, dispose", "render, restore", "flush, dispose", "flush, restore", "dispose, restore"})
	void cleanupReusingThePrimaryFailureDoesNotSelfSuppressOrOverwriteIt(String primaryStage, String cleanupStage) {
		var first = new IllegalStateException(primaryStage + "-" + cleanupStage);
		var events = new ArrayList<String>();
		var attempt = new WheelRenderAttempt();
		var thrown = assertThrows(IllegalStateException.class, () -> SpatialItemIconRenderer.runPass(attempt,
			() -> {
				events.add("render");
				if (primaryStage.equals("render")) throw first;
			},
			() -> {
				events.add("flush");
				if (primaryStage.equals("flush")) throw first;
			},
			() -> {
				events.add("dispose");
				if (primaryStage.equals("dispose") || cleanupStage.equals("dispose")) throw first;
			},
			() -> {
				events.add("restore");
				if (cleanupStage.equals("restore")) throw first;
			}));
		assertSame(first, thrown);
		assertEquals("item-" + primaryStage, attempt.stage.code);
		assertEquals(primaryStage.equals("render") ? List.of("render", "dispose", "restore")
			: List.of("render", "flush", "dispose", "restore"), events);
		assertEquals(0, thrown.getSuppressed().length);
	}

	@SuppressWarnings("removal") // ThreadDeath must bypass reporting just like VM failures.
	@Test
	void fatalFailureStillDisposesAndRestoresAndPropagatesWithoutBeingReplacedOrLogged() {
		try (var logs = new DiagnosticLogCapture(LoggingProfile.DEEP)) {
			for (boolean fatalFirst : List.of(true, false)) {
				for (Error fatal : List.of(new OutOfMemoryError("fatal"), new ThreadDeath())) {
					var cleanup = new IllegalStateException("cleanup");
					var events = new ArrayList<String>();
					var attempt = new WheelRenderAttempt();
					var thrown = assertThrows(Throwable.class, () -> SpatialItemIconRenderer.runPass(attempt,
						() -> {
							events.add("render");
							if (fatalFirst) throw fatal;
							throw cleanup;
						},
						() -> events.add("flush"),
						() -> {
							events.add("dispose");
							if (fatalFirst) throw cleanup;
							throw fatal;
						},
						() -> events.add("restore")));
					assertSame(fatal, thrown);
					assertEquals("item-render", attempt.stage.code);
					assertEquals(List.of("render", "dispose", "restore"), events);
					assertEquals(1, thrown.getSuppressed().length);
					assertSame(cleanup, thrown.getSuppressed()[0]);
					assertTrue(logs.events().isEmpty(), "fatal errors must not initiate diagnostics");
				}
			}
		}
	}

	private static final class RecordingState implements SpatialItemIconRenderer.StateAccess {
		final List<String> events = new ArrayList<>();
		final List<RenderStateShard> setupShards = new ArrayList<>();
		final List<RenderStateShard> clearShards = new ArrayList<>();
		float rgb;
		float alpha;
		boolean failClear;
		public void setupNative(RenderType type) { events.add("native setup"); }
		public void clearNative(RenderType type) {
			events.add("native clear");
			if (failClear) throw new IllegalStateException();
		}
		public void setup(RenderStateShard shard) { setupShards.add(shard); events.add("injected setup"); }
		public void clear(RenderStateShard shard) { clearShards.add(shard); events.add("injected clear"); }
		public void color(float rgb, float alpha) { this.rgb = rgb; this.alpha = alpha; events.add("color"); }
	}

	private static final class ShardAccess extends RenderStateShard {
		private ShardAccess() { super("test", () -> {}, () -> {}); }
		static RenderStateShard alphaBlend() { return TRANSLUCENT_TRANSPARENCY; }
		static RenderStateShard alphaShader() { return RENDERTYPE_ENTITY_TRANSLUCENT_SHADER; }
	}
}
