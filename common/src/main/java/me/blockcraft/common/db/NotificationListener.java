package me.blockcraft.common.db;

import org.postgresql.PGConnection;
import org.slf4j.Logger;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * {@code LISTEN} on a connection of its own, outside the pool, since a pooled or transaction-pooled connection
 * cannot keep a session. One virtual thread waits for notifications and hands each to the subscribers of its
 * channel, one at a time. While the process is quiet it closes the connection and neither pings nor reconnects. A
 * notification sent while the connection is down is lost, so every (re)connect calls each subscriber's resync once
 * its channel is listened to again.
 */
final class NotificationListener implements AutoCloseable {

    @FunctionalInterface
    interface Connector {
        Connection open() throws SQLException;
    }

    private record Subscription(String channel, Consumer<String> onNotify, Runnable resync) {
    }

    private static final Pattern CHANNEL = Pattern.compile("[a-z_]+");
    private static final int WAIT_MILLIS = 500;
    /** A connection that died without a word would otherwise wait forever. */
    private static final Duration PING_AFTER_SILENCE = Duration.ofSeconds(60);
    private static final int PING_TIMEOUT_SECONDS = 5;
    /**
     * The connection's read deadline, so a {@code LISTEN} or a login on a connection that went silent fails into the
     * reconnect as well. The timed waits for notifications and the ping set their own, shorter ones.
     */
    static final Duration READ_TIMEOUT = PING_AFTER_SILENCE.plusSeconds(30);
    private static final Duration FIRST_RETRY = Duration.ofSeconds(1);
    private static final Duration LAST_RETRY = Duration.ofSeconds(30);

    private final Connector connector;
    private final BooleanSupplier quiet;
    private final Logger logger;
    private final List<Subscription> active = new CopyOnWriteArrayList<>();
    private final Queue<Subscription> pending = new ConcurrentLinkedQueue<>();
    private final Thread thread;
    private volatile boolean closed;

    NotificationListener(Connector connector, BooleanSupplier quiet, Logger logger, String name) {
        this.connector = connector;
        this.quiet = quiet;
        this.logger = logger;
        this.thread = Thread.ofVirtual().name(name).start(this::run);
    }

    /** {@code onNotify} gets each payload and {@code resync} runs whenever notifications may have been missed. */
    void subscribe(String channel, Consumer<String> onNotify, Runnable resync) {
        if (!CHANNEL.matcher(channel).matches()) {
            throw new IllegalArgumentException("Not a channel name: " + channel);
        }
        pending.add(new Subscription(channel, onNotify, resync));
    }

    @Override
    public void close() {
        closed = true;
        thread.interrupt();
        try {
            thread.join(Duration.ofSeconds(5));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void run() {
        var retry = FIRST_RETRY;
        boolean failing = false;
        while (!closed) {
            if (quiet.getAsBoolean()) {
                if (!rest(Duration.ofMillis(WAIT_MILLIS))) {
                    return;
                }
                continue;
            }
            try (var connection = connector.open()) {
                var listening = new HashSet<String>();
                for (var subscription : active) {
                    listen(connection, listening, subscription.channel());
                }
                if (failing) {
                    logger.info("Listening for database notifications again");
                }
                failing = false;
                retry = FIRST_RETRY;
                active.forEach(this::resync);
                receive(connection, listening);
            } catch (SQLException | RuntimeException e) {
                if (closed) {
                    return;
                }
                if (!failing) {
                    logger.warn("Database notifications stopped, reconnecting: {}", e.getMessage());
                }
                failing = true;
                if (!rest(retry)) {
                    return;
                }
                var doubled = retry.multipliedBy(2);
                retry = doubled.compareTo(LAST_RETRY) < 0 ? doubled : LAST_RETRY;
            }
        }
    }

    private static boolean rest(Duration duration) {
        try {
            Thread.sleep(duration);
            return true;
        } catch (InterruptedException interrupted) {
            return false;
        }
    }

    private void receive(Connection connection, Set<String> listening) throws SQLException {
        var notifications = connection.unwrap(PGConnection.class);
        long heard = System.nanoTime();
        while (!closed && !quiet.getAsBoolean()) {
            for (Subscription added; (added = pending.poll()) != null; ) {
                active.add(added);
                listen(connection, listening, added.channel());
                resync(added);
            }
            var received = notifications.getNotifications(WAIT_MILLIS);
            if (received != null && received.length > 0) {
                heard = System.nanoTime();
                for (var notification : received) {
                    for (var subscription : active) {
                        if (subscription.channel().equals(notification.getName())) {
                            deliver(subscription, notification.getParameter());
                        }
                    }
                }
            } else if (System.nanoTime() - heard > PING_AFTER_SILENCE.toNanos()) {
                if (!connection.isValid(PING_TIMEOUT_SECONDS)) {
                    throw new SQLException("The notification connection stopped answering");
                }
                heard = System.nanoTime();
            }
        }
    }

    private static void listen(Connection connection, Set<String> listening, String channel) throws SQLException {
        if (listening.add(channel)) {
            try (var statement = connection.createStatement()) {
                statement.execute("LISTEN " + channel);
            }
        }
    }

    private void deliver(Subscription subscription, String payload) {
        try {
            subscription.onNotify().accept(payload);
        } catch (RuntimeException | Error e) {
            logger.warn("A subscriber of {} failed on {}", subscription.channel(), payload, e);
        }
    }

    private void resync(Subscription subscription) {
        try {
            subscription.resync().run();
        } catch (RuntimeException | Error e) {
            logger.warn("A subscriber of {} failed to resync", subscription.channel(), e);
        }
    }
}
