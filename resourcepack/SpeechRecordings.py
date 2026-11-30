"""Render checked-in faction speech; with --key-file, record new takes through ElevenLabs first.

audio/voices.json names the model and the ElevenLabs voice of each role. Each line keeps the first take, counting up
from its manifest seed, that fits its speech window once its silence is trimmed. A line is recorded when its text
changed or its manifest has no recording hash, so clearing the hash and raising the seed records another take. The
text is the caption from Sternenfront's messages.yml; the manifest's direction is an audio tag that shapes the delivery
and is never shown, and its optional spoken text replaces the caption for the voice, to spell out a pronunciation.
"""
import argparse
import hashlib
import json
import math
import subprocess
import tempfile
import urllib.error
import urllib.request
import wave
from pathlib import Path

import yaml

HERE = Path(__file__).parent
ROOT = HERE / "src/assets/blockcraft"
MESSAGES = HERE.parent / "paper/sternenfront/src/main/resources/messages.yml"
VOICES = HERE / "audio/voices.json"
API = "https://api.elevenlabs.io"
RATE = 24000
TAKES = 3
TRIM = ("silenceremove=start_periods=1:start_threshold=-45dB:start_silence=0.03,areverse,"
        "silenceremove=start_periods=1:start_threshold=-45dB:start_silence=0.06,areverse")


def message(messages, key):
    for part in key.split("."):
        messages = messages[part]
    return messages


def seconds(path):
    with wave.open(str(path), "rb") as speech:
        return speech.getnframes() / speech.getframerate()


def generate(sources, group, root, budget, infantry=False):
    manifest = json.loads((sources / "sources.json").read_text())
    roles = json.loads(VOICES.read_text())["roles"]
    radio = json.loads((HERE / "audio/radio-filter.json").read_text())
    messages = yaml.safe_load(MESSAGES.read_text())
    output = root / "sounds/sternenfront"
    output.mkdir(parents=True, exist_ok=True)
    events = {}
    for name, source in manifest[group].items():
        path = sources / f"{name}.wav"
        if hashlib.sha256(path.read_bytes()).hexdigest() != source["sha256"]:
            raise ValueError(f"Speech source checksum mismatch: {path}")
        text = message(messages, source["message"])
        if hashlib.sha256(text.encode()).hexdigest() != source["text_sha256"]:
            raise ValueError(f"Speech text changed; record a new take with --key-file: {source['message']}")
        duration = seconds(path)
        if duration > budget or math.ceil(duration * 20) != source["duration_ticks"]:
            raise ValueError(f"Speech exceeds its timing budget or manifest duration: {path}")
        role = roles[manifest["voices"][source["faction"]]]
        character = ",".join(role["filter"]) or "anull"
        if infantry:
            graph = (f"[0:a]{character},loudnorm=I=-20:TP=-3:LRA=7,aresample=22050,"
                     "afade=t=in:d=0.008,areverse,afade=t=in:d=0.02,areverse[out]")
        else:
            graph = (f"[0:a]{character},{','.join(radio['voice'])},loudnorm=I=-18:TP=-4:LRA=7,aresample=22050[voice];"
                     f"{','.join(radio['static'])}[static];[voice][static]amix=inputs=2:duration=first:normalize=0,"
                     "afade=t=in:d=0.012,areverse,afade=t=in:d=0.02,areverse[out]")
        sound = source["sound"]
        subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", str(path), "-filter_complex", graph, "-map", "[out]",
                        "-ar", "22050", "-ac", "1", "-c:a", "libvorbis", "-q:a", "4",
                        "-map_metadata", "-1", "-metadata", "artist=BlockcraftMC; ElevenLabs (synthetic voice)",
                        "-metadata", f"comment=Original German text; ElevenLabs voice {role['voice']}",
                        "-fflags", "+bitexact", "-flags:a", "+bitexact", str(output / f"{sound}.ogg")], check=True)
        entry = {"name": f"blockcraft:sternenfront/{sound}"}
        if infantry:
            entry["attenuation_distance"] = 24
        events.setdefault(source["event"], {"sounds": []})["sounds"].append(entry)
        print(f"{sound}: {duration:.2f}s")
    return events


def call(api_key, path, body):
    request = urllib.request.Request(API + path, data=json.dumps(body).encode(),
                                     headers={"xi-api-key": api_key, "Content-Type": "application/json"})
    try:
        with urllib.request.urlopen(request, timeout=120) as response:
            return response.read()
    except urllib.error.HTTPError as failure:
        raise RuntimeError(f"ElevenLabs {path.split('?')[0]}: {failure.code} {failure.read().decode()}") from None


def take(api_key, voices, role, text, direction, seed, path):
    body = {"text": f"{direction} {text}".strip(), "model_id": voices["model"], "language_code": "de",
            "voice_settings": role["settings"], "seed": seed}
    pcm = call(api_key, f"/v1/text-to-speech/{role['voice_id']}?output_format=pcm_{RATE}", body)
    with tempfile.TemporaryDirectory() as scratch:
        raw = Path(scratch) / "raw.wav"
        with wave.open(str(raw), "wb") as out:
            out.setnchannels(1)
            out.setsampwidth(2)
            out.setframerate(RATE)
            out.writeframes(pcm)
        subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", str(raw), "-af", TRIM, "-ar", str(RATE), "-ac", "1",
                        "-c:a", "pcm_s16le", "-map_metadata", "-1", "-fflags", "+bitexact", "-flags:a", "+bitexact",
                        str(path)], check=True)


def record(sources, group, budget, api_key, which):
    voices = json.loads(VOICES.read_text())
    manifest = json.loads((sources / "sources.json").read_text())
    messages = yaml.safe_load(MESSAGES.read_text())
    for name, source in manifest[group].items():
        text = message(messages, source["message"])
        text_hash = hashlib.sha256(text.encode()).hexdigest()
        if which == "changed" and source["text_sha256"] == text_hash and source["sha256"]:
            continue
        role = voices["roles"][manifest["voices"][source["faction"]]]
        path = sources / f"{name}.wav"
        first = source["seed"] or 1
        for seed in range(first, first + TAKES):
            take(api_key, voices, role, source.get("spoken", text), source["direction"], seed, path)
            duration = seconds(path)
            print(f"{name} seed {seed}: {duration:.2f}s")
            if duration <= budget:
                break
        else:
            raise ValueError(f"No take of {name} fits {budget}s; shorten the line")
        source.update(seed=seed, duration_ticks=math.ceil(duration * 20),
                      sha256=hashlib.sha256(path.read_bytes()).hexdigest(), text_sha256=text_hash)
        (sources / "sources.json").write_text(json.dumps(manifest, indent=2, ensure_ascii=False) + "\n")


def main(sources, group, budget, infantry=False):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--key-file", type=Path, help="an ElevenLabs API key in a file, to record new takes first")
    parser.add_argument("--record", choices=("changed", "all"), default="changed",
                        help="with --key-file, record only lines whose text changed, or every line")
    args = parser.parse_args()
    if args.key_file:
        record(sources, group, budget, args.key_file.read_text().strip(), args.record)
    definitions = ROOT / "sounds.json"
    entries = json.loads(definitions.read_text())
    entries.update(generate(sources, group, ROOT, budget, infantry))
    definitions.write_text(json.dumps(entries, indent=2) + "\n")
