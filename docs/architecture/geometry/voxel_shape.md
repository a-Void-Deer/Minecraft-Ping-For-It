# Native VoxelShape acquisition and edge extraction

This document defines native shape acquisition and edge extraction. GPU
primitive, depth, write-mask, and submission requirements are defined in
[outline rendering](../rendering/outline.md). Both documents apply whenever the
VoxelShape route is selected.

## When the route is selected

Route selection, source ordering, and failure handling are defined by the
[source outcome contract](geometry_sources.md) and the resolved
[presentation subjects](../rendering/presentation_subjects.md). VoxelShape is
always a fallback or the explicit `VOXEL_SHAPE_ONLY` route. It is never the
default substitute for an eligible native glow path.

## Live native shape and edges

For each uncovered subject, obtain Minecraft 1.21.1's native `VoxelShape` from
the current live `BlockState#getShape` call. Enumerate that exact shape with
`VoxelShape#forAllEdges`. Use the live state and collision context for the
current frame.

If a recoverable lookup failure prevents reading the native shape, skip only
that subject for this frame. Other subjects can still contribute edges, and the
next frame can try again. This isolation ends before writing to the shared
vertex buffer. See
[outline outcome diagnostics](../rendering/outline.md#outline-outcome-diagnostics).

The shape may already contain its native positional offset. Do not add a model
placement offset to this route. Shape-based outlines are sufficient where this
route applies. Pixel-accurate model silhouettes are not required.

## Distinct from picking geometry

Entity-local picking may decompose a selected native shape with
`VoxelShape#forAllBoxes` and intersect those boxes with a finite ray segment.
That is a targeting kernel, not an outline renderer. It does not replace or
relax the live `getShape` to `forAllEdges` presentation route described here.
[D0006](../../decisions/D0006-exact-owned-geometry.md) summarizes the shared
distinction.

## Combined invariant

A conforming VoxelShape outline requires both the live native shape and edge
route defined in this document and the GPU contract in
[outline rendering](../rendering/outline.md). Neither half is complete alone.
Native-glow eligibility is tested separately from this combined invariant. The
reason to prefer normal geometry before shape fallback is recorded in
[D0002](../../decisions/D0002-voxel-shape-fallback.md). Automated structure or
behavioral coverage does not by itself prove in-game visibility from every
camera angle. Verification coverage is reported separately.
