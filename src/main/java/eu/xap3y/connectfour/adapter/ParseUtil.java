package eu.xap3y.connectfour.adapter;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.minimessage.MiniMessage;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

public final class ParseUtil {

    private static final MiniMessage MINI = MiniMessage.miniMessage();

    // Legacy formatting codes (styling)
    private static final Map<Character, String> FORMAT_TAGS = new HashMap<>();
    static {
        FORMAT_TAGS.put('l', "bold");
        FORMAT_TAGS.put('o', "italic");
        FORMAT_TAGS.put('n', "underlined");
        FORMAT_TAGS.put('m', "strikethrough");
        FORMAT_TAGS.put('k', "obfuscated");
    }

    // Legacy color codes (&0..&f) to MiniMessage names
    private static final Map<Character, String> COLOR_TAGS = new HashMap<>();
    static {
        COLOR_TAGS.put('0', "black");
        COLOR_TAGS.put('1', "dark_blue");
        COLOR_TAGS.put('2', "dark_green");
        COLOR_TAGS.put('3', "dark_aqua");
        COLOR_TAGS.put('4', "dark_red");
        COLOR_TAGS.put('5', "dark_purple");
        COLOR_TAGS.put('6', "gold");
        COLOR_TAGS.put('7', "gray");
        COLOR_TAGS.put('8', "dark_gray");
        COLOR_TAGS.put('9', "blue");
        COLOR_TAGS.put('a', "green");
        COLOR_TAGS.put('b', "aqua");
        COLOR_TAGS.put('c', "red");
        COLOR_TAGS.put('d', "light_purple");
        COLOR_TAGS.put('e', "yellow");
        COLOR_TAGS.put('f', "white");
    }

    private static final Pattern HEX = Pattern.compile("[0-9a-fA-F]{6}");
    // General tag presence check (quick heuristic)
    private static final Pattern ANY_TAG = Pattern.compile("<[^>]+>");

    private ParseUtil() {}

    public static Component parseText(String input) {
        if (input == null || input.isEmpty()) {
            return Component.empty();
        }

        // 1. Normalize section sign to ampersands
        String normalized = input.replace('§', '&');

        // 2. Convert &a, &l, &#FF00AA and &x&F&F&0&0&A&A to MiniMessage tags
        normalized = convertLegacyCodesToTags(normalized);

        // 3. Optional small cleanup: remove duplicate immediately consecutive formatting tags
        normalized = deduplicateAdjacentTags(normalized);

        boolean hasMiniTags = ANY_TAG.matcher(normalized).find();

        Component component;
        if (hasMiniTags) {
            try {
                component = MINI.deserialize(normalized);
            } catch (Exception ex) {
                // Fallback: do pure legacy parse on the original normalized (before conversions could be stored separately if desired)
                component = LegacyComponentSerializer.legacyAmpersand().deserialize(input.replace('§', '&'));
            }
        } else {
            // No tags created: treat as legacy only
            component = LegacyComponentSerializer.legacyAmpersand().deserialize(normalized);
        }

        // 4. Force non-italic unless explicitly set
        component = component.decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
        return component;
    }

    private static boolean isNibbleSequence(String s, int start) {
        // Pattern: & x & h & h & h & h & h & h
        for (int k = 0; k < 6; k++) {
            int ampIndex = start + 2 + (k * 2);
            int hexIndex = ampIndex + 1;
            if (hexIndex >= s.length()) return false;
            if (s.charAt(ampIndex) != '&') return false;
            char c = s.charAt(hexIndex);
            if (!isHex(c)) return false;
        }
        return true;
    }

    private static boolean isHex(char c) {
        return (c >= '0' && c <= '9') ||
                (c >= 'a' && c <= 'f') ||
                (c >= 'A' && c <= 'F');
    }

    // Convert all & codes (legacy) into MiniMessage tags
    private static String convertLegacyCodesToTags(String s) {
        StringBuilder out = new StringBuilder(s.length() + 32);
        Deque<String> openFormats = new ArrayDeque<>();
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) != '&' || i + 1 >= s.length()) {
                out.append(s.charAt(i));
                continue;
            }

            char code = Character.toLowerCase(s.charAt(i + 1));
            String color = COLOR_TAGS.get(code);
            int length = 2;
            if (code == '#' && HEX.matcher(s).region(i + 2, s.length()).lookingAt()) {
                color = s.substring(i + 1, i + 8);
                length = 8;
            } else if (code == 'x' && isNibbleSequence(s, i)) {
                color = "#" + s.substring(i + 2, i + 14).replace("&", "");
                length = 14;
            }

            if (color != null) {
                // A legacy color ends legacy formats, a MiniMessage color does not
                while (!openFormats.isEmpty()) out.append("</").append(openFormats.pop()).append('>');
                out.append('<').append(color).append('>');
            } else if (code == 'r') {
                openFormats.clear();
                out.append("<reset>");
            } else if (FORMAT_TAGS.containsKey(code)) {
                openFormats.push(FORMAT_TAGS.get(code));
                out.append('<').append(FORMAT_TAGS.get(code)).append('>');
            } else {
                out.append('&');
                length = 1;
            }
            i += length - 1;
        }
        return out.toString();
    }

    private static final LegacyComponentSerializer SECTION_HEX = LegacyComponentSerializer.builder()
            .character('§').hexColors().useUnusualXRepeatedCharacterHexFormat().build();

    /** Converts any supported format to § codes, hex colors to §x§F§F§0§0§A§A. */
    public static String toLegacy(String input) {
        return SECTION_HEX.serialize(parseText(input));
    }

    // Remove immediate duplicates like <bold><bold>
    private static String deduplicateAdjacentTags(String s) {
        // Simple linear scan
        StringBuilder sb = new StringBuilder(s.length());
        int i = 0;
        String lastTag = null;
        while (i < s.length()) {
            if (s.charAt(i) == '<') {
                int close = s.indexOf('>', i);
                if (close == -1) {
                    // malformed, append rest
                    sb.append(s.substring(i));
                    break;
                }
                String tagContent = s.substring(i + 1, close);
                String fullTag = s.substring(i, close + 1);
                if (fullTag.equals(lastTag)) {
                    // skip duplicate
                } else {
                    sb.append(fullTag);
                    lastTag = fullTag;
                }
                i = close + 1;
            } else {
                sb.append(s.charAt(i));
                lastTag = null; // reset duplicate tracking across text boundaries
                i++;
            }
        }
        return sb.toString();
    }
}
