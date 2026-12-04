"""Draw the shared profile book and its statistics pages at native inventory resolution."""
import json

from PIL import Image, ImageDraw

from AssetFiles import save_sprite, write_json
from NavigatorArt import ROOT, INK, bevel

TEXTURES = ROOT / 'textures/font/profile'
FONTS = ROOT / 'font/profile'
PAPER = ('#e2cda5', '#fff1d2', '#ac916b')
ENAMEL = ('#415e58', '#90a798', '#293f3c')
ICONS = {
    'stats': (('#b1e6e1', '#6fadb2', '#42798a'), (
        '...........', '........oho', '........omo', '....oho.omo', '....omo.omo', 'oho.omo.omo',
        'omo.omo.omo', 'omo.omo.omo', 'oll.oll.oll', 'ooooooooooo')),
    'awards': (('#ffe29a', '#dba859', '#9d623c'), (
        '..oommmoo..', 'oohhhhhhhoo', 'omohhhhhomo', 'olommmomolo', '.oommmmoo..',
        '...ommmo...', '....omo....', '....oho....', '...ohmmo...', '..olllmmo..', '..ooooooo..')),
    'level': (('#ebdcff', '#b9a2da', '#74659b'), (
        '.....o.....', '....oho....', '....oho....', '...ohmmo...', 'ooohhmmmooo',
        'ohhhmmmmmlo', '.olmmmlllo.', '..ohmmllo..', '..ohllmlo..', '.ommooollo.', '.ooo...ooo.')),
    'settings': (('#e5e3d8', '#b1bec0', '#70878e'), (
        '....ooo....', '.oo.omo.oo.', '.ohooloolo.', '..ommhhmo..', 'oohhloohmoo',
        'omhmo.olmmo', 'oolmooolloo', '..ommlmmo..', '.omooloolo.', '.oo.olo.oo.', '....ooo....')),
    'coin': (('#ffe4a0', '#e5b34e', '#a97439'), (
        '...ooooo...', '..ohhhhmo..', '.ohhmmmllo.', '.ohmmlmmlo.', '.ohmhommlo.', '.ohmhommlo.',
        '.ohmmlmmlo.', '.olmmmmllo.', '..olllloo..', '...ooooo...')),
}


def icon(draw, x, y, kind):
    colours, pixels = ICONS[kind]
    palette = dict(zip('ohml', (INK, *colours)))
    for dy, row in enumerate(pixels):
        for dx, colour in enumerate(row):
            if colour != '.':
                draw.point((x + dx, y + dy), fill=palette[colour])


def panel(reference):
    image = Image.new('RGBA', (176, 232))
    image.paste(reference.crop((0, 0, 176, 21)), (0, 0))
    image.paste(reference.crop((0, 69, 176, 70)).resize((176, 120)), (0, 21))
    image.paste(reference.crop((0, 69, 176, 160)), (0, 141))
    return image


def passport(reference):
    image = panel(reference)
    d = ImageDraw.Draw(image)
    bevel(d, (4, 21, 168, 117), '#584238', '#b8976b', '#372e30')
    d.rectangle((7, 24, 78, 116), fill='#8d704f', outline='#302e2e')
    d.rectangle((8, 23, 76, 113), fill='#bc9e70', outline='#816748')
    d.rectangle((9, 23, 74, 111), fill='#dcc69a', outline='#e9d8b5')
    d.line((72, 25, 72, 109), fill='#c9b183')
    d.rectangle((79, 23, 168, 116), fill='#ad8d65', outline='#302e2e')
    d.rectangle((81, 24, 166, 114), fill='#d3bd93')
    for x, colour in enumerate(('#b19b7a', '#8d775d', '#554838', '#443e35', '#907a5c', '#aa9472'), 75):
        d.line((x, 25, x, 112), fill=colour)
    for y in range(27, 113, 8):
        d.line((77, y, 78, y + 1), fill='#c5a77e')

    # The vanilla skull in slot 1 is centred at (34, 36.5).
    d.rectangle((19, 25, 50, 50), fill='#b09a70')
    bevel(d, (18, 24, 32, 25), '#c9b89a', '#fff1d2', '#ac9167')
    bevel(d, (20, 26, 28, 21), '#59716a', '#394e4c', '#c3c4a4')
    for x, y in ((22, 28), (45, 28), (22, 44), (45, 44)):
        d.point((x, y), fill='#94ab92')
    d.polygon([(43, 47), (46, 45), (50, 46), (52, 49), (52, 52), (49, 55), (46, 54), (43, 52)], fill='#83483e')
    d.polygon([(44, 48), (47, 47), (50, 48), (51, 50), (49, 52), (46, 53), (44, 51)], fill='#bc6550')
    d.line((45, 50, 47, 52, 50, 48), fill='#f3bb83')
    for y in (32, 36, 40):
        d.line((56, y, 66 - y % 3, y), fill='#b3966e')
    d.line((12, 73, 69, 73), fill='#b49870')
    d.line((12, 74, 67, 74), fill='#f4e3bf')
    icon(d, 12, 87, 'level')
    icon(d, 12, 100, 'coin')

    for row, kind in enumerate(('level', 'stats', 'awards', 'settings')):
        y = 27 + row * 18
        bevel(d, (80, y, 89, 17), '#e2cda5', '#fff0cf', '#ad906a')
        icon(d, 84, y + 3, kind)
    bevel(d, (80, 99, 89, 17), '#45635b', '#a9bca1', '#30483d')
    bevel(d, (7, 117, 162, 18), '#453b36', '#8d795f', '#372f2d')
    return image


def stats(reference, detail):
    image = panel(reference)
    d = ImageDraw.Draw(image)
    bevel(d, (4, 21, 168, 117), '#635043', '#ae926c', '#342c2c')
    bevel(d, (6, 24, 164, 92), '#a48d6b', '#dbc59e', '#6f604d')
    if detail:
        bevel(d, (7, 27, 161, 17), *ENAMEL)
        d.line((25, 30, 25, 40), fill='#839788')
        for y in (45, 81):
            for x in (7, 61, 115):
                bevel(d, (x, y, 53, 35), *PAPER)
                d.line((x + 7, y + 14, x + 45, y + 14), fill='#bba27a')
                d.line((x + 8, y + 15, x + 44, y + 15), fill='#f3e1bf')
    bevel(d, (7, 117, 107, 17), '#4d423a', '#8d795f', '#372f2d')
    if not detail:
        icon(d, 12, 120, 'awards')
    bevel(d, (115, 117, 53, 17), *ENAMEL)
    d.line([(122, 122), (118, 126), (122, 130)], fill='#ffedc4', width=2)
    d.line((120, 126, 127, 126), fill='#ffedc4', width=2)
    return image


def game_card(columns):
    image = Image.new('RGBA', (columns * 18 - 1, 17))
    d = ImageDraw.Draw(image)
    bevel(d, (0, 0, image.width, image.height), *PAPER)
    d.rectangle((1, 1, 16, 15), fill='#40514f')
    d.line((1, 1, 16, 1), fill='#81978c')
    d.line((17, 2, 17, 14), fill='#927e62')
    return image


def write():
    TEXTURES.mkdir(parents=True, exist_ok=True)
    reference = Image.open(ROOT / 'textures/font/language/de.png').convert('RGBA')
    screens = []

    def sprite(name, image, ascent, chars):
        save_sprite(TEXTURES / f'{name}.png', image)
        screens.append(dict(type='bitmap', file=f'blockcraft:font/profile/{name}.png',
                            height=image.height, ascent=ascent, chars=[chars]))

    sprite('book', passport(reference), 23, '\ue000')
    sprite('games', stats(reference, False), 23, '\ue001')
    sprite('details', stats(reference, True), 23, '\ue002')
    flags = Image.new('RGBA', (36, 12))
    for col, y in enumerate((29, 47)):
        flags.paste(reference.crop((32, y, 50, y + 12)), (col * 18, 0))
    sprite('flags', flags, 23 - 101, '\ue003\ue004')
    for row in range(5):
        widths = (3,) if row % 2 == 0 else (4, 5)
        for width in widths:
            sprite(f'card_{width}', game_card(width), 23 - (27 + 18 * row), chr(0xe010 + 3 * row + width - 3))
    write_json(FONTS / 'screen.json', {'providers': screens}, ensure_ascii=True)

    text = json.loads((ROOT / 'font/text.json').read_text())['providers']
    for y in (32, 50, 62, 65, 68, 77, 86, 90, 102, 104, 122):
        providers = [dict(p, ascent=p['ascent'] + 16 - y) if p['type'] == 'bitmap' else p
                     for p in text if p['type'] != 'reference']
        write_json(FONTS / f'line_{y}.json', {'providers': providers}, compact=True, ensure_ascii=True)


if __name__ == '__main__':
    write()
