# Presentation verification

Use the [verification index](README.md) for the global evidence rules and the
[pending manual and integration matrix](manual-integration.md#pending-manual-and-integration-matrix)
for scenarios that remain pending.

## Presentation snapshot negotiation, policy and adapters

| Verification surface | Representative checks and evidence layer |
| --- | --- |
| [Session and value model](../../architecture/presentation/presentation_snapshot.md#route-and-negotiated-session) | `PresentationCoreTest`, `PresentationPacketsV2Test` and `ClientPresentationTest` cover headless selector, codec and epoch/view store seams. |
| [Server sampling and projection](../../architecture/presentation/presentation_snapshot.md#server-capture-and-per-recipient-projection) | `PresentationServerBasicEntityTest` and `PresentationServerExternalBlockTest` cover production Basic assembly for ordinary and external targets. `PresentationServerRefreshTest` and `PresentationServerBaselinePagingTest` drive refresh and paging with recording ports. See [Create adapters](integrations.md#create-presentation-adapters). |
| [Property selection](../../architecture/presentation/presentation_snapshot.md#property-ping) | `PresentationPropertyCoreTest` and `ServerPropertyAdmissionTest` cover annotation and admission seams; `ClientPingRuntimeInteractionTest` reaches property create through a headless native-selector release. `PresentationPropertyFormatterTest` and `PresentationSelectorDraftModelTest` locate formatting and editor-model coverage. |
| [Policy and rule view](../../architecture/presentation/presentation_snapshot.md#server-policy-rule-view) | `PresentationSettingsPolicyTest`, `ConfigPresentationMigrationTest` and `ServerPresentationPolicyPacketsTest` cover policy reuse and edits, persistence inputs and rule-view codecs. Settings isolation, explicit-null and array-input cases are source-reviewed here, without a recorded pass. |
| Policy tick and diagnostics | `InventoryProductionPolicyTest` drives production reset and initial-baseline retry, including rule changes with an empty marker library. `PresentationDiagnosticsTest` and `PresentationServerDiagnosticsTest` exercise production warning paths with test appenders, including bounded client history. |

Fabric and NeoForge `InventoryMonitorDispatchTest` (`registeredPresentationHello*`)
and Forge `InventoryMonitorPayloadRegistrationTest` exercise the registered
`HELLO` entry with thread handoff and player/connection lifecycle fixtures,
including queued work from a replaced same-UUID connection. This is distinct
from the [registration and identity pins](identity-authority.md).

## Logical target wire coverage

`CompositeTargetPacketsTest` uses production `CREATED` and `WINNER` codecs and
the headless client store to check chest, Vault and tank grouped keys, including
corrupt inputs and old-version rejection. See the
[wire contract](../../architecture/network/protocol.md#presentation-snapshot-route-presentation-v2)
and [grouped receipt runtime coverage](#content-receipt-chat-and-pending-completion).
The [tank build record](build-checks.md#fluid-tank-grouping-and-presentation-verification)
locates the historical input for tank wire and headless receipt evidence.

## Target content preview

See the [content preview contract](../../architecture/presentation/presentation_snapshot.md#target-content-preview).

| Verification surface | Representative checks and evidence layer |
| --- | --- |
| Client observation and access | `ClientPresentationPreviewTest` and `PreviewFoundationRegressionTest` cover local-first fallback, retained-cache identity and access revocation with headless ports; `PreviewPropertyEntriesTest` locates nested entry projection. |
| Admission and capture | `PresentationPreviewServerTest` covers the queue with fake readers. `PresentationServerPreviewTest` drives the production tick, shared budget and fresh access checks, including external candidate binding and cycle accounting, headlessly. |
| Reader and packet boundaries | `MinecraftPreviewFieldAccessTest` uses instantiated entities and items; `MinecraftBlockReadSourcesTest` exercises provider-resolved binding. `PresentationPreviewPacketsTest` and `PresentationPreviewInnerSectionTest` cover bounded/rejected frames, including the existing section codec. |
| Fault and wiring evidence | `PresentationPreviewDiagnosticsTest` exercises reader, access and transport faults with fake ports and a test appender. `PresentationPreviewWiringTest` checks loader registration, thread handoff, prediction guard and queue cleanup statically. |

No execution result is recorded here for the preview suite. Optional-provider
gates and receipt evidence are under
[Create content preview](integrations.md#create-content-preview).

## Content receipt chat and pending completion

See the [receipt lifecycle contract](../../architecture/rendering/names_chat.md#content-receipt-lifecycle).

| Verification surface | Representative checks and evidence layer |
| --- | --- |
| Receipt projection | `PresentationReceiptContentTest` and `PresentationReceiptProjectorTest` cover codec and pure projection; `PresentationServerReceiptTest` reaches production initial-send with headless fixtures. The `sendInitial` bound itself is source/compile-covered only. |
| Message and pending completion | `ContentChatComposerTest` and `ContentChatLocalizationTest` cover composition and bundled locale inputs. `PendingContentChatControllerTest` covers callback failure and reentry; `PendingContentChatAcceptedStoresTest` drives lifecycle fences with actual stores headlessly. |
| Runtime delivery | `ClientPingRuntimeContentReceiptTest` drives the packet-dispatched runtime and selected-locale composer with recording effects, including replay fences and grouped-key matching. Its tank fluid receipt is a separate path from the immediate inventory snapshot. |
| Diagnostics | `ChatDiagnosticsTest` covers malformed-template fallback and locale lookup faults; `ClientBusinessDiagnosticsTest` checks locale-key cache warning and recovery with recording logs. |

### Immediate inventory creation snapshot coverage

`InventoryCreationSnapshotIntegrationTest` composes creation chat and HUD with
later Tracking using actual codecs and injected send/chat sinks. Cases include
delayed `HELLO`, denied or provisional content, and refusal or removal at handoff.
`ClientInventoryLanesTest` locates the marker-scoped acceptance checks.
Earlier passing cases used dynamic lane and receipt authorization, including
expiry and cancellation before handoff; revised cases are scoped in the
[frozen-authorization build record](build-checks.md#provider-trust-and-frozen-authorization-final-verification).

`InventoryCreationSnapshotPacketsTest` checks the inventory receipt wire and
corrupt frames. The loader `EncodedCreatedTransportTest` cases exercise encoded
handoff, refusal and ownership on a throwing send with injected final delivery;
Fabric and NeoForge `PresentationPayloadRegistrationTest` cover registered
codecs. See [server snapshot and budget coverage](inventory.md#creation-snapshot-server-coverage).

### Frozen recipient content authorization coverage and live gaps

`FrozenGrantReplayTest` exercises client projection across `RESET` and replay;
`FrozenGrantCompatibilityTest` and `FrozenInitialAdmissionTest` distinguish
typed rejection from a denied grant in headless admission. `FrozenGrantMalformedFrameTest`
covers round trips and corrupt input at the codec boundary. See the
[authorization contract](../../architecture/presentation/presentation_snapshot.md#frozen-recipient-content-authorization),
[server creation and delivery](identity-authority.md#frozen-recipient-authorization-coverage-and-live-gaps)
and [inventory provider coverage](inventory.md#frozen-recipient-authorization-and-fluid-provider-trust-coverage-and-live-gaps).

The missing end-to-end comparison is an existing Ping, a new create and a
no-Ping preview across a live policy/view transition and metadata refresh. It
needs per-recipient projection and repair over the connection, including a
change in source-read eligibility separately from the frozen grant.

## Names and chat

`PingChatBuilderTest` checks whole-message template expansion and fallback
headlessly. See [name composition](rendering.md#name-and-geometry-outcomes) for
the separate name-resolution evidence.

## Known automated gaps

- Running-loader negotiation, including a mixed-version peer, and a policy
  rule-view read/edit/broadcast with real persistence failure and actual editor
  focus, feedback and layout.
- World-backed preview and property create from native selection through
  authoritative admission, including prediction-guard application, provider
  membership and a live tag manager for property overrides (tests use supplied
  tag IDs).
- Installed Create or Sable observation and refresh in a real world, including
  loaded-sublevel sampling cost and packet ordering.
- Live receipt delivery and completion in multiplayer, including the immediate
  creation snapshot, rendered HUD/marker and chat overlay, audible feedback,
  resource reload and locale switching. The [local invalid-target path](../../UI/ping-feedback.md#local-pre-commit-target-loss)
  also lacks in-game trigger-to-GUI evidence; `MinecraftLocalErrorSinkTest`
  covers component composition.
