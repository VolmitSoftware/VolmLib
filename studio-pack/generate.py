"""Build VolmitAtlas using only the identifier lists and our drawing routines."""
import hashlib
import io
import json
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

from PIL import Image
from illustration import icon
from models import BLOCKS, HERE, INVISIBLE, TEXTURES, definitions
from nature import fluid
from special import paint

OUTPUT = HERE.parent / 'shared/src/main/resources/volmit/studio/VolmitAtlas.zip'
PACK = {'pack': {
    'description': 'VolmitAtlas • Original 16×16 block art by Volmit Software',
    'pack_format': 34, 'supported_formats': {'min_inclusive': 34, 'max_inclusive': 104},
    'min_format': [34, 0], 'max_format': [104, 0]
}}
CREDITS = """VolmitAtlas
Original procedural pixel art and Studio preview shapes by Volmit Software.
Copyright (C) 2026 Volmit Software

VolmitAtlas is licensed under the GNU General Public License, version 3
or (at your option) any later version. It comes without any warranty.
See LICENSE.txt for the full terms.

Source and generator: https://github.com/VolmitSoftware/VolmLib/tree/master/studio-pack

Minecraft is a trademark of Mojang. This independent pack is unofficial.
"""


def png(image):
    data = io.BytesIO()
    image.save(data, format='PNG', compress_level=9)
    return data.getvalue()


def animation(name):
    size = 32 if name.endswith('_flow') else 16
    strip = Image.new('RGBA', (size, 16*size))
    for tick in range(16):
        frame = fluid(name, tick)
        for x in range(0, size, 16):
            for y in range(0, size, 16):
                strip.paste(frame, (x, tick*size+y))
    return strip


def entries():
    yield 'pack.mcmeta', PACK
    yield 'pack.png', png(icon())
    yield 'CREDITS.txt', CREDITS.encode()
    yield 'LICENSE.txt', (HERE.parent / 'LICENSE').read_bytes()
    sprites = set()
    for name in sorted(TEXTURES):
        path = f'assets/minecraft/textures/block/{name}.png'
        image = paint(name)
        if not image.getbbox():
            raise ValueError(f'Blank texture: {name}')
        if image.getextrema()[3][0] == 0:
            sprites.add(name)
        if name in ('water_flow', 'water_still', 'lava_flow', 'lava_still'):
            image = animation(name)
            yield path + '.mcmeta', {'animation': {'frametime': 3 if 'lava' in name else 2}}
        yield path, png(image)

    # These are outside assets/ so a game loading this ZIP retains its own models.
    for block in BLOCKS:
        if block not in INVISIBLE:
            state, models = definitions(block, sprites)
            yield f'studio/blockstates/{block}.json', state
            yield from models.items()


def build():
    data = io.BytesIO()
    with ZipFile(data, 'w') as pack:
        for path, value in entries():
            if isinstance(value, dict):
                value = json.dumps(value, separators=(',', ':')).encode()
            info = ZipInfo(path)
            info.create_system = 3
            info.external_attr = 0o100644 << 16
            pack.writestr(info, value, compress_type=ZIP_DEFLATED, compresslevel=9)
    return data.getvalue()


if __name__ == '__main__':
    archive = build()
    OUTPUT.parent.mkdir(parents=True, exist_ok=True)
    OUTPUT.write_bytes(archive)
    print(f'{len(TEXTURES)} textures, {len(BLOCKS)-len(INVISIBLE)} preview definitions')
    print(f'{len(archive)} bytes, SHA256 {hashlib.sha256(archive).hexdigest()}')
    print(OUTPUT)
