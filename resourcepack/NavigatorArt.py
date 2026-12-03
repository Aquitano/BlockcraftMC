"""Draw the native lobby inventory and its nine-slice tooltip at Minecraft GUI resolution."""
import json
from pathlib import Path

from PIL import Image, ImageDraw

from AssetFiles import save_sprite, write_json

ROOT = Path('src/assets/blockcraft')
TEXTURES = ROOT / 'textures/font/navigator'
FONTS = ROOT / 'font/navigator'
TOOLTIPS = ROOT / 'textures/gui/sprites/tooltip'
OVERHANG = 10

# Coordinates are native inventory pixels. Extruded edges extend outside the clickable face.
INK = '#101b26'
METAL = '#46676e'
SHINE = '#94b8b2'
SHADE = '#263d49'
BRASS = '#d5b47b'


def bevel(draw, box, face, light, dark):
    x, y, w, h = box
    r, b = x + w - 1, y + h - 1
    draw.rectangle((x, y, r, b), fill=INK)
    draw.rectangle((x + 1, y + 1, r - 1, b - 1), fill=face)
    draw.line([(x + 1, b - 2), (x + 1, y + 1), (r - 2, y + 1)], fill=light)
    draw.line([(x + 2, b - 1), (r - 1, b - 1), (r - 1, y + 2)], fill=dark)


def fastener(draw, x, y):
    draw.rectangle((x, y, x + 2, y + 2), fill=SHADE)
    draw.line((x, y, x + 1, y), fill=SHINE)
    draw.point((x, y + 1), fill='#688c8d')


def socket(draw, col, row, face, gleam):
    x, y = 7 + col * 18, OVERHANG + 17 + row * 18
    bevel(draw, (x, y, 18, 18), face, gleam, '#192631')
    draw.line((x + 2, y + 15, x + 15, y + 15), fill='#293744')


def panel(home, preview=False):
    rows = 4 if home else 3
    h = 114 + rows * 18
    image = Image.new('RGBA', (176, h + OVERHANG))
    d = ImageDraw.Draw(image)
    y = OVERHANG
    bevel(d, (0, y, 176, h), METAL, SHINE, '#22313e')
    d.line((2, y + h - 3, 173, y + h - 3), fill='#304755')
    d.line((2, y + 2, 173, y + 2), fill='#6d9290')

    key_rows = 2 if home else 1
    tray_top = y + 10
    tray_bottom = y + 22 + 18 * key_rows
    bevel(d, (5, tray_top, 166, tray_bottom - tray_top + 1), '#293e49', '#263740', '#789b98')
    bevel(d, (36 if home else 55, y + 13, 104 if home else 66, 18 * key_rows + 8),
          '#172a35', '#14232d', '#56777b')
    for side in (0, 1):
        for i in range(3):
            x = 14 + i * 5 if side == 0 else 158 - i * 5
            top = y + 20
            d.line((x, top, x - 3, top + 5), fill='#1b2c37', width=2)
            d.line((x + 1, top, x - 2, top + 5), fill='#537077')
        x = 14 if side == 0 else 156
        d.line((x, tray_bottom - 7, x + 5, tray_bottom - 7), fill=BRASS)

    colours = [('#444153', '#a28ca4'), ('#304a47', '#71a28c'), ('#393e55', '#9786bd'),
               ('#54404c', '#b48f91'), ('#344b54', '#83aab3')]
    for row in range(key_rows):
        for index, col in enumerate(range(2, 7) if home else (3, 5)):
            face, light = colours[(index + row * 2) % len(colours)]
            socket(d, col, row, face, light)

    dock_row = rows - 1
    dock_top = y + 17 + dock_row * 18
    dock_frame_top = dock_top - 3
    divider_y = (tray_bottom + dock_frame_top) // 2
    for left, right in ((11, 40), (135, 164)):
        d.line((left, divider_y, right, divider_y), fill='#2e4b54')
    cols = range(2, 7) if home else range(3, 6)
    bevel(d, (7 + cols.start * 18 - 3, dock_frame_top, len(cols) * 18 + 6, 24),
          '#253944', '#314c55', '#73918e')
    for col in cols:
        socket(d, col, dock_row, '#3f5261', '#80949c')
    if preview:
        socket(d, 8, dock_row, '#4e4167', '#ae9ac3')

    first_slot = y + rows * 18 + 30
    bevel(d, (5, first_slot - 3, 166, 60), '#233944', '#2b414b', '#668785')
    for row in range(4):
        top = first_slot + (58 if row == 3 else row * 18)
        if row == 3:
            bevel(d, (5, top - 2, 166, 22), '#263c46', '#283e49', '#70918f')
        for col in range(9):
            x = 7 + col * 18
            bevel(d, (x, top, 18, 18), '#30464d', '#1d3039', '#567070')
            d.line((x + 2, top + 2, x + 15, top + 2), fill='#2b4048')
    for x in (4, 169):
        fastener(d, x, y + 4)
    for x in (27, 119):
        bevel(d, (x, y + 2, 30, 5), '#4a626a', '#7b9594', '#2c424c')
    # A cast plaque hangs above the top edge of the chest, with a second lip under its face.
    d.rectangle((47, 3, 128, 20), fill='#17252f')
    bevel(d, (45, 0, 86, 19), '#485967', '#b3c5bb', '#263240')
    bevel(d, (48, 2, 80, 14), '#384b55', '#68838a', '#344650')
    d.line((54, 16, 121, 16), fill='#aa8c64')
    for x in (50, 124):
        d.point((x, 9), fill=BRASS)
    return image


def menu_plaques():
    # Each title shares these two ends and repeats the middle up to three times.
    plaque = Image.new('RGBA', (72, 20))
    draw = ImageDraw.Draw(plaque)
    draw.rectangle((2, 3, 69, 19), fill='#17252f')
    bevel(draw, (0, 0, 72, 19), '#485967', '#b3c5bb', '#263240')
    bevel(draw, (3, 5, 66, 14), '#384b55', '#68838a', '#344650')
    draw.line((9, 3, 62, 3), fill='#aa8c64')
    for x in (5, 66):
        draw.point((x, 12), fill=BRASS)

    sheet = Image.new('RGBA', (48, 3 * plaque.height))
    for row, (left, right) in enumerate(((0, 12), (12, 60), (60, 72))):
        sheet.paste(plaque.crop((left, 0, right, plaque.height)), (0, row * plaque.height))
    save_sprite(ROOT / 'textures/font/menu_plaque.png', sheet)
    return dict(type='bitmap', file='blockcraft:font/menu_plaque.png', ascent=16, height=plaque.height,
                chars=['\ue007', '\ue008', '\ue009'])


def write():
    for path in (TEXTURES, FONTS, TOOLTIPS):
        path.mkdir(parents=True, exist_ok=True)
    providers = []
    for name, glyph, home, preview in [('games', 1, True, False), ('preview', 2, True, True),
                                        ('pair', 3, False, False)]:
        image = panel(home, preview)
        image.save(TEXTURES / (name + '.png'))
        providers.append(dict(type='bitmap', file='blockcraft:font/navigator/' + name + '.png',
                              ascent=13 + OVERHANG, height=image.height, chars=[chr(0xe000 + glyph)]))
    Image.new('RGBA', (1, 10), 'white').save(TEXTURES / 'chip.png')
    providers.extend([dict(type='bitmap', file='blockcraft:font/navigator/chip.png', ascent=8, height=10, chars=['\ue005']),
                      dict(type='space', advances={'\ue006': -1}), menu_plaques()])
    write_json(FONTS / 'screen.json', {'providers': providers})
    alphabet = json.loads((ROOT / 'font/label_wide_0.json').read_text())['providers'][1]['chars'][0]
    title = Image.new('RGBA', (10 * len(alphabet), 20))
    for provider in json.loads((ROOT / 'font/text.json').read_text())['providers']:
        if provider['type'] != 'bitmap':
            continue
        rows = provider['chars']
        with Image.open(ROOT / 'textures' / provider['file'].split(':')[1]) as sheet:
            w, h = sheet.width // len(rows[0]), sheet.height // len(rows)
            for row, letters in enumerate(rows):
                for col, letter in enumerate(letters):
                    if letter in alphabet:
                        glyph = sheet.crop((col * w, row * h, (col + 1) * w, (row + 1) * h))
                        title.paste(glyph, (alphabet.index(letter) * 10 + 1, 11 - provider['ascent']))
    title.save(TEXTURES / 'title.png')
    write_json(FONTS / 'title.json', {'providers': [dict(type='space', advances={' ': 5}),
               dict(type='bitmap', file='blockcraft:font/navigator/title.png', ascent=20, height=20, chars=[alphabet])]})

    for part in ('background', 'frame'):
        image = Image.new('RGBA', (100, 100))
        d = ImageDraw.Draw(image)
        if part == 'background':
            d.rectangle((7, 7, 92, 92), fill='#141f2a')
            d.rectangle((9, 9, 90, 90), fill='#242332')
        else:
            d.rectangle((7, 7, 92, 92), outline='#14212a')
            d.rectangle((8, 8, 91, 91), outline='#70898c')
            d.line((10, 9, 89, 9), fill='#a994aa')
            d.line((10, 90, 89, 90), fill='#443c50')
            for x in (8, 89):
                d.line((x, 8, x + 2, 8), fill=BRASS)
        image.save(TOOLTIPS / f'navigator_{part}.png')
        write_json(TOOLTIPS / f'navigator_{part}.png.mcmeta',
                   {'gui': {'scaling': {'type': 'nine_slice', 'width': 100, 'height': 100,
                                        'border': 11, 'stretch_inner': True}}})


if __name__ == '__main__':
    write()
