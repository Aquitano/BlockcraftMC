"""Draw the shared lobby team register at native chest-inventory resolution."""
import json
from pathlib import Path

from PIL import Image, ImageDraw

from AssetFiles import save_sprite, write_json

ROOT = Path('src/assets/blockcraft')
TEXTURES = ROOT / 'textures/font/team_roster'
INK, BRASS, GOLD = '#18202a', '#b48f56', '#f4d797'
FACE, LIGHT, DARK, TRAY, WELL, RIM = '#6a5044', '#d1ac77', '#3d3031', '#534139', '#342c2b', '#786352'
# The order matches TeamRoster.Crest. All sixteen wool dyes can appear on configured BedWars maps.
CRESTS = [
    ('falcon', '#773946', '#bd5260', '#ed7e75', '#ffdbac'),
    ('pine', '#235246', '#398466', '#79b780', '#e7e6a8'),
    ('moon', '#48355f', '#815496', '#bb8bc6', '#ffe6ad'),
    ('sun', '#845a2b', '#c79441', '#edc66d', '#fff1be'),
    ('wave', '#283e70', '#426eae', '#74a6d7', '#d2f0f3'),
    ('fire', '#733e32', '#b3633d', '#ec9b5b', '#ffe7b0'),
    ('trident', '#245d68', '#328793', '#7ac2be', '#ddf4ce'),
    ('flower', '#713c60', '#aa618b', '#df95b5', '#ffe2cb'),
    ('republic', '#344d75', '#497dba', '#8cc3ea', '#e4eff1'),
    ('separatists', '#652f39', '#a64648', '#da7062', '#f9e3b1'),
    ('sun', '#77716b', '#d4cfc5', '#fff9e6', '#ffffff'),
    ('moon', '#24242e', '#3b3b48', '#716a7c', '#d1c9d2'),
    ('falcon', '#69386f', '#a750ac', '#d48ad3', '#f7d8f6'),
    ('trident', '#40434a', '#5a626b', '#8d9496', '#e2e4de'),
    ('wave', '#697178', '#9fa9aa', '#d6d7d0', '#f9f8df'),
    ('wave', '#18274f', '#2c427d', '#697eaf', '#c9d6ef'),
    ('fire', '#4b342a', '#805539', '#b98a5c', '#f1d4ae'),
    ('pine', '#213b2d', '#345941', '#759661', '#c4d8ac'),
]


def box(draw, x, y, w, h, face, light, shade, border=INK):
    draw.rectangle((x, y, x + w - 1, y + h - 1), fill=border)
    draw.rectangle((x + 1, y + 1, x + w - 2, y + h - 2), fill=face)
    draw.line([(x + 1, y + h - 3), (x + 1, y + 1), (x + w - 3, y + 1)], fill=light)
    draw.line([(x + 2, y + h - 2), (x + w - 2, y + h - 2), (x + w - 2, y + 2)], fill=shade)


def panel():
    image = Image.new('RGBA', (176, 178))
    draw = ImageDraw.Draw(image)
    box(draw, 0, 10, 176, 168, FACE, LIGHT, DARK)
    draw.line((3, 13, 172, 13), fill=RIM)
    box(draw, 4, 21, 168, 61, TRAY, WELL, RIM)
    for x in (4, 169):
        draw.rectangle((x, 14, x + 2, 16), fill=INK)
        draw.line((x, 14, x + 1, 14), fill=LIGHT)
        draw.point((x, 15), fill=LIGHT)
    for x in (19, 136):
        box(draw, x, 12, 21, 5, FACE, LIGHT, DARK)
    box(draw, 37, 2, 102, 19, DARK, DARK, INK)
    box(draw, 35, 0, 106, 19, TRAY, LIGHT, DARK)
    box(draw, 38, 2, 100, 14, TRAY, RIM, DARK)
    draw.line((44, 16, 131, 16), fill=BRASS)
    for x in (40, 134):
        draw.point((x, 9), fill=GOLD)
    box(draw, 7, 26, 162, 18, '#57463d', '#a48b6a', '#3e3532')
    box(draw, 4, 91, 168, 59, TRAY, DARK, RIM)
    box(draw, 4, 150, 168, 23, TRAY, DARK, RIM)
    for y in (94, 112, 130, 152):
        for col in range(9):
            box(draw, 7 + col * 18, y, 18, 18, TRAY, WELL, RIM)
    return image


def ticket():
    image = Image.new('RGBA', (162, 18))
    draw = ImageDraw.Draw(image)
    box(draw, 0, 0, 162, 18, '#d7c097', '#f1dfb8', '#967a58', '#3f342e')
    draw.line((25, 2, 25, 15), fill='#b49369')
    draw.line((26, 2, 26, 15), fill='#e8cea7')
    for x in (94, 116):
        for y in (4, 8, 12):
            draw.line((x, y, x, y + 1), fill='#a18a69')
    box(draw, 119, 2, 41, 14, '#413e3a', '#696357', '#302f30')
    return image


def crest(symbol, shade, cloth, light, thread):
    mask = Image.new('1', (15, 15))
    pen = ImageDraw.Draw(mask)
    polygons = {
        'falcon': [(0,2),(4,4),(7,5),(10,4),(10,3),(13,3),(14,5),(11,6),(9,9),(8,13),(6,11),(4,13),(5,9),(1,7),(4,7),(1,5),(4,5)],
        'pine': [(7,0),(11,5),(9,5),(13,9),(10,9),(14,12),(8,12),(8,14),(6,14),(6,12),(0,12),(4,9),(1,9),(5,5),(3,5)],
        'wave': [(0,10),(3,9),(5,5),(7,3),(12,2),(14,4),(11,4),(9,6),(9,8),(11,10),(14,9),(12,12),(8,12),(5,10),(3,12),(0,12)],
        'fire': [(8,0),(10,4),(9,7),(12,5),(14,9),(12,12),(9,14),(5,14),(2,12),(1,8),(4,5),(4,8),(6,6)],
        'trident': [(0,4),(3,1),(3,7),(6,8),(6,3),(5,3),(7,0),(9,3),(8,3),(8,8),(11,7),(11,1),(14,4),(13,4),(13,8),(8,10),(8,14),(6,14),(6,10),(1,8),(1,4)],
    }
    if symbol in polygons:
        pen.polygon(polygons[symbol], fill=1)
        if symbol == 'fire':
            pen.polygon([(7,8),(9,10),(8,12),(6,12),(5,11)], fill=0)
    elif symbol == 'moon':
        pen.ellipse((1,1,13,13), fill=1)
        pen.ellipse((5,-1,15,10), fill=0)
        pen.polygon([(11,2),(12,4),(14,5),(12,6),(11,8),(10,6),(8,5),(10,4)], fill=1)
    elif symbol == 'sun':
        pen.ellipse((3,3,11,11), fill=1)
        pen.rectangle((6,6,8,8), fill=0)
        for line in ((7,0,7,2),(7,12,7,14),(0,7,2,7),(12,7,14,7),(1,1,3,3),(11,11,13,13),(13,1,11,3),(3,11,1,13)):
            pen.line(line, fill=1)
    elif symbol == 'flower':
        for rect in ((5,0,9,6),(9,3,14,8),(8,8,12,13),(2,8,6,13),(0,3,5,8)):
            pen.ellipse(rect, fill=1)
        pen.ellipse((4,4,10,10), fill=1)
        pen.rectangle((6,6,8,8), fill=0)
    elif symbol == 'republic':
        pen.ellipse((0,0,14,14), fill=1)
        pen.ellipse((2,2,12,12), fill=0)
        for x,y in ((7,1),(13,4),(13,10),(7,13),(1,10),(1,4)):
            pen.line((7,7,x,y), fill=1, width=2)
        pen.ellipse((4,4,10,10), fill=1)
        pen.rectangle((6,6,8,8), fill=0)
    else:
        for inset, fill in ((0,1),(2,0),(4,1)):
            lo,hi = inset,14-inset
            pen.polygon([(7,lo),(hi,3+inset//2),(hi,11-inset//2),(7,hi),(lo,11-inset//2),(lo,3+inset//2)], fill=fill)
        for x,y in ((7,0),(14,11),(0,11)):
            pen.line((7,7,x,y), fill=1)
    emblem = Image.new('RGBA', (16, 16))
    emblem.paste(shade, (1, 1, 16, 16), mask)
    emblem.paste(thread, (0, 0, 15, 15), mask)
    image = Image.new('RGBA', (19, 16), shade)
    draw = ImageDraw.Draw(image)
    draw.rectangle((2,0,15,15), fill=cloth)
    for x in (2,15):
        draw.line((x,0,x,14), fill=light)
    image.alpha_composite(emblem.resize((13,13), Image.Resampling.NEAREST), (3,1))
    return image


def arrow(right, enabled):
    image = Image.new('RGBA', (18, 18))
    draw = ImageDraw.Draw(image)
    if enabled:
        box(draw, 0, 0, 18, 18, '#4c504f', '#a99c83', '#323b40')
        draw.polygon([(6,4),(9,4),(14,9),(9,14),(6,14),(11,9)], fill=GOLD)
    else:
        box(draw, 0, 0, 18, 18, '#3a3f44', '#525a5a', '#29323a')
        draw.line([(7,6),(10,9),(7,12)], fill='#686e6c')
    return image if right else image.transpose(Image.Transpose.FLIP_LEFT_RIGHT)


def status(index):
    image = Image.new('RGBA', (7, 7))
    pen = ImageDraw.Draw(image)
    if index == 0:
        pen.line([(0,3),(2,5),(6,1)], fill='#ffdc90', width=2)
    elif index == 1:
        pen.rectangle((1,3,6,6), fill='#cfc8ca')
        pen.line([(2,3),(2,1),(3,0),(4,0),(5,1),(5,3)], fill='#cfc8ca')
        pen.point((4,4), fill='#5b555f')
    else:
        pen.rectangle((3,0,4,6), fill='#b5e7bb')
        pen.rectangle((0,3,6,4), fill='#b5e7bb')
    return image


def write():
    TEXTURES.mkdir(parents=True, exist_ok=True)
    providers = [dict(type='space', advances={' ': 4})]

    def sheet(name, images, positions, first, stride=1):
        w, h = images[0].size
        grid = Image.new('RGBA', (w * len(images), h))
        for i, image in enumerate(images):
            grid.paste(image, (w * i, 0))
        save_sprite(TEXTURES / (name + '.png'), grid)
        for level, y in enumerate(positions):
            chars = ''.join(chr(first + level * stride + i) for i in range(len(images)))
            providers.append(dict(type='bitmap', file='blockcraft:font/team_roster/' + name + '.png',
                                  height=h, ascent=13-y, chars=[chars]))

    frame = panel()
    sheet('heading', [frame.crop((0, 0, 176, 44))], [-10], 0xe000)
    sheet('middle', [frame.crop((0, 44, 176, 62))], [34,52,70,88,106], 0xe010)
    sheet('footer', [frame.crop((0, 80, 176, 178))], [70,106,124], 0xe020)
    sheet('ticket', [ticket()], [35,53,71,89], 0xe030)
    sheet('crests', [crest(*parts) for parts in CRESTS], [36,54,72,90], 0xe040, 32)
    sheet('arrows', [arrow(right, enabled) for right in (False, True) for enabled in (False, True)], [107], 0xe0c0)
    sheet('states', [status(i) for i in range(3)], [40,58,76,94], 0xe0d0, 4)

    # Each line addresses the same native letters in one font, so Minecraft can share its glyph atlas.
    raw = json.loads((ROOT / 'font/text.json').read_text())['providers']
    alphabet = ''.join(chr(c) for c in range(33,127)) + 'äöüÄÖÜß·…'
    for line, y in enumerate((22,40,58,76,94,113,73,109,127)):
        for provider in raw:
            if provider['type'] == 'bitmap':
                chars = [''.join(chr(0xe100 + line*128 + alphabet.index(c)) if c in alphabet else '\0' for c in row)
                         for row in provider['chars']]
                providers.append(dict(provider, ascent=13-y+provider['ascent']-7, chars=chars))
    write_json(ROOT / 'font/team_roster.json', {'providers': providers}, compact=True, ensure_ascii=True)


if __name__ == '__main__':
    write()
