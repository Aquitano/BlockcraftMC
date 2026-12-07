package me.blockcraft.system;

import com.velocitypowered.api.event.player.ServerPostConnectEvent;
import me.blockcraft.common.message.Language;
import me.blockcraft.common.network.ProxyMessage;
import me.blockcraft.common.network.ProxyMessageCodec;
import me.blockcraft.common.settings.PlayerSettingRepository;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.suggestion.Suggestion;
import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.proxy.Player;
import me.blockcraft.common.chat.ChatFilter;
import me.blockcraft.common.db.Database;
import me.blockcraft.common.db.TestDatabase;
import me.blockcraft.common.ignore.IgnoreRepository;
import me.blockcraft.common.message.Messages;
import me.blockcraft.common.moderation.LoginRepository;
import me.blockcraft.common.moderation.PlayerRepository;
import me.blockcraft.common.moderation.PunishmentRepository;
import me.blockcraft.common.nick.Nick;
import me.blockcraft.common.settings.PlayerSetting;
import me.blockcraft.system.command.CommandSupport;
import me.blockcraft.system.command.player.FriendCommand;
import me.blockcraft.system.command.player.MessageCommand;
import me.blockcraft.system.friends.FriendManager;
import me.blockcraft.system.friends.FriendRepository;
import me.blockcraft.system.ignore.IgnoreList;
import me.blockcraft.system.moderation.MuteGate;
import me.blockcraft.system.moderation.PrivateChatGate;
import me.blockcraft.system.network.ServerDirectory;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.sql.Timestamp;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Uses the same database-per-test PostgreSQL setup as common's integration tests. */
public class SocialCommandsIntegrationTest {

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    @Rule
    public final TestDatabase database = new TestDatabase();

    private Database db;
    private FakeProxy proxy;
    private PlayerVisibility visibility;
    private PlayerChoices choices;
    private IgnoreList ignores;
    private PlayerRepository players;
    private FriendRepository repository;
    private FriendManager friends;
    private Messages messages;
    private SystemConfig config;
    private CommandDispatcher<CommandSource> commands;

    @Before
    public void createSchemaAndCommands() throws Exception {
        db = database.db();
        db.migrate();
        proxy = new FakeProxy();
        visibility = new PlayerVisibility(proxy.server);
        choices = new PlayerChoices(new PlayerSettingRepository(db));
        players = new PlayerRepository(db);
        repository = new FriendRepository(db);
        var data = folder.newFolder().toPath();
        config = SystemConfig.load(data.resolve("config.yml"), () -> getClass().getResourceAsStream("/config.yml"));
        messages = Messages.load(data, () -> getClass().getResourceAsStream("/messages.yml"));
        var lookup = new PlayerLookup(proxy.server, visibility, players, messages);
        ignores = new IgnoreList(new IgnoreRepository(db));
        var directory = new ServerDirectory(proxy.server, "lobby", Duration.ofSeconds(15), counts -> { });
        friends = new FriendManager(proxy.server, lookup, visibility, choices, ignores, directory, null, repository, null, config, messages);
        var support = new CommandSupport(visibility, messages);
        var muteGate = new MuteGate(new PunishmentRepository(db), null, player -> messages, null);
        var privateChat = new PrivateChatGate(proxy.server, muteGate, new ChatFilter(List.of(), List.of(), List.of()), null, null,
                Duration.ZERO, support, null);
        var messaging = new MessageCommand(support, proxy.server, visibility, lookup, choices, ignores, new AfkPlayers(), privateChat, messages);
        commands = new CommandDispatcher<>();
        commands.getRoot().addChild(messaging.msg().getNode());
        commands.getRoot().addChild(messaging.reply().getNode());
        commands.getRoot().addChild(new FriendCommand(support, friends).create().getNode());
    }

    @Test
    public void savedLanguageIsForwardedAndLoadedByANewProxyCache() {
        var player = proxy.join("Traveler");
        var first = proxy.connect(player, "lobby");
        var repository = new PlayerSettingRepository(db);
        var beforeReconnect = new PlayerChoices(repository);

        beforeReconnect.save(player, PlayerSetting.LANGUAGE, Language.ENGLISH.key());
        var next = proxy.connect(player, "quicksg");
        beforeReconnect.onServerConnected(new ServerPostConnectEvent(player, first.getServer()));
        var expected = new ProxyMessage.Setting(PlayerSetting.LANGUAGE, "en");
        assertEquals(expected, ProxyMessageCodec.decode(proxy.sentTo(first).getFirst(), ProxyMessage.ToBackend.class).orElseThrow());
        assertEquals(expected, ProxyMessageCodec.decode(proxy.sentTo(next).getFirst(), ProxyMessage.ToBackend.class).orElseThrow());

        var afterReconnect = new PlayerChoices(repository);
        afterReconnect.loaded(player, new LoginRepository(db).profile(player.getUniqueId(), "Traveler").settings());
        assertEquals(Language.ENGLISH, afterReconnect.language(player));
    }

    @Test
    public void repliesRespectVanishEvenWithMessageBypassAndResumeAfterUnvanishing() throws Exception {
        var sender = join("Sender", SystemPermissions.MSG_BYPASS);
        var target = join("Target");
        commands.execute("msg Target hello", sender);
        int receivedBeforeVanish = proxy.received(target).size();

        visibility.setVanished(target, true);
        commands.execute("r hidden", sender);

        assertEquals(messages.get("msg.offline"), proxy.received(sender).getLast());
        assertEquals(receivedBeforeVanish, proxy.received(target).size());

        var staff = join("Staff", SystemPermissions.SEE_VANISHED);
        commands.execute("msg Target staff", staff);
        commands.execute("r still-visible", staff);
        assertEquals(receivedBeforeVanish + 2, proxy.received(target).size());

        visibility.setVanished(target, false);
        commands.execute("r back", sender);
        assertEquals(receivedBeforeVanish + 3, proxy.received(target).size());
    }

    @Test
    public void suggestionsIncludeOfflineRelationshipsAndOnlyRelevantVisibleNames() throws Exception {
        var viewer = join("Viewer");
        var nicked = join("Account");
        var requester = join("RequestAccount");
        var offlineFriend = join("OfflineFriend");
        var offlineRequest = join("OfflineRequest");
        join("Unrelated");
        nick(nicked, "Nickname");
        nick(requester, "RequestNick");
        befriend(viewer, nicked);
        befriend(viewer, offlineFriend);
        repository.request(requester.getUniqueId(), viewer.getUniqueId());
        repository.request(offlineRequest.getUniqueId(), viewer.getUniqueId());
        proxy.leave(offlineFriend);
        proxy.leave(offlineRequest);

        assertEquals(List.of("OfflineRequest", "RequestNick"), suggest(viewer, "friend accept "));
        assertEquals(List.of("RequestNick"), suggest(viewer, "friend deny REQ"));
        assertEquals(List.of("Nickname", "OfflineFriend"), suggest(viewer, "friend remove "));
        assertEquals(List.of("Nickname"), suggest(viewer, "friend jump "));
        assertFalse(suggest(viewer, "friend add ").contains("Account"));

        visibility.setVanished(nicked, true);
        assertTrue(suggest(viewer, "friend jump ").isEmpty());
        commands.execute("friend jump Account", viewer);
        assertLast(viewer, "friends.offline", "Account");
    }

    @Test
    public void storedAccountActionsDoNotRevealTheirOnlineNickname() throws Exception {
        var viewer = join("Viewer");
        var target = join("Account");
        nick(target, "SecretNick");
        repository.request(target.getUniqueId(), viewer.getUniqueId());

        commands.execute("friend accept Account", viewer);
        assertTrue(repository.areFriends(viewer.getUniqueId(), target.getUniqueId()));
        assertLast(viewer, "friends.accepted", "Account");
        assertTrue(proxy.received(target).isEmpty());

        commands.execute("friend remove Account", viewer);
        assertFalse(repository.areFriends(viewer.getUniqueId(), target.getUniqueId()));
        assertLast(viewer, "friends.removed", "Account");
        assertTrue(proxy.received(target).isEmpty());
    }

    @Test
    public void addingSomeoneWhoAlreadyAskedAcceptsTheirRequest() throws Exception {
        var viewer = join("Viewer");
        var requester = join("Requester");
        repository.request(requester.getUniqueId(), viewer.getUniqueId());

        commands.execute("friend add Requester", viewer);

        assertTrue(repository.areFriends(viewer.getUniqueId(), requester.getUniqueId()));
        assertLast(viewer, "friends.accepted", "Requester");
    }

    @Test
    public void addingSomeoneWhoAskedButNowIgnoresYouDoesNotAcceptTheirRequest() throws Exception {
        var viewer = join("Viewer");
        var requester = join("Requester");
        repository.request(requester.getUniqueId(), viewer.getUniqueId());
        ignores.loaded(requester, Set.of(viewer.getUniqueId()));

        commands.execute("friend add Requester", viewer);

        assertFalse(repository.areFriends(viewer.getUniqueId(), requester.getUniqueId()));
        assertLast(viewer, "friends.requests-disabled", "Requester");
    }

    @Test
    public void hiddenAndOfflineRequestsRemainManageableByTheirStoredNames() throws Exception {
        var viewer = join("Viewer");
        var hidden = join("Hidden");
        var offline = join("Offline");
        visibility.setVanished(hidden, true);
        proxy.leave(offline);
        repository.request(hidden.getUniqueId(), viewer.getUniqueId());
        repository.request(offline.getUniqueId(), viewer.getUniqueId());

        commands.execute("friend accept Hidden", viewer);
        assertTrue(repository.areFriends(viewer.getUniqueId(), hidden.getUniqueId()));
        assertLast(viewer, "friends.accepted", "Hidden");
        assertTrue(proxy.received(hidden).isEmpty());
        commands.execute("friend remove Hidden", viewer);
        assertFalse(repository.areFriends(viewer.getUniqueId(), hidden.getUniqueId()));

        commands.execute("friend deny Offline", viewer);
        assertTrue(repository.requestsTo(viewer.getUniqueId(), 10).isEmpty());
        assertLast(viewer, "friends.denied", "Offline");
        repository.request(offline.getUniqueId(), viewer.getUniqueId());
        commands.execute("friend accept Offline", viewer);
        assertTrue(repository.areFriends(viewer.getUniqueId(), offline.getUniqueId()));
        commands.execute("friend remove Offline", viewer);
        assertFalse(repository.areFriends(viewer.getUniqueId(), offline.getUniqueId()));
    }

    @Test
    public void aVanishedAccountAnswersLikeAnOfflineOneUnlessTheAskerSeesVanishedPlayers() throws Exception {
        var viewer = join("Viewer");
        var staff = join("Staff", SystemPermissions.SEE_VANISHED);
        var hidden = join("Hidden");
        var masked = join("Masked");
        var offline = join("Offline");
        visibility.setVanished(hidden, true);
        nick(masked, "Disguise");
        visibility.setVanished(masked, true);
        proxy.leave(offline);
        var lookup = new PlayerLookup(proxy.server, visibility, players, messages);

        for (var name : List.of("Hidden", "Masked", "Offline")) {
            var found = lookup.findVisible(viewer, name, Component.empty()).orElseThrow();
            assertEquals(name, found.name());
            assertTrue(found.online().isEmpty());
        }
        assertEquals(Optional.of(hidden), lookup.findVisible(staff, "Hidden", Component.empty()).orElseThrow().online());
        assertTrue(lookup.findVisible(staff, "Masked", Component.empty()).isEmpty());
    }

    @Test
    public void aFriendRequestToAVanishedAccountIsJudgedOnItsStoredChoices() throws Exception {
        var viewer = join("Viewer");
        var hidden = join("Hidden");
        visibility.setVanished(hidden, true);
        choices.set(hidden, PlayerSetting.FRIEND_REQUESTS, PlayerSetting.value(false));
        ignores.loaded(hidden, Set.of(viewer.getUniqueId()));

        commands.execute("friend add Hidden", viewer);

        assertTrue(repository.hasOpenRequest(viewer.getUniqueId(), hidden.getUniqueId(), 10));
        assertTrue(proxy.received(hidden).isEmpty());
    }

    @Test
    public void nicknamesAndPrivilegedAccountNamesResolveConsistently() throws Exception {
        var viewer = join("Viewer");
        var staff = join("Staff", SystemPermissions.SEE_NICKS, SystemPermissions.SEE_VANISHED);
        var target = join("Account");
        nick(target, "Nickname");

        commands.execute("friend add Account", viewer);
        assertLast(viewer, "friends.unknown", "Account");
        assertFalse(repository.hasOpenRequest(viewer.getUniqueId(), target.getUniqueId(), 10));
        commands.execute("friend add Nickname", viewer);
        assertTrue(repository.hasOpenRequest(viewer.getUniqueId(), target.getUniqueId(), 10));

        repository.request(target.getUniqueId(), viewer.getUniqueId());
        commands.execute("friend accept Nickname", viewer);
        assertLast(viewer, "friends.accepted", "Nickname");
        assertEquals(List.of("Nickname"), friends.friendNames(viewer));

        visibility.setVanished(target, true);
        repository.request(target.getUniqueId(), staff.getUniqueId());
        assertEquals(List.of("Account"), suggest(staff, "friend accept "));
        commands.execute("friend accept Account", staff);
        assertLast(staff, "friends.accepted", "Account");
        assertEquals(List.of("Account"), friends.friendNames(staff));
        assertEquals(List.of("Account"), suggest(staff, "friend jump "));
    }

    @Test
    public void friendsOnlineOnTheirAnniversaryAreEachToldOnce() {
        var first = join("First");
        var second = join("Second");
        var lonely = join("Lonely");
        List.of(first, second, lonely).forEach(player -> proxy.connect(player, "lobby"));
        befriend(first, second);
        var calendar = config.calendar();
        var fourYearsAgo = calendar.today().minusYears(4).atTime(12, 0).atZone(calendar.zone()).toInstant();
        db.update("UPDATE bc_friends SET created_at = ?", Timestamp.from(fourYearsAgo));

        friends.announceAnniversaries();

        assertEquals(List.of(messages.get("friends.anniversary", Placeholder.unparsed("player", "Second"), Formatter.number("years", 4))),
                proxy.received(first));
        assertEquals(List.of(messages.get("friends.anniversary", Placeholder.unparsed("player", "First"), Formatter.number("years", 4))),
                proxy.received(second));
        assertTrue(proxy.received(lonely).isEmpty());
    }

    private Player join(String name, String... additional) {
        var permissions = new java.util.ArrayList<>(List.of(additional));
        permissions.addAll(List.of(SystemPermissions.MSG, SystemPermissions.FRIENDS));
        var player = proxy.join(name, permissions.toArray(String[]::new));
        new LoginRepository(db).profile(player.getUniqueId(), name);
        choices.set(player, PlayerSetting.PRIVATE_MESSAGES, PlayerSetting.value(true));
        choices.set(player, PlayerSetting.SOUNDS, PlayerSetting.value(false));
        return player;
    }

    private void nick(Player player, String name) {
        visibility.setNick(player, Optional.of(new Nick(name, "Notch", "default")));
    }

    private void befriend(Player first, Player second) {
        repository.request(first.getUniqueId(), second.getUniqueId());
        assertTrue(repository.accept(first.getUniqueId(), second.getUniqueId(), 10));
    }

    private List<String> suggest(Player player, String input) throws Exception {
        return commands.getCompletionSuggestions(commands.parse(input, player)).get(10, TimeUnit.SECONDS)
                .getList().stream().map(Suggestion::getText).toList();
    }

    private void assertLast(Player player, String key, String name) {
        assertEquals(messages.get(key, Placeholder.unparsed("player", name)), proxy.received(player).getLast());
    }
}
