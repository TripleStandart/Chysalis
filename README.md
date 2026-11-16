# Chysalis

*Physalis + chisel.* Carve any full block into a 16×16×16 grid of bits, and the textures stay seamless.
This is a Minecraft **26.3 / Fabric Loader 0.20.1** port of the Luanti mod `chisel_bits` (inspired by Chisels & Bits and Vintage Story chiseling).

![icon](src/main/resources/assets/chysalis/icon.png)

## Download

Ready-made jars are on the [Releases page](https://github.com/TripleStandart/Chysalis/releases). Put the jar in your `mods` folder together with Fabric API (Minecraft 26.3, Fabric Loader 0.20.1+).

**Making a release:** set `mod_version` in `gradle.properties`, commit, then push a matching tag (`git tag v0.2.5 && git push origin v0.2.5`) or create a release named after that tag on GitHub. GitHub Actions builds the mod and attaches the jar to the release.

## What is in this version (0.2.0)

Every tool of the Luanti mod (see `FEATURE_SPEC.md`). **Sprint key = Aux1**, **G = tool options** (rebindable).

| Item | Recipe | Use |
|---|---|---|
| **Chisel** | `. I / S .` | Left-click carves (hold to keep carving), right-click restores inside the block. Sneak + left: next shape, sprint + left: next size. Sneak + right / G: radial brush menu. Sprint + right: Chisel Pad (precision mode). Slabs and stairs can be chiseled too. |
| **Bits** | from carving | Right-click places with the brush. Sneak + right: brush menu. Sprint + right: compact 4096 bits into a block. |
| **Bit Bag** | `L T L / L . L / L L L` (or wool + stick) | Right-click places the selected material. Sneak + right / G: bag screen (Use, Take, Store all bits, Brush). |
| **Chisel Wrench** | `I . I / . I . / . I .` | Rotates / mirrors chiseled blocks, turns / flips shaped blocks, steps beam textures through 24 orientations. |
| **Block Shaper** | `I . I / . I . / S . .` | Left-click a full block: smooth slope / curve / dome... (or a stepped, chiselable version). Right-click: shape menu. Click the underside for upside-down shapes. "Full block" undoes. |
| **Stamp** | `I I / . S` | Left-click copies a side's carved relief, right-click stamps it (red preview). Sprint + left: turn. Sneak + right: panel (mode carve / reset side). |
| **Blueprint** | `P P / P I` | Left-click copies a chiseled block's design, right-click builds it for bits (ghost preview). Sneak + right: placement panel. |
| **Beam Tool** | `I . . / S S S / . . I` | Right-click start, right-click end: a free-angle beam (ghost while aiming). Left-click: cancel / settings (material, thickness, snapping). |
| **Crowbar** | `I I / . I / . I` | Left-click a beam: breaks it and refunds every bit. |

A chiseled block that ends up as a single full material turns back into the original block (same state); a carved slab or stair restored to its own shape turns back into that slab or stair.

**Commands:** `/chysalis tools`, `/chysalis tool <name>`, `/chysalis kit`, `/chysalis bits <block> [count]` (gamemaster), `/chysalis pad`, `/chysalis recipes`.

**Settings:** `config/chysalis.properties`: `drop_bits`, `chisel_uses`, `shaper_uses`, `shaper_detail`, `bag_capacity`, `beam_max_length`, `crowbar_uses`, `wrench_uses`.

## How it works

* `dev.chysalis.voxel`: Minecraft-independent core ported from `voxel.lua`. It covers the palette grid, brushes, extrude, rotate/mirror, DDA trace, greedy box mesher (exact collision), greedy face mesher, RLE storage, the 29 Shaper shape expressions and the 24 beam texture orientations. It is unit-tested (`./gradlew test`).
* `ChiseledBlock` + `ChiseledBlockEntity`: voxel data in the block entity, with an exact `VoxelShape` for collision and outline, cached and swapped atomically.
* `ChiselOps`: the server-authoritative editing logic (carve / restore / place / wrench). The client only sends where it clicked, and the server recomputes the voxel and checks reach, protection and bits.
* Rendering (`ChiseledBlockRenderer`): a cached mesh per block, replayed each frame. Each face's UVs come from an affine map captured from the block's real baked model through the Fabric Renderer API, so carved faces show exactly the matching piece of the texture. This includes rotated logs, uv-lock, tinted grass/leaves, overlay layers and glass. Carved glass faces get a faint blue tint instead of frames.

## Building

Needs **JDK 25**.

```
./gradlew build        # jar in build/libs/
./gradlew runClient    # dev client
./gradlew test         # voxel core tests
```

The wrapper uses Gradle 9.6.0 and Loom 1.17, as Fabric recommends for 26.3. If `loom_version=1.17-SNAPSHOT` doesn't resolve, copy the exact value from <https://fabricmc.net/develop>.

See `PORT_STATUS.md` for what has been verified and what is still missing.

## License

MIT (code). The item textures for the chisel, wrench and bag come from the Luanti `chisel_bits` mod by the same author.
