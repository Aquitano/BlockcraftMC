# Test the presentations

Use a Java 26.3 client on the dev network with the matching Blockcraft pack and updated plugins. The Sternenfront camera
demo needs `blockcraft.sternenfront.presentation`.

## Check the resource pack

1. Join with server resource packs enabled. The proxy finishes configuration only after the client reports the pack
   applied.
2. Rejoin with server resource packs disabled. The required pack prevents gameplay.
3. Make the pack URL unavailable and join again. A failed download or the load timeout disconnects the player.
4. Rejoin with the pack enabled. A cached pack still reaches the applied state before configuration finishes.

A required pack can refuse entry after a decline, but cannot override the client's saved consent preference.

## Check gameplay effects

1. Level up in any game. A focus effect fades in and out, and the level-up notification and HUD stay visible.
2. In Sternenfront, activate Siege Mode. A holographic screen effect follows a successful activation.
3. Use Force Push. Only the caster gets a focus effect.
4. Trigger another event within two seconds. Effects do not stack or restart.
5. Die, leave the round, or change worlds during an effect. The effect clears before the next life or lobby.

API `presentation.gameplay` and Sternenfront's `presentation.gameplay` set the effects; a duration of zero disables an
event. Gameplay effects never take over the HUD or block input, and a cinematic takes precedence.

## Play the Sternenfront intro

1. In the Sternenfront lobby, run `/sfintro`. Watch the map overview and headquarters shots, the infantry actor's
   salute, and the faction's radio briefing with its chat transcript. No translucent armor stand appears at the camera.
2. Sneak while the radio plays to skip, and repeat with `/sfintro stop`. The intro sounds stop at once, and position,
   game mode, flight and vulnerability return to their previous values.
3. Start a match with two testers. Let one watch the intro and let the other skip. Both deploy at the same time, and
   the round timer and bots start after the shared intro deadline.
4. Disconnect one tester during the intro and rejoin before it ends. The player waits with the match, then deploys.
5. Check the shots for each faction. If a camera enters terrain, adjust `intro.shots` in the Sternenfront operator
   config.

The [Sternenfront intro reference](../sternenfront/README.md#match-intro) covers animation limits and camera configuration.

## Test event presentations

### Battlefront deployment and captures

1. Start a match. The intro ends in black and fades in at the deployment, without the overview flashing or the player
   falling. Join a running match and check the same arrival.
2. Die and choose a controlled post. Respawn fades out, teleports and fades in. If the post is lost during the fade,
   deployment falls back to headquarters.
3. Disconnect or end the round during the fade. The pending deployment is cancelled.
4. Capture a post. A ring in the capturing faction's color expands around it, and an objective banner fades in and out.
5. Run `/sfintro`, then skip. The actor, screen effects and title disappear. In a real match the camera stays until
   the shared deadline.

Sternenfront's `presentation.deployment` and `presentation.capture` set these. Without the pack, deployment is
immediate and the native notifications stay readable.

### Battlefront outlines and combat HUD

1. With the pack, check ally and enemy outlines with each weapon without aiming or sneaking.
2. Put a wall, a closed trapdoor, a thin column and stairs between the viewer and another player. No covered outline
   remains, also on the heavy arms and weapon.
3. Repeat as the relic champion. Its outline follows the same depth checks.
4. Hit an enemy, land a headshot, and kill two quickly. Check the hit and skull markers, their sounds, and the kill
   count, points and hero progress in the lower bar beside health, guard and cooldowns. Check a narrow window and large
   GUI scales for clipping. A capture title keeps its subtitle after a marker.
5. Another game's glowing item or enemy keeps its normal outline. Test vanilla rendering first, since client shader
   packs replace the pack's outline shaders.

### Zombies outage and revive

1. Buy power and wait for an outage. Check the cool screen accent, the low ambient sound and the generator smoke.
2. Repair the generator. The outage audio stops. Repeat with a wave ending, a player downed and a player leaving.
3. With two players, revive a downed one. A gray ring fills green and resets when sneak is released, and an expanding
   ring marks the recovery.
4. End the round during an outage or recovery. No audio or screen effect carries into the lobby.

`/zdebug event power_outage` starts an outage after `/zdebug power`. Zombies' `presentation` sets the effects.

## Reuse presentation ownership

Create a `PresentationScope(plugin)` for one presentation and register cleanup with `scope.own(entity::remove)`,
`scope.own(task::cancel)`, or another action. Closing a scope releases everything once, in reverse order, even if one
cleanup fails. A resource registered after closure is released at once. Use these APIs on the server thread.

`Scenes.play(player, timeline, scope, completion)` takes ownership of the scope, also when startup fails. The scope owns
the visuals, and Scenes owns the camera, so a match-intro skip can remove visuals and keep the camera until the
deadline. After a HOLD skip, frame callbacks must respect `skipped` and create no new visuals.

`ScreenEffects.frame(scope, player, fade, letterbox)`, `ScreenEffects.atmosphere(scope, player, atmosphere)` and
`BlockcraftApi.get().visuals().accent(scope, player, atmosphere, ticks)` give owned screen effects. An older scope
cannot remove a newer owner's effect. These handles control cleanup, not priority, so callers must not start a
presentation while a higher-priority one is active.

## Validate shaders

```sh
./gradlew :resourcepack:generatePresentation
python3 resourcepack/verify_shaders.py --client /path/to/26.3.jar --glslang /path/to/glslangValidator
```

The packs are in `resourcepack/build/split`. Shader validation checks compilation and linking, not how a GPU draws
them.
