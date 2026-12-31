# D0014: Marker HUD mesh formats

## Status

Confirmed product decision represented by the linked topic contracts.

## Decision

Marker HUD batching judges compatibility and describes merged mesh data from the
actual draw state and complete byte range. The
[marker HUD batching contract](../architecture/rendering/hud_batching.md#mesh-format-compatibility)
owns grouping, ordering, sorting, submission and diagnostics.

## Rationale

In Minecraft 1.21.1 with Iris 1.8.14-beta.1 and shaders enabled, a private
`BufferBuilder` can produce a `GLYPH` layout while its `RenderType` still reports
the nominal vanilla `POSITION_COLOR_TEX_LIGHTMAP` format. Iris can extend the
vertex layout when a `BufferBuilder` is constructed. Outside world rendering,
Iris suppresses that extension when vanilla `MultiBufferSource.BufferSource`
creates the builder.

A single mesh keeps its actual format. Combining multiple glyph fragments by the
nominal format exposed a 644-byte shortfall: 12 vertices occupied 612 bytes and
16 vertices occupied 816 bytes, totaling 1428 bytes at a 51-byte stride. The
nominal 28-byte stride budgets 784 bytes for those 28 vertices.

Enlarging the combined allocation alone would still decode bytes under the wrong
layout. An element mask omits each attribute's offset and order. Sorting that
divides a 51-byte stride into four-byte units misreads vertex positions. Sorting
therefore reads positions at actual byte offsets.

Homogeneous compatible geometry remains batched. The queue submits incompatible
fragments separately in order, increasing the number of private submissions
without adding host GUI flushes. The observed `GLYPH` layout is one example of an
actual format differing from the nominal one. Extension depends on the Iris setup
and the draw path.
