# Client rendering: culling, batched drawing, dynamic lights

Status: proposal, nothing built. Written 2026-11-23 against Pandorical 15.36.0, Minecraft 26.3,
Fabric loader 0.19.5, with Sodium in the house client pack.

Goal: three things players usually get from separate client mods (EntityCulling, ImmediatelyFast,
LambDynamicLights) come with Pandorical instead, built to know about everything Pandorical draws, and
offered to every server that runs it with nothing more to install.

Facts are marked **[V]** where they were read in this repository or a mod's own page, and **[I]**
where inferred and still to be checked.

## Why in Pandorical rather than in the pack

- **The outside mods do not know Pandorical's own drawing [I].** A moving structure is drawn as one
  batch anchored to a server entity's tracking radius [V: `structures()`], not as that entity's model.
  A culler that judges the anchor by its own small box can hide a whole ship whose hull is in plain
  view. Portal views and captures draw the world from cameras other than the player's
  [V: `client/portal/PortalViews.java`, `client/capture/ViewCaptures.java`]; a culler that only knows
  the player's camera can blank them. Context models and entity models replace vanilla shapes
  [V: `client/contextmodel`, `client/entitymodel`]; a context model that serves every facing is
  baked once and turned as it is drawn, through the renderer's quad transforms
  (`QuadEmitter.pushTransform`) [V: `client/contextmodel/Turned.java`], and a mega door or hatch
  is cut to its place in its bank the same way [V: `client/contextmodel/Sliced.java`], so a
  renderer that skips those draws every turned door, gate and hatch facing one way, and every leaf
  of a bank with its whole frame.
- **One install, every server.** A household client follows one pack; a player on another Pandorical
  server has none of it. Built in, the feature reaches everyone the server reaches.
- **Precedent for stepping aside [V].** `clumpExperience` is left out when Clumps is installed and
  `itemMergeRadius` when Get It Together, Drops! is. Each feature here does the same for the mod it
  stands in for, so a player who already runs EntityCulling, ImmediatelyFast or LambDynamicLights
  keeps it.

## 1. Culling

Skip drawing entities and block entities the player cannot see.

- Test against the section occlusion graph Pandorical already reaches
  [V: `client/mixin/SectionOcclusionGraphAccessor.java`] rather than ray-casting per entity: cheap,
  and it agrees with what the chunk renderer already decided.
- A structure is judged by the bounds of its blocks, not its anchor entity's box.
- Per camera: a portal view or capture culls against its own camera, or not at all.
- **Measure first.** Profile a busy scene (a village, a farm with item frames, a ship) on a low-end
  client with and without EntityCulling. If the gain is small with Sodium already culling chunk
  sections, this feature is not worth its risk.

## 2. Batched drawing

Draw Pandorical's own HUD overlays, screens and text with fewer buffer flushes per frame.

- Scope it to what Pandorical draws. Batching vanilla's HUD is ImmediatelyFast's job and needs no
  copy here.
- **Measure first, most of all here [I].** Pandorical's overlays may cost little next to the world.
  Profile a frame with every suite HUD showing (Map++ minimap, Poopsmith's gut bar, armor-hud) before
  writing any of it; if they are cheap, the outcome is "test ImmediatelyFast against our screens"
  rather than a feature.

## 3. Dynamic lights

A torch, a glowing item or a burning mob lights the blocks around it while it moves.

- A **client setting** (on by default) for whether this player sees them, and a **server setting**
  (on by default) for whether the server offers them, in the same sections the Mods screen already
  shows [V: README, "The Mod Menu"].
- Light comes from: a held or dropped item whose block emits light; an entity on fire or glowing;
  and an item or entity a server mod declares, by a tag such as `pandorical:dynamic_light` with a
  level, so an item a suite mod adds lights without a client update.
- **Sodium is in the house pack, so it is the case that decides the design [I].** Sodium builds chunk
  meshes with its own light pipeline; LambDynamicLights ships Sodium compatibility for that reason.
  Read how it does it before choosing a lightmap approach, and test with Sodium from the first spike.
- Bedrock players see nothing from it (Geyser has no dynamic lights); nothing breaks for them.

## Moving structures (built)

A structure is drawn from one baked mesh per structure, rebuilt when its blocks or the light where
it stands change [V: `client/structure/StructureMesh.java`, `StructureMeshes.java`]. The solid and
cutout layers are drawn by Pandorical's own feature renderer, registered through Fabric's
`FeatureRendererRegistry`, in the frame's solid phase with vanilla's moving-block pipelines and
textures [V: `StructureMeshRenderer.java`], the structure's turn in the model-view and where it
stands from the camera in the model offset, so the fog measures from the camera; translucent quads
go to the frame's sorted translucent phase as one submit, placed by their middle, and are sorted
among themselves every frame [V: `StructureTranslucentRenderer.java`]. None of it is chunk rendering, so Sodium's chunk renderer is not in the way
[I: to be checked under Sodium, and under Iris, which may want its own programs for a pipeline drawn
outside a render type]. If the meshes are submitted and never drawn for 30 frames running, as when
a mod replaces the feature pass, structures go back to block-by-block drawing for the session.
Light the structure carries, its own glowing blocks' and any light blocks a mod moves along with
it, is held steady at bake [V: `CarriedLight.java`]; light from outside bakes it again, two levels
changed at most twice a second and one level at most every five seconds. Dynamic lights are outside
light; Pandorical's light hook turns a mesh's relative positions into world ones. With
LambDynamicLights installed, structures are drawn block by block so its hook sees world positions.

## Order

Dynamic lights first: it adds something players see, with no gamble on a performance gain. Then
measure for culling and batching, and build only what the measurements justify.
