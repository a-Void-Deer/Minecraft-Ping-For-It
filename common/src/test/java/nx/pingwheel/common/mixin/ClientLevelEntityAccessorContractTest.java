package nx.pingwheel.common.mixin;

import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.client.multiplayer.ClientLevel;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;

import static org.junit.jupiter.api.Assertions.*;

/** Checks the mapped 1.21.1 invoker ABI and client-only registration. */
@NotNullByDefault
class ClientLevelEntityAccessorContractTest {
	@Test void invokerMatchesMappedProtectedClientLevelGetter() throws Exception {
		Method target = ClientLevel.class.getDeclaredMethod("getEntities");
		assertTrue(Modifier.isProtected(target.getModifiers()));
		Method bridge = ClientLevelEntityAccessor.class.getDeclaredMethod("pingforit$getEntities");
		assertEquals(Type.getMethodDescriptor(target), Type.getMethodDescriptor(bridge));

		ClassNode node = read(ClientLevelEntityAccessor.class);
		AnnotationNode mixin = annotation(node.visibleAnnotations, node.invisibleAnnotations,
			"Lorg/spongepowered/asm/mixin/Mixin;");
		assertEquals(List.of(Type.getType(ClientLevel.class)), value(mixin, "value"));
		MethodNode invoker = node.methods.stream()
			.filter(method -> method.name.equals("pingforit$getEntities")).findFirst().orElseThrow();
		AnnotationNode annotation = annotation(invoker.visibleAnnotations, invoker.invisibleAnnotations,
			"Lorg/spongepowered/asm/mixin/gen/Invoker;");
		assertEquals("getEntities", value(annotation, "value"));
		assertNotEquals(Boolean.FALSE, value(annotation, "remap"), "must keep the default remapped invoker");
	}

	@Test void registeredOnlyInEffectiveClientConfigs() throws Exception {
		Path root = repositoryRoot();
		var entry = new JsonPrimitive(ClientLevelEntityAccessor.class.getSimpleName());
		for (String module : List.of("common", "forge", "neoforge")) {
			var config = JsonParser.parseString(Files.readString(
				root.resolve(module + "/src/main/resources/pingforit.mixins.json"))).getAsJsonObject();
			assertEquals(ClientLevelEntityAccessor.class.getPackageName(), config.get("package").getAsString(),
				module + " package");
			assertEquals(1, Collections.frequency(config.getAsJsonArray("client").asList(), entry), module + " client list");
			assertFalse(config.getAsJsonArray("mixins").contains(entry), module + " mixins list");
			if (config.has("server")) {
				assertFalse(config.getAsJsonArray("server").contains(entry), module + " server list");
			}
		}
	}

	private static Path repositoryRoot() {
		@Nullable Path path = Path.of("").toAbsolutePath();
		while (path != null && !Files.isRegularFile(path.resolve("settings.gradle"))
			&& !Files.isRegularFile(path.resolve("settings.gradle.kts"))) {
			path = path.getParent();
		}
		if (path == null) throw new IllegalStateException("repository root unavailable");
		return path;
	}

	private static ClassNode read(Class<?> type) throws Exception {
		ClassNode node = new ClassNode();
		@Nullable InputStream bytes = type.getResourceAsStream(type.getSimpleName() + ".class");
		assertNotNull(bytes);
		try (bytes) {
			new ClassReader(bytes).accept(node, 0);
		}
		return node;
	}

	private static AnnotationNode annotation(@Nullable List<AnnotationNode> visible,
		@Nullable List<AnnotationNode> invisible, String descriptor) {
		List<AnnotationNode> all = new ArrayList<>();
		if (visible != null) all.addAll(visible);
		if (invisible != null) all.addAll(invisible);
		return all.stream().filter(value -> value.desc.equals(descriptor)).findFirst().orElseThrow();
	}

	private static @Nullable Object value(AnnotationNode annotation, String key) {
		if (annotation.values == null) return null;
		for (int i = 0; i < annotation.values.size(); i += 2) {
			if (annotation.values.get(i).equals(key)) return annotation.values.get(i + 1);
		}
		return null;
	}
}
