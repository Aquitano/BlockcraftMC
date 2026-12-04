#!/usr/bin/env python3
"""Check PvP mechanics on the staged Paper build."""

import os
import subprocess
from pathlib import Path
from tempfile import TemporaryDirectory
from zipfile import ZipFile

VERIFY = Path(__file__).resolve().parent
STAGED = VERIFY.parents[1] / "build/docker"
PAPER = STAGED / "paper-server/paper.jar"
API = STAGED / "paper/api/api.jar"


def main():
    if not PAPER.is_file() or not API.is_file():
        raise SystemExit("Run ./gradlew stagePlugins first.")
    with TemporaryDirectory(prefix="blockcraft-combat-") as temporary:
        server = Path(temporary)
        subprocess.run(["java", "-Dpaperclip.patchonly=true", "-jar", PAPER], cwd=server, check=True, timeout=120)
        server_jars = list(server.glob("versions/*/paper-*.jar"))
        libraries = list((server / "libraries").rglob("*.jar"))
        classpath = os.pathsep.join(map(str, [*server_jars, API, *libraries]))
        classes = server / "classes"
        subprocess.run(["javac", "-cp", classpath, "-d", classes, VERIFY / "CombatChecks.java"], check=True)

        plugins = server / "plugins"
        plugins.mkdir()
        with ZipFile(plugins / "CombatChecks.jar", "w") as probe, ZipFile(API) as api:
            for name in api.namelist():
                if name.startswith("me/blockcraft/") and name.endswith(".class"):
                    probe.writestr(name, api.read(name))
            probe.write(classes / "CombatChecks.class", "CombatChecks.class")
            probe.writestr("plugin.yml", 'name: CombatChecks\nversion: 1\nmain: CombatChecks\napi-version: "26.3"\n')

        (server / "eula.txt").write_text("eula=true\n")
        (server / "server.properties").write_text(
            "server-ip=127.0.0.1\nserver-port=0\nonline-mode=false\nenforce-secure-profile=false\n"
            "level-type=minecraft:flat\ngenerate-structures=false\nview-distance=3\nsimulation-distance=3\n"
            'generator-settings={"layers":[{"block":"minecraft:bedrock","height":1}],"biome":"minecraft:plains"}\n'
        )
        result = subprocess.run(
            ["java", "-Xmx1g", "-XX:ActiveProcessorCount=2", "-Dterminal.jline=false", "-Dterminal.ansi=false",
             "-jar", PAPER, "nogui"], cwd=server, stdin=subprocess.DEVNULL, capture_output=True, text=True, timeout=120,
        )
        if result.returncode or "COMBAT_CHECKS_PASS" not in result.stdout:
            print(result.stdout, end="")
            raise SystemExit(result.stderr or "Paper combat checks failed.")
        print("\n".join(line for line in result.stdout.splitlines() if "[CombatChecks]" in line))


if __name__ == "__main__":
    main()
