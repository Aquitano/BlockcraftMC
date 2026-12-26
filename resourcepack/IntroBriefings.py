# /// script
# requires-python = ">=3.11"
# dependencies = ["pyyaml>=6"]
# ///
"""Regenerate the German intro from checked-in WAVs, or record new takes with --key-file."""
from pathlib import Path

import SpeechRecordings

SOURCES = Path(__file__).parent / "audio/intro"


def generate(root):
    return SpeechRecordings.generate(SOURCES, "briefings", root, 3.2)


if __name__ == "__main__":
    SpeechRecordings.main(SOURCES, "briefings", 3.2)
