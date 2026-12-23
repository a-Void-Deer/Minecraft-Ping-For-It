# Manual and integration verification

[Verification index](README.md) · [Build checks](build-checks.md)

## Manual and integration scenarios

The client checks need a running game. Use a development client for fault
injection and controlled inputs. Run the GPU probes separately in hidden
windows. They inspect pixels or native draw calls without a game session.

| Environment | Scenarios |
| --- | --- |
| Client input | [Selector text](#selector-readability), [Back and ice](#wheel-back-progress-and-ice), [rendering diagnostics and interruption](#rendering-diagnostics-and-wheel-interruption) |
| Client settings and display | [Settings](#settings), [marker scales](#marker-target-presentation), [direction indicator](#direction-indicator) |
| Connected clients and server | [Negotiation and policy](#presentation-negotiation-and-policy), [world-backed preview](#world-backed-preview-and-property-creation), [local target loss](#local-target-loss), [receipts](#multiplayer-receipts-and-updates), [entity tracking](#entity-tracking-on-a-multiplayer-client) |
| Multiplayer HUD | [Marker names and extra information](#marker-names-and-extra-information), [dropped items](#dropped-item-name-and-count) |
| Installed optional mods | [Sable and Simulated in a live world](#sable-and-simulated-in-a-live-world), [installed external presentations](#installed-external-presentations) |
| Hidden OpenGL window | [Stock GUI](#stock-gui-gpu-probe), [pointer clipping](#pointer-renderer-and-nested-scissor), [native item depth](#native-item-depth), [HUD submission and overlap](#marker-hud-submission-and-overlap), [marker outlines](#marker-outline-gpu-scenario) |
| Hidden GLFW framebuffer | [Offscreen selector frames](#offscreen-selector-frames) |

### Selector readability

Repeat for every [bundled locale](../../../README.md#languages) except
English (US) and Simplified Chinese.

1. Switch Minecraft to the locale. Hold the ping key and open the root wheel
   and populated submenus.
2. Move focus between entries. Look for clipped or unreadable titles,
   untranslated keys and unintended fallback text.