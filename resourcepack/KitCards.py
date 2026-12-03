"""Generate the three lobby kit screens. portraits.png holds the accepted 50 by 54 pixel portraits."""
import json
from pathlib import Path

import yaml
from PIL import Image, ImageDraw

from AssetFiles import save_sprite, write_json

ROOT = Path(__file__).resolve().parent
ASSETS = ROOT / 'src/assets/blockcraft'
TEXTURES = ASSETS / 'textures/font/kits'
FONTS = ASSETS / 'font/kits'
RESOURCES = ROOT.parent / 'paper/api/src/main/resources'
GAMES = ('SkyWars', 'QuickSG', 'EnderGames')
# These are sprite coordinates in portraits.png. The server orders and prices kits from its own catalog.
PORTRAITS = {
    'skywars.kit.': 'standard bauarbeiter bogenschuetze ritter enderman bomber fischer heiler',
    'qsg.kit.': 'starter bow hearts chain diamond',
    'endergames.kit.': 'barbar bogenschuetze enderman bomber holzfaeller jaeger vampir kaenguru spinne '
                       'stomper skorpion thor teleporter berserker angsthase suppenmeister tracker',
}
INK = '#18212b'
CREAM = '#fff1cb'
AMBER = '#ffd57b'
MINT = '#97e2ad'
PURPLE = ('#41405c', '#9e99b2', '#292839', '#312f47', '#5e5a72', '#fff0cf')
TEAL = ('#426573', '#95b3a5', '#233c49', '#1a303d', '#344f5c', '#fff0c3')
OVERHANG = 15


def bitmap_font(path, tiny=False):
    chars = {}
    for provider in json.loads((ASSETS / 'font' / path).read_text())['providers']:
        if provider['type'] != 'bitmap':
            continue
        rows = provider['chars']
        sheet = Image.open(ASSETS / 'textures' / provider['file'].split(':')[1]).convert('RGBA')
        w, h = sheet.width // len(rows[0]), sheet.height // len(rows)
        for row, line in enumerate(rows):
            for col, char in enumerate(line):
                if char in ('\0', ' '):
                    continue
                mask = sheet.crop((col*w, row*h, (col+1)*w, (row+1)*h)).getchannel('A')
                box = mask.getbbox()
                if box:
                    offset = box[1] if tiny else 7 - provider['ascent'] + box[1]
                    chars[char] = (mask.crop(box), offset)
    return chars


BODY = bitmap_font('text.json')
SMALL = bitmap_font('label_wide_0.json', True)


def label(im, x, y, value, color, *, small=False, centered=False):
    font = SMALL if small else BODY
    if small:
        value = value.upper().replace('ẞ', 'SS')
    if centered:
        x -= (sum(font[c][0].width + 1 if c in font else 4 for c in value) - 1) // 2
    for char in value:
        if char in font:
            mask, dy = font[char]
            im.paste(color, (x, y+dy, x+mask.width, y+dy+mask.height), mask)
            x += mask.width + 1
        else:
            x += 4


def bevel(d, box, mid, light, shadow):
    x, y, r, b = box
    d.rectangle(box, fill=INK)
    d.rectangle((x+1, y+1, r-1, b-1), fill=mid)
    d.line([(x+1, b-2), (x+1, y+1), (r-2, y+1)], fill=light)
    d.line([(x+2, b-1), (r-1, b-1), (r-1, y+2)], fill=shadow)


def coin(d, x, y):
    d.rectangle((x+1, y, x+4, y+6), fill='#50381f')
    d.rectangle((x, y+1, x+5, y+5), fill='#50381f')
    d.rectangle((x+1, y+1, x+4, y+5), fill='#f0b34e')
    d.line((x+1, y+1, x+3, y+1), fill='#fff0a2')
    d.line((x+2, y+2, x+2, y+4), fill='#ffdc78')


def frame(rows, header, inventory, palette):
    face, light, shade, well, edge, bright = palette
    height = 114 + rows * 18
    im = Image.new('RGBA', (176, height + OVERHANG))
    d = ImageDraw.Draw(im)
    y = OVERHANG
    bevel(d, (0, y, 175, y+height-1), face, light, shade)
    d.line((2, y+2, 173, y+2), fill=edge)
    bevel(d, (4, y+12, 171, y+18+rows*18), well, shade, edge)
    first = y + 30 + rows*18
    bevel(d, (4, first-3, 171, first+54), shade, well, edge)
    bevel(d, (4, first+55, 171, first+78), shade, well, edge)
    for row in range(4):
        top = first + (58 if row == 3 else 18*row)
        for col in range(9):
            x = 7 + 18*col
            bevel(d, (x, top, x+17, top+17), well, shade, edge)
    label(im, 9, first-10, inventory, bright, small=True)
    end = 12 + len(inventory)*4
    d.line((end, first-7, 166, first-7), fill=shade)
    d.line((end, first-6, 166, first-6), fill=edge)
    plaque = max(85, 23 + sum(BODY[c][0].width+1 if c in BODY else 4 for c in header))
    x = (176-plaque)//2
    for left, right in ((17, x-2), (x+plaque+2, 158)):
        bevel(d, (left, y+3, right, y+8), edge, light, shade)
    d.rectangle((x+3, 4, x+plaque+2, 19), fill=INK)
    bevel(d, (x, 1, x+plaque-1, 17), face, light, shade)
    bevel(d, (x+3, 3, x+plaque-4, 14), well, edge, shade)
    label(im, 88, 5, header, bright, centered=True)
    for pin in (x+5, x+plaque-8):
        d.point((pin, 8), fill=AMBER)
    for x, top in ((4, y+4), (169, y+4), (4, y+height-5), (169, y+height-5)):
        d.rectangle((x, top, x+2, top+2), fill=shade)
        d.line((x, top, x+1, top), fill=light)
    return im


def confirmation(words, affordable):
    im = frame(6, words['confirm'], words['inventory'], TEAL)
    d = ImageDraw.Draw(im)
    y = OVERHANG + 17
    bevel(d, (7, y, 168, y+69), '#293e4b', '#719092', '#1c2b36')
    bevel(d, (9, y+3, 62, y+60), '#30424d', '#c2ad80', '#1e303a')
    label(im, 66, y+19, words['price'], '#b6c8c0', small=True)
    coin(d, 66, y+28)
    label(im, 66, y+41, words['remaining' if affordable else 'missing'], '#b6c8c0', small=True)
    coin(d, 66, y+50)
    bevel(d, (7, y+72, 78, y+89), '#475663', '#82939b', '#293840')
    label(im, 43, y+77, words['cancel'], CREAM, centered=True)
    bevel(d, (97, y+72, 168, y+89), *(
        ('#416b59', '#92bc99', '#293840') if affordable else ('#4c4650', '#7e7076', '#33313b')))
    label(im, 133, y+77, words['buy' if affordable else 'blocked'], CREAM, centered=True, small=not affordable)
    bevel(d, (80, y+91, 150, y+107), TEAL[3], TEAL[4], TEAL[2])
    coin(d, 84, y+96)
    return im


def state(words, index):
    im = Image.new('RGBA', (54, 36))
    d = ImageDraw.Draw(im)
    bevel(d, (0, 0, 53, 35), '#343a4b', '#8b8b9b', '#222733')
    if index == 0:
        d.rectangle((0, 0, 53, 35), outline='#a0e3ab')
        d.line([(4, 30), (6, 32), (10, 27)], fill=MINT, width=2)
        label(im, 13, 27, words['equipped'], MINT, small=True)
    elif index == 1:
        d.polygon([(7, 27), (10, 30), (7, 33), (4, 30)], fill='#cad9f4')
        d.point((6, 29), fill='white')
        label(im, 13, 27, words['owned'], '#cad9f4', small=True)
    else:
        coin(d, 4, 27)
    return im


def controls(paged, previous, following):
    im = Image.new('RGBA', (54, 36))
    d = ImageDraw.Draw(im)
    bevel(d, (0, 0, 53, 35), '#333348', '#817d96', '#242536')
    coin(d, 4, 6)
    d.line((38, 3, 38, 14), fill='#59566b')
    d.line((42, 5, 48, 11), fill='#dfcbb5', width=2)
    d.line((48, 5, 42, 11), fill='#dfcbb5', width=2)
    d.line((3, 17, 50, 17), fill='#555469')
    if paged:
        for x, enabled, right in ((9, previous, False), (45, following, True)):
            bevel(d, (x-6, 20, x+6, 32), '#424157', '#757087', '#282838')
            for i in range(4):
                xx = x+i-1 if right else x+1-i
                d.line((xx, 23+i, xx, 29-i), fill=CREAM if enabled else '#696679')
    return im


def sheet(name, images, cols):
    w, h = images[0].size
    atlas = Image.new('RGBA', (cols*w, ((len(images)+cols-1)//cols)*h))
    for index, image in enumerate(images):
        atlas.paste(image, ((index%cols)*w, (index//cols)*h))
    save_sprite(TEXTURES / f'{name}.png', atlas)


def provider(name, codes, cols, height, y):
    chars = ''.join(chr(0xe000+i) for i in codes)
    lines = [chars[start:start+cols].ljust(cols, '\0') for start in range(0, len(chars), cols)]
    return dict(type='bitmap', file=f'blockcraft:font/kits/{name}.png', height=height, ascent=13-y, chars=lines)


def font(name, providers):
    write_json(FONTS / f'{name}.json', {'providers': providers}, compact=True)


def narrow_letters():
    # Keep one copy of each consecutive identical pixel column, as in the compact study's long card titles.
    chars = list(BODY)
    images, advances = [], {}
    for char in chars:
        mask, offset = BODY[char]
        glyph = Image.new('RGBA', (10, 12))
        previous = None
        width = 0
        for column in range(mask.width):
            stripe = mask.crop((column, 0, column+1, mask.height))
            pixels = stripe.tobytes()
            if pixels != previous:
                glyph.paste('white', (width, 2+offset, width+1, 2+offset+mask.height), stripe)
                width += 1
            previous = pixels
        images.append(glyph)
        advances[str(ord(char))] = width+1
    sheet('narrow', images, 16)
    lines = [''.join(chars[i:i+16]).ljust(16, '\0') for i in range(0, len(chars), 16)]
    return advances, lines


def generate():
    FONTS.mkdir(exist_ok=True, parents=True)
    words = [yaml.safe_load((RESOURCES / path).read_text())['compact-kits']['art']
             for path in ('messages.yml', 'messages.en.yml')]
    providers = []
    for tier, rows in enumerate((2, 4, 6)):
        frames = [frame(rows, game+'  KITS', lang['inventory'], PURPLE) for game in GAMES for lang in words]
        name = f'frame_{rows}'
        sheet(name, frames, 3)
        providers.append(provider(name, [g*6+l*3+tier for g in range(3) for l in range(2)], 3, frames[0].height, -OVERHANG))
    quotes = [confirmation(lang, affordable) for lang in words for affordable in (True, False)]
    sheet('quote', quotes, 2)
    providers.append(provider('quote', range(32, 36), 2, quotes[0].height, -OVERHANG))
    keys = [prefix+key for prefix, names in PORTRAITS.items() for key in names.split()]
    with Image.open(TEXTURES / 'portraits.png') as portraits:
        assert portraits.size == (300, 54*((len(keys)+5)//6))
    states = [state(lang, index) for lang in words for index in range(3)]
    sheet('states', states, 3)
    buttons = [controls(False, False, False), controls(True, False, True),
               controls(True, True, True), controls(True, True, False)]
    sheet('controls', buttons, 4)
    for row in range(3):
        y = 17 + 36*row
        # A browse card uses the middle 18 pixels of the same portrait shown in full on its quote.
        cropped = provider('portraits', range(256+32*row, 256+32*row+len(keys)), 6, 18, y+1)
        cropped['chars'] = [line for middle in cropped['chars'] for line in ('\0'*6, middle, '\0'*6)]
        providers.append(cropped)
        providers.append(provider('states', range(512+8*row, 518+8*row), 3, 36, y))
        providers.append(provider('controls', range(544+4*row, 548+4*row), 4, 36, y))
    providers.append(provider('portraits', range(384, 384+len(keys)), 6, 54, 22))
    font('screen', providers)

    widths, lines = narrow_letters()
    for y in (36, 72, 108):
        font(f'narrow_{y}', [dict(type='space', advances={' ': 3}),
                             dict(type='bitmap', file='blockcraft:font/kits/narrow.png', height=12,
                                  ascent=15-y, chars=lines)])
    for kind, source, positions in (
            ('body', 'text', (23, 36, 40, 44, 67, 72, 76, 108, 112)),
            ('small', 'label_wide_0', (23, 41, 44, 59, 77, 80, 95, 113, 116))):
        original = json.loads((ASSETS / f'font/{source}.json').read_text())['providers']
        for y in positions:
            font(f'{kind}_{y}', [dict(p, ascent=13-y+(p['ascent']-7 if kind == 'body' else 0))
                                 if p['type'] == 'bitmap' else p for p in original if p['type'] != 'reference'])
    glyphs = {key: i for i, key in enumerate(keys)} | widths
    (RESOURCES / 'kit-glyphs.properties').write_text(''.join(f'{key}={value}\n' for key, value in glyphs.items()))


if __name__ == '__main__':
    generate()
