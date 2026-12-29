package eu.xap3y.connectfour.util;

import org.bukkit.Bukkit;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;
import java.util.logging.Level;
import java.util.regex.Pattern;

/** Adds keys of a newer plugin version to the files of an existing server. */
public final class YamlUpdater {

    private YamlUpdater() {}

    /**
     * @param defaults content of the bundled file
     * @param optional keys the server owner may have removed on purpose, never added back
     */
    public static void update(File file, String defaults, Predicate<String> optional) {
        try {
            String text = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
            String updated = addMissing(text, defaults, optional);
            if (!updated.equals(text)) Files.write(file.toPath(), updated.getBytes(StandardCharsets.UTF_8));
        } catch (IOException | InvalidConfigurationException e) {
            // A file with a syntax error is left alone, the owner has to fix it
            Bukkit.getLogger().log(Level.SEVERE, "[ConnectFour] Cannot add new keys to " + file, e);
        }
    }

    /** Works on the text, because Bukkit before 1.18 drops all comments when it saves a file. */
    static String addMissing(String text, String defaultText, Predicate<String> optional) throws InvalidConfigurationException {
        YamlConfiguration current = parse(text);
        YamlConfiguration defaults = parse(defaultText);

        List<String> missing = new ArrayList<>();
        for (String key : defaults.getKeys(true)) {
            int dot = key.lastIndexOf('.');
            boolean parentIsSection = dot < 0 || current.isConfigurationSection(key.substring(0, dot));
            if (!current.contains(key) && parentIsSection && !optional.test(key)) missing.add(key);
        }
        if (missing.isEmpty()) return text;

        List<String> lines = new ArrayList<>(Arrays.asList(text.split("\r?\n", -1)));
        List<String> defaultLines = Arrays.asList(defaultText.split("\r?\n", -1));
        // Nested keys go right below their parent, so the last one first keeps the order
        for (int i = missing.size() - 1; i >= 0; i--) {
            if (missing.get(i).contains(".")) insert(lines, missing.get(i), block(defaultLines, missing.get(i)));
        }
        for (String key : missing) {
            if (!key.contains(".")) insert(lines, key, block(defaultLines, key));
        }
        String result = String.join(text.contains("\r\n") ? "\r\n" : "\n", lines);
        if (isComplete(result, current, defaults, missing)) return result;

        // Unusual formatting, for example {a: 1}: let Bukkit write the file
        for (String key : missing) {
            if (!defaults.isConfigurationSection(key)) current.set(key, defaults.get(key));
            else for (String child : defaults.getConfigurationSection(key).getKeys(true)) {
                String path = key + "." + child;
                if (!defaults.isConfigurationSection(path)) current.set(path, defaults.get(path));
            }
        }
        return current.saveToString();
    }

    private static boolean isComplete(String text, YamlConfiguration before, YamlConfiguration defaults, List<String> added) {
        try {
            YamlConfiguration after = parse(text);
            for (String key : before.getKeys(true)) {
                if (!before.isConfigurationSection(key) && !before.get(key).equals(after.get(key))) return false;
            }
            for (String key : added) {
                if (defaults.isConfigurationSection(key) ? !after.isConfigurationSection(key) : !defaults.get(key).equals(after.get(key))) return false;
            }
            return true;
        } catch (InvalidConfigurationException e) {
            return false;
        }
    }

    /** Lines of the key with its children and the comment above it, without the indent of the key. */
    private static List<String> block(List<String> lines, String key) {
        int start = find(lines, key);
        int indent = indent(lines.get(start));
        int end = start + 1;
        for (int i = end; i < lines.size(); i++) {
            if (lines.get(i).trim().isEmpty()) continue;
            if (indent(lines.get(i)) <= indent) break;
            end = i + 1;
        }
        while (start > 0 && lines.get(start - 1).trim().startsWith("#") && indent(lines.get(start - 1)) == indent) start--;

        List<String> block = new ArrayList<>();
        for (String line : lines.subList(start, end)) block.add(line.trim().isEmpty() ? "" : line.substring(indent));
        return block;
    }

    private static void insert(List<String> lines, String key, List<String> block) {
        int dot = key.lastIndexOf('.');
        if (dot < 0) {
            while (!lines.isEmpty() && lines.get(lines.size() - 1).trim().isEmpty()) lines.remove(lines.size() - 1);
            if (block.size() > 1) lines.add("");
            lines.addAll(block);
            lines.add("");
            return;
        }
        int parent = find(lines, key.substring(0, dot));
        if (parent < 0) return;
        int child = nextContent(lines, parent + 1);
        if (child >= lines.size()) return;
        String indent = lines.get(child).substring(0, indent(lines.get(child)));
        for (int i = 0; i < block.size(); i++) {
            lines.add(parent + 1 + i, block.get(i).isEmpty() ? "" : indent + block.get(i));
        }
    }

    /** Index of the line with the key, or -1. */
    private static int find(List<String> lines, String key) {
        int line = -1;
        int parentIndent = -1;
        for (String part : key.split("\\.")) {
            Pattern pattern = Pattern.compile("\\s*['\"]?" + Pattern.quote(part) + "['\"]?\\s*:(\\s.*)?");
            int i = nextContent(lines, line + 1);
            if (i >= lines.size()) return -1;
            int indent = indent(lines.get(i));
            if (indent <= parentIndent) return -1;
            while (i < lines.size() && !(indent(lines.get(i)) == indent && pattern.matcher(lines.get(i)).matches())) {
                i = nextContent(lines, i + 1);
                if (i < lines.size() && indent(lines.get(i)) < indent) return -1;
            }
            if (i >= lines.size()) return -1;
            line = i;
            parentIndent = indent;
        }
        return line;
    }

    /** Index of the first line from the given one that is not empty and not a comment. */
    private static int nextContent(List<String> lines, int from) {
        int i = from;
        while (i < lines.size() && (lines.get(i).trim().isEmpty() || lines.get(i).trim().startsWith("#"))) i++;
        return i;
    }

    private static int indent(String line) {
        int i = 0;
        while (i < line.length() && line.charAt(i) == ' ') i++;
        return i;
    }

    private static YamlConfiguration parse(String text) throws InvalidConfigurationException {
        YamlConfiguration config = new YamlConfiguration();
        config.loadFromString(text);
        return config;
    }
}
