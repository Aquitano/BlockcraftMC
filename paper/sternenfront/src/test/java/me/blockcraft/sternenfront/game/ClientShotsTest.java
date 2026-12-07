package me.blockcraft.sternenfront.game;

import me.blockcraft.client.protocol.FireMode;
import me.blockcraft.client.protocol.Handling;
import me.blockcraft.client.protocol.Heat;
import me.blockcraft.client.protocol.ToServer;
import org.junit.Test;

import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

import static org.junit.Assert.assertEquals;

public class ClientShotsTest {

    private static final ClientShots.Rules RULES = new ClientShots.Rules(2, 25, 6, 60);
    private static final Blaster.Stats CARBINE = new Blaster.Stats(4, 1.5, 10, 4, 1, 0, 0.01, 4.5, 90, FireMode.AUTOMATIC, 0.5);
    private static final Blaster.Stats REPEATER = new Blaster.Stats(2.5, 1.25, 10, 8, 3, 2, 0.05, 7, 60, FireMode.AUTOMATIC, 0.7);
    private static final Handling.Factors HANDLING = new Handling.Factors(1.4, 0.5, 1.8, 0.5, 12, 5);
    private static final long NEVER_SPRINTED = -1000;

    private final ClientShots shots = new ClientShots();
    private final Heat heat = new Heat(new Heat.Rules(8, 3, 40, 0.2, 0.25));
    private int sequence;

    private static ClientShots.Shooter standing(long tick) {
        return new ClientShots.Shooter(tick, true, false, 0, 0, false, NEVER_SPRINTED);
    }

    private ClientShots.Judged judge(ClientShots.Shooter shooter, Blaster.Stats stats, boolean followUp) {
        return shots.check(new ToServer.Shot(sequence++, followUp, shooter.yaw(), 0), shooter,
                Optional.of(new ClientShots.Gun(stats, HANDLING, heat)), RULES);
    }

    private ClientShots.Verdict fire(ClientShots.Shooter shooter, Blaster.Stats stats, float yaw, boolean followUp) {
        return shots.check(new ToServer.Shot(sequence++, followUp, yaw, 0), shooter,
                Optional.of(new ClientShots.Gun(stats, HANDLING, heat)), RULES).verdict();
    }

    private static ClientShots.Judged followed(int ticksLate) {
        return new ClientShots.Judged(ClientShots.Verdict.FOLLOWED, ticksLate);
    }

    private ClientShots.Verdict fire(long tick) {
        return fire(standing(tick), CARBINE, 0, false);
    }

    @Test
    public void shotsInCadenceFireAndOneWithinTheGraceToo() {
        assertEquals(ClientShots.Verdict.FIRED, fire(100));
        assertEquals(ClientShots.Verdict.FIRED, fire(104));
        assertEquals(ClientShots.Verdict.FIRED, fire(106));
        assertEquals(ClientShots.Verdict.FIRED, fire(110));
    }

    @Test
    public void aShotTooEarlyIsRefusedAndTheGraceNeverQuickensTheGun() {
        assertEquals(ClientShots.Verdict.FIRED, fire(100));
        assertEquals(ClientShots.Verdict.TOO_SOON, fire(101));
        assertEquals(ClientShots.Verdict.FIRED, fire(102));
        assertEquals(ClientShots.Verdict.TOO_SOON, fire(104));
        assertEquals(ClientShots.Verdict.FIRED, fire(106));
    }

    @Test
    public void aShotOutOfTurnIsRefusedAndTheNextInTurnStillCounts() {
        assertEquals(ClientShots.Verdict.FIRED, fire(100));
        sequence = 5;
        assertEquals(ClientShots.Verdict.OUT_OF_TURN, fire(104));
        sequence = 1;
        assertEquals(ClientShots.Verdict.FIRED, fire(104));
        assertEquals(List.of(5), shots.report(heat, 104).orElseThrow().rejected());
    }

    @Test
    public void aVentingGunFiresNothingUntilItsVentIsAlmostOver() {
        var hot = new Blaster.Stats(4, 1.5, 60, 1, 1, 0, 0.01, 4.5, 90, FireMode.AUTOMATIC, 0.5);
        assertEquals(ClientShots.Verdict.FIRED, fire(standing(100), hot, 0, false));
        assertEquals(ClientShots.Verdict.OVERHEATED, fire(standing(101), hot, 0, false));
        assertEquals(ClientShots.Verdict.VENTING, fire(standing(120), hot, 0, false));
        heat.tick(139);
        assertEquals(ClientShots.Verdict.FIRED, fire(standing(139), hot, 0, false));
    }

    @Test
    public void aGunComingUpFromASprintFiresOnlyOnceItIsUp() {
        var comingUp = new ClientShots.Shooter(100, true, false, 0, 0, false, 98);
        assertEquals(ClientShots.Verdict.LOWERED, fire(comingUp, CARBINE, 0, false));
        var upWithinTheGrace = new ClientShots.Shooter(102, true, false, 0, 0, false, 98);
        assertEquals(ClientShots.Verdict.FIRED, fire(upWithinTheGrace, CARBINE, 0, false));
        var sprinting = new ClientShots.Shooter(110, true, false, 0, 0, true, 109);
        assertEquals(ClientShots.Verdict.LOWERED, fire(sprinting, CARBINE, 0, false));
    }

    @Test
    public void aLookFarFromWhatTheServerSawIsRefused() {
        assertEquals(ClientShots.Verdict.OFF_VIEW, fire(standing(100), CARBINE, 40, false));
        assertEquals(ClientShots.Verdict.BAD_LOOK, fire(standing(100), CARBINE, Float.NaN, false));
        assertEquals(ClientShots.Verdict.FIRED, fire(standing(100), CARBINE, 20, false));
    }

    @Test
    public void aReportSaysHowLongAgoTheGunFiredAShotTheClientDidNotSend() {
        heat.fire(100, 4, 7);
        shots.firedElsewhere();
        assertEquals(OptionalInt.of(1), shots.report(heat, 101).orElseThrow().firedElsewhereAgo());
        assertEquals(ClientShots.Verdict.FIRED, fire(104));
        assertEquals(OptionalInt.empty(), shots.report(heat, 104).orElseThrow().firedElsewhereAgo());
    }

    @Test
    public void aBurstOnTimeFiresAsItArrivesAndNoFurther() {
        assertEquals(ClientShots.Verdict.FIRED, fire(standing(100), REPEATER, 0, false));
        assertEquals(followed(0), judge(standing(101), REPEATER, true));
        assertEquals(followed(0), judge(standing(106), REPEATER, true));
        assertEquals(ClientShots.Verdict.NO_BURST, fire(standing(107), REPEATER, 0, true));
    }

    @Test
    public void aSlowClientKeepsItsBurstJudgedWhenEachBoltWasDue() {
        assertEquals(ClientShots.Verdict.FIRED, fire(standing(100), REPEATER, 0, false));
        assertEquals(followed(4), judge(standing(108), REPEATER, true));
        assertEquals(followed(10), judge(standing(116), REPEATER, true));
        assertEquals(ClientShots.Verdict.FIRED, fire(standing(200), REPEATER, 0, false));
        assertEquals(followed(9), judge(standing(213), REPEATER, true));
        assertEquals(followed(21), judge(standing(227), REPEATER, true));
    }

    @Test
    public void aClientThatStallsAfterThePullKeepsItsWholeBurstJudgedWhenItWasDue() {
        assertEquals(ClientShots.Verdict.FIRED, fire(standing(100), REPEATER, 0, false));
        assertEquals(followed(32), judge(standing(136), REPEATER, true));
        assertEquals(followed(30), judge(standing(136), REPEATER, true));
    }

    @Test
    public void aBoltHeldBackIntoAVentCountsAsFiredWhenItWasDue() {
        var overheating = new Blaster.Stats(2.5, 1.25, 100, 8, 3, 2, 0.05, 7, 60, FireMode.AUTOMATIC, 0.7);
        assertEquals(ClientShots.Verdict.OVERHEATED, fire(standing(100), overheating, 0, false));
        assertEquals(ClientShots.Verdict.VENTING, fire(standing(130), overheating, 0, false));
        assertEquals(followed(26), judge(standing(130), overheating, true));
        assertEquals(followed(60), judge(standing(400), overheating, true));
    }

    @Test
    public void aNewLifeEndsTheLastLifesBurstButKeepsCounting() {
        assertEquals(ClientShots.Verdict.FIRED, fire(standing(100), REPEATER, 0, false));
        var dead = new ClientShots.Shooter(101, false, false, 0, 0, false, NEVER_SPRINTED);
        assertEquals(ClientShots.Verdict.OFF_FIELD, fire(dead, REPEATER, 0, true));
        shots.deployed();
        assertEquals(ClientShots.Verdict.NO_BURST, fire(standing(102), REPEATER, 0, true));
        assertEquals(3, shots.expected());
    }

    @Test
    public void aFollowUpIsDueOnTheSpacingOfThePullThatStartedIt() {
        assertEquals(ClientShots.Verdict.FIRED, fire(standing(100), REPEATER, 0, false));
        var slowerBurst = new Blaster.Stats(2.5, 1.25, 10, 8, 3, 6, 0.05, 7, 60, FireMode.AUTOMATIC, 0.7);
        assertEquals(ClientShots.Verdict.FOLLOWED, fire(standing(102), slowerBurst, 0, true));
    }
}
