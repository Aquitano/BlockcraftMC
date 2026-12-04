"""Shared serialization for native Minecraft assets."""
import json
from io import BytesIO
from pathlib import Path
from zlib import compress

from PIL import Image


def write_json(path: Path, value: object, *, compact: bool = False, ensure_ascii: bool = False) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    options = {'separators': (',', ':')} if compact else {'indent': 2}
    path.write_text(json.dumps(value, ensure_ascii=ensure_ascii, **options) + '\n', encoding='utf-8')


def save_sprite(path: Path, image: Image.Image) -> None:
    """Keep the exact sprite colours and pick the encoding that costs least in the distributed ZIP."""
    rgba = image.convert('RGBA')
    opaque = rgba.getchannel('A').getextrema() == (255, 255)
    modes = [rgba.convert('RGB') if opaque else rgba]
    colours = rgba.getcolors(256)
    if colours:
        palette = [colour for count, colour in sorted(colours, key=lambda pair: (pair[1][3], -pair[0], pair[1]))]
        indices = {bytes(colour): i for i, colour in enumerate(palette)}
        pixels = rgba.tobytes()
        indexed = Image.frombytes('P', rgba.size, bytes(indices[pixels[i:i+4]] for i in range(0, len(pixels), 4)))
        indexed.putpalette(bytes(channel for colour in palette for channel in colour[:3]))
        alpha = bytes(colour[3] for colour in palette).rstrip(b'\xff')
        if alpha:
            indexed.info['transparency'] = alpha
        modes.append(indexed)

    encoded = []
    for mode in modes:
        stream = BytesIO()
        mode.save(stream, format='PNG', optimize=True)
        encoded.append(stream.getvalue())
    path.write_bytes(min(encoded, key=lambda data: len(compress(data))))
