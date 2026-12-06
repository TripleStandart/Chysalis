# Chysalis port status (v0.7.3)

Written 2026-11-14 against Minecraft 26.3, Fabric Loader 0.20.1, Fabric API 0.163.0+26.3, Loom 1.17, Gradle 9.6.0, Java 25.
Spec: `FEATURE_SPEC.md` (the complete description of the Luanti mod).

## How far it is verified

| Part | State |
|---|---|
| `dev.chysalis.voxel` (pure Java) | **Compiled and tested**: 27 unit tests pass. New in 0.2: shaper orientation (all 8 orientations are permutations, slope rises away from the player, upside down works), smooth meshes for all 21 smooth shapes (inside the block, winding matches normals, high side matches the voxel shape in every turn), stamp patterns (face mapping, carve, reset, turn, mirror), beam maths (length, cost, cells, occupancy, snapping). |
| v0.1 Minecraft code | compiled by the user (two rounds of fixes). |
| v0.2 Minecraft code | **Written, syntax-checked, not compiled** (no access to Fabric's Maven here). Cross-references between the mod's own classes were checked with javac. |

**First thing to do:** `./gradlew build` and send the log. New API calls that could have shifted in 26.3:

1. `ClientPreAttackCallback` (left clicks incl. air) - `ClientInput`
2. `LevelRenderEvents.COLLECT_SUBMITS`, `LevelRenderContext#submitNodeCollector/poseStack/levelState().cameraRenderState.pos` - `WorldOverlays`
3. `GuiGraphicsExtractor` (`fill`, `text`, `blitSprite`), `Screen#extractRenderState` - all in `UiDraw` + screen overrides
4. `ImageButton(x, y, w, h, WidgetSprites, OnPress, Component)` + `WidgetSprites(id, id)` - `ClientCompat.spriteButton`
5. `AttachmentRegistry.create(id, builder -> builder.persistent(codec).initializer(...))`, `ServerLevel#getAttached/setAttached` - `BeamRegistry`
6. `PayloadTypeRegistry.clientboundPlay()`
7. `BlockAndTintGetter#getBrightness(LightLayer, BlockPos)` (beam light) - `ClientBeams.light`

## 0.7.3: texture stamp locked by old skills files

- User: the texture stamp answered "You can't use texture with the Stamp yet". `config/chysalis-skills.json` files written by 0.4 - 0.7.2 list the stamp's modes without `texture`, so the new mode counted as locked. The file now has a `version` (2); `Skills.upgrade` adds modes introduced after the file's version (`ADDED`: v2 stamp `texture`) to every `modes` list of that tool (base and tiers) and rewrites the file once.

## 0.7.1: rims along the layers

- User screenshot (gold steps; red = unwanted vertical rims at step corners and ends, green = wanted rims along the top and bottom edges of each layer and around top faces): new frame mode `TextureStyle.BANDS` (5) "rims along the layers": top / bottom faces are outlined like OUTLINE, side faces only get the border along their top and bottom edges (the horizontal in-plane axis never gets border texels, concave corners keep only their horizontal part). Joins across blocks like OUTLINE. Choosable per material (Bit Bag) and with the texture stamp. Checked with a plain-Java test of FaceMesher (two-layer step: 0 vertical rim cells in BANDS, 64 in OUTLINE).

## 0.7.0: slabs, texture styles, grass, Bitcrusher sounds, hopper speed (NOT BUILT YET: GitHub Actions blocked by billing)

- **Slabs and stairs** (`logic/Variants`): x_slab / x_stairs are paired with their full block by name (x, x_planks, xs, x_block). Chiseling one gives bits of the full block (`ChiselRules.gridOf`), old grids with slab / stair materials are mapped on the next edit (`VoxelGrid.mapMaterials` in `ChiseledBlockEntity.setGrid`), bit items of slab material count as the full block. Bits of one full block carved or built into a slab / stair shape become that slab / stair (`ChiselOps.originalBlock` -> `Variants.shaped`, masks of all non-waterlogged states, double slabs = full block).
- **Texture styles** (user screenshot: gold steps showed the texture's border on every step side): `VoxelGrid` keeps a style byte per palette entry (`TextureStyle`: frame mode 0 default / 1 rims around each face (connected across blocks) / 2 rims per block / 3 block grid (vanilla) / 4 no rims / 5 rims along the layers (0.7.1), bits 3-4 texture rotation); the same material may appear twice with different styles, so moves / turns / copies keep styles. Saved as optional `styles` bytes in `ChiselCodecs.GRID` (old data and add-ons unaffected). `FaceMesher.faces(vox, see, int[] modes, edge)` frames any material (not only glass). Client `render/TextureModes`: per-material default (Bit Bag screen "Texture: ..." button for the selected material, `config/chysalis-textures.properties`); glass without a choice follows the old global glass setting (now "Glass frames (default)"); everything else defaults to the block grid. Rotation turns the texture coordinates per face. Styled bits never turn back into a plain block.
- **Texture stamp** (`logic/TextureOps`, `StampData.texture`, `ToolPayload.STAMP_KIND` 16 / `STAMP_TEXTURE` 17): stamp screen "Stamp: patterns / textures"; texture kind: Rims mode, texture turn, back to default; right-click styles all connected bits of the clicked material (6-connected, on into neighbouring chiseled blocks, up to `wand_max_bits`; plain neighbours are not converted), left-click picks a style up. Free. Skills mode `texture` for the stamp.
- **Grass** (`logic/GrassGrowth`, random ticks on chiseled and shaped blocks): dirt bits with an open top turn green in patches (light >= 9) next to grass bits, grass blocks, add-on grass (Ripen terrain via `blockBits`) or grass in neighbouring chiseled / shaped blocks; grass bits under bits (or a solid block) turn to dirt; shaped dirt / grass switch material. Grass-like materials (`snowy` property: grass, podzol, mycelium) draw step sides with the texture's top row at the step's top edge (`BakedShape.grassLift`), so the green fringe follows the carving.
- **Bitcrusher sounds**: button "Sounds: always / only by hand / never" (`sound_mode`); "only by hand" = only input a player put in (`handFed`, cleared by container `setItem` from automation).
- **Hoppers** (`mixin/HopperBitsMixin`, optional injectors): bit stacks move a whole stack per transfer (rest goes back to the slot). **Bits stack to 99** (the most a Minecraft item stack can hold; 1024 is not possible without replacing item stack saving / networking).
- Wrench: Turn and Move modes already exist (options key on the wrench, 0.3.7); the stamp is for texture rotation.

## 0.6.2: subtler natural chiseling

- Each action is imperfect only with probability intensity/100 (`Natural.roll`; at 10% nine in ten actions are exact); the rest of the behaviour scales with the intensity as before.
- No more stray / floating bits: removed the ragged outline (`Natural.outline`) and edge drop-outs for chisel / bits / pad, and the "grow beside" step of `WandOps.roughen` (copies now only chip at corners, rarely). Chisel / bits / pad: the aim slips by 1 voxel (up to a quarter of the brush at 100%) in the face plane and the size is sometimes one step off. Stamp: the whole imprint slips sideways instead of missing / smudged cells. Wand: single layers are exact, thickened layers a little uneven. Smooth shapes: dents as before, but only on imperfect actions.

## 0.6.1: world-generation fix

- Chiseled / shaped blocks answer shape queries from world generation (`WorldGenRegion`: mob spawning, features)
  with a full block instead of reading their block entity across chunk borders (vanilla logged "unsafe terrain
  read" errors by the thousand and "Tried to access a block entity before it was created").
- Creative tab: sample bit stacks are single items (26.3 refuses stacks > 1; the whole Chysalis tab and its JEI
  entries were missing).

## 0.6.0: state-shaped add-on blocks

- `ChysalisApi.registerBlockBits(Block, BlockBits)`: an add-on block whose shape lives in its block state (Ripen's
  generated terrain since Ripen 0.4.0: no block entity at all) is read by every Chysalis tool as bits of
  `BlockBits#material` in the shape of `BlockBits#mask`, and becomes a normal chiseled block on the first edit.
  No extra "loosen" click. Whole-block tools (Stamp, Wrench) still want full blocks.
- The one-time old-heightmap / light check of chiseled blocks is remembered per block (`chysalis_hm`); before,
  it ran again for every chiseled block on every chunk load.

## 0.5.1: performance with many chiseled blocks

- Block entity renderers for chiseled / shaped blocks are no longer registered (client setting
  `fallback_renderer=false` in `config/chysalis-client.properties`; only needed for renderers without the Fabric
  Rendering API, Sodium 0.6+ has it). Registered, Minecraft visited every chiseled block every frame just to find
  out the chunk mesh had drawn it: with world-generated terrain that is thousands per chunk.
- Recipe blocks: `ChysalisApi.registerRecipeShape` (collision from the recipe, no bits) and
  `ChysalisRender.registerRecipeRenderer` (draws the block from the recipe; `getRenderData` returns the recipe
  for such sources), so untouched world-gen terrain never builds its voxels on the client and only builds them
  on the server when edited or mined. Mining speed, `mainMaterial` and chisel rules use the recipe's main material.

## 0.5.0: recipe blocks (for Ripen world generation)

- `ChiseledBlockEntity` can hold a `GridRecipe` (grid source id, materials, int params) instead of bits. Saved
  as `chysalis_recipe`, synced the same way; grid and collision shape are built lazily on first use
  (synchronized, double-checked), so loading a chunk full of natural chiseled blocks costs almost nothing
  until they are looked at or touched. `syncLight` skips recipe blocks (keeps them unbuilt on load).
- Any edit (`setGrid`, placing an item design) drops the recipe: "has a recipe" = untouched since generation.
- Missing source (add-on removed) or a failing source: the block shows its main material as a full block.
- API: `ChysalisApi.registerGridSource`, `placeRecipe(ChunkAccess|Level, ...)`, `recipeSource`, `recipeMaterials`, `recipeParams`,
  interface `dev.chysalis.api.GridSource`.

## 0.4.1: natural shapes, shaper shapes by stage

- Shaper shapes per stage: `shapes` in the shaper's rules takes shape ids or whole groups (`group:slopes`, `group:curves` ... see `ShapeExpr.GROUPS`); locked ones are greyed out in the menu (the default file has an example tier).
- Natural chiseling no longer turns shapes. Smooth shapes come out dented: `ShapedBlockEntity.Data` has `rough` (intensity) and `seed`; `SmoothMesh.roughened` subdivides the non-boundary triangles twice and moves their points by smooth value noise (4-voxel lattice, up to 2 voxels at 100%), fading to zero at the block boundary so neighbours still meet. Unit test `roughenedShapesStayInsideAndKeepTheirBoundary`. Since 0.4.2 the dents survive mining: the item component `ShapedData` keeps `rough` (tooltip "Imperfect: made with N% natural chiseling", icon shows the dents), placing dents it again by the same amount with a new seed (so the pattern differs, the degree doesn't). Items of different roughness don't stack.
- Stepped shapes, wand copies and blueprints: rim voxels drop out and a few bits are set down beside the surface (`WandOps.roughen`).
- Chisel / bits / pad outline (`Natural.outline`): rim cells sometimes missing and cells just outside the rim (in the face plane) sometimes added, also for single bits; extra bits cost bits.
- Natural button in the Bit Bag screen too (Bits rules; the brush screen opened with bits / bag uses them as well).

## 0.4.0: skills (History Stages) and natural chiseling

- `config/chysalis-skills.json` (`logic/Skills`): per tool (chisel, bits, shaper, stamp, wand, wrench, beam, blueprint) `allowed`, `sizes`, `shapes` (brush shapes; shaper shape ids), `modes` (chisel carve/add/extrude/pad, bits place/extrude, shaper smooth/stepped, stamp copy/carve/reset, wand blocks/mirror/surface/thicken, wrench turn/mirror/move/box, beam place, blueprint copy/place), `natural` (0-100) and `locked`. `stages`: tiers applied in order once all their `stage` names are reached; a tier changes only the fields it lists. Stage names: plain = History Stages (reflection on `net.bananemdnsa.historystages.api.stage.StageStates`, `isUnlockedFor` / individual / global; no compile dependency) or a vanilla entity tag without it; `tag:`, `advancement:`, `hs:`, `!` negates. Add-ons: `ChysalisApi.registerStageProvider`.
- Checked on the server for every action (`ChiselOps.handle`, `ToolOps.handle`): locked tools / modes / shapes refuse with a message, a locked size falls back to the nearest allowed one. Rules are polled every `check_every_ticks` (40) and synced to the client (`SkillsPayload`, `client/ClientSkills`): locked sizes / shapes / wand modes / shaper shapes are greyed out, sneak / aux cycling skips them.
- **Natural chiseling** (`logic/Natural`): a "Natural: N%" button in the brush, shaper, stamp and wand screens (0/10/25/50/75/100, per tool, `ToolPayload.SKILL_NATURAL` 100; disabled while `locked`). Effects: chisel / bits / pad aim wobbles in the face plane and the size is sometimes one step off; brush edges come out ragged (voxels at the rim are left out, the centre stays); stamp imprints miss cells and smudge next to them, resets miss cells; shaper sometimes sets the shape down turned and roughens stepped shapes; wand layers are uneven and copied blocks lose voxels on their outside; blueprints too. Missing voxels are not paid for.
- `/chysalis skills` lists your current rules, `/chysalis skills reload` (gamemaster) re-reads the file.

## 0.3.9: light, shading, Wand, fill protection, tub shapes

- **Shading**: inset (non-boundary) faces of chiseled meshes get voxel ambient occlusion baked into the vertex colour (`BakedShape.shadow`: filled voxels among the 4 in front of each corner), so carved walls, steps and recesses get corner shadows again; engine AO stays on for boundary faces only. Works the same with Sodium (it is in the baked colour).
- **Glowing bits**: chiseled and shaped blocks have a `light` blockstate property (0-15) set from their bits (`logic/BitLight`: per material, emission scaled by the cube root of its share, a quarter block of glowstone already gives full light). Old saves are fixed when the block loads (`HeightmapFix`).
- **Glass seams in free meshes**: `ChiselMesh.build(grid, level, pos)` now looks at the neighbours too; new API overload `ChysalisRender.mesh(grid, view, pos, Map<Direction, VoxelGrid>)` gives explicit neighbours (Unfurl's moving door halves).
- **Fill protection**: adding bits (chisel right-click, bits, pad, Wand) is all-or-nothing. If the carried bits (bag, inventory, vaults in range) can't pay the whole shape nothing is placed and "Not enough bits: need N x, have M" is shown.
- **Across block borders**: the chisel's add brush (FREE / SPHERE) spills into neighbouring blocks (air, replaceable, chiselable or chiseled) instead of being clipped; the clicked block's material is used; reach and protection are checked per block. Right-clicking a plain chiselable block grows it.
- **Chysalis Wand** (`item/WandItem`, `logic/WandOps`, `client/WandScreen`, recipe amethyst / chisel / stick): right-click a face. Modes: *Blocks* (copy the clicked blocks onto the empty layer in front, chiseled ones with their pattern, up to `wand_max_blocks` 64, same kind as clicked), *Mirror* (the same, pattern mirrored along the face's axis), *Surface* (one bit layer on the connected exposed surface, across blocks, up to `wand_max_bits` 8192), *Thicken* (all exposed voxels of the clicked block grow by the chisel size). Bits never overwrite bits, materials are kept, all-or-nothing. Green outline preview. Sneak + right-click / options key = modes. `ToolPayload.WAND` 90.
- **Shaper**: `cove_corner_in` (bowl, joins two coves at an inside corner: a tub corner) and `cove_corner_out` (a cove turned round an outside corner), stepped and smooth, in the Curves group.
- **API**: `WrenchHandler` / `ChysalisApi.registerWrenchHandler` - add-ons get Wrench clicks on blocks Chysalis can't turn (Propagate uses it for manual overrides).

## 0.3.8: rain

- 26.3 heightmaps (rain, snow, MOTION_BLOCKING) use the tags `#minecraft:blocks_motion_in_heightmap` / `_no_leaves`, not `isSolid` (there is no `blocksMotion()` in 26.3). Chysalis tags chiseled, shaped, beam, crusher, vault, frosted glass. `logic/HeightmapFix` re-checks each chiseled / shaped block's column once after it loads (old saved heightmaps), via `chunkSource.getChunkNow`, on both sides. `forceSolidOn` is also set on chiseled / shaped / beam.

## 0.3.7: wrench Move mode and boxes

- Wrench options screen (options key): Turn / Move mode, move step 1/2/4/8 bits. Move: right-click pushes bits away from you (into the clicked face), left-click pulls, sneak = 16 (a block).
- Box selection: sprint + right-click two corners (cyan frame while a wrench is held), sprint + left-click clears. Clicks inside the box move / turn / mirror the whole box (`logic/RegionOps`: reads the box as one volume - air, chiseled, plain and partial chiselable blocks, replaceable plants as empty - changes it, writes back only changed blocks). Moves that push bits out of the box are refused; turns need a square cross-section. Free (bits are kept). `ToolPayload` WRENCH_MOVE 80 / WRENCH_REGION 81, config `wrench_max_blocks` (8). Runtime-tested in Unfurl's smoke test.

## 0.3.6: Bit Vault

- Bit Vault (`block/BitVault*`, `client/VaultScreen`): bits per material (config `vault_capacity` 64 blocks' worth, `vault_materials` 32), keeps contents when broken (component `chysalis:vault`, also creative), players within `vault_range` (6) pay and place bits from it (`BitInventory.count/take`), hoppers top/sides in (bit items), bottom out (chosen "Out" or most plentiful), comparator, screen (Take, Out, Store all). A Bitcrusher next to it sends its bits there. Recipe `I B I / B R B / I B I`.
- Config `crusher_make_blocks` / `crusher_bits_out` (defaults of new crushers). Glass gets a light swatch in bag / crusher / vault lists (`UiDraw.swatch`).

## 0.3.5: Bitcrusher, bits of things

- **Bitcrusher** (`block/BitcrusherBlock`, `BitcrusherBlockEntity`, screen `client/CrusherScreen`): takes anything with bits (`ChysalisApi.bitsOf`: chiseled / shaped / bit items, registered add-on items like Unfurl designs; plain chiselable blocks = 4096 bits only while "full blocks" is off and `crusher_plain_blocks=true`). Crushes over time (8 ticks + bits/256), no fuel, grindstone sound, WORKING blockstate (front lamp). Stores bits per material (max 16 materials, 4 blocks' worth per material that stays bits). "Full blocks" on: a full-cube material (not slabs) at 4096 bits becomes its block in 9 output slots.
- Automation: `WorldlyContainer` (slots 0 input, 1-9 output, 10 bit slot). Top / sides insert only things with bits; bottom takes output slots, or in "bottom gives: bits" mode the bit slot (refilled with up to 64 bits of a stored material). Redstone signal pauses; comparator = output fullness. Works with hoppers; Create on Fabric wraps vanilla containers.
- Player: right-click with an item inserts (sneak: one), otherwise opens the screen (progress, stored bars, Take = up to 4096 bits into bags first, Take blocks, Take back input, two switches). Breaking by a player gives stored bits (bags first); other removal drops them as bit items. Actions via `ToolPayload` CRUSHER_* (70-73).
- Recipe `I H I / I G I / M C M` (iron, hopper, grindstone, smooth stone, chisel); textures generated by `tools/crusher_textures.py`; verified in Unfurl's client game test (screenshots of block and screen).
- API: `ChysalisApi.registerBitSource(item, fn)`, `ChysalisApi.bitsOf(stack)`, interface `dev.chysalis.api.BitHolder` for add-on block entities (`mainMaterial` / `bitCounts` use it).
- Plan for the next steps: `chysalis/PLAN_BITCRUSHER.md` in the project (tweening, Bit Vault, next Unfurl blocks).

## 0.3.4: API additions

- `dev.chysalis.api.ToolTarget`: interactive add-on blocks can accept Chysalis tools in some states (Unfurl bench building mode: bits could not be placed on it).
- `ChysalisApi.paysBits / bitsCarried / missingBits / takeBits / giveBits`.

## 0.3.3: glass seams

- No faces between the same glass in neighbouring chiseled blocks (or a plain block of that glass): `FaceMesher.Edge#hides`, neighbours are part of the BakedShape cache key for every grid with see-through materials. Removes the frame lines inside multi-block windows.
- Inner (concave) corners of a glass region get the frame's corner texel.

## 0.3.2: fix world loading with Create installed

- The Create sandpaper recipe for Frosted Glass used the wrong format (`ingredients`/`results` lists); Create Fly 26.3 expects `ingredient` + `result` (checked against its own rose quartz recipe). A broken recipe stops the world from loading.

## 0.3.1: API grid codecs

- `ChysalisApi.GRID_CODEC` / `GRID_STREAM_CODEC` (Unfurl stores designs with them).

## 0.3.0: public add-on API

- `dev.chysalis.api.ChysalisApi` (both sides) and `dev.chysalis.api.client.ChysalisRender` (client), API level 1,
  documented in `docs/API.md`. Rendering: terrain emit (replaces Unfurl's `UnfurlBridge`), free meshes, outlines,
  add-on item icons (special model type `chysalis:addon` + `ChysalisRender.registerItemPreview`).
- Tag `#chysalis:carved` (chiseled + shaped) for add-ons instead of hard-coded ids.
- Internals stay as they were, so Unfurl 0.1.0 (UnfurlBridge) keeps working until it migrates.

## 0.2.9: connected glass, frosted glass, lighting, preview settings, lying down fix

- **Glass frames** (Mod Menu, client): *around the whole pane* (default; frames join across neighbouring chiseled
  glass, `FaceMesher.Edge` + neighbours in the BakedShape cache key), *per block* (0.2.8), *block grid* (vanilla), *none*.
- **Frosted Glass** block (glass + sand shapeless; Create sandpaper polishing when Create is installed): frameless,
  milky, chiselable - for hand-made frames and patterns in clear glass.
- **Lighting**: carved (inset) faces no longer use ambient occlusion (`QuadEmitter#ambientOcclusion(FALSE)`), which
  sampled the solid blocks beside the chiseled block and made recesses nearly black.
- **Preview settings** now apply: gui icons are cached in an atlas by model identity; a `chysalis:preview` item model
  adds the mode to the identity and marks rotating icons as animated.
- **Lying down**: extra pose backstop at the end of `Player#updatePlayerPose`, a log warning if the pose does not
  change, and `/chysalis lie` as an alternative to the key.

## 0.2.8: glass frames, lying down

- **Glass frames follow the carving**: for framed see-through materials (`TransparentBlock`, tag `c:glass_blocks`)
  `FaceMesher` puts the texture's border texels on the outline of each flat region of the carved shape; inner
  cells keep their texels (still greedily merged). Applies to the chunk mesh and the fallback renderer. Unit-tested.
- **Lie down** (key Z, rebindable; press again or jump to stand up): crawling pose on open ground like in Vintage
  Story (`PlayerPoseMixin` on `Player#getDesiredPose`, state in `LyingDown`, synced with `LiePayload`).
  Never while flying, riding, sleeping, gliding or in water.

## 0.2.7: extrusion, item previews, shaper groups, bag filters, Jade

- **Extrusion** runs one way only: carving goes from the clicked face *into* the block (and on through the
  blocks behind), placing/filling grows *outward* from the clicked face. No more cross shapes (`Brush.extrudeToward`, unit-tested).
- **Item previews** (special item model renderers, `ItemPreviews`): bits show a small cube of their block;
  picked-up chiseled and shaped blocks show their real geometry; a bit bag with a chosen material shows
  that bit in the corner of its icon. Mod Menu: *Chiseled item previews* = rotating 3D / still 3D / flat 2D.
- **Shaper**: 12 new shapes, mostly *sloped walls* carved from both sides (45, 1:2, 2:1 slanted walls, sloped
  plates, diagonal walls, half wall, wall with sloped / gable top, buttress), smooth and stepped. Shapes are
  in collapsible groups (Slopes, Sloped walls, Corners, Roofs, Curves, Round, Stairs, Walls & pillars),
  the list scrolls, and hovering a shape shows its bits and the cost / refund for the looked-at block.
  Shaped and chiseled blocks convert directly to another shape (no full block needed).
- **Bits for shapes** (`ChysalisConfig.shapesUseBits`, Mod Menu toggle, default off): smooth shapes hold a set
  number of bits and shaping gives / takes the difference (refused when bits are missing). Stepped (chiseled)
  shapes always trade bits (when bit drops are on). Off: smooth shapes are worth a whole block, so they are free
  from full / shaped blocks and only a chiseled source pays its missing bits (no duplication either way).
- **Bit bags**: "Collects: everything / only marked" with per-material collect toggles and "add looked-at block";
  the selected material is sticky (stays selected at 0 bits, never switches by itself); running out shows a notice.
- **Jade** (optional): looking at a chiseled block lists bits per material (mixed blocks too); shaped blocks
  show shape and material. The same per-material list is in the chiseled item tooltip.

## 0.2.3: which blocks are chiselable, and safeguards

Detection (`ChiselRules.verdict`), in order:
1. Hard refusals no list can override: air, fluids, block entities, non-model render shape, unbreakable.
2. Owner lists: `config/chysalis-blocks.properties` (`/chysalis block allow|deny|auto <block>`), tags `#chysalis:not_chiselable`, `#chysalis:chiselable`.
3. Interactive blocks: `BlockInspector` checks by reflection whether any class of the block overrides `useWithoutItem`, `useItemOn`, `getMenuProvider` or `newBlockEntity` (covers blocks of other mods), plus the classic class list and redstone sources.
4. Shape: the visible (outline) shape must lie on the 1/16 grid; full or (Chisel only) box-shaped.
5. "Unsure" flags for mod blocks: behaviour overrides in mod classes (tick, entityInside, neighborChanged ...), see-through non-glass, light emission.

Client gate (`ChiselGate`, before the first action on a plain block):
- `ModelCheck` replays the model and compares it with the shape on the bit grid (flat, axis-aligned, grid-aligned faces on solid matter; every visible side covered). A 3D model is refused.
- Unsure blocks open a one-time question (Chisel it / Never / Not now), remembered in `config/chysalis-block-choices.properties`; the confirmation is sent to the server (`ToolPayload.VOUCH`), which refuses unsure blocks without it.

Safety nets:
- Every server tool action runs inside `ChiselRules.runAs`: an exception cancels the action, puts the block on the deny list and tells the player instead of crashing.
- Rendering: unreadable models fall back to a plain texture in the block's map colour; errors in the chunk model are caught.
- `/chysalis undo`: restores the original block of the player's most recently chiseled block (bits for carved voxels are taken back in survival).

Also fixed: faces inside the block (slab tops, stair steps) had no texture mapping; "full" now uses the visible shape (soul sand, mud).

## 0.2.2: performance (what the Chisels & Bits Fabric port learned)

The Chisels & Bits Fabric 26.2 port (westernbear/ChiselsAndBits, PR #10) went from single-digit FPS in chiseled-heavy worlds to normal by (1) baking chiseled blocks into the chunk mesh instead of drawing them every frame through a block entity renderer, (2) one immutable mesh per distinct shape, (3) never emitting faces against opaque bits and dropping block-edge faces covered by an opaque neighbouring chiseled block. Bits and Chisels (CoolMineman) likewise uses greedy meshing + the Fabric Renderer API. Chysalis now does all three:

- `VoxelBlockModel` (wraps the block model via `ModelLoadingPlugin#modifyBlockModelAfterBake`, `WrapperBlockStateModel`) emits `BakedShape` quads in `emitQuads`; data from `RenderDataBlockEntity#getRenderData` / `getBlockEntityRenderData` (thread-safe on chunk builder threads). Chunks re-mesh only when a block changes. Side effect: smooth lighting and ambient occlusion on chiseled and shaped blocks.
- `BakedShape`: flat arrays, shared per distinct content (soft-reference cache), tints applied at emit time (biome-dependent), resource reload detected.
- Culling: interior faces (FaceMesher), `cullTest` against full neighbours, and chiseled-chiseled culling against the neighbour's opaque touching layer.
- The block entity renderers stay registered as a fallback and stand down as soon as the terrain path produces geometry (e.g. if another renderer doesn't support the Fabric Renderer API).
- World previews (stamp, blueprint ghost, pad cursor) are cached and rebuilt only when their inputs change.
- New risk points: `ModelLoadingPlugin`/`WrapperBlockStateModel` names, `QuadEmitter#chunkLayer`, `getBlockEntityRenderData` on `BlockAndTintGetter`.

## 0.2.1 additions

- Radial brush menu re-laid out: labels sit outside the ring beside their button, the centre column (icon, names, Extrude, Precision | Done) is sized to fit inside the ring.
- First-person tool animations (Punchy!-style), toggle + strength + arm-swing mode in a config screen (Mod Menu "Configure" button; also `config/chysalis-client.properties`).
- New risk points: mixin `ItemInHandRendererMixin` targets `ItemInHandRenderer#renderArmWithItem` (optional injectors: if the name changed, animations silently do nothing), mixin compatibility level `JAVA_25`, Mod Menu 21.0.0 compile-only dependency, `Minecraft#getDeltaTracker`.

## Feature coverage (spec sections)

| Spec | Feature | State |
|---|---|---|
| 2.2 | Normalisation: empty -> air, one full-cube material -> the original block (same state), **a slab / stair carved and restored to its own shape -> the original slab / stair** | done |
| 3.1 | Chiselable rules incl. interactive blocks (doors, gates, buttons, levers, plates, rails, redstone, block entities), connecting shapes, shaped blocks, beams | done |
| 3.1 | Partial box blocks (slabs, stairs, paths) with the Chisel only | done |
| 3.2 | Valid-target rule + messages for whole-block tools | done |
| 3.3 | Bit economy, all-or-nothing checks "Need N more bits of X" | done |
| 3.5 | Right-click pass-through on interactive blocks | done |
| 3.6 | Durability: chisel 1000, shaper 500, crowbar 300 (config) | done |
| 6 | Chisel: carve, restore, sneak = next shape, sprint key = next size, extrude through n blocks | done |
| 7 | Radial brush menu with the Luanti images (normal/hover/selected), hub icon, Precision, Extrude, Done | done |
| 8 | Bits: place with brush, compaction (sprint + right-click; 4096 bits from inventory + bags, since stacks hold 64) | done |
| 9 | Bit Bag screen: Use / Take / Store all bits / Brush / Close, scrolling | done |
| 10 | Chiseled block item "Chiseled <material>" | done (icon is generic) |
| 11 | Wrench on chiseled blocks, shaped blocks (turn / flip), beams (24 orientations, sprint = +4, mirror) | done |
| 12 | Block Shaper: smooth and stepped pages, 29 shapes, orientation from facing, upside down from the underside, Full block restore (shaped free, chiseled paid), detail setting | done |
| 12.6 | Shape menu with icons (7 columns), page buttons, gold highlight, hints | done |
| 13 | Shaped block: smooth mesh with planar-projected textures, collision, item "<Shape> (<Material>)", placing keeps orientation rules | done |
| 14 | Stamp: copy / carve / reset (paid), sprint = turn, panel (preview, mode, turn, mirror, clear), red preview in the world | done |
| 15 | Blueprint: copy / place (paid), sprint = turn, placement panel (D-pad, Out / In, Turn, Tilt, Roll, Mirror, Place, Clear, side), ghost preview (red when blocked, max 90 boxes), filled icon | done |
| 16 | Chisel Pad: side panel, slice grid, cursor across block borders, D-pad, Out / In, Carve / Add, brush disc, grid toggle, panel side, yellow world cursor, `/chysalis pad` | done (grid cells use the material's map colour, not the texture pixel) |
| 17 | Beam Tool: start / end, snapping (7 modes), ghost, cost W*W*L, settings screen (material, thickness, snapping, "use the block I look at"), collision cells, registry, exact refund | done (selectors with arrows instead of dropdowns) |
| 18 | Crowbar | done |
| 19 | Options key (G): per tool | done |
| 20 | Commands | `/chysalis bits`, `/chysalis tools`, `/chysalis tool <name>`, `/chysalis kit`, `/chysalis pad`, `/chysalis recipes` |
| 21 | Settings | drop_bits, chisel_uses, shaper_uses, shaper_detail, bag_capacity, beam_max_length, crowbar_uses, wrench_uses |
| 24 | Touch screen | not applicable to Minecraft |

## Decisions

- **Bits:** 64 per stack (vanilla limit), plus the Bit Bag. Compaction counts all bits you carry.
- **Options key:** G, rebindable. Aux1 = the sprint key.
- **Beam collision:** exact voxel collision cells (invisible blocks, can't be mined; only the Crowbar breaks beams).
- **Shaped block collision:** sampled at 2-voxel steps (8x8x8), like the Luanti octant idea but finer.

## Known gaps

- Bit / chiseled item icons are generic (no per-material icon).
- No LOD for extremely detailed blocks (`max_boxes`).
- Chiseled and shaped blocks render with one light level per block (no smooth lighting).
- German translation only covers v0.1 texts; new texts fall back to English.
- Icon redesign deferred.
