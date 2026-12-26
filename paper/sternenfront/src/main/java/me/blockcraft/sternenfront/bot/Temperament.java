package me.blockcraft.sternenfront.bot;

/**
 * How bold a bot is, from -1 (cautious) to 1 (bold), for all its lives: a bold bot waits less and stays exposed longer,
 * by up to {@code stretch} of each, and a cautious one the other way.
 */
record Temperament(double boldness) {

    int waiting(int ticks, double stretch) {
        return (int) Math.round(ticks * (1 - boldness * stretch));
    }

    int exposed(int ticks, double stretch) {
        return (int) Math.round(ticks * (1 + boldness * stretch));
    }

    /** A risk an even-tempered bot takes with {@code chance}: never for the most cautious, twice as often for the boldest. */
    double likelier(double chance) {
        return chance * (1 + boldness);
    }
}
