package nx.pingwheel.common.core;

import java.time.Duration;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

import nx.pingwheel.common.diagnostics.DiagnosticChannel;
import nx.pingwheel.common.diagnostics.Diagnostics;
import org.apache.logging.log4j.Level;
import org.jetbrains.annotations.NotNullByDefault;
import org.jetbrains.annotations.Nullable;

/**
 * Render-only UUID lookup acceleration that returns raw live entity identity.
 *
 * <p>The cache scans the renderable entity collection at most once per begun
 * frame/world pass. It retains only entities actually requested by UUID across
 * adjacent passes and validates every retained entity against the live ID
 * lookup before returning it. An entity spawned after a pass's temporary index
 * is built can appear on the next pass. Fresh lookup APIs and presentation
 * canonicalization remain outside this cache.</p>
 */
@NotNullByDefault
public final class RenderEntityLookupCache<W, E> {
    private static final DiagnosticChannel ENTITY_FAILURES =
            DiagnosticChannel.interval("render-entity/index", Duration.ofSeconds(10));

    /** Supplies the small live-world surface required by this cache. */
    @NotNullByDefault
    public interface Access<W, E> {
        @Nullable Iterable<@Nullable E> entitiesForRendering(W world);

        @Nullable E getById(W world, int id);

        @Nullable UUID uuid(E entity);

        int id(E entity);

        boolean removed(E entity);
    }

    private final Access<W, E> access;
    private final Map<UUID, Entry<E>> positiveEntries = new HashMap<>();

    private @Nullable W world;
    private long epoch;
    private boolean indexAttempted;
    private @Nullable Map<UUID, E> frameIndex;

    public RenderEntityLookupCache(Access<W, E> access) {
        this.access = access;
    }

    /**
     * Starts a render-world pass. A pass owns one lazy full UUID index and a
     * distinct world object invalidates all retained entities.
     */
    public void beginFrame(@Nullable W world) {
        if (world == null) {
            clear();
            return;
        }

        if (this.world != world) {
            clear();
            this.world = world;
        }

        epoch++;
        positiveEntries.entrySet().removeIf(entry -> entry.getValue().lastUsedEpoch < epoch - 1);
        indexAttempted = false;
        frameIndex = null;
    }

    /**
     * Finds a renderable entity by UUID without affecting callers that need a
     * fresh world lookup. A cold pass scans at most once; a warm valid entry
     * does not scan the world collection.
     */
    public @Nullable E findUuid(@Nullable W world, @Nullable UUID uuid) {
        if (world == null || uuid == null) {
            return null;
        }

        if (this.world != world) {
            beginFrame(world);
        }

        @Nullable Entry<E> entry = positiveEntries.get(uuid);
        if (entry != null) {
            if (isLiveMatch(world, uuid, entry.entity)) {
                entry.lastUsedEpoch = epoch;
                return entry.entity;
            }
            positiveEntries.remove(uuid);
        }

        if (!indexAttempted) {
            // Propagate traversal failures to the requesting render pass, but never
            // publish a partial index or repeat the failed walk for another target.
            indexAttempted = true;
            frameIndex = buildFrameIndex(world);
        }
        if (frameIndex == null) return null;

        @Nullable E candidate = frameIndex.get(uuid);
        if (candidate == null) return null;
        if (!isLiveMatch(world, uuid, candidate)) {
            frameIndex.remove(uuid);
            return null;
        }

        positiveEntries.put(uuid, new Entry<>(candidate, epoch));
        return candidate;
    }

    /** Clears all world and entity references, including the temporary index. */
    public void clear() {
        world = null;
        epoch = 0;
        positiveEntries.clear();
        indexAttempted = false;
        frameIndex = null;
    }

    private Map<UUID, E> buildFrameIndex(W world) {
        Map<UUID, E> index = new HashMap<>();
        @Nullable Iterable<@Nullable E> entities = access.entitiesForRendering(world);
        if (entities == null) {
            return index;
        }

        Iterator<@Nullable E> iterator = entities.iterator();
        int ordinal = 0;
        while (iterator.hasNext()) {
            @Nullable E entity = iterator.next();
            ordinal++;
            if (entity == null) continue;

            String stage = "removed-check";
            @Nullable UUID entityUuid = null;
            try {
                if (access.removed(entity)) continue;
                stage = "uuid-read";
                entityUuid = access.uuid(entity);
                if (entityUuid == null) continue;
                stage = "id-read";
                int id = access.id(entity);
                stage = "live-id-check";
                if (access.getById(world, id) != entity) continue;
            } catch (RuntimeException | LinkageError | AssertionError failure) {
                skippedEntity(stage, ordinal, entityUuid, failure);
                continue;
            }

            index.putIfAbsent(entityUuid, entity);
        }
        return index;
    }

    private static void skippedEntity(String stage, int ordinal, @Nullable UUID uuid, Throwable failure) {
        Diagnostics.client().atNormal().rateLimited(ENTITY_FAILURES).report(Level.WARN, "render-entity/index", stage,
                "The client could not verify a render entity. It will skip that entity and continue building the UUID index.",
                () -> "ordinal=" + ordinal + "; uuid=" + uuid, failure);
    }

    private boolean isLiveMatch(W world, UUID uuid, E entity) {
        return !access.removed(entity)
                && uuid.equals(access.uuid(entity))
                && access.getById(world, access.id(entity)) == entity;
    }

    @NotNullByDefault
    private static final class Entry<E> {
        private final E entity;
        private long lastUsedEpoch;

        private Entry(E entity, long lastUsedEpoch) {
            this.entity = entity;
            this.lastUsedEpoch = lastUsedEpoch;
        }
    }
}
