package me.blockcraft.client;

import me.blockcraft.client.protocol.FireMode;
import me.blockcraft.client.protocol.Handling;
import me.blockcraft.client.protocol.Heat;
import me.blockcraft.client.protocol.Spread;
import me.blockcraft.client.protocol.ToClient;
import me.blockcraft.client.protocol.ToServer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.Consumer;

/**
 * The blaster in the player's hands while a Sternenfront server has sent its arsenal. The mod decides here when a shot
 * leaves, by the rules the server checks it against: fire mode, interval, heat, bursts, and a gun held down for a moment
 * after a sprint. Each bolt goes to the server as a numbered shot along the look it left at, and is drawn at once.
 * The server reports back what it refused and how hot the gun is, which corrects what was predicted here.
 * <p>
 * Without an arsenal, with no blaster in hand, as a passenger or behind a screen, every click stays the game's own.
 */
public final class Combat {

    /** A click this many ticks before the gun is ready fires once it is, rather than going unanswered. */
    private static final int PULL_BUFFER_TICKS = 3;
    private static final int HELLO_EVERY_TICKS = 20;
    private static final long LONG_AGO = Long.MIN_VALUE / 2;
    private static final String HOTBAR_ITEM = "blockcraft:hotbar_item";
    private static final Logger LOG = LoggerFactory.getLogger("blockcraft");

    /** What a press of right click with a blaster turned out to be, decided as it went down. */
    private enum Press { UNDECIDED, AIM, GAME }

    /** A shot the server has not answered yet: the heat it added here and the bolt drawn for it. */
    private record Sent(int sequence, double heat, Optional<Effects.Bolt> bolt) { }

    private final Consumer<ToServer> send;
    private final Glows glows;
    private final Effects effects = new Effects();
    private final View view = new View();
    private Optional<ToClient.Arsenal> arsenal = Optional.empty();
    private Optional<ToClient.Life> life = Optional.empty();
    private Optional<Heat> heat = Optional.empty();
    private final Deque<Sent> unanswered = new ArrayDeque<>();
    private long tick;
    private long helloAt = LONG_AGO;
    private int nextSequence;
    private int ventSequence = -1;
    private long sprintedAt = LONG_AGO;
    private long scopedSince = LONG_AGO;
    private boolean clicked;
    private boolean triggerDown;
    private Press press = Press.UNDECIDED;
    private boolean aimRaised;
    private long queuedPull = Long.MAX_VALUE;
    private int followUpsLeft;
    private long nextFollowUp;
    private int lifeShots;
    private int lifeRefused;

    Combat(Consumer<ToServer> send, Glows glows) {
        this.send = send;
        this.glows = glows;
    }

    public View view() {
        return view;
    }

    public Effects effects() {
        return effects;
    }

    /** While the mod is tested, the log says how many of a life's shots the server refused. */
    void logLife() {
        if (lifeShots > 0) {
            LOG.info("Blockcraft: {} shots sent last life, {} refused", lifeShots, lifeRefused);
        }
        lifeShots = 0;
        lifeRefused = 0;
    }

    void receive(ToClient message) {
        switch (message) {
            case ToClient.Arsenal received -> {
                if (arsenal.isEmpty()) {
                    LOG.info("Blockcraft: the server sent an arsenal of {} blasters", received.weapons().size());
                }
                arsenal = Optional.of(received);
                if (heat.isEmpty()) {
                    heat = Optional.of(new Heat(received.heat()));
                }
            }
            case ToClient.Life received -> {
                logLife();
                life = Optional.of(received);
                nextSequence = received.nextSequence();
                heat = arsenal.map(known -> new Heat(known.heat()));
                unanswered.clear();
                ventSequence = -1;
                sprintedAt = LONG_AGO;
                queuedPull = Long.MAX_VALUE;
                followUpsLeft = 0;
            }
            case ToClient.WeaponState state -> correct(state);
            case ToClient.Bolt bolt -> arsenal.ifPresent(known -> effects.launched(bolt, known.look()));
            case ToClient.Stopped stopped -> effects.stop(stopped.bolt(), stopped.distance());
            case ToClient.Deflected deflected -> glows.deflected(deflected);
            case ToClient.Impact impact -> glows.impact(impact);
            case ToClient.ForceLightning lightning -> glows.lightning(lightning);
            case ToClient.Beacon beacon -> glows.beacon(beacon);
        }
    }

    /** The blaster in the main hand, as the arsenal describes it. */
    private Optional<ToClient.Weapon> held(LocalPlayer player) {
        var data = player.getMainHandItem().get(DataComponents.CUSTOM_DATA);
        if (data == null) {
            return Optional.empty();
        }
        var id = data.copyTag().getCompound("PublicBukkitValues").flatMap(values -> values.getString(HOTBAR_ITEM));
        return arsenal.flatMap(known -> id.map(known.weapons()::get));
    }

    /** Whether the mod has the controls: a blaster in hand on foot, in the world, with the arsenal known. */
    public boolean controls(Minecraft client) {
        var player = client.player;
        return player != null && client.gui.screen() == null && client.gui.overlay() == null && player.isAlive()
                && !player.isSpectator() && !player.isPassenger() && held(player).isPresent();
    }

    /** Left click went down. True when the mod took it, so the game neither attacks nor swings. */
    public boolean attack(Minecraft client) {
        if (!controls(client)) {
            return false;
        }
        clicked = true;
        return true;
    }

    /**
     * Right click, on its press and each time the game repeats it. With a block under the crosshair while sneaking, the
     * press stays the game's. Otherwise it aims, and a block within reach still gets its use, so the battlefield's
     * devices and secrets answer. An entity under the crosshair gets the press that goes down on it, so a speeder
     * boards, which ends the aim, but not the repeats of a held aim swept across one. True when the game should not use
     * anything.
     */
    public boolean use(Minecraft client) {
        if (!controls(client)) {
            return false;
        }
        var target = client.hitResult;
        boolean atBlock = target instanceof BlockHitResult block && block.getType() != HitResult.Type.MISS;
        boolean pressed = press == Press.UNDECIDED;
        if (pressed) {
            press = atBlock && client.player.isShiftKeyDown() ? Press.GAME : Press.AIM;
        }
        return press == Press.AIM && !atBlock && !(pressed && target instanceof EntityHitResult);
    }

    /** Whether the player fires or aims now, which keeps them from sprinting. */
    public boolean holdsFire(Minecraft client) {
        return controls(client) && (client.options.keyAttack.isDown() || aimRaised || press == Press.AIM && client.options.keyUse.isDown()
                || followUpsLeft > 0 || queuedPull != Long.MAX_VALUE);
    }

    boolean aiming() {
        return aimRaised;
    }

    void startTick(Minecraft client) {
        tick++;
        if (client.player != null && client.player.isSprinting()) {
            sprintedAt = tick;
        }
    }

    void endTick(Minecraft client) {
        var player = client.player;
        if (player == null) {
            return;
        }
        effects.tick(client);
        if (arsenal.isEmpty()) {
            if (tick - helloAt >= HELLO_EVERY_TICKS) {
                helloAt = tick;
                send.accept(new ToServer.Hello());
            }
            view.tick(client, 1, false);
            return;
        }
        heat.ifPresent(gun -> gun.tick(tick));
        var weapon = controls(client) ? held(player) : Optional.<ToClient.Weapon>empty();
        if (weapon.isEmpty() || heat.isEmpty()) {
            letGo(client);
            view.tick(client, 1, false);
            return;
        }
        trigger(client, weapon.get(), heat.get());
        aim(client, weapon.get());
    }

    private void trigger(Minecraft client, ToClient.Weapon weapon, Heat gun) {
        boolean down = client.options.keyAttack.isDown();
        boolean pressed = clicked || down && !triggerDown;
        clicked = false;
        if (pressed) {
            if (!triggerDown) {
                send.accept(new ToServer.Trigger(true));
                triggerDown = true;
            }
            if (gun.venting(tick)) {
                gun.pull(tick);
            } else {
                pull(client, weapon, gun, true);
            }
        } else if (tick >= queuedPull) {
            queuedPull = Long.MAX_VALUE;
            pull(client, weapon, gun, true);
        } else if (down && weapon.mode() == FireMode.AUTOMATIC) {
            pull(client, weapon, gun, false);
        }
        while (followUpsLeft > 0 && tick >= nextFollowUp) {
            followUpsLeft--;
            nextFollowUp += weapon.burstTicks();
            fire(client, weapon, gun, true, 0);
        }
        if (!down && triggerDown) {
            send.accept(new ToServer.Trigger(false));
            triggerDown = false;
        }
    }

    /**
     * One pull of the trigger. A fresh one, a click, is held over when the gun is nearly ready or still coming up from a
     * sprint; a held trigger only fires whenever the gun is ready.
     */
    private void pull(Minecraft client, ToClient.Weapon weapon, Heat gun, boolean fresh) {
        if (life.isEmpty()) {
            return;
        }
        if (lowered(client.player, weapon)) {
            if (fresh) {
                queuedPull = Math.max(tick, sprintedAt + weapon.handling().sprintRecoveryTicks()) + 1;
            }
            return;
        }
        long ready = gun.readyAt(weapon.cooldownTicks());
        if (gun.venting(tick) || tick < ready) {
            if (fresh && !gun.venting(tick) && ready - tick <= PULL_BUFFER_TICKS) {
                queuedPull = ready;
            }
            return;
        }
        var pulled = gun.fire(tick, weapon.cooldownTicks(), weapon.heat());
        if (pulled != Heat.Trigger.FIRED && pulled != Heat.Trigger.OVERHEATED) {
            return;
        }
        int sequence = fire(client, weapon, gun, false, weapon.heat() / 100);
        if (pulled == Heat.Trigger.OVERHEATED) {
            ventSequence = sequence;
        }
        followUpsLeft = weapon.bolts() - 1;
        nextFollowUp = tick + weapon.burstTicks();
        while (followUpsLeft > 0 && tick >= nextFollowUp) {
            followUpsLeft--;
            nextFollowUp += weapon.burstTicks();
            fire(client, weapon, gun, true, 0);
        }
    }

    /** Sends one bolt and draws it; {@code heatShare} is what it added to the gun, as a share of full heat. */
    private int fire(Minecraft client, ToClient.Weapon weapon, Heat gun, boolean followUp, double heatShare) {
        var player = client.player;
        var shown = life.orElseThrow();
        int sequence = nextSequence++;
        float yaw = player.getYRot();
        float pitch = player.getXRot();
        send.accept(new ToServer.Shot(sequence, followUp, yaw, pitch));
        lifeShots++;
        double spread = Handling.spread(weapon.spread(), weapon.handling(), posture(player, weapon), gun.level());
        var direction = Spread.scatter(Spread.Direction.look(yaw, pitch), shown.spreadSeed(), sequence, spread);
        var bolt = effects.shoot(client, sequence, weapon, shown, arsenal.orElseThrow().look(), direction);
        view.kick(weapon.recoil());
        unanswered.add(new Sent(sequence, heatShare, bolt));
        return sequence;
    }

    private void aim(Minecraft client, ToClient.Weapon weapon) {
        boolean useDown = client.options.keyUse.isDown();
        if (!useDown) {
            press = Press.UNDECIDED;
        }
        boolean raised = useDown && press == Press.AIM;
        if (raised != aimRaised) {
            send.accept(new ToServer.Aim(raised));
            aimRaised = raised;
        }
        boolean sights = raised && !lowered(client.player, weapon);
        boolean scoped = sights && weapon.sight().scope();
        if (!scoped) {
            scopedSince = LONG_AGO;
        } else if (scopedSince == LONG_AGO) {
            scopedSince = tick;
        }
        view.tick(client, sights ? weapon.sight().zoom() : 1, scoped);
    }

    /** Everything held goes back to the game: the server hears the trigger and the sights come up empty. */
    private void letGo(Minecraft client) {
        if (triggerDown) {
            send.accept(new ToServer.Trigger(false));
            triggerDown = false;
        }
        if (aimRaised) {
            send.accept(new ToServer.Aim(false));
            aimRaised = false;
        }
        if (!client.options.keyUse.isDown()) {
            press = Press.UNDECIDED;
        }
        clicked = false;
        queuedPull = Long.MAX_VALUE;
        followUpsLeft = 0;
        scopedSince = LONG_AGO;
    }

    private boolean lowered(LocalPlayer player, ToClient.Weapon weapon) {
        return player.isSprinting() || weapon.handling().lowered(sprintedAt, tick);
    }

    private Handling.Posture posture(LocalPlayer player, ToClient.Weapon weapon) {
        var input = player.input.keyPresses;
        boolean sights = aimRaised && !lowered(player, weapon);
        return new Handling.Posture(input.forward() || input.backward() || input.left() || input.right(), sights,
                !player.onGround() && !player.isPassenger(),
                sights && weapon.sight().scope() && scopedSince != LONG_AGO ? OptionalInt.of((int) (tick - scopedSince)) : OptionalInt.empty());
    }

    /**
     * The server's word on the gun. Refused shots lose their bolts, and the heat becomes the server's plus what the shots
     * it has not seen yet added. A vent this client predicted from such a shot stands until the server sees it, and a
     * shot the server fired without this client, from a speeder's cannon, holds the gun's next shot as its own would.
     */
    private void correct(ToClient.WeaponState state) {
        var refused = new HashSet<>(state.rejected());
        unanswered.removeIf(sent -> {
            boolean gone = refused.contains(sent.sequence());
            if (gone) {
                lifeRefused++;
                sent.bolt().ifPresent(effects::cancel);
            }
            return gone || sent.sequence() <= state.acknowledged();
        });
        heat.ifPresent(gun -> {
            state.firedElsewhereAgo().ifPresent(ago -> gun.firedElsewhere(tick - ago));
            double pending = unanswered.stream().mapToDouble(Sent::heat).sum();
            boolean ownVent = ventSequence > state.acknowledged() && gun.venting(tick);
            gun.correct(tick, state.heat() + pending, ownVent ? gun.ventTicks(tick) : state.ventTicks(),
                    ownVent ? gun.window(tick) : state.window());
        });
    }
}
