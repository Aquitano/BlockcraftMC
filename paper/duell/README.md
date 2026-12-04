# Duell

`paper/duell` runs 1v1 games in the `duell` group: VS, SG, SuperJump, Sumo and MLG Rush. It resets gameplay between
matches without restarting the server. `/forcemap` decides the mode, as in `/forcemap sumo`, and may add a map for a
mode that has several, as in `/forcemap vs Tippy`.

Two players who meet through `/play duell` vote on the mode, and the lobby countdown runs only once both have clicked
the ready item. A ranked pair starts without it.

## Sumo

The stone ring is generated in `duell:sumo`, so it needs no setup or map. Both players fight with empty hands, and
punches knock back without damage. Falling below the ring gives the opponent a point and resets both players. At the
time limit the player with more points wins, or equal scores draw. Each knockout counts as a kill for stats and XP, and Sumo never earns the
damage-free win achievement.

## Tours

The vote menu offers `Einzelspiel` and `3-Modi-Tour`. A tour needs both players to select it before the countdown ends.
It plays three distinct modes: each player's mode vote nominates one, a forced mode takes one place, and chance fills
the rest. With fewer than three playable modes it falls back to a single game.

- Every tour plays all three games, even at 2:0. Equal game wins after the third game draw the tour.
- Leaving or vanishing during a tour forfeits the whole series.
- The final result grants the win coins, XP and the win or loss once.
- The same pair keeps its choices for a rematch.

## Rating

`rating.enabled` defaults to `false`, so single games and tours are unrated. Enabling it adds a rating choice, and a
series is rated only when both players choose it. A rated series settles Elo once, forfeits included.

## Combat style

1.8 combat has no attack cooldown and deals 1.8's weapon damage. Rods, snowballs, eggs and pearls knock back for no
damage. `pvp.legacy-combat` sets the default, and the other style applies only when both players choose it. MLG Rush
always plays 1.8.

## Ranked queue

`/ranked` in a lobby queues a player for a rated series; parties cannot queue. The proxy pairs players by Elo for the
current season (`ranked` in its `config.yml`) and sends the pair to an empty server of `ranked.group`, starting it if
it sleeps. That server plays their series rated, whatever `rating.enabled` says. A rematch is unrated unless both vote
for it.

The proxy and the Duell servers rate with the `elo` section of `network.yml`. Seasons last three months (`Season`) and
start in January, April, July and October. `/elo` keeps the past seasons' tables.

## Challenges

In the lobby's Duell area, the box between `/lobbyset duel-zone-a` and `duel-zone-b`, players hold a challenge sword.
Striking another player there, or `/duel <player>` anywhere in a lobby, opens the rules: mode, best of 1 or 3, and the
combat style. The invited player accepts by striking back or with the chat button. The proxy then reserves an empty
Duell server and sends both there. Both players must be in lobbies, outside parties and the ranked queue. Challenges
are unrated.

The proxy's `duels` section sets the timeouts and the request cooldown.

## MLG Rush

See [MLG Rush](../mlgrush/README.md#in-duell) for its settings and map file.
