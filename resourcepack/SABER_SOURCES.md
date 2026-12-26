# Lightsaber recordings

Attribution is in [CREDITS.md](../CREDITS.md). The source recordings are in `audio/sternenfront`, and `sources.json`
maps each one to its sound events.

| Events | Source files |
| --- | --- |
| Swings | `swing2.mp3`, `swing4.mp3`, `swing7.mp3` |
| Impacts | `hit2.mp3`, `hit3.mp3`, `hit4.mp3` |
| Blade clash and deflection | `strike0.mp3`, `strike1.mp3` |
| Ignition, retraction and hum | `on0.mp3`, `off0.mp3`, `idle1.mp3` |
| Saber throw | `swing2.mp3` |

Run `uv run --no-project SaberRecordings.py` from `resourcepack` with FFmpeg installed to rebuild only the saber
effects. `generateSternenfrontSounds` also imports them. Neither downloads audio, and normal pack builds use the
checked-in Ogg files.
