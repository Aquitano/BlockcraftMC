package me.blockcraft.common.db;

import me.blockcraft.common.coins.CoinsRepository;
import me.blockcraft.common.elo.EloFormula;
import me.blockcraft.common.anticheat.AnticheatEvidence;
import me.blockcraft.common.anticheat.AnticheatEvidenceRepository;
import me.blockcraft.common.duel.DuelPairRepository;
import me.blockcraft.common.elo.EloRepository;
import me.blockcraft.common.elo.Season;
import me.blockcraft.common.ignore.IgnoreRepository;
import me.blockcraft.common.moderation.FreezeRepository;
import me.blockcraft.common.moderation.LoginRepository;
import me.blockcraft.common.moderation.PlayerAddressRepository;
import me.blockcraft.common.moderation.PlayerRepository;
import me.blockcraft.common.moderation.PunishmentCatalogRepository;
import me.blockcraft.common.moderation.PunishmentRepository;
import me.blockcraft.common.moderation.PunishmentType;
import me.blockcraft.common.moderation.VanishRepository;
import me.blockcraft.common.moderation.WarnRepository;
import me.blockcraft.common.moderation.WatchRepository;
import me.blockcraft.common.nick.Nick;
import me.blockcraft.common.nick.NickRepository;
import me.blockcraft.common.network.RejoinRepository;
import me.blockcraft.common.network.ServerIdentity;
import me.blockcraft.common.network.ServerRecord;
import me.blockcraft.common.network.ServerRepository;
import me.blockcraft.common.network.ServerState;
import me.blockcraft.common.network.ServerStatus;
import me.blockcraft.common.player.ArrivalRepository;
import me.blockcraft.common.player.PlayerReference;
import me.blockcraft.common.report.ReportRepository;
import me.blockcraft.common.round.RoundRecap;
import me.blockcraft.common.round.RoundRecapRepository;
import me.blockcraft.common.settings.PlayerSetting;
import me.blockcraft.common.settings.PlayerSettingRepository;
import me.blockcraft.common.shop.Shop;
import me.blockcraft.common.xp.XpRepository;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

import java.time.Duration;
import java.time.LocalDate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/** Runs against the PostgreSQL named by {@code BLOCKCRAFT_TEST_DB_PORT} and is skipped without it. */
public class DatabaseIntegrationTest {

    private static final int APPLIED = SharedSchema.MIGRATIONS.size();
    private static final int NEXT = SharedSchema.MIGRATIONS.getLast().version() + 1;

    @Rule
    public final TestDatabase database = new TestDatabase();

    private Database db;

    @Before
    public void connect() {
        db = database.db();
    }

    @Test
    public void poolsLendRecentlyUsedConnectionsWithoutAPing() throws ReflectiveOperationException {
        var pool = field(field(db, "dataSource"), "pool");
        assertEquals(30_000L, field(pool, "aliveBypassWindowMs"));
    }

    private static Object field(Object owner, String name) throws ReflectiveOperationException {
        var field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
    }

    private void failEvery(String event, String table) {
        db.update("CREATE OR REPLACE FUNCTION bc_test_failure() RETURNS trigger LANGUAGE plpgsql AS $$ "
                + "BEGIN RAISE EXCEPTION 'injected failure'; END $$");
        db.update("CREATE TRIGGER bc_test_failure BEFORE " + event + " ON " + table + " FOR EACH ROW EXECUTE FUNCTION bc_test_failure()");
    }

    private int count(String sql, Object... params) {
        return db.queryOne(sql, row -> row.getInt(1), params).orElseThrow();
    }

    @Test
    public void anticheatHistoryKeepsRealIdentityBoundsRetentionAndOnlyLinksPublishedParticipantReplays() {
        db.migrate();
        var repository = new AnticheatEvidenceRepository(db);
        var player = UUID.randomUUID();
        new LoginRepository(db).profile(player, "RealAccount");
        var replay = new AnticheatEvidence.Replay(UUID.randomUUID(), 40);
        repository.append(new AnticheatEvidence(player, "FakeNick", "bw-1", Instant.now().minus(Duration.ofDays(8)),
                "Simulation", "Movement", "2", "offset=0.1", Optional.empty()));
        repository.append(new AnticheatEvidence(player, "FakeNick", "bw-1", Instant.now(),
                "Simulation", "Movement", "3", "offset=0.2", Optional.of(replay)));
        var other = UUID.randomUUID();
        repository.append(new AnticheatEvidence(other, "Other", "ttt-1", Instant.now(),
                "Reach", "Combat", "1", "distance=4", Optional.empty()));
        repository.prune(7, 20);
        assertEquals(2, count("SELECT COUNT(*) FROM bc_anticheat_evidence"));
        var entry = repository.latest(Optional.of(player), 7, 20).getFirst();
        assertEquals("RealAccount", entry.evidence().name());
        assertEquals(replay, entry.evidence().replay().orElseThrow());
        assertFalse(entry.replayPublished());

        db.update("INSERT INTO bc_replays (replay_uuid, game, map_name, started_at, duration_ticks, end_reason, bytes, minecraft) "
                + "VALUES (?, 'bedwars', 'map', NOW(), 100, 'end', 0, '26.3')", replay.id());
        assertFalse(repository.latest(Optional.of(player), 7, 20).getFirst().replayPublished());
        db.update("INSERT INTO bc_replay_players VALUES (?, ?)", replay.id(), player);
        assertTrue(repository.latest(Optional.of(player), 7, 20).getFirst().replayPublished());
        repository.append(new AnticheatEvidence(player, "RealAccount", "bw-1", Instant.now(),
                "Simulation", "Movement", "4", "offset=0.3", Optional.of(new AnticheatEvidence.Replay(replay.id(), 100))));
        repository.append(new AnticheatEvidence(other, "Other", "ttt-1", Instant.now(),
                "Reach", "Combat", "2", "distance=4", Optional.of(replay)));
        var recent = repository.latest(Optional.empty(), 7, 20);
        assertFalse(recent.getFirst().replayPublished());
        assertFalse(recent.get(1).replayPublished());
        assertTrue(recent.getLast().replayPublished());
        repository.prune(7, 1);
        assertEquals(1, count("SELECT COUNT(*) FROM bc_anticheat_evidence"));
        assertEquals(other, repository.latest(Optional.empty(), 7, 20).getFirst().evidence().player());
    }

    @Test
    public void aCheckIsABurstOnceEnoughDistinctPlayersTrippedItInTheWindow() {
        db.migrate();
        var repository = new AnticheatEvidenceRepository(db);
        var now = Instant.now();
        var repeat = UUID.randomUUID();
        flag(repository, repeat, "bw-1", "Simulation", now);
        flag(repository, repeat, "bw-1", "Simulation", now);
        flag(repository, UUID.randomUUID(), "ttt-1", "Simulation", now);
        flag(repository, UUID.randomUUID(), "bw-1", "Simulation", now);
        flag(repository, UUID.randomUUID(), "bw-1", "Reach", now.minus(Duration.ofMinutes(20)));
        flag(repository, UUID.randomUUID(), "bw-1", "Reach", now);
        flag(repository, UUID.randomUUID(), "bw-1", "Reach", now);

        assertEquals(List.of(new AnticheatEvidenceRepository.Burst("Simulation", 3, List.of("bw-1", "ttt-1"))),
                repository.bursts(now.minus(Duration.ofMinutes(10)), 3));
    }

    private static void flag(AnticheatEvidenceRepository repository, UUID player, String server, String check, Instant at) {
        repository.append(new AnticheatEvidence(player, "Player", server, at, check, "Check", "1", "", Optional.empty()));
    }

    @Test
    public void aDuelPairRewardsBothPlayersOnceWhenItsDrawsInARowReachTheCount() {
        db.migrate();
        var pairs = new DuelPairRepository(db);
        var one = UUID.randomUUID();
        var two = UUID.randomUUID();

        assertFalse(pairs.met(one, two));
        assertFalse(pairs.finish(one, two, true, 2, "tag.spiegel"));
        assertTrue(pairs.met(two, one));
        assertTrue(pairs.finish(two, one, true, 2, "tag.spiegel"));
        assertFalse(pairs.finish(one, two, true, 2, "tag.spiegel"));
        assertEquals(2, count("SELECT COUNT(*) FROM bc_unlocks WHERE item = 'tag.spiegel'"));
        assertFalse(pairs.finish(one, two, false, 2, "tag.other"));
        assertFalse(pairs.finish(one, two, true, 2, "tag.other"));
        assertEquals(0, count("SELECT COUNT(*) FROM bc_unlocks WHERE item = 'tag.other'"));
    }

    @Test
    public void simultaneousNewcomersTakeEveryJoinNumberOnceEvenLoggingInTwice() throws Exception {
        db.migrate();
        var logins = new LoginRepository(db);
        var ids = java.util.stream.IntStream.range(0, 16).mapToObj(index -> UUID.randomUUID()).toList();
        var numbers = new ArrayList<Integer>();
        int firstJoins = 0;
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var joins = java.util.stream.Stream.concat(ids.stream(), ids.stream())
                    .<Callable<LoginRepository.Profile>>map(id -> () -> logins.profile(id, "Newcomer")).toList();
            for (var join : pool.invokeAll(joins)) {
                var profile = join.get();
                firstJoins += profile.firstJoin() ? 1 : 0;
                profile.joinNumber().ifPresent(numbers::add);
            }
        }
        assertEquals(ids.size(), firstJoins);
        assertEquals(java.util.stream.IntStream.rangeClosed(1, ids.size()).boxed().toList(), numbers.stream().sorted().toList());
        assertEquals(ids.size() + 1, count("SELECT next_number FROM bc_join_counter WHERE id = 1"));
        var returning = logins.profile(ids.getFirst(), "Renamed");
        assertFalse(returning.firstJoin());
        assertTrue(returning.joinNumber().isEmpty());
        assertTrue(returning.firstSeenVerified());
    }

    @Test
    public void aLoginReadsWhatTheProxyKeepsAndThanksAnOgOnce() {
        db.migrate();
        var logins = new LoginRepository(db);
        var player = UUID.randomUUID();
        var ignored = UUID.randomUUID();
        assertTrue(logins.profile(player, "Veteran").settings().isEmpty());
        new PlayerSettingRepository(db).set(player, PlayerSetting.LANGUAGE, "en");
        db.update("INSERT INTO bc_player_settings (player_uuid, setting, value) VALUES (?, 'retired', 'x')", player);
        new IgnoreRepository(db).add(player, new IgnoreRepository.Ignored(ignored, "Spammer"));
        new VanishRepository(db).set(player, true);
        assertTrue(new NickRepository(db).claim(player, new Nick("Felix_HD", "Notch", "vip")));
        new RejoinRepository(db).hold(player, "bedwars-1", 60);
        db.update("INSERT INTO bc_unlocks (player_uuid, item) VALUES (?, 'tag.og')", player);

        var profile = logins.profile(player, "Veteran");
        assertEquals(Map.of(PlayerSetting.LANGUAGE, "en"), profile.settings());
        assertEquals(java.util.Set.of(ignored), profile.ignored());
        assertTrue(profile.vanished());
        assertEquals(Optional.of("Felix_HD"), profile.nick().map(Nick::name));
        assertEquals(Optional.of("bedwars-1"), profile.rejoinServer());
        assertTrue(profile.ogThanked());
        assertFalse(logins.profile(player, "Veteran").ogThanked());
    }

    @Test
    public void anArrivalOpensTheCoinAccountOnceAndReadsWhatThisServerNeeds() {
        db.migrate();
        var lobby = new ArrivalRepository(db, "lobby-1");
        var player = UUID.randomUUID();
        var first = lobby.arrive(player, "Staffer", 50);
        assertFalse(first.vanished() || first.frozen());
        assertEquals(0, first.xp());
        assertTrue(first.staffInventory().isEmpty() && first.settings().isEmpty() && first.ignored().isEmpty() && first.nick().isEmpty());

        new CoinsRepository(db).add(player, "Staffer", 5);
        new VanishRepository(db).set(player, true);
        new FreezeRepository(db).freeze(player, PlayerReference.named("Console"));
        db.update("INSERT INTO bc_xp (player_uuid, xp) VALUES (?, 120)", player);
        db.update("INSERT INTO bc_staff_inventories (player_uuid, server, contents) VALUES (?, 'game-1', '\\x01')", player);
        new PlayerSettingRepository(db).set(player, PlayerSetting.LANGUAGE, "en");
        var arrival = lobby.arrive(player, "Staffer", 50);
        assertEquals(55, new CoinsRepository(db).get(player));
        assertTrue(arrival.vanished() && arrival.frozen());
        assertEquals(120, arrival.xp());
        assertEquals(Map.of(PlayerSetting.LANGUAGE, "en"), arrival.settings());
        assertTrue(arrival.staffInventory().isEmpty());
        assertEquals(1, new ArrivalRepository(db, "game-1").arrive(player, "Staffer", 50).staffInventory().orElseThrow().length);
    }

    @Test
    public void concurrentGreetingsPayAtMostTheDailyCapAndNeverPayTwice() throws Exception {
        db.migrate();
        var greeter = UUID.randomUUID();
        new LoginRepository(db).profile(greeter, "Greeter");
        var greetings = new me.blockcraft.common.welcome.GreetingRepository(db);
        var newcomers = java.util.stream.IntStream.range(0, 8).mapToObj(index -> UUID.randomUUID()).toList();
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var requests = newcomers.stream().<Callable<Void>>map(newcomer -> () -> {
                greetings.reward(greeter, "Shown", "Greeter", newcomer, 10, 2);
                greetings.reward(greeter, "Shown", "Greeter", newcomer, 10, 2);
                return null;
            }).toList();
            for (var request : pool.invokeAll(requests)) { request.get(); }
        }
        assertEquals(8, greetings.greetedBy(greeter));
        assertEquals(20, count("SELECT COINS FROM VCOINS WHERE UUID = ?", greeter));
        assertEquals(List.of("Shown"), greetings.greeters(newcomers.getFirst()));
    }

    @Test
    public void unlockRewardsPayOnceAndRollbackIfCreditFails() throws Exception {
        db.migrate();
        var rewards = new me.blockcraft.common.shop.UnlockRewards(db);
        var player = UUID.randomUUID();
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var claims = java.util.stream.IntStream.range(0, 8).<Callable<Boolean>>mapToObj(index ->
                    () -> rewards.grant(player, "Player", "calendar.advent.2026.1", 25)).toList();
            int paid = 0;
            for (var claim : pool.invokeAll(claims)) { if (claim.get()) { paid++; } }
            assertEquals(1, paid);
        }
        assertEquals(25, count("SELECT COINS FROM VCOINS WHERE UUID = ?", player));
        failEvery("UPDATE", "VCOINS");
        assertThrows(DatabaseException.class, () -> rewards.grant(player, "Player", "calendar.advent.2026.2", 25));
        assertEquals(0, count("SELECT COUNT(*) FROM bc_unlocks WHERE item = 'calendar.advent.2026.2'"));
        assertEquals(25, count("SELECT COINS FROM VCOINS WHERE UUID = ?", player));
    }

    @Test
    public void concurrentStartupSerializesMigrations() throws Exception {
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var starts = new ArrayList<Callable<Void>>();
            for (int i = 0; i < 4; i++) {
                starts.add(() -> {
                    try (var other = database.connect("parallel")) {
                        other.migrate();
                    }
                    return null;
                });
            }
            for (var start : pool.invokeAll(starts)) {
                start.get();
            }
        }
        assertEquals(APPLIED, count("SELECT COUNT(*) FROM bc_schema_migrations"));
    }

    @Test
    public void aBatchWritesEveryRowOrNone() {
        db.migrate();
        String insert = "INSERT INTO bc_settings (key, value) VALUES (?, ?)";
        db.batch(insert, List.of(new Object[]{"first", "1"}, new Object[]{"second", "2"}));
        assertThrows(DatabaseException.class, () -> db.batch(insert, List.of(new Object[]{"third", "3"}, new Object[]{"first", "again"})));
        assertEquals(List.of("first=1", "second=2"),
                db.queryList("SELECT key, value FROM bc_settings ORDER BY key", row -> row.getString(1) + "=" + row.getString(2)));
    }

    @Test
    public void aFailedMigrationLeavesNothingAndAppliedChecksumsCannotChange() {
        db.migrate();
        String probe = "CREATE TABLE bc_probe (id INT PRIMARY KEY)";
        assertThrows(DatabaseException.class, () -> apply(new Migration(NEXT, List.of(probe, "INVALID SQL"))));
        assertEquals(0, count("SELECT COUNT(*) FROM bc_schema_migrations WHERE version = ?", NEXT));
        assertTrue(db.queryOne("SELECT to_regclass('bc_probe') IS NULL", row -> row.getBoolean(1)).orElseThrow());
        apply(new Migration(NEXT, List.of(probe)));
        assertThrows(IllegalStateException.class, () -> apply(new Migration(NEXT, List.of("SELECT 1"))));
    }

    private void apply(Migration migration) {
        db.transaction(sql -> {
            Migrations.apply(sql, List.of(migration));
            return null;
        });
    }

    @Test
    public void concurrentPurchasesChargeOnceAndCannotOverspend() throws Exception {
        db.migrate();
        var player = UUID.randomUUID();
        db.update("INSERT INTO VCOINS (UUID, NAME, COINS) VALUES (?, 'Buyer', 100)", player);
        var shop = new Shop(db);
        int bought = 0;
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var clicks = new ArrayList<Callable<Shop.Purchase>>();
            for (int i = 0; i < 16; i++) {
                clicks.add(() -> shop.buy(player, "Buyer", "test.item", 60));
            }
            for (var click : pool.invokeAll(clicks)) {
                if (click.get().bought()) {
                    bought++;
                }
            }
        }
        assertEquals(1, bought);
        assertEquals(Shop.Outcome.NOT_ENOUGH_COINS, shop.buy(player, "Buyer", "test.other", 60).outcome());
        assertEquals(40, count("SELECT COINS FROM VCOINS WHERE UUID = ?", player));
        assertEquals(1, count("SELECT COUNT(*) FROM bc_unlocks"));
    }

    @Test
    public void aBalanceNeverGoesBelowZero() {
        db.migrate();
        var coins = new CoinsRepository(db);
        var player = UUID.randomUUID();
        coins.add(player, "Player", 10);
        assertThrows(IllegalArgumentException.class, () -> coins.add(player, "Player", -5));
        assertFalse(coins.withdraw(player, "Player", 11));
        assertThrows(DatabaseException.class, () -> coins.set(player, "Player", -1));
        assertEquals(10, coins.get(player));
    }

    @Test
    public void paymentFailureRollsBackUnlock() {
        db.migrate();
        var player = UUID.randomUUID();
        db.update("INSERT INTO VCOINS (UUID, NAME, COINS) VALUES (?, 'Buyer', 100)", player);
        failEvery("UPDATE", "VCOINS");
        assertThrows(DatabaseException.class, () -> new Shop(db).buy(player, "Buyer", "test.item", 60));
        assertEquals(0, count("SELECT COUNT(*) FROM bc_unlocks"));
        assertEquals(100, count("SELECT COINS FROM VCOINS"));
    }

    @Test
    public void aRejectedCatalogEntryKeepsThePreviousCatalog() {
        db.migrate();
        var catalog = new PunishmentCatalogRepository(db);
        var kept = new PunishmentCatalogRepository.Entry(1, PunishmentType.BAN, "Hacking");
        catalog.replace(List.of(kept));
        assertThrows(DatabaseException.class, () -> catalog.replace(List.of(
                new PunishmentCatalogRepository.Entry(1, PunishmentType.MUTE, "Spam"),
                new PunishmentCatalogRepository.Entry(1, PunishmentType.MUTE, "Werbung"))));
        assertEquals(List.of(kept), catalog.all());
    }

    @Test
    public void reportsKeepIdentityAndClaimsAcrossNameChanges() {
        db.migrate();
        var reports = new ReportRepository(db);
        var reporter = PlayerReference.known(UUID.randomUUID(), "Reporter");
        var target = PlayerReference.known(UUID.randomUUID(), "Target");
        assertTrue(reports.insert(reporter, target, "Reason", "lobby"));
        assertFalse(reports.insert(reporter, PlayerReference.known(target.uuid().orElseThrow(), "Renamed"), "Other", "lobby"));
        assertEquals(1, reports.countByReported(target.uuid().orElseThrow(), "Renamed"));

        var report = reports.all().getFirst();
        assertEquals(target.uuid(), report.target().uuid());

        var staff = UUID.randomUUID();
        assertTrue(reports.claim(report.id(), staff, "Staff"));
        assertFalse(reports.claim(report.id(), UUID.randomUUID(), "Other"));
        assertTrue(reports.byId(report.id()).orElseThrow().isClaimedBy(staff, "NewStaffName"));
        reports.release(report.id(), staff, "NewStaffName");
        assertTrue(reports.byId(report.id()).orElseThrow().claimedBy().isEmpty());
    }

    @Test
    public void aClosedReportLeavesTheCountsAndAllowsOneNewReport() {
        db.migrate();
        var reports = new ReportRepository(db);
        var reporter = PlayerReference.known(UUID.randomUUID(), "Reporter");
        var target = PlayerReference.known(UUID.randomUUID(), "Target");
        assertTrue(reports.insert(reporter, target, "Reason", "lobby"));

        int id = reports.all().getFirst().id();
        assertTrue(reports.close(id, UUID.randomUUID(), "Staff"));
        assertFalse(reports.close(id, UUID.randomUUID(), "Other"));
        assertFalse(reports.claim(id, UUID.randomUUID(), "Other"));
        assertFalse(reports.updateStatus(id, "Reopened by stale dialog"));

        assertTrue(reports.byId(id).isEmpty());
        assertEquals(0, reports.count());
        assertEquals(0, reports.countByReported(target.uuid().orElseThrow(), "Target"));
        assertTrue(reports.insert(reporter, target, "Again", "lobby"));
        assertFalse(reports.insert(reporter, target, "Twice", "lobby"));
        assertEquals(2, count("SELECT COUNT(*) FROM Reports"));
    }

    @Test
    public void aQuietServerStaysAliveAfterItsHeartbeatGoesStale() {
        db.migrate();
        var servers = new ServerRepository(db);
        var status = new ServerStatus(ServerState.LOBBY, 0, 20, 20, 0);
        servers.heartbeat(new ServerIdentity("lobby-1", "lobby", "lobby-1", 25565), status, true);
        servers.heartbeat(new ServerIdentity("lobby-2", "lobby", "lobby-2", 25565), status, false);
        db.update("UPDATE bc_servers SET heartbeat = CURRENT_TIMESTAMP - INTERVAL '1 hour'");

        var alive = servers.alive(60);
        assertEquals(List.of("lobby-1"), alive.stream().map(ServerRecord::name).toList());
        assertTrue(alive.getFirst().quiet());
    }

    @Test
    public void aServerRowWithAnUnknownStateIsSkippedAndNamed() {
        db.migrate();
        var servers = new ServerRepository(db);
        var status = new ServerStatus(ServerState.LOBBY, 0, 20, 20, 0);
        servers.heartbeat(new ServerIdentity("lobby-1", "lobby", "lobby-1", 25565), status, false);
        servers.heartbeat(new ServerIdentity("lobby-2", "lobby", "lobby-2", 25565), status, false);
        db.update("UPDATE bc_servers SET state = 'PAUSED' WHERE name = 'lobby-2'");

        var unreadable = new ArrayList<String>();
        assertEquals(List.of("lobby-1"), servers.alive(60, unreadable::add).stream().map(ServerRecord::name).toList());
        assertEquals(List.of("lobby-2"), unreadable);
    }

    @Test
    public void recapIsTakenOnceAndOnlyWhileFresh() {
        db.migrate();
        var recaps = new RoundRecapRepository(db);
        var player = UUID.randomUUID();
        var recap = new RoundRecap("quicksg", true, "Winner", 3, 1, 2, 40, 80);
        recaps.save(Map.of(player, recap));
        assertEquals(recap, recaps.take(player, Duration.ofMinutes(10)).orElseThrow());
        assertTrue(recaps.take(player, Duration.ofMinutes(10)).isEmpty());

        recaps.save(Map.of(player, recap));
        db.update("UPDATE bc_round_recaps SET ended_at = NOW() - INTERVAL '11 minutes' WHERE player_uuid = ?", player);
        assertTrue(recaps.take(player, Duration.ofMinutes(10)).isEmpty());
        assertEquals(0, count("SELECT COUNT(*) FROM bc_round_recaps"));
    }

    @Test
    public void aRoundsXpReturnsEveryPlayersNewTotal() {
        db.migrate();
        var xp = new XpRepository(db);
        var veteran = UUID.randomUUID();
        var newcomer = UUID.randomUUID();
        assertEquals(100L, xp.add(veteran, 100));
        assertEquals(Map.of(veteran, 110L, newcomer, 10L), xp.add(List.of(veteran, newcomer), 10));
    }

    @Test
    public void aSettledRoundMovesBothRatingsWithinTheSeasonOnly() {
        db.migrate();
        var elo = new EloRepository(db, new EloFormula(1000, 32));
        var season = Season.of(LocalDate.of(2026, 9, 18));
        var winner = UUID.randomUUID();
        var loser = UUID.randomUUID();
        var match = elo.settle(winner, "Winner", loser, "Loser", season);
        assertEquals(16, match.delta());
        assertEquals(1016, elo.get(winner, season).rating());
        assertEquals(984, elo.byName("loser", season).orElseThrow().rating());
        assertEquals(1, elo.get(loser, season).losses());
        assertEquals("Winner", elo.top(season, 10).getFirst().name());
        assertEquals(1000, elo.get(winner, Season.of(LocalDate.of(2026, 10, 1))).rating());
    }

    @Test
    public void accountsSharingAnAddressAreLinkedWithinRetentionOnly() {
        db.migrate();
        var logins = new LoginRepository(db);
        var addresses = new PlayerAddressRepository(db);
        var banned = UUID.randomUUID();
        var alt = UUID.randomUUID();
        var stranger = UUID.randomUUID();
        logins.profile(banned, "Banned");
        logins.profile(alt, "Alt");
        logins.profile(stranger, "Stranger");
        byte[] home = new byte[32];
        byte[] elsewhere = new byte[32];
        elsewhere[0] = 1;
        var retention = Duration.ofDays(90);
        var readLimit = Duration.ofSeconds(5);
        logins.gate(banned, home, retention, readLimit);
        new PunishmentRepository(db).ban(banned, "Hacking", PlayerReference.named("Console"), Optional.empty());
        assertEquals("Hacking", logins.gate(banned, home, retention, readLimit).ban().orElseThrow().reason());
        assertTrue(logins.gate(alt, home, retention, readLimit).bannedAlt());
        assertTrue(logins.gate(alt, home, retention, readLimit).ban().isEmpty());
        assertFalse(logins.gate(stranger, elsewhere, retention, readLimit).bannedAlt());

        var alts = addresses.alts(alt, retention);
        assertEquals(List.of(banned), alts.stream().map(PlayerAddressRepository.Alt::uuid).toList());
        assertTrue(alts.getFirst().banned());
        assertFalse(alts.getFirst().muted());
        assertEquals(1, new WatchRepository(db).of(alt, "Alt", Duration.ofDays(30), retention).bannedAlts());

        db.update("UPDATE bc_player_addresses SET last_seen = NOW() - INTERVAL '91 days' WHERE player_uuid = ?", banned);
        assertTrue(addresses.alts(alt, retention).isEmpty());
        assertEquals(1, addresses.purge(retention));
    }

    @Test
    public void aNickIsWornByOneAccountAndIsNeverAKnownPlayersName() {
        db.migrate();
        var nicks = new NickRepository(db);
        new LoginRepository(db).profile(UUID.randomUUID(), "RealPlayer");
        var one = UUID.randomUUID();
        var two = UUID.randomUUID();

        assertTrue(nicks.claim(one, new Nick("Felix_HD", "Notch", "vip")));
        assertFalse(nicks.claim(two, new Nick("felix_hd", "jeb_", "vip")));
        assertFalse(nicks.claim(two, new Nick("realplayer", "jeb_", "vip")));
        assertTrue(nicks.claim(one, new Nick("Timo_YT", "Notch", "vip")));
        assertFalse(nicks.claim(one, new Nick("RealPlayer", "Notch", "vip")));
        assertEquals(Optional.of("Timo_YT"), new LoginRepository(db).profile(one, "One").nick().map(Nick::name));
        assertTrue(nicks.claim(two, new Nick("Felix_HD", "jeb_", "vip")));
    }

    @Test
    public void namesAreFoundWhateverTheirCase() {
        db.migrate();
        var player = UUID.randomUUID();
        new LoginRepository(db).profile(player, "RealPlayer");
        assertEquals(player, new PlayerRepository(db).byName("realPLAYER").orElseThrow().uuid());
        var legacy = UUID.randomUUID();
        db.update("INSERT INTO VCOINS (UUID, NAME, COINS) VALUES (?, 'OldName', 5)", legacy);
        assertEquals(legacy, new CoinsRepository(db).account("oldname").orElseThrow().uuid());
    }

    @Test
    public void aBoundedReadFailsPastItsLimitAndLeavesNoLimitOnItsConnection() {
        try (var single = database.connect("single", 1)) {
            var limit = Duration.ofMillis(300);
            assertThrows(DatabaseException.class, () -> single.bounded(limit, sql -> sql.queryOne("SELECT pg_sleep(2)", row -> true)));

            assertEquals(Optional.of(1), single.bounded(limit, sql -> sql.queryOne("SELECT 1", row -> row.getInt(1))));
            assertEquals(Optional.of(true), single.queryOne("SELECT pg_sleep(1)", row -> true));
        }
    }

    @Test
    public void onlyAFailedCommitLeavesItOpenWhetherTheTransactionWasStored() {
        var failedCommit = assertThrows(DatabaseException.class, () -> db.transaction(sql -> {
            sql.update("CREATE TEMP TABLE deferred (id INT UNIQUE DEFERRABLE INITIALLY DEFERRED) ON COMMIT DROP");
            sql.update("INSERT INTO deferred VALUES (1), (1)");
            return null;
        }));
        var failedStatement = assertThrows(DatabaseException.class,
                () -> db.transaction(sql -> sql.queryOne("SELECT 1 / 0", row -> true)));

        assertTrue(failedCommit instanceof UncertainCommitException);
        assertFalse(failedStatement instanceof UncertainCommitException);
    }

    @Test
    public void simultaneousWarnsOfOnePlayerEachCountTheOthers() throws Exception {
        db.migrate();
        var warns = new WarnRepository(db);
        var player = UUID.randomUUID();
        var staff = PlayerReference.known(UUID.randomUUID(), "Staff");
        warns.add(player, Optional.empty(), staff);
        var counts = new ArrayList<Integer>();
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var adds = java.util.stream.IntStream.range(0, 8)
                    .<Callable<Integer>>mapToObj(index -> () -> warns.add(player, Optional.of("Spam"), staff)).toList();
            for (var add : pool.invokeAll(adds)) {
                counts.add(add.get());
            }
        }
        assertEquals(java.util.stream.IntStream.rangeClosed(2, 9).boxed().toList(), counts.stream().sorted().toList());
    }

    @Test
    public void warnsKeepTheirIssuerAndLegacyWarnsHaveNone() {
        db.migrate();
        var warns = new WarnRepository(db);
        var player = UUID.randomUUID();
        db.update("INSERT INTO bc_warns (player_uuid, reason) VALUES (?, NULL)", player);
        var staff = PlayerReference.known(UUID.randomUUID(), "Staff");
        assertEquals(2, warns.add(player, Optional.of("Spam"), staff));
        var listed = warns.list(player);
        assertTrue(listed.getFirst().issuer().isEmpty());
        assertEquals(Optional.of(staff), listed.getLast().issuer());
    }

    @Test
    public void replacingAPunishmentKeepsTheOldOneWhenTheNewOneIsNotStored() {
        db.migrate();
        var punishments = new PunishmentRepository(db);
        var player = UUID.randomUUID();
        var staff = PlayerReference.named("Console");
        punishments.ban(player, "Fly", staff, Optional.empty());

        assertThrows(DatabaseException.class, () -> punishments.replace(player, PunishmentType.BAN, null, staff, Optional.empty()));
        assertEquals("Fly", punishments.activeBan(player).orElseThrow().reason());

        assertTrue(punishments.replace(player, PunishmentType.BAN, "KillAura", staff, Optional.empty()));
        assertEquals("KillAura", punishments.activeBan(player).orElseThrow().reason());
        assertEquals(2, punishments.history(player, PunishmentType.BAN).size());
    }
}
