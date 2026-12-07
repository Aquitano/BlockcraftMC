package me.blockcraft.sternenfront.game;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/** Where a fighter should go: the post to head for on the field, and the spawn to recommend while they deploy. */
public final class BattlePlan {

    public record Point(double x, double z) {
        public double distanceSquared(Point other) {
            return Math.pow(x - other.x, 2) + Math.pow(z - other.z, 2);
        }
    }

    /**
     * {@code deployable} once the faction holds the post and no enemy keeps it from spawning there, {@code attacked} while
     * enemies close in on it whom its defenders do not outnumber, and {@code taken} for a while after the faction took it.
     */
    public record Post(int index, Point center, boolean deployable, boolean priority, boolean attacked, boolean taken) { }

    /** Why a spawn is the recommended one, which the deploy screen names. */
    public sealed interface Reason {
        record Attacked(int post) implements Reason { }

        record Taken() implements Reason { }

        record Remembered() implements Reason { }

        /** The recommended post is the assault's priority itself. */
        record Priority() implements Reason { }

        /** The recommended post is the one nearest the enemy, with every post held and safe. */
        record Forward() implements Reason { }

        /** The open spawn nearest the {@code target} post the faction heads for. */
        record Nearest(int target) implements Reason { }

        record NoSafePost() implements Reason { }
    }

    public record Recommendation(Spawn spawn, Reason reason) { }

    private BattlePlan() { }

    /** The assault's priority, else the nearest post to take, else the post nearest the enemy to hold. */
    public static Optional<Post> postToHeadFor(List<Post> posts, Point origin, Point enemyHeadquarters) {
        return posts.stream().filter(Post::priority).findFirst()
                .or(() -> posts.stream().filter(post -> !post.deployable())
                        .min(Comparator.comparingDouble(post -> origin.distanceSquared(post.center()))))
                .or(() -> posts.stream().min(Comparator.comparingDouble(post -> enemyHeadquarters.distanceSquared(post.center()))));
    }

    /**
     * In this order: an open post under attack, one the faction just took, the post the player chose before outside an
     * assault, the open post nearest where the faction heads for if it lies nearer than headquarters, and headquarters.
     * Between equals the one nearer that target wins, then the earlier letter.
     */
    public static Recommendation recommend(List<Post> posts, Point headquarters, Point enemyHeadquarters, Optional<Spawn> remembered,
                                           Predicate<Spawn> available) {
        var target = postToHeadFor(posts, headquarters, enemyHeadquarters);
        var aim = target.map(Post::center).orElse(enemyHeadquarters);
        var nearest = Comparator.comparingDouble((Post post) -> post.center().distanceSquared(aim)).thenComparingInt(Post::index);
        var open = posts.stream().filter(Post::deployable).toList();
        return open.stream().filter(Post::attacked).min(nearest).map(post -> at(post, new Reason.Attacked(post.index())))
                .or(() -> open.stream().filter(Post::taken).min(nearest).map(post -> at(post, new Reason.Taken())))
                .or(() -> remembered.filter(Spawn.Post.class::isInstance).filter(ignored -> posts.stream().noneMatch(Post::priority))
                        .filter(available).map(spawn -> new Recommendation(spawn, new Reason.Remembered())))
                .or(() -> open.stream().filter(post -> post.center().distanceSquared(aim) < headquarters.distanceSquared(aim))
                        .min(nearest).map(post -> at(post, target.filter(post::equals)
                                .<Reason>map(aimed -> aimed.priority() ? new Reason.Priority() : new Reason.Forward())
                                .orElseGet(() -> new Reason.Nearest(target.orElseThrow().index())))))
                .orElseGet(() -> new Recommendation(new Spawn.Headquarters(), open.isEmpty() || target.isEmpty()
                        ? new Reason.NoSafePost() : new Reason.Nearest(target.get().index())));
    }

    private static Recommendation at(Post post, Reason reason) {
        return new Recommendation(new Spawn.Post(post.index()), reason);
    }

    public static Spawn resolve(Spawn wanted, Predicate<Spawn> available, Spawn recommendation) {
        if (available.test(wanted)) return wanted;
        return available.test(recommendation) ? recommendation : new Spawn.Headquarters();
    }
}
