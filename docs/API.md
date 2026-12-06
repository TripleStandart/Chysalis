# Chysalis add-on API (API level 1, Chysalis 0.3.0+)

Add-ons should only use:

| Package / class | Side | What |
|---|---|---|
| `dev.chysalis.api.ChysalisApi` | both | block checks, read / write bits, safety net, materials and bit counts, tag `#chysalis:carved` |
| `dev.chysalis.api.client.ChysalisRender` | client | draw voxel grids in the terrain mesh, as free meshes, outlines, and as item icons |
| `dev.chysalis.voxel.VoxelGrid`, `dev.chysalis.voxel.Voxels` | both | the voxel data type (16x16x16, palette of block states) |
| tag `#chysalis:carved` | data | chiseled and shaped blocks (use it instead of hard-coding block ids) |

Everything else (`dev.chysalis.client.render.*`, `logic.*`, `block.*` ...) is internal and can be renamed in
any release. `ChysalisApi.VERSION` is the API level: methods keep their names and meaning within a level;
new methods arrive with minor Chysalis versions; a breaking change raises the level. Declare
`"chysalis": ">=0.3.0"` in `depends`.

## Texture styles (since 0.7.0)

`VoxelGrid` may hold the same material twice with different texture styles (`grid.style(index)`, `materialIndex(material, style)`,
`withVoxels(raw)` keeps palette and styles, `dev.chysalis.voxel.TextureStyle`). `materialIndex(material)` means style 0.
`GRID_CODEC` writes styles as an optional field. Add-ons that rebuild grids from `palette()` + `raw()` lose styles; use
`copy()` / `withVoxels`.

## Common

```java
ChysalisApi.isCarved(state)                       // chiseled or shaped
ChysalisApi.whyNotChiselable(level, pos, state, allowPartial)   // null = chiselable
VoxelGrid<BlockState> g = ChysalisApi.readBits(level, pos, true); // copy, or null
ChysalisApi.writeBits(level, pos, g);             // server; empty -> air, plain shape -> original block
ChysalisApi.runGuarded(player, pos, () -> ...);   // exceptions cancel the action instead of crashing
ChysalisApi.mainMaterial(level, pos);             // main material of chiseled / shaped blocks (both sides)
ChysalisApi.materialAt(level, pos, x, y, z);      // one voxel
ChysalisApi.bitCounts(level, pos);                // material -> bits, largest first
ChysalisApi.GRID_CODEC / GRID_STREAM_CODEC        // save / network format of a VoxelGrid (since 0.3.1)
// bits in the player's inventory and bags (since 0.3.4)
ChysalisApi.paysBits(player)                      // false in creative / with drop_bits=false
ChysalisApi.missingBits(player, cost)             // "Need N more bits of X" or null
ChysalisApi.takeBits(player, cost); ChysalisApi.giveBits(player, bits);
// bits of items and add-on blocks (since 0.3.5)
ChysalisApi.registerBitSource(MY_ITEM, stack -> bitsPerMaterial);   // the Bitcrusher crushes it into these
ChysalisApi.bitsOf(stack);                        // chiseled / shaped / bit / registered items, or null
// skills (since 0.4.0): stage names "prefix:name" in chysalis-skills.json are asked here
ChysalisApi.registerStageProvider("mystages", (serverPlayer, name) -> MyStages.has(serverPlayer, name));
ChysalisApi.naturalIntensity(serverPlayer, "chisel");  // 0-100
// wrench clicks on blocks Chysalis can't turn (since 0.3.9); first handler returning true takes it
ChysalisApi.registerWrenchHandler((player, level, pos, state, face, action) -> false); // action TURN / TURN_BACK / MIRROR
```

### Recipe blocks for world generation (since 0.5.0)

A recipe block is a chiseled block that stores a recipe instead of its bits: a grid source id, its
materials and a few ints (tens of bytes instead of ~1 KB). Bits are built from it when needed (drawing,
collision, chiseling) by the add-on's `GridSource`, which must be a pure function and be registered on
both sides. The first player edit turns it into a normal chiseled block, so a block that still has its
recipe is untouched since world generation. Without the source installed it shows its main material as
a full block (safe to uninstall the add-on).

```java
ChysalisApi.registerGridSource(id, (materials, params) -> grid);      // both sides, at init
ChysalisApi.placeRecipe(chunk, pos, id, List.of(stone, ...), params);  // ProtoChunk during world gen
ChysalisApi.placeRecipe(level, pos, id, materials, params);            // live level (server)
ChysalisApi.recipeSource(level, pos); ChysalisApi.recipeMaterials(level, pos); ChysalisApi.recipeParams(level, pos); // null once edited
ChysalisApi.registerRecipeShape(id, (materials, params) -> voxelShape);  // collision without bits (0.5.1, optional)
ChysalisRender.registerRecipeRenderer(id, (materials, params, emitter, view, pos, cull) -> true); // client (0.5.1, optional)
```

With a recipe renderer the chunk mesher hands the recipe to it instead of the bits, so recipe blocks are
drawn without ever building their 4096 voxels on the client; return false to get the normal voxel mesh.

### State-shaped blocks (since 0.6.0)

A block whose shape is stored in its block state (no block entity) can be worked with Chysalis tools like
a chiseled block: register what it is made of, and the first edit turns it into a normal chiseled block.

```java
ChysalisApi.registerBlockBits(myBlock, new BlockBits() {
    public BlockState material(BlockState s) { return Blocks.STONE.defaultBlockState(); }
    public byte[] mask(BlockState s) { return masks[index(s)]; } // 4096, x + 16 * (y + 16 * z), 1 = solid
});
```

Shapes that depend on the neighbours (since 0.7.2): override `mask(BlockGetter level, BlockPos pos, BlockState s)`.
Chysalis calls it for the block being worked on (server thread); `mask(state)` stays the fallback (no position).

### Add-on blocks made of bits (since 0.3.5)

A block entity that implements `dev.chysalis.api.BitHolder#chysalisBits()` is treated like a chiseled
block by `mainMaterial` and `bitCounts` (so Propagate and others see its materials). Unfurl's pieces do.

### Blocks with their own right-click that still take tools (since 0.3.4)

Chysalis lets right-clicks on interactive blocks (doors, chests, anything with a block entity or its own
use action) do the block's action. A block that should take Chysalis tools in some states implements
`dev.chysalis.api.ToolTarget#acceptsChysalisTools(state, level, pos, hit)` (asked on the client), e.g.
Unfurl's Joinery Bench in building mode.

## Client rendering

### In the terrain (chunk) mesh

From your own block model (Fabric `WrapperBlockStateModel`, registered with
`ModelLoadingPlugin ... modifyBlockModelAfterBake()`):

```java
@Override
public void emitQuads(QuadEmitter emitter, BlockAndTintGetter view, BlockPos pos, BlockState state,
                      RandomSource random, Predicate<@Nullable Direction> cullTest) {
    if (view.getBlockEntityRenderData(pos) instanceof VoxelGrid<?> g) {
        ChysalisRender.emitBlock((VoxelGrid<BlockState>) g, emitter, view, pos, cullTest::test);
    }
}
```

You get the same result as a chiseled block: textures from each material's real model, biome tints,
neighbour culling, glass frames, AO handling, translucency. Meshes are cached by grid content: hand the
renderer grids you no longer modify.

### Free meshes (block entity renderers, world overlays, screens)

```java
ChysalisRender.Mesh mesh = ChysalisRender.mesh(grid, ChysalisRender.view(level), pos); // build once
// glass / frames see the world's neighbours of pos; for moving parts give the neighbours yourself (since 0.3.9):
ChysalisRender.Mesh m2 = ChysalisRender.mesh(grid, view, pos, Map.of(Direction.UP, otherHalfGrid)); // missing = air
ChysalisRender.submit(mesh, poseStack, collector, light);                             // every frame
ChysalisRender.submitAt(mesh, collector, poseStack, cameraPos, x, y, z, light);        // world overlay

var boxes = List.of(new ChysalisRender.Box(0, 0, 0, 1, 2, 1, 0xC040FF40));
ChysalisRender.Mesh frame = ChysalisRender.outline(ChysalisRender.view(level), boxes, 0.012f);
```

### Item icons

Register a source in client init:

```java
ChysalisRender.registerItemPreview(Identifier.fromNamespaceAndPath("myaddon", "design"),
    new ChysalisRender.ItemPreview() {
        public Object key(ItemStack stack) { return stack.get(MY_COMPONENT); } // value equals/hashCode
        public List<ChysalisRender.Cell> cells(Object key) { ... one Cell(grid, dx, dy, dz) per block ... }
    });
```

Item model JSON (`assets/<ns>/items/<item>.json`). Inventory icons follow Chysalis' Mod Menu setting
(rotating 3D / still 3D / flat 2D); hand, ground and frames show the still 3D model. Cells are scaled to fit.

```json
{
  "model": {
    "type": "minecraft:condition",
    "property": "minecraft:has_component",
    "component": "myaddon:design",
    "on_false": { "type": "minecraft:model", "model": "myaddon:item/flat_icon" },
    "on_true": {
      "type": "minecraft:select",
      "property": "minecraft:display_context",
      "cases": [{
        "when": "gui",
        "model": { "type": "chysalis:preview", "model": {
          "type": "minecraft:special", "base": "chysalis:item/preview_gui",
          "model": { "type": "chysalis:addon", "source": "myaddon:design", "gui": true } } }
      }],
      "fallback": { "type": "minecraft:special", "base": "chysalis:item/preview_block",
                    "model": { "type": "chysalis:addon", "source": "myaddon:design" } }
    }
  }
}
```

`chysalis:preview` keeps the inventory icon cache in step with the setting (and animates rotating icons);
use it around every gui case.
