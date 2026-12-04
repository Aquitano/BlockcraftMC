# Measure Minecraft performance

Keep captures under `run/performance/`, which Git ignores. The summary tool requires Python 3.10 or newer.
Reading JFR files also requires the JDK's `jfr` executable on `PATH`. It processes recordings locally.

## Record the network for a few days

Enable `docker-compose.jfr.yml` after the production Compose files in `.env`.

```dotenv
COMPOSE_FILE=docker-compose.yml:docker-compose.prod.yml:docker-compose.jfr.yml
```

Use the normal deployment staging step to include the BlockcraftAPI slow-tick listener. During a maintenance window,
recreate the JVM containers so they get the new flags and mounts. These Bash commands assume the game services run on
demand and `story` is off. Run them from the production checkout after enabling the overlay.

```sh
mapfile -t games < <(docker compose config --services | awk '!/^(velocity|lobby|replay|postgres|replay-storage|waker)$/')
for service in velocity lobby replay "${games[@]}"; do
    sudo install -d -m 0750 -o 1000 -g 1000 "run/performance/jfr/$service"
done
docker compose up --no-start --no-deps --force-recreate "${games[@]}"
docker compose up -d --no-deps --force-recreate velocity lobby replay
```

If you run any games continuously, bring those services back up with `docker compose start <game>`. If `story` is in
use, include its profile when listing services and recreate it too. The waker can start the newly created sleeping games.

Each JVM records into a disk ring in its container with a seven-day age limit and a default 512 MiB size limit. Set
`BLOCKCRAFT_JFR_MAX_SIZE` in `.env` to change the size before recreating containers. Each normal shutdown writes the
remaining ring into `run/performance/jfr/<service>/`, including round restarts and waker stops. A forced kill or host
failure can lose the current recording. The overlay disables Spark's background sampler during the capture. Check the
size of exit files with `du -sh run/performance/jfr/*`, and during an extended capture run this daily on the host to keep
exit dumps for seven days:

```sh
find run/performance/jfr -mindepth 2 -maxdepth 2 -type f -name 'hotspot-pid-*.jfr' -mtime +6 -delete
```

After a few days, remove `docker-compose.jfr.yml` from `COMPOSE_FILE` and repeat the two recreation commands with the
same service sets. The old JVMs dump their rings as they stop, and the new ones record nothing. Keep or archive the files
before starting another capture so the next report covers that run alone.

Run the report with JDK 25, on the host or on a copy of the directory:

```sh
mise x java@25 -- java -Xmx256m dev/performance/Hotspots.java run/performance/jfr 20
```

Check the dates first to see how much data each server kept. The report ranks Java methods by sample count and allocation
sites by JFR sample weight, with the nearest sampled plugin frame, the peak heap used after GC and peak JVM RSS. For the
slowest Paper ticks over 50 ms, it lists overlapping GC time and Java samples on the tick thread. A short stall or a
thread waiting on native code or I/O may have no Java samples. Velocity has no tick events.

## Capture a server scenario

The steps below write into `run/performance/`, so create it first (`mkdir -p run/performance`, or
`New-Item -ItemType Directory -Force run/performance` in PowerShell).

1. Start the [local network](../../README.md#run-locally) with the same Paper build, heap settings, map, and player count for each comparison.
2. Allow chunks to load and the JVM to warm up for at least one minute. Keep the server ticking when empty if measuring idle time.
3. In the server console, run `jfr start`. Record a fixed route or interaction sequence for 120 seconds, then run `jfr stop`.
4. Save the filename printed by Paper. Run `mspt` and keep its recent average, minimum, and maximum tick durations with the capture.
5. Summarize the recording from the repository root:

```powershell
python dev/performance/summarize.py jfr run/paper/debug/server-<timestamp>.jfr > run/performance/server-summary.json
```

For Docker, copy the printed recording path out of the service before summarizing it:

```powershell
docker compose cp lobby:/data/debug/server-<timestamp>.jfr run/performance/server.jfr
python dev/performance/summarize.py jfr run/performance/server.jfr
```

Minecraft's JFR tick events contain window averages, so a p99 of them does not describe the slowest individual ticks,
and a low average can hide a pause. Inspect both the `mspt` maximum and JFR GC pauses. CPU percentages use all logical
processors as their denominator, so one saturated server thread can appear as a small percentage. The sampled
Blockcraft frames show where to look; they are not method timings. Check `gc_collections_by_cause` too: `jfr start` and
`jfr stop` each cause a heap-inspection GC, which is recording overhead and not a gameplay pause.

For CPU and GC captures of a local Velocity process, use the JDK tool instead. First find its PID with `jcmd -l`:

```powershell
$javaProcessId = 12345 # Replace with the Velocity PID.
$recording = Join-Path (Get-Location) 'run/performance/velocity.jfr'
jcmd $javaProcessId JFR.start name=blockcraft settings=profile duration=120s "filename=$recording"
```

Wait for the recording to finish before passing it to `summarize.py jfr`.

## Profile a game while playing

Paper bundles Spark. In game, as a player with the `spark` permission, start a profile once the round runs, play its
busiest part for three to five minutes, and stop it before the round ends, since the restart after a round discards
a running profile:

```text
/spark profiler start --thread *
/spark profiler stop --save-to-file
/mspt
```

`--save-to-file` keeps the profile on the server instead of uploading it; copy the printed file out with
`docker compose cp <service>:/data/plugins/spark/<file>.sparkprofile run/performance/`. To find what makes single ticks
slow, record a second run with `--only-ticks-over 50`. Do not start `jfr` during a Spark profile: re-instrumenting the
classes stalls the main thread for seconds, and `jfr stop` forces a full GC.

## Capture client frame times on Windows

Use the [PresentMon console application](https://github.com/GameTechDev/PresentMon/blob/main/README-ConsoleApplication.md)
on the Minecraft process. Select its PID rather than all `javaw.exe` processes, and replace `.\PresentMon.exe` with the
path to the downloaded executable:

```powershell
$clientProcessId = 12345 # Replace with the Minecraft client PID.
.\PresentMon.exe --process_id $clientProcessId --v1_metrics --timed 120 --terminate_after_timed --output_file run/performance/client.csv
python dev/performance/summarize.py frames run/performance/client.csv --column MsBetweenPresents
```

Keep resolution, fullscreen mode, render distance, simulation distance, FPS cap, VSync, resource pack, mods, and shaders
the same between captures, and record cold chunk loading separately. The summary's 1% low is 1000 divided by the mean
duration of the slowest 1% of frames, so compare it only with this summary.

## Compare the same workload

Record the commit, Paper/Velocity/client versions, CPU/GPU, Java version, heap flags, player count, map, and settings
beside each capture. Repeat each scenario three times and compare the middle result. These scenarios exercise the
features in this repository:

- An empty lobby, followed by two players and then the intended player count.
- The same lobby route with effects enabled and disabled. Include trails, pets, holograms, and AFK labels.
- Repeated parkour starts, checkpoint falls, finishes, and leaderboard refreshes on a configured course.
- Menu opening while greeting, reward, and leaderboard queries run. Check delayed replies and database pool pressure.
- A complete round in each game, including kills, spectator messages, rewards, and rematches.
- Seasonal effects on a separate test setup at the appropriate date. Do not change the operating-system clock of a live server.

An FPS increase that comes with missing effects is a behavior change, not a speedup. Bot connections exercise
networking and server ticks but not rendering.
