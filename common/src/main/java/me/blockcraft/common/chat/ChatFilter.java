package me.blockcraft.common.chat;

import me.blockcraft.common.config.YamlFile;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

import java.nio.file.Path;
import java.text.Normalizer;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Whether a chat line holds a blocked word or advertises another server, before anyone's bypass is considered. Public
 * chat on the backends and private chat on the proxy check the same lists, each from its plugin's
 * {@code chat-filter.yml}; the network's own addresses never count, though only as typed and standing apart from
 * what folding glues to them, so a look-alike of one, or one behind an invisible character, is still an
 * advertisement. The advertisement terms are loose on purpose to catch obfuscated addresses, so a term that
 * starts or ends with a letter only counts where no further letter is glued to that end: {@code .de} flags
 * "blockcraft.de" but not "ok.denke". A line is checked as typed and, when its chat renders the sender's colour codes,
 * also as {@link ChatColourCodes} renders it, since players allowed to colour chat would otherwise hide a word from the
 * filter but not from its readers. A line whose codes stay literal is read only as typed, so "L&F2P" is no "l2p".
 * Lines and lists are compared folded, never sent that way.
 */
public final class ChatFilter {

    private static final String FILE = "chat-filter.yml";
    private static final String NO_LETTER_AFTER = "(?!\\p{L})";
    private static final Pattern URL = Pattern.compile(
            "(https?://)?(www\\.)?\\S{2,}(?<!\\.)\\.(com|ru|net|org|co\\.uk|fr|tk|info|me|de|arpa|edu|firm|int|mil|mobi|nato|to|ms|vu|nl|ch|us|dk|gg|at|io|xyz)"
                    + NO_LETTER_AFTER);
    private static final Pattern IP = Pattern.compile(
            "(?<![0-9])((25[0-5]|2[0-4]\\d|[0-1]?\\d{1,2})(?: [.,_] |[.,_])){3}(25[0-5]|2[0-4]\\d|[0-1]?\\d{1,2})(?![0-9])");

    private static final Pattern SCHEME = Pattern.compile("^https?://");
    private static final Pattern ELLIPSES = Pattern.compile("[\\x{2025}\\x{2026}\\x{FE19}\\x{FE30}]");
    private static final Pattern UNSEEN = Pattern.compile("[\\p{M}\\p{Cf}\\x{115F}\\x{1160}\\x{3164}\\x{FFA0}]");
    private static final Pattern GLUED_BEFORE = Pattern.compile("[\\p{L}\\p{N}_-]$");
    private static final Pattern GLUED_AFTER = Pattern.compile("^(?:[\\p{L}\\p{N}_-]|\\.[\\p{L}\\p{N}])");
    private static final String LOOK_ALIKES = "аеорсухіјѕԁһӏԛԝАВЕКМНОРСТУХІЈЅαορικνυχεΑΒΕΖΗΙΚΜΝΟΡΤΥΧı";
    private static final String LATIN = "aeopcyxijsdhlqwabekmhopctyxijsaopikvuxeabezhikmnoptyxi";

    private final List<Pattern> ownAddresses;
    private final List<String> blockedWords;
    private final List<Pattern> advertisementTerms;

    /** {@code ownAddresses} as configured under {@code network}; a website's scheme is not part of what players type. */
    public ChatFilter(Collection<String> ownAddresses, List<String> blockedWords, List<String> advertisementTerms) {
        this.ownAddresses = ownAddresses.stream().map(address -> SCHEME.matcher(address.strip().toLowerCase(Locale.ROOT)).replaceFirst(""))
                .filter(address -> !address.isEmpty()).sorted(Comparator.comparingInt(String::length).reversed()).map(ChatFilter::ownAddress).toList();
        this.blockedWords = blockedWords.stream().map(ChatFilter::folded).filter(word -> !word.isEmpty()).toList();
        this.advertisementTerms = advertisementTerms.stream().map(ChatFilter::folded)
                .filter(term -> !term.isEmpty()).map(ChatFilter::term).toList();
    }

    /** The plugin's {@code chat-filter.yml}, written from the bundled lists on the first start. */
    public static ChatFilter load(Path dataDirectory, Collection<String> ownAddresses) {
        return fromYaml(YamlFile.loadWithDefaults(dataDirectory.resolve(FILE), () -> ChatFilter.class.getResourceAsStream("/" + FILE)),
                ownAddresses);
    }

    static ChatFilter fromYaml(Map<String, Object> root, Collection<String> ownAddresses) {
        return new ChatFilter(ownAddresses, strings(root, "blocked-words"), strings(root, "advertisement-terms"));
    }

    public boolean hasBlockedWord(String text, boolean colourCodesRendered) {
        return readings(text, colourCodesRendered).map(ChatFilter::folded).anyMatch(reading -> blockedWords.stream().anyMatch(reading::contains));
    }

    public boolean isAdvertisement(String text, boolean colourCodesRendered) {
        return readings(text, colourCodesRendered).map(reading -> folded(withoutOwnAddresses(reading))).anyMatch(checked -> URL.matcher(checked).find()
                || IP.matcher(checked).find() || advertisementTerms.stream().anyMatch(term -> term.matcher(checked).find()));
    }

    private static Stream<String> readings(String text, boolean colourCodesRendered) {
        String shown = colourCodesRendered ? PlainTextComponentSerializer.plainText().serialize(ChatColourCodes.render(text)) : text;
        return Stream.of(text, shown).distinct();
    }

    /**
     * Full-width and other compatibility letters as their plain forms, accents and invisible characters dropped,
     * Cyrillic and Greek letters that look Latin as those, all lower case, and ß as "ss". An umlaut thus counts as its
     * vowel on both sides, so "hürensohn" hits "hurensohn" and a listed "blödmann" also hits "blodmann"; "ss" keeps
     * "Spaßtag" from reading as "spast". An ellipsis reads as a pause rather than as dots, so "oder…Pro?" names no
     * domain; the one-dot leader and full-width dots still count as dots.
     */
    private static String folded(String text) {
        var plain = UNSEEN.matcher(Normalizer.normalize(ELLIPSES.matcher(text).replaceAll(" "), Normalizer.Form.NFKD)).replaceAll("");
        var latin = new StringBuilder(plain.length());
        plain.codePoints().forEach(codePoint -> {
            int lookAlike = LOOK_ALIKES.indexOf(codePoint);
            latin.appendCodePoint(lookAlike < 0 ? codePoint : LATIN.charAt(lookAlike));
        });
        return latin.toString().toLowerCase(Locale.ROOT).replace("ß", "ss");
    }

    private String withoutOwnAddresses(String text) {
        var rest = text;
        for (Pattern address : ownAddresses) {
            var line = rest;
            rest = address.matcher(line).replaceAll(match -> standsApart(line, match) ? " " : Matcher.quoteReplacement(match.group()));
        }
        return rest;
    }

    private static boolean standsApart(String line, MatchResult match) {
        return !GLUED_BEFORE.matcher(folded(line.substring(0, match.start()))).find()
                && !GLUED_AFTER.matcher(folded(line.substring(match.end()))).find();
    }

    private static List<String> strings(Map<String, Object> root, String key) {
        return root.get(key) instanceof List<?> values ? values.stream().map(String::valueOf).toList() : List.of();
    }

    private static Pattern ownAddress(String address) {
        return Pattern.compile("(?<![\\p{L}\\p{N}_-])" + Pattern.quote(address) + "(?![\\p{L}\\p{N}_-]|\\.[\\p{L}\\p{N}])",
                Pattern.CASE_INSENSITIVE);
    }

    private static Pattern term(String term) {
        String start = Character.isLetter(term.codePointAt(0)) ? "(?<!\\p{L})" : "";
        String end = Character.isLetter(term.codePointBefore(term.length())) ? NO_LETTER_AFTER : "";
        return Pattern.compile(start + Pattern.quote(term) + end);
    }
}
