"""BetterModel draws each bone as its own item display, so two visible faces of different cubes that lie in one plane
and face the same way flicker against each other. This checks the native bone meshes the client draws, placed by the
rig. A face that sweeps through another's plane meets it for an instant, as any two crossing cubes do; the flicker that
shows is a plane two faces keep: at rest, in the held last frame of a clip, or from a keyframe to halfway to the next."""
import json
import math
import unittest
from pathlib import Path

import numpy as np

from KitActors import pose
from NativeArt import DIRECTIONS

ROOT = Path(__file__).resolve().parent
ZOMBIES = ('zombies_exemplar7', 'kit_womp_rat', 'sw_acklay', 'sw_reek')
# In rig pixels. Faces a rig keeps apart stand a tenth of a pixel off each other, which the depth buffer separates.
PLANE = .05
AREA = .01


def turn(element):
    """The element's own rotation as a matrix about its origin, in Minecraft's x, then y, then z order."""
    matrix, rotation = np.eye(3), element.get('rotation')
    if not rotation:
        return matrix, np.zeros(3)
    for axis, angle in [(rotation['axis'], rotation['angle'])] if 'axis' in rotation else [(a, rotation.get(a, 0)) for a in 'xyz']:
        i, j = {'x': (1, 2), 'y': (2, 0), 'z': (0, 1)}[axis]
        c, s = math.cos(math.radians(angle)), math.sin(math.radians(angle))
        step = np.eye(3)
        step[i, i], step[i, j], step[j, i], step[j, j] = c, -s, s, c
        matrix = step @ matrix
    return matrix, np.array(rotation['origin'], dtype=float)


def corners(element, side):
    (x, y, z), (X, Y, Z) = element['from'], element['to']
    return np.array(dict(zip(DIRECTIONS, (
        [(x, Y, Z), (X, Y, Z), (X, y, Z), (x, y, Z)], [(X, Y, z), (x, Y, z), (x, y, z), (X, y, z)],
        [(X, Y, Z), (X, Y, z), (X, y, z), (X, y, Z)], [(x, Y, z), (x, Y, Z), (x, y, Z), (x, y, z)],
        [(x, Y, z), (X, Y, z), (X, Y, Z), (x, Y, Z)], [(x, y, Z), (X, y, Z), (X, y, z), (x, y, z)])))[side], dtype=float)


def drawn(name):
    """The rig and each bone's native cubes, which BetterModel scales back about the bone's pivot into rig pixels."""
    rig = json.loads((ROOT / f'bettermodel/{name}.bbmodel').read_text())
    groups = {g['uuid']: g for g in rig['groups']}
    elements = {e['uuid']: e for e in rig['elements']}
    cubes = []

    def visit(node):
        group = groups[node['uuid']]
        sources = [elements[child] for child in node['children'] if isinstance(child, str)]
        route = ROOT / f'src/assets/bettermodel/items/model/{name}_{group["name"]}.json'
        if sources and route.is_file():
            namespace, path = json.loads(route.read_text())['model']['model'].split(':')
            model = json.loads((ROOT / f'src/assets/{namespace}/models/{path}.json').read_text())
            pivot = np.array(group['origin'], dtype=float)
            scale = max(1, max(abs(np.array(c[k]) - pivot).max() for c in sources for k in ('from', 'to')) / 16)
            for index, element in enumerate(model['elements']):
                low, high = (np.array(element[k], dtype=float) for k in ('from', 'to'))
                source = next((c['name'] for c in sources if np.all((low - 8) * scale + pivot >= np.array(c['from']) - 1e-3)
                               and np.all((high - 8) * scale + pivot <= np.array(c['to']) + 1e-3)), str(index))
                rotation, origin = turn(element)
                cubes.append({'bone': node['uuid'], 'name': f'{group["name"]}/{source}#{index}', 'pivot': pivot, 'scale': scale,
                              'low': low, 'high': high, 'rotation': rotation, 'origin': origin,
                              'faces': {side: ((corners(element, side) - origin) @ rotation.T + origin - 8) * scale + pivot
                                        for side in element['faces']}})
        for child in node['children']:
            if isinstance(child, dict):
                visit(child)

    visit(rig['outliner'][0])
    return rig, cubes


def poses(rig):
    """Each clip's keyframes and the midpoints between them, each with the world matrix of every bone and whether the
    pose lasts by itself."""
    owner = {}

    def visit(node):
        for child in node['children']:
            if isinstance(child, dict):
                visit(child)
            else:
                owner[child] = node['uuid']
    visit(rig['outliner'][0])
    matrices = lambda source, name, time: {owner[e['uuid']]: matrix for e, matrix in pose(source, name, time)}
    yield 'rest', [(0, matrices(dict(rig, animations=[{'name': 'rest', 'animators': {}}]), 'rest', 0), True)]
    for clip in rig['animations']:
        keys = sorted({k['time'] for animator in clip['animators'].values() for k in animator['keyframes']})
        times = [t for a, b in zip(keys, keys[1:]) for t in (a, (a + b) / 2)] + keys[-1:]
        yield clip['name'], [(t, matrices(rig, clip['name'], t), clip['loop'] == 'hold' and t == keys[-1]) for t in times]


def clipped(subject, window):
    """Sutherland-Hodgman: the part of convex polygon subject inside convex counter-clockwise polygon window."""
    for a, b in zip(window, np.roll(window, -1, 0)):
        side = (b - a)[0] * (subject[:, 1] - a[1]) - (b - a)[1] * (subject[:, 0] - a[0])
        kept = []
        for k in range(len(subject)):
            if (side[k - 1] >= 0) != (side[k] >= 0):
                kept.append(subject[k - 1] + side[k - 1] / (side[k - 1] - side[k]) * (subject[k] - subject[k - 1]))
            if side[k] >= 0:
                kept.append(subject[k])
        subject = np.array(kept)
        if not len(subject):
            break
    return subject


def area(polygon):
    x, y = np.asarray(polygon).T
    return (x @ np.roll(y, -1) - y @ np.roll(x, -1)) / 2


def near(values, reach):
    """Every pair of indices, lower first, whose values differ by less than reach."""
    order = np.argsort(values)
    counts = np.searchsorted(values[order], values[order] + reach) - np.arange(len(order)) - 1
    first = np.repeat(np.arange(len(order)), counts)
    second = first + 1 + np.arange(counts.sum()) - np.repeat(np.cumsum(counts) - counts, counts)
    return np.minimum(order[first], order[second]), np.maximum(order[first], order[second])


class Body:
    def __init__(self, cubes):
        self.cubes = cubes
        self.bones = sorted({cube['bone'] for cube in cubes})
        self.of = np.array([self.bones.index(cube['bone']) for cube in cubes])
        stacked = lambda key: np.array([cube[key] for cube in cubes])
        self.pivot, self.scale, self.low, self.high = stacked('pivot'), stacked('scale'), stacked('low'), stacked('high')
        self.rotation, self.origin = stacked('rotation'), stacked('origin')
        self.solid = np.all(self.high - self.low > 1e-6, axis=1)
        self.faces = [(i, side) for i, cube in enumerate(cubes) for side in cube['faces']]
        self.owners = np.array([i for i, _ in self.faces])
        self.corners = np.array([cubes[i]['faces'][side] for i, side in self.faces])
        self.overlaps = {}

    def coplanar(self, matrices):
        """The pairs of same-facing visible faces of different cubes that share a plane in this pose."""
        bones = np.array([matrices[bone] for bone in self.bones])
        inverse = np.linalg.inv(bones)
        placed = self.of[self.owners]
        stack = bones[placed]
        world = np.einsum('fij,fkj->fki', stack[:, :3, :3], self.corners) + stack[:, None, :3, 3]
        normals = np.cross(world[:, 3] - world[:, 0], world[:, 1] - world[:, 0])
        sizes = np.linalg.norm(normals, axis=1)
        normals = normals / np.maximum(sizes, 1e-12)[:, None]
        centres = world.mean(1)
        owners = self.owners
        first, second = near((normals * centres).sum(1), PLANE)
        low, high = world.min(1), world.max(1)
        shared = np.minimum(high[first], high[second]) - np.maximum(low[first], low[second])
        candidates = (((normals[first] * normals[second]).sum(1) > 1 - 1e-6) & (owners[first] != owners[second])
                      & (abs(((centres[second] - centres[first]) * normals[first]).sum(1)) < PLANE)
                      & (sizes[first] > 1e-9) & (sizes[second] > 1e-9) & ((shared > 1e-3).sum(1) >= 2) & (shared > -PLANE).all(1))
        pairs = set()
        for a, b in zip(first[candidates], second[candidates]):
            # The overlap only depends on where the two bones are relative to each other, which most poses repeat.
            relative = (np.round(inverse[placed[a]] @ bones[placed[b]], 6) + 0.).tobytes()
            if (a, b, relative) not in self.overlaps:
                self.overlaps[a, b, relative] = self.overlap(world[a], world[b], normals[a], inverse[placed[a]])
            samples = self.overlaps[a, b, relative]
            if samples is not None and not self.hidden(inverse, samples @ stack[a, :3, :3].T + stack[a, :3, 3],
                                                       {owners[a], owners[b]}).all():
                pairs.add(tuple(sorted(((self.cubes[owners[a]]['name'], self.faces[a][1]),
                                        (self.cubes[owners[b]]['name'], self.faces[b][1])))))
        return pairs

    @staticmethod
    def overlap(face, other, normal, inverse):
        """Points spread over where other covers face, just in front of it and in face's bone, or None."""
        origin, u = face[0], face[1] - face[0]
        u /= np.linalg.norm(u)
        v = np.cross(normal, u)
        flat = [(p - origin) @ np.array([u, v]).T for p in (face, other)]
        flat = [f[::-1] if area(f) < 0 else f for f in flat]
        overlap = clipped(flat[1], flat[0])
        if len(overlap) < 3 or area(overlap) < AREA:
            return None
        centre = overlap.mean(0)
        samples = np.array([centre, *(centre + .8 * (overlap - centre))]) @ np.array([u, v]) + origin + .01 * normal
        return samples @ inverse[:3, :3].T + inverse[:3, 3]

    def hidden(self, inverse, points, exempt):
        """Whether each point lies inside a solid cube other than the exempt ones, given each bone's inverse matrix."""
        stack = inverse[self.of]
        rig = np.einsum('cij,kj->kci', stack[:, :3, :3], points) + stack[:, :3, 3]
        native = (rig - self.pivot) / self.scale[:, None] + 8
        local = np.einsum('cji,kcj->kci', self.rotation, native - self.origin) + self.origin
        inside = np.all((local > self.low + 1e-4) & (local < self.high - 1e-4), axis=2) & self.solid
        inside[:, list(exempt)] = False
        return inside.any(1)


def flicker(name):
    """Pairs of same-facing visible faces of different cubes that keep a plane, each with the first pose it happens in."""
    rig, cubes = drawn(name)
    body = Body(cubes)
    found = {}
    for clip, samples in poses(rig):
        previous = set()
        for time, matrices, lasting in samples:
            current = body.coplanar(matrices)
            for key in current if lasting else current & previous:
                found.setdefault(key, (clip, time))
            previous = current
    return found


class RigSurfacesTest(unittest.TestCase):
    def test_zombies_rigs_have_no_coplanar_faces_between_cubes(self):
        for name in ZOMBIES:
            with self.subTest(rig=name):
                found = flicker(name)
                self.assertEqual({}, found, '\n'.join(f'{a[0]} {a[1]} / {b[0]} {b[1]} at {clip} {time}'
                                                       for (a, b), (clip, time) in sorted(found.items())))


if __name__ == '__main__':
    unittest.main()
