# Testing and verification

Use this index to find each subsystem's automated checks, the inputs exercised
by a build, and the manual or integration scenarios that cover behavior a
headless test cannot reach.

For implementation changes, run the relevant automated tests and repository
lint, static-analysis, format, type and compile checks. Build every affected
Fabric, Forge and NeoForge source set, and run `verifyModIdentity` when loader
packaging, artifact identity or the complete shippable artifact set is in scope.
Use the public commands in the
[repository README](../../../README.md#install-build-and-verify).

NO execution history, commit number, actual test results, and repair processes should
exist in documentation files.

For a documentation-only change, check the changed documents' links, headings,
fenced blocks and affected coverage statements.

## Coverage by subsystem

| Page | Checks and scenarios |
| --- | --- |
| [Build checks](build-checks.md) | Source-set, build-task, artifact-identity and documentation-tooling checks. |
| [Manual and integration verification](manual-integration.md#manual-and-integration-scenarios) | Manual scenarios for multiplayer marker display, cancellation and expiry, selector readability and settings input. |
| [Identity and authority](identity-authority.md) | Domain and target identity, authority, client marker runtime and rate-policy checks. |
| [Presentation](presentation.md) | Presentation negotiation, policy, adapters, wire projection, content preview and receipt checks. |
| [Interaction](interaction.md) | Capture, wheel, cancellation, selection, picking seams and client interaction runtime checks. |
| [Configuration and settings UI](configuration-ui.md) | Configuration grammar, server-settings, logging-profile, HUD and settings-screen checks. |
| [Shared sources](shared-sources.md) | Shared-source identity, access, capture results, sync publication and cost accounting checks. |
| [Inventory](inventory.md) | Inventory preview/tracking, logical containers, pools, budgets, snapshots, HUD and performance checks. |
| [Rendering](rendering.md) | Names, geometry outcomes, presentation subjects, overlay layout and renderer seams. |
| [Integrations](integrations.md) | Diagnostics, Create, Sable, Aeronautics, Simulated and optional-rendering checks. |

## Known gaps

Record known gaps briefly **ONLY** in the end of each section.

If a manual test or scenario is needed, record it in `docs\testing\verification\manual-integration.md`.
