# Testing and verification

Use this index to find a subsystem's automated checks and known gaps, the
inputs exercised by a build, or a manual scenario ready to run.

For implementation changes, run the relevant automated tests and repository
lint, static-analysis, format, type and compile checks. Build every affected
Fabric, Forge and NeoForge source set, and run `verifyModIdentity` when loader
packaging, artifact identity or the complete shippable artifact set is in scope.
Use the public commands and task orientation in the
[repository README](../../../README.md#install-build-and-verify). Report manual
behavior as verified after exercising it or covering it with an appropriate
automated test.

NO execution history, commit number, actual test results, and repair processes should
exist in documentation files.

For a documentation-only change, check the changed documents' links, headings,
fenced blocks and affected coverage statements, and report those checks as the
commands or review actually performed.

## Evidence responsibilities

For the behavior a check exercises, follow the
[documentation guide](../../README.md) to the relevant contract.

| Page | Responsibility |
| --- | --- |
| [Build checks](build-checks.md) | Source-set, build-task, artifact-identity and documentation-tooling evidence and its limits; durable execution evidence for identified inputs. |
| [Manual and integration verification](manual-integration.md#pending-manual-and-integration-matrix) | Pending manual and integration scenarios. |
| [Identity and authority](identity-authority.md) | Domain and target identity, authority, client marker runtime and rate-policy coverage. |
| [Presentation](presentation.md) | Presentation negotiation, policy, adapters, wire projection, content preview and receipt coverage. |
| [Interaction](interaction.md) | Capture, wheel, cancellation, selection, picking seams and client interaction runtime coverage. |
| [Configuration and settings UI](configuration-ui.md) | Configuration grammar, server-settings, logging-profile, HUD and settings-screen coverage. |
| [Shared sources](shared-sources.md) | Shared-source identity, access, capture results, sync publication and cost accounting coverage. |
| [Inventory](inventory.md) | Inventory preview/tracking, logical containers, pools, budgets, snapshots, HUD and performance coverage. |
| [Rendering](rendering.md) | Names, geometry outcomes, presentation subjects, overlay layout and renderer seams. |
| [Integrations](integrations.md) | Diagnostics, Create, Sable, Aeronautics, Simulated and optional-rendering coverage. |

## Known gaps

Close a topic's coverage gap with a named automated check or a recorded
manual or integration run that exercises the behavior in question.

## Recording future evidence

- Retain unique failures, outstanding checks and input differences that change
  how a result should be interpreted. Use a shared revision or artifact to
  identify the tested input when available.
- Keep raw logs and full execution histories in the change's external evidence
  report. Record machine-independent evidence that stays valid over time; keep
  local usernames, hardware, operating systems, test dates and other
  environment-specific values out of this repository's verification
  documentation.
