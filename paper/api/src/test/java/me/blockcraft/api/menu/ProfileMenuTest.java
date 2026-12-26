package me.blockcraft.api.menu;

import me.blockcraft.api.game.StatsTable;
import me.blockcraft.api.pack.UiFont;
import me.blockcraft.common.config.YamlFile;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class ProfileMenuTest {

    @Test
    public void defaultStatisticsCardsFitEveryGameInBothLanguages() {
        var config = YamlFile.section(YamlFile.load(getClass().getResourceAsStream("/config.yml")), "profile");
        var games = (List<?>) config.get("games");
        assertEquals(StatsTable.values().length, games.size());
        assertEquals(games.size(), ProfileStatisticsMenu.GAME_SLOTS.size());
        for (String file : List.of("/messages.yml", "/messages.en.yml")) {
            var messages = YamlFile.flatten(YamlFile.load(getClass().getResourceAsStream(file)));
            for (int i = 0; i < games.size(); i++) {
                String name = messages.get("profile.games." + games.get(i)).replaceAll("<[^>]+>", "");
                int columns = ProfileStatisticsMenu.columns(i);
                assertTrue(name, name.length() * UiFont.LABEL_ADVANCE <= 18 * columns - 21);
                assertTrue(name, ProfileStatisticsMenu.GAME_SLOTS.get(i) % 9 + columns <= 9);
            }
        }
    }

    @Test
    public void bothFormsOfAMillionCoinBalanceFitTheBook() {
        for (var coins : List.of("9.000.000", "9,000,000")) {
            assertEquals(46, ProfileScreen.width(coins));
            assertEquals(coins, ProfileScreen.fit(coins, 47));
        }
    }
}
