package me.blockcraft.core.command;

import me.blockcraft.api.settings.PaperLanguage;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import me.blockcraft.common.message.Messages;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.WeatherType;

import java.util.Optional;
import java.util.function.Function;

/** Weather of the player's own until reset or rejoin; the world and everyone else keep theirs. */
public final class PWeatherCommand {

    private PWeatherCommand() {
    }

    public static LiteralCommandNode<CommandSourceStack> create(Messages messages) {
        var targets = new SelfOrOthers("pweather", messages);
        var clear = weather(Optional.of(WeatherType.CLEAR), catalog -> catalog.get("pweather.clear"), messages);
        var rain = weather(Optional.of(WeatherType.DOWNFALL), catalog -> catalog.get("pweather.rain"), messages);
        return Commands.literal("pweather")
                .requires(CorePermission.of("pweather"))
                .executes(context -> {
                    context.getSource().getSender().sendMessage(PaperLanguage.messages(messages, context.getSource().getSender()).get("pweather.usage"));
                    return Command.SINGLE_SUCCESS;
                })
                .then(targets.executes(Commands.literal("clear"), clear))
                .then(targets.executes(Commands.literal("rain"), rain))
                .then(targets.executes(Commands.literal("reset"), weather(Optional.empty(), catalog -> Component.empty(), messages)))
                .build();
    }

    private static SelfOrOthers.Action weather(Optional<WeatherType> weather, Function<Messages, Component> label, Messages messages) {
        return (sender, target) -> {
            weather.ifPresentOrElse(target::setPlayerWeather, target::resetPlayerWeather);
            var targetMessages = PaperLanguage.messages(messages, target);
            target.sendMessage(targetMessages.get(weather.isPresent() ? "pweather.set" : "pweather.reset", Placeholder.component("weather", label.apply(targetMessages))));
            return SelfOrOthers.Outcome.told(weather.isPresent() ? "pweather.set-other" : "pweather.reset-other", Placeholder.component("weather", label.apply(PaperLanguage.messages(messages, sender))));
        };
    }
}
