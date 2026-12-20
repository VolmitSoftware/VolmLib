"""Original preview geometry. Only Studio reads these simplified definitions."""
from pathlib import Path

HERE = Path(__file__).parent
TEXTURES = frozenset((HERE / 'textures.txt').read_text().split())
BLOCKS = (HERE / 'blocks.txt').read_text().split()
INVISIBLE = {'air', 'cave_air', 'void_air', 'barrier', 'light', 'structure_void', 'moving_piston'}
DIRECTIONS = ('north', 'east', 'south', 'west')
ALIASES = {
    'water': 'water_still', 'bubble_column': 'water_still', 'lava': 'lava_still',
    'snow_block': 'snow', 'magma_block': 'magma', 'bamboo': 'bamboo_stalk',
    'bamboo_sapling': 'bamboo_stage0', 'moss_carpet': 'moss_block',
    'smooth_sandstone': 'sandstone_top', 'smooth_red_sandstone': 'red_sandstone_top',
    'smooth_quartz': 'quartz_block_bottom', 'quartz': 'quartz_block', 'purpur': 'purpur_block',
    'light_weighted': 'gold_block', 'heavy_weighted': 'iron_block', 'wall_torch': 'torch',
    'redstone_wire': 'redstone_dust_line0', 'end_gateway': 'nether_portal',
    'end_portal': 'nether_portal', 'fire': 'fire_0', 'soul_fire': 'soul_fire_0',
    'decorated_pot': 'terracotta', 'flower_pot': 'flower_pot', 'frosted_ice': 'frosted_ice_0',
    'brittle_ice': 'brittle_ice_0', 'piston_head': 'piston', 'sticky_piston': 'piston',
    'calibrated_sculk_sensor': 'sculk_sensor', 'trial_spawner': 'trial_spawner_side_inactive',
    'respawn_anchor': 'respawn_anchor_side0', 'vault': 'vault_side_off',
    'test_block': 'test_block_start', 'dried_kelp_block': 'dried_kelp',
    'campfire': 'campfire_fire', 'soul_campfire': 'soul_campfire_fire',
    'pointed_dripstone': 'pointed_dripstone_up_tip', 'icicle': 'icicle_tip',
    'sulfur_spike': 'sulfur_spike_up_tip', 'shelf_mushroom': 'shelf_mushroom_stage1',
    'pitcher_plant': 'pitcher_crop_bottom_stage_4', 'pitcher_crop': 'pitcher_crop_bottom_stage_3',
    'straw_bed': 'straw_bed_particle', 'sniffer_egg': 'sniffer_egg_not_cracked',
    'dried_ghast': 'dried_ghast_hydration_0', 'hopper': 'hopper_outside',
    'chest': 'barrel', 'trapped_chest': 'barrel', 'ender_chest': 'obsidian',
    'damaged_anvil': 'anvil', 'chipped_anvil': 'anvil', 'azalea': 'azalea_plant',
    'flowering_azalea': 'flowering_azalea_side',
    'petrified_oak': 'oak_planks', 'azalea_bush': 'potted_azalea_bush_plant',
    'flowering_azalea_bush': 'potted_flowering_azalea_bush_plant',
    'suspicious_gravel': 'suspicious_gravel_0', 'suspicious_sand': 'suspicious_sand_0', 'chiseled_bookshelf': 'chiseled_bookshelf_occupied',
    'creeper_head': 'lime_wool', 'zombie_head': 'green_wool', 'dragon_head': 'black_wool',
    'piglin_head': 'pink_terracotta', 'player_head': 'brown_wool', 'skeleton_skull': 'bone_block',
    'wither_skeleton_skull': 'blackstone'
}


def material(n):
    name = n.removeprefix('waxed_').removeprefix('infested_').removeprefix('potted_')
    name = name.replace('_wall_', '_')
    for suffix in ('_stairs', '_slab', '_wall', '_fence_gate', '_fence', '_button', '_pressure_plate', '_pane'):
        if name.endswith(suffix):
            name = name.removesuffix(suffix)
            break
    if name.endswith(('_banner', '_carpet')) and 'moss' not in name:
        name = name.rsplit('_', 1)[0] + '_wool'
    if name.endswith('_cake'):
        name = 'cake'
    if name.endswith('_cauldron'):
        name = 'cauldron'
    if name.endswith(('_chest', '_golem_statue')) and 'copper' in name:
        name = name.replace('_chest', '').replace('_golem_statue', '')
        if name == 'copper':
            name = 'copper_block'
    name = name.replace('_wood', '_log').replace('_hyphae', '_stem')
    name = 'bamboo_planks' if name == 'bamboo' and n != 'bamboo' else ALIASES.get(name, name)
    for suffix in ('', '_side', '_planks', 's', '_block', '_north', '_front', '_bottom', '_top',
                   '_foot_up', '_stage0'):
        if name + suffix in TEXTURES:
            return name, name + suffix
    raise ValueError(n)


def surfaces(block):
    key, side = material(block)
    top = key + '_top' if key + '_top' in TEXTURES else side
    bottom = key + '_bottom' if key + '_bottom' in TEXTURES else top
    if block in ('grass_block', 'podzol', 'mycelium', 'dirt_path', 'farmland'):
        bottom = 'dirt'
    if block.endswith(('_wood', '_hyphae')):
        top = bottom = side
    if block.endswith('_nylium'):
        top, side, bottom = key, key + '_side', 'netherrack'
    if block == 'sticky_piston':
        top = 'piston_top_sticky'
    if block == 'cartography_table':
        side = 'cartography_table_side1'
    if block in ('dropper', 'dispenser'):
        top, side, bottom = 'furnace_top', 'furnace_side', 'furnace_top'
    if block == 'beehive':
        top = bottom = 'beehive_end'
    if block == 'chiseled_bookshelf':
        top = bottom = 'chiseled_bookshelf_top'
    if block in ('chipped_anvil', 'damaged_anvil'):
        top = block + '_top'
    if block in ('bookshelf', 'crafting_table'):
        bottom = 'oak_planks'
        if block == 'bookshelf':
            top = bottom
    if block in ('carved_pumpkin', 'jack_o_lantern'):
        return dict(side='pumpkin_side', up='pumpkin_top', down='pumpkin_top', north=key)
    result = dict(side=side, up=top, down=bottom)
    if key + '_front' in TEXTURES:
        result['north'] = key + '_front'
    return result


def box(surface, start=(0, 0, 0), end=(16, 16, 16), sides=(*DIRECTIONS, 'up', 'down')):
    faces = {}
    for side in sides:
        tex = surface if isinstance(surface, str) else surface.get(side, surface['side'])
        assert tex in TEXTURES, tex
        face = {'texture': 'minecraft:block/' + tex}
        if start == (0, 0, 0) and end == (16, 16, 16):
            face['cullface'] = side
        if tex.endswith('_leaves') or tex in ('grass_block_top', 'grass_block_side_overlay', 'fern',
                'short_grass', 'sugar_cane', 'vine', 'lily_pad', 'leaf_litter', 'bush',
                'pumpkin_stem', 'melon_stem', 'attached_pumpkin_stem', 'attached_melon_stem') or tex.startswith(
                ('tall_grass_', 'large_fern_')):
            face['tintindex'] = 0
        faces[side] = face
    return {'from': start, 'to': end, 'faces': faces}


def cross(tex):
    result = []
    for angle in (-45, 45):
        plane = box(tex, (0, 0, 8), (16, 16, 8), ('north', 'south'))
        plane['rotation'] = {'axis': 'y', 'angle': angle, 'origin': [8, 8, 8]}
        plane['shade'] = False
        result.append(plane)
    return result


def turned(model, prefix=''):
    return {prefix + 'facing=' + direction: dict(model, y=i*90) for i, direction in enumerate(DIRECTIONS)}


def definitions(n, sprites):
    """Return one state and its models. Always supply a default for incomplete block keys."""
    surface = surfaces(n)
    tex = surface['side']
    models = {}

    def model(key, *elements):
        name = 'block/volmitatlas/' + n + key
        models['studio/models/' + name + '.json'] = {'elements': elements}
        return {'model': 'minecraft:' + name}

    def variants(default, others=None, rotate=False):
        choices = dict(others or {})
        if rotate:
            choices.update(turned(default))
        choices[''] = default
        return {'variants': choices}, models

    if n.endswith('_slab'):
        return variants(model('', box(surface, end=(16, 8, 16))), {
            'type=top': model('_high', box(surface, (0, 8, 0))),
            'type=double': model('_double', box(surface))})
    if n.endswith('_stairs'):
        low = model('', box(surface, end=(16, 8, 16)), box(surface, (0, 8, 0), (16, 16, 8)))
        high = model('_high', box(surface, (0, 8, 0)), box(surface, end=(16, 8, 8)))
        return variants(low, {**turned(high, 'half=top,'), 'half=top': high}, rotate=True)
    if n.endswith(('_fence', '_wall', '_pane')) or n.endswith('_bars'):
        wall, fence = n.endswith('_wall'), n.endswith('_fence')
        r = 4 if wall else 2 if fence else 1
        post = model('', box(tex, (8-r, 0, 8-r), (8+r, 16, 8+r)))
        if fence:
            arm = model('_arm', *(box(tex, (7, y, 0), (9, y+3, 6)) for y in (6, 12)))
        else:
            arm = model('_arm', box(tex, (5 if wall else 7, 0, 0), (11 if wall else 9, 14 if wall else 16, 8)))
        parts = [{'apply': post}]
        for i, side in enumerate(DIRECTIONS):
            parts.append({'when': {side: 'low|tall' if wall else 'true'}, 'apply': dict(arm, y=i*90)})
        return {'multipart': parts}, models
    if n.endswith('_fence_gate'):
        return variants(model('', *(box(tex, (0, y, 7), (16, y+3, 9)) for y in (6, 12))), rotate=True)
    if n.endswith('_door'):
        low = model('', box(surface['down'], (0, 0, 13)))
        high = model('_high', box(surface['up'], (0, 0, 13)))
        return variants(low, {**turned(high, 'half=upper,'), 'half=upper': high}, rotate=True)
    if n.endswith('trapdoor'):
        opened = model('_open', box(tex, (0, 0, 13)))
        return variants(model('', box(tex, end=(16, 3, 16))),
                        {**turned(opened, 'open=true,'), 'open=true': opened,
                         'half=top': model('_high', box(tex, (0, 13, 0)))})
    if n.endswith(('_head', '_skull')) and n != 'piston_head':
        return variants(model('', box(surface, (4, 0, 4), (12, 8, 12))))
    if n.endswith(('_sign', '_banner', '_button')) or n == 'ladder':
        start, end = ((5, 6, 14), (11, 10, 16)) if n.endswith('_button') else ((0, 0, 14), (16, 16, 16))
        return variants(model('', box(surface, start, end)), rotate=True)
    if n.endswith('_bed') and n != 'straw_bed':
        def bed(part):
            return model('_'+part, box(dict(side=n+'_'+part+'_east', up=n+'_'+part+'_up'), end=(16, 9, 16)))
        return variants(bed('foot'), {'part=head': bed('head')})
    if n.endswith('_carpet') or n.endswith(('_pressure_plate', 'rail')) or n in (
            'lily_pad', 'pink_petals', 'wildflowers', 'leaf_litter', 'frogspawn', 'redstone_wire', 'tripwire'):
        return variants(model('', box(surface, end=(16, 1, 16))))
    if n == 'snow':
        return variants(model('', box(tex, end=(16, 2, 16))), {
            f'layers={i}': model(str(i), box(tex, end=(16, i*2, 16))) for i in range(2, 9)})
    if n.startswith('potted_'):
        return variants(model('', box('flower_pot', (5, 0, 5), (11, 6, 11)), *cross(tex)))
    if n in ('tall_grass', 'tall_seagrass', 'large_fern', 'peony', 'lilac', 'rose_bush', 'sunflower'):
        return variants(model('', *cross(n+'_bottom')), {'half=upper': model('_high', *cross(n+'_top'))})
    if n + '_stage0' in TEXTURES:
        stages = [model(str(i), *cross(n+'_stage'+str(i))) for i in range(8) if n+'_stage'+str(i) in TEXTURES]
        last = 7 if n in ('potatoes', 'carrots') else 3 if n == 'nether_wart' else len(stages)-1
        return variants(stages[0], {f'age={i}': stages[round(i*(len(stages)-1)/last)] for i in range(1, last+1)})
    if n in ('pointed_dripstone', 'sulfur_spike', 'icicle'):
        parts = {}
        for direction in ('up', 'down'):
            stem = n if n == 'icicle' else n+'_'+direction
            for thickness in ('tip', 'base', 'middle', 'frustum', 'tip_merge'):
                key = 'thickness='+thickness
                if n != 'icicle':
                    key += ',vertical_direction='+direction
                parts[key] = model('_'+direction+'_'+thickness, *cross(stem+'_'+thickness))
            if n == 'icicle':
                break
        return variants(model('', *cross(tex)), parts)
    if n == 'grass_block':
        overlay = box('grass_block_side_overlay', (-.01, 0, -.01), (16.01, 16, 16.01), DIRECTIONS)
        snowy = model('_snow', box(dict(side='grass_block_snow', up='snow', down='dirt')))
        return variants(model('', box(surface), overlay), {'snowy=true': snowy})
    if tex in sprites and not n.endswith(('_leaves', 'mangrove_roots', '_glass', '_grate')) and n not in (
            'glass', 'spawner', 'scaffolding', 'azalea', 'flowering_azalea'):
        return variants(model('', *cross(tex)))
    if n == 'cactus':
        return variants(model('', box(surface, (1, 0, 1), (15, 16, 15))))
    if n.endswith('cauldron'):
        parts = [box(surface, end=(16, 4, 16)), box(surface, end=(2, 16, 16)),
                 box(surface, (14, 0, 0)), box(surface, (2, 0, 0), (14, 16, 2)),
                 box(surface, (2, 0, 14), (14, 16, 16))]
        if n != 'cauldron':
            fill = {'water_cauldron': 'water_still', 'lava_cauldron': 'lava_still',
                    'powder_snow_cauldron': 'powder_snow'}[n]
            top = box(fill, (2, 4, 2), (14, 14, 14), ('up',))
            top['faces']['up']['tintindex'] = 0
            parts.append(top)
        return variants(model('', *parts))
    if n.endswith(('chest', '_cake')) or n == 'cake':
        return variants(model('', box(surface, (1, 0, 1), (15, 14 if n.endswith('chest') else 8, 15))))
    if n in ('dirt_path', 'farmland'):
        return variants(model('', box(surface, end=(16, 15, 16))))
    if n in ('bamboo', 'end_rod', 'flower_pot', 'sea_pickle') or n.endswith('lightning_rod'):
        return variants(model('', box(surface, (6, 0, 6), (10, 6 if n in ('flower_pot', 'sea_pickle') else 16, 10))))
    main = model('', box(surface))
    if n.endswith(('_log', '_stem', '_pillar', '_froglight', 'basalt', 'bamboo_block')) or n in (
            'bone_block', 'hay_block', 'deepslate'):
        return variants(main, {'axis=x': dict(main, x=90, y=90), 'axis=z': dict(main, x=90)})
    if 'north' in surface:
        lit = {}
        if surface['north']+'_on' in TEXTURES:
            on = model('_on', box(dict(surface, north=surface['north']+'_on')))
            lit = {**turned(on, 'lit=true,'), 'lit=true': on}
        return variants(main, lit, rotate=True)
    if n+'_on' in TEXTURES:
        return variants(main, {'lit=true': model('_on', box(n+'_on'))})
    return variants(main)
