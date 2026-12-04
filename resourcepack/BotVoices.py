# /// script
# requires-python = ">=3.11"
# dependencies = ["pyyaml>=6"]
# ///
"""Regenerate faction infantry variants from checked-in WAVs, or record new takes with --key-file."""
from pathlib import Path

import SpeechRecordings

SOURCES = Path(__file__).parent / "audio/bots"


def generate(root):
    return SpeechRecordings.generate(SOURCES, "calls", root, 2.5, infantry=True)


if __name__ == "__main__":
    SpeechRecordings.main(SOURCES, "calls", 2.5, infantry=True)
