package me.blockcraft.api.task;

import org.bukkit.plugin.Plugin;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Blocking work off the main thread that runs one job at a time per key, in the order it was submitted; different
 * keys still run side by side. Bukkit's async pool alone runs a save and the delete right behind it concurrently,
 * so the stale row can land last. A job for several keys, such as one statement for a whole round, waits for each
 * key's earlier jobs and holds up each key's later ones.
 */
public final class SerialTasks<K> {

    private final Plugin plugin;
    private final Map<K, CompletableFuture<?>> tails = new ConcurrentHashMap<>();

    public SerialTasks(Plugin plugin) {
        this.plugin = plugin;
    }

    /** Completes off the main thread. A failed job is logged and completes exceptionally; the next one still runs. */
    public <T> CompletableFuture<T> submit(K key, Supplier<T> work) {
        return submit(List.of(key), work);
    }

    /** Queued under all keys at once, so two jobs that share keys can never wait for each other. */
    public synchronized <T> CompletableFuture<T> submit(Collection<K> keys, Supplier<T> work) {
        var job = new CompletableFuture<T>();
        var unique = Set.copyOf(keys);
        var earlier = unique.stream().map(key -> tails.put(key, job)).filter(Objects::nonNull).toArray(CompletableFuture[]::new);
        CompletableFuture.allOf(earlier).whenComplete((result, failure) -> start(unique, job, work));
        job.whenComplete((result, failure) -> unique.forEach(key -> tails.remove(key, job)));
        return job;
    }

    public void run(K key, Runnable work) {
        run(List.of(key), work);
    }

    public void run(Collection<K> keys, Runnable work) {
        submit(keys, () -> {
            work.run();
            return null;
        });
    }

    /** {@link Tasks#async(Plugin, Supplier, Consumer, Runnable)} in line with the key's other jobs. */
    public <T> void submit(K key, Supplier<T> work, Consumer<T> onMainThread, Runnable onFailure) {
        submit(List.of(key), work, onMainThread, onFailure);
    }

    public <T> void submit(Collection<K> keys, Supplier<T> work, Consumer<T> onMainThread, Runnable onFailure) {
        submit(keys, work).whenComplete((result, failure) -> {
            if (plugin.isEnabled()) {
                Tasks.sync(plugin, failure == null ? () -> onMainThread.accept(result) : onFailure);
            }
        });
    }

    private <T> void start(Set<K> keys, CompletableFuture<T> job, Supplier<T> work) {
        try {
            Tasks.async(plugin, () -> {
                try {
                    job.complete(work.get());
                } catch (RuntimeException e) {
                    plugin.getSLF4JLogger().warn("Queued task for {} failed", keys, e);
                    job.completeExceptionally(e);
                }
            });
        } catch (RuntimeException e) {
            plugin.getSLF4JLogger().warn("Could not queue a task for {}", keys, e);
            job.completeExceptionally(e);
        }
    }
}
