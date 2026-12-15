# Documentation Guide

Use this page to select the contracts relevant to a task; most changes do not
require reading every document. These documents describe the existing Minecraft
1.21.1 product and its confirmed boundaries, not a proposal to reimplement it.

## Document authority

| Document kind | Responsibility |
| --- | --- |
| [Repository README](../README.md) | Tracked public entry point for project orientation, supported build/source sets, and install/build/verify commands. |
| Topic documents and focused architecture contracts below | Normative, executable product contracts for their named subsystem. |
| [Geometry-pipeline overview](architecture/geometry/geometry-pipeline.md) and decisions | Explanatory concepts, boundaries, and rationale. They link to, but do not replace, executable topic contracts. |
| [Testing and verification](testing/verification/README.md) | Subsystem test purposes and checks, build verification, and manual/integration scenarios. |

Focused architecture contracts are normative for their named subsystem
throughout input, picking, identity, authority, configuration, geometry, and
rendering; the [geometry-pipeline overview](architecture/geometry/geometry-pipeline.md)
and the decision records remain explanatory. Ownership follows change
responsibility: each substantive fact has exactly one primary owner, but one
feature or change commonly affects several independent contracts and updates
each owner rather than being forced into one artificial file. Secondary pages
retain only the necessary interface semantics and a link; they do not copy the
exact detailed rule, counters, constants, or failure matrix.

Integration pages own mod-specific gates and behavior. Generic picking,
geometry-source and outcome, lifecycle, security, and diagnostic contracts
remain with their respective topic owners.

Practical ownership review: if changing one fact would require the same
substantive detail to be edited in more than one place, that fact has more than
one claimed owner and should be consolidated into its primary owner. A change
that legitimately crosses independent contract boundaries is not duplication and
may update several owners. Short reminders and stable interface summaries are
not treated as duplicated ownership.

Start with the tracked repository README, this guide and the topic documents
selected below. Consult a linked decision when changing the reasoned boundary,
not for routine use of an unchanged contract. Local maintainer or agent files,
when present, are supplementary execution guidance rather than public
documentation prerequisites or behavioral authority. Investigate and report
conflicts rather than silently choosing or dropping a requirement.

## Select documents by task

| Task | Start with | Also consult when relevant |
| --- | --- | --- |
| Understand the end-to-end data flow | [Architecture: geometry pipeline](architecture/geometry/geometry-pipeline.md) | Identity, capture, authority, presentation and geometry topics below |
| Change Target/Marker identity or lifecycle | [Target model](architecture/identity/target_model.md) | [Validation](architecture/authority/target_validation.md), [winner selection](architecture/authority/ping_winner.md), Sable |
| Change server marker creation, removal, expiry or audience lifetime | [Marker lifecycle](architecture/authority/marker_lifecycle.md) | [Target model](architecture/identity/target_model.md), validation and winner selection |
| Change client marker synchronization, display deadlines or fallback | [Client marker state](architecture/markers/client-state.md) | [Marker lifecycle](architecture/authority/marker_lifecycle.md), [client configuration](config/client.md), [presentation snapshot](architecture/presentation/presentation_snapshot.md) and [names and chat](architecture/rendering/names_chat.md) |
| Change presentation snapshot negotiation, target fields, property selections, per-target-type policy or adapters | [Presentation snapshot](architecture/presentation/presentation_snapshot.md) | [Network protocol](architecture/network/protocol.md), [security](architecture/security.md), [client marker state](architecture/markers/client-state.md), [client configuration](config/client.md), [server configuration](config/server.md) and the affected integration |
| Change shared source access, capture results, cost accounting or sync publication mechanics | [Shared source capture and sync](architecture/presentation/shared_sources.md) | [Presentation snapshot](architecture/presentation/presentation_snapshot.md), [network protocol](architecture/network/protocol.md), [server configuration](config/server.md), [testing and verification](testing/verification/shared-sources.md) |
| Change inventory metadata reuse, coordinated resident validation, current-route revalidation or processing scratch | [Source metadata and validation accounting](architecture/presentation/inventory.md#source-metadata-and-validation-accounting) and [scratch, journals and retained capacity](architecture/presentation/inventory.md#scratch-journals-and-retained-capacity) | [Shared sources](architecture/presentation/shared_sources.md), [Create Vault](integrations/create.md#vault-inventory-provider), [D0015 — Metadata reuse and bounded scratch](decisions/D0015-inventory-metadata-reuse-and-scratch.md), [performance tests](testing/verification/inventory.md#vault-tracking-performance-tests) |
| Change certified active Preview/Tracking joins, pool partitions, round-policy transitions or publication authority | [Inventory pools](architecture/presentation/inventory.md#certified-tracking-observation-pools) | [Publication authority](architecture/presentation/inventory.md#publication-authority-and-progress), [D0017](decisions/D0017-certified-tracking-observation-pools.md), server configuration, configuration transaction, network protocol, settings UI, Create and [pool verification](testing/verification/inventory.md#certified-tracking-pool-and-publication-coverage) |
| Change inventory preview or tracking, item/fluid variant identity and quantities, zero or identity fallback, inventory budgets, or inventory source recovery | [Inventory preview and tracking](architecture/presentation/inventory.md) | [Shared source capture and sync](architecture/presentation/shared_sources.md), [D0008 — Inventory source recovery](decisions/D0008-inventory-source-recovery.md), [D0010 — Native persistent component codec trust](decisions/D0010-persistent-component-codec-trust.md), [D0011 — Display default inheritance](decisions/D0011-display-default-inheritance.md), [D0012 — Explicit-patch identity and display](decisions/D0012-explicit-patch-identity-and-display.md), [D0013 — Native incremental inventory sweeps](decisions/D0013-native-incremental-inventory-sweeps.md), [D0018 — Immediate creation snapshot receipt](decisions/D0018-immediate-creation-snapshot.md), [marker lifecycle](architecture/authority/marker_lifecycle.md), [server configuration](config/server.md), [Create integration](integrations/create.md), [testing and verification](testing/verification/inventory.md) |
| Change create-time recipient/content authorization or fluid target validation | [Frozen recipient content authorization](architecture/presentation/presentation_snapshot.md#frozen-recipient-content-authorization) | [Inventory authorization freeze points](architecture/presentation/inventory.md#receiver-authorization-freeze-points), [fluid provider trust](architecture/presentation/inventory.md#fluid-provider-trust-and-validation-exceptions), [D0019 — Provider trust and frozen recipient authorization](decisions/D0019-provider-trust-and-frozen-recipient-authorization.md), [verification](testing/verification/presentation.md#frozen-recipient-content-authorization-coverage) |
| Change Target Types, Ping Types, priorities, defaults, keys or colors | [Catalogs](architecture/identity/catalogs.md) | Capture, names/chat and wheel |
| Change press handling, asynchronous capture, target locking, or the actual wheel-open eligibility/freezing boundary | [Capture](architecture/picking/capture.md) | [Long-press timing](architecture/input/long-press.md), [Long-press compatibility](architecture/input/long-press-compatibility.md), [Double-click Danger](architecture/input/double-click-danger.md), [Selection policy](architecture/picking/selection_policy.md), [Wheel](architecture/picking/wheel.md), [D0005 — Press-time capture](decisions/D0005-press-time-capture.md), [D0009 — Precise live candidate capture](decisions/D0009-precise-live-candidate-capture.md), local geometry, rate policy |
| Change Precise live candidate capture, its period, or Precise leaf enablement | [Precise live candidate capture](architecture/picking/capture.md#precise-live-candidate-capture) | [Wheel](architecture/picking/wheel.md#precise), [Range](architecture/picking/range.md#selector-candidate-supplements), [Selection policy](architecture/picking/selection_policy.md#raycast-use-and-blacklist-boundary), [Client configuration](config/client.md#spatial-selector-interaction), [D0009 — Precise live candidate capture](decisions/D0009-precise-live-candidate-capture.md), [verification](testing/verification/interaction.md#precise-live-candidate-capture) |
| Change long-press threshold/slice timing | [Long-press timing](architecture/input/long-press.md) | Capture, wheel, client configuration, and compatibility when enabled |
| Change rapid-click or deferred long-press compatibility | [Long-press compatibility](architecture/input/long-press-compatibility.md) | Capture, long-press timing, wheel, rate policy, and [verification](testing/verification/interaction.md#capture-wheel-and-cancellation) |
| Change the repeated short-press Danger gesture, its adjacent-press window or its angle tolerance | [Double-click Danger](architecture/input/double-click-danger.md) | [Capture](architecture/picking/capture.md), [catalogs](architecture/identity/catalogs.md), [client configuration](config/client.md), [configuration UI](UI/settings-screen.md), [long-press compatibility](architecture/input/long-press-compatibility.md), [D0005 — Press-time capture](decisions/D0005-press-time-capture.md) |
| Change target-selection toggles, block/fluid modes or entity-selection blacklist | [Selection policy](architecture/picking/selection_policy.md) | [Capture](architecture/picking/capture.md), Create raycast |
| Change exact entity picking or geometry ownership | [Local geometry picking](architecture/picking/local_geometry.md) | Create raycast integration and D0006 |
| Change client capture distance, the range of optional traces or server range acceptance | [Range](architecture/picking/range.md) | [Capture](architecture/picking/capture.md), [Target validation](architecture/authority/target_validation.md), server configuration and the affected integration |
| Change an already-open wheel's selection or cancellation | [Wheel](architecture/picking/wheel.md) | Capture, client config and validation |
| Change target acceptance, admissibility or removal adjudication | [Target validation](architecture/authority/target_validation.md) | [Security](architecture/security.md), rate policy and identity |
| Change registered network ingress or client packet acceptance | [Network protocol](architecture/network/protocol.md) | [Target validation](architecture/authority/target_validation.md), [presentation snapshot](architecture/presentation/presentation_snapshot.md), client marker state and compatibility |
| Change local invalid-target or server-rejection feedback | [Ping feedback](UI/ping-feedback.md) | [Target validation](architecture/authority/target_validation.md), rate policy and client configuration |
| Change which same-target ping is visible | [Ping winner](architecture/authority/ping_winner.md) | Identity, removal/expiry and external-target refresh |
| Change how trusted identity is established, how unauthorized requests are rejected, or business-failure isolation | [Security](architecture/security.md) | Validation, [rate policy](architecture/config/rate-limit.md), [presentation snapshot](architecture/presentation/presentation_snapshot.md) and the affected provider/source contract |
| Change diagnostic profile, severity, report admission, bounded exception detail, disclosure, self-fault output or logging-output isolation | [Diagnostics and logging](architecture/logging.md) | [Security](architecture/security.md), the affected domain's cadence and lifecycle contract, and [diagnostics evidence](testing/verification/integrations.md#shared-exception-diagnostics) |
| Change the complete client file/key catalogue, list syntax, locality, or format examples | [Client configuration](config/client.md) | Revisioning, capture, wheel, outline routing, geometry modes, and [presentation snapshot](architecture/presentation/presentation_snapshot.md) policy application |
| Change the persisted server file catalogue, fields, or examples | [Server configuration](config/server.md) | Range, rate policy, marker lifecycle, revisioning, and [presentation snapshot](architecture/presentation/presentation_snapshot.md) policy application |
| Change the client settings screen, its client/server scope and category workflow, external file action, reset, or screen exposure | [Configuration UI](UI/settings-screen.md) | Client configuration, server configuration, revisioning, and [verification](testing/verification/configuration-ui.md) |
| Change performance-monitor HUD UX, grouping, compact labels, number formats, missing/status presentation, layout or layer | [HUD projection and presentation](architecture/presentation/inventory.md#hud-projection-and-presentation) | [Performance monitoring](architecture/presentation/inventory.md#performance-monitoring), [client configuration](config/client.md#performance-monitor), [settings screen](UI/settings-screen.md#performance-monitor-controls), [server configuration authority](architecture/authority/server-config.md#remote-performance-telemetry), and [verification](testing/verification/inventory.md#performance-monitoring-tests) |
| Change the remote server-configuration request, snapshot correlation, field mask, merge, apply, or no-ack transaction | [Changing server configuration](architecture/config/changing-server-config.md) | [Server configuration](config/server.md), [Server configuration authority](architecture/authority/server-config.md), [security](architecture/security.md), marker lifecycle, and revisioning |
| Change who may edit server configuration, edit eligibility, or the required permission | [Server configuration authority](architecture/authority/server-config.md) | [Security](architecture/security.md), [Changing server configuration](architecture/config/changing-server-config.md), and revisioning |
| Change config schema versions, preservation locks or migrations | [Configuration revisioning](architecture/config/revisioning.md) | [Client configuration](config/client.md), configuration UI, repository build entry |
| Change send-rate synchronization, enforcement or courtesy limiting | [Rate policy](architecture/config/rate-limit.md) | Validation, security and the server config catalogue |
| Change source order, adapter outcomes, failure handling or registration | [Geometry sources](architecture/geometry/geometry_sources.md) | Presentation subjects and the affected integration |
| Change native block-shape acquisition or edge generation | [VoxelShape geometry](architecture/geometry/voxel_shape.md) | Outline render state and D0002 |
| Change GPU outline routing, shared render-entity lookup, or production render state | [Outline rendering](architecture/rendering/outline.md) | VoxelShape geometry, source outcomes and model placement |
| Change multipart owner/master resolution, chests, beds, doors or container multiblocks | [Presentation subjects](architecture/rendering/presentation_subjects.md) | [Target model](architecture/identity/target_model.md), geometry sources, D0003, D0016 and the affected integration |
| Change model offset, placement or seeded variants | [Model placement](architecture/rendering/model_placement.md) | Outline routing and [verification limitations](testing/verification/rendering.md) |
| Change marker HUD icon or direction-arrow drawing, including item backplates, default-diamond outlines and on-screen/off-screen appearance | [Marker HUD drawing](architecture/rendering/hud_marker.md) | [Client marker state](architecture/markers/client-state.md#hud-winner-slot-and-presentation-selection), [client configuration](config/client.md#direction-indicator-safe-area), [presentation snapshot](architecture/presentation/presentation_snapshot.md#basic-target-fields) and [rendering verification](testing/verification/rendering.md) |
| Change marker HUD batching, geometry collection, submission grouping, flush boundaries or overlap order | [Marker HUD batching](architecture/rendering/hud_batching.md) | [Marker HUD drawing](architecture/rendering/hud_marker.md), [client marker state](architecture/markers/client-state.md#hud-winner-slot-and-presentation-selection), [client configuration](config/client.md#direction-indicator-safe-area) and [rendering verification](testing/verification/rendering.md) |
| Change target names, marker receipt feedback, chat templates or phrase emphasis | [Names and chat](architecture/rendering/names_chat.md) | Catalogs, authoritative validation and [D0018 — Immediate creation snapshot receipt](decisions/D0018-immediate-creation-snapshot.md) |
| Change Create/Flywheel support | [Create integration](integrations/create.md) | [Create raycast supplement](integrations/create-contraption-raycast.md), local geometry and geometry sources |
| Change Distant Horizons terrain tracing, client-world binding or terrain-cache lifetime | [Distant Horizons integration](integrations/distant-horizons.md) | [Range](architecture/picking/range.md), [Capture](architecture/picking/capture.md), [compatibility](compatibility.md) and [verification](testing/verification/interaction.md#capture-and-acceptance-range) |
| Change Aeronautics normal/gyro rotor targeting, exact rotor discovery or frame-aware placement | [Aeronautics integration](integrations/aeronautics.md) | [Create contraption ray targeting](integrations/create-contraption-raycast.md), [local geometry](architecture/picking/local_geometry.md), [Sable](integrations/sable.md), [range](architecture/picking/range.md) and [verification](testing/verification/integrations.md#aeronautics-rotor-coverage) |
| Change Sable external-block, sub-level containment or transformed entity-frame support | [Sable integration](integrations/sable.md) | Target identity, validation, winner selection, presentation, [Aeronautics](integrations/aeronautics.md) and verification |
| Change Simulated stand-in/optional-content support | [Simulated integration](integrations/simulated.md) | Selection policy, compatibility and [testing/verification](testing/verification/integrations.md#simulated-integration-coverage) |
| Change loader, mod-ID or optional-content boundaries | [Compatibility](compatibility.md) | The affected integration and security |
| Change build logic, source-set wiring, loader packaging or artifact identity verification | [Testing and verification](testing/verification/build-checks.md#build-source-set-and-artifact-verification) | [Repository build instructions](../README.md#install-build-and-verify), compatibility and the affected loader build file |
| Assess coverage or plan validation | [Testing and verification](testing/verification/README.md) | The changed topic and applicable decision |

Every topic document is reachable from the task table above or the decision
index below.

## Decision records

Decision records explain established boundaries and consequences. They must not
duplicate the exact constants, algorithms or error cases owned by topic docs.

| Decision | Boundary explained |
| --- | --- |
| [D0001 — Separate model from renderable](decisions/D0001-separate-model-from-renderable.md) | Why model eligibility or model availability is not the same as committing render geometry for the current frame. |
| [D0002 — VoxelShape fallback](decisions/D0002-voxel-shape-fallback.md) | Why eligible normal geometry is attempted before the native edge fallback. |
| [D0003 — Multipart presentation types](decisions/D0003-multipart-presentation-types.md) | Canonical target versus presentation subjects, and why multipart subjects retain the rendering type established for their form. |
| [D0004 — Server authority](decisions/D0004-server-authority.md) | Server validation, ownership, rate enforcement, recipient state and winner selection. |
| [D0005 — Press-time capture](decisions/D0005-press-time-capture.md) | Press-ray locking, asynchronous completion, the actual-open boundary and narrow deferred compatibility. |
| [D0006 — Exact owned geometry](decisions/D0006-exact-owned-geometry.md) | Why an owned non-hit cannot recover to a coarse AABB and how exact local shapes participate in picking. |
| [D0007 — No meaningless tests](decisions/D0007-no-meaningless-tests.md) | Why tuning snapshots, inherited fixture defaults, source-shape assertions and fixed prose locks do not justify tests, and which static, protocol or deterministic boundaries remain legitimate. |
| [D0008 — Inventory source recovery](decisions/D0008-inventory-source-recovery.md) | Why inventory tracking keeps the live Ping and original target identity instead of a source-instance generation, and how invalidation, per-recipient baselines and a hard tracking deadline fence stale data without changing marker lifetime or external leases. |
| [D0009 — Precise live candidate capture](decisions/D0009-precise-live-candidate-capture.md) | Why the Precise branch follows the current camera ray on a configured period while ordinary actions stay press-frozen, and how same-type competition, pending refreshes and release fencing work. |
| [D0010 — Native persistent component codec trust](decisions/D0010-persistent-component-codec-trust.md) | Why native persistent semantics support unfamiliar registered components through explicit external trust without making display isolation or owned resource guards optional. |
| [D0011 — Display default inheritance](decisions/D0011-display-default-inheritance.md) | Why item display travels as a sparse patch over local prototype defaults, without negotiating or certifying a shared default graph. |
| [D0012 — Explicit-patch identity and display](decisions/D0012-explicit-patch-identity-and-display.md) | Why actual explicit patches define identity and both ends' component-processing boundary, and why size-only suppression exhaustion permits a terminal default icon before queue admission. |
| [D0013 — Native incremental inventory sweeps](decisions/D0013-native-incremental-inventory-sweeps.md) | Why actual native slot reads span ticks, and why accepted mixed-time inventory completion remains separate from generic atomicity and consistency. |
| [D0015 — Inventory metadata reuse and bounded scratch](decisions/D0015-inventory-metadata-reuse-and-scratch.md) | Why frozen metadata and root-local storage can be reused without caching authority or contents, and why full scratch-growth costs remain paid. |
| [D0016 — Logical container targets](decisions/D0016-logical-container-targets.md) | Why server-frozen logical groups retain physical hits and independent read authority, and why the key travels on a versioned route. |
| [D0017 — Certified Tracking observation pools](decisions/D0017-certified-tracking-observation-pools.md) | Why certified physical equivalence and explicitly accepted active-prefix admission permit reuse without sharing authority or turning completed observations into a new-consumer cache. |
| [D0018 — Immediate creation snapshot receipt](decisions/D0018-immediate-creation-snapshot.md) | Why an inventory create carries one frozen Preview value immediately, marks provisional quantities, and keeps later Tracking updates from rewriting sent chat. |
| [D0019 — Provider trust and frozen recipient authorization](decisions/D0019-provider-trust-and-frozen-recipient-authorization.md) | Why fluid reads trust the target provider's validation unit, and why recipient/content authorization is frozen at create; wire-visible work joins the current protocol update without another version bump. |
| [D0020 — Monitor collection boundary](decisions/D0020-monitor-collection-boundary.md) | Why server monitor collection is independent of client viewing demand, HUD state and metric selection. |
