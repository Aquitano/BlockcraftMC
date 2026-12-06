package me.blockcraft.sternenfront.game;

import org.junit.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.Assert.assertEquals;

public class PostAlertTest {

    @Test
    public void aDefenderHearsOfThePriorityPostFirstThenOfTheFirstAttackedAndNeverOfTheEnemys() {
        var alerts = List.of(new Posts.Alert(0, Faction.HEGEMONIE), new Posts.Alert(1, Faction.KOLONIEN), new Posts.Alert(2, Faction.KOLONIEN));

        assertEquals(Optional.of(alerts.get(2)), Posts.Alert.heard(alerts, Faction.KOLONIEN, post -> post == 2));
        assertEquals(Optional.of(alerts.get(1)), Posts.Alert.heard(alerts, Faction.KOLONIEN, post -> post == 0));
        assertEquals(Optional.empty(), Posts.Alert.heard(alerts.subList(1, 3), Faction.HEGEMONIE, post -> false));
    }
}
