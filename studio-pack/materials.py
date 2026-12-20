"""VolmitAtlas. Draw on a sixteen-pixel grid with tileable pigment and directional highlights."""
import math
import random
from functools import lru_cache

from PIL import Image, ImageDraw

GRID = range(16)


def rng(name):
    return random.Random('VolmitAtlas/' + name)


@lru_cache(None)
def rgb(hexcode):
    return tuple(bytes.fromhex(hexcode))


def clip(number):
    return max(0, min(255, round(number)))


def shade(color, amount):
    r, g, b = rgb(color) if isinstance(color, str) else color[:3]
    return (clip(r + amount * 1.1), clip(g + amount), clip(b + amount * .84))


def mix(a, b, f):
    return tuple(clip(x + f * (y - x)) for x, y in zip(a, b))


def blank():
    return Image.new('RGBA', (16, 16))


def field(seed, color, roughness=12, width=3, height=2):
    """Build clusters at two scales. Wrap the coarse field across tile edges."""
    im = blank()
    rnd = rng(seed)
    coarse = [[rnd.gauss(0, .68) for _ in GRID] for _ in GRID]
    for y in GRID:
        for x in GRID:
            u = ((x + int(coarse[y][x])) % 16) // width
            v = ((y + int(coarse[x][y])) % 16) // height
            value = coarse[v][u] + coarse[y][x] * .82
            im.putpixel((x, y), shade(color, roughness * round(value * 1.75) / 1.75))
    return im


def chips(im, seed, count, color=None, depth=18, size=3):
    rnd = rng(seed + ':chips')
    for _ in range(count):
        x, y = rnd.randrange(16), rnd.randrange(16)
        base = color or im.getpixel((x, y))
        tone = rnd.choice([-depth, depth])
        for i in range(rnd.randint(1, size)):
            im.putpixel(((x + i) % 16, y), shade(base, tone))
    return im


WOODS = {
    # Board, bark, heartwood
    'oak': ('a98653', '6f5633', 'b6925c'), 'spruce': ('755331', '3b2917', '80613c'),
    'birch': ('c2af79', 'e1e0d8', 'c7b784'), 'dark_oak': ('432d18', '392819', '604222'),
    'acacia': ('ac5d35', '686158', 'b3623f'), 'jungle': ('a27453', '574825', 'aa7756'),
    'cherry': ('e3b1ab', '38202e', 'ddaaa5'), 'mangrove': ('783633', '554539', '753535'),
    'pale_oak': ('e6dcd6', '625a58', 'e5d8cd'), 'bamboo': ('c3ac50', '7e922e', 'c7b353'),
    'crimson': ('683347', '592137', '823c52'), 'warped': ('2b6964', '385355', '34958d'),
    'poplar': ('b6a175', '766748', 'c6af80')
}
DYES = dict(zip('white orange magenta light_blue yellow lime pink gray light_gray cyan purple blue brown green red black'.split(),
                'e9edf0 f07a18 b940b0 39afd9 f6c52f 72b82b e78baa 40444b 90918b 168b92 7c31a8 383c98 74482b 566f22 a72a27 16161c'.split()))
CLAY = dict(zip(DYES, 'd3b29f a45a35 96576e 726c87 bb8524 697535 a34f4e 3c2b25 876b62 575c5c 764654 4b3b5b 4d3325 4d5329 8f3d2f 271711'.split()))
MINERALS = dict(zip('coal copper diamond emerald gold iron lapis redstone quartz'.split(),
                     '252428 c77c58 43ded8 1ad773 fcd047 d4ae96 284ba8 d62829 e7dace'.split()))
COPPER = ['c27351', 'a37e65', '6b9a74', '50a284']
ROCK = {
    'stone': '7e7e7d', 'andesite': '888986', 'granite': '996957', 'diorite': 'bdbdb9',
    'deepslate': '505055', 'blackstone': '302932', 'basalt': '555459', 'tuff': '6b6d65',
    'dripstone': '876958', 'calcite': 'dfddd8', 'prismarine': '63a599', 'dark_prismarine': '345c4b',
    'quartz': 'ebe5dd', 'sandstone': 'ded1a5', 'red_sandstone': 'bc6221', 'purpur': 'ac7fae',
    'netherrack': '713532', 'nether': '33191f', 'red_nether': '541621', 'soulshale': '594d51',
    'end_stone': 'e0e2a5', 'snow': 'effafe', 'packed_ice': '8eb5f9', 'resin': 'd56423',
    'cinnabar': 'ac4334', 'sulfur': 'd7bb3f', 'mud': '8c6a50', 'bricks': 'a85843'
}


def boards(species):
    base = WOODS[species][0]
    im = field(species, base, 9, 5, 1)
    d = ImageDraw.Draw(im)
    rnd = rng(species)
    for row, seam in enumerate([3, 11, 6, 14]):
        y = row * 4
        d.line((0, y + 3, 15, y + 3), shade(base, -43))
        d.line((seam, y, seam, y + 2), shade(base, -27))
        d.line((seam + 1, y, min(15, seam + 6), y), shade(base, 19))
        for _ in range(4):
            x = rnd.randrange(16)
            sy = y + rnd.choice([0, 1, 2])
            d.line((x, sy, x + rnd.randrange(1, 5), sy), shade(base, rnd.choice([-13, 14, 20])))
        d.point((seam, y + 3), shade(base, -45))
    return im


def timber(species, end, stripped):
    _, bark, core = WOODS[species]
    if end:
        im = field(species, core, 8)
        d = ImageDraw.Draw(im)
        for r in (1, 3, 5):
            d.rounded_rectangle((7-r, 7-r, 8+r, 8+r), radius=r // 2 + 1, outline=shade(core, -26))
            d.line((7, 8+r, 9, 8+r), shade(core, -8))
            d.point((8, 6-r), shade(core, 21))
        d.rectangle((0, 0, 15, 15), outline=shade(core if stripped else bark, -6))
        for x, y in ((1, 1), (14, 1), (1, 14), (14, 14), (7, 8)):
            d.point((x, y), shade(core, -29))
        return im
    base = core if stripped else bark
    im = field(species, base, 8 if stripped else 17, 1, 5)
    if species == 'birch' and not stripped:
        d = ImageDraw.Draw(im)
        for x, y, w in [(1, 2, 4), (12, 1, 2), (8, 5, 3), (0, 9, 2), (5, 13, 5), (14, 8, 1)]:
            d.line((x, y, x+w, y), '#3f393b')
            d.line((x+1, y-1, x+w-1, y-1), '#555054')
        return im
    rnd = rng(species)
    for i in range(12):
        x, y = rnd.randrange(16), rnd.randrange(16)
        sign = (-1, 1)[i % 2]
        for j in range(rnd.randint(3, 11)):
            if j == 3:
                x += sign
            im.putpixel((x % 16, (y+j) % 16), shade(base, sign * (11 if stripped else 22)))
            if sign < 0 and not stripped:
                tone = {'crimson': 'b52d4b', 'warped': '12a59b'}.get(species, base)
                im.putpixel(((x+1) % 16, (y+j) % 16), shade(tone, 11))
    return im


def masonry(name, base, courses=4):
    im = field(name, base, 9)
    d = ImageDraw.Draw(im)
    rnd = rng(name)
    for j in range(courses):
        y, bottom = j * 16 // courses, (j+1) * 16 // courses - 1
        w = 16 if courses == 2 else 8
        mortar = '#a3998d' if name == 'bricks' else shade(base, -37)
        for i in range(-1, 16 // w):
            x = i*w + (j % 2)*w//2
            c = shade(base, rnd.randrange(-10, 13))
            d.line((x, bottom, x+w-1, bottom), mortar)
            d.line((x, y, x, bottom), mortar)
            d.line((x+1, y, x+w-2, y), shade(c, 17))
            d.line((x+1, y+1, x+1, bottom-1), shade(c, 9))
            d.line((x+w-1, y, x+w-1, bottom-1), shade(c, -15))
            d.line((x+3, bottom-1, x+w-2, bottom-1), shade(c, -9))
            d.point((x+2, y+1), c)
    if 'cracked' in name:
        d.line([(8, 0), (7, 4), (5, 5), (7, 7), (6, 10), (10, 13), (9, 15)], shade(base, -49))
    return im


def rubble(name, base, rows=4):
    """Rounded stones, linked across the edges and lit from the upper left."""
    im = field(name, base, 8)
    rnd = rng(name)
    points = [((x*16/rows+rnd.uniform(-1.2, 1.2)+y*2) % 16,
               (y*16/rows+rnd.uniform(-1, 1)) % 16, rnd.uniform(-9, 11))
              for x in range(rows) for y in range(rows)]
    for y in GRID:
        for x in GRID:
            ranks = []
            for u, v, tone in points:
                a, b = (x-u+8) % 16 - 8, (y-v+8) % 16 - 8
                ranks.append((math.hypot(a, b), a+b, tone))
            (distance, slope, color), other = sorted(ranks)[:2]
            gap = other[0] - distance
            light = -38 if gap < .56 else 34 if slope < -1 else -14 if slope > 1 else 10
            im.putpixel((x, y), shade(base, color + light + rnd.randint(-10, 10)))
    return im


def ore(name, mineral):
    base = ('deepslate' if name.startswith('deepslate') else 'netherrack' if name.startswith('nether')
            else 'blackstone' if name.startswith('gilded') else 'stone')
    im = rock(base)
    d = ImageDraw.Draw(im)
    rnd = rng(mineral)
    # Small broken diagonal seams, with a glint on the upper lip.
    for i, (x, y) in enumerate([(2, 2), (10, 1), (6, 5), (12, 8), (2, 10), (8, 12)]):
        x += rnd.choice([0, 1])
        y += rnd.choice([0, 1])
        c = MINERALS[mineral]
        if mineral == 'copper' and i % 2:
            c = '55aa85'
        d.line((x-1, y+1, x+1, y-1), shade(ROCK[base], -28))
        for u, v, f in [(0, 1, -16), (1, 0, 26), (2, 0, 5), (1, 1, 0), (1, 2, -36)]:
            d.point((x+u, y+v), shade(c, f))
        if i % 2:
            d.point((x+2, y+1), shade(c, -16))
        if i in (0, 2, 3):
            d.line((x+1, y-1, x+2, y-1), shade(c, 46))
            d.point((x-1, y+1), shade(c, -28))
    return im


def moss(im, seed):
    rnd = rng(seed)
    for _ in range(15):
        x, y = rnd.randrange(16), rnd.randrange(16)
        for j in range(rnd.randint(2, 6)):
            im.putpixel(((x+rnd.choice((0, 0, 1))) % 16, (y+j) % 16),
                        shade('667443', rnd.choice([-26, -9, 10, 19])))
    return im


def panel(im, c, rim=0):
    d = ImageDraw.Draw(im)
    a, b = rim, 15 - rim
    d.line([(b, a), (b, b), (a, b)], shade(c, -33))
    d.line([(a, b-1), (a, a), (b-1, a)], shade(c, 18))
    d.point((a, a), shade(c, 32))
    return im


def rock(n):
    base = next((ROCK[key] for key in sorted(ROCK, key=len, reverse=True)
                 if key != 'bricks' and key in n), ROCK['bricks'])
    if 'cobble' in n or n in ('deepslate', 'blackstone', 'blackstone_top', 'end_stone', 'deepslate_top'):
        if n == 'cobbled_deepslate':
            base = '4d4c51'
        elif n.endswith('cobblestone'):
            base = '828283'
        if n == 'deepslate':
            im = rubble(n, '57575b', 5)
            im = im.resize((10, 16), Image.Resampling.NEAREST).resize((16, 16), Image.Resampling.NEAREST)
        elif n == 'end_stone':
            im = chips(field(n, base, 12), n, 27, depth=21, size=2)
        else:
            im = rubble(n, base)
    elif 'chiseled' in n:
        im = panel(field(n, base, 7), base)
        d = ImageDraw.Draw(im)
        for i in (2, 5):
            d.line([(7, i), (15-i, 7), (8, 15-i), (i, 8), (7, i)], shade(base, -37), 2)
            d.line([(i, 7), (7, i), (14-i, 7)], shade(base, 18))
    elif 'brick' in n or 'tiles' in n:
        im = masonry(n, base, 4 if n in ('bricks','mud_bricks') or 'nether' in n or 'tiles' in n else 2)
    elif 'pillar' in n or 'basalt' in n:
        im = field(n, base, 11, 1, 6)
        if n.startswith('basalt'):
            im = rubble(n, base) if n.endswith('_top') else field(n, base, 18, 2, 5)
        elif n.endswith('_top'):
            for i in [1, 4]:
                panel(im, base, i)
        else:
            d = ImageDraw.Draw(im)
            for x in [1, 5, 10, 14]:
                d.line((x, 0, x, 15), shade(base, -17))
                d.line((x+1, 0, x+1, 15), shade(base, 11))
    elif 'sandstone' in n:
        im = chips(field(n, base, 7, 5, 2), n, 12, depth=10)
        if n in ('sandstone', 'red_sandstone'):
            im = rubble(n, base, 5)
            im.paste(field(n, base, 6).crop((0, 0, 16, 3)))
        elif n.endswith('sandstone'):
            d = ImageDraw.Draw(im)
            for y in (3, 10):
                d.line((0, y, 15, y), shade(base, -21))
                d.line((0, y-1, 15, y-1), shade(base, 14))
            if n.startswith('cut'):
                panel(im, base)
    elif n.startswith('polished') or n in ('smooth_stone', 'purpur_block','dark_prismarine'):
        im = panel(field(n, base if n != 'smooth_stone' else 'a0a09e', 6), base)
    else:
        variance = {'stone': 10, 'prismarine': 22, 'netherrack': 17, 'andesite': 14, 'granite': 16, 'diorite': 20,
                    'quartz': 4, 'snow': 4, 'tuff': 13, 'calcite': 7}.get(n, 11)
        im = field(n, base, variance, 3, 2)
        chips(im, n, 18, depth=variance, size=3)
        if n in ('granite', 'diorite', 'andesite', 'netherrack'):
            chips(im, n+'speck', 28, base, 34, 1)
    return moss(im, n) if n.startswith('mossy') else im
