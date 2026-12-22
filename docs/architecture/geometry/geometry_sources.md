# Geometry sources and source outcomes

This document defines the common geometry-source contract. Optional integrations
may describe when they register or claim work, but they do not redefine source
ordering, outcomes, fallback, or recoverable-failure semantics. The
[geometry pipeline](geometry-pipeline.md) summarizes the end-to-end stage
boundaries.

## Model eligibility is not renderability

A presentation subject may expose several independent ways to obtain geometry:
a live BlockEntityRenderer (BER), a loader-aware Minecraft baked model, an
optional source such as Flywheel, or the native VoxelShape fallback. Minecraft
`RenderShape.MODEL` is only an eligibility condition for a baked-model attempt.
A `BakedModel` is one concrete source, not a synonym for every object that can
produce geometry.

The layers remain separate. The loader adapter resolves a model and its render
inputs. The renderer or dispatcher supplies the destination and live world
context. The model or renderer may then commit geometry or may not. Missing
model data does not by itself determine the final outcome. The result is
determined by whether a permitted source commits any geometry. A missing live
object or renderer can still make the BER source empty, and an unavailable
adapter can make the baked-model source unavailable.

A subject is renderable in the current frame only when an allowed source reports
`RENDERED`: geometry was actually emitted and committed to the destination that
will be submitted. Merely having a model, claiming a subject, entering a source,
or owning a multipart presentation does not establish that result. See
[D0001](../../decisions/D0001-separate-model-from-renderable.md).

## Entity-block mode and source order

`entity_block` source selection is client-local. It is read for every render
attempt and frame, without server synchronization or reconnect caching. Ordinary
`block` rendering does not read this mode. Persistence defaults and recovery are
specified in [client settings](../../config/client.md).

After the outer [native-glow gate](../rendering/outline.md) is eligible, sources
are selected as follows:

| Mode | Permitted source execution |
| --- | --- |
| `ALL` | Built-in BER, built-in loader-aware baked model, then one immutable optional-source registry snapshot |
| `COMPATIBLE` | Built-in BER, then built-in loader-aware baked model. No optional-source snapshot. |
| `VOXEL_SHAPE_ONLY` | Construct no source context and attempt no normal source. Select the native shape route. |

The BER requires a valid live BlockEntity and renderer. The ordinary baked
source requires live render shape `MODEL` and an applicable world-aware loader
adapter. It does not require a live BlockEntity merely because the subject's
target type is `entity_block`. An entity-block subject may therefore enter the
ordinary baked-model adapter even when its BlockEntity is null. The BER attempt
independently remains empty without its live object and renderer. If the
adapter, model, renderer, or usable committed geometry is absent, the
corresponding source is unavailable or empty. That does not authorize an
approximate substitute.

All permitted sources run in order without short-circuiting. A dynamic BER and a
static baked model may both contribute. One successful source does not stop the
remaining permitted sources on the same uncovered subject. The combined result
suppresses VoxelShape fallback only if at least one source reports `RENDERED`.

## Common per-attempt outcome contract

Every geometry source has exactly one final outcome for an attempt:

| Observation | Outcome | Effect |
| --- | --- | --- |
| Normal completion with no committed vertices | `EMPTY` | Continue with other permitted sources and keep fallback eligibility |
| Recoverable failure before any committed vertex | `FAILED` | Diagnose the failure, continue with other permitted sources, and keep fallback eligibility |
| One or more committed vertices, including a later recoverable failure | `RENDERED` | Treat the subject as rendered for this frame and suppress duplicate fallback |

The word **committed** is important. A built-in attempt may render into an
attempt-local buffer that can be discarded completely on failure. Uncommitted
partial work in such a buffer is `FAILED`, not `RENDERED`. A source writing to a
shared destination may be unable to roll back vertices committed before a
recoverable exception. That attempt is `RENDERED` for the current frame and must
produce a partial-emission diagnostic. This prevents a duplicate fallback mask
from being drawn over it. Sources are retried normally on later frames.

If no normal source is permitted, available, or `RENDERED`, the subject remains
eligible for [native VoxelShape fallback](voxel_shape.md). `EMPTY` and `FAILED`
are intentionally different diagnostic outcomes, but they have the same fallback
effect. A source result must not be inferred from configuration, ownership, or
an invocation attempt.

Shared geometry-source failure isolation follows the
[security owner](../security.md), including which failures are recoverable and
which fatal JVM or resource errors propagate. Report detail and frequency
admission follow [diagnostics and logging](../logging.md).

## Internal optional-source registry

The entity-block optional-source registry has no Create or Flywheel dependency.
It stores one immutable volatile snapshot and accepts validated namespaced source
IDs. It uses first-duplicate-wins and registration order. Each accepted
registration returns an idempotent handle. Optional adapters retain their
handles and close them during deterministic teardown. This is an internal
compatibility seam, not a user-configurable definition format or public plugin
API.

This registration order is independent of the numeric priority and source ID
order used for [entity-local picking](../picking/local_geometry.md). It is also
independent of the priority and declaration order of
[Target Types](../identity/catalogs.md).

## Presentation and coverage

BER, loader-aware baked-model, optional geometry, and fallback routes consume
the same resolved [presentation subjects](../rendering/presentation_subjects.md),
including each subject's render-target type. That contract defines coverage
semantics, including source-conditioned coverage suppression. This document
defines only the source-outcome interface that coverage consumes.

[Create integration](../../integrations/create.md) supplies optional sources and
presentation resolvers while remaining subject to this common contract.
