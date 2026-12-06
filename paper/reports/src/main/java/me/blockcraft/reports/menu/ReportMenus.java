package me.blockcraft.reports.menu;

import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.dialog.Dialogs;
import me.blockcraft.api.menu.Menu;
import me.blockcraft.reports.ReportsPlugin;
import me.blockcraft.api.proxy.ProxyMessaging;
import me.blockcraft.api.settings.PaperLanguage;
import me.blockcraft.common.message.Messages;
import me.blockcraft.common.moderation.PunishmentCatalogRepository;
import me.blockcraft.common.moderation.PunishmentType;
import me.blockcraft.common.network.operation.NetworkRequest.PresetPunishment;
import me.blockcraft.common.network.operation.NetworkRequest.ClaimReport;
import me.blockcraft.common.network.operation.NetworkRequest.TimedPunishment;
import me.blockcraft.common.report.Report;
import me.blockcraft.common.report.ReportRepository;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.time.Duration;
import java.util.Optional;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Opens the report menus and routes their actions; {@code reported} filters a list to one accused player. Moving
 * to a player runs {@code /goto} on the proxy, punishing one is a typed request to it, so the proxy answers both.
 */
public final class ReportMenus {

    private final Plugin plugin;
    private final ReportRepository reports;
    private final PunishmentCatalogRepository catalog;
    private final Messages messages;

    public ReportMenus(Plugin plugin, ReportRepository reports, PunishmentCatalogRepository catalog, Messages messages) {
        this.plugin = plugin;
        this.reports = reports;
        this.catalog = catalog;
        this.messages = messages;
    }

    public void openList(Player player, Optional<String> reported) {
        if (!allowed(player)) {
            return;
        }
        BlockcraftApi.get().playerTasks().latest(player, () -> reported.map(reports::byReported).orElseGet(reports::all), list -> {
            if (!allowed(player)) {
                return;
            }
            new ReportListMenu(this, PaperLanguage.messages(messages, player), list, reported).open(player);
        });
    }

    public void openReport(Player player, Report report, Optional<String> reported) {
        if (!allowed(player)) {
            return;
        }
        BlockcraftApi.get().playerTasks().latest(player, () -> reports.byId(report.id()), current -> {
            if (!allowed(player)) {
                return;
            }
            current.ifPresentOrElse(updated -> new ReportDetailsDialog(this, PaperLanguage.messages(messages, player), updated, reported, player).open(player),
                    () -> reportClosed(player, report, reported));
        });
    }

    void reloadList(Player player, Optional<String> reported, Consumer<List<Report>> complete, Runnable failed) {
        if (!allowed(player)) {
            return;
        }
        BlockcraftApi.get().playerTasks().latest(player, () -> reported.map(reports::byReported).orElseGet(reports::all), list -> {
            if (allowed(player)) {
                complete.accept(list);
            }
        }, ignored -> { }, ignored -> failed.run());
    }

    /** The claim is guarded in SQL, so a lost race simply reopens the report with whoever actually holds it. */
    public void toggleClaim(Player player, Report report, Optional<String> reported) {
        if (!allowed(player)) {
            return;
        }
        String staff = BlockcraftApi.get().realName(player);
        var screen = BlockcraftApi.get().playerTasks().currentScreen(player);
        if (!report.isClaimedBy(player.getUniqueId(), staff)) {
            BlockcraftApi.get().operations().submit(player, new ClaimReport(report.id()), result -> {
                if (screen.getAsBoolean()) {
                    openReport(player, report, reported);
                }
            });
            return;
        }
        BlockcraftApi.get().playerTasks().write(player, () -> {
            reports.release(report.id(), player.getUniqueId(), staff);
            return reports.byId(report.id());
        }, current -> {
            if (!allowed(player)) {
                return;
            }
            current.ifPresentOrElse(updated -> {
                player.sendMessage(PaperLanguage.messages(messages, player).get(claimResult(updated, player.getUniqueId(), staff), placeholders(PaperLanguage.messages(messages, player), updated)));
                if (screen.getAsBoolean()) {
                    openReport(player, updated, reported);
                }
            }, () -> {
                player.sendMessage(PaperLanguage.messages(messages, player).get("closed", Formatter.number("id", report.id())));
                if (screen.getAsBoolean()) {
                    openList(player, reported);
                }
            });
        });
    }

    private void reportClosed(Player player, Report report, Optional<String> reported) {
        player.sendMessage(PaperLanguage.messages(messages, player).get("closed", Formatter.number("id", report.id())));
        openList(player, reported);
    }

    private static String claimResult(Report report, UUID staffId, String staff) {
        if (report.isClaimedBy(staffId, staff)) {
            return "claim.taken";
        }
        return report.claimedBy().isPresent() ? "claim.held" : "claim.released";
    }

    public void resolve(Player player, Report report, Optional<String> reported) {
        if (!allowed(player)) {
            return;
        }
        String staff = BlockcraftApi.get().realName(player);
        var screen = BlockcraftApi.get().playerTasks().currentScreen(player);
        BlockcraftApi.get().playerTasks().write(player, () -> reports.close(report.id(), player.getUniqueId(), staff), closed -> {
            player.sendMessage(PaperLanguage.messages(messages, player).get(closed ? "resolved" : "closed", Formatter.number("id", report.id())));
            if (screen.getAsBoolean()) {
                openList(player, reported);
            }
        });
    }

    public void goTo(Player player, String target) {
        if (!allowed(player, "blockcraft.system.goto")) {
            return;
        }
        Menu.close(player);
        ProxyMessaging.runOnProxy(plugin, player, "goto " + target);
    }

    public void openPunish(Player player, Report report, Optional<String> reported) {
        openPunish(player, report, reported, Optional.empty());
    }

    /** A step that cannot be taken back asks once more, and {@code back} returns to the dialog it came from. */
    void confirm(Player player, Component title, Component question, Component yes, Consumer<Player> action, Consumer<Player> back) {
        var no = PaperLanguage.messages(BlockcraftApi.get().messages(), player).get("menu.back");
        Dialogs.show(player, Dialogs.create(title, List.of(DialogBody.plainMessage(question)), List.of(),
                DialogType.confirmation(Dialogs.button(yes, action), Dialogs.button(no, back))));
    }

    /** {@code draft} is the custom punishment a rejected form carried, so the moderator corrects it instead of retyping it. */
    private void openPunish(Player player, Report report, Optional<String> reported, Optional<PunishDialog.Custom> draft) {
        if (!allowed(player) || !punishmentsAllowed(player)) {
            return;
        }
        BlockcraftApi.get().playerTasks().latest(player, catalog::all, entries -> {
            if (!allowed(player) || !punishmentsAllowed(player)) {
                return;
            }
            new PunishDialog(this, PaperLanguage.messages(messages, player), report, reported, entries, draft, player).open(player);
        });
    }

    public void punish(Player player, Report report, PunishmentCatalogRepository.Entry entry) {
        if (!allowed(player, permission(entry.type()))) {
            return;
        }
        BlockcraftApi.get().operations().submit(player, new PresetPunishment(report.target(), entry.number()));
    }

    void punish(Player player, Report report, Optional<String> reported, Optional<PunishDialog.Custom> form) {
        if (!allowed(player)) {
            return;
        }
        if (form.isEmpty()) {
            player.sendMessage(PaperLanguage.messages(messages, player).get("punish.invalid"));
            openPunish(player, report, reported);
            return;
        }
        var custom = form.get();
        if (!allowed(player, permission(custom.type()))) {
            return;
        }
        if (custom.reason().isEmpty() || custom.totalHours() <= 0) {
            player.sendMessage(PaperLanguage.messages(messages, player).get(custom.reason().isEmpty() ? "punish.reason-missing" : "punish.duration-missing"));
            openPunish(player, report, reported, form);
            return;
        }
        BlockcraftApi.get().operations().submit(player, new TimedPunishment(report.target(), custom.type(),
                Duration.ofHours(custom.totalHours()).toSeconds(), custom.reason()));
    }

    public void promptStatus(Player player, Report report, Optional<String> reported) {
        if (!allowed(player)) {
            return;
        }
        new StatusDialog(this, PaperLanguage.messages(messages, player), report, reported, player).open(player);
    }

    void setStatus(Player player, Report report, Optional<String> reported, Optional<String> typed) {
        if (!allowed(player)) {
            return;
        }
        var entered = typed.filter(text -> !text.isEmpty());
        if (entered.isEmpty()) {
            player.sendMessage(PaperLanguage.messages(messages, player).get("status.cancelled"));
            openReport(player, report, reported);
            return;
        }
        String status = entered.get();
        var screen = BlockcraftApi.get().playerTasks().currentScreen(player);
        BlockcraftApi.get().playerTasks().write(player, () -> {
            reports.updateStatus(report.id(), status);
            return reports.byId(report.id());
        }, current -> {
            current.ifPresentOrElse(updated -> {
                player.sendMessage(PaperLanguage.messages(messages, player).get("status.updated", Formatter.number("id", updated.id()),
                        Placeholder.component("status", status(updated))));
                if (screen.getAsBoolean()) {
                    openReport(player, updated, reported);
                }
            }, () -> {
                player.sendMessage(PaperLanguage.messages(messages, player).get("closed", Formatter.number("id", report.id())));
                if (screen.getAsBoolean()) {
                    openList(player, reported);
                }
            });
        });
    }

    static boolean canPunish(Player player, PunishmentType type) {
        return player.hasPermission(permission(type));
    }

    private static String permission(PunishmentType type) {
        return switch (type) {
            case BAN -> "blockcraft.system.ban";
            case MUTE -> "blockcraft.system.mute";
        };
    }

    private boolean punishmentsAllowed(Player player) {
        if (canPunish(player, PunishmentType.BAN) || canPunish(player, PunishmentType.MUTE)) {
            return true;
        }
        player.sendMessage(PaperLanguage.messages(messages, player).get("no-permission"));
        return false;
    }

    private boolean allowed(Player player, String permission) {
        if (!allowed(player)) {
            return false;
        }
        if (player.hasPermission(permission)) {
            return true;
        }
        player.sendMessage(PaperLanguage.messages(messages, player).get("no-permission"));
        return false;
    }

    private boolean allowed(Player player) {
        if (!player.isOnline()) {
            return false;
        }
        if (player.hasPermission(ReportsPlugin.MENU_PERMISSION)) {
            return true;
        }
        player.sendMessage(PaperLanguage.messages(messages, player).get("no-permission"));
        return false;
    }

    /** Statuses were historically typed with {@code &} colour codes, so stored values keep rendering that way. */
    static Component status(Report report) {
        return LegacyComponentSerializer.legacyAmpersand().deserialize(report.status());
    }

    static TagResolver placeholders(Messages messages, Report report) {
        return TagResolver.resolver(
                Formatter.number("id", report.id()),
                Placeholder.unparsed("player", report.reported()),
                Placeholder.unparsed("reporter", report.reporter()),
                Placeholder.unparsed("reason", report.reason()),
                Placeholder.unparsed("server", report.server()),
                Placeholder.component("status", status(report)),
                Placeholder.component("age", Age.since(messages, report.createdAt())),
                Placeholder.component("claimer", report.claimedBy()
                        .map(holder -> messages.get("menu.claimed-by", Placeholder.unparsed("staff", holder)))
                        .orElseGet(() -> messages.get("menu.unclaimed"))));
    }

}
