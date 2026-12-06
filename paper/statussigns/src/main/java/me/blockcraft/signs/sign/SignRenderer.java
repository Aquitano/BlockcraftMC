package me.blockcraft.signs.sign;

import me.blockcraft.api.BlockcraftApi;
import me.blockcraft.api.settings.PaperLanguage;
import me.blockcraft.common.message.Language;
import me.blockcraft.common.message.Messages;
import me.blockcraft.common.network.GroupStatus;
import me.blockcraft.common.network.ServerState;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Formatter;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Sign;
import org.bukkit.block.data.type.WallSign;
import org.bukkit.block.sign.Side;
import org.bukkit.entity.Player;

import java.util.Arrays;
import java.util.Locale;
import java.util.List;
import java.util.stream.Collectors;

public final class SignRenderer {

    private final Messages messages;

    public SignRenderer(Messages messages) {
        this.messages = messages;
    }

    /** Whether the sign and its indicator block now show {@code status}; false when either is not loaded. */
    public boolean render(StatusSign statusSign, GroupStatus status) {
        if (!statusSign.location().isChunkLoaded()) return false;
        var signBlock = statusSign.location().getBlock();
        if (!StatusSign.isSignType(signBlock.getType()) || !(signBlock.getState() instanceof Sign sign)) {
            return false;
        }
        var front = sign.getSide(Side.FRONT);
        var lines = lines(statusSign, status, Language.GERMAN);
        boolean changed = false;
        for (int index = 0; index < lines.size(); index++) {
            if (!front.line(index).equals(lines.get(index))) {
                front.line(index, lines.get(index));
                changed = true;
            }
        }
        var block = attachedBlock(sign);
        // A sleeping or starting game is yellow like a restarting one: not open yet, but a click gets the player in.
        var material = status.state().map(state -> indicator(state, status.joinable()))
                .orElse(status.clickable() ? Material.YELLOW_TERRACOTTA : Material.RED_TERRACOTTA);
        boolean indicated = block.getLocation().isChunkLoaded();
        if (indicated && block.getType() != material) {
            block.setType(material);
        }
        if (changed) sign.update();
        return indicated;
    }

    public void show(Player player, StatusSign statusSign, GroupStatus status) {
        var location = statusSign.location();
        if (!player.isOnline() || !location.isChunkLoaded() || !player.getWorld().equals(location.getWorld())
                || !player.isChunkSent(org.bukkit.Chunk.getChunkKey(location))
                || !(location.getBlock().getState() instanceof Sign sign)) {
            return;
        }
        var front = sign.getSide(Side.FRONT);
        var lines = lines(statusSign, status, PaperLanguage.of(player));
        for (int index = 0; index < lines.size(); index++) {
            front.line(index, lines.get(index));
        }
        player.sendBlockUpdate(location, sign);
    }

    private List<Component> lines(StatusSign statusSign, GroupStatus status, Language language) {
        var shared = BlockcraftApi.get().messages().forLanguage(language);
        String nameKey = "games." + statusSign.group() + ".name";
        var name = shared.has(nameKey) ? shared.get(nameKey) : readable(statusSign.group());
        String joinKey = status.online() == 0 ? "sign.first" : "sign.click";
        var localized = messages.forLanguage(language);
        return List.of(
                localized.get("sign.name", Placeholder.component("name", name)),
                shared.get("game-status." + status.availability().name().toLowerCase(Locale.ROOT)),
                status.maxPlayers() > 0 || status.online() > 0
                        ? localized.get("sign.players", Formatter.number("online", status.online()), Formatter.number("max", status.maxPlayers()))
                        : Component.empty(),
                localized.get(status.clickable() ? joinKey : "sign.retry"));
    }

    /** The name of a group the shared messages lack, from its id: {@code build-battle} becomes "Build Battle". */
    private static Component readable(String group) {
        return Component.text(Arrays.stream(group.split("[-_]+"))
                .filter(word -> !word.isEmpty())
                .map(word -> word.substring(0, 1).toUpperCase(Locale.ROOT) + word.substring(1))
                .collect(Collectors.joining(" ")));
    }

    private static Material indicator(ServerState state, boolean joinable) {
        if (joinable) {
            return Material.LIME_TERRACOTTA;
        }
        return switch (state) {
            case LOBBY, OPEN, INGAME -> Material.RED_TERRACOTTA;
            case RESTART -> Material.YELLOW_TERRACOTTA;
        };
    }

    private static Block attachedBlock(Sign sign) {
        BlockFace attachedFace = sign.getBlockData() instanceof WallSign wallSign
                ? wallSign.getFacing().getOppositeFace()
                : BlockFace.DOWN;
        return sign.getBlock().getRelative(attachedFace);
    }
}
