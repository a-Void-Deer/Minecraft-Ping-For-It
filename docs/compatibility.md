# Compatibility and scope boundaries

## Platform and original mod

The fork supports Minecraft **1.21.1** on **Fabric, Forge and NeoForge**. Its mod
ID is **`pingforit`**, distinct from the original Minecraft-Ping-Wheel mod ID.

This mod has no backward network or protocol compatibility with the original
mod. It does not declare metadata incompatibility or block that mod at runtime,
and it has no original-mod runtime conflict guard unless a future product
decision adds one. Simultaneous installation is not explicitly blocked, but
interoperability and cross-mod behavior are not guaranteed.

## Optional content fails soft

A Target Type may reference optional content that is absent, partially
installed or wholly unavailable. Missing registry entries are ignored, while
present referenced content is kept. A group with no valid concrete content is
inactive and cannot match. Optional classes must be referenced lazily or
indirectly enough that a missing mod cannot fail class loading.

The same rule applies to optional block or entity registrations, integration
targets and rendering sources. Missing optional content must not break unrelated
location, ordinary entity or ordinary block pings. Common registries must not
depend on optional mods, and registrations must keep deterministic teardown
handles.

Optional integrations depend on a specific version and API shape. Lazy or
reflective discovery can disable an integration when the installed
implementation does not provide the expected contract. It does not promise
compatibility with arbitrary future versions. The Sable adapter targets its
established 2.0.5 API shape. Create and Flywheel support follow the versions
documented by the Create integration contract.

- [Create](integrations/create.md) describes the separate NeoForge-only Create
  features and their different Create, Flywheel and optional-content conditions.
- [Sable](integrations/sable.md) describes external-block targets, content
  previews, transformed frames and their fallback behavior.
- [Distant Horizons](integrations/distant-horizons.md) describes the optional
  asynchronous terrain trace and its fallback.
- Ixeris is optional. The client lazily looks up the public Ixeris API for
  the [wheel's system cursor](architecture/picking/wheel.md#system-cursor).
  It sends cursor requests through Ixeris only when Ixeris has initialized
  and handles native window input on a separate event thread. Otherwise, the
  wheel runs its cursor requests inline.

## Fixed exclusions and preserved behavior

- Target Types and Ping Types are defined in code. In this iteration there is no
  config definition system, datapack format, user-definition mechanism, plugin
  API or generalized scripting layer for them. Client display settings and the
  internal optional-source registry do not relax this boundary.
- There is no cross-dimension entity tracking or Immersive Portals integration.
- Where the native shape route applies, shape-based block outlines are
  sufficient. [VoxelShape geometry](architecture/geometry/voxel_shape.md) defines
  route eligibility and the native-shape requirements.

The future Create constituent-marker design in the
[raycast supplement](integrations/create-contraption-raycast.md) is a design
boundary. It is not an implemented provider or a commitment to add one.
