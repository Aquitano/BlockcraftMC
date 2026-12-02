package me.blockcraft.ttt.game;

import org.junit.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.Assert.assertEquals;

public class KarmaLedgerTest {

    private static final UUID PLAYER = UUID.randomUUID();

    private final KarmaLedger ledger = new KarmaLedger(new Karma(1000, 1000, 100, 20, 30, 0.5));

    @Test
    public void aFailedSaveGoesOutWithTheNext() {
        ledger.load(PLAYER, 800);
        ledger.set(PLAYER, 700);
        ledger.failed(ledger.send(List.of(PLAYER)));
        ledger.set(PLAYER, 730);

        assertEquals(Map.of(PLAYER, -70), ledger.send(List.of(PLAYER)));
    }

    @Test
    public void aStoredSaveCountsFromTheSharedTotalAndKeepsWhatWasEarnedSince() {
        ledger.load(PLAYER, 800);
        ledger.set(PLAYER, 700);
        var sent = ledger.send(List.of(PLAYER));
        ledger.set(PLAYER, 720);
        var second = ledger.send(List.of(PLAYER));
        ledger.set(PLAYER, 750);

        ledger.stored(sent, Map.of(PLAYER, 650));

        assertEquals(Map.of(PLAYER, 20), second);
        assertEquals(700, ledger.of(PLAYER));
        assertEquals(Map.of(PLAYER, 30), ledger.send(List.of(PLAYER)));
    }
}
