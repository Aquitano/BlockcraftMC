# Battle audio

Attribution is in [CREDITS.md](../CREDITS.md). The blaster and music sources are in `audio/battlefront/`, listed in
its `sources.json`. Music events set `stream: true`.

`uv run --no-project BattleRecordings.py` regenerates the blaster and music events from the checked-in sources with
FFmpeg. `uv run SternenfrontSounds.py` regenerates all Sternenfront effects, including these recordings. Neither
needs a network connection once its Python dependencies are installed.

Music, including the cantina tune, plays in Minecraft's Music category, so the Music slider controls it apart from
combat effects in the Players category.

## Speech

Infantry calls use the Voice category and play from the bot's position. `bots.voice` in `config.yml` sets range,
volume and cooldowns. Each faction has four variants for each of contact, cover, advance and support. The German lines
are under `bot.voice.kolonien` and `bot.voice.hegemonie` in Sternenfront's `messages.yml`.

The intro briefings name the Republic and the droid army and are on by default. Both fit the 64-tick speech window.
Short intros leave out speech that would be cut off. `intro.audio.briefing: false` turns the briefing off.

Objective radio announces the assault's priority post and the last stand, and reports post captures and losses with
a 20-second cooldown per faction. `radio` in `config.yml` controls the events, speech, captions, volume and timing.
Captions reach players before the pack loads, but speech needs the pack.

The speech uses four ElevenLabs premade voices. `audio/voices.json` holds each role's voice ID, delivery settings and
the FFmpeg filter that shapes it. `audio/intro/sources.json`, `audio/bots/sources.json` and `audio/radio/sources.json`
assign the roles per line. A line's optional `spoken` text replaces its caption for the voice, to fix a
pronunciation such as `Dro-iden`.

From the repository root, these commands render the speech OGG files and their sound events from the checked-in WAVs.
They need Python 3, PyYAML and FFmpeg, and work offline:

```sh
python3 resourcepack/IntroBriefings.py
python3 resourcepack/BotVoices.py
python3 resourcepack/RadioCalls.py
```

They reject a changed message until its recording is replaced. To record new takes, append
`--key-file /path/to/elevenlabs-key`. Lines whose text changed or whose manifest has no `sha256` are recorded, and
`--record all` records every line. A line with no take that fits the speech window fails the run and needs shorter
text. To replace one take, clear its `sha256` and raise its `seed`. Listen to new takes before committing them,
because the run checks only their length.

## Command-post art

`./gradlew :resourcepack:generateBattle` regenerates the projector, faction emblems, shield grids and firing poses.
The firing variants are registered in `PackModel`, so `:paper:api:packOverrides` keeps them. The generator turns off
the client's hand-swap animation on the six blaster carrier materials, so a shot does not lower and raise the weapon.
Minecraft applies this to the whole item definition, so vanilla hoes and other models on those materials also skip
that animation.
