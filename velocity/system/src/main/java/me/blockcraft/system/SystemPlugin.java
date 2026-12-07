package me.blockcraft.system;

import me.blockcraft.common.network.operation.OperationResult;
import me.blockcraft.common.settings.PlayerSetting;
import me.blockcraft.system.duel.DuelChallenges;

import com.google.inject.Inject;
import com.velocitypowered.api.command.BrigadierCommand;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.event.proxy.ProxyShutdownEvent;
import com.velocitypowered.api.plugin.Dependency;
import com.velocitypowered.api.plugin.Plugin;
import com.velocitypowered.api.plugin.annotation.DataDirectory;
import com.velocitypowered.api.proxy.ProxyServer;
import me.blockcraft.build.BuildConstants;
import me.blockcraft.common.anticheat.AnticheatEvidenceRepository;
import me.blockcraft.common.calendar.ForcedOccasions;
import me.blockcraft.common.chat.ChatFilter;
import me.blockcraft.common.coins.CoinsRepository;
import me.blockcraft.common.db.Database;
import me.blockcraft.common.elo.EloRepository;
import me.blockcraft.common.db.DatabaseException;
import me.blockcraft.common.db.QuietMode;
import me.blockcraft.common.ignore.IgnoreRepository;
import me.blockcraft.common.message.Messages;
import me.blockcraft.common.moderation.LoginRepository;
import me.blockcraft.common.moderation.ModerationRepositories;
import me.blockcraft.common.moderation.PlayerAddressRepository;
import me.blockcraft.common.moderation.PunishmentCatalogRepository;
import me.blockcraft.common.moderation.PunishmentType;
import me.blockcraft.common.moderation.StaffActionRepository;
import me.blockcraft.common.network.GroupStateRepository;
import me.blockcraft.common.network.RejoinRepository;
import me.blockcraft.common.network.ServerRepository;
import me.blockcraft.common.network.operation.NetworkRequest;
import me.blockcraft.common.settings.PlayerSettingRepository;
import me.blockcraft.common.shop.Premium;
import me.blockcraft.common.welcome.GreetingRepository;
import me.blockcraft.system.alt.AddressHasher;
import me.blockcraft.system.command.CommandSupport;
import me.blockcraft.system.command.moderation.CheckCommand;
import me.blockcraft.system.command.moderation.HistoryCommand;
import me.blockcraft.system.command.moderation.KickCommand;
import me.blockcraft.system.command.moderation.PunishmentCommands;
import me.blockcraft.system.command.moderation.StrafeCommand;
import me.blockcraft.system.command.moderation.StrafeOffers;
import me.blockcraft.system.command.moderation.StrikeCommands;
import me.blockcraft.system.command.moderation.WarnCommands;
import me.blockcraft.system.command.moderation.WerbungCommand;
import me.blockcraft.system.command.player.DiscordCommand;
import me.blockcraft.system.command.player.FriendCommand;
import me.blockcraft.system.command.player.HubCommand;
import me.blockcraft.system.command.player.IgnoreCommand;
import me.blockcraft.system.command.player.InfoCommand;
import me.blockcraft.system.command.player.MessageCommand;
import me.blockcraft.system.command.player.JoinMeCommand;
import me.blockcraft.system.command.player.ModCommand;
import me.blockcraft.system.command.player.OnlineCommand;
import me.blockcraft.system.command.player.PartyChatCommand;
import me.blockcraft.system.command.player.PartyCommand;
import me.blockcraft.system.command.player.PingCommand;
import me.blockcraft.system.command.player.PlayCommand;
import me.blockcraft.system.command.player.RankedCommand;
import me.blockcraft.system.command.player.RejoinCommand;
import me.blockcraft.system.command.player.PlaytimeCommand;
import me.blockcraft.system.command.player.PremiumCommand;
import me.blockcraft.system.command.player.SeenCommand;
import me.blockcraft.system.command.player.SupportCommand;
import me.blockcraft.system.command.player.YouTuberCommand;
import me.blockcraft.system.command.staff.AltsCommand;
import me.blockcraft.system.command.staff.BroadcastCommand;
import me.blockcraft.system.command.staff.ChatSlowCommand;
import me.blockcraft.system.command.staff.ClearChatCommand;
import me.blockcraft.system.command.staff.EventCommand;
import me.blockcraft.system.command.staff.FindCommand;
import me.blockcraft.system.command.staff.GlobalMuteCommand;
import me.blockcraft.system.command.staff.GotoCommand;
import me.blockcraft.system.command.staff.ListCommand;
import me.blockcraft.system.command.staff.RankCommand;
import me.blockcraft.system.command.staff.MotdCommand;
import me.blockcraft.system.command.staff.RestartCommand;
import me.blockcraft.system.command.staff.ServerJoinCommand;
import me.blockcraft.system.command.staff.ServersCommand;
import me.blockcraft.system.command.staff.SetMaxCommand;
import me.blockcraft.system.command.staff.StaffLogCommand;
import me.blockcraft.system.command.staff.TeamChatCommand;
import me.blockcraft.system.command.staff.WartungenCommand;
import me.blockcraft.system.command.staff.WhoisCommand;
import me.blockcraft.system.friends.FriendListener;
import me.blockcraft.system.friends.FriendManager;
import me.blockcraft.system.friends.FriendRepository;
import me.blockcraft.system.friends.SpectateRequests;
import me.blockcraft.system.ignore.IgnoreList;
import me.blockcraft.system.listener.CommandListener;
import me.blockcraft.system.listener.ClientVersionListener;
import me.blockcraft.system.listener.FreezeQuitListener;
import me.blockcraft.system.listener.ClientModGate;
import me.blockcraft.system.listener.FreezeSwitchListener;
import me.blockcraft.system.listener.KickListener;
import me.blockcraft.system.listener.LoginListener;
import me.blockcraft.system.listener.OperationListener;
import me.blockcraft.system.listener.ProxyMessageListener;
import me.blockcraft.system.listener.TabHeaderListener;
import me.blockcraft.system.listener.TeamNetworkListener;
import me.blockcraft.system.listener.VanishSwitchListener;
import me.blockcraft.system.listener.WatchListener;
import me.blockcraft.system.moderation.ModerationActions;
import me.blockcraft.system.moderation.MuteGate;
import me.blockcraft.system.moderation.PrivateChatGate;
import me.blockcraft.system.moderation.PunishmentService;
import me.blockcraft.system.report.Reports;
import me.blockcraft.system.motd.MotdListener;
import me.blockcraft.system.motd.ReturningPlayers;
import me.blockcraft.system.network.HostDisk;
import me.blockcraft.system.network.HostMemory;
import me.blockcraft.system.network.Incidents;
import me.blockcraft.system.network.LagAlert;
import me.blockcraft.system.network.LobbyAlert;
import me.blockcraft.system.network.OnDemand;
import me.blockcraft.system.network.OnDemandServers;
import me.blockcraft.system.network.Rejoins;
import me.blockcraft.system.network.ServerDirectory;
import me.blockcraft.system.network.ServerDiscovery;
import me.blockcraft.system.network.WakerClient;
import me.blockcraft.system.pack.NetworkPack;
import me.blockcraft.system.party.PartyListener;
import me.blockcraft.system.party.PartyManager;
import me.blockcraft.system.ranked.RankedQueue;
import me.blockcraft.system.support.SupportListener;
import me.blockcraft.system.support.SupportSessions;
import me.blockcraft.system.task.AutoBroadcast;
import me.blockcraft.system.task.DailySchedule;
import me.blockcraft.system.welcome.Anniversaries;
import me.blockcraft.system.welcome.Newcomers;
import org.slf4j.Logger;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

@Plugin(id = "blockcraft-system", name = "BlockcraftSystem", version = BuildConstants.VERSION, authors = {"Aquitano"},
        dependencies = {@Dependency(id = "luckperms", optional = true)})
public final class SystemPlugin {

    private final ProxyServer proxy;
    private final Logger logger;
    private final Path dataDirectory;
    private Database database;
    private CompletableFuture<Void> occupancyWrites = CompletableFuture.completedFuture(null);
    private Optional<NetworkPack> pack = Optional.empty();
    private Optional<Incidents> incidents = Optional.empty();

    @Inject
    public SystemPlugin(ProxyServer proxy, Logger logger, @DataDirectory Path dataDirectory) {
        this.proxy = proxy;
        this.logger = logger;
        this.dataDirectory = dataDirectory;
    }

    @Subscribe
    public void onInit(ProxyInitializeEvent event) {
        try {
            enable();
        } catch (RuntimeException e) {
            logger.error("BlockcraftSystem failed to start; stopping the proxy so nobody joins without bans and mutes", e);
            proxy.shutdown();
        }
    }

    private void enable() {
        var config = SystemConfig.load(dataDirectory.resolve("config.yml"), () -> getClass().getResourceAsStream("/config.yml"));
        var messages = Messages.load(dataDirectory, () -> getClass().getResourceAsStream("/messages.yml"), () -> getClass().getResourceAsStream("/messages.en.yml"), config.networkTags());
        var quiet = new QuietMode(config.quietAfter());
        quiet.subscribe(state -> logger.info(switch (state) {
            case QUIET -> "Nobody online, leaving the database alone until someone joins";
            case ACTIVE -> "Someone joined, using the database again";
        }));
        database = Database.connect(config.database(), "BlockcraftSystem", quiet);
        database.migrate();
        var repositories = ModerationRepositories.create(database);
        var servers = new ServerRepository(database);
        var incidents = new Incidents(dataDirectory.resolve("incidents"), config, messages, logger);
        this.incidents = Optional.of(incidents);
        var playerSettings = new PlayerSettingRepository(database);
        var friendships = new FriendRepository(database);
        var addresses = new PlayerAddressRepository(database);
        var catalog = new PunishmentCatalogRepository(database);
        catalog.replace(config.punishments().entrySet().stream()
                .map(preset -> new PunishmentCatalogRepository.Entry(preset.getKey(), preset.getValue().type(), preset.getValue().reason()))
                .toList());

        var settings = new ProxySettings(repositories.settings());
        var forcedOccasions = new ForcedOccasions(repositories.settings(), config.calendar());
        forcedOccasions.reload();
        var visibility = new PlayerVisibility(proxy);
        var choices = new PlayerChoices(playerSettings, proxy::getPlayer);
        var ignores = new IgnoreList(new IgnoreRepository(database));
        var afk = new AfkPlayers();
        var directory = new ServerDirectory(proxy, config.lobbyGroup(), Duration.ofSeconds(config.discovery().seatSeconds()),
                Duration.ofSeconds(config.discovery().maxSnapshotAgeSeconds()),
                counts -> queueOccupancy(servers, counts));
        var parties = new PartyManager(proxy, visibility, choices, ignores, directory, messages);
        var groupStates = new GroupStateRepository(database);
        var onDemand = config.onDemand().enabled()
                ? Optional.of(new OnDemandServers(proxy, new OnDemand(config.onDemand().settings()),
                        new WakerClient(config.onDemand().url(), config.onDemand().token(), incidents, logger), directory,
                        groupStates, messages, logger, choices))
                : Optional.<OnDemandServers>empty();
        if (onDemand.isEmpty()) {
            // Off: no game is shown asleep or starting, whatever an earlier run left in the table.
            proxy.getScheduler().buildTask(this, () -> groupStates.retain(Set.of())).schedule();
        }
        Runnable countPlayers = () -> quiet.observe(
                proxy.getPlayerCount() > 0 || onDemand.filter(OnDemandServers::anyAwake).isPresent(), Instant.now());
        proxy.getScheduler().buildTask(this, countPlayers).repeat(1, TimeUnit.SECONDS).schedule();
        var clientMod = new ClientModGate(config.clientMod(), directory, messages, choices, logger);
        var lobby = new LobbyConnector(directory, parties, config, messages, onDemand, choices, clientMod);
        onDemand.ifPresent(sleeping -> sleeping.connect(lobby));
        var ranked = new RankedQueue(proxy, directory, lobby, parties, visibility, onDemand,
                new EloRepository(database, config.ranked().elo()), config.ranked().queue(), messages, logger, Clock.system(config.calendar().zone()), choices);
        var punishments = new PunishmentService(proxy, repositories.punishments(), messages, choices, visibility);
        var challenges = new DuelChallenges(proxy, directory, lobby, parties, ranked,
                visibility, choices, ignores, onDemand, messages, Clock.systemUTC(), config);
        var muteGate = new MuteGate(repositories.punishments(), punishments, player -> choices.messages(messages, player), logger);
        var spectating = new SpectateRequests(directory);
        var anniversaries = new Anniversaries(proxy, config.calendar(), database);
        var support = new CommandSupport(visibility, messages, choices::language);
        var networkPack = NetworkPack.start(proxy, config.resourcePack(), dataDirectory, logger, directory::groupOf,
                support::messages, choices::language);
        var lookup = new PlayerLookup(proxy, visibility, repositories.players(), support::messages);
        var friends = new FriendManager(proxy, lookup, visibility, choices, ignores, directory, spectating, friendships, anniversaries,
                config, messages);
        var supportSessions = new SupportSessions();
        var playtime = new Playtime(repositories.players(), logger);
        var staffButtons = new StaffButtons(support::messages);
        var moderationActions = new ModerationActions(support, lookup, punishments, config);
        var reports = Reports.load(proxy, logger, messages, config.reportCooldown(), database, lookup, visibility, choices, playerSettings, support);
        register(reports.command().create());
        proxy.getEventManager().register(this, new OperationListener(proxy, (player, request) -> switch (request) {
            case NetworkRequest.SubmitReport report -> reports.service().submit(player, report.target(), report.reason());
            case NetworkRequest.ClaimReport report -> reports.service().claim(player, report.reportId());
            case NetworkRequest.SetLanguage selection -> {
                var result = choices.save(player, PlayerSetting.LANGUAGE, selection.language().key());
                if (result == OperationResult.APPLIED) {
                    proxy.getPlayer(player.getUniqueId()).ifPresent(networkPack::languageChanged);
                }
                yield result;
            }
            case NetworkRequest.SetWeaponStyle selection -> choices.saveWeaponStyle(player, selection.style());
            case NetworkRequest.TimedPunishment punishment -> moderationActions.timed(player, punishment.target(),
                    punishment.type(), Optional.of(Duration.ofSeconds(punishment.seconds())), punishment.reason());
            case NetworkRequest.PresetPunishment punishment -> moderationActions.preset(player, punishment.target(), punishment.number());
        }, support::messages, task -> proxy.getScheduler().buildTask(this, task).schedule(), logger));

        var tabHeader = new TabHeaderListener(proxy, visibility, config, messages, choices, directory);

        var events = proxy.getEventManager();
        events.register(this, new ClientVersionListener(BuildConstants.MINECRAFT, messages));
        var newcomers = new Newcomers(this, proxy, directory, new GreetingRepository(database), config.welcome(), messages, logger, choices);
        var rejoins = new Rejoins(this, proxy, directory, new RejoinRepository(database), messages, logger, choices);
        var addressHasher = AddressHasher.load(dataDirectory);
        events.register(this, new LoginListener(this, proxy, config, settings, new LoginRepository(database), addressHasher,
                punishments, lobby, rejoins, newcomers, anniversaries, messages, logger, choices, visibility, ignores));
        events.register(this, anniversaries);
        events.register(this, visibility);
        events.register(this, choices);
        events.register(this, ignores);
        events.register(this, afk);
        events.register(this, tabHeader);
        events.register(this, new CommandListener(config, support::messages));
        events.register(this, new TeamNetworkListener(proxy.getCommandManager(), support::messages));
        events.register(this, new KickListener(lobby, support::messages));
        events.register(this, rejoins);
        events.register(this, ranked);
        events.register(this, challenges);
        events.register(this, new ProxyMessageListener(proxy, lobby, visibility, choices, afk, friends, tabHeader,
                logger, () -> pack, challenges, incidents));
        var returning = new ReturningPlayers(addressHasher, repositories.players(), choices, friends,
                config.serverListCache(), config.serverListFriends(), quiet, logger);
        events.register(this, new MotdListener(visibility, config, settings, returning, messages, dataDirectory, logger));
        events.register(this, directory);
        onDemand.ifPresent(sleeping -> events.register(this, sleeping));
        events.register(this, new PartyListener(parties));
        events.register(this, new FriendListener(friends, visibility, logger));
        events.register(this, new SupportListener(supportSessions, support));
        events.register(this, new WatchListener(this, proxy, repositories.watches(), config.watchRecent(), config.alts().retention(),
                support, staffButtons, logger));
        events.register(this, new FreezeQuitListener(this, proxy, repositories.frozen(), punishments, moderationActions,
                config.freeze(), support, staffButtons, logger));
        events.register(this, new FreezeSwitchListener(repositories.frozen(), support, config.playerReadLimit(), logger));
        events.register(this, clientMod);
        events.register(this, new VanishSwitchListener(this, proxy, repositories.vanish(), visibility, logger));
        events.register(this, playtime);
        events.register(this, networkPack);
        pack = Optional.of(networkPack);

        var punishmentCommands = new PunishmentCommands(support, lookup, moderationActions, repositories.punishments());
        for (var type : PunishmentType.values()) {
            punishmentCommands.create(type).forEach(this::register);
        }
        register(new KickCommand(support, proxy, lookup).create());
        register(new CheckCommand(support, lookup, punishments).create());
        register(new HistoryCommand(support, lookup, punishments, config).create());
        var staffActions = new StaffActionRepository(database);
        register(new StaffLogCommand(support, lookup, staffActions, config, staffButtons).create());
        var strafeOffers = new StrafeOffers();
        register(new StrafeCommand(support, moderationActions, config, strafeOffers).create());
        new StrikeCommands(support, lookup, repositories.strikes(), punishments, config, messages).create().forEach(this::register);
        new WarnCommands(support, proxy, lookup, visibility, repositories.warns(), config, messages, strafeOffers).create()
                .forEach(this::register);
        register(new WerbungCommand(support, lookup, repositories.adLog(), messages).create());

        register(new TeamChatCommand(support, proxy, messages).create());
        register(new FindCommand(support, lookup).create());
        register(new GotoCommand(support, lookup, directory, messages).create());
        register(new ClearChatCommand(support).create(), "clearchat");
        register(new GlobalMuteCommand(support, proxy, settings, messages).create());
        register(new ChatSlowCommand(support, proxy, settings, messages).create());
        register(new BroadcastCommand(support, proxy, staffActions, config.broadcastCooldown(), messages, logger).create());
        register(new WartungenCommand(this, support, proxy, settings).create());
        register(new RestartCommand(this, support, proxy, messages).create());
        if (proxy.getPluginManager().isLoaded("luckperms")) {
            register(new RankCommand(support, lookup, staffActions, new Premium(database), config.calendar().zone(), logger).create());
        }
        register(new SetMaxCommand(support, config).create());
        register(new MotdCommand(support, config).create());
        register(new EventCommand(support, config.calendar(), forcedOccasions, staffActions, messages, logger).create());
        register(new ServersCommand(support, servers, config).create());
        register(new ListCommand(support, visibility).create());
        register(new WhoisCommand(support, lookup, repositories.players(), repositories.strikes(), repositories.warns(),
                punishments, playtime, new CoinsRepository(database), addresses, config.alts().retention()).create());
        register(new AltsCommand(support, lookup, addresses, config.alts().retention()).create());

        register(new HubCommand(support, lobby).create(), "h", "lobby", "l");
        register(new PlayCommand(support, lobby).create());
        register(new RejoinCommand(support, rejoins).create());
        register(new RankedCommand(support, ranked).create());
        var privateChat = new PrivateChatGate(proxy, muteGate, ChatFilter.load(dataDirectory, config.network().addresses()), repositories.adLog(), staffButtons,
                config.privateChatCooldown(), support, logger);
        events.register(this, privateChat);
        var privateMessages = new MessageCommand(support, proxy, visibility, lookup, choices, ignores, afk, privateChat, messages);
        events.register(this, privateMessages);
        register(privateMessages.msg(), "tell", "w");
        register(privateMessages.reply(), "reply");
        var ignoreCommands = new IgnoreCommand(support, lookup, visibility, ignores, config);
        register(ignoreCommands.ignore());
        register(ignoreCommands.unignore());
        var friendCommands = new FriendCommand(support, friends);
        register(friendCommands.create());
        register(friendCommands.list());
        register(new PartyCommand(support, lookup, parties).create());
        register(challenges.command(support));
        register(new PartyChatCommand(support, parties, privateChat).create());
        var joinMe = new JoinMeCommand(support, proxy, visibility, ignores, config, directory, messages);
        register(joinMe.create());
        register(new ServerJoinCommand(support, proxy, directory, joinMe).create());
        register(new SupportCommand(support, proxy, supportSessions, muteGate, messages).create());
        register(new YouTuberCommand(support).create(), "youtube", "yt");
        register(new PremiumCommand(support).create(), "shop");
        register(new DiscordCommand(support).create());
        register(new PingCommand(support).create());
        register(new ModCommand(support, proxy).create());
        register(new OnlineCommand(support, visibility).create());
        register(new SeenCommand(support, visibility, repositories.players(), directory).create());
        register(new PlaytimeCommand(support, lookup, repositories.players(), playtime).create());
        for (var info : config.infoCommands()) {
            if (!messages.has(InfoCommand.messageKey(info.name())) || proxy.getCommandManager().hasCommand(info.name())) {
                logger.warn("Skipping info command /{}: it has no {} lines or the name is taken", info.name(),
                        InfoCommand.messageKey(info.name()));
                continue;
            }
            register(InfoCommand.create(support, info.name()), info.aliases().toArray(String[]::new));
        }

        var lobbyAlert = new LobbyAlert(proxy, directory, config, messages, incidents, logger);
        var lagAlert = new LagAlert(config, messages, incidents, logger);
        var discovery = new ServerDiscovery(proxy, quiet, servers, directory, lobbyAlert, lagAlert, incidents,
                config.discovery().staleSeconds(), () -> onDemand.ifPresent(OnDemandServers::poll), logger);
        events.register(this, discovery);
        proxy.getScheduler().buildTask(this, quiet.whileActive(discovery))
                .repeat(config.discovery().pollSeconds(), TimeUnit.SECONDS)
                .schedule();
        Runnable discoverNow = () -> proxy.getScheduler().buildTask(this, discovery).schedule();
        database.listen("bc_servers", server -> discoverNow.run(), discoverNow);
        forcedOccasions.follow(database);
        proxy.getScheduler().buildTask(this, new HostMemory(config.alerts(), incidents, logger))
                .repeat(config.alerts().pollSeconds(), TimeUnit.SECONDS)
                .schedule();
        proxy.getScheduler().buildTask(this, new HostDisk(dataDirectory, config.alerts().minFreeDiskPercent(), incidents,
                        logger))
                .repeat(config.alerts().pollSeconds(), TimeUnit.SECONDS)
                .schedule();
        var anticheatEvidence = new AnticheatEvidenceRepository(database);
        proxy.getScheduler().buildTask(this,
                        quiet.whileActive(() -> pruneAnticheatEvidence(anticheatEvidence, config.anticheatHistory())))
                .repeat(1, TimeUnit.HOURS)
                .schedule();
        proxy.getScheduler().buildTask(this, tabHeader)
                .repeat(config.tabRefreshSeconds(), TimeUnit.SECONDS)
                .schedule();
        proxy.getScheduler().buildTask(this, ranked::tick).repeat(1, TimeUnit.SECONDS).schedule();
        proxy.getScheduler().buildTask(this, challenges::tick).repeat(1, TimeUnit.SECONDS).schedule();
        proxy.getScheduler().buildTask(this, quiet.whileActive(friends::purgeExpiredRequests))
                .repeat(config.friends().requestMinutes(), TimeUnit.MINUTES)
                .schedule();
        proxy.getScheduler().buildTask(this, quiet.whileActive(() -> {
                    try {
                        friends.announceAnniversaries();
                    } catch (DatabaseException e) {
                        logger.warn("Could not announce friendship anniversaries", e);
                    }
                }))
                .repeat(1, TimeUnit.MINUTES)
                .schedule();
        proxy.getScheduler().buildTask(this, quiet.whileActive(() -> {
                    try {
                        forcedOccasions.reload();
                    } catch (DatabaseException e) {
                        logger.warn("Could not read the forced occasions", e);
                    }
                }))
                .delay(config.calendarPollSeconds(), TimeUnit.SECONDS)
                .repeat(config.calendarPollSeconds(), TimeUnit.SECONDS)
                .schedule();
        proxy.getScheduler().buildTask(this, new AutoBroadcast(proxy, lobby, support::messages))
                .repeat(config.autoBroadcastMinutes(), TimeUnit.MINUTES)
                .schedule();
        DailySchedule.at(config.joinMe().resetHour(), config.calendar().zone(), proxy.getScheduler(), this, joinMe::resetDailyUses);
        DailySchedule.at(config.alts().purgeHour(), config.calendar().zone(), proxy.getScheduler(), this, () -> purgeAddresses(addresses, config.alts().retention()));
        logger.info("BlockcraftSystem enabled");
    }

    @Subscribe
    public void onShutdown(ProxyShutdownEvent event) {
        pack.ifPresent(NetworkPack::stop);
        incidents.ifPresent(Incidents::close);
        if (database != null) {
            database.close();
        }
    }

    private synchronized void queueOccupancy(ServerRepository servers, Map<String, Integer> counts) {
        occupancyWrites = occupancyWrites.handleAsync((ignored, failure) -> {
            storeOccupancy(servers, counts);
            return null;
        }, task -> proxy.getScheduler().buildTask(this, task).schedule());
    }

    private void storeOccupancy(ServerRepository servers, Map<String, Integer> counts) {
        try {
            servers.occupancy(counts);
        } catch (DatabaseException e) {
            logger.warn("Could not store how many players the proxy counts on {}", counts.keySet(), e);
        }
    }

    private void purgeAddresses(PlayerAddressRepository addresses, Duration retention) {
        try {
            int removed = addresses.purge(retention);
            logger.info("Purged {} address hashes older than {} days", removed, retention.toDays());
        } catch (DatabaseException e) {
            logger.warn("Could not purge expired address hashes", e);
        }
    }

    private void pruneAnticheatEvidence(AnticheatEvidenceRepository evidence, SystemConfig.AnticheatHistory history) {
        try {
            evidence.prune(history.days(), history.maxEntries());
        } catch (DatabaseException e) {
            logger.warn("Could not prune the anticheat evidence", e);
        }
    }

    private void register(BrigadierCommand command, String... aliases) {
        var commandManager = proxy.getCommandManager();
        commandManager.register(commandManager.metaBuilder(command).aliases(aliases).plugin(this).build(), command);
    }
}
