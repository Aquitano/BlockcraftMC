package me.blockcraft.mlgrush;

import me.blockcraft.api.config.BundledDefaults;
import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.game.ArenaProtection;
import me.blockcraft.api.game.ForceMapCommand;
import me.blockcraft.api.game.GameConfig;
import me.blockcraft.api.game.GameServices;
import me.blockcraft.api.game.StatsTable;
import me.blockcraft.api.game.MapVote;
import me.blockcraft.api.game.StartCommand;
import me.blockcraft.api.game.rush.RushArena;
import me.blockcraft.api.game.rush.MapPool;
import me.blockcraft.api.game.rush.RushConfig;
import me.blockcraft.api.world.WorldProtection;
import me.blockcraft.mlgrush.game.StandaloneRushGame;
import me.blockcraft.mlgrush.listener.ConnectionListener;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.plugin.java.JavaPlugin;

import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public final class MlgRushPlugin extends JavaPlugin {

    private StandaloneRushGame game;

    @Override
    public void onEnable() {
        BundledDefaults.apply(this);
        var config = RushConfig.from(getConfig());
        var gameConfig = GameConfig.from(getConfig());
        var read = BundledDefaults.strict(getConfig());
        int winCoins = read.integer("rewards.win");
        if (read.integer("players.min") != 2 || read.integer("countdown.lobby") < 1 || read.integer("countdown.restart") < 2
                || winCoins < 0) {
            throw new IllegalArgumentException("MLG Rush needs two players, positive countdowns (restart >= 2) and a reward of at least 0");
        }
        var mapsFile = getDataPath().resolve("maps.yml");
        if (Files.notExists(mapsFile)) {
            saveResource("maps.yml", false);
        }
        var maps = MapPool.load(mapsFile, config.arena());
        var map = maps.choose(ThreadLocalRandom.current());
        getSLF4JLogger().info("MLG Rush map: {} ({})", map.key(), map.name());
        var api = BlockcraftApi.get();
        var services = GameServices.load(this, gameConfig, StatsTable.MLGRUSH);
        var arena = new RushArena(map);
        var vote = new MapVote(services.messages(), maps.maps().stream()
                .filter(candidate -> maps.selection().equals("random") || candidate.key().equals(maps.selection()))
                .map(candidate -> new MapVote.Choice(candidate.key(), candidate.name(), List.of())).toList(), Material.SANDSTONE);
        game = new StandaloneRushGame(this, gameConfig, config, winCoins, services.messages(), arena, maps, vote, services.stats(), services.menus());
        services.listen(new ConnectionListener(game),
                new ArenaProtection(() -> false),
                WorldProtection.during(() -> !game.isIngame(), api.buildMode()).rescue(game::lobbySpawn),
                game.hotbar());
        services.commands(commands -> {
            commands.register(StartCommand.of(game.countdown()).build());
            commands.register(ForceMapCommand.create(services.messages(), vote::keys, () -> game.isLobby() && vote.open(), vote::force));
        });
        Bukkit.getOnlinePlayers().forEach(game::join);
        game.refreshPresence();
    }

    @Override
    public void onDisable() {
        if (game != null) {
            game.shutdown();
        }
        Bukkit.getScheduler().cancelTasks(this);
    }
}
