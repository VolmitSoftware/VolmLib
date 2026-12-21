# VolmitAtlas

VolmitAtlas supplies original block art for Iris Studio on hosts without a Minecraft client. The standalone resource pack is [VolmitAtlas.zip](../shared/src/main/resources/volmit/studio/VolmitAtlas.zip). The shared library embeds that file unchanged. Studio uses only this atlas.

VolmitAtlas and its generator are licensed under the [GNU General Public License](../LICENSE), version 3 or later. The ZIP includes the full license in `LICENSE.txt`.

## Build and mirror

The public mirror is [media.volmitsoftware.com/packs/iris/VolmitAtlas.zip](https://media.volmitsoftware.com/packs/iris/VolmitAtlas.zip) in the Cloudflare R2 bucket `volmit-docs-media`. The shared resource build and the first Studio preview on a server each try the mirror. Both accept only a byte-for-byte match with the bundled ZIP. An unavailable or mismatched mirror falls back to the bundled copy. Updating the artwork requires releasing the matching ZIP in VolmLib. No credentials are needed to read the public URL.

Run `./gradlew :shared:prepareVolmitAtlas` from VolmLib to prepare the ZIP in `shared/build/generated/atlas/volmit/studio/`. The task checks the block and texture catalogs before packaging. Gradle can reuse an up-to-date result. Use `--offline` to skip the mirror entirely.

## Regenerate the pack

Run these commands from this directory with Python 3.12 and Pillow 13.0.0 installed.

```sh
python3 -B generate.py
```

The generator runs offline and writes the ZIP directly into the shared library's resources. The Java build uses that ZIP and needs no Python environment. The generator uses fixed seeds and ZIP timestamps. Keep the Python, Pillow and compression library versions consistent for byte comparisons.

## Artwork and scope

`textures.txt` and `blocks.txt` list compatibility identifiers across Java Edition 1.21.1, 26.1.2, 26.2, 26.3 and 26.4.1. The drawing routines use hand-selected palettes, seeded patterns and pixel primitives.

The ZIP contains PNGs under `assets/minecraft/textures/block/`. Related blocks can share artwork. Water and lava use animation strips. Studio shows a single frame. The pack icon depicts an alpine waterfall at sunset.

Studio also reads the simplified shapes under `studio/`. These stay outside the game's resource namespace so clients retain their own models. The shapes approximate block entities, special renderers and state changes. Examples include straight stairs for corners and plain colored banner cloth. The seven invisible or transient identifiers in `models.INVISIBLE` have no standalone preview.

When extending the catalog, add identifiers to the sorted lists and update the material and shape rules. Run the generator again. It rejects missing material mappings and blank drawings. Keep any comparisons with game artwork outside the ZIP and library.
