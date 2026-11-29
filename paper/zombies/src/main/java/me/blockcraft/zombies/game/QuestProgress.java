package me.blockcraft.zombies.game;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/**
 * How far a run has come on the Kammer 7 quest. Each step follows the one before it only, so a step that already passed
 * or is still ahead is refused, and the quest runs once.
 */
final class QuestProgress {

    enum Step {
        DORMANT, SEARCH, REPAIR, READY, DESCENT, AWAKENING, FIGHT, DONE;

        String key() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    private final Set<QuestPart> found = EnumSet.noneOf(QuestPart.class);
    private Step step = Step.DORMANT;

    Step step() {
        return step;
    }

    int found() {
        return found.size();
    }

    boolean has(QuestPart part) {
        return found.contains(part);
    }

    /** Whether the team knows of the quest and it is not over, so the sidebar shows it. */
    boolean underway() {
        return step != Step.DORMANT && step != Step.DONE;
    }

    boolean hook() {
        return advance(Step.DORMANT, Step.SEARCH);
    }

    /** Whether the part was new; the last one turns the search into the repair. */
    boolean find(QuestPart part) {
        if (step != Step.SEARCH || !found.add(part)) {
            return false;
        }
        if (found.size() == QuestPart.values().length) {
            step = Step.REPAIR;
        }
        return true;
    }

    boolean repair() {
        return advance(Step.REPAIR, Step.READY);
    }

    boolean depart() {
        return advance(Step.READY, Step.DESCENT);
    }

    boolean arrive() {
        return advance(Step.DESCENT, Step.AWAKENING);
    }

    boolean breakOut() {
        return advance(Step.AWAKENING, Step.FIGHT);
    }

    /** A boss gone without a death, as a forced wave takes it, breaks out again. */
    boolean rearm() {
        return advance(Step.FIGHT, Step.AWAKENING);
    }

    boolean defeat() {
        return advance(Step.FIGHT, Step.DONE);
    }

    /** Ends the quest where it stands, such as when its boss cannot be called. */
    void abandon() {
        step = Step.DONE;
    }

    private boolean advance(Step from, Step to) {
        if (step != from) {
            return false;
        }
        step = to;
        return true;
    }
}
