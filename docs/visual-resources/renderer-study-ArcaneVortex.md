# ArcaneVortex Renderer Study

This is a visual-technique study of the downloaded `ArcaneVortex-0.7.10-1.20.1-Forge.jar`, not a runtime integration. The inspected file has SHA-256 `92BB03AC9BDDCD07F8E34D1BB39A3689FC930C1AD04326F3F4466F0E9743D79A`; its `mods.toml` declares `All Rights Reserved`. No code, textures, or shader source from the mod is copied into Forbidden Hex.

## What Was Studied

A curated subset was decompiled with the locally installed ForgeFlower 2.0.629.0 into `E:/项目文件/协作资料/ForbiddenHex/visual/ArcaneVortex_renderer_review_20261122/`. The review covers the apocalypse renderer's local screen rectangle, depth reconstruction, procedural field composition, multi-pass glow/depth targets, particle trail bloom, a procedural mesh builder, and selected shader descriptors. The mod also embeds `modelloader` 1.0.5; Forbidden Hex does not add or call it.

The transferable visual ideas are modular signed-distance motifs, derivative-based edge coverage, independent animated channels, and separating a bright pass from the readable silhouette. The review also found that some candidate paths directly bind/blit framebuffers and inspect depth attachments. Those paths are not adopted: Forge integration must use the project's own resource ownership, `ClientShaderCompatibility`, and visible vanilla fallback.

Photon is included as a separate effect-architecture reference, not as the source of this material's shape. The fixed 1.20.1 commit already audited in `visual/sources.md` informs the separation of continuous emission from bursts and of body lifetime from trail lifetime/width/color controls. It does not define a Photon-compatible API in this project.

## Project-Native Result

`sigil_weave` is an original, bounded material for the existing `NEW_ENTITY` geometry path. Its analytic diamond/line pattern uses `fwidth` for scale-aware edges; speed, pulse, motif density, softness, and glow remain explicit scalar controls. It is applied to the earlier local slash ribbon and the ritual preview's rune ring, while the main ritual bands retain the established depth-tested emissive render type. The material uses the existing shader compatibility gate; unavailable or forced-off custom shaders resolve to the vanilla emissive render type. It creates no post chain, FBO, MRT target, global vertex format, or gameplay dependency.

The sample commands remain development-client-only and local. They do not execute attacks or alter altar, energy, network, or teleport behavior. Geometry checks cover rune-count LOD, bounded coordinates, and invalid input; the client visual smoke path also checks the new shader's registration and controls. The development catalog now records the material and Photon-inspired control-axis recipes separately, mapping them to existing systems and offline tools instead of introducing either external renderer as a runtime dependency.

`VisualFxRenderer` exposes material selection, shader availability, distance detail and the shared particle budget. `SpellGeometry`, `SpellVolumeGeometry`, `PathRibbon` and `VisualTrail` supply geometry and sampled history. The opt-in `FLOW_ACCENT` material uses the shared `energy` shader. It measures the unwrapped UV footprint before alpha discard and fades the highlight as the pattern approaches subpixel scale. `/fh_vfx_preview flow` exercises the material on a local blade ribbon. Resource-pack controls and call examples are in `native-vfx-library.md`.

## Verification Boundary

Compile/resource parsing and the project's explicit visual smoke test are separate from normal-client rendering. The original downloaded mod was never launched. A live Forbidden Hex client review of the new shader, shader-pack compatibility, screen-distance readability, and concurrent-effect performance remains required.

## Worktree Check (2026-11-22)

`processResources compileJava` completed successfully with Java 17. The client smoke test and normal game were not launched in this pass; no Minecraft client was running to inspect. Treat shader appearance, real shader-pack fallback, and frame cost as pending rather than accepted.
