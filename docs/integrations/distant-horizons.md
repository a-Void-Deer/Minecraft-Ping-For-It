# Distant Horizons integration

When a native trace misses, Distant Horizons can still supply a distant terrain
hit. This optional path serves ordinary capture and Precise Location. When
Distant Horizons is absent, its world binding is unavailable or the trace fails,
capture falls back to its native result and adds no distant hit.
[Capture range](../architecture/picking/range.md#capture-pipeline-application)
defines the ray, range and fallback for each path.

## World binding

A trace starts only when exactly one loaded Distant Horizons level matches the
client world captured for the cast. In multiplayer, the integration checks the
loaded level wrappers. In single-player, it also checks the integrated level's
client alias. A dimension name or type alone cannot distinguish worlds.

When the queued callback runs on the client thread, it checks the binding again.
It delivers the hit only if the captured world still matches exactly one level
wrapper and both that wrapper and the terrain data source are the ones used for
the trace. An unavailable API, a scheduling failure or a trace failure also
leaves capture without a distant hit.

## Terrain cache

Distant Horizons caches terrain by position alone. A trace can reuse a cache
only when it has the same level wrapper and terrain data source, so the same
coordinates in another world cannot return the previous world's terrain.

When a trace finds an expired cache, it retires that cache before requesting a
replacement. If the retired cache has no readers, that trace attempts cleanup.
Otherwise, the last reader attempts cleanup when it finishes. This cleanup
happens even if the replacement cannot be created.

See [automated trace and cache coverage](../testing/verification/interaction.md#capture-and-acceptance-range).
