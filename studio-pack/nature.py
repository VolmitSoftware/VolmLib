"""Vegetation, fluids and soil for VolmitAtlas."""
from math import cos, sin

from PIL import Image, ImageDraw
from materials import GRID, blank, chips, field, rgb, rng, shade

SOILS = {
    'dirt': '896347', 'rooted_dirt': '926448', 'coarse_dirt': '785336',
    'dirt_path_top': '987443', 'gravel': '857f7f', 'clay': 'a1a6b3',
    'mud': '403c40', 'packed_mud': '8d6b50', 'sand': 'e1d5ab', 'red_sand': 'c16a26',
    'soul_sand': '574134', 'soul_soil': '503c30', 'moss_block': '5a702f',
    'pale_moss_block': '80826d', 'podzol_top': '643f22', 'mycelium_top': '716471',
    'grass_block_top': '929292', 'snow': 'f6fbfd', 'powder_snow': 'f4f9fd',
    'crimson_nylium': '822027', 'warped_nylium': '238886',
    'nether_wart_block': '790710', 'warped_wart_block': '137974',
    'farmland': '926542', 'farmland_moist': '543929'
}

FLOWERS = {
    'poppy': 'e34134', 'golden_dandelion': 'f4a621', 'dandelion': 'ffd432',
    'oxeye_daisy': 'fffbed', 'azure_bluet': 'fffdf4', 'allium': 'b579d2',
    'cornflower': '527de4', 'blue_orchid': '3bd3e1', 'white_tulip': 'fcf3eb',
    'wither_rose': '46383f', 'orange_tulip': 'ff842c', 'pink_tulip': 'ffaebc',
    'red_tulip': 'ee3935', 'lily_of_the_valley': 'fffaea', 'lilac_top': 'cf7bcc',
    'sunflower_front': 'ffbf14', 'sunflower_top': 'ffc927', 'peony_top': 'ffb5d4',
    'rose_bush_top': 'dc3138', 'torchflower': 'fc842b', 'cactus_flower': 'fc7db9',
    'closed_eyeblossom': '837975', 'open_eyeblossom': 'fc8829',
    'pink_petals': 'ffbfcb', 'wildflowers': 'ffc656', 'spore_blossom': 'ed6ca3'
}
CORAL = {'brain': 'ce5e9c', 'tube': '3851bb', 'bubble': 'a040ac', 'fire': 'cf3a39', 'horn': 'e2bb40'}
SPROUTS = ('grass', 'seagrass', 'tulip', 'roots', 'fern', 'bush', 'sprouts', 'sapling',
           'vines', 'vine', 'propagule', 'kelp', 'fungus', 'azalea', 'crop', 'stage', 'shrub')


def soil(n):
    c = SOILS[n]
    soft = n in ('sand', 'red_sand', 'clay', 'snow', 'powder_snow')
    im = field(n, c, 9 if soft else 20, 2, 2)
    chips(im, n, 24, depth=12 if soft else 21, size=2)
    if 'dirt' in n or n == 'gravel':
        chips(im, n + 'flecks', 22 if n == 'gravel' else 10, '877f79', 29, 2)
    d = ImageDraw.Draw(im)
    if n == 'moss_block':
        chips(im, 'lichen', 35, '8b9539', 20, 2)
    if n == 'podzol_top':
        chips(im, 'pine', 36, '945325', 22, 2)
        chips(im, 'sprigs', 17, '695122', 22, 2)
    if n == 'rooted_dirt':
        d.line([(1, 0), (2, 4), (7, 5), (9, 9), (15, 11)], '#c89060')
        d.line([(7, 5), (6, 10), (1, 14)], '#5e422f')
    if n.startswith('farmland'):
        for y in range(1, 16, 4):
            d.line((0, y, 15, y), shade(c, -23))
    if n == 'soul_sand':
        for x, y in [(2, 4), (9, 1), (7, 11)]:
            d.arc((x-1, y-1, x+4, y+4), 110, 340, '#746150')
            d.point([(x, y+1), (x+2, y+1), (x+1, y+3)], '#2e211f')
    return im


def turf(n):
    kind = n.split('_')[0]
    cap = {'grass': 'grass_block_top', 'podzol': 'podzol_top', 'mycelium': 'mycelium_top',
           'dirt': 'dirt_path_top', 'warped': 'warped_nylium', 'crimson': 'crimson_nylium'}[kind]
    if n.endswith('_snow'):
        cap = 'snow'
    im = blank() if n.endswith('_overlay') else soil('dirt')
    if 'nylium' in n:
        im = field('nether', '6d3331', 20)
    top = soil(cap)
    edge = [3, 4, 4, 5, 3, 3, 2, 4, 3, 4, 6, 4, 4, 3, 2, 3]
    for x, lower in enumerate(edge):
        if not n.endswith('_overlay'):
            im.putpixel((x, lower), shade(im.getpixel((x, lower)), -30))
        for y in range(lower):
            col = top.getpixel((x, y))
            if n == 'grass_block_side':
                col = shade('83a349', col[0]-153)
            im.putpixel((x, y), shade(col, -15 if y == lower-1 else 0))
    return im


def foliage(n):
    base = {'cherry': 'f6bbd6', 'pale_oak': 'aaa99e', 'azalea': '659034',
            'flowering_azalea': '629034', 'orange_poplar': 'cf7226', 'yellow_poplar': 'd5aa32',
            'red_poplar': 'b5462a'}.get(n.removesuffix('_leaves'), '919191')
    im = blank()
    rnd = rng(n)
    # Offset pairs with a shaded underside and a single sunlit pixel.
    for i in range(123 if 'cherry' in n else 70):
        x, y = rnd.randrange(16), rnd.randrange(16)
        c = rnd.choice([-50, -20, 12, 37])
        for u, v, light in [(0, 1, -26), (1, 1, -11), (2, 0, 1), (1, 0, 23), (0, 0, 15)]:
            im.putpixel(((x+u) % 16, (y+v) % 16), shade(base, c + light))
    if 'flowering' in n or 'cherry' in n:
        d = ImageDraw.Draw(im)
        for x, y in [(3, 6), (9, 2), (12, 12), (4, 14)]:
            d.line((x-1, y, x+1, y), '#e47caa')
            d.line((x, y-1, x, y+1), '#ffcadd')
            d.point((x, y), '#b45583')
    return im


def flower(n):
    im = blank()
    d = ImageDraw.Draw(im)
    color = FLOWERS[n]
    centers = [(8, 5, 3)]
    if n in ('wildflowers', 'pink_petals', 'azure_bluet', 'rose_bush_top', 'peony_top', 'lilac_top'):
        centers = [(5, 8, 2), (9, 3, 2), (12, 9, 2)]
    if 'sunflower' in n or n == 'spore_blossom':
        centers = [(8, 7, 6)]
    if n == 'lily_of_the_valley' or n == 'blue_orchid':
        centers = [(6, 4, 1), (10, 6, 1), (5, 9, 1)]
    for x, y, r in centers:
        if n not in ('sunflower_front', 'spore_blossom', 'pink_petals', 'wildflowers'):
            d.line([(8, 15), (8, 10), (x, y)], '#527733', width=2)
            d.line([(7, 14), (7, 10), (x-1, y)], '#88ad49')
            d.polygon([(8, 14), (3, 12), (2, 9), (6, 10)], '#608b32')
            d.line([(2, 9), (5, 10), (7, 12)], '#97ba50')
            d.polygon([(8, 12), (13, 8), (12, 11), (9, 13)], '#799d41')
        if r >= 5:
            # A double ring of pointed petals around the seed head.
            for i in range(12):
                a = i * .523599
                u, v = round(x + 5*cos(a)), round(y + 5*sin(a))
                d.rectangle((u-1, v-1, u+1, v+1), shade(color, -36 if i % 2 else 0))
                d.point((round(x+7*cos(a)), round(y+7*sin(a))), shade(color, 32))
            d.ellipse((x-4, y-4, x+4, y+4), '#e8871a' if 'sunflower' in n else '#e7749c')
            d.ellipse((x-3, y-3, x+3, y+3), '#6c371f' if 'sunflower' in n else '#aa4376')
            for i in (-2, 0, 2):
                d.point((x+i, y-1), '#bd7731')
                d.point((x+i, y+1), '#d4984c')
        elif n == 'poppy':
            d.polygon([(4, 3), (7, 4), (9, 3), (12, 3), (11, 7), (9, 8), (6, 7)], '#b31c21')
            d.rectangle((6, 4, 10, 6), '#e83523')
            d.line((4, 3, 6, 4), '#ff6e43')
            d.line((9, 4, 11, 3), '#ff5333')
            d.line((7, 7, 9, 7), '#57201a')
        elif n in ('allium', 'dandelion', 'cornflower', 'golden_dandelion'):
            d.ellipse((x-3, y-3, x+3, y+3), shade(color, -41))
            d.ellipse((x-3, y-3, x+2, y+1), shade(color, 7))
            for u, v in ((-1, -3), (1, -2), (-2, 0), (0, 1), (2, 0)):
                d.point((x+u, y+v), shade(color, 62))
                d.point((x+u, y+v+1), shade(color, -19))
        elif 'tulip' in n:
            d.rounded_rectangle((x-2, y-2, x+2, y+2), 1, fill=shade(color, -38))
            d.line((x-2, y-3, x-2, y), shade(color, 16))
            d.line((x, y-2, x, y+1), shade(color, -6), 2)
            d.point((x+2, y-3), shade(color, 24))
        else:
            for a, b in [(0, -1), (0, 1), (1, 0), (-1, 0)]:
                u, v, k = x+a*(r-1), y+b*(r-1), max(1, r//3)
                d.rectangle((u-k, v-k, u+k, v+k), shade(color, -(a+b)*24))
            k = r//3
            d.rectangle((x-k, y-k, x+k, y+k), '#8a4922' if r >= 5 else '#f2ad31')
            d.point((x, y), '#582f1f' if r >= 5 else '#ffde66')
    return im


def sprout(n, color=None, height=16):
    im = blank()
    d = ImageDraw.Draw(im)
    rnd = rng(n)
    if color is None:
        color = '679539'
        if n.startswith(('short_grass', 'tall_grass', 'fern', 'large_fern', 'bush', 'sugar_cane', 'vine', 'leaf_litter')):
            color = 'a2a2a2'
        if 'dry' in n or 'dead' in n or 'roots' in n:
            color = 'b18a51'
        if 'warped' in n or 'twisting' in n:
            color = '24aca0'
        if 'weeping' in n or 'crimson' in n or 'nether_wart' in n or 'red_shrub' in n:
            color = 'ac3343'
        if 'seagrass' in n or 'kelp' in n:
            color = '429743'
    if 'stage' in n and n[-1].isdigit():
        stage = int(n[-1])
        height = min(16, 4 + stage * (2 if n.startswith('wheat') else 4))
        if 'wheat' in n and stage > 4:
            color = 'c7a245'
    if 'short' in n:
        height = 12
    for x in range(1, 16, 2):
        end = 16 - rnd.randint(max(1, height//2), height)
        bend = rnd.choice([-2, -1, 1, 2])
        y = (16+end)//2
        d.line([(x, 15), (x, y), (x+bend, end)], shade(color, -31), 2)
        d.line([(x-1, 15), (x-1, y), (x+bend, end)], shade(color, rnd.randint(-10, 26)))
        d.point((x+bend, end), shade(color, 48))
        if 'wheat' in n or 'fern' in n or 'kelp' in n or 'coral' in n:
            for j in range(end+1, y+2, 2):
                d.line((x-2, j, x+1, j+1), shade(color, rnd.randint(-12, 30)))
        if 'berry' in n and n[-1] in '23':
            d.rectangle((x, y, x+1, y+1), '#d63736')
    if 'sapling' in n or 'azalea_plant' in n or n == 'dead_bush':
        im = blank()
        d = ImageDraw.Draw(im)
        d.line([(8, 15), (7, 11), (8, 4)], '#634932', 2)
        for x, y in [(3, 8), (12, 6), (8, 2), (11, 11)]:
            d.line((8, y+4, x, y), '#876044')
            if n != 'dead_bush':
                c = {'cherry': 'eda2b7', 'pale_oak': 'a5a893', 'spruce': '39613e',
                     'acacia': '899339', 'birch': '87a937', 'dark_oak': '446627',
                     'jungle': '408c28', 'poplar': 'cf8b25'}.get(n.removesuffix('_sapling'), color)
                x += rnd.choice((-1, 0, 1))
                d.rounded_rectangle((x-2, y-2, x+2, y+1), 1, fill=shade(c, -21))
                d.line((x-1, y-2, x+1, y-2), shade(c, 33))
                d.point((x, y), shade(c, 14))
    if 'vines' in n or n.startswith(('hanging', 'pale_hanging', 'vine')):
        im = im.transpose(Image.Transpose.FLIP_TOP_BOTTOM)
    return im


def crystal(n):
    im = blank()
    d = ImageDraw.Draw(im)
    c = '9f76d8' if 'amethyst' in n else '90cfea'
    h = 5 if 'small' in n else 8 if 'medium' in n else 11 if 'large' in n else 14
    for x, y in [(4, 19-h), (12, 20-h), (8, 16-h)]:
        d.polygon([(x-2, 15), (x-2, y+3), (x, y), (x+2, y+3), (x+2, 15)], shade(c, -33))
        d.rectangle((x-1, min(14, y+3), x, 14), shade(c, 28))
        d.line((x-1, y+2, x, y), '#f4fcff')
        d.point((x+1, y+3), '#ffffff')
    return im


def fluid(n, tick):
    lava = n.startswith('lava')
    im = blank()
    for y in GRID:
        for x in GRID:
            a, b, t = (math_value * .392699 for math_value in (x, y, tick))
            if 'flow' in n:
                b -= t
            v = sin(a*2 + sin(b+t)) + cos(b*3 - sin(a-t)) + sin(b-a+t)*.6
            color = shade('e8e8e8', int(v*1.6)*8) if not lava else rgb(
                'ffdf54' if v > 1.4 else 'ffad27' if v > .65 else 'f97a12' if v > -.5 else 'db460b')
            im.putpixel((x, y), color + (255 if lava else 168,))
    return im


def nature(n):
    if n in SOILS:
        return soil(n)
    if n.startswith(('grass_block_', 'podzol_', 'mycelium_', 'dirt_path_')) or 'nylium_side' in n:
        return turf(n)
    if n.endswith('_leaves') and 'bamboo' not in n:
        return foliage(n)
    if n in ('azalea_top', 'azalea_side', 'flowering_azalea_top', 'flowering_azalea_side'):
        return foliage(n.rsplit('_', 1)[0] + '_leaves')
    if n in FLOWERS:
        return flower(n)
    if n in ('amethyst_cluster', 'ice_crystal') or n.endswith('_amethyst_bud'):
        return crystal(n)
    if 'coral' in n:
        base = '817973' if 'dead' in n else CORAL[n.split('_')[0]]
        return chips(field(n, base, 24), n, 46, depth=30, size=1) if n.endswith('_block') else sprout(n, base)
    if n.startswith(('pointed_dripstone', 'sulfur_spike', 'icicle_')):
        base = '99785e' if n.startswith('pointed') else 'e0bc41' if 'sulfur' in n else 'b6deff'
        im = field(n, base, 22, 1, 8)
        for y in GRID:
            r = (2+y//3 if 'tip' in n else 5 if 'middle' in n else 7)
            for x in GRID:
                if abs(x-7.5) > r:
                    im.putpixel((x, y), (0, 0, 0, 0))
        return im.transpose(Image.Transpose.FLIP_TOP_BOTTOM) if 'down' in n or 'icicle' in n else im
    if n.endswith(('_mushroom', '_fungus')):
        im = blank()
        d = ImageDraw.Draw(im)
        c = {'red': 'c12b32', 'brown': 'ac815f','warped': '268984','crimson': 'a62533'}[n.split('_')[0]]
        d.rectangle((7, 11, 8, 15), '#dab98d')
        d.polygon([(3, 11), (6, 7), (9, 7), (12, 11)], shade(c, 0))
        d.line((3, 12, 12, 12), shade(c, -38))
        d.point([(6, 9), (9, 10), (8, 8)], '#fff0c4')
        return im
    if n.startswith(('suspicious_sand','suspicious_gravel')):
        return chips(soil(n.split('_')[1]), n, 30 - int(n[-1])*7, depth=21)
    if n == 'lily_pad':
        im = blank()
        ImageDraw.Draw(im).pieslice((0, 0, 15, 15), 14, 347, '#c4c4c4')
        return im
    if n.startswith(('destroy_', 'debug', 'sculk_', 'dried_', 'sniffer_', 'muddy_', 'mangrove_roots')):
        return None
    if n.startswith(('bamboo_large', 'bamboo_small', 'bamboo_single', 'pale_hanging', 'sugar_cane',
                     'leaf_litter', 'sunflower', 'peony', 'lilac', 'pitcher_', 'wildflowers_', 'pink_petals_',
                     'nether_sprouts', 'open_eyeblossom_', 'big_dripleaf', 'small_dripleaf')) or any(k in n for k in SPROUTS):
        return sprout(n)
