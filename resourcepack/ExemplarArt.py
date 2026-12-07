"""Zombies' Exemplar 7 boss: an original lab-bred knuckle-walker as a BetterModel rig, native bones and CPU previews.

It faces north, -z, like the kit actors, with its right side at +x; one block is 16 rig pixels. A keyframe rotation
turns about its bone's pivot in z, y, x order: positive x lifts the front and swings a hanging limb forward, positive
y turns the front to the creature's left, and positive z swings a hanging limb out to its right.
"""
import argparse
import itertools
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw

from AssetFiles import write_json as write
from KitActors import SIDES, Actor, animation, make_rig, pose, render, stable
from KitPixels import tile
from ModelSurfaces import exposed
from RigExport import export

ROOT = Path(__file__).resolve().parent
NAME = 'zombies_exemplar7'
CLIPS = {'idle': (3.0, 'loop'), 'walk': (1.2, 'loop'), 'damage': (.3, 'once'), 'roar': (2.4, 'once'),
         'slam': (2.0, 'once'), 'sweep': (2.2, 'once'), 'charge_windup': (1.0, 'once'), 'charge': (.6, 'loop'),
         'stagger': (3.0, 'once'), 'grab': (1.6, 'once'), 'throw': (1.4, 'once'), 'leap': (2.4, 'once'),
         'death': (3.5, 'hold'), 'strafe_left': (1.0, 'loop'), 'strafe_right': (1.0, 'loop'), 'backstep': (.8, 'once'),
         'overhead_hold': (.6, 'loop'), 'overhead_release': (.8, 'once'), 'backhand': (1.4, 'once'), 'pound': (1.0, 'once'),
         'lunge': (1.2, 'once'), 'grab_throw': (1.4, 'once'), 'flare': (1.8, 'once'), 'debris': (1.6, 'once'),
         'crit': (3.0, 'once'), 'phase_roar': (3.0, 'once'), 'turn': (.6, 'once')}
# The server times damage and hitboxes to these moments, so each one is a keyframe of the bones that make it.
MOMENTS = {'roar': (('body', 'arm_right', 'arm_left'), (.8, 2.0)), 'slam': (('body', 'arm_right', 'arm_left'), (1.1, 1.2)),
           'sweep': (('body', 'arm_right'), (1.0, 1.4)), 'stagger': (('body', 'core'), (.3, 2.6)),
           'grab': (('arm_right', 'claw_right'), (.7, .9)), 'throw': (('arm_right', 'core'), (.8, 1.0)),
           'leap': (('root', 'arm_right', 'arm_left'), (.8, 1.6)), 'backstep': (('root', 'body'), (.25, .6)),
           'overhead_release': (('body', 'arm_right', 'arm_left', 'core'), (.1, .8)),
           'backhand': (('body', 'arm_left', 'claw_left'), (.8, 1.1)), 'pound': (('body', 'arm_right'), (.5,)),
           'lunge': (('body', 'arm_right', 'claw_right'), (.9,)), 'grab_throw': (('arm_right', 'claw_right'), (.6, .8)),
           'flare': (('body', 'core'), (1.2,)), 'debris': (('body', 'arm_right', 'arm_left'), (.9,)),
           'crit': (('body', 'core'), (.3, 2.6)), 'phase_roar': (('body', 'head', 'jaw'), (.6, 2.4))}
PARENTS = {'body': 'root', 'chest': 'body', 'head': 'chest', 'jaw': 'head', 'plates': 'body', 'core': 'body',
           'leg_left': 'root', 'leg_right': 'root',
           **{f'{part}_{side}': parent for side in ('left', 'right') for part, parent in
              (('arm', 'chest'), ('forearm', f'arm_{side}'), ('claw', f'forearm_{side}'))}}
SIZE = {'walking': (4.2, 3.6, 4.5), 'upright': 6.0, 'door': (7, 8), 'sink': .3}
# Each bone is its own item display, so a face that would share a plane with another bone's face stands this far off it.
GAP = .1


def mottled(color, seed):
    """Pale hide blotched with darker and lighter patches, without the kit tiles' outlines."""
    rng = np.random.default_rng(seed)
    noise = rng.normal(0, 1, (16, 16))
    for _ in range(2):
        noise = (noise + np.roll(noise, 1, 0) + np.roll(noise, 1, 1) + np.roll(noise, (1, 1), (0, 1))) / 2
    shade = np.clip(np.round(noise * 1.6) * 9, -24, 18)
    rgb = np.array(list(bytes.fromhex(color)), dtype=float)
    pixels = np.clip(rgb + shade[..., None] * np.array([1, 1.08, .9]), 0, 255).astype(np.uint8)
    for x, y in rng.integers(1, 15, (5, 2)):
        pixels[y, x] = np.clip(rgb - 34, 0, 255)
    return Image.fromarray(pixels)


def stencil(color, seed):
    image = tile(color, 'steel', seed=seed)
    draw = ImageDraw.Draw(image)
    draw.rectangle((3, 2, 12, 13), fill='#e3b51c')
    draw.rectangle((5, 4, 10, 5), fill='#161819')
    draw.polygon([(9, 6), (11, 6), (8, 12), (6, 12)], fill='#161819')
    return image


def core(color, seed):
    image = Image.new('RGB', (16, 16), '#' + color)
    draw = ImageDraw.Draw(image)
    draw.rectangle((0, 0, 15, 15), outline='#d24a00')
    draw.rectangle((2, 2, 13, 13), fill='#ffa726')
    draw.rectangle((4, 4, 11, 11), fill='#ffd24d')
    draw.rectangle((6, 6, 9, 9), fill='#fff6c8')
    for x, y in ((3, 8), (8, 3), (12, 7), (7, 12)):
        draw.point((x, y), fill='#ff5a00')
    return image


MATERIALS = (('hide', 'a5ae98', mottled), ('hide_dark', '6b7663', mottled), ('belly', 'c0c5ad', mottled),
             ('plate', '2b2f35', 'horn'), ('plate_edge', '1a1d21', 'rock'), ('bone', 'dcd1b0', 'horn'),
             ('steel', '747d82', 'steel'), ('rust', '7d4b2e', 'panel'), ('cable', '24282c', 'pipe'),
             ('stencil', '8c9397', stencil), ('core', 'ff8a12', core), ('socket', '5c1a0b', 'socket'),
             ('eye', 'f2e46c', 'glow'), ('mouth', '4d1614', 'leather'), ('teeth', 'e8e0c6', 'horn'),
             ('scar', 'b48b80', 'scar'))
M = {name: index for index, (name, _, _) in enumerate(MATERIALS)}


def atlas():
    image = Image.new('RGB', (64, 64))
    for index, (_, color, material) in enumerate(MATERIALS):
        painted = material(color, index + 131) if callable(material) else tile(color, material, seed=index + 131)
        image.paste(painted, (index % 4 * 16, index // 4 * 16))
    return image


def creature():
    a = Actor(NAME, 'exemplar')
    glowing = set()

    def box(name, low, high, material, bone, mirror=False, glow=False, grow=0):
        low, high = [v - grow for v in low], [v + grow for v in high]
        for side, sign in (('right', 1), ('left', -1)) if mirror else (('', 1),):
            lo, hi = (low, high) if sign > 0 else ((-high[0], low[1], low[2]), (-low[0], high[1], high[2]))
            a.box(name + ('_' + side if side else ''), lo, hi, M[material], bone.replace('*', side))
            if glow:
                glowing.add(len(a.cubes) - 1)

    a.bone('body', (0, 28, 16))
    a.bone('chest', (0, 44, -10), 'body')
    a.bone('head', (0, 44, -30), 'chest')
    a.bone('jaw', (0, 36, -35), 'head')
    a.bone('plates', (0, 56, -6), 'body')
    a.bone('core', (0, 55, -2), 'body')
    for side, sign in (('right', 1), ('left', -1)):
        a.bone('mandible_' + side, (sign * 2, 33, -39), 'jaw')
        a.bone('arm_' + side, (sign * 23, 54, -20), 'chest')
        a.bone('forearm_' + side, (sign * 23, 33, -24), 'arm_' + side)
        a.bone('claw_' + side, (sign * 24, 11, -28), 'forearm_' + side)
        a.bone('leg_' + side, (sign * 10, 28, 15))

    box('pelvis', (-11, 19, 8), (11, 34, 22), 'hide_dark', 'body')
    box('lower_back', (-13, 22, -2), (13, 42, 12), 'hide', 'body')
    box('mid_back', (-15, 24, -12), (15, 50, 2), 'hide', 'body')
    box('belly', (-11, 17, -16), (11, 26, 6), 'belly', 'body')
    box('flank_scar', (14.6, 32, -10), (15.4, 44, -3), 'scar', 'body', mirror=True)
    box('core_cable', (5, 47, 4), (7, 50, 10), 'cable', 'body')
    box('core_cable_end', (4.5, 45, 9), (7.5, 48, 11), 'rust', 'body')
    box('core_cable_cut', (-8, 46, 4), (-6, 49, 8), 'cable', 'body')

    box('hump', (-18, 36, -28), (18, 56, -10), 'hide', 'chest')
    box('hump_top', (-13, 56, -26), (13, 59, -12), 'hide', 'chest')
    box('trapezius', (-14, 34, -33 + GAP), (14, 54, -28), 'hide', 'chest')
    box('pectoral', (1, 27, -37), (13, 45, -32), 'belly', 'chest', mirror=True)
    box('shoulder_girdle', (-21, 44, -28), (21, 57, -14), 'hide_dark', 'chest')

    box('skull', (-9, 35, -45), (9, 51, -30), 'hide', 'head')
    box('brow_plate', (-10.5, 46, -47), (10.5, 51, -39), 'plate', 'head')
    box('head_crest', (-3, 51, -43), (3, 54 + GAP, -32), 'plate', 'head')
    box('snout', (-7, 36, -50), (7, 44, -44), 'hide_dark', 'head')
    box('eye', (4, 44, -45.6), (7, 46, -45), 'eye', 'head', mirror=True)
    box('upper_teeth', (-6, 34.5, -50), (6, 36, -45), 'teeth', 'head')
    box('mouth', (-6, 31, -48), (6, 36.5, -40), 'mouth', 'head')
    box('collar_top', (-11, 50, -34), (11, 53, -29), 'steel', 'head', grow=GAP)
    box('collar_side', (-12, 33, -34), (-9, 53, -29), 'steel', 'head', grow=GAP)
    box('collar_broken', (9, 44, -34), (12, 53, -29), 'rust', 'head', grow=GAP)
    box('collar_bent', (12, 38, -33), (14, 45, -31), 'rust', 'head', grow=GAP)
    box('collar_bottom', (-12, 31, -34), (1, 34, -29), 'steel', 'head', grow=GAP)
    box('collar_cable', (-10, 25, -33), (-8, 31, -31), 'cable', 'head', grow=GAP)
    box('collar_cable_end', (-10.5, 23.5, -33.5), (-7.5, 25.5, -30.5), 'rust', 'head', grow=GAP)

    box('jaw_hinge', (-8, 31, -39), (8, 36, -32 - GAP), 'hide_dark', 'jaw')
    box('mandible', (1 + GAP, 28, -45), (8 - GAP, 34, -38), 'hide_dark', 'mandible_*', mirror=True)
    box('mandible_front', (2.5, 28.5, -51), (9.5, 33.5, -45), 'hide_dark', 'mandible_*', mirror=True)
    box('mandible_teeth', (3, 33.5, -50.5), (8.5, 35, -44), 'teeth', 'mandible_*', mirror=True)
    box('mandible_tusk', (7.5, 33, -52), (9.5, 41, -49.5), 'bone', 'mandible_*', mirror=True)

    box('deltoid', (17, 45, -29), (29, 60, -13), 'hide', 'arm_*', mirror=True)
    box('deltoid_plate', (18.5, 60, -27), (27.5, 62, -15), 'plate', 'arm_*', mirror=True)
    box('upper_arm', (19, 30, -26), (28, 47, -15), 'hide', 'arm_*', mirror=True)
    box('number_plate', (29, 49, -26), (30, 57, -17), 'stencil', 'arm_right')
    box('forearm', (17 - GAP, 10, -33), (30 + GAP, 34, -18), 'hide_dark', 'forearm_*', mirror=True)
    box('elbow_spur', (20.5, 24, -17), (25.5, 33, -12), 'bone', 'forearm_*', mirror=True)
    box('elbow_spur_tip', (21.5, 30, -12), (24.5, 36, -9), 'bone', 'forearm_*', mirror=True)
    box('forearm_spike', (30, 25, -27), (31, 28, -23), 'bone', 'forearm_*', mirror=True)
    box('forearm_spike_low', (30, 16, -29), (31, 19, -26), 'bone', 'forearm_*', mirror=True)
    box('fist', (17, 0, -37), (30, 12, -22), 'hide_dark', 'claw_*', mirror=True)
    for i, x in enumerate((17, 21.5, 26)):
        box(f'claw_{i}', (x, 0, -44), (x + 4, 7, -37), 'bone', 'claw_*', mirror=True)
        box(f'claw_tip_{i}', (x + .5, 0, -48), (x + 3.5, 4, -44), 'bone', 'claw_*', mirror=True)
    box('thumb_claw', (14.5, 0, -33), (17, 5, -25), 'bone', 'claw_*', mirror=True)

    box('thigh', (4, 13, 6), (15, 31, 21), 'hide', 'leg_*', mirror=True)
    box('shin', (5, 4, 9), (14, 15, 21), 'hide_dark', 'leg_*', mirror=True)
    box('foot', (4, 0, 1), (15, 4, 21), 'hide_dark', 'leg_*', mirror=True)
    for i, x in enumerate((4.5, 8, 11.5)):
        box(f'toe_{i}', (x, 0, -2), (x + 3, 2.5, 1), 'bone', 'leg_*', mirror=True)

    for i, (z0, z1, y0, spike) in enumerate(((-28, -21, 58, 9), (-21, -14, 57.5, 8), (-14, -8, 56, 5))):
        box(f'shell_{i}', (-13 + i, y0, z0), (13 - i, y0 + 2.5, z1), 'plate', 'plates', grow=GAP)
        box(f'spike_{i}', (-2.5, y0 + 2.5, z0 + 1), (2.5, y0 + spike - 2 + GAP, z1 - 1), 'plate_edge', 'plates')
        box(f'spike_tip_{i}', (-1.5, y0 + spike - 2, z0 + 2), (1.5, y0 + spike, z1 - 2), 'plate_edge', 'plates')
        box(f'side_spike_{i}', (7, y0 + 2.5, z0 + 2), (10, y0 + spike - 3, z1 - 2), 'plate_edge', 'plates', mirror=True)
    for i, (z0, z1, y1) in enumerate(((-12, -5, 57), (-4, 3, 55))):
        box(f'flank_plate_{i}', (8, 46, z0), (15 + GAP, y1, z1), 'plate', 'plates', mirror=True)
        box(f'flank_cap_{i}', (9.5, y1, z0 + 1), (13.5, y1 + 2, z1 - 1), 'plate_edge', 'plates', mirror=True)
    box('lumbar_plate', (-6, 41, 3), (6, 44, 11), 'plate', 'plates')
    box('lumbar_spike', (-2, 44, 4), (2, 48, 10), 'plate_edge', 'plates')
    box('sacral_plate', (-5, 33, 12), (5, 36 + GAP, 20), 'plate', 'plates')
    box('sacral_spike', (-1.5, 36, 13), (1.5, 39, 19), 'plate_edge', 'plates')

    box('core_socket', (-9, 49, -11), (9, 52, 5), 'socket', 'core')
    box('core', (-7, 50, -9), (7, 58, 4), 'core', 'core', glow=True)
    box('core_crown', (-4, 58, -6), (4, 59.5, 1), 'core', 'core', glow=True)
    return a, glowing


LIMBS = (('arm', 'forearm', 'claw'), ('leg',), ('mandible',))
FLIP = {'rotation': (1, -1, -1), 'position': (-1, 1, 1), 'scale': (1, 1, 1)}


def reflect(channels):
    return {channel: {t: [v * s for v, s in zip(value, FLIP[channel])] for t, value in keys.items()}
            for channel, keys in channels.items()}


def mirrored(tracks):
    """Copies each right limb's tracks onto its left twin, reflected across the midline, unless the clip moves that
    left limb itself."""
    result = dict(tracks)
    for limb in LIMBS:
        if any(part + '_left' in tracks for part in limb):
            continue
        for part in limb:
            if part + '_right' in tracks:
                result[part + '_left'] = reflect(tracks[part + '_right'])
    return result


def reflected(tracks):
    """The whole clip performed toward the other side."""
    def other(bone):
        base, _, side = bone.rpartition('_')
        return {'left': base + '_right', 'right': base + '_left'}.get(side, bone)
    return {other(bone): reflect(channels) for bone, channels in tracks.items()}


def tremble(value, offset, length):
    """Shakes between a pose and a slightly displaced one every two ticks."""
    return {round(i * .1, 2): [v + o * (i % 2) for v, o in zip(value, offset)] for i in range(round(length * 10) + 1)}


def pulse(length, peaks, size=1.18):
    keys = {0: [1, 1, 1], length: [1, 1, 1]}
    for t in peaks:
        keys[t] = [size, size * 1.1, size]
    return keys


def clips(a):
    def clip(name, tracks):
        length, loop = CLIPS[name]
        return animation(a, name, length, loop, mirrored(tracks))

    swing = lambda forward, back, t: {0: [forward, 0, 0], t / 2: [back, 0, 0], t: [forward, 0, 0]}
    # Toward its own left: both fists reach out left and plant, drift right under the moving body, then lift and
    # reach again, while the legs do the same half a step later.
    between = lambda a, b: {0: [0, 0, a], .25: [0, 0, (a + b) / 2], .5: [0, 0, b], .75: [0, 0, (a + b) / 2], 1: [0, 0, a]}
    strafe = {
        'body': {'rotation': {0: [0, 0, 4], .25: [0, 0, 3], .5: [0, 0, 1], .75: [0, 0, 3], 1: [0, 0, 4]},
                 'position': {0: [-1.5, -.5, 0], .25: [-.5, 0, 0], .5: [.5, -.8, 0], .75: [-.5, .5, 0], 1: [-1.5, -.5, 0]}},
        'head': {'rotation': {0: [0, 0, -4], .25: [-3, 0, -3], .5: [0, 0, -1], .75: [-3, 0, -3], 1: [0, 0, -4]}},
        'arm_right': {'rotation': between(-24, 16)},
        'forearm_right': {'rotation': {0: [0, 0, 0], .5: [0, 0, 0], .75: [-36, 0, 0], 1: [0, 0, 0]}},
        'claw_right': {'rotation': {0: [0, 0, 0], .5: [0, 0, 0], .75: [24, 0, 0], 1: [0, 0, 0]}},
        'leg_right': {'rotation': between(12, -14), 'position': {0: [0, 0, 0], .25: [0, 3, 0], .5: [0, 0, 0], 1: [0, 0, 0]}},
        'core': {'scale': pulse(1, (.5,), 1.08)},
    }
    strafe |= {part + '_left': strafe[part + '_right'] for part in ('arm', 'forearm', 'claw', 'leg')}
    return [
        clip('idle', {
            'body': {'position': {0: [0, 0, 0], 1.5: [0, .6, 0], 3: [0, 0, 0]}},
            'chest': {'rotation': {0: [0, 0, 0], 1.5: [1.5, 0, 1], 3: [0, 0, 0]}},
            'head': {'rotation': {0: [0, -6, 0], 1: [2, 4, 0], 2: [-1, 9, 0], 3: [0, -6, 0]}},
            'jaw': {'rotation': {0: [0, 0, 0], 1.5: [-7, 0, 0], 3: [0, 0, 0]}},
            'core': {'scale': pulse(3, (.75, 2.25))},
        }),
        clip('walk', {
            'root': {'position': {0: [0, 0, 0], .3: [0, .8, 0], .6: [0, 0, 0], .9: [0, .8, 0], 1.2: [0, 0, 0]}},
            'body': {'position': {0: [0, -1.5, 0], .3: [0, 0, 0], .6: [0, -1.5, 0], .9: [0, 0, 0], 1.2: [0, -1.5, 0]},
                     'rotation': {0: [0, 4, 2.5], .6: [0, -4, -2.5], 1.2: [0, 4, 2.5]}},
            'head': {'rotation': {0: [0, -5, 0], .3: [-3, 0, 0], .6: [0, 5, 0], .9: [-3, 0, 0], 1.2: [0, -5, 0]}},
            'arm_right': {'rotation': swing(16, -14, 1.2)},
            'forearm_right': {'rotation': {0: [0, 0, 0], .6: [0, 0, 0], .9: [-32, 0, 0], 1.2: [0, 0, 0]}},
            'claw_right': {'rotation': {0: [-16, 0, 0], .6: [14, 0, 0], .9: [20, 0, 0], 1.2: [-16, 0, 0]}},
            'arm_left': {'rotation': swing(-14, 16, 1.2)},
            'forearm_left': {'rotation': {0: [0, 0, 0], .3: [-32, 0, 0], .6: [0, 0, 0], 1.2: [0, 0, 0]}},
            'claw_left': {'rotation': {0: [14, 0, 0], .3: [20, 0, 0], .6: [-16, 0, 0], 1.2: [14, 0, 0]}},
            'leg_left': {'rotation': swing(14, -12, 1.2), 'position': {0: [0, 0, 0], .6: [0, 0, 0], .9: [0, 2.5, 0], 1.2: [0, 0, 0]}},
            'leg_right': {'rotation': swing(-12, 14, 1.2), 'position': {0: [0, 0, 0], .3: [0, 2.5, 0], .6: [0, 0, 0], 1.2: [0, 0, 0]}},
            'core': {'scale': pulse(1.2, (.6,), 1.1)},
        }),
        clip('damage', {
            'root': {'position': {0: [0, 0, 0], .08: [0, 0, 2], .3: [0, 0, 0]}},
            'body': {'rotation': {0: [0, 0, 0], .08: [6, 0, -3], .3: [0, 0, 0]}},
            'head': {'rotation': {0: [0, 0, 0], .08: [14, -8, 0], .3: [0, 0, 0]}},
            'jaw': {'rotation': {0: [0, 0, 0], .08: [-14, 0, 0], .3: [0, 0, 0]}},
            'core': {'scale': {0: [1, 1, 1], .08: [1.3, 1.3, 1.3], .3: [1, 1, 1]}},
        }),
        clip('roar', {
            'body': {'rotation': {0: [0, 0, 0], .5: [46, 0, 0], .8: [62, 0, 0], 1.4: [66, 0, 0], 2.0: [62, 0, 0], 2.4: [0, 0, 0]}},
            'chest': {'rotation': {0: [0, 0, 0], .8: [8, 0, 0], 1.4: [10, 0, 0], 2.0: [8, 0, 0], 2.4: [0, 0, 0]}},
            'head': {'rotation': {0: [0, 0, 0], .8: [-42, 0, 0], 1.2: [-36, 8, 0], 1.6: [-36, -8, 0], 2.0: [-42, 0, 0], 2.4: [0, 0, 0]}},
            'jaw': {'rotation': {0: [0, 0, 0], .6: [-12, 0, 0], .8: [-38, 0, 0], 2.0: [-38, 0, 0], 2.4: [0, 0, 0]}},
            'mandible_right': {'rotation': {0: [0, 0, 0], .8: [0, -22, 0], 2.0: [0, -22, 0], 2.4: [0, 0, 0]}},
            'arm_right': {'rotation': {0: [0, 0, 0], .5: [32, 0, 38], .8: [30, 0, 56], 1.4: [26, 0, 54], 2.0: [30, 0, 56], 2.4: [0, 0, 0]}},
            'forearm_right': {'rotation': {0: [0, 0, 0], .8: [-1, 0, -37], 1.4: [-4, 0, -37], 2.0: [-1, 0, -37], 2.4: [0, 0, 0]}},
            'claw_right': {'rotation': {0: [0, 0, 0], .8: [-75, 0, 0], 1.4: [-65, 0, 0], 2.0: [-75, 0, 0], 2.4: [0, 0, 0]}},
            'core': {'scale': {0: [1, 1, 1], .8: [1.3, 1.4, 1.3], 1.4: [1.15, 1.2, 1.15], 2.0: [1.3, 1.4, 1.3], 2.4: [1, 1, 1]}},
        }),
        clip('slam', {
            'body': {'rotation': {0: [0, 0, 0], .6: [40, 0, 0], 1.1: [48, 0, 0], 1.2: [-22, 0, 0], 1.7: [-24, 0, 0], 2.0: [-12, 0, 0]}},
            'head': {'rotation': {0: [0, 0, 0], .6: [-24, 0, 0], 1.1: [-28, 0, 0], 1.2: [-6, 0, 0], 1.7: [-14, 0, 0], 2.0: [-8, 0, 0]}},
            'jaw': {'rotation': {0: [0, 0, 0], 1.1: [-30, 0, 0], 1.2: [-8, 0, 0], 2.0: [-4, 0, 0]}},
            'arm_right': {'rotation': {0: [0, 0, 0], .6: [129, 0, -20], 1.1: [144, 0, -11], 1.2: [65, 0, 11], 1.7: [67, 0, 12], 2.0: [42, 0, 4]}},
            'forearm_right': {'rotation': {0: [0, 0, 0], .6: [54, 0, -23], 1.1: [63, 0, -15], 1.2: [-6, 0, -4], 2.0: [-6, 0, -2]}},
            'core': {'scale': {0: [1, 1, 1], 1.1: [1.1, 1.1, 1.1], 1.2: [1.35, 1.4, 1.35], 1.6: [1.2, 1.25, 1.2], 2.0: [1.3, 1.35, 1.3]}},
        }),
        clip('sweep', {
            'body': {'rotation': {0: [0, 0, 0], 1.0: [8, -35, 0], 1.2: [2, 0, 0], 1.4: [-4, 38, 0], 2.2: [0, 0, 0]}},
            'head': {'rotation': {0: [0, 0, 0], 1.0: [0, 22, 0], 1.4: [-6, -18, 0], 2.2: [0, 0, 0]}},
            'arm_right': {'rotation': {0: [0, 0, 0], 1.0: [80, -130, 0], 1.2: [80, -50, 0], 1.4: [80, 30, 0], 1.7: [40, 10, 0], 2.2: [0, 0, 0]}},
            'forearm_right': {'rotation': {0: [0, 0, 0], 1.0: [25, 0, 0], 1.2: [0, 0, 0], 1.4: [0, 0, 0], 2.2: [0, 0, 0]}},
            'claw_right': {'rotation': {0: [0, 0, 0], 1.0: [20, 0, 0], 1.4: [20, 0, 0], 2.2: [0, 0, 0]}},
            'arm_left': {'rotation': {0: [0, 0, 0], 1.0: [8, 0, 10], 1.4: [8, 0, 0], 2.2: [0, 0, 0]}},
        }),
        clip('charge_windup', {
            'body': {'rotation': {0: [0, 0, 0], .4: [-6, 0, 0], 1.0: [-9, 0, 0]},
                     'position': {0: [0, 0, 0], .4: [0, -3, 0], 1.0: [0, -4, 0]}},
            'head': {'rotation': {0: [0, 0, 0], .4: [-18, 0, 0], 1.0: [-22, 0, 0]}},
            'jaw': {'rotation': {0: [0, 0, 0], .4: [-10, 0, 0], 1.0: [-16, 0, 0]}},
            'leg_right': {'rotation': {0: [0, 0, 0], .4: [-12, 0, 0], 1.0: [-16, 0, 0]}},
            'arm_left': {'rotation': {0: [0, 0, 0], .4: [18, 0, 0], 1.0: [24, 0, 0]}},
            'claw_left': {'rotation': {0: [0, 0, 0], .4: [-12, 0, 0], 1.0: [-15, 0, 0]}},
            'arm_right': {'rotation': {0: [0, 0, 0], .2: [34, 0, 0], .45: [10, 0, 0], .65: [34, 0, 0], .9: [10, 0, 0], 1.0: [24, 0, 0]}},
            'claw_right': {'rotation': {0: [0, 0, 0], .2: [-30, 0, 0], .45: [4, 0, 0], .65: [-30, 0, 0], .9: [4, 0, 0], 1.0: [-15, 0, 0]}},
            'core': {'scale': {0: [1, 1, 1], .5: [1.1, 1.1, 1.1], 1.0: [1.25, 1.3, 1.25]}},
        }),
        clip('charge', {
            'root': {'position': {0: [0, 0, 0], .15: [0, 3, 0], .3: [0, 0, 0], .45: [0, 4, 0], .6: [0, 0, 0]}},
            'body': {'rotation': {0: [-12, 0, 0], .15: [-6, 0, 0], .3: [2, 0, 0], .45: [-6, 0, 0], .6: [-12, 0, 0]}},
            'head': {'rotation': {0: [-14, 0, 0], .3: [-6, 0, 0], .6: [-14, 0, 0]}},
            'jaw': {'rotation': {0: [-12, 0, 0], .3: [-4, 0, 0], .6: [-12, 0, 0]}},
            'arm_right': {'rotation': {0: [36, 0, 0], .3: [-18, 0, 0], .6: [36, 0, 0]}},
            'forearm_right': {'rotation': {0: [0, 0, 0], .3: [0, 0, 0], .45: [-36, 0, 0], .6: [0, 0, 0]}},
            'claw_right': {'rotation': {0: [-30, 0, 0], .3: [16, 0, 0], .45: [30, 0, 0], .6: [-30, 0, 0]}},
            'leg_right': {'rotation': {0: [-20, 0, 0], .3: [22, 0, 0], .6: [-20, 0, 0]}},
            'core': {'scale': pulse(.6, (.3,), 1.12)},
        }),
        clip('stagger', {
            'body': {'rotation': {0: [0, 0, 0], .12: [6, 0, 4], .3: [-21, 0, 0], 1.5: [-22, 0, -2], 2.6: [-21, 0, 0], 3.0: [0, 0, 0]},
                     'position': {0: [0, 0, 0], .3: [0, -4, 0], 2.6: [0, -4, 0], 3.0: [0, 0, 0]}},
            'head': {'rotation': {0: [0, 0, 0], .12: [12, 0, 0], .3: [-30, 0, 0], 1.5: [-34, 10, 0], 2.6: [-30, 0, 0], 3.0: [0, 0, 0]}},
            'jaw': {'rotation': {0: [0, 0, 0], .3: [-18, 0, 0], 2.6: [-18, 0, 0], 3.0: [0, 0, 0]}},
            'arm_right': {'rotation': {0: [0, 0, 0], .3: [49, 0, 100], 2.6: [49, 0, 100], 3.0: [0, 0, 0]}},
            'forearm_right': {'rotation': {0: [0, 0, 0], .3: [32, 0, -62], 2.6: [32, 0, -62], 3.0: [0, 0, 0]}},
            'leg_right': {'rotation': {0: [0, 0, 0], .3: [0, 0, 6], 2.6: [0, 0, 6], 3.0: [0, 0, 0]}},
            'core': {'scale': {0: [1, 1, 1], .3: [1.25, 1.35, 1.25], .9: [1.1, 1.15, 1.1], 1.5: [1.3, 1.4, 1.3],
                               2.1: [1.1, 1.15, 1.1], 2.6: [1.25, 1.35, 1.25], 3.0: [1, 1, 1]}},
        }),
        clip('grab', {
            'body': {'rotation': {0: [0, 0, 0], .7: [-6, -14, 0], .9: [-4, -12, 0], 1.2: [6, -6, 0], 1.6: [7, -6, 0]}},
            'head': {'rotation': {0: [0, 0, 0], .7: [4, 8, 0], .9: [0, -6, 0], 1.2: [-8, -16, 0], 1.6: [-8, -14, 0]}},
            'jaw': {'rotation': {0: [0, 0, 0], .9: [-6, 0, 0], 1.2: [-28, 0, 0], 1.6: [-24, 0, 0]}},
            'arm_right': {'rotation': {0: [0, 0, 0], .7: [87, 11, 0], .9: [88, 12, 0], 1.2: [77, 21, 0], 1.6: [78, 21, 0]}},
            'forearm_right': {'rotation': {0: [0, 0, 0], .7: [0, 0, 0], .9: [4, 0, 0], 1.2: [8, 0, 0], 1.6: [8, 0, 0]}},
            'claw_right': {'rotation': {0: [0, 0, 0], .5: [38, 0, 0], .7: [45, 0, 0], .9: [-60, 0, 0], 1.6: [-60, 0, 0]}},
            'arm_left': {'rotation': {0: [0, 0, 0], .7: [24, 0, 0], .9: [24, 0, 0], 1.2: [10, 0, 0], 1.6: [8, 0, 0]}},
        }),
        clip('throw', {
            'body': {'rotation': {0: [0, 0, 0], .5: [16, -16, 0], .8: [18, -18, 0], 1.0: [-6, 8, 0], 1.15: [-16, 10, 0], 1.4: [0, 0, 0]}},
            'head': {'rotation': {0: [0, 0, 0], .5: [8, -34, 0], .8: [4, -30, 0], 1.0: [-12, 0, 0], 1.4: [0, 0, 0]}},
            'jaw': {'rotation': {0: [0, 0, 0], .8: [-6, 0, 0], 1.0: [-34, 0, 0], 1.4: [0, 0, 0]}},
            'arm_right': {'rotation': {0: [0, 0, 0], .5: [178, 0, -12], .8: [180, 0, -10], 1.0: [118, 0, 4], 1.15: [52, 0, 0], 1.4: [0, 0, 0]}},
            'forearm_right': {'rotation': {0: [0, 0, 0], .5: [106, -2, 0], .8: [106, 0, 0], 1.0: [4, 0, 0], 1.4: [0, 0, 0]}},
            'claw_right': {'rotation': {0: [0, 0, 0], .8: [-34, 0, 0], 1.0: [30, 0, 0], 1.4: [0, 0, 0]}},
            'arm_left': {'rotation': {0: [0, 0, 0], .8: [12, 0, -6], 1.15: [20, 0, 0], 1.4: [0, 0, 0]}},
            'core': {'scale': {0: [1, 1, 1], .5: [1.3, 1.35, 1.3], .8: [1.5, 1.6, 1.5], 1.0: [.8, .8, .8], 1.4: [1, 1, 1]}},
        }),
        clip('leap', {
            'root': {'position': {0: [0, 0, 0], .8: [0, 0, 0], 1.0: [0, 5, 0], 1.3: [0, 6, 0], 1.6: [0, 0, 0], 2.4: [0, 0, 0]}},
            'body': {'rotation': {0: [0, 0, 0], .8: [-10, 0, 0], 1.2: [-2, 0, 0], 1.6: [-8, 0, 0], 1.75: [-14, 0, 0], 2.4: [0, 0, 0]},
                     'position': {0: [0, 0, 0], .8: [0, -6, 0], 1.2: [0, 0, 0], 1.6: [0, 0, 0], 1.75: [0, -7, 0], 2.4: [0, 0, 0]}},
            'head': {'rotation': {0: [0, 0, 0], .8: [-12, 0, 0], 1.2: [10, 0, 0], 1.6: [-4, 0, 0], 1.75: [-12, 0, 0], 2.4: [0, 0, 0]}},
            'jaw': {'rotation': {0: [0, 0, 0], 1.0: [-30, 0, 0], 1.6: [-8, 0, 0], 2.4: [0, 0, 0]}},
            'arm_right': {'rotation': {0: [0, 0, 0], .8: [41, 4, 0], 1.2: [95, 6, 0], 1.6: [32, 5, 0], 1.75: [53, 4, 0], 2.4: [0, 0, 0]}},
            'forearm_right': {'rotation': {0: [0, 0, 0], .8: [0, 0, 0], 1.2: [-20, 0, 0], 1.6: [0, 0, 0], 1.75: [0, 0, 0], 2.4: [0, 0, 0]}},
            'claw_right': {'rotation': {0: [0, 0, 0], .8: [0, 0, 0], 1.2: [-80, 0, 0], 1.6: [0, 0, 0], 2.4: [0, 0, 0]}},
            'leg_right': {'rotation': {0: [0, 0, 0], .8: [0, 0, 0], 1.2: [-40, 0, 0], 1.6: [0, 0, 0], 2.4: [0, 0, 0]}},
            'core': {'scale': {0: [1, 1, 1], 1.6: [1.3, 1.3, 1.3], 2.4: [1, 1, 1]}},
        }),
        clip('death', {
            'root': {'position': {0: [0, 0, 0], .6: [0, 0, 0], 1.6: [0, -5, 0], 2.4: [0, -10, 0], 3.5: [0, -10, 0]},
                     'rotation': {0: [0, 0, 0], 1.6: [0, 0, 2], 2.4: [0, 0, 8], 3.5: [0, 0, 8]}},
            'body': {'rotation': {0: [0, 0, 0], .6: [20, 0, 4], 1.6: [-6, 0, 0], 2.4: [-14, 0, 0], 3.5: [-14, 0, 0]}},
            'chest': {'rotation': {0: [0, 0, 0], 2.4: [-6, 0, 0], 3.5: [-6, 0, 0]}},
            'head': {'rotation': {0: [0, 0, 0], .6: [-30, 0, 0], 1.6: [-10, 0, 0], 2.4: [-12, 24, 8], 3.5: [-12, 24, 8]}},
            'jaw': {'rotation': {0: [0, 0, 0], .6: [-34, 0, 0], 2.4: [-24, 0, 0], 3.5: [-24, 0, 0]}},
            'arm_right': {'rotation': {0: [0, 0, 0], .6: [24, 0, 12], 1.6: [30, 0, 10], 2.4: [62, 0, 34], 3.5: [62, 0, 34]}},
            'forearm_right': {'rotation': {0: [0, 0, 0], 2.4: [12, 0, 0], 3.5: [12, 0, 0]}},
            'leg_right': {'rotation': {0: [0, 0, 0], 1.6: [-26, 0, 0], 2.4: [-82, 0, 8], 3.5: [-82, 0, 8]}},
            'core': {'scale': {0: [1, 1, 1], .4: [1.4, 1.5, 1.4], 1.2: [1, 1, 1], 2.4: [.7, .7, .7], 2.7: [.85, .85, .85],
                               2.9: [.45, .45, .45], 3.5: [.12, .12, .12]}},
        }),
        clip('strafe_left', strafe),
        clip('strafe_right', reflected(strafe)),
        clip('backstep', {
            'root': {'position': {0: [0, 0, 0], .25: [0, 0, 0], .42: [0, 5, 0], .6: [0, 0, 0], .8: [0, 0, 0]}},
            'body': {'rotation': {0: [0, 0, 0], .25: [4, 0, 0], .42: [14, 0, 0], .6: [-4, 0, 0], .8: [0, 0, 0]},
                     'position': {0: [0, 0, 0], .25: [0, -3, 0], .42: [0, 1, 0], .6: [0, -3, 0], .8: [0, 0, 0]}},
            'head': {'rotation': {0: [0, 0, 0], .25: [-4, 0, 0], .42: [-14, 0, 0], .6: [4, 0, 0], .8: [0, 0, 0]}},
            'jaw': {'rotation': {0: [0, 0, 0], .42: [-16, 0, 0], .8: [0, 0, 0]}},
            'arm_right': {'rotation': {0: [0, 0, 0], .25: [24, 0, 4], .42: [40, 0, 6], .6: [20, 0, 0], .8: [0, 0, 0]}},
            'forearm_right': {'rotation': {0: [0, 0, 0], .25: [0, 0, 0], .42: [-20, 0, 0], .6: [0, 0, 0], .8: [0, 0, 0]}},
            'claw_right': {'rotation': {0: [0, 0, 0], .25: [-24, 0, 0], .42: [-30, 0, 0], .6: [-14, 0, 0], .8: [0, 0, 0]}},
            'leg_right': {'rotation': {0: [0, 0, 0], .25: [0, 0, 0], .42: [-20, 0, 0], .6: [0, 0, 0], .8: [0, 0, 0]}},
            'core': {'scale': pulse(.8, (.42,), 1.12)},
        }),
        clip('overhead_hold', {
            'body': {'rotation': tremble([56, 0, 0], [1.5, 0, 0], .6)},
            'chest': {'rotation': {0: [8, 0, 0], .6: [8, 0, 0]}},
            'head': {'rotation': tremble([-36, 0, 0], [-3, 0, 0], .6)},
            'jaw': {'rotation': tremble([-24, 0, 0], [-8, 0, 0], .6)},
            'arm_right': {'rotation': tremble([70, 0, 44], [-4, 0, -3], .6)},
            'forearm_right': {'rotation': tremble([72, 0, 0], [5, 0, 0], .6)},
            'claw_right': {'rotation': {0: [-30, 0, 0], .6: [-30, 0, 0]}},
            'core': {'scale': tremble([1.25, 1.3, 1.25], [.1, .12, .1], .6)},
        }),
        clip('overhead_release', {
            'body': {'rotation': {0: [56, 0, 0], .1: [-24, 0, 0], .18: [-27, 0, 0], .45: [-22, 0, 0], .8: [-18, 0, 0]}},
            'chest': {'rotation': {0: [8, 0, 0], .1: [0, 0, 0], .8: [0, 0, 0]}},
            'head': {'rotation': {0: [-36, 0, 0], .1: [12, 0, 0], .18: [18, 0, 0], .45: [-8, 0, 0], .8: [-12, 0, 0]}},
            'jaw': {'rotation': {0: [-24, 0, 0], .1: [-34, 0, 0], .45: [-10, 0, 0], .8: [-6, 0, 0]}},
            'arm_right': {'rotation': {0: [70, 0, 44], .1: [74, 14, 0], .18: [78, 14, 0], .45: [68, 10, 0], .8: [58, 8, 0]}},
            'forearm_right': {'rotation': {0: [72, 0, 0], .1: [-6, 0, 0], .18: [-8, 0, 0], .8: [-6, 0, 0]}},
            'claw_right': {'rotation': {0: [-30, 0, 0], .1: [0, 0, 0], .8: [0, 0, 0]}},
            'plates': {'scale': {0: [1, 1, 1], .1: [1.2, 1.1, 1.15], .8: [1.2, 1.1, 1.15]}},
            'core': {'scale': {0: [1.25, 1.3, 1.25], .1: [1.45, 1.5, 1.45], .45: [1.3, 1.35, 1.3], .8: [1.4, 1.45, 1.4]}},
        }),
        clip('backhand', {
            'body': {'rotation': {0: [0, 0, 0], .35: [-2, -30, 0], .55: [-4, -50, 0], .8: [-4, -60, 0], .95: [-4, -4, 0], 1.1: [-4, 30, 0],
                                  1.4: [0, 0, 0]}},
            'head': {'rotation': {0: [0, 0, 0], .35: [4, 24, 0], .8: [8, 48, 0], .95: [0, 0, 0], 1.1: [0, -26, 0], 1.4: [0, 0, 0]}},
            'jaw': {'rotation': {0: [0, 0, 0], .8: [-12, 0, 0], .95: [-20, 0, 0], 1.1: [-30, 0, 0], 1.4: [0, 0, 0]}},
            'arm_left': {'rotation': {0: [0, 0, 0], .35: [80, -70, 0], .55: [60, -90, 0], .8: [34, -80, 0], .95: [33, -6, 0], 1.1: [33, 64, 0],
                                      1.4: [0, 0, 0]}},
            'forearm_left': {'rotation': {0: [0, 0, 0], .35: [40, 0, 0], .55: [20, 0, 0], .8: [0, 0, 0], 1.4: [0, 0, 0]}},
            'claw_left': {'rotation': {0: [0, 0, 0], .35: [0, 0, 0], .8: [20, 0, 0], 1.1: [20, 0, 0], 1.4: [0, 0, 0]}},
            'arm_right': {'rotation': {0: [0, 0, 0], .55: [16, 0, 6], .8: [16, 0, 6], .95: [14, 0, 6], 1.1: [14, 0, 0], 1.4: [0, 0, 0]}},
            'claw_right': {'rotation': {0: [0, 0, 0], .8: [6, 0, 0], 1.1: [6, 0, 0], 1.4: [0, 0, 0]}},
        }),
        clip('pound', {
            'body': {'rotation': {0: [0, 0, 0], .3: [20, 10, 0], .4: [22, 10, 0], .5: [-14, -6, 0], .65: [-15, -6, 0], 1.0: [0, 0, 0]}},
            'head': {'rotation': {0: [0, 0, 0], .3: [-14, -6, 0], .5: [2, 0, 0], 1.0: [0, 0, 0]}},
            'jaw': {'rotation': {0: [0, 0, 0], .4: [-18, 0, 0], .5: [-30, 0, 0], .65: [-24, 0, 0], 1.0: [0, 0, 0]}},
            'arm_right': {'rotation': {0: [0, 0, 0], .3: [156, 0, -10], .4: [160, 0, -10], .5: [50, 0, 4], .65: [52, 0, 4], 1.0: [0, 0, 0]}},
            'forearm_right': {'rotation': {0: [0, 0, 0], .3: [44, 0, 0], .4: [48, 0, 0], .5: [-4, 0, 0], 1.0: [0, 0, 0]}},
            'claw_right': {'rotation': {0: [0, 0, 0], .3: [-30, 0, 0], .5: [14, 0, 0], .65: [14, 0, 0], 1.0: [0, 0, 0]}},
            'arm_left': {'rotation': {0: [0, 0, 0], .3: [-14, 0, -6], .5: [48, 0, 0], .65: [48, 0, 0], 1.0: [0, 0, 0]}},
            'forearm_left': {'rotation': {0: [0, 0, 0], .3: [20, 0, 0], .5: [0, 0, 0], 1.0: [0, 0, 0]}},
            'claw_left': {'rotation': {0: [0, 0, 0], .3: [0, 0, 0], .5: [-16, 0, 0], .65: [-16, 0, 0], 1.0: [0, 0, 0]}},
            'core': {'scale': {0: [1, 1, 1], .5: [1.25, 1.3, 1.25], 1.0: [1, 1, 1]}},
        }),
        clip('lunge', {
            'body': {'rotation': {0: [0, 0, 0], .5: [-8, -16, 0], .6: [-9, -18, 0], .8: [-6, 10, 0], .9: [-8, 6, 0], 1.2: [2, 0, 0]},
                     'position': {0: [0, 0, 0], .5: [0, -2, 4], .6: [0, -2, 5], .8: [0, -1, -8], .9: [0, -2, -10], 1.2: [0, 0, -5]}},
            'head': {'rotation': {0: [0, 0, 0], .5: [14, 14, 0], .8: [2, 0, 0], .9: [6, 0, 0], 1.2: [-6, 0, 0]}},
            'jaw': {'rotation': {0: [0, 0, 0], .5: [-10, 0, 0], .8: [-34, 0, 0], .9: [-12, 0, 0], 1.2: [-16, 0, 0]}},
            'arm_right': {'rotation': {0: [0, 0, 0], .5: [30, 0, 65], .6: [32, 0, 70], .8: [56, 0, 34], .9: [62, 8, 0], 1.2: [58, 10, 0]}},
            'forearm_right': {'rotation': {0: [0, 0, 0], .5: [0, 0, -20], .8: [0, 0, 0], .9: [0, 0, 0], 1.2: [26, 0, 0]}},
            'claw_right': {'rotation': {0: [0, 0, 0], .5: [40, 0, 0], .8: [50, 0, 0], .9: [-60, 0, 0], 1.2: [-60, 0, 0]}},
            'arm_left': {'rotation': {0: [0, 0, 0], .5: [32, 0, 0], .6: [38, 0, 0], .8: [24, 0, 0], .9: [36, 0, 0], 1.2: [8, 0, 0]}},
            'leg_right': {'rotation': {0: [0, 0, 0], .5: [10, 0, 0], .8: [-16, 0, 0], .9: [-14, 0, 0], 1.2: [-6, 0, 0]},
                          'position': {0: [0, 0, 0], .5: [0, 0, 0], .8: [0, 3, 0], .9: [0, 3, 0], 1.2: [0, 1, 0]}},
        }),
        clip('grab_throw', {
            'body': {'rotation': {0: [2, 0, 0], .6: [16, 0, 0], .7: [20, 0, 0], .8: [-10, 0, 0], .95: [-14, 0, 0], 1.4: [0, 0, 0]},
                     'position': {0: [0, 0, -5], .6: [0, 0, 0], .8: [0, 0, -4], 1.4: [0, 0, 0]}},
            'head': {'rotation': {0: [-6, 0, 0], .6: [-26, 0, 0], .8: [-4, 0, 0], 1.4: [0, 0, 0]}},
            'jaw': {'rotation': {0: [-16, 0, 0], .6: [-14, 0, 0], .8: [-36, 0, 0], 1.4: [0, 0, 0]}},
            'arm_right': {'rotation': {0: [58, 10, 0], .6: [140, 0, -6], .7: [152, 0, -6], .8: [100, 0, 0], .95: [64, 0, 0], 1.4: [0, 0, 0]}},
            'forearm_right': {'rotation': {0: [26, 0, 0], .6: [40, 0, 0], .7: [56, 0, 0], .8: [-10, 0, 0], 1.4: [0, 0, 0]}},
            'claw_right': {'rotation': {0: [-60, 0, 0], .6: [-60, 0, 0], .8: [40, 0, 0], .95: [20, 0, 0], 1.4: [0, 0, 0]}},
            'arm_left': {'rotation': {0: [8, 0, 0], .6: [-6, 0, -8], .8: [34, 0, 0], .95: [42, 0, 0], 1.4: [0, 0, 0]}},
            'claw_left': {'rotation': {0: [0, 0, 0], .6: [10, 0, 0], .8: [0, 0, 0], .95: [-10, 0, 0], 1.4: [0, 0, 0]}},
            'core': {'scale': {0: [1, 1, 1], .6: [1.25, 1.3, 1.25], .8: [1.4, 1.45, 1.4], 1.4: [1, 1, 1]}},
        }),
        clip('flare', {
            'body': {'rotation': {0: [0, 0, 0], .5: [-12, 0, 0], .9: [-14, 0, 0], 1.1: [-15, 0, 0], 1.2: [30, 0, 0], 1.35: [26, 0, 0], 1.8: [0, 0, 0]},
                     'position': {0: [0, 0, 0], .5: [0, -4, 0], 1.1: [0, -4, 0], 1.2: [0, 2, 0], 1.8: [0, 0, 0]}},
            'chest': {'rotation': {0: [0, 0, 0], .5: [-12, 0, 0], 1.1: [-12, 0, 0], 1.2: [10, 0, 0], 1.8: [0, 0, 0]}},
            'head': {'rotation': {0: [0, 0, 0], .5: [16, 0, 0], 1.1: [16, 0, 0], 1.2: [-40, 0, 0], 1.8: [0, 0, 0]}},
            'jaw': {'rotation': {0: [0, 0, 0], .9: [-6, 0, 0], 1.1: [-10, 0, 0], 1.2: [-40, 0, 0], 1.5: [-30, 0, 0], 1.8: [0, 0, 0]}},
            'arm_right': {'rotation': {0: [0, 0, 0], .5: [34, 0, -18], 1.1: [34, 0, -18], 1.2: [40, 0, 48], 1.35: [38, 0, 44], 1.8: [0, 0, 0]}},
            'forearm_right': {'rotation': {0: [0, 0, 0], .5: [70, 0, 0], 1.1: [70, 0, 0], 1.2: [0, 0, -30], 1.8: [0, 0, 0]}},
            'plates': {'scale': {0: [1, 1, 1], .9: [1.12, 1.08, 1.1], 1.2: [1.3, 1.15, 1.25], 1.8: [1, 1, 1]}},
            'core': {'scale': {0: [1, 1, 1], .3: [1.15, 1.2, 1.15], .5: [1.1, 1.1, 1.1], .7: [1.35, 1.4, 1.35], .8: [1.25, 1.3, 1.25],
                               .95: [1.55, 1.6, 1.55], 1.05: [1.45, 1.5, 1.45], 1.15: [1.75, 1.85, 1.75], 1.2: [2.0, 2.2, 2.0],
                               1.35: [1.6, 1.7, 1.6], 1.8: [1, 1, 1]}},
        }),
        clip('debris', {
            'body': {'rotation': {0: [0, 0, 0], .35: [34, 0, 0], .55: [48, 0, 0], .7: [54, 0, 0], .9: [-10, 0, 0], 1.05: [-7, 0, 0], 1.6: [0, 0, 0]},
                     'position': {0: [0, 0, 0], .9: [0, -2, 0], 1.05: [0, -1, 0], 1.6: [0, 0, 0]}},
            'chest': {'rotation': {0: [0, 0, 0], .7: [6, 0, 0], .9: [0, 0, 0], 1.6: [0, 0, 0]}},
            'head': {'rotation': {0: [0, 0, 0], .55: [-36, 0, 0], .7: [-40, 0, 0], .9: [-14, 0, 0], 1.6: [0, 0, 0]}},
            'jaw': {'rotation': {0: [0, 0, 0], .7: [-20, 0, 0], .9: [-36, 0, 0], 1.6: [0, 0, 0]}},
            'arm_right': {'rotation': {0: [0, 0, 0], .35: [70, 0, -14], .55: [88, 0, -22], .7: [88, 0, -24], .9: [44, 0, 28], 1.05: [46, 0, 26],
                                       1.6: [0, 0, 0]}},
            'forearm_right': {'rotation': {0: [0, 0, 0], .35: [70, 0, 0], .55: [56, 0, 0], .7: [62, 0, 0], .9: [-10, 0, 0], 1.6: [0, 0, 0]}},
            'claw_right': {'rotation': {0: [0, 0, 0], .7: [-30, 0, 0], .9: [10, 0, 0], 1.05: [10, 0, 0], 1.6: [0, 0, 0]}},
            'core': {'scale': {0: [1, 1, 1], .7: [1.2, 1.25, 1.2], .9: [1.4, 1.45, 1.4], 1.6: [1, 1, 1]}},
        }),
        clip('crit', {
            'root': {'position': {0: [0, 0, 0], .12: [0, -2, 0], .3: [0, -15, 0], 2.6: [0, -15, 0], 2.8: [0, -6, 0], 3.0: [0, 0, 0]}},
            'body': {'rotation': {0: [0, 0, 0], .12: [6, 0, 4], .3: [-8, 0, 0], 1.5: [-9, 0, 0], 2.6: [-8, 0, 0], 2.8: [8, 0, 0], 3.0: [0, 0, 0]}},
            'chest': {'rotation': {0: [0, 0, 0], .3: [-12, 0, 0], 2.6: [-12, 0, 0], 3.0: [0, 0, 0]}},
            'head': {'rotation': {0: [0, 0, 0], .12: [12, 0, 0], .3: [30, 26, 12], 2.6: [30, 26, 12], 3.0: [0, 0, 0]}},
            'jaw': {'rotation': {0: [0, 0, 0], .3: [-14, 0, 0], 1.5: [-20, 0, 0], 2.6: [-14, 0, 0], 3.0: [0, 0, 0]}},
            'arm_right': {'rotation': {0: [0, 0, 0], .3: [74, 0, 34], 2.6: [74, 0, 34], 2.8: [30, 0, 8], 3.0: [0, 0, 0]}},
            'claw_right': {'rotation': {0: [0, 0, 0], .3: [0, 0, 0], 2.6: [0, 0, 0], 3.0: [0, 0, 0]}},
            'leg_right': {'rotation': {0: [0, 0, 0], .12: [-10, 0, 0], .3: [-90, 0, 10], 2.6: [-90, 0, 10], 2.8: [-30, 0, 0], 3.0: [0, 0, 0]},
                          'position': {0: [0, 0, 0], .12: [0, 3, 0], .3: [0, 5, 0], 2.6: [0, 5, 0], 2.8: [0, 9, 0], 3.0: [0, 0, 0]}},
            'plates': {'scale': {0: [1, 1, 1], .3: [1.3, 1.15, 1.2], 2.6: [1.3, 1.15, 1.2], 3.0: [1, 1, 1]}},
            'core': {'scale': {0: [1, 1, 1], .3: [1.45, 1.55, 1.45], .9: [1.25, 1.3, 1.25], 1.5: [1.5, 1.6, 1.5],
                               2.1: [1.25, 1.3, 1.25], 2.6: [1.45, 1.55, 1.45], 3.0: [1, 1, 1]}},
        }),
        clip('phase_roar', {
            'body': {'rotation': {0: [0, 0, 0], .2: [56, 0, 0], .6: [60, 0, 0], 1.5: [64, 0, 0], 2.4: [60, 0, 0], 3.0: [0, 0, 0]}},
            'chest': {'rotation': {0: [0, 0, 0], .2: [6, 0, 0], .6: [10, 0, 0], 2.4: [10, 0, 0], 3.0: [0, 0, 0]}},
            'head': {'rotation': {0: [0, 0, 0], .2: [-30, 0, 0], .5: [-26, 0, 0], .6: [-4, 0, 0], 1.5: [0, 6, 0], 2.4: [-4, 0, 0], 3.0: [0, 0, 0]}},
            'jaw': {'rotation': {0: [0, 0, 0], .2: [-16, 0, 0], .5: [-20, 0, 0], .6: [-42, 0, 0], 2.4: [-42, 0, 0], 3.0: [0, 0, 0]}},
            'mandible_right': {'rotation': {0: [0, 0, 0], .6: [0, -26, 0], 2.4: [0, -26, 0], 3.0: [0, 0, 0]}},
            'arm_right': {'rotation': {0: [0, 0, 0], .2: [-50, 0, -30], .3: [-40, 0, 30], .4: [-50, 0, -30], .5: [-40, 0, 30], .6: [30, 0, 56],
                                       2.4: [30, 0, 56], 3.0: [0, 0, 0]}},
            'forearm_right': {'rotation': {0: [0, 0, 0], .2: [70, 0, 0], .3: [40, 0, 0], .4: [70, 0, 0], .5: [40, 0, 0], .6: [-1, 0, -37],
                                           2.4: [-1, 0, -37], 3.0: [0, 0, 0]}},
            'arm_left': {'rotation': {0: [0, 0, 0], .2: [-40, 0, -30], .3: [-50, 0, 30], .4: [-40, 0, -30], .5: [-50, 0, 30], .6: [30, 0, -56],
                                      2.4: [30, 0, -56], 3.0: [0, 0, 0]}},
            'forearm_left': {'rotation': {0: [0, 0, 0], .2: [40, 0, 0], .3: [70, 0, 0], .4: [40, 0, 0], .5: [70, 0, 0], .6: [-1, 0, 37],
                                          2.4: [-1, 0, 37], 3.0: [0, 0, 0]}},
            'core': {'scale': pulse(3.0, (.6, 1.0, 1.4, 1.8, 2.2), 1.45)},
        }),
        clip('turn', {
            'body': {'rotation': {0: [0, 0, 0], .12: [10, 0, 0], .3: [-4, 0, 0], .45: [-8, 0, 0], .6: [-12, 0, 0]},
                     'position': {0: [0, 0, 0], .12: [0, -2, 2], .3: [0, 1, 0], .45: [0, -3, 0], .6: [0, 0, 0]}},
            'head': {'rotation': {0: [0, 0, 0], .12: [-6, 0, 0], .3: [-10, 0, 0], .6: [-14, 0, 0]}},
            'jaw': {'rotation': {0: [0, 0, 0], .3: [-6, 0, 0], .6: [-12, 0, 0]}},
            'arm_right': {'rotation': {0: [0, 0, 0], .12: [24, 0, 0], .3: [30, 0, 0], .45: [32, 0, 0], .6: [36, 0, 0]}},
            'forearm_right': {'rotation': {0: [0, 0, 0], .12: [0, 0, 0], .3: [-40, 0, 0], .45: [0, 0, 0], .6: [0, 0, 0]}},
            'claw_right': {'rotation': {0: [0, 0, 0], .12: [-20, 0, 0], .3: [20, 0, 0], .45: [-14, 0, 0], .6: [-30, 0, 0]}},
            'leg_right': {'rotation': {0: [0, 0, 0], .12: [-10, 0, 0], .3: [10, 0, 0], .45: [-6, 0, 0], .6: [-20, 0, 0]}},
        }),
    ]


def cull(model):
    """Drops the faces each bone's own cubes hide, and keeps only the later of two faces in one plane, as the kit actors'
    meshes do. A cube keeps its identity, and what is left of a face another cube cuts follows it as cubes of its own."""
    elements = {e['uuid']: e for e in model['elements']}
    parts = {}

    def visit(node):
        cubes = [elements[child] for child in node['children'] if isinstance(child, str)]
        pieces, sources = exposed([dict(cube, rotation=None) for cube in cubes])
        for index, (piece, source) in enumerate(zip(pieces, sources)):
            original = cubes[source]['uuid']
            identity = original if index == sources.index(source) else stable(NAME, original, str(index))
            parts.setdefault(original, []).append(piece | {'uuid': identity, 'rotation': [0, 0, 0], 'faces': {
                side: piece['faces'].get(side, {'uv': [0, 0, 0, 0], 'texture': None}) for side in SIDES}})
        bones = [child for child in node['children'] if isinstance(child, dict)]
        node['children'] = [part['uuid'] for cube in cubes for part in parts.get(cube['uuid'], [])] + bones
        for bone in bones:
            visit(bone)

    for node in model['outliner']:
        visit(node)
    model['elements'] = [part for element in model['elements'] for part in parts.get(element['uuid'], [])]


def bounds(model, clip, time):
    points = np.concatenate([np.array(list(itertools.product(*zip(e['from'], e['to'])))) @ mat[:3, :3].T + mat[:3, 3]
                             for e, mat in pose(model, clip, time)])
    return points.min(0) / 16, points.max(0) / 16


def validate(model):
    groups = {g['uuid']: g['name'] for g in model['groups']}
    parents = {}

    def visit(node, parent):
        parents[groups[node['uuid']]] = parent
        for child in node['children']:
            if isinstance(child, dict):
                visit(child, groups[node['uuid']])
    visit(model['outliner'][0], None)
    for bone, parent in PARENTS.items():
        assert parents.get(bone) == parent, f'{bone} must hang from {parent}'
    animations = {c['name']: c for c in model['animations']}
    assert {name: (c['length'], c['loop']) for name, c in animations.items()} == CLIPS
    for name, (bones, times) in MOMENTS.items():
        keyed = {a['name']: {k['time'] for k in a['keyframes']} for a in animations[name]['animators'].values()}
        for bone, time in itertools.product(bones, times):
            assert time in keyed.get(bone, ()), f'{name} needs a {bone} keyframe at {time}'
        for time in times:
            assert bounds(model, name, time)[0][1] > -SIZE['sink'], f'{name} sinks into the floor at {time}'
    for c in animations.values():
        for animator in c['animators'].values():
            for channel in {k['channel'] for k in animator['keyframes']}:
                times = sorted(k['time'] for k in animator['keyframes'] if k['channel'] == channel)
                assert times[0] == 0 and times[-1] == c['length'] and len(set(times)) == len(times), (c['name'], animator['name'])
                if c['loop'] == 'loop':
                    first, last = (next(k['data_points'][0] for k in animator['keyframes'] if k['channel'] == channel and k['time'] == t)
                                   for t in (0, c['length']))
                    assert first == last, (c['name'], animator['name'], channel)
    low, high = bounds(model, 'idle', 0)
    walking = (high[1], high[0] - low[0], high[2] - low[2])
    upright = bounds(model, 'roar', 1.4)[1][1]
    assert all(abs(actual - wanted) <= .3 for actual, wanted in zip(walking, SIZE['walking'])), walking
    assert abs(upright - SIZE['upright']) <= .4, upright
    widest = tallest = 0
    for name, (length, _) in CLIPS.items():
        for time in np.linspace(0, length, int(length * 20) + 1):
            low, high = bounds(model, name, time)
            widest, tallest = max(widest, high[0] - low[0]), max(tallest, high[1])
    assert widest < SIZE['door'][0] and tallest < SIZE['door'][1], (widest, tallest)
    return {'walking_height': walking[0], 'width': walking[1], 'length': walking[2], 'upright_height': upright,
            'widest': widest, 'tallest': tallest}


PREVIEWS = (('idle', 0, 'three'), ('idle', .75, 'back'), ('roar', 1.4, 'three'), ('slam', 1.0, 'three'),
            ('slam', 1.4, 'back'), ('sweep', 1.2, 'three'), ('stagger', 1.5, 'back'), ('grab', 1.2, 'three'),
            ('leap', 1.2, 'three'), ('death', 3.5, 'three'), ('strafe_left', 0, 'front'), ('backstep', .42, 'side'),
            ('overhead_hold', 0, 'front'), ('overhead_release', .45, 'back'), ('backhand', .8, 'front'),
            ('backhand', 1.1, 'front'), ('pound', .4, 'three'), ('lunge', .6, 'front'), ('lunge', .9, 'side'),
            ('grab_throw', .6, 'side'), ('flare', 1.2, 'back'), ('debris', .7, 'front'), ('crit', 1.5, 'side'),
            ('phase_roar', .3, 'front'), ('phase_roar', 1.5, 'three'), ('turn', .3, 'side'))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--previews', type=Path, default=ROOT / 'build/previews/exemplar')
    args = parser.parse_args()
    a, glowing = creature()
    texture = atlas()
    model = make_rig(a, texture) | {'name': NAME, 'blockcraft_native': 1, 'animations': clips(a)}
    for index in glowing:
        model['elements'][index]['light_emission'] = 15
    cull(model)
    report = validate(model)
    write(ROOT / f'bettermodel/{NAME}.bbmodel', model)
    export(ROOT / 'src', NAME, model)
    args.previews.mkdir(parents=True, exist_ok=True)
    for clip, time, view in PREVIEWS:
        render(model, texture, view, clip, time, size=512, pixels_per_unit=2.6).save(args.previews / f'{clip}_{time:g}_{view}.png')
    print(', '.join(f'{key} {value:.2f}' for key, value in report.items()) + ' blocks')


if __name__ == '__main__':
    main()
