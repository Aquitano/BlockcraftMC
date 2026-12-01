package me.blockcraft.system.pack;

import com.velocitypowered.api.event.player.PlayerSettingsChangedEvent;
import me.blockcraft.common.message.Language;
import com.sun.net.httpserver.HttpServer;
import com.velocitypowered.api.event.EventTask;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.player.PlayerResourcePackStatusEvent;
import com.velocitypowered.api.event.player.KickedFromServerEvent;
import com.velocitypowered.api.event.player.ServerPostConnectEvent;
import com.velocitypowered.api.event.player.configuration.PlayerConfigurationEvent;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.player.ResourcePackInfo;
import me.blockcraft.common.message.Messages;
import me.blockcraft.common.network.PackStatus;
import me.blockcraft.common.network.ProxyMessage;
import me.blockcraft.system.LiveSession;
import me.blockcraft.system.SystemConfig;
import me.blockcraft.system.network.ProxyChannel;
import org.slf4j.Logger;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Map;
import java.util.List;
import java.util.Set;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.HashMap;
import java.util.function.Function;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

public final class NetworkPack {

    private static final UUID ID = packId("base");
    private static final UUID GERMAN = packId("language-de");
    private static final UUID ENGLISH = packId("language-en");

    private static UUID packId(String name) {
        return UUID.nameUUIDFromBytes((name.equals("base") ? "blockcraft:pack" : "blockcraft:pack:" + name)
                .getBytes(StandardCharsets.UTF_8));
    }

    private static final class Client {
        private final Map<UUID, PackStatus> statuses = new HashMap<>();
        private final Set<UUID> removals = new java.util.HashSet<>();
        private final Map<UUID, Integer> retries = new HashMap<>();
        private Set<UUID> needed = Set.of(ID);
        private Pending pending;
        private UUID language;
        private String destination = "";
        private String replayGroup = "";
        private String replayGame = "";
    }

    private record Pending(CompletableFuture<Void> answer) {
    }

    private final Optional<Function<Player, Language>> languages;
    private final ProxyServer proxy;
    private final Map<UUID, ResourcePackInfo> packs;
    private final Optional<HttpServer> server;
    private final Duration wait;
    private final int downloadRetries;
    private final Map<String, List<String>> groups;
    private final Function<String, Optional<String>> groupOf;
    private final Function<Player, Messages> messages;
    private final Logger logger;
    private final Map<UUID, Client> clients = new HashMap<>();

    private NetworkPack(ProxyServer proxy, Map<UUID, ResourcePackInfo> packs, Optional<HttpServer> server, SystemConfig.ResourcePack config,
                        Function<Player, Messages> messages, Logger logger, Function<String, Optional<String>> groupOf,
                        Optional<Function<Player, Language>> languages) {
        this.languages = languages;
        this.proxy = proxy;
        this.packs = packs;
        this.server = server;
        this.wait = Duration.ofSeconds(config.waitSeconds());
        this.downloadRetries = config.downloadRetries();
        this.groups = config.groups();
        this.groupOf = groupOf;
        this.messages = messages;
        this.logger = logger;
    }

    public static NetworkPack start(ProxyServer proxy, SystemConfig.ResourcePack config, Path dataDirectory,
                                    Messages messages, Logger logger, Function<String, Optional<String>> groupOf) {
        return start(proxy, config, dataDirectory, messages, logger, groupOf, player -> messages);
    }

    public static NetworkPack start(ProxyServer proxy, SystemConfig.ResourcePack config, Path dataDirectory,
                                    Messages messages, Logger logger, Function<String, Optional<String>> groupOf,
                                    Function<Player, Messages> localized) {
        return start(proxy, config, dataDirectory, logger, groupOf, localized, Optional.empty());
    }

    public static NetworkPack start(ProxyServer proxy, SystemConfig.ResourcePack config, Path dataDirectory,
                                    Logger logger, Function<String, Optional<String>> groupOf,
                                    Function<Player, Messages> localized, Function<Player, Language> languages) {
        return start(proxy, config, dataDirectory, logger, groupOf, localized, Optional.of(languages));
    }

    private static NetworkPack start(ProxyServer proxy, SystemConfig.ResourcePack config, Path dataDirectory,
                                     Logger logger, Function<String, Optional<String>> groupOf,
                                     Function<Player, Messages> localized, Optional<Function<Player, Language>> languages) {
        Optional<HttpServer> server = Optional.empty();
        try {
            if (config.port() < 0 || config.port() > 65535) {
                throw new IllegalArgumentException("Resource pack port must be between 0 and 65535");
            }
            var names = new LinkedHashSet<String>();
            names.add("base");
            if (languages.isPresent()) {
                for (var language : Language.values()) names.add("language-" + language.key());
            }
            config.groups().values().forEach(names::addAll);
            if (names.stream().anyMatch(name -> !name.matches("[a-z][a-z0-9-]*"))) {
                throw new IllegalArgumentException("Resource pack names must be lowercase letters, digits and dashes");
            }
            var packs = new LinkedHashMap<UUID, ResourcePackInfo>();
            var archives = new LinkedHashMap<String, byte[]>();
            for (var name : names) {
                var fileName = "blockcraft-" + name + ".zip";
                var bytes = Files.readAllBytes(dataDirectory.resolve(fileName));
                var url = config.baseUrl().resolve(fileName).toString();
                archives.put(fileName, bytes);
                packs.put(packId(name), proxy.createResourcePackBuilder(url)
                        .setId(packId(name)).setHash(sha1(bytes)).setShouldForce(true).build());
                logger.info("Offering resource pack {} ({} KiB) as {}", fileName, bytes.length / 1024, url);
            }
            if (config.port() > 0) server = Optional.of(serve(config.port(), archives));
            return new NetworkPack(proxy, Map.copyOf(packs), server, config, localized, logger, groupOf, languages);
        } catch (IOException | RuntimeException failure) {
            server.ifPresent(running -> running.stop(0));
            logger.warn("Could not prepare resource packs on port {}", config.port(), failure);
            return new NetworkPack(proxy, Map.of(), Optional.empty(), config, localized, logger, groupOf, languages);
        }
    }

    public void stop() {
        server.ifPresent(running -> running.stop(0));
    }

    public synchronized void replay(Player player, String group, String game) {
        var client = clients.computeIfAbsent(player.getUniqueId(), id -> new Client());
        client.replayGroup = group;
        client.replayGame = game;
    }

    public synchronized CompletableFuture<Boolean> prepareReplay(Player player, String game) {
        var destination = player.getCurrentServer().map(connection -> connection.getServerInfo().getName());
        var group = destination.flatMap(groupOf).filter(name -> groups.containsKey(name) && groups.get(name).isEmpty());
        if (group.isEmpty()) return CompletableFuture.completedFuture(false);
        var client = clients.computeIfAbsent(player.getUniqueId(), id -> new Client());
        client.replayGroup = group.orElseThrow();
        client.replayGame = game;
        var selected = selection(destination.orElseThrow(), client);
        if (selected.isEmpty()) return CompletableFuture.completedFuture(false);
        var needed = selected.orElseThrow();
        if (needed.stream().anyMatch(id -> failed(client.statuses.get(id)))) return CompletableFuture.completedFuture(false);
        var old = client.pending;
        client.pending = null;
        client.needed = needed;
        client.destination = destination.orElseThrow();
        var answer = new CompletableFuture<Void>();
        if (needed.stream().allMatch(id -> client.statuses.get(id) == PackStatus.APPLIED)) answer.complete(null);
        else {
            var pending = new Pending(answer);
            client.pending = pending;
            CompletableFuture.runAsync(() -> timedOut(player, client, pending),
                    CompletableFuture.delayedExecutor(wait.toMillis(), TimeUnit.MILLISECONDS));
            retry(player);
        }
        if (old != null) old.answer().complete(null);
        return answer.thenApply(ignored -> {
            synchronized (NetworkPack.this) {
                boolean applied = clients.get(player.getUniqueId()) == client && destination.orElseThrow().equals(client.destination)
                        && needed.stream().filter(id -> !isLanguagePack(id)).allMatch(client.needed::contains)
                        && client.needed.stream().filter(id -> !isLanguagePack(id)).allMatch(needed::contains)
                        && client.needed.stream().allMatch(id -> client.statuses.get(id) == PackStatus.APPLIED);
                if (applied) removeUnused(player, client);
                return applied;
            }
        });
    }

    private Optional<Set<UUID>> selection(String destination, Client client) {
        return groupOf.apply(destination).map(group -> {
            var names = groups.getOrDefault(group, List.of());
            if (names.isEmpty() && group.equals(client.replayGroup) && !group.equals(client.replayGame)) {
                names = groups.getOrDefault(client.replayGame, List.of());
            }
            var ids = new LinkedHashSet<UUID>();
            ids.add(ID);
            names.forEach(name -> ids.add(packId(name)));
            if (client.language != null) ids.add(client.language);
            return java.util.Collections.unmodifiableSet(ids);
        });
    }

    @Subscribe
    public synchronized EventTask onConfiguration(PlayerConfigurationEvent event) {
        var player = event.player();
        var client = clients.computeIfAbsent(player.getUniqueId(), id -> new Client());
        var old = client.pending;
        client.pending = null;
        client.language = languagePack(player);
        var destination = event.server().getServerInfo().getName();
        var selected = selection(destination, client);
        if (selected.isEmpty() || packs.isEmpty()) {
            player.disconnect(messages.apply(player).get(packs.isEmpty() ? "resource-pack.unavailable" : "resource-pack.unsupported-profile"));
            if (old != null) old.answer().complete(null);
            return EventTask.resumeWhenComplete(CompletableFuture.completedFuture(null));
        }
        client.needed = selected.orElseThrow();
        client.destination = destination;
        if (client.needed.stream().anyMatch(id -> failed(client.statuses.get(id)))) {
            player.disconnect(messages.apply(player).get("resource-pack.failed"));
            if (old != null) old.answer().complete(null);
            return EventTask.resumeWhenComplete(CompletableFuture.completedFuture(null));
        }
        var mustWait = client.needed.stream().anyMatch(id -> client.statuses.get(id) != PackStatus.APPLIED);
        var answer = new CompletableFuture<Void>();
        if (mustWait) {
            var pending = new Pending(answer);
            client.pending = pending;
            CompletableFuture.runAsync(() -> timedOut(player, client, pending),
                    CompletableFuture.delayedExecutor(wait.toMillis(), TimeUnit.MILLISECONDS));
        } else answer.complete(null);
        retry(player);
        if (old != null) old.answer().complete(null);
        return EventTask.resumeWhenComplete(answer);
    }

    private UUID languagePack(Player player) {
        return languages.map(resolve -> resolve.apply(player) == Language.ENGLISH ? ENGLISH : GERMAN).orElse(null);
    }

    private static boolean isLanguagePack(UUID id) {
        return GERMAN.equals(id) || ENGLISH.equals(id);
    }

    @Subscribe
    public void onClientSettingsChanged(PlayerSettingsChangedEvent event) {
        languageChanged(event.getPlayer());
    }

    public synchronized void languageChanged(Player player) {
        var client = clients.get(player.getUniqueId());
        var next = languagePack(player);
        if (client == null || next == null || next.equals(client.language) || packs.isEmpty()) return;
        var needed = new LinkedHashSet<>(client.needed);
        needed.remove(client.language);
        needed.add(next);
        client.language = next;
        client.needed = java.util.Collections.unmodifiableSet(needed);
        if (client.statuses.get(next) == PackStatus.APPLIED) {
            removeUnusedLanguages(player, client);
            if (client.needed.stream().allMatch(id -> client.statuses.get(id) == PackStatus.APPLIED)) answered(client);
            return;
        }
        if (client.pending == null) {
            var pending = new Pending(new CompletableFuture<>());
            client.pending = pending;
            CompletableFuture.runAsync(() -> timedOut(player, client, pending),
                    CompletableFuture.delayedExecutor(wait.toMillis(), TimeUnit.MILLISECONDS));
        }
        retry(player);
    }

    private synchronized void timedOut(Player player, Client client, Pending pending) {
        if (clients.get(player.getUniqueId()) != client || client.pending != pending) return;
        client.needed.stream().filter(id -> client.statuses.get(id) != PackStatus.APPLIED)
                .forEach(id -> client.statuses.put(id, PackStatus.FAILED));
        player.disconnect(messages.apply(player).get("resource-pack.timeout"));
        tellBase(player, client);
        answered(client);
    }

    public synchronized void retry(Player player) {
        if (packs.isEmpty()) {
            player.disconnect(messages.apply(player).get("resource-pack.unavailable"));
            return;
        }
        var client = clients.computeIfAbsent(player.getUniqueId(), id -> new Client());
        for (var id : client.needed) {
            var status = client.statuses.get(id);
            if (status == PackStatus.APPLIED || status == PackStatus.OFFERED || status == PackStatus.DOWNLOADING
                    || failed(status)) continue;
            client.statuses.put(id, PackStatus.OFFERED);
            offer(player, id);
        }
        tellBase(player, client);
    }

    private void offer(Player player, UUID id) {
        var pack = packs.get(id);
        player.sendResourcePackOffer(proxy.createResourcePackBuilder(pack.getUrl())
                .setId(id).setHash(pack.getHash()).setShouldForce(true)
                .setPrompt(messages.apply(player).get("resource-pack.prompt")).build());
    }

    @Subscribe
    public synchronized void onStatus(PlayerResourcePackStatusEvent event) {
        var client = clients.get(event.getPlayer().getUniqueId());
        var id = event.getPackId();
        if (client == null) return;
        if (event.getStatus() == PlayerResourcePackStatusEvent.Status.DISCARDED && client.removals.remove(id)) return;
        if (!client.statuses.containsKey(id)) return;
        if (isLanguagePack(id)) client.removals.remove(id);
        if (failed(client.statuses.get(id))) return;
        if (event.getStatus() == PlayerResourcePackStatusEvent.Status.FAILED_DOWNLOAD
                && client.needed.contains(id) && client.retries.getOrDefault(id, 0) < downloadRetries) {
            client.retries.merge(id, 1, Integer::sum);
            client.statuses.put(id, PackStatus.OFFERED);
            event.getPlayer().sendMessage(messages.apply(event.getPlayer()).get("resource-pack.retrying"));
            offer(event.getPlayer(), id);
            return;
        }
        PackStatus status;
        if (event.getStatus().isIntermediate()) status = PackStatus.DOWNLOADING;
        else if (event.getStatus() == PlayerResourcePackStatusEvent.Status.SUCCESSFUL) status = PackStatus.APPLIED;
        else if (event.getStatus() == PlayerResourcePackStatusEvent.Status.DECLINED) status = PackStatus.DECLINED;
        else status = PackStatus.FAILED;
        if (failed(status) && isLanguagePack(id) && !client.needed.contains(id)) {
            remove(event.getPlayer(), client, id);
            return;
        }
        client.statuses.put(id, status);
        if (failed(status) && client.needed.contains(id)) {
            logger.warn("{} could not load resource pack {}: {}", event.getPlayer().getUsername(), id, event.getStatus());
            event.getPlayer().disconnect(messages.apply(event.getPlayer()).get(status == PackStatus.DECLINED
                    ? "resource-pack.declined" : "resource-pack.failed"));
            answered(client);
        } else if (client.pending != null && client.needed.stream()
                .allMatch(pack -> client.statuses.get(pack) == PackStatus.APPLIED)) answered(client);
        if (isLanguagePack(id)) removeUnusedLanguages(event.getPlayer(), client);
        if (ID.equals(id)) tellBase(event.getPlayer(), client);
    }

    private static boolean failed(PackStatus status) {
        return status == PackStatus.DECLINED || status == PackStatus.FAILED;
    }

    private static void answered(Client client) {
        var pending = client.pending;
        client.pending = null;
        if (pending != null) pending.answer().complete(null);
    }

    private static void tellBase(Player player, Client client) {
        tell(player, client.statuses.getOrDefault(ID, PackStatus.UNAVAILABLE));
    }

    @Subscribe
    public synchronized void onServerPostConnect(ServerPostConnectEvent event) {
        var player = event.getPlayer();
        var client = clients.get(player.getUniqueId());
        if (client == null) return;
        var destination = player.getCurrentServer().map(connection -> connection.getServerInfo().getName());
        var selected = destination.flatMap(name -> selection(name, client));
        if (selected.isPresent() && destination.orElseThrow().equals(client.destination)) {
            client.needed = selected.orElseThrow();
            removeUnused(player, client);
            if (client.needed.stream().allMatch(id -> client.statuses.get(id) == PackStatus.APPLIED)) answered(client);
            if (destination.flatMap(groupOf).filter(client.replayGroup::equals).isEmpty()) {
                client.replayGroup = "";
                client.replayGame = "";
            }
        }
        tellBase(player, client);
    }

    private static void removeUnused(Player player, Client client) {
        removeUnusedLanguages(player, client);
        client.statuses.keySet().stream().filter(id -> !isLanguagePack(id) && !client.needed.contains(id))
                .toList().forEach(id -> remove(player, client, id));
    }

    private static void removeUnusedLanguages(Player player, Client client) {
        if (client.statuses.get(client.language) != PackStatus.APPLIED) return;
        client.statuses.keySet().stream().filter(NetworkPack::isLanguagePack).filter(id -> !id.equals(client.language))
                .filter(id -> client.statuses.get(id) == PackStatus.APPLIED || failed(client.statuses.get(id)))
                .toList().forEach(id -> remove(player, client, id));
    }

    private static void remove(Player player, Client client, UUID id) {
        client.statuses.remove(id);
        client.retries.remove(id);
        client.removals.add(id);
        player.removeResourcePacks(id);
    }

    @Subscribe
    public synchronized void onKick(KickedFromServerEvent event) {
        if (!event.kickedDuringServerConnect()) return;
        var player = event.getPlayer();
        var client = clients.get(player.getUniqueId());
        if (client == null || !client.destination.equals(event.getServer().getServerInfo().getName())) return;
        client.destination = player.getCurrentServer().map(connection -> connection.getServerInfo().getName()).orElse("");
        client.needed = selection(client.destination, client).orElse(Set.of(ID));
        removeUnused(player, client);
        answered(client);
    }

    @Subscribe
    public synchronized void onDisconnect(DisconnectEvent event) {
        if (LiveSession.endedBy(event)) {
            var client = clients.remove(event.getPlayer().getUniqueId());
            if (client != null) answered(client);
        }
    }

    public static boolean applied(Player player) {
        return player.getAppliedResourcePacks().stream().anyMatch(pack -> ID.equals(pack.getId()));
    }

    public static void tell(Player player, PackStatus status) {
        ProxyChannel.send(player, new ProxyMessage.Pack(status));
    }

    private static HttpServer serve(int port, Map<String, byte[]> archives) throws IOException {
        var server = HttpServer.create(new InetSocketAddress(port), 0);
        try {
            archives.forEach((fileName, bytes) -> server.createContext("/" + fileName, exchange -> {
                try (exchange) {
                    if (!exchange.getRequestURI().getPath().equals("/" + fileName)) {
                        exchange.sendResponseHeaders(404, -1);
                        return;
                    }
                    exchange.getResponseHeaders().add("Content-Type", "application/zip");
                    exchange.sendResponseHeaders(200, bytes.length);
                    exchange.getResponseBody().write(bytes);
                }
            }));
            server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
            server.start();
            return server;
        } catch (RuntimeException | Error failure) {
            server.stop(0);
            throw failure;
        }
    }

    private static byte[] sha1(byte[] bytes) {
        try {
            return MessageDigest.getInstance("SHA-1").digest(bytes);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
