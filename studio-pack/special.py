"""Additional material families, light sources and utility blocks."""
from PIL import ImageDraw
from materials import (GRID, ROCK, blank, chips, field, ore, panel,
                       rng, rock, rubble, shade, timber)
from nature import nature, sprout, fluid
from crafted import crafted, copper


def ice(n):
    c = '75a8fc' if 'blue' in n else '90b9fa'
    im = field(n, c, 9)
    for x in GRID:
        for y in GRID:
            bands = (x+y+(1 if y in range(8, 12) else 0)) % 16
            if bands in (3, 4, 7, 13):
                im.putpixel((x, y), shade(c, 29 if bands == 3 else 17))
    if n.startswith(('frosted', 'brittle')):
        im.alpha_composite(crack(2+int(n[-1])*2))
    if n == 'ice' or n.startswith(('frosted', 'brittle')):
        im.putalpha(156)
    return im


def crack(stage):
    im = blank()
    d = ImageDraw.Draw(im)
    rnd = rng('fracture')
    for i in range(1 + stage*2):
        x, y = rnd.randint(2, 13), rnd.randint(2, 13)
        pos = [(x, y)]
        for _ in range(5):
            x += rnd.randint(-3, 3)
            y += rnd.randint(-3, 3)
            pos.append((x, y))
        d.line(pos, (60, 60, 60, 130+stage*12))
    return im


def harvest(n):
    c = '939525' if n.startswith('melon') else 'd57d19'
    im = field(n, c, 12, 2, 6)
    d = ImageDraw.Draw(im)
    for x in range(1, 16, 4):
        d.line((x, 1, x, 14), shade(c, -24))
        d.line((x+1, 3, x+1, 12), shade(c, 18))
    if n.endswith('_top'):
        d.rectangle((6, 6, 9, 9), '#666021')
        d.point((7, 7), '#a5ab3d')
    if n in ('carved_pumpkin','jack_o_lantern'):
        color = '#ffeb7c' if n.startswith('jack') else '#44241a'
        for x in (3, 10):
            d.rectangle((x, 4, x+2, 6), color)
        d.line([(2, 9), (5, 11), (8, 10), (11, 11), (13, 9)], color, 2)
    return im


def special(n):
    rnd = rng(n)
    if n.startswith('destroy_'):
        return crack(int(n[-1]))
    if n in ('water_flow', 'water_still', 'lava_flow', 'lava_still', 'water_overlay'):
        return fluid(n, 0)
    if n in ('ice','packed_ice','blue_ice') or n.startswith(('brittle_ice','frosted_ice')):
        return ice(n)
    if n.endswith('_ore') or n == 'gilded_blackstone':
        return ore(n, 'gold' if n.startswith('gilded') else n.split('_')[-2])
    if n == 'bedrock':
        return chips(field(n, '535253', 37, 2, 2), n, 38, depth=48, size=2)
    if n in ('obsidian', 'crying_obsidian', 'dragon_egg') or n.startswith('respawn_anchor'):
        im = field(n, '181427', 9)
        return chips(im, n, 12, '8932d8' if n.startswith('crying') else '392c53', 13, 2)
    if n == 'nether_portal':
        im = field(n, '6121b3', 31)
        im.putalpha(180)
        return im
    if n.startswith('sculk') or n.startswith('calibrated_sculk'):
        im = chips(field(n, '0c222b', 6), n, 23, '0f6061', 25, 1)
        d = ImageDraw.Draw(im)
        if 'shrieker' in n or 'catalyst' in n:
            d.arc((0, 0, 15, 15), 10, 180, '#ccca9b', 3)
        if 'top' in n or 'active' in n:
            d.rectangle((5, 5, 10, 10), outline='#37bab7')
        if 'vein' in n or 'tendril' in n:
            return sprout(n, '0f6061')
        return im
    if n.startswith('target'):
        im = field(n, 'd7c49c', 9)
        for r in (1, 4, 7):
            ImageDraw.Draw(im).rectangle((7-r, 7-r, 8+r, 8+r), outline='#b53a32', width=2)
        return im
    if n == 'magma':
        im = field(n, 'e86514', 27)
        d = ImageDraw.Draw(im)
        for y in range(0, 16, 5):
            for x in range(-2, 16, 5):
                d.rounded_rectangle((x, y, x+4, y+3), 1, '#542323', '#89351a')
        return im
    if n in ('sponge', 'wet_sponge'):
        return chips(field(n, 'c9c64b' if n == 'sponge' else 'aaa045', 16), n, 35, '89782f', 15, 2)
    if n.startswith(('beacon', 'sea_lantern', 'shroomlight', 'glowstone', 'honey', 'slime_block')) or 'froglight' in n:
        c = next(color for key, color in [('sea', 'd4f5e4'), ('beacon', '70e7dd'), ('shroom', 'ff964a'),
                 ('glow', 'dba960'), ('honey', 'f7a226'), ('slime', '72bf55'),
                 ('pearlescent', 'eed5eb'), ('ochre', 'f6dfaa'), ('verdant', 'c5eac4')] if n.startswith(key))
        im = field(n, c, 4) if n == 'sea_lantern' else rubble(n, c, 5)
        if n in ('slime_block', 'honey_block_top', 'honey_block_bottom', 'honey_block_side'):
            panel(im, c)
            im.putalpha(158)
        if n in ('sea_lantern', 'beacon'):
            for i in (0, 1):
                panel(im, '71afa7', i)
        return im
    if n in ('amethyst_block','budding_amethyst'):
        im = rubble(n, '966cce', 4)
        d = ImageDraw.Draw(im)
        for x, y in [(3, 5), (11, 10)]:
            d.line((x-1, y, x+1, y), '#e8c0ff')
            d.line((x, y-2, x, y+1), '#fff6ff')
        if n.startswith('budding'):
            d.line([(4, 5), (8, 8), (11, 4), (8, 8), (10, 11), (8, 8), (4, 11)], '#45296e', 2)
        return im
    if n.endswith('_stem') and ('pumpkin' in n or 'melon' in n):
        return sprout(n, 'cccccc')
    if n.startswith(('melon_', 'pumpkin_', 'carved_pumpkin', 'jack_o')):
        return harvest(n)
    if n.startswith('cactus_'):
        im = field(n, '537e28', 12, 2, 6)
        for x in (2, 6, 10, 14):
            ImageDraw.Draw(im).line((x, 0, x, 15), '#365a22')
        return chips(im, n, 9, 'cacf80', 16, 1)
    if n.startswith('creaking'):
        return chips(timber('pale_oak', 'top' in n, False), n, 25, 'ec8930', 26, 2)
    if n.startswith(('mangrove_roots','muddy_')):
        im = field(n, '493d36', 10) if 'muddy' in n else blank()
        d = ImageDraw.Draw(im)
        for _ in range(13):
            x = rnd.randint(0, 15)
            d.line([(x, 0), (x+rnd.randint(-5, 5), 8), (x, 16)], shade('644c3b', rnd.randint(-24, 24)), 2)
        return im
    if n.startswith(('soul_fire', 'fire_0', 'fire_1', 'soul_campfire_fire', 'campfire_fire')):
        im = blank()
        for x in GRID:
            h = rnd.randrange(6, 17)
            for j in range(h):
                c = ('46e8df' if 'soul' in n else 'ff851b') if j > h//2 else 'ffe16b'
                im.putpixel((x, 15-j), shade(c, rnd.randrange(-25, 16)))
        return im
    if n in ('cobweb', 'glow_lichen', 'frogspawn', 'resin_clump', 'tripwire', 'tripwire_hook'):
        im = blank()
        d = ImageDraw.Draw(im)
        if 'tripwire' in n:
            d.line((7, 0, 7, 15), '#88847e')
        else:
            for _ in range(14):
                x, y = rnd.randrange(16), rnd.randrange(16)
                if n == 'cobweb':
                    d.line((x, y, 7, 7), '#dedbdc')
                    d.line((x, y, x+3, y-4), '#e5eaeb')
                else:
                    c = {'glow_lichen':'789b8d', 'frogspawn':'50453d', 'resin_clump':'e66918'}[n]
                    d.rectangle((x, y, x+1, y+1), shade(c, rnd.randint(-18, 21)))
        return im
    if n.startswith(('trial_', 'spawner', 'vault', 'scaffolding')):
        c = 'c79551' if 'scaffolding' in n else '36434e'
        im = blank() if n == 'spawner' or 'scaffolding_side' in n else field(n, c, 14)
        d = ImageDraw.Draw(im)
        for x in range(0, 16, 5):
            d.line((x, 0, x, 15), shade(c, -14), 2)
            d.line((0, x, 15, x), shade(c, 20))
        if n.startswith(('trial', 'vault')):
            d.rectangle((4, 4, 11, 11), '#212633', '#ac775a')
            d.rectangle((6, 6, 9, 9), '#43d9da' if 'ominous' in n else '#ff8834' if 'active' in n or '_on' in n else '#925343')
        return im
    if n == 'tnt_side' or n in ('tnt_top','tnt_bottom'):
        im = field(n, 'c12e1d', 13, 2, 6)
        d = ImageDraw.Draw(im)
        if n.endswith('side'):
            d.rectangle((0, 5, 15, 11), '#efe3c6')
            for x in (1, 11):
                d.line((x, 6, x+3, 6), '#442826')
                d.line((x+1, 6, x+1, 10), '#442826')
            d.line([(6, 10), (6, 6), (9, 9), (9, 6)], '#442826')
            d.point((9, 10), '#442826')
        else:
            for x in (3, 11):
                for y in (3, 11):
                    d.ellipse((x-3, y-3, x+3, y+3), outline='#85251a')
        return im
    if n.startswith('lightning') or '_lightning_rod' in n:
        return field(n, copper(n), 12)
    if n.startswith(('repeater', 'comparator')):
        im = field(n, 'bcb4ad', 7)
        ImageDraw.Draw(im).line((7, 2, 7, 13), '#f53419' if n.endswith('on') else '#752822', 2)
        return im
    if n.startswith(('hay_', 'straw_')):
        im = field(n, 'c7a135', 20, 1, 4)
        if n.endswith('side'):
            for y in (3, 12):
                ImageDraw.Draw(im).line((0, y, 15, y), '#ac4c24')
        return im
    if 'mushroom_block' in n or n == 'mushroom_stem':
        c = 'c12b31' if n.startswith('red') else '986f55' if n.startswith('brown') else 'd2bfa9'
        return chips(field(n, c, 7), n, 10, 'ffe4c6' if n.startswith('red') else c, 13)
    if 'command_block' in n or n.startswith(('jigsaw', 'structure_', 'test_', 'debug')):
        c = '739e81' if 'chain_' in n else '886cab' if 'repeat' in n else 'af754b' if 'command' in n else '75566c'
        im = panel(field(n, c, 9), c)
        panel(im, c, 3)
        ImageDraw.Draw(im).rectangle((6, 6, 9, 9), '#dddddb')
        return im
    if n.startswith(('dried_ghast','sniffer_egg', 'turtle_egg')):
        c = 'd1cfd0' if 'ghast' in n else '943839' if 'sniffer' in n else 'e7dec6'
        im = chips(field(n, c, 13), n, 32, '59a191' if 'egg' in n else c, 17)
        if 'cracked' in n and 'not' not in n:
            im.alpha_composite(crack(3))
        return im
    if n.startswith('chorus_'):
        return field(n, '714665', 14)
    if n == 'reinforced_deepslate_side':
        return panel(rock('deepslate'), 'aaa68f')
    return None


# Utility blocks use their material as a flat texture where the game supplies geometry.
SURFACES = {
    'anvil': '49474b', 'ancient_debris': '68463b', 'bamboo_stalk': '69901c', 'bed_': '805c37',
    'bell_': 'edbe39', 'bone_block': 'e4e0cb', 'brewing_': '696264', 'cake_': 'e6d3c1',
    'cauldron': '414147', 'conduit': '9e7950', 'daylight': 'b99c72', 'enchanting': '542439',
    'end_portal': '537564', 'end_rod': 'efe8dc', 'flower_pot': '9d5140',
    'heavy_core': '837e81', 'hopper': '46464b', 'item_frame': '99562f', 'lever': '915e39',
    'pale_moss': '7f8170', 'sea_pickle': '768431', 'shelf_mushroom': '965d3d',
    'shulker_box': '89528c', 'spore_blossom': '70933d', 'terracotta': '995c43',
    'campfire': '785330', 'grindstone': '848385', 'dried_kelp': '394127', 'lodestone': '878389'
}


def paint(n):
    im = special(n) or nature(n) or crafted(n)
    if im is not None:
        return im
    for family, base in SURFACES.items():
        if family in n:
            return field(n, base, 9)
    if any(k in n for k in ROCK):
        return rock(n)
    raise ValueError(f'Unassigned material: {n}')
