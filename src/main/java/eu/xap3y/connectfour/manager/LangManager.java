package eu.xap3y.connectfour.manager;

import eu.xap3y.connectfour.ConnectFour;
import eu.xap3y.connectfour.util.Utils;
import eu.xap3y.connectfour.util.YamlUpdater;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.logging.Level;

public class LangManager {

    private static YamlConfiguration lang;
    private static final List<String> bundled = Arrays.asList("en", "cz");

    public static String prefix = "";

    public static void reload() {
        for (String code : bundled) checkFile(code);

        File file = file(ConnectFour.language);
        if (!file.exists()) {
            lang = Utils.loadYaml(file("en"));
            ConnectFour.getTexter().console(getStringPrefixed("console.language_missing", Utils.mapOf("lang", ConnectFour.language)));
            return;
        }
        // Own translations get new texts in English
        if (!bundled.contains(ConnectFour.language)) addNewTexts(file, "en");
        lang = Utils.loadYaml(file);
    }

    private static void checkFile(String code) {
        File file = file(code);
        try {
            if (!file.exists()) {
                file.getParentFile().mkdirs();
                Files.write(file.toPath(), Utils.readResource("messages_" + code + ".yml").getBytes(StandardCharsets.UTF_8));
            }
        } catch (IOException e) {
            ConnectFour.getInstance().getLogger().log(Level.SEVERE, "Cannot create " + file, e);
            return;
        }
        addNewTexts(file, code);
    }

    private static void addNewTexts(File file, String bundledCode) {
        // The files tell the owner to remove a header or footer that is not wanted
        YamlUpdater.update(file, Utils.readResource("messages_" + bundledCode + ".yml"),
                key -> key.endsWith(".header") || key.endsWith(".footer"));
    }

    private static File file(String code) {
        return new File(ConnectFour.getInstance().getDataFolder(), "lang/messages_" + code + ".yml");
    }

    /** Translates argument names: /c4 bet &lt;player&gt; &lt;amount&gt; */
    public static String usage(String command) {
        for (String argument : Arrays.asList("player", "amount", "difficulty")) {
            String name = getString("arguments." + argument);
            if (name == null) continue;
            command = command.replace("<" + argument + ">", "<" + name + ">").replace("[" + argument + "]", "[" + name + "]");
        }
        return command;
    }

    public static boolean getBool(String path) {
        return lang != null && lang.getBoolean(path, false);
    }

    public static String getStringPrefixed(String path) {
        String v = (lang != null) ? lang.getString(path) : null;
        if (v == null) return "&cMessage &e" + path + " &cis not set in messages_en.yml";
        return v.replace("{prefix}", prefix);
    }

    public static String getStringPrefixed(String path, Map<String, String> map) {
        String v = (lang != null) ? lang.getString(path) : null;
        if (v == null) return "&cMessage &e" + path + " &cis not set in messages_en.yml";
        v = v.replace("{prefix}", prefix);
        if (map != null) {
            for (Map.Entry<String, String> e : map.entrySet()) {
                v = v.replace("{" + e.getKey() + "}", e.getValue());
            }
        }
        return v;
    }

    public static String getString(String path) {
        return lang != null ? lang.getString(path) : null;
    }

    public static int getInt(String path, int def) {
        return lang != null ? lang.getInt(path, def) : def;
    }

    public static List<String> getListPrefixed(String path) {
        return getListPrefixed(path, null);
    }

    public static List<String> getListPrefixed(String path, Map<String, String> map) {
        List<String> value = (lang != null) ? lang.getStringList(path) : Collections.emptyList();
        if (value.isEmpty()) return Collections.singletonList("&cList &e" + path + " &cis not set in messages_en.yml");

        List<String> mapped = new ArrayList<>(value.size());
        for (String line : value) {
            mapped.add(line.replace("{prefix}", prefix));
        }

        if (map != null && !map.isEmpty()) {
            List<String> replaced = new ArrayList<>(mapped.size());
            for (String s : mapped) {
                String t = s;
                for (Map.Entry<String, String> e : map.entrySet()) {
                    t = t.replace("{" + e.getKey() + "}", e.getValue());
                }
                replaced.add(t);
            }
            return replaced;
        }
        return mapped;
    }
}