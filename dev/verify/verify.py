#!/usr/bin/env python3
"""Drives a real Minecraft client on an isolated network; see dev/verify/README.md."""
import argparse
import functools
import json
import math
import os
import re
import shutil
import socket
import subprocess
import sys
import threading
import time
import zipfile
from pathlib import Path

import yaml

ROOT = Path(__file__).resolve().parents[2]
PROJECT = os.environ.get("VERIFY_PROJECT", "bcverify")
SHOTS = ROOT / "dev/verify/client-mod/run/screenshots"
PORT = int(os.environ.get("VERIFY_PORT", "25599"))
# The game server under test: sternenfront, story for the story core's example game, zombies or lobby.
GAME = os.environ.get("VERIFY_GAME", "sternenfront")
STACK = ("postgres", "velocity", GAME, "client")
STAR_WARS_GAMES = ("sternenfront", "story")
PLAYER = "Verify"
HQ_MARGIN = 8
MODEL_ABOVE_FEET = 2
HERO_NAMES = {"jedi": "Obi-Wan", "commander": "Captain Rex", "sith": "Count Dooku", "bounty-hunter": "Jango"}
DEFAULT_WINDOW = (960, 540, 2)
COMMON_SCALES = [(960, 540, 2), (1366, 768, 3), (1920, 1080, 4)]
ALL_SCALES = COMMON_SCALES + [(1366, 768, 2), (1920, 1080, 2), (1920, 1080, 3), (2560, 1440, 3), (2560, 1440, 4), (2560, 1440, 6)]


def compose(*args, capture=False, timeout=None):
    env = {key: value for key, value in os.environ.items()
           if key not in ("COMPOSE_FILE", "DB_HOST", "DB_NAME", "DB_USER", "DB_SSL_MODE")}
    if "VERIFY_MAP" in env:
        env["VERIFY_TEMPLATES"] = ",".join(f"/worlds/{name.strip()}" for name in env["VERIFY_MAP"].split(","))
    if GAME not in STAR_WARS_GAMES:
        env.setdefault("VERIFY_PROXY_OVERRIDES", "proxy-plain-overrides.yml")
    # The rig ignores the checkout's .env and the shell's database settings, which may name the production database.
    command = ["docker", "compose", "-p", PROJECT, "--project-directory", str(ROOT), "--env-file", os.devnull,
               "-f", "dev/verify/compose.yml", *args]
    return subprocess.run(command, cwd=ROOT, env=env, check=True, text=True, capture_output=capture, timeout=timeout)


def rcon(command, service=GAME):
    try:
        return compose("exec", "-T", service, "rcon-cli", command, capture=True, timeout=30).stdout.strip()
    except subprocess.CalledProcessError as failure:
        raise RuntimeError(f"rcon on {service} failed for {command!r}: {failure.stderr.strip()}") from failure


def tp(spot):
    """Within the player's world: a round may play in a world of its own, and the console's own `tp` is in the main world."""
    rcon(f"execute at {PLAYER} run tp {PLAYER} {spot}")


class Client:
    def __init__(self, timeout=150):
        self.socket = socket.create_connection(("127.0.0.1", PORT), timeout=timeout)
        self.reader = self.socket.makefile("r", encoding="utf-8")

    def __call__(self, cmd, **fields):
        self.socket.sendall((json.dumps({"cmd": cmd, **fields}) + "\n").encode())
        line = self.reader.readline()
        if not line:
            raise ConnectionError("The client closed the control connection")
        reply = json.loads(line)
        if not reply.pop("ok"):
            raise RuntimeError(f"{cmd}: {reply.get('error')}")
        return reply

    def until(self, what, condition, seconds=60, every=0.5):
        deadline = time.monotonic() + seconds
        while time.monotonic() < deadline:
            value = condition()
            if value:
                return value
            time.sleep(every)
        raise TimeoutError(f"Waited {seconds}s for {what}")


class Run:
    """One scenario's folder: its report, its frames and a contact sheet, so a look at the result costs one image."""

    def __init__(self, scenario):
        self.scenario = scenario
        self.name = f"{time.strftime('%H%M%S')}-{scenario}"
        self.folder = SHOTS / self.name
        self.frames = 0
        self.report = {"scenario": scenario, "folder": str(self.folder)}

    def shot(self, client, label=None):
        label = label or f"{self.frames:03d}"
        self.frames += 1
        client("screenshot", name=f"{self.name}/{label}")
        return str(self.folder / f"{label}.png")

    def finish(self, failure=None):
        if failure is not None:
            self.report["failed"] = f"{type(failure).__name__}: {failure}"
        if self.folder.is_dir():
            frames = sorted(self.folder.glob("*.png"))
            if len(frames) > 1:
                columns = min(4, len(frames))
                sheet = self.folder / "contact.jpg"
                # Frames of several window sizes: rebuilding the filter at each new size would throw away the tiles so far.
                subprocess.run(["ffmpeg", "-v", "error", "-y", "-reinit_filter", "0", "-pattern_type", "glob", "-i", str(self.folder / "*.png"), "-vf",
                                f"scale=480:-2,tile={columns}x{(len(frames) + columns - 1) // columns}", "-frames:v", "1", str(sheet)], check=True)
                self.report["contact_sheet"] = str(sheet)
        else:
            self.folder.mkdir(parents=True)
        (self.folder / "report.json").write_text(json.dumps(self.report, indent=1, ensure_ascii=False))


def wait_for_client(seconds=600):
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        try:
            client = Client()
            client("status")
            return client
        except (OSError, ValueError):
            if not compose("ps", "-q", "--status", "running", "--status", "restarting", "client", capture=True).stdout.strip():
                raise RuntimeError("The client stopped, perhaps on a failed build:\n" + compose("logs", "--no-log-prefix", "--tail", "15", "client", capture=True).stdout)
            time.sleep(2)
    raise TimeoutError("The client never opened its control port")


def join(client, host="velocity:25565"):
    first_join = False

    def connected():
        nonlocal first_join
        status = client("status")
        if status["screen"] in ("TitleScreen", "DisconnectedScreen"):
            first_join = database(f"SELECT NOT EXISTS (SELECT 1 FROM bc_players WHERE name = '{PLAYER}')") == "t"
            client("connect", host=host)
        return status["in_world"]

    def welcome_or_game():
        view = client("screen")
        if view["screen"] == "ContainerScreen":
            names = {slot.get("name", "").removesuffix(" ✓") for slot in view["slots"] if slot["slot"] < 18}
            return view if {"Deutsch", "English"} <= names else None
        if view["screen"] == "MultiButtonDialogScreen" or (not first_join and not view["screen"]):
            return view

    client.until("the world", connected, 300, 3)
    client.until("the network resource pack", lambda: any(pack.startswith("server/") for pack in client("packs")["selected"]), 240)
    view = client.until("the first-join screens or the game", welcome_or_game, 240)
    if view["screen"] == "ContainerScreen":
        active = next(slot for slot in view["slots"] if slot.get("name") in ("Deutsch ✓", "English ✓"))
        client("click", slot=active["slot"])
        client.until("Welcome after the language choice", lambda: client("status")["screen"] == "MultiButtonDialogScreen", 60)
        view = client("screen")
    if view["screen"] == "MultiButtonDialogScreen":
        buttons = view["buttons"]
        start = next((label for label in buttons if "Los geht" in label or "Let's play" in label), None)
        if start is None:
            raise RuntimeError(f"No welcome button in {buttons}")
        client("press", label=start)
        client.until("the welcome screen to close", lambda: not client("status")["screen"], 30)
    rcon(f"op {PLAYER}")
    rcon("gamerule send_command_feedback false")
    return client("status")


def on_field(status):
    return status["in_world"] and status["gamemode"] == "adventure" and status["y"] < 100 and not status["screen"] \
        and status["hotbar"][0]["item"] != "air" and status["hotbar"][8]["item"] != "ender_eye"


def choose_faction(client, faction):
    """Picks a side from the waiting lobby's hotbar item, which is only there before a round starts."""
    hotbar = client("status")["hotbar"]
    slot = next((index for index, item in enumerate(hotbar) if any(label in item.get("name", "")
                for label in ("Fraktion wählen", "Choose faction"))), None)
    if slot is None:
        raise RuntimeError(f"No faction item, so no waiting lobby: `restart` first. Hotbar: {[item.get('name') for item in hotbar]}")
    client("hotbar", slot=slot)
    # Aiming at the scenery in front of the lobby's spawn, the item's click never opens the menu.
    client("look", yaw=client("status")["yaw"], pitch=-60)
    settle(client, 3)
    client("tap", key="use")
    client.until("the faction menu", lambda: client("status")["screen"] == "ContainerScreen", 20, 0.3)
    names = {"Republik": ("Republik", "Republic"), "Separatisten": ("Separatisten", "Separatists")}.get(faction, (faction,))
    choice = next(item for item in client("screen")["slots"] if any(name in item.get("name", "") for name in names))
    client("click", slot=choice["slot"])
    settle(client, 4)
    client("close")


def into_round(client, skip_intro=True, faction=None):
    """From wherever the client is onto the field, with the round's own commands and keys."""
    if not client("status")["in_world"]:
        join(client)
    if faction:
        choose_faction(client, faction)
    if on_field(client("status")):
        return client("status")
    if client("status")["screen"]:
        client("close")
    client("command", text="start")
    client.until("the intro or the field", lambda: client("status")["gamemode"] == "spectator" or on_field(client("status")), 60)
    if skip_intro and client("status")["gamemode"] == "spectator":
        client("hold", key="sneak", ticks=10)
    client.until("the field", lambda: on_field(client("status")), 90)
    return client("status")


def settle(client, ticks=30):
    """Lets the client draw and react: its own clock, since a software renderer may run far below real time."""
    start = client("status")["tick"]
    client.until("the client to tick", lambda: client("status")["tick"] >= start + ticks, 120, 0.2)


def set_window(client, width, height, scale):
    client("window", width=width, height=height)
    client("gui_scale", value=scale)
    settle(client, 8)
    return client("status")


@functools.cache
def running_maps():
    """The maps the game server started with, the main world's first."""
    templates = compose("exec", "-T", GAME, "printenv", "BLOCKCRAFT_WORLD_TEMPLATE", capture=True).stdout.strip()
    return [Path(template.strip()).name for template in templates.split(",")]


def playing_map(client):
    """The map the client stands on. A server with several plays the chosen one as the world <game>:<map>, and its
    waiting lobby and a server with one map are the main world, which is the first."""
    world = client("status").get("dimension", "").partition(":")[2]
    return world if world in running_maps() else running_maps()[0]


def keep_running_map():
    """Recreating the game server without this would put it back on the default map."""
    if "VERIFY_MAP" not in os.environ and compose("ps", "-q", "--status", "running", GAME, capture=True).stdout.strip():
        os.environ["VERIFY_MAP"] = ",".join(running_maps())


@functools.cache
def map_file(name, plugin):
    return yaml.safe_load((ROOT / "worlds" / name / "blockcraft" / plugin / "arena.yml").read_text())


def arena(client):
    return map_file(playing_map(client), "Sternenfront")


def arena_positions(client):
    """Open-ground spots the map's author set: the named views, each headquarters and the first spawn of each post."""
    spots = {key: arena(client)[key] for key in ("overview", "spectator") if key in arena(client)}
    spots.update({f"{faction}_hq": headquarters["spawns"][0] for faction, headquarters in arena(client)["headquarters"].items()})
    spots.update({f"post_{post['key']}": post["spawns"][0] for post in arena(client)["posts"]})
    return spots


def post_spots(client):
    return [spot for key, spot in arena_positions(client).items() if key.startswith("post_")]


def to_enemy(client):
    """Goes from post to post until an enemy is outlined; False if none is near any of them."""
    for spot in post_spots(client):
        tp(f"{spot}")
        settle(client, 8)
        if enemies(client):
            return True
    return False


def as_trooper(client):
    """Back to a class weapon if the last scenario left the player a hero or the champion."""
    if not blaster(client("status")["hotbar"][0]["item"]):
        rcon(f"kill {PLAYER}")
        client.until("the next deployment", lambda: on_field(client("status")) and blaster(client("status")["hotbar"][0]["item"]), 60, 1)


def blaster(item):
    """A class's blaster, which is a light item so that its trigger can be held."""
    return item == "light"


def at_headquarters(client, x, z):
    """Inside or just beside a headquarters of the map being played, whose zone hurts a visitor."""
    return any(west - HQ_MARGIN <= x <= east + HQ_MARGIN and north - HQ_MARGIN <= z <= south + HQ_MARGIN
               for west, _, north, east, _, south in (each["zone"] for each in arena(client)["headquarters"].values()))


def enemies(client, radius=64):
    """Feet of outlined bot bodies out on the map, those in sight first: the relic glows too, and a headquarters is no place to stand."""
    found = [{**each, "y": each["y"] - MODEL_ABOVE_FEET} for each in client("entities", radius=radius)["entities"]
             if each["glowing"] and each.get("model", "").endswith("_outlined_torso") and not at_headquarters(client, each["x"], each["z"])]
    return sorted(found, key=lambda each: not each["in_sight"])


def stand_near_enemy(client, reach=4):
    """Goes to open ground beside the nearest outlined enemy, on a side with a clear shot if one has it, where the bots can see and shoot back."""
    if not enemies(client):
        client.until("an enemy near a post", lambda: to_enemy(client), 90, 2)
    target = enemies(client)[0]
    open_ground = None
    for dx, dz in ((reach, 0), (-reach, 0), (0, reach), (0, -reach)):
        spot = f"{target['x'] + dx} {target['y']} {target['z'] + dz}"
        tp(f"{spot}")
        settle(client, 4)
        if client("status")["in_wall"]:
            continue
        open_ground = open_ground or spot
        seen = enemies(client)
        if seen and seen[0]["in_sight"]:
            return target
    if open_ground is None:
        raise RuntimeError("Every spot beside the enemy is inside a wall")
    tp(f"{open_ground}")
    settle(client, 4)
    return target


def summarize(events, gui_width):
    """What a timeline amounts to: what a player heard and read, without reading every entry."""
    sounds, health, subtitles, titles = {}, [], set(), set()
    widths, chat, overflows = [], [], set()
    for event in events:
        kind, value = event["kind"], event["value"]
        if event.get("width", 0) > gui_width:
            overflows.add(f"{kind} {event['width']}px of {gui_width}: {value}")
        if kind == "sound":
            sounds[value] = sounds.get(value, 0) + 1
        elif kind == "health":
            health.append(float(value))
        elif kind == "actionbar" and value:
            widths.append(event["width"])
        elif kind == "subtitle" and value:
            subtitles.add(value.encode("unicode_escape").decode())
        elif kind == "title" and value:
            titles.add(value)
        elif kind == "chat":
            chat.append(value)
    return {"sounds": sounds, "lowest_health": min(health, default=None), "actionbar_widths": [min(widths, default=0), max(widths, default=0)],
            "subtitles": sorted(subtitles), "titles": sorted(titles), "chat_lines": chat, "OVERFLOWS": sorted(overflows)}


def scales(client, run, full=False):
    """Windows and GUI scales that players use: what would not fit, as widths the client's own font measured."""
    rows = []
    for width, height, scale in ALL_SCALES if full else COMMON_SCALES:
        status = set_window(client, width, height, scale)
        hud = client("hud")
        rows.append({"window": status["window"], "scale": status["gui_scale"], "gui": status["gui_size"],
                     "actionbar": hud["actionbar"]["width"], "actionbar_overflows": hud["actionbar"]["overflows"],
                     "subtitle_overflows": hud["subtitle"]["overflows"], "bossbars": len(hud["bossbars"]),
                     "sidebar_share_of_width": hud["sidebar"]["share_of_width"]})
        run.shot(client, f"{width}x{height}_{scale}")
    set_window(client, *DEFAULT_WINDOW)
    run.report["scales"] = rows


def back_on_field(client):
    """Out of a deploy menu after a death: the round deploys anyone who does not choose within its time limit."""
    client.until("the next deployment", lambda: on_field(client("status")), 60, 1)
    stand_near_enemy(client)


def fight(client, run, seconds=20, frames=8):
    """Keeps beside the nearest outlined enemy, since outlines show through walls, and shoots it, recording what the player saw, heard and read."""
    as_trooper(client)
    stand_near_enemy(client)
    client("hotbar", slot=0)
    start = client("status")["tick"]
    gap, next_shot = seconds / max(frames, 1), time.monotonic()
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        if not on_field(client("status")):
            back_on_field(client)
        client("tap", key="attack", times=6, every=5)
        seen = enemies(client)
        if seen:
            client("look_at", x=seen[0]["x"], y=seen[0]["y"] + 1.1, z=seen[0]["z"])
        if time.monotonic() >= next_shot:
            run.shot(client)
            next_shot += gap
            stand_near_enemy(client)
        time.sleep(0.3)
    run.report.update(summarize(client("events", since=start)["events"], client("hud")["gui_width"]))
    run.report["hits"] = run.report["sounds"].get("blockcraft:sternenfront.hitmarker", 0)


def fire(client, run):
    """Clicks the trigger at a wall and photographs the shooter's view, which nothing should cover."""
    as_trooper(client)
    client("hotbar", slot=0)
    start = client("status")["tick"]
    client("tap", key="attack", times=6, every=5)
    run.report["frames"] = client("capture", name=f"{run.name}/fire", frames=6, every=5)["files"]
    run.report.update(summarize(client("events", since=start)["events"], client("hud")["gui_width"]))


def menus(client, run):
    """Dies to reach the deploy menu, and photographs it at each scale with the cursor out of the way."""
    rcon(f"kill {PLAYER}")
    client.until("the deploy menu", lambda: client("status")["screen"] == "ContainerScreen", 40, 0.3)
    run.report["title"] = client("screen")["title"]
    for width, height, scale in COMMON_SCALES:
        set_window(client, width, height, scale)
        client("mouse", x=2, y=2)
        settle(client, 4)
        run.shot(client, f"{width}x{height}_{scale}")
    set_window(client, *DEFAULT_WINDOW)
    client("close")


def tour(client, run):
    """Flies a spectator over the spots the map's author set."""
    client("option", render_distance=12)
    rcon(f"gamemode spectator {PLAYER}")
    try:
        for key, spot in arena_positions(client).items():
            tp(f"{spot}")
            settle(client, 40)
            run.shot(client, key)
    finally:
        rcon(f"gamemode adventure {PLAYER}")
        client("option", render_distance=6)


def bodies(client, run):
    """Follows the nearest enemy from close by, so the rig's walking and firing poses can be looked at."""
    target = stand_near_enemy(client, reach=3)
    run.report["torso_model"] = target["model"]
    if not target["model_loaded"]:
        run.report["selected_packs"] = client("packs")["selected"]
        raise RuntimeError(f"The client's resource packs did not load the enemy body model {target['model']}")
    client("look_at", x=target["x"], y=target["y"] + 1.1, z=target["z"])
    run.report["frames"] = client("capture", name=f"{run.name}/body", frames=8, every=4)["files"]


def use_ability(client, run, key, label):
    """Presses an ability's key at the nearest enemy and photographs what happened, on the HUD and in the world."""
    seen = enemies(client)
    if seen:
        client("look_at", x=seen[0]["x"], y=seen[0]["y"] + 1.1, z=seen[0]["z"])
    client("tap", key=key)
    settle(client, 4)
    run.shot(client, f"{label}_1")
    settle(client, 12)
    run.shot(client, f"{label}_2")


def hero(client, run, hero_name="jedi"):
    """Deploys as a hero, which the verify config makes free, and uses both abilities beside an enemy."""
    rcon(f"kill {PLAYER}")
    client.until("the deploy menu", lambda: client("status")["screen"] == "ContainerScreen", 40, 0.3)
    wanted = HERO_NAMES[hero_name]
    # After a death the map opens first. The card for switching to units starts below the six chest rows.
    client("click", slot=54)
    client.until("the unit cards", lambda: any(slot.get("name", "").startswith(tuple(HERO_NAMES.values()))
                                               for slot in client("screen").get("slots", [])), 10, 0.3)
    slots = client("screen")["slots"]
    choice = next((slot for slot in slots if slot.get("name", "").startswith(wanted)), None)
    if choice is None:
        raise RuntimeError(f"{wanted} is not on this side's menu, so pick the side with --faction from the waiting lobby")
    client("click", slot=choice["slot"])
    run.report["hero_card"] = choice.get("lore")
    settle(client, 6)
    # The deploy button spans the borrowed hotbar. Its lore confirms the selected hero, even when the price is zero.
    client.until("the selected hero on the deploy button", lambda: any(wanted in line for line in
                 client("status")["hotbar"][0].get("lore", [])), 10, 0.3)
    client("click", slot=81)
    client.until("the hero on the field", lambda: on_field(client("status")), 60, 0.5)
    settle(client, 10)
    status = client("status")
    run.report["held"] = status["hotbar"][0].get("name")
    run.report["offhand"] = status["offhand"].get("name")
    run.report["max_health"] = status["max_health"]
    weapon = {"jedi": "Obi-Wan", "sith": "Dooku", "commander": "DC-17", "bounty-hunter": "WESTAR-34"}[hero_name]
    if weapon not in (run.report["held"] or ""):
        raise RuntimeError(f"Selected {wanted}, but landed holding {run.report['held']!r}")
    client.until("an enemy near a post", lambda: to_enemy(client), 60, 2)
    start = client("status")["tick"]
    run.shot(client, "stands")
    use_ability(client, run, "swap", "first")
    use_ability(client, run, "drop", "second")
    client("tap", key="attack", times=4, every=5)
    settle(client, 20)
    run.shot(client, "weapon")
    run.report["hud"] = client("hud")["actionbar"]["text"].encode("unicode_escape").decode()
    run.report.update(summarize(client("events", since=start)["events"], client("hud")["gui_width"]))


def relic(client, run):
    """Waits for the relic, which the verify config brings early, walks onto it and uses the champion's abilities."""
    spot = arena(client)["relic"]
    def blade(text):
        return "Dunkelschwert" in text or "Darksaber" in text
    client.until("the relic to appear", lambda: any(blade(event["value"]) for event in client("events", since=0)["events"]), 120, 2)
    tp(f"{spot}")
    client.until("the blade in hand", lambda: blade(client("status")["hotbar"][0].get("name", "")), 20, 0.5)
    start = client("status")["tick"]
    run.report["held"] = client("status")["hotbar"][0].get("name")
    client.until("an enemy near a post", lambda: to_enemy(client), 60, 2)
    use_ability(client, run, "swap", "grip")
    use_ability(client, run, "drop", "grapple")
    run.report["hud"] = client("hud")["actionbar"]["text"].encode("unicode_escape").decode()
    run.report.update(summarize(client("events", since=start)["events"], client("hud")["gui_width"]))


WHIZZ = "blockcraft:sternenfront.bolt.whizz"
RATTLE = "blockcraft:sternenfront.headshot.taken"


def under_fire(client, run, seconds=60):
    """Stands still in the enemy's sight without shooting back: frames right after a bolt whizzes past or a headshot lands, and how far each hit pushed the player."""
    as_trooper(client)
    stand_near_enemy(client, reach=12)
    client("hotbar", slot=2)
    start = last = client("status")["tick"]
    before = client("status")
    pushes, rattles, deadline = [], 0, time.monotonic() + seconds
    while time.monotonic() < deadline:
        status = client("status")
        if not on_field(status):
            back_on_field(client)
            before = client("status")
            continue
        seen = enemies(client)
        if seen:
            client("look_at", x=seen[0]["x"], y=seen[0]["y"] + 1.1, z=seen[0]["z"])
        events = client("events", since=last)["events"]
        last = status["tick"]
        heard = {event["value"] for event in events if event["kind"] == "sound"}
        if RATTLE in heard and rattles < 2:
            rattles += 1
            client("capture", name=f"{run.name}/rattle_{rattles}", frames=3, every=2)
        elif WHIZZ in heard and run.frames < 6:
            run.shot(client, f"whizz_{run.frames}")
        if status["health"] < before["health"]:
            pushes.append(round(math.hypot(status["x"] - before["x"], status["z"] - before["z"]), 3))
        before = status
        time.sleep(0.15)
    run.report.update(summarize(client("events", since=start)["events"], client("hud")["gui_width"]))
    run.report["whizzes"] = run.report["sounds"].get(WHIZZ, 0)
    run.report["rattles"] = run.report["sounds"].get(RATTLE, 0)
    run.report["moved_on_hit"] = pushes


def glint(client, run, tries=4, watch_seconds=30):
    """Stands 20 to 32 blocks from an enemy scout, outside both headquarters, and shoots at it so that it aims back: then photographs its scope's glint."""
    as_trooper(client)
    client("hotbar", slot=0)
    seen = 0
    for attempt in range(tries):
        if not on_field(client("status")):
            back_on_field(client)
        to_enemy(client)
        scouts = [each for each in client("entities", radius=96)["entities"] if "_scout_outlined_torso" in each.get("model", "")]
        if not scouts:
            continue
        scout = scouts[0]
        spots = [(scout["x"] + dx, scout["z"] + dz) for distance in (24, 32, 20)
                 for dx, dz in ((distance, 0), (-distance, 0), (0, distance), (0, -distance))
                 if not at_headquarters(client, scout["x"] + dx, scout["z"] + dz)]
        for x, z in spots:
            tp(f"{x} {scout['y'] - MODEL_ABOVE_FEET} {z}")
            settle(client, 4)
            if client("status")["in_wall"]:
                continue
            client("look_at", x=scout["x"], y=scout["y"] - 0.5, z=scout["z"])
            if any(each["in_sight"] for each in client("entities", radius=40)["entities"] if each.get("model") == scout["model"]):
                break
        deadline, next_burst = time.monotonic() + watch_seconds, 0
        while time.monotonic() < deadline and on_field(client("status")):
            if time.monotonic() >= next_burst:
                client("tap", key="attack")
                next_burst = time.monotonic() + 6
            nearby = client("entities", radius=64)["entities"]
            glints = [each for each in nearby if each.get("model", "").endswith("fx/glint")]
            if glints:
                seen += 1
                # Just above the glint, so it shows right under the crosshair rather than behind it.
                client("look_at", x=glints[0]["x"], y=glints[0]["y"] + 0.4, z=glints[0]["z"])
                run.shot(client, f"glint_{seen}")
                run.report.setdefault("glints", []).append(glints[0])
                if seen >= 3:
                    run.report["glints_seen"] = seen
                    return
            followed = [each for each in nearby if each.get("model") == scout["model"]]
            if followed:
                client("look_at", x=followed[0]["x"], y=followed[0]["y"] - 0.5, z=followed[0]["z"])
    run.report["glints_seen"] = seen


# Each scenario with the state it needs: "field" means deployed in a running round, and "server" that it restarts the
# game server itself.
def replay(client, run, round_seconds=75):
    """Fights through a short round, watches its recording on a replay server and photographs the bots' bodies there."""
    keep_running_map()
    os.environ["VERIFY_OVERRIDES"] = "short-round-overrides.yml"
    newest = "SELECT replay_uuid FROM bc_replays ORDER BY started_at DESC LIMIT 1"
    try:
        compose("up", "-d", "--force-recreate", "--no-deps", "sternenfront")
        compose("--profile", "replay", "up", "-d", "--force-recreate", "--no-deps", "replay")
        wait_for_server()
        wait_for_server("replay")
        client = wait_for_client()
        # Read only now: stopping the old server published whatever it was recording.
        known = database(newest)
        into_round(client)
        client("hotbar", slot=0)
        deadline = time.monotonic() + round_seconds + 60
        recording = known
        while recording == known and time.monotonic() < deadline:
            if on_field(client("status")) and enemies(client):
                stand_near_enemy(client)
                client("tap", key="attack", times=6, every=5)
                seen = enemies(client)
                if seen:
                    client("look_at", x=seen[0]["x"], y=seen[0]["y"] + 1.1, z=seen[0]["z"])
            time.sleep(1)
            recording = database(newest)
        if recording == known:
            raise TimeoutError("The round left no recording")
        run.report["recording"] = recording
        run.report["ended"] = database(f"SELECT CONCAT(end_reason, ' after ', duration_ticks, ' ticks') FROM bc_replays WHERE replay_uuid = '{recording}'")
        client.until("the world after the round", lambda: client("status")["in_world"], 120, 2)
        registered = lambda: "Registered replay" in compose("logs", "--since", "3m", "--no-log-prefix", "velocity", capture=True).stdout
        client.until("the proxy to know the replay server", registered, 60, 2)
        client("command", text=f"replay play {recording}")
        arrived = lambda: f"{PLAYER} -> replay has connected" in compose("logs", "--since", "3m", "--no-log-prefix", "velocity", capture=True).stdout
        client.until("the replay server", arrived, 90, 3)
        for attempt in range(40):
            if bodies_shown(client):
                break
            if attempt % 10 == 0:
                run.shot(client)
            time.sleep(3)
        else:
            raise TimeoutError("The playback drew no bodies")
        client("command", text="replay speed 0.5")
        most, deadline = 0, time.monotonic() + 120
        while run.frames < 8 and time.monotonic() < deadline:
            torsos = [each for each in client("entities", radius=250)["entities"] if each.get("model", "").endswith("_torso")]
            most = max(most, len(torsos))
            if not torsos:
                time.sleep(1)
                continue
            target = min(torsos, key=lambda each: each["distance"])
            client("look_at", x=target["x"], y=target["y"] - 1, z=target["z"])
            if target["distance"] <= 14:
                run.shot(client)
                time.sleep(0.7)
                continue
            # Flying forward keeps its height, so the viewer has to sink towards the body as well.
            status = client("status")
            if status["y"] > target["y"] + 1:
                client("hold", key="sneak", ticks=20)
            if math.hypot(status["x"] - target["x"], status["z"] - target["z"]) > 8:
                client("hold", key="forward", ticks=20)
            time.sleep(1)
        run.report["bodies"] = most
        run.report["recap"] = [event["value"] for event in client("events", since=0)["events"] if event["kind"] == "chat"
                               and any(word in event["value"] for word in ("Schlacht", "Rang", "Befördert", "Rekord", "Auszeichnung",
                                                                          "battle", "rank", "Promoted", "record", "awards"))]
        client("command", text="replay stop")
    finally:
        del os.environ["VERIFY_OVERRIDES"]
        compose("--profile", "replay", "stop", "replay")
        # Later scenarios need a full-length round, and this container would otherwise keep the short one.
        compose("up", "-d", "--force-recreate", "--no-deps", "sternenfront")


def bodies_shown(client):
    return sum(each.get("model", "").endswith("_torso") for each in client("entities", radius=250)["entities"])


def camera(client, run, command="sfintro", ticks=200, every=10):
    """Plays a cinematic and records the camera's pose at every client tick beside a frame every few ticks."""
    if client("status")["screen"]:
        client("close")
    traced = {}
    tracer = threading.Thread(target=lambda: traced.update(Client()("trace", ticks=ticks)))
    tracer.start()
    client("command", text=command)
    client("capture", name=f"{run.name}/frame", frames=max(1, ticks // every), every=every)
    tracer.join()
    samples = [sample for sample in traced.get("samples", []) if sample and sample[5] != "player"]
    (run.folder / "trace.json").write_text(json.dumps(traced.get("samples", [])))
    run.report["camera"] = motion(samples)


def motion(samples):
    """Smoothness of a traced camera within each shot; a jump of more than four blocks in one tick is a cut between shots."""
    shots = [[]]
    for sample in samples:
        if shots[-1] and math.dist(shots[-1][-1][:3], sample[:3]) > 4:
            shots.append([])
        shots[-1].append(sample)
    steps, jerks, turns, pitches = [], [], [], []
    stalls = 0
    for shot in shots:
        shot_steps = [math.dist(a[:3], b[:3]) for a, b in zip(shot, shot[1:])]
        steps += shot_steps
        jerks += [math.dist([c - 2 * b + a for a, b, c in zip(p[:3], q[:3], r[:3])], [0, 0, 0]) for p, q, r in zip(shot, shot[1:], shot[2:])]
        turns += [abs((b[3] - a[3] + 180) % 360 - 180) for a, b in zip(shot, shot[1:])]
        pitches += [abs(b[4] - a[4]) for a, b in zip(shot, shot[1:])]
        stalls += sum(1 for a, b, c in zip(shot_steps, shot_steps[1:], shot_steps[2:]) if b < 0.2 * min(a, c) and min(a, c) > 0.01)
    if not jerks:
        return {"ticks": len(samples)}
    moving = [step for step in steps if step > 0.005]
    mean = sum(moving) / len(moving) if moving else 0
    byte_angle = 360 / 256
    quantized = sum(abs(sample[3] / byte_angle - round(sample[3] / byte_angle)) < 0.01 for sample in samples)
    return {
        "ticks": len(samples),
        "shots": len(shots),
        "mean_step": round(mean, 3),
        "max_step": round(max(steps), 3),
        "stalls": stalls,
        "max_jerk": round(max(jerks), 3),
        "hitches": sum(1 for jerk in jerks if mean and jerk > 0.5 * mean),
        "max_turn": round(max(turns), 2),
        "turn_hitches": sum(1 for a, b, c in zip(turns, turns[1:], turns[2:]) if b > 2 * max(a, c) + 0.3),
        "max_pitch_step": round(max(pitches), 2),
        "yaw_on_byte_steps": f"{quantized}/{len(samples)}",
    }


def story_state():
    """The story's state as /story state json reports it, without the console's colour codes."""
    return json.loads(re.sub(r"\x1b\[[0-9;]*m", "", rcon("story state json")))


def story_jump(client, run):
    """Jumps to every stage of the story in turn, from the waiting lobby, with /story jump, and records each stage's
    state and a frame, then a last frame of whatever the last stage ends in."""
    stages = story_state()["stages"]
    run.report["stages"] = {}
    for stage in stages:
        answer = rcon(f"story jump {stage}")
        settle(client, 40)
        run.shot(client, stage)
        run.report["stages"][stage] = {"answer": re.sub(r"\x1b\[[0-9;]*m", "", answer), **story_state()}
    settle(client, 100)
    run.shot(client, "end")
    run.report["log"] = [re.sub(r"\x1b\[[0-9;]*m", "", line) for line in rcon("story log 60").splitlines()]


def story_chapters(client, run):
    """With the example game: ends its first chapter by jumping to the stage that ends it, and photographs the way into
    the second, which plays in a world of its own: the ending, the loading screen and the arrival. It reports the
    chapter, world and facts the second chapter starts with and the story log of the way there."""
    if not client("status")["in_world"]:
        join(client)
    rcon("story jump ending")
    client.until("the first chapter's ending", lambda: story_state()["stage"] == "done", 60, 0.5)
    run.report["first"] = story_state()
    run.shot(client, "ending")
    def loading():
        hud = client("hud")
        return hud["title"]["text"] and re.search(r"Kapitel|Chapter", hud["subtitle"]["text"])
    client.until("the loading screen", loading, 30, 0.3)
    hud = client("hud")
    run.report["loading_title"] = {part: {key: hud[part][key] for key in ("text", "width", "overflows")} for part in ("title", "subtitle")}
    client("capture", name=f"{run.name}/loading", frames=6, every=8)
    client.until("the second chapter", lambda: story_state()["chapter"] == "relief", 120, 1)
    client.until("the screen to come back", lambda: client("hud")["title"]["text"] == "", 60, 0.5)
    settle(client, 40)
    run.shot(client, "arrived")
    run.report["second"] = story_state()
    run.report["dimension"] = client("status")["dimension"]
    run.report["chat"] = client("hud")["chat"]
    run.report["log"] = [re.sub(r"\x1b\[[0-9;]*m", "", line) for line in rcon("story log 40").splitlines()]



HORDE = {"zombie", "husk", "wolf"}
# What `horde --kind` can send alone: the special kinds, and the two that only come in their own waves.
HORDE_KINDS = ("crawler", "shield_bearer", "frost", "arsonist", "electric", "breeder", "shadow", "hellhound", "inferno")
WAVE_EVENTS = ("blood_moon", "power_outage", "bounty", "toxic_fog")
# Gold for every door and station, and no wave while the client shops.
RICH = {"gold": {"start": 50000}, "countdown": {"intermission": 600}}


def outpost(client):
    return map_file(playing_map(client), "Zombies")


def in_outpost(client, spot):
    """A spot of the Zombies arena, which the file gives from the arena's origin, in the world."""
    origin = outpost(client)["origin"]
    return origin["x"] + spot["x"], origin["y"] + spot.get("y", 0), origin["z"] + spot["z"]


def fresh_outpost(overrides):
    """Restarts the Zombies server with these settings on top of the rig's own, and comes back joined."""
    settings = yaml.safe_load((ROOT / "dev/verify/zombies-overrides.yml").read_text())
    for section, values in overrides.items():
        settings.setdefault(section, {}).update(values)
    written = ROOT / "build/verify/zombies-config.yml"
    written.parent.mkdir(parents=True, exist_ok=True)
    written.write_text(yaml.safe_dump(settings))
    os.environ["VERIFY_ZOMBIES_CONFIG"] = str(written)
    compose("up", "-d", "--force-recreate", "--no-deps", "zombies")
    time.sleep(15)
    wait_for_server(seconds=420)
    client = wait_for_client()
    client.until("the proxy to drop the old server", lambda: not client("status")["in_world"], 60, 1)
    join(client)
    return client


def squad_board(client):
    """The Zombies sidebar as numbers: the wave, the enemies left and the player's gold. No wave outside a round."""
    text = "\n".join(client("hud")["sidebar"].get("lines", []))

    def number(pattern):
        match = re.search(pattern, text)
        return int(re.sub(r"\D", "", match.group(1))) if match else None

    return {"wave": number(r"(?:Welle|Wave) (\d+)/"), "enemies": number(r"(?:Gegner|Enemies) ([\d.,]+)"), "gold": number(r"([\d.,]+) Gold")}


def start_outpost(client):
    if not client("status")["in_world"]:
        join(client)
    if squad_board(client)["wave"] is None:
        client("command", text="start")
    client.until("the Zombies round", lambda: squad_board(client)["wave"] is not None, 90)
    settle(client, 10)


def horde(client, radius=48):
    """The wave's enemies the client knows of, nearest first."""
    return [each for each in client("entities", radius=radius)["entities"] if each["name"].partition(" ")[0] in HORDE and each.get("health", 0) > 0]


def shoot_horde(client):
    """Aims at the nearest enemy in sight and pulls the trigger; None when the client sees none."""
    seen = [each for each in horde(client) if each["in_sight"]]
    if not seen:
        return None
    client("look_at", x=seen[0]["x"], y=seen[0]["y"] + seen[0]["height"] / 2, z=seen[0]["z"])
    client("tap", key="use", times=3, every=4)
    return seen[0]


def fall_back(client, threats):
    """Moves to the yard corner furthest from the enemies. A teleport stands in for running, which a client at a few
    frames a second cannot steer in time."""
    yard = outpost(client)["rooms"]["yard"]["bounds"]
    corners = [in_outpost(client, {"x": x, "z": z}) for x in (yard["x1"] + 5, yard["x2"] - 5) for z in (yard["z1"] + 5, yard["z2"] - 5)]
    corners.sort(key=lambda corner: -min(math.hypot(corner[0] - each["x"], corner[2] - each["z"]) for each in threats))
    for x, y, z in corners:
        tp(f"{x + 0.5} {y} {z + 0.5}")
        settle(client, 3)
        if not client("status")["in_wall"]:
            return


def feedback(client, since):
    """What the game told the player since a tick: action bar lines and chat, in order."""
    return [f"{event['kind']}: {event['value']}" for event in client("events", since=since)["events"]
            if event["kind"] in ("actionbar", "chat", "title") and event["value"]]


def use_block(client, block, stand):
    """Stands at a spot, looks at a block's middle and right-clicks it; returns what the client then looked at."""
    tp(f"{stand[0]} {stand[1]} {stand[2]}")
    settle(client, 6)
    status = client("look_at", x=block[0] + 0.5, y=block[1] + 0.5, z=block[2] + 0.5)
    settle(client, 3)
    client("tap", key="use")
    settle(client, 8)
    return client("status").get("looking_at_block", status.get("looking_at_block", ""))


def knock(client, room):
    """Right-clicks a room's door from the yard's side and reports the gold before and after and what the game said."""
    door = outpost(client)["rooms"][room]["door"]
    x, y, z = in_outpost(client, {"x": (door["x1"] + door["x2"]) // 2, "y": door["y1"] + 1, "z": (door["z1"] + door["z2"]) // 2})
    spawn = in_outpost(client, outpost(client)["spawn"])
    length = math.hypot(spawn[0] - x - 0.5, spawn[2] - z - 0.5)
    stand = (round(x + 0.5 + 2.5 * (spawn[0] - x - 0.5) / length, 1), y - 1, round(z + 0.5 + 2.5 * (spawn[2] - z - 0.5) / length, 1))
    before, since = squad_board(client)["gold"], client("status")["tick"]
    looked = use_block(client, (x, y, z), stand)
    settle(client, 10)
    return {"gold": [before, squad_board(client)["gold"]], "looked_at": looked, "said": feedback(client, since)}


def beside(client, block):
    """Open ground two blocks from a block, on a side from which the client's crosshair reaches it."""
    for dx, dz in ((0, -2), (0, 2), (-2, 0), (2, 0), (-2, -2), (2, 2), (-2, 2), (2, -2)):
        stand = (block[0] + 0.5 + dx, block[1], block[2] + 0.5 + dz)
        tp(f"{stand[0]} {stand[1]} {stand[2]}")
        settle(client, 6)
        if client("status")["in_wall"]:
            continue
        looked = client("look_at", x=block[0] + 0.5, y=block[1] + 0.5, z=block[2] + 0.5).get("looking_at_block", "")
        settle(client, 3)
        looked = client("status").get("looking_at_block", looked)
        if looked.endswith(f" {block[0]} {block[1]} {block[2]}"):
            return stand
    raise RuntimeError(f"No spot beside {block} looks at it")


def open_menu(client, block):
    client("tap", key="use")
    try:
        client.until("the station's menu", lambda: client("status")["screen"] == "ContainerScreen", 15, 0.3)
    except TimeoutError:
        return None
    settle(client, 4)
    return client("screen")


def swap_menu(client):
    """The menu that asks which carried gun a third one replaces, when it is open, with the slots of those guns."""
    if client("status")["screen"] != "ContainerScreen":
        return None
    menu = client("screen")
    if not any(label in menu["title"].lower() for label in ("waffe ersetzen", "replace weapon")):
        return None
    menu["carried"] = offered(menu, lambda line: "ersetzen" in line and "Klicken" in line or "Replace with" in line)
    return menu


def offered(menu, mark):
    """The first slot of each item whose lore has a line that {mark} accepts: a card on a station's screen repeats its
    item in every slot it covers."""
    seen, slots = set(), []
    for slot in menu["slots"]:
        if any(mark(line) for line in slot.get("lore", [])) and slot.get("name") not in seen:
            seen.add(slot.get("name"))
            slots.append(slot)
    return slots


def swap(client, menu):
    """Replaces the first carried gun and reports what the menu showed."""
    client("click", slot=menu["carried"][0]["slot"])
    settle(client, 10)
    return {"title": menu["title"], "slots": [{"slot": slot["slot"], "name": slot.get("name")} for slot in menu["slots"]]}


def visit(client, run, name):
    """Opens a station's menu and clicks each of its offers once: what it offered, what each click said and cost."""
    station = outpost(client)["stations"][name]
    block = tuple(int(math.floor(value)) for value in in_outpost(client, station["location"]))
    beside(client, block)
    client("hotbar", slot=0)
    menu = open_menu(client, block)
    if menu is None:
        return {"menu": None, "said": feedback(client, client("status")["tick"] - 40)}
    offers = offered(menu, lambda line: "Preis" in line or "Price" in line)
    result = {"title": menu["title"], "offers": [{"name": offer.get("name"), "lore": offer.get("lore")} for offer in offers], "clicks": []}
    run.shot(client, f"{name}_menu")
    for offer in offers:
        if client("status")["screen"] != "ContainerScreen" and open_menu(client, block) is None:
            break
        before, since = squad_board(client)["gold"], client("status")["tick"]
        client("click", slot=offer["slot"])
        settle(client, 10)
        click = {"offer": offer.get("name")}
        menu = swap_menu(client)
        if menu is not None:
            run.shot(client, f"{name}_replace")
            click["swap"] = swap(client, menu)
        click.update(gold=[before, squad_board(client)["gold"]], said=feedback(client, since))
        result["clicks"].append(click)
    if client("status")["screen"]:
        client("close")
    settle(client, 4)
    status = client("status")
    result["hotbar"] = [item.get("name") for item in status["hotbar"][:3]]
    result["max_health"] = status["max_health"]
    return result


def take_from_box(client, run, name):
    """After a purchase at the mystery box: watches the gun rise and roll, then clicks the box for it."""
    station = outpost(client)["stations"][name]
    block = tuple(int(math.floor(value)) for value in in_outpost(client, station["location"]))
    since = client("status")["tick"]
    client.until("the box to stop", lambda: any("Die Kiste zeigt" in line or "The box revealed" in line for line in feedback(client, since - 200)), 40, 1)
    run.shot(client, f"{name}_stopped")
    client("look_at", x=block[0] + 0.5, y=block[1] + 0.5, z=block[2] + 0.5)
    client("tap", key="use")
    settle(client, 10)
    taken = {}
    menu = swap_menu(client)
    if menu is not None:
        run.shot(client, f"{name}_swap")
        taken["swap"] = swap(client, menu)
    taken.update(hotbar=[item.get("name") for item in client("status")["hotbar"][:3]], said=feedback(client, since))
    return taken


def stations(client, run):
    """With gold for everything and no wave coming: opens every door, buys at every station, then again where the
    first visit was refused for want of power, and takes the gun the mystery box rolls."""
    client = fresh_outpost(RICH)
    start_outpost(client)
    run.report["doors"] = {room: knock(client, room) for room in outpost(client)["rooms"] if room != "yard"}
    run.shot(client, "doors")
    visits = run.report["stations"] = {}
    for name, station in outpost(client)["stations"].items():
        visits[name] = visit(client, run, name)
        if station["kind"] == "MYSTERY" and any(click["gold"][0] != click["gold"][1] for click in visits[name].get("clicks", [])):
            visits[name]["taken"] = take_from_box(client, run, name)
    for name in list(visits):
        if any(click["gold"][0] == click["gold"][1] for click in visits[name].get("clicks", [])):
            visits[f"{name} again"] = visit(client, run, name)
    run.report["board"] = squad_board(client)


def hold_out(client, run, seconds, until=lambda board: board["wave"] is None):
    """Shoots at the horde from where the player stands until the round is over, with a frame at each new wave."""
    wave, deadline = None, time.monotonic() + seconds
    kinds = set()
    while time.monotonic() < deadline:
        board = squad_board(client)
        if until(board):
            return kinds
        if board["wave"] != wave:
            wave = board["wave"]
            settle(client, 30)
            run.shot(client, f"wave_{wave}")
        close = horde(client, radius=4)
        if close:
            fall_back(client, horde(client, radius=16) or close)
        target = shoot_horde(client)
        if target:
            kinds.add(target["name"])
        else:
            time.sleep(0.5)
    raise TimeoutError(f"The round still ran after {seconds}s, in wave {wave}")


def survive(client, run, seconds=900):
    """Plays a Zombies round with what a new player has: knocks at a door it cannot pay for, then shoots whatever
    comes through the windows until the round is won or lost."""
    start_outpost(client)
    start = client("status")["tick"]
    run.report["door_without_gold"] = knock(client, "depot")
    x, y, z = in_outpost(client, outpost(client)["spawn"])
    tp(f"{x} {y} {z}")
    run.report["enemies_met"] = sorted(hold_out(client, run, seconds))
    settle(client, 40)
    run.shot(client, "end")
    run.report.update(summarize(client("events", since=start)["events"], client("hud")["gui_width"]))
    chat = " ".join(run.report["chat_lines"])
    run.report["result"] = "won" if "Alle Wellen überlebt" in chat or "You survived every wave" in chat else (
        "lost" if "Das Team ist gefallen" in chat or "The team fell" in chat else "unknown")


def horde_of(client, run, kind=None, event=None, seconds=240):
    """The only wave of a round, of a single kind of enemy or with one wave event forced: what the client met, heard and
    read, with a frame every few seconds. Every hit lands, on a player with five times the health who is healed after
    it, to watch the wave to its end. During a power outage the player sneaks at the generator once, to repair it."""
    overrides = {"waves": {"total": 1, "boss-every": 99}, "countdown": {"intermission": 20}, "gold": {"start": 50000}}
    if kind == "inferno":
        overrides["waves"]["boss-every"] = 1
    elif kind == "hellhound":
        overrides["waves"]["hounds"] = {"first": 1, "every": 10, "share": 0.75}
    elif kind:
        config = yaml.safe_load((ROOT / "paper/zombies/src/main/resources/config.yml").read_text())["enemies"]
        overrides["enemies"] = {each: {**values, "first-wave": 1, "weight": 1 if each == kind else 0, "late-weight": 1 if each == kind else 0}
                                for each, values in config.items()}
    if event:
        overrides["events"] = {"from-wave": 1, "chance": 1, "earliest-share": 0.1, "latest-share": 0.1,
                               **{each: {"weight": 1 if each == event else 0} for each in WAVE_EVENTS}}
    client = fresh_outpost(overrides)
    start_outpost(client)
    start = client("status")["tick"]
    rcon(f"attribute {PLAYER} minecraft:max_health base set 100")
    if event in ("power_outage", "toxic_fog"):
        run.report["prepared"] = {"door": knock(client, "power"), "power": visit(client, run, "generator")}
        x, y, z = in_outpost(client, outpost(client)["spawn"])
        tp(f"{x} {y} {z}")
    client.until("the wave", lambda: squad_board(client)["wave"] == 1, 60)
    met, next_frame, deadline = set(), time.monotonic() + 4, time.monotonic() + seconds
    repaired = event != "power_outage"
    while time.monotonic() < deadline and squad_board(client)["wave"] is not None:
        status = client("status")
        if status["health"] < status["max_health"]:
            rcon(f"effect give {PLAYER} minecraft:instant_health 1 10 true")
        if not repaired and any("Stromausfall" in line or "Power Outage" in line for line in client("hud")["sidebar"].get("lines", [])):
            repaired = True
            run.shot(client, "outage")
            generator = tuple(int(math.floor(value)) for value in in_outpost(client, outpost(client)["stations"]["generator"]["location"]))
            beside(client, generator)
            client("hold", key="sneak", ticks=160)
            settle(client, 170)
            run.shot(client, "repaired")
            x, y, z = in_outpost(client, outpost(client)["spawn"])
            tp(f"{x} {y} {z}")
        target = shoot_horde(client)
        if target:
            met.add(target["name"])
        if time.monotonic() >= next_frame and run.frames < 12:
            run.shot(client)
            next_frame = time.monotonic() + 6
    run.report["enemies_met"] = sorted(met)
    run.report["sidebar"] = client("hud")["sidebar"].get("lines", [])
    run.report.update(summarize(client("events", since=start)["events"], client("hud")["gui_width"]))


def database(query):
    return compose("exec", "-T", "postgres", "psql", "-U", "blockcraft", "-d", "blockcraft", "-tAc", query, capture=True).stdout.strip()


SCENARIOS = {"replay": (replay, "joined"), "scales": (scales, "field"), "fight": (fight, "field"), "fire": (fire, "field"), "menus": (menus, "field"),
             "tour": (tour, "field"), "bodies": (bodies, "field"), "hero": (hero, "field"), "relic": (relic, "field"),
             "underfire": (under_fire, "field"), "glint": (glint, "field"), "camera": (camera, "world"),
             "storyjump": (story_jump, "world"), "storychapters": (story_chapters, "world"), "survive": (survive, "world"), "stations": (stations, "server"),
             "horde": (horde_of, "server")}


def run_scenario(name, faction=None, **options):
    run = Run(name)
    client = wait_for_client()
    scenario, needs = SCENARIOS[name]
    failure = None
    try:
        if needs == "field":
            into_round(client, faction=faction)
        elif needs == "world" and not client("status")["in_world"]:
            join(client)
        scenario(client, run, **options)
    except Exception as error:
        failure = error
    finally:
        try:
            run.report["map"] = playing_map(client)
        except (OSError, RuntimeError, ValueError, subprocess.CalledProcessError):
            pass
        for key in ("use", "sneak", "attack", "forward"):
            try:
                client("release", key=key)
            except (OSError, RuntimeError, ValueError):
                break
    run.finish(failure)
    print(json.dumps({key: value for key, value in run.report.items() if key != "frames"}, indent=1, ensure_ascii=False))
    return 1 if failure else 0


def merge_models():
    """Copies the pack BetterModel built on the game server into resourcepack/src, so the next stage serves it."""
    built = ROOT / "build/verify-bettermodel.zip"
    built.parent.mkdir(exist_ok=True)
    compose("cp", "sternenfront:/data/plugins/BetterModel/build.zip", str(built))
    target = ROOT / "resourcepack/src/assets/bettermodel"
    shutil.rmtree(target, ignore_errors=True)
    with zipfile.ZipFile(built) as models:
        for name in models.namelist():
            if name.startswith("assets/bettermodel/") and not name.endswith("/"):
                path = ROOT / "resourcepack/src" / name
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_bytes(models.read(name))


def build_map(name="sturmwerft"):
    """Runs a generated map's functions on a bare server over a flat sea and saves the result to its world template."""
    subprocess.run([sys.executable, "-I", str(ROOT / f"dev/mapgen/{name}.py")], check=True)
    built = ROOT / "build/mapgen" / name
    (ROOT / "worlds" / name).mkdir(parents=True, exist_ok=True)
    compose("--profile", "mapgen", "rm", "-sf", "mapbuilder")
    subprocess.run(["docker", "volume", "rm", "-f", f"{PROJECT}_mapbuilder"], check=True, capture_output=True)
    compose("--profile", "mapgen", "up", "-d", "--no-deps", "mapbuilder")
    deadline = time.monotonic() + 240
    while "Done (" not in compose("logs", "--no-log-prefix", "--tail", "40", "mapbuilder", capture=True).stdout:
        if time.monotonic() > deadline:
            raise TimeoutError("The map builder never finished starting")
        time.sleep(3)
    say = lambda command: print(rcon(command, "mapbuilder")[:140])
    compose("cp", str(built / "datapack"), f"mapbuilder:/data/world/datapacks/{name}")
    # A generator either writes the world's files under files/, or Sternenfront's arena.yml and map.yml beside its functions.
    files = built / "files"
    placed = {path.relative_to(files): path for path in sorted(files.rglob("*")) if path.is_file()} if files.is_dir() else {
        Path("blockcraft/Sternenfront/arena.yml"): built / "arena.yml", Path("blockcraft/map.yml"): built / "map.yml"}
    for target, source in placed.items():
        compose("exec", "-T", "mapbuilder", "mkdir", "-p", f"/data/world/{target.parent}")
        compose("cp", str(source), f"mapbuilder:/data/world/{target}")
    say("reload")
    time.sleep(8)
    say(f"datapack enable \"file/{name}\"")
    time.sleep(8)
    # One unknown block makes the server skip that whole function, which would save a half-built map.
    failed = [line for line in compose("logs", "--no-log-prefix", "mapbuilder", capture=True).stdout.splitlines()
              if "Failed to load function" in line or "Whilst parsing command" in line]
    if failed:
        compose("--profile", "mapgen", "stop", "mapbuilder")
        raise RuntimeError("The map's functions did not load:\n" + "\n".join(failed))
    for area in (built / "forceload.txt").read_text().split("\n"):
        if area:
            say(f"forceload add {area}")
    time.sleep(30)
    sequence = built / "functions.txt"
    functions = sequence.read_text().splitlines() if sequence.exists() else [f"{name}:build", f"{name}:scenery"]
    # Twice, because a fill silently skips a chunk that was still loading the first time.
    for _ in range(2):
        for function in functions:
            say(f"function {function}")
        time.sleep(8)
    # Placing a block under a plant the run already put down pops the plant, and its item would be saved with the map.
    say("kill @e[type=minecraft:item]")
    say("forceload remove all")
    say("save-all flush")
    time.sleep(10)
    compose("--profile", "mapgen", "stop", "mapbuilder")
    template = ROOT / "worlds" / name
    staging, previous = template.with_name(f".{name}.new"), template.with_name(f".{name}.old")
    for leftover in (staging, previous):
        shutil.rmtree(leftover, ignore_errors=True)
    staging.mkdir()
    for part in ("level.dat", "data", "dimensions", "blockcraft"):
        compose("cp", f"mapbuilder:/data/world/{part}", str(staging / part))
    if (template / "datapacks").is_dir():
        shutil.copytree(template / "datapacks", staging / "datapacks")
    if not all((staging / target).is_file() for target in placed):
        raise RuntimeError(f"The export in {staging} is incomplete; {template} is untouched")
    template.rename(previous)
    staging.rename(template)
    shutil.rmtree(previous)


def wait_for_server(service=GAME, seconds=240):
    deadline = time.monotonic() + seconds
    while "Done (" not in compose("logs", "--no-log-prefix", "--since", "5m", "--tail", "60", service, capture=True).stdout:
        if time.monotonic() > deadline:
            raise TimeoutError(f"{service} never finished starting")
        time.sleep(3)


def stage():
    subprocess.run(["./gradlew", "stagePlugins", "--console=plain", "-q"], cwd=ROOT, check=True)


def refresh_models():
    """After changing a body: the game server builds the new pack, which goes into resourcepack/src and out to the client."""
    subprocess.run([sys.executable, "-I", str(ROOT / "resourcepack/RigModels.py")], check=True)
    stage()
    compose("up", "-d", "--force-recreate", "--no-deps", "sternenfront")
    time.sleep(20)
    wait_for_server()
    merge_models()
    stage()
    compose("up", "-d", "--force-recreate", "--no-deps", "velocity")


def field(text):
    key, _, value = text.partition("=")
    try:
        return key, json.loads(value)
    except json.JSONDecodeError:
        return key, value


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="action", required=True)
    commands.add_parser("up")
    restart = commands.add_parser("restart", help="restart services, by default the game server, picking up staged jars")
    restart.add_argument("services", nargs="*", default=[GAME])
    down = commands.add_parser("down")
    down.add_argument("-v", action="store_true", help="also delete the database and the client's download cache")
    logs = commands.add_parser("logs")
    logs.add_argument("service")
    logs.add_argument("--tail", default="60")
    command = commands.add_parser("rcon")
    command.add_argument("text")
    commands.add_parser("join")
    generate = commands.add_parser("map", help="generate a map from dev/mapgen and save it to worlds/<name>")
    generate.add_argument("name", nargs="?", default="sturmwerft", choices=["sturmwerft", "silo7"])
    commands.add_parser("models", help="after changing a body: regenerate its models and pack, and serve them")
    round_ = commands.add_parser("round", help="start a round and deploy")
    round_.add_argument("--watch-intro", action="store_true")
    scenario = commands.add_parser("scenario")
    scenario.add_argument("name", choices=sorted(SCENARIOS))
    scenario.add_argument("--full", action="store_true", help="scales: every combination instead of the common ones")
    scenario.add_argument("--hero", choices=sorted(HERO_NAMES), help="hero: which one, of the side being played")
    scenario.add_argument("--faction", help="pick this side first, from the waiting lobby: Republik or Separatisten")
    scenario.add_argument("--command", help="camera: the command that starts the cinematic, without its slash")
    scenario.add_argument("--ticks", type=int, help="camera: how many client ticks to trace")
    scenario.add_argument("--kind", choices=HORDE_KINDS, help="horde: the one kind of enemy the wave sends")
    scenario.add_argument("--event", choices=WAVE_EVENTS, help="horde: the wave event to force")
    call = commands.add_parser("c", help="one client command, as: c hold key=use ticks=20")
    call.add_argument("cmd")
    call.add_argument("fields", nargs="*")
    args = parser.parse_args()

    if args.action == "up":
        keep_running_map()
        # Back only once the proxy and the game server answer pings: a proxy restarted during its first start can keep
        # a half-downloaded LuckPerms library (README, "Limits").
        compose("up", "-d", "--build", "--wait", "--wait-timeout", "600", *STACK)
    elif args.action == "restart":
        keep_running_map()
        compose("up", "-d", "--force-recreate", "--no-deps", "--wait", "--wait-timeout", "600", *args.services)
    elif args.action == "down":
        compose("--profile", "replay", "--profile", "mapgen", "--profile", "story", "down", *(["-v"] if args.v else []))
    elif args.action == "logs":
        compose("logs", "--no-log-prefix", "--tail", args.tail, args.service)
    elif args.action == "rcon":
        print(rcon(args.text))
    elif args.action == "map":
        build_map(args.name)
    elif args.action == "models":
        refresh_models()
    elif args.action == "join":
        print(json.dumps(join(wait_for_client()), indent=1, ensure_ascii=False))
    elif args.action == "round":
        print(json.dumps(into_round(wait_for_client(), not args.watch_intro), indent=1, ensure_ascii=False))
    elif args.action == "scenario":
        options = {"full": args.full or None, "hero_name": args.hero, "command": args.command, "ticks": args.ticks,
                   "kind": args.kind, "event": args.event}
        return run_scenario(args.name, faction=args.faction, **{key: value for key, value in options.items() if value is not None})
    elif args.action == "c":
        print(json.dumps(Client()(args.cmd, **dict(map(field, args.fields))), indent=1, ensure_ascii=False))
    return 0


if __name__ == "__main__":
    sys.exit(main())
