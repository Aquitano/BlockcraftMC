package me.blockcraft.core;

import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.command.CommandRegistry;
import me.blockcraft.api.player.FreezeState;
import me.blockcraft.common.chat.ChatFilter;
import me.blockcraft.common.anticheat.AnticheatEvidenceRepository;
import me.blockcraft.common.config.StrictConfig;
import me.blockcraft.common.config.YamlFile;
import me.blockcraft.common.message.Messages;
import me.blockcraft.common.moderation.ModerationRepositories;
import me.blockcraft.core.command.AchievementsCommand;
import me.blockcraft.core.command.AnticheatCommand;
import me.blockcraft.core.command.BackCommand;
import me.blockcraft.core.command.BackLocations;
import me.blockcraft.core.command.ClearCommand;
import me.blockcraft.core.command.ConnectCommand;
import me.blockcraft.core.command.DayTimeCommand;
import me.blockcraft.core.command.EloCommand;
import me.blockcraft.core.command.EnchantCommand;
import me.blockcraft.core.command.FreezeCommand;
import me.blockcraft.core.command.FlyCommand;
import me.blockcraft.core.command.FoodCommand;
import me.blockcraft.core.command.GamemodeCommand;
import me.blockcraft.core.command.HealCommand;
import me.blockcraft.core.command.InvseeCommand;
import me.blockcraft.core.command.KillCommand;
import me.blockcraft.core.command.LagCommand;
import me.blockcraft.core.command.NearCommand;
import me.blockcraft.core.command.NickCommand;
import me.blockcraft.core.command.PTimeCommand;
import me.blockcraft.core.command.PlayerTimeListener;
import me.blockcraft.core.command.PWeatherCommand;
import me.blockcraft.core.command.ReflashCommand;
import me.blockcraft.core.command.ReportCommand;
import me.blockcraft.core.command.SetHealthCommand;
import me.blockcraft.core.command.SkullCommand;
import me.blockcraft.core.command.SpeedCommand;
import me.blockcraft.core.command.SpectateCommand;
import me.blockcraft.core.command.StaffCommand;
import me.blockcraft.core.command.SudoCommand;
import me.blockcraft.core.command.TeamCommand;
import me.blockcraft.core.command.TrollCommand;
import me.blockcraft.core.command.TpAllCommand;
import me.blockcraft.core.command.TpHereCommand;
import me.blockcraft.core.command.TpCommand;
import me.blockcraft.core.command.VanishCommand;
import me.blockcraft.core.command.WeatherCommand;
import me.blockcraft.core.command.XpCommand;
import me.blockcraft.core.listener.ChatCooldownListener;
import me.blockcraft.core.listener.ChatConfig;
import me.blockcraft.core.listener.ChatFilterListener;
import me.blockcraft.core.listener.ChatFormatListener;
import me.blockcraft.core.listener.GlobalMuteListener;
import me.blockcraft.core.listener.MuteListener;
import me.blockcraft.core.listener.NetworkChat;
import me.blockcraft.core.listener.UnknownCommandListener;
import me.blockcraft.core.staff.FreezeService;
import me.blockcraft.core.staff.AnticheatHistory;
import me.blockcraft.core.staff.FlagBursts;
import me.blockcraft.core.staff.GrimAlerts;
import me.blockcraft.core.staff.InvseeGuard;
import me.blockcraft.core.staff.StaffInventoryRepository;
import me.blockcraft.core.staff.StaffMode;
import me.blockcraft.core.staff.TrollMode;
import me.blockcraft.core.staff.VanishService;
import me.blockcraft.core.nick.NickListener;
import me.blockcraft.core.nick.Nicks;
import me.blockcraft.core.welcome.WelcomeCommittee;
import me.blockcraft.core.welcome.WelcomeConfig;
import me.blockcraft.common.nick.NickRepository;
import me.blockcraft.common.report.ReportRepository;
import me.blockcraft.common.welcome.GreetingRepository;
import org.bukkit.GameMode;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

import java.time.Duration;
import java.util.Set;
import java.util.stream.Collectors;

public final class BlockcraftCorePlugin extends JavaPlugin {

    private AnticheatHistory anticheatHistory;
    private TrollMode trolls;
    private StaffMode staffMode;

    @Override
    public void onEnable() {
        var config = StrictConfig.of("BlockcraftCore config.yml",
                YamlFile.loadWithDefaults(getDataPath().resolve("config.yml"), () -> getResource("config.yml")));
        Set<String> sudoProtected = config.texts("sudo.protected-players").stream().map(String::toLowerCase)
                .collect(Collectors.toUnmodifiableSet());
        var api = BlockcraftApi.get();
        var messages = Messages.load(getDataPath(), () -> getResource("messages.yml"), () -> getResource("messages.en.yml"), api.tags());
        var moderation = ModerationRepositories.create(api.database());
        var chat = ChatConfig.from(config.section("chat"));
        var pluginManager = getServer().getPluginManager();
        pluginManager.registerEvents(new MuteListener(this, moderation.punishments(), messages), this);
        var networkChat = new NetworkChat(moderation.settings(), getSLF4JLogger());
        networkChat.start(this, api.database(), chat.networkRefresh());
        pluginManager.registerEvents(new GlobalMuteListener(this, networkChat, messages), this);
        pluginManager.registerEvents(new ChatCooldownListener(this, chat.cooldown(), networkChat, messages), this);
        var nickRepository = new NickRepository(api.database());
        var nickSection = config.section("nick");
        var nicks = new Nicks(this, nickRepository, nickSection.texts("names"), nickSection.texts("skins"),
                nickSection.texts("ranks"));
        pluginManager.registerEvents(new ChatFilterListener(this, ChatFilter.load(getDataPath(), api.addresses()), api.server().name(), moderation.adLog(), messages,
                nicks), this);
        pluginManager.registerEvents(new NickListener(nicks, messages), this);
        pluginManager.registerEvents(new ChatFormatListener(this, messages, nicks), this);
        pluginManager.registerEvents(new UnknownCommandListener(messages), this);
        pluginManager.registerEvents(new WelcomeCommittee(this, WelcomeConfig.from(config.section("welcome")), new GreetingRepository(api.database()),
                messages), this);
        pluginManager.registerEvents(new PlayerTimeListener(), this);
        var vanish = new VanishService(this, moderation.vanish());
        pluginManager.registerEvents(vanish, this);
        pluginManager.registerEvents(new InvseeGuard(), this);
        var freeze = new FreezeService(this, moderation.frozen(), messages);
        pluginManager.registerEvents(freeze, this);
        getServer().getServicesManager().register(FreezeState.class, freeze::isFrozen, this, ServicePriority.Normal);
        freeze.start();
        var staffInventories = new StaffInventoryRepository(api.database(), api.server().name());
        var audit = api.audit();
        if (config.flag("troll.enabled")) {
            trolls = new TrollMode(this, messages);
            pluginManager.registerEvents(trolls, this);
        }
        staffMode = new StaffMode(this, messages, vanish, freeze, staffInventories, audit, new ReportRepository(api.database()),
                moderation.punishments());
        pluginManager.registerEvents(staffMode, this);
        var anticheat = config.section("anticheat");
        var historySettings = AnticheatHistory.Settings.from(anticheat);
        var evidence = new AnticheatEvidenceRepository(api.database());
        anticheatHistory = new AnticheatHistory(evidence, historySettings, getSLF4JLogger());
        getServer().getScheduler().runTaskTimer(this, api.database().quiet().whileActive(anticheatHistory::maintain),
                1L, 1200L);
        if (pluginManager.isPluginEnabled("GrimAC")) {
            // Grim ships its API in alpha builds; a change there must cost the notices, not core's moderation.
            try {
                GrimAlerts.register(this, messages, api.server().name(),
                        Duration.ofSeconds(Math.clamp(anticheat.integer("notice-cooldown-seconds"), 1, 3600)),
                        anticheatHistory, historySettings.pending(),
                        new FlagBursts(Math.max(2, anticheat.integer("burst-players")),
                                Math.max(1, anticheat.integer("burst-min-violations")),
                                Duration.ofMinutes(Math.clamp(anticheat.integer("burst-minutes"), 1, 60))));
            } catch (LinkageError | RuntimeException e) {
                getSLF4JLogger().error("GrimAC's API did not take the anticheat notices; Grim still alerts on the console", e);
            }
        }
        var back = new BackLocations();
        pluginManager.registerEvents(back, this);
        var nearRadius = new NearCommand.Radius(config.integer("near.default-radius"), config.integer("near.max-radius"));

        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event -> {
            var commands = new CommandRegistry(event.registrar(), messages);
            commands.register(TeamCommand.create(messages));
            if (trolls != null) {
                commands.register(new TrollCommand(trolls, audit, messages).create());
            }
            commands.register(EnchantCommand.create(messages));
            commands.register(FlyCommand.create(audit, messages));
            commands.register(FoodCommand.create(audit, messages), "feed");
            commands.register(GamemodeCommand.create(audit, messages));
            commands.register(GamemodeCommand.shortcut("gms", GameMode.SURVIVAL, audit, messages));
            commands.register(GamemodeCommand.shortcut("gmc", GameMode.CREATIVE, audit, messages));
            commands.register(GamemodeCommand.shortcut("gma", GameMode.ADVENTURE, audit, messages));
            commands.register(GamemodeCommand.shortcut("gmsp", GameMode.SPECTATOR, audit, messages));
            commands.register(HealCommand.create(audit, messages));
            commands.register(InvseeCommand.create(audit, messages));
            commands.register(LagCommand.create(messages), "serverinfo");
            commands.register(SetHealthCommand.create(messages));
            commands.register(SkullCommand.create(messages));
            commands.register(SpeedCommand.create(audit, messages));
            commands.register(SudoCommand.create(audit, messages, sudoProtected));
            commands.register(KillCommand.create(audit, messages));
            commands.register(WeatherCommand.rain(messages));
            commands.register(WeatherCommand.sun(messages));
            commands.register(DayTimeCommand.day(messages));
            commands.register(DayTimeCommand.night(messages));
            commands.register(TpCommand.create(back, audit, messages));
            commands.register(TpHereCommand.create(back, audit, messages));
            commands.register(TpAllCommand.create(back, audit, messages));
            commands.register(BackCommand.create(back, audit, messages));
            commands.register(NearCommand.create(nearRadius, messages));
            commands.register(PTimeCommand.create(messages));
            commands.register(PWeatherCommand.create(messages));
            commands.register(XpCommand.create(messages));
            commands.register(VanishCommand.create(vanish, audit, messages), "vanish");
            commands.register(FreezeCommand.create(freeze, audit, messages));
            commands.register(StaffCommand.create(staffMode));
            commands.register(SpectateCommand.create(staffMode, messages));
            commands.register(ClearCommand.create(audit, messages));
            commands.register(ConnectCommand.create(this, messages));
            commands.register(ReflashCommand.create(this, messages));
            commands.register(NickCommand.create(nicks, audit, messages));
            commands.register(ReportCommand.create(config.texts("report.reasons"), messages));
            commands.register(AnticheatCommand.create(evidence, moderation.players(), historySettings.days(), messages));
            commands.register(AchievementsCommand.create());
            commands.register(EloCommand.create(this, api.elo(), messages));
        });
    }

    @Override
    public void onDisable() {
        if (staffMode != null) {
            staffMode.close();
        }
        if (trolls != null) {
            trolls.close();
        }
        if (anticheatHistory != null) {
            anticheatHistory.close();
        }
    }
}
