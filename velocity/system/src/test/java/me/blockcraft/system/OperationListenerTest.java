package me.blockcraft.system;

import com.velocitypowered.api.event.Continuation;
import com.velocitypowered.api.event.EventTask;
import com.velocitypowered.api.event.connection.PluginMessageEvent;
import com.velocitypowered.api.proxy.ServerConnection;
import com.velocitypowered.api.proxy.messages.MinecraftChannelIdentifier;
import me.blockcraft.common.message.Messages;
import me.blockcraft.common.message.Language;
import me.blockcraft.common.network.operation.NetworkRequest;
import me.blockcraft.common.network.operation.OperationCodec;
import me.blockcraft.common.network.operation.OperationResult;
import me.blockcraft.system.listener.OperationListener;
import org.junit.Before;
import org.junit.Test;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class OperationListenerTest {

    private static final MinecraftChannelIdentifier CHANNEL = MinecraftChannelIdentifier.from(OperationCodec.CHANNEL);
    private static final NetworkRequest REPORT = new NetworkRequest.SubmitReport("Target", "Spam");

    private final FakeProxy proxy = new FakeProxy();
    private final AtomicInteger executions = new AtomicInteger();
    private Messages messages;

    @Before
    public void loadMessages() throws Exception {
        messages = Messages.load(Files.createTempDirectory("operation-messages"), () -> OperationListenerTest.class.getResourceAsStream("/messages.yml"));
    }

    @Test
    public void executesOnceAndAnswersTheSameRequestIdFromMemory() throws Exception {
        var listener = listener((player, request) -> {
            executions.incrementAndGet();
            return OperationResult.APPLIED;
        });
        var player = proxy.join("Player");
        var backend = proxy.connect(player, "lobby");
        var id = UUID.randomUUID();

        deliver(listener, backend, id);
        deliver(listener, backend, id);

        assertEquals(1, executions.get());
        assertEquals(2, proxy.sentTo(backend).size());
        for (var reply : proxy.sentTo(backend)) {
            assertEquals(new OperationCodec.Reply(id, OperationResult.APPLIED), OperationCodec.reply(reply));
        }
    }

    @Test
    public void ignoresARequestFromAServerThePlayerHasLeft() throws Exception {
        var listener = listener((player, request) -> {
            executions.incrementAndGet();
            return OperationResult.APPLIED;
        });
        var player = proxy.join("Player");
        var old = proxy.connect(player, "lobby");
        proxy.connect(player, "quicksg");

        deliver(listener, old, UUID.randomUUID());

        assertEquals(0, executions.get());
        assertTrue(proxy.sentTo(old).isEmpty());
    }

    @Test
    public void languageAcceptedOnOneBackendCanBeAppliedAfterTravel() {
        var workers = new ArrayDeque<Runnable>();
        var request = new NetworkRequest.SetLanguage(Language.ENGLISH);
        var visited = proxy.join("Traveler");
        var old = proxy.connect(visited, "lobby");
        var choices = new PlayerChoices(null, LoggerFactory.getLogger(OperationListenerTest.class));
        var listener = listener((player, received) -> {
            assertEquals(request, received);
            choices.set(player, me.blockcraft.common.settings.PlayerSetting.LANGUAGE, "en");
            executions.incrementAndGet();
            return OperationResult.APPLIED;
        }, workers::addLast);
        var pending = languageRequest(listener, old, Language.ENGLISH);
        var current = proxy.connect(visited, "quicksg");
        workers.removeFirst().run();
        finish(pending);

        choices.onServerConnected(new com.velocitypowered.api.event.player.ServerPostConnectEvent(visited, old.getServer()));
        assertEquals(1, executions.get());
        assertTrue(proxy.sentTo(old).isEmpty());
        assertEquals(1, proxy.sentTo(current).size());
    }

    @Test
    public void laterLanguageChoiceOnTheNewBackendWinsEvenWhenItsWorkerRunsFirst() {
        var workers = new ArrayDeque<Runnable>();
        var applied = new ArrayList<Language>();
        var listener = listener((player, request) -> {
            applied.add(((NetworkRequest.SetLanguage) request).language());
            return OperationResult.APPLIED;
        }, workers::addLast);
        var player = proxy.join("Traveler");
        var lobby = proxy.connect(player, "lobby");
        var first = languageRequest(listener, lobby, Language.ENGLISH);
        var game = proxy.connect(player, "quicksg");
        var second = languageRequest(listener, game, Language.GERMAN);

        while (!workers.isEmpty()) {
            workers.removeLast().run();
        }
        finish(second);
        finish(first);

        assertEquals(List.of(Language.ENGLISH, Language.GERMAN), applied);
        assertTrue(proxy.sentTo(lobby).isEmpty());
        assertEquals(1, proxy.sentTo(game).size());
    }

    private static EventTask languageRequest(OperationListener listener, ServerConnection backend, Language language) {
        var data = OperationCodec.encode(new OperationCodec.Request(UUID.randomUUID(), new NetworkRequest.SetLanguage(language)));
        return listener.onMessage(new PluginMessageEvent(backend, backend.getPlayer(), CHANNEL, data));
    }

    @Test
    public void aBrokenHandlerAnswersFailedAndTellsThePlayer() throws Exception {
        var listener = listener((player, request) -> {
            throw new IllegalStateException("boom");
        });
        var player = proxy.join("Player");
        var backend = proxy.connect(player, "lobby");
        var id = UUID.randomUUID();

        deliver(listener, backend, id);

        assertEquals(new OperationCodec.Reply(id, OperationResult.FAILED), OperationCodec.reply(proxy.sentTo(backend).getFirst()));
        assertEquals(1, proxy.received(player).size());
    }

    @Test
    public void aSlowOperationDoesNotBlockAnotherPlayer() throws Exception {
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var first = proxy.join("First");
        var second = proxy.join("Second");
        var firstBackend = proxy.connect(first, "lobby");
        var secondBackend = proxy.connect(second, "lobby");
        var listener = listener((player, request) -> {
            if (player == first) {
                entered.countDown();
                await(release);
            }
            return OperationResult.APPLIED;
        });
        try (var workers = Executors.newFixedThreadPool(2)) {
            var blocked = workers.submit(() -> deliver(listener, firstBackend, UUID.randomUUID()));
            try {
                assertTrue(entered.await(5, TimeUnit.SECONDS));
                workers.submit(() -> deliver(listener, secondBackend, UUID.randomUUID())).get(2, TimeUnit.SECONDS);
                assertEquals(1, proxy.sentTo(secondBackend).size());
            } finally {
                release.countDown();
                blocked.get(5, TimeUnit.SECONDS);
            }
        }
    }

    @Test
    public void concurrentDuplicatesStillExecuteOnlyOnce() throws Exception {
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var player = proxy.join("Player");
        var backend = proxy.connect(player, "lobby");
        var id = UUID.randomUUID();
        var listener = listener((actor, request) -> {
            executions.incrementAndGet();
            entered.countDown();
            await(release);
            return OperationResult.APPLIED;
        });
        try (var workers = Executors.newFixedThreadPool(2)) {
            var first = workers.submit(() -> deliver(listener, backend, id));
            try {
                assertTrue(entered.await(5, TimeUnit.SECONDS));
                var duplicate = workers.submit(() -> deliver(listener, backend, id));
                release.countDown();
                first.get(5, TimeUnit.SECONDS);
                duplicate.get(5, TimeUnit.SECONDS);
                assertEquals(1, executions.get());
                assertEquals(2, proxy.sentTo(backend).size());
            } finally {
                release.countDown();
            }
        }
    }

    private static void await(CountDownLatch signal) {
        try {
            assertTrue(signal.await(10, TimeUnit.SECONDS));
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new AssertionError(exception);
        }
    }

    private OperationListener listener(OperationListener.Handler handler) {
        return listener(handler, Runnable::run);
    }

    private OperationListener listener(OperationListener.Handler handler, Executor executor) {
        return new OperationListener(proxy.server, handler, player -> messages, executor, LoggerFactory.getLogger(OperationListenerTest.class));
    }

    private static void deliver(OperationListener listener, ServerConnection backend, UUID id) {
        deliver(listener, backend, id, REPORT);
    }

    private static void deliver(OperationListener listener, ServerConnection backend, UUID id, NetworkRequest request) {
        var data = OperationCodec.encode(new OperationCodec.Request(id, request));
        var task = listener.onMessage(new PluginMessageEvent(backend, backend.getPlayer(), CHANNEL, data));
        finish(task);
    }

    private static void finish(EventTask task) {
        task.execute(new Continuation() {
            @Override
            public void resume() {
            }

            @Override
            public void resumeWithException(Throwable exception) {
                throw new AssertionError(exception);
            }
        });
    }
}
