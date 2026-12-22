# Presentation verification

[Verification index](README.md) · [Manual and integration scenarios](manual-integration.md#manual-and-integration-scenarios)

## Presentation snapshot negotiation, policy and adapters

| Verification surface | Representative checks and evidence layer |
| --- | --- |
| [Session and value model](../../architecture/presentation/presentation_snapshot.md#route-and-negotiated-session) | `PresentationCoreTest`, `PresentationPacketsV2Test` and `ClientPresentationTest` cover headless selector, codec and epoch/view store seams. |
| [Server sampling and projection](../../architecture/presentation/presentation_snapshot.md#server-capture-and-per-recipient-projection) | `PresentationServerBasicEntityTest` and `PresentationServerExternalBlockTest` cover production Basic assembly for ordinary and external targets. `PresentationServerRefreshTest` and `PresentationServerBaselinePagingTest` drive refresh and paging with recording ports. See [Create adapters](integrations.md#create-presentation-adapters). |
| [Property selection](../../architecture/presentation/presentation_snapshot.md#property-ping) | `PresentationPropertyCoreTest` and `ServerPropertyAdmissionTest` cover annotation and admission seams; `ClientPingRuntimeInteractionTest` reaches property create through a headless native-selector release. `PresentationPropertyFormatterTest` and `PresentationSelectorDraftModelTest` locate formatting and editor-model coverage. |
| [Policy and rule view](../../architecture/presentation/presentation_snapshot.md#server-policy-rule-view) | `PresentationSettingsPolicyTest`, `ConfigPresentationMigrationTest` and `ServerPresentationPolicyPacketsTest` cover policy reuse and edits, persistence inputs and rule-view codecs. |
| Policy tick and diagnostics | `InventoryProductionPolicyTest` drives production reset and initial-baseline retry, including rule changes with an empty marker library. `PresentationDiagnosticsTest` and `PresentationServerDiagnosticsTest` exercise production warning paths with test appenders, including bounded client history. |

`PresentationPropertyFormatterTest` covers default and explicitly selected
health rows. For dropped items it checks separate ID and count grants, counts
without a usable ID, a missing count and unchanged chat formatting. Both item
selections leave the full property budget available. Its overfull projection
includes a translation with a blank visible prefix, and distinct references
can still produce identical truncated text.

`ClientPresentationTest` checks truncation, blank and formatting-only
rows, plain provider text without an annotation, and provider failure. See
[HUD layout](rendering.md#marker-sizes-and-label-layout)
for allocation between properties and inventory.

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

## Target content preview

See the [content preview contract](../../architecture/presentation/presentation_snapshot.md#target-content-preview).

| Verification surface | Representative checks and evidence layer |
| --- | --- |
| Client observation and access | `ClientPresentationPreviewTest` and `PreviewFoundationRegressionTest` cover local-first fallback, retained-cache identity and access revocation with headless ports; `PreviewPropertyEntriesTest` locates nested entry projection. |
| Admission and capture | `PresentationPreviewServerTest` covers the queue with fake readers. `PresentationServerPreviewTest` drives the production tick, shared budget and fresh access checks, including external candidate binding and cycle accounting, headlessly. |
| Reader and packet boundaries | `MinecraftPreviewFieldAccessTest` uses instantiated entities and items; `MinecraftBlockReadSourcesTest` exercises provider-resolved binding. `PresentationPreviewPacketsTest` and `PresentationPreviewInnerSectionTest` cover bounded/rejected frames, including the existing section codec. |
| Fault and wiring evidence | `PresentationPreviewDiagnosticsTest` exercises reader, access and transport faults with fake ports and a test appender. `PresentationPreviewWiringTest` checks loader registration, thread handoff, prediction guard and queue cleanup statically. |

Optional-provider gates and receipt evidence are inventoried under
[Create content preview](integrations.md#create-content-preview).

## Content receipt chat and pending completion

See the [receipt lifecycle contract](../../architecture/rendering/names_chat.md#content-receipt-lifecycle).

| Verification surface | Representative checks and evidence layer |
| --- | --- |
| Receipt projection | `PresentationReceiptContentTest` and `PresentationReceiptProjectorTest` cover codec and pure projection; `PresentationServerReceiptTest` reaches production initial-send with headless fixtures. |
| Message and pending completion | `ContentChatComposerTest` and `ContentChatLocalizationTest` cover composition and bundled locale inputs. `PendingContentChatControllerTest` covers callback failure and reentry; `PendingContentChatAcceptedStoresTest` drives lifecycle fences with actual stores headlessly. |
| Runtime delivery | `ClientPingRuntimeContentReceiptTest` drives the packet-dispatched runtime and selected-locale composer with recording effects, including single- and multi-property receipts, replay fences and grouped-key matching. Its tank fluid receipt is a separate path from the immediate inventory snapshot. |
| Diagnostics | `ChatDiagnosticsTest` covers malformed-template fallback and locale lookup faults; `ClientBusinessDiagnosticsTest` checks locale-key cache warning and recovery with recording logs. |

In `ClientPingRuntimeContentReceiptTest`, separate players mark opposite
halves of a double chest. The fixture delivers encoded property updates and
winner changes, then inspects the shared HUD rows. Separate grants for stress
and capacity expose any attempt to combine the values into a percentage.
The checks distinguish each source's color and updated value, restore the
older selection on cancellation and keep each original chat receipt intact.

The same fixture delivers separate item ID and count grants for one dropped
item. It checks count updates alongside the unknown-name fallback and
restores older counts after cancellation or expiry. Neither operation adds
property rows or rewrites chat.

### Immediate inventory creation snapshot coverage

`InventoryCreationSnapshotIntegrationTest` composes creation chat and HUD with
later Tracking using actual codecs and injected send/chat sinks. Cases include
delayed `HELLO`, denied or provisional content, refusal at handoff, `EXPIRED`
and `CANCELLED` removal before handoff, and policy changes after create. The
frozen create grant owns receipt content: a later `POLICY` hint cannot revoke
it, and expiry or cancellation before handoff cannot emit late chat.
`ClientPingRuntimeContentReceiptTest` delivers an inventory update with extra
rows hidden. After raising the line limit to one, it checks that the first
projected inventory tracking row carries the latest quantity and the single
chat message still has the creation quantity.
`ClientInventoryLanesTest` locates the marker-scoped acceptance checks.

`InventoryCreationSnapshotPacketsTest` checks the inventory receipt wire and
corrupt frames. The loader `EncodedCreatedTransportTest` cases exercise encoded
handoff, refusal and ownership on a throwing send with injected final delivery;
Fabric and NeoForge `PresentationPayloadRegistrationTest` cover registered
codecs. See [server snapshot and budget coverage](inventory.md#creation-snapshot-server-coverage).

### Frozen recipient content authorization coverage

`FrozenGrantReplayTest` exercises client projection across `RESET` and replay;
`FrozenGrantCompatibilityTest` and `FrozenInitialAdmissionTest` distinguish
typed rejection from a denied grant in headless admission. `FrozenGrantMalformedFrameTest`
covers round trips and corrupt input at the codec boundary. See the
[authorization contract](../../architecture/presentation/presentation_snapshot.md#frozen-recipient-content-authorization),
[server creation and delivery](identity-authority.md#frozen-recipient-authorization-coverage)
and [inventory provider coverage](inventory.md#frozen-recipient-authorization-and-fluid-provider-trust-coverage).

## Names and chat

`PingChatBuilderTest` checks whole-message template expansion and fallback
headlessly. See [name composition](rendering.md#name-and-geometry-outcomes) for
the separate name-resolution evidence.

`WheelFailureNoticeTest` checks the localized exception-type argument in all
bundled locales and exercises missing recipients, reentrant delivery, a second
recipient and delivery failures with an isolated launch gate. See the
[live interruption scenario](manual-integration.md#rendering-diagnostics-and-wheel-interruption)
for the chat overlay and game restart.

## Manual and integration checks

- Run loader negotiation, including a mixed-version peer, and a policy rule-view
  read/edit/broadcast with real persistence failure and actual editor focus,
  feedback and layout.
- Create a world-backed preview and property create from native selection through
  authoritative admission, including prediction-guard application, provider
  membership and a live tag manager for property overrides (tests use supplied
  tag IDs).
- Observe installed Create or Sable targets in a real world, including
  loaded-sublevel sampling cost and packet ordering.
- Deliver a live receipt and completion in multiplayer, including the immediate
  creation snapshot, grouped same-target property and tracking rows, rendered
  HUD/marker and chat overlay, audible feedback, resource reload and locale
  switching. See [marker names and extra information](manual-integration.md#marker-names-and-extra-information).
  Trigger the [local invalid-target path](../../UI/ping-feedback.md#local-pre-commit-target-loss)
  in game and inspect the GUI; `MinecraftLocalErrorSinkTest` covers component
  composition.
