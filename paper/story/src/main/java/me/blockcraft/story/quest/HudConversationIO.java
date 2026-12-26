package me.blockcraft.story.quest;

import me.blockcraft.api.settings.PaperLanguage;
import me.blockcraft.common.message.Language;
import me.blockcraft.common.message.Messages;
import me.blockcraft.story.debug.Trace;
import me.blockcraft.story.dialogue.DialogueHud;
import me.blockcraft.story.dialogue.Voices;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.betonquest.betonquest.api.profile.OnlineProfile;
import org.betonquest.betonquest.conversation.Conversation;
import org.betonquest.betonquest.conversation.ConversationIO;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * BetonQuest's conversation output through the {@link DialogueHud}, as the conversation IO {@code blockhud}. BetonQuest
 * ends a conversation as soon as it has shown a line without answers, so that end waits until the player has read it;
 * any other end, such as walking away mid-question, closes the panel at once.
 * A line's voice is the NPC option it came from, {@code <conversation>.<option>}, found by its text.
 */
final class HudConversationIO implements ConversationIO {

    static final String NAME = "blockhud";

    private final Plugin plugin;
    private final Conversation conversation;
    private final OnlineProfile profile;
    private final DialogueHud hud;
    private final Voices voices;
    private final Trace trace;
    private final Messages messages;
    private final List<String> answers = new ArrayList<>();
    private Component speaker = Component.empty();
    private Component text = Component.empty();
    private Runnable ended;
    private boolean read;

    HudConversationIO(Plugin plugin, Conversation conversation, OnlineProfile profile, DialogueHud hud, Voices voices, Trace trace, Messages messages) {
        this.plugin = plugin;
        this.trace = trace;
        this.conversation = conversation;
        this.profile = profile;
        this.hud = hud;
        this.voices = voices;
        this.messages = messages;
    }

    @Override
    public void begin() {
    }

    @Override
    public void setNpcResponse(Component npcName, Component response) {
        speaker = npcName;
        text = response;
    }

    @Override
    public void addPlayerOption(Component option, ConfigurationSection properties) {
        answers.add(plain(option));
    }

    @Override
    public void display() {
        var player = profile.getPlayer();
        var line = plain(text);
        if (line.isBlank() && answers.isEmpty()) {
            conversation.endConversation();
            return;
        }
        read = false;
        var key = optionKey(line, "NPC_options");
        trace.event("line", conversation.getID().get() + "." + key.orElse("?") + " to " + player.getName() + ", " + answers.size() + " answers");
        var originalAnswers = List.copyOf(answers);
        var answerKeys = originalAnswers.stream().map(answer -> optionKey(answer, "player_options")).toList();
        var originalSpeaker = plain(speaker);
        var voice = key.flatMap(option -> voices.of(conversation.getID().get() + "." + option));
        String conversationKey = "conversation." + conversation.getID().get();
        var shown = localizedAnswers(player, conversationKey, originalAnswers, answerKeys);
        hud.say(player, viewer -> new DialogueHud.Line(
                localized(viewer, "conversation.speaker." + conversation.getID().get(), originalSpeaker),
                key.map(option -> localized(viewer, conversationKey + ".line." + option, line)).orElse(line), voice),
                viewer -> localizedAnswers(viewer, conversationKey, originalAnswers, answerKeys), new DialogueHud.Reply() {
            @Override
            public void chosen(int index) {
                trace.event("answer", player.getName() + " chose " + (index + 1) + ": " + shown.get(index));
                conversation.passPlayerAnswer(index + 1);
            }

            @Override
            public void read() {
                HudConversationIO.this.read = true;
                if (ended != null) finish();
            }

            @Override
            public void closed() {
                conversation.endConversation();
            }
        });
    }

    private List<String> localizedAnswers(org.bukkit.entity.Player viewer, String conversationKey, List<String> original,
                                          List<Optional<String>> keys) {
        return java.util.stream.IntStream.range(0, original.size()).mapToObj(index -> {
            String text = original.get(index);
            return keys.get(index).map(key -> localized(viewer, conversationKey + ".answer." + key, text)).orElse(text);
        }).toList();
    }

    private String localized(org.bukkit.entity.Player viewer, String key, String original) {
        var language = PaperLanguage.of(viewer);
        var catalog = messages.forLanguage(language);
        return language == Language.ENGLISH && catalog.has(key) ? plain(catalog.get(key)) : original;
    }

    /** BetonQuest passes rendered text, while the voice and translation use the option's key. */
    private Optional<String> optionKey(String line, String section) {
        var name = conversation.getID().get();
        var options = conversation.getPackage().getConfig().getConfigurationSection("conversations." + name + "." + section);
        if (options == null) return Optional.empty();
        return options.getKeys(false).stream()
                .filter(option -> line.equals(MiniMessage.miniMessage().stripTags(options.getString(option + ".text", "")).trim()))
                .findFirst();
    }

    @Override
    public void clear() {
        answers.clear();
        speaker = Component.empty();
        text = Component.empty();
    }

    @Override
    public void end(Runnable callback) {
        if (!plugin.getServer().isPrimaryThread()) {
            plugin.getServer().getScheduler().runTask(plugin, () -> end(callback));
            return;
        }
        ended = callback;
        if (read || !answers.isEmpty() || !hud.showing(profile.getPlayer())) finish();
    }

    private void finish() {
        var callback = ended;
        ended = null;
        hud.close(profile.getPlayer());
        callback.run();
    }

    private static String plain(Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component).trim();
    }
}
