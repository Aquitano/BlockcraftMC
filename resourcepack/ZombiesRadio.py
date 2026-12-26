"""Dr. Winter's radio recordings for Zombies' Kammer 7 quest.

Renders the checked-in ElevenLabs takes in audio/zombies through the shared radio filter into the pack. With --key-file
it first records new takes of the spoken lines, which live in the Zombies messages.yml under quest.radio as the chat's
subtitles, so a changed line and its recording cannot drift apart.
"""
import argparse
import json
import subprocess
import urllib.request
from pathlib import Path

import yaml

HERE = Path(__file__).parent
ROOT = HERE / "src/assets/blockcraft"
SOURCES = HERE / "audio/zombies"
OUT = ROOT / "sounds/zombies"
MESSAGES = HERE.parent / "paper/zombies/src/main/resources/messages.yml"
LINES = ("hook", "parts", "descent", "breakout")
NAMESPACE = "zombies.radio.winter."
VOICE = "XrExE9yKIg1WjnnlVkGX"
MODEL = "eleven_multilingual_v2"
SETTINGS = {"stability": 0.4, "similarity_boost": 0.8, "style": 0.35, "use_speaker_boost": True}


def spoken(key):
    return yaml.safe_load(MESSAGES.read_text())["quest"]["radio"][key]


def record(key, api_key):
    body = json.dumps({"text": spoken(key), "model_id": MODEL, "voice_settings": SETTINGS}).encode()
    request = urllib.request.Request(f"https://api.elevenlabs.io/v1/text-to-speech/{VOICE}?output_format=mp3_44100_128",
                                     data=body, headers={"xi-api-key": api_key, "Content-Type": "application/json"})
    with urllib.request.urlopen(request) as response:
        (SOURCES / f"winter_{key}.mp3").write_bytes(response.read())


def render(key, radio):
    duration = float(subprocess.run(["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0",
                                     str(SOURCES / f"winter_{key}.mp3")], check=True, capture_output=True, text=True).stdout)
    voice = ",".join([*radio["voice"], "loudnorm=I=-18:TP=-4:LRA=7", "aresample=22050"])
    graph = (f"[0:a]{voice}[voice];{','.join(radio['static'])}[static];"
             "[voice][static]amix=inputs=2:duration=first:normalize=0,"
             f"afade=t=in:d=0.012,afade=t=out:st={max(0.0, duration - 0.02):.6f}:d=0.02[out]")
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", str(SOURCES / f"winter_{key}.mp3"), "-filter_complex", graph,
                    "-map", "[out]", "-ar", "22050", "-ac", "1", "-c:a", "libvorbis", "-q:a", "3", "-map_metadata", "-1",
                    "-metadata", "artist=BlockcraftMC; ElevenLabs (synthetic voice)",
                    "-metadata", "comment=Original German text; Dr. Winter's radio recordings for Kammer 7",
                    "-fflags", "+bitexact", "-flags:a", "+bitexact", str(OUT / f"radio_winter_{key}.ogg")], check=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--key-file", type=Path, help="an ElevenLabs API key in a file, to record new takes first")
    args = parser.parse_args()
    SOURCES.mkdir(parents=True, exist_ok=True)
    OUT.mkdir(parents=True, exist_ok=True)
    if args.key_file:
        api_key = args.key_file.read_text().strip()
        for key in LINES:
            record(key, api_key)
    radio = json.loads((HERE / "audio/radio-filter.json").read_text())
    events = {}
    for key in LINES:
        render(key, radio)
        events[NAMESPACE + key] = {"sounds": [{"name": f"blockcraft:zombies/radio_winter_{key}", "stream": True}]}
    path = ROOT / "sounds.json"
    entries = json.loads(path.read_text())
    for stale in [key for key in entries if key.startswith(NAMESPACE) and key not in events]:
        del entries[stale]
    entries.update(events)
    path.write_text(json.dumps(entries, indent=2) + "\n")
    print(f"Wrote {len(events)} radio recordings to {OUT}")


if __name__ == "__main__":
    main()
