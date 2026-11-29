package me.blockcraft.system.network;

import me.blockcraft.common.anticheat.AnticheatEvidenceRepository;
import me.blockcraft.common.db.DatabaseException;
import me.blockcraft.system.SystemConfig;
import org.slf4j.Logger;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;

/**
 * Records a Grim check that flags many distinct players within a short window, which more often means the check
 * misfires, after an update or on one game's mechanics, than that many cheaters came at once. The proxy reads the
 * evidence every Paper server writes to {@code bc_anticheat_evidence}, as its staff notices carry only rendered text.
 * A check is recorded once while it stays above the count.
 */
public final class AnticheatBursts implements Runnable {

    private final AnticheatEvidenceRepository evidence;
    private final SystemConfig.Alerts.AnticheatBurst limits;
    private final Incidents incidents;
    private final Logger logger;
    private final Set<String> bursting = new HashSet<>();

    public AnticheatBursts(AnticheatEvidenceRepository evidence, SystemConfig.Alerts.AnticheatBurst limits,
                           Incidents incidents, Logger logger) {
        this.evidence = evidence;
        this.limits = limits;
        this.incidents = incidents;
        this.logger = logger;
    }

    @Override
    public synchronized void run() {
        try {
            var bursts = evidence.bursts(Instant.now().minus(limits.window()), limits.players());
            bursts.stream().filter(burst -> !bursting.contains(burst.check())).forEach(burst ->
                    incidents.report(Incidents.Kind.ANTICHEAT_BURST, String.join(",", burst.servers()), "check "
                            + burst.check() + " flagged " + burst.players() + " players within " + limits.window().toMinutes()
                            + " min, likely a false positive"));
            bursting.clear();
            bursting.addAll(bursts.stream().map(AnticheatEvidenceRepository.Burst::check).toList());
        } catch (DatabaseException e) {
            logger.warn("Could not read the anticheat evidence for bursts", e);
        }
    }
}
