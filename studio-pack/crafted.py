"""Crafted surfaces and utility blocks."""
from PIL import Image, ImageDraw
from materials import (CLAY, COPPER, DYES, GRID, MINERALS, WOODS, blank, boards, chips, field,
                       mix, panel, rgb, rubble, shade, timber)


def fabric(n, color, dye):
    if n.endswith('_concrete'):
        return field(n, mix(rgb(color), (19, 13, 26), .12), 2)
    if n.endswith('_powder'):
        return chips(field(n, color, 12), n, 40, depth=14)
    if 'glazed' in n:
        im = field(n, CLAY[dye], 6)
        for x in GRID:
            for y in GRID:
                distance = min(x+y, 30-x-y, x+15-y, 15-x+y)
                if distance in (2, 4, 5, 11, 13):
                    im.putpixel((x, y), shade(color, 24 if distance in (4, 13) else -13))
                if distance in (8, 14):
                    im.putpixel((x, y), mix(rgb(color), (241, 206, 131), .7))
        return im
    if n.endswith('terracotta'):
        return field(n, CLAY[dye], 4)
    if n.endswith('shulker_box'):
        im = panel(field(n, color, 9), color)
        d = ImageDraw.Draw(im)
        d.line([(1, 9), (5, 9), (5, 11), (10, 11), (10, 9), (14, 9)], shade(color, -43))
        return im
    im = field(n, color, 6, 2, 2)
    d = ImageDraw.Draw(im)
    for y in range(0, 16, 2):
        for x in range(y % 4, 16, 4):
            d.point((x, y), shade(color, 13))
            d.line((x+1, y+1, x+2, y+1), shade(color, -8))
    if '_bed_' in n:
        if n.endswith('_up') and 'head' in n:
            d.rounded_rectangle((1, 1, 14, 6), 2, '#f6f3e9', '#dacfd0')
        elif not n.endswith('_up'):
            d.rectangle((0, 10, 15, 15), '#936c3f')
    return im


def glass(n, color):
    c = color or ('3b304a' if n == 'tinted_glass' else 'bee7ed')
    im = Image.new('RGBA', (16, 16), rgb(c) + (96 if color or 'tinted' in n else 0,))
    d = ImageDraw.Draw(im)
    d.rectangle((0, 0, 15, 15), outline=shade(c, -8) + (210,))
    for x, y, length in [(2, 7, 5), (3, 9, 2), (10, 13, 3), (11, 9, 1)]:
        d.line((x, y, x+length, y-length), shade(c, 56) + (150,))
    if 'pane' in n:
        d.line((7, 0, 7, 15), shade(c, 10), 2)
    return im


def copper(n):
    return next((COPPER[i] for i, k in enumerate(['exposed', 'weathered', 'oxidized'], 1)
                 if n.startswith(k)), COPPER[0])


def joinery(n, base):
    im = panel(field(n, base, 9, 2, 6), base)
    d = ImageDraw.Draw(im)
    if n.endswith('trapdoor'):
        for x in [3, 9]:
            for y in [3, 9]:
                d.rectangle((x, y, x+3, y+3), (0, 0, 0, 0))
                d.line((x, y+4, x+3, y+4), shade(base, 27))
    elif '_door_' in n:
        panel(im, base, 2)
        panel(im, base, 4)
        if n.endswith('_top'):
            for x in [4, 9]:
                d.rectangle((x, 4, x+2, 10), (0, 0, 0, 0))
        else:
            d.rectangle((12, 1, 13, 3), '#453429')
            d.line((12, 1, 13, 1), '#efbd5d')
    elif 'shelf' in n:
        d.rectangle((1, 2, 14, 13), shade(base, -44))
        for y in (6, 12):
            d.line((1, y, 14, y), shade(base, 22))
    return im


def metal(n):
    color = copper(n) if 'copper' in n else {
        'iron': 'd9d8d4', 'gold': 'f3c937', 'emerald': '30cb77', 'netherite': '423d42',
        'lapis': '254e96', 'diamond': '5de6dd', 'redstone': 'bb2110', 'coal': '161518'
    }.get(n.split('_')[0], '909390')
    if n.startswith('raw'):
        return rubble(n, MINERALS[n.split('_')[1]], 5)
    im = field(n, color, 5)
    for x in GRID:
        for y in GRID:
            if (x+y) in (6, 7, 11, 12, 13, 20):
                im.putpixel((x, y), shade(color, 21))
    panel(im, color)
    d = ImageDraw.Draw(im)
    if 'cut_' in n:
        for p in (7, 8):
            for line in [(p, 0, p, 15), (0, p, 15, p)]:
                d.line(line, shade(color, -34 if p == 7 else 18))
    if 'grate' in n or 'bars' in n or 'chain' in n:
        im = blank()
        d = ImageDraw.Draw(im)
        for x in range(1, 16, 4):
            d.line((x, 0, x, 15), shade(color, -18))
            d.line((x+1, 0, x+1, 15), shade(color, 16))
            if 'grate' in n or x in (1, 13):
                d.line((0, x, 15, x), shade(color, -4))
        if 'chain' in n:
            im = blank()
            d = ImageDraw.Draw(im)
            for y in [0, 8]:
                d.rounded_rectangle((6, y, 9, y+6), 1, outline=shade(color, -20))
                d.line((7, y+4, 7, y+9), shade(color, 15), 2)
    if 'bulb' in n or 'chiseled' in n or 'emerald' in n:
        d.polygon([(7, 1), (14, 7), (8, 14), (1, 8)], '#ffe994' if 'lit' in n else shade(color, -12), shade(color, -51), 2)
        d.line([(4, 8), (7, 4), (10, 7)], shade(color, 51))
    return im


def lamp(n, base):
    im = blank()
    d = ImageDraw.Draw(im)
    c = '77ede6' if 'soul' in n else 'fe5844' if 'redstone' in n else 'ffc054'
    if 'copper' in n:
        c = '71eab1'
    if 'lantern' in n:
        d.rounded_rectangle((4, 6, 11, 15), 1, shade(copper(n), -12) if 'copper' in n else '#473f4b')
        d.rectangle((5, 7, 10, 12), shade(c, 6))
        d.rectangle((6, 8, 8, 11), '#fff9c8')
        d.rectangle((5, 4, 10, 5), '#63566a')
        d.rectangle((6, 1, 9, 4), outline='#4c4557')
    elif 'torch' in n:
        d.rectangle((7, 6, 8, 15), '#804822')
        d.line((7, 8, 7, 15), '#cf9861')
        d.rectangle((6, 5, 9, 7), shade(c, -60))
        d.rectangle((7, 4, 8, 6), '#6b4238' if n.endswith('off') else shade(c, 50))
    elif 'candle' in n:
        d.rectangle((6, 5, 9, 15), shade(base, -18))
        d.rectangle((7, 5, 8, 15), shade(base, 19))
        d.line((7, 3, 7, 4), '#493021')
        if n.endswith('lit'):
            d.rectangle((7, 1, 8, 3), '#ffcc64')
    else:
        im = panel(field(n, c if n.endswith('on') else '60331e', 16), '724233')
        d = ImageDraw.Draw(im)
        for x in (2, 9):
            for y in (2, 9):
                d.rectangle((x, y, x+4, y+4), outline='#472521')
    return im


def crafted(n):
    dye = next((k for k in DYES if n.startswith(k+'_')), None)
    species = next((s for s in WOODS if n.removeprefix('stripped_').startswith(s+'_')), None)
    if 'glass' in n:
        return glass(n, DYES.get(dye))
    if 'lantern' in n or 'torch' in n or 'candle' in n or 'redstone_lamp' in n:
        return lamp(n, DYES.get(dye, 'f4edc1'))
    if dye and any(k in n for k in ('_bed_', 'wool', 'concrete', 'terracotta', 'shulker')):
        return fabric(n, DYES[dye], dye)
    if '_door_' in n or n.endswith(('trapdoor', '_shelf')):
        c = WOODS[species][0] if species else copper(n) if 'copper' in n else 'babbbc'
        return joinery(n, c)
    if species:
        if n.endswith(('_planks', '_sign')) or 'fence' in n:
            return boards(species)
        if '_log' in n or '_stem' in n or 'bamboo_block' in n:
            return timber(species, n.endswith('_top'), n.startswith('stripped_'))
        if n == 'bamboo_mosaic':
            im = boards('bamboo')
            rot = im.transpose(Image.Transpose.ROTATE_90)
            for x in (0, 8):
                im.paste(rot.crop((x, x, x+8, x+8)), (x, x))
            return im
    if n.startswith(('bookshelf', 'chiseled_bookshelf')):
        im = boards('oak')
        d = ImageDraw.Draw(im)
        if n.endswith(('_side', '_top')):
            return im
        for y in (1, 9):
            d.rectangle((0, y, 15, y+5), '#382419')
            if not n.endswith('empty'):
                for j, c in enumerate('944335 779064 c28a3b 4d6879 813445 6f9461 9c6840'.split()):
                    x = j*2 + (j >= 3)
                    d.rectangle((x, y+(j%2), x+1, y+5), shade(c, 5))
                    d.point((x, y+2), '#deb875')
        return im
    if ('copper' in n and 'ore' not in n and 'raw' not in n) or n in ('chain','iron_bars','iron_chain','netherite_block') or (n.removesuffix('_block') in MINERALS and n != 'quartz_block'):
        return metal(n)
    if n.startswith('raw_'):
        return metal(n)
    if 'rail' in n or n == 'ladder':
        im = blank()
        d = ImageDraw.Draw(im)
        beam = '#805536'
        for y in (1, 5, 9, 13):
            d.rectangle((1, y, 14, y+1), beam)
            d.line((2, y, 13, y), '#ae8853')
        for x in (2, 12):
            d.rectangle((x, 0, x+1, 15), beam if n == 'ladder' else '#848386')
            d.line((x, 0, x, 15), '#d8aa3c' if 'powered' in n else '#bc9653' if n == 'ladder' else '#d4d7d7')
        if 'detector' in n:
            d.rectangle((5, 4, 10, 11), '#95887b', '#682c25')
        elif 'activator' in n:
            for y in (3, 11):
                d.rectangle((4, y, 11, y+1), '#ba3331')
        elif n == 'rail_corner':
            im = blank()
            d = ImageDraw.Draw(im)
            for r in (4, 13):
                d.arc((16-r, 16-r, 16+r, 16+r), 180, 270, '#babec3', 2)
            for r in (3, 8, 12):
                d.line((3, r, r, 3), '#8f5f35', 2)
        if n.endswith('_on'):
            d.line((7, 0, 7, 15), '#f22a24', 2)
        return im
    if n.startswith('redstone_dust'):
        im = blank()
        d = ImageDraw.Draw(im)
        if 'dot' in n:
            d.rectangle((5, 5, 10, 10), '#bfbbbb')
        else:
            d.line((7, 0, 7, 15), '#c5c0be', 3)
        return im
    if n.startswith(('crafting', 'cartography', 'loom', 'fletching', 'smithing', 'jukebox', 'note_block',
                     'composter', 'barrel', 'beehive', 'bee_nest', 'lectern', 'campfire_log', 'piston', 'chest')):
        return workshop(n)
    if n.startswith(('furnace', 'blast_furnace', 'smoker', 'dispenser', 'dropper', 'observer', 'crafter', 'stonecutter')):
        im = panel(field(n, '676769', 13), '646262')
        d = ImageDraw.Draw(im)
        if 'front' in n or 'north' in n:
            d.rectangle((3, 3, 12, 4), '#323035')
            d.rounded_rectangle((2, 7, 13, 14), 2, '#28272b', '#8a8b8c')
            if n.endswith('on'):
                d.polygon([(3, 13), (4, 9), (6, 12), (9, 8), (10, 12), (12, 10), (12, 13)], '#ed7023')
                d.line((5, 13, 10, 13), '#ffde44')
        return im

def workshop(n):
    """Hardware, grain and tool silhouettes for wooden work surfaces."""
    if n.startswith('campfire_log'):
        im = timber('oak', False, False)
        return chips(im, n, 42, 'fa8525', 27, 2) if n.endswith('lit') else im
    if n in ('composter_compost', 'composter_ready'):
        return chips(field(n, '634327', 18), n, 22, 'ded5bf' if n.endswith('ready') else '8d7836')
    if n == 'barrel_top_open':
        return panel(field(n, '372517', 7), '795532')
    wood = 'spruce' if n.startswith(('barrel', 'composter', 'cartography')) else 'oak'
    if n.startswith(('fletching', 'loom', 'bee')):
        wood = 'birch'
    im = boards(wood)
    if n.startswith(('barrel', 'composter', 'crafting', 'lectern')):
        im = im.transpose(Image.Transpose.ROTATE_90)
    if n.startswith('bee_nest'):
        im = field(n, 'dbac53', 8, 5, 1)
    if n.startswith('smithing'):
        im = field(n, '4d3c3b' if n.endswith('top') else '542624', 10)
    panel(im, '865637')
    d = ImageDraw.Draw(im)
    if n == 'crafting_table_top':
        d.rectangle((1, 1, 14, 14), '#ad7047')
        for j in (1, 5, 10, 14):
            d.line((1, j, 14, j), '#553322')
            d.line((j, 1, j, 14), '#553322')
    elif n.startswith('crafting'):
        d.rectangle((0, 0, 15, 3), '#6f3e22')
        d.rectangle((2, 6, 13, 7), '#583420')
        for x in (4, 10):
            d.rectangle((x, 5, x+1, 12), '#a16436')
            d.line((x, 5, x, 10), '#df9a50')
            d.rectangle((x-1, 4, x+2, 5), '#484141')
            d.line((x-1, 4, x+2, 4), '#cac3a7')
        if n.endswith('front'):
            d.rectangle((8, 9, 13, 14), '#804929', '#593523')
    elif n.startswith(('note', 'jukebox')):
        im = panel(field(n, '764328', 14), '532c24')
        d = ImageDraw.Draw(im)
        for x in range(2, 15, 3):
            for y in range(2, 15, 3):
                d.point((x, y), '#281923')
        if n.endswith('top'):
            d.rectangle((3, 7, 12, 8), '#241518')
    elif n.startswith('barrel'):
        if n.endswith('side'):
            for y in (2, 12):
                d.rectangle((0, y, 15, y+1), '#4e4240')
                d.line((0, y, 15, y), '#756d66')
        else:
            panel(im, '5a4434', 1)
            if n.endswith('top'):
                d.rectangle((6, 5, 9, 9), '#443625', '#9e8f7e')
    elif n.startswith('bee'):
        for y in (3, 7, 11):
            d.line((1, y, 14, y), '#a36a28')
            d.line((1, y+1, 14, y+1), '#ffda7c')
        if 'front' in n:
            d.rectangle((4, 6, 11, 8), '#462c14')
        if 'honey' in n:
            for x in (5, 8, 9, 11):
                d.line((x, 9, x, 11+x%4), '#ff9100')
                d.point((x, 9), '#ffed83')
    elif n.startswith('cartography'):
        if n.endswith('top'):
            d.rectangle((3, 2, 13, 12), '#e7d5a7', '#c49d69')
            d.polygon([(6, 5), (10, 3), (11, 8), (7, 10)], '#729276')
            d.line((4, 4, 12, 9), '#7ba4bd')
        else:
            d.rectangle((2, 4, 13, 12), '#462a21')
            for y in range(5, 12, 3):
                d.line((4, y, 9+int(n[-1]), y), '#dbbd8c', 2)
    elif n.startswith('fletching'):
        d.ellipse((2, 2, 13, 13), fill='#e8e0be', outline='#ae4326')
        d.ellipse((5, 5, 10, 10), fill='#bb4a26')
        if n.endswith('top'):
            d.line((2, 13, 12, 3), '#52341a')
    elif n.startswith('loom'):
        d.rectangle((2, 2, 13, 13), '#5e4025')
        for x in range(3, 14, 2):
            d.line((x, 2, x, 13), '#ecdabe')
        d.rectangle((1, 10, 14, 12), '#9f7447')
    elif n.startswith('smithing'):
        for y in (1, 13):
            d.rectangle((1, y, 14, y+1), '#2a2626')
            d.point([(2, y), (13, y)], '#a29589')
        if n.endswith('front'):
            d.rectangle((3, 6, 12, 9), '#181519')
            d.line((4, 9, 11, 9), '#eb7229')
    elif n.startswith('piston'):
        if 'top' in n:
            if 'sticky' in n:
                im = chips(field(n, '8cac51', 13), n, 20, 'bcda7a')
            for x in (0, 13):
                for y in (0, 13):
                    d = ImageDraw.Draw(im)
                    d.rectangle((x, y, x+2, y+2), '#b5b2ac')
        else:
            d.rectangle((0, 4, 15, 15), '#64605c', '#474545')
            d.rectangle((6, 4, 9, 15), '#a17a46')
    elif n.startswith('composter'):
        if n.endswith('top'):
            d.rectangle((2, 2, 13, 13), '#3a2312')
        else:
            for y in (2, 12):
                d.rectangle((0, y, 15, y+1), '#794527')
    elif n.startswith('lectern'):
        d.rectangle((2, 2, 13, 13), '#7f4827', '#deb34e')
        d.rectangle((4, 4, 11, 11), '#ad3026')
    return im
