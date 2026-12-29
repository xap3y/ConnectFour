package eu.xap3y.connectfour.util;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class UpgradeTest {

    private static final String DEFAULTS = "# Prefix\nprefix: \"a\"\n\ngui:\n    title: \"t\"\n\n    # Pot\n    pot:\n        name: \"n\"\n        lore:\n            - \" \"\n            - \"x\"\n    header: \"h\"\n\n# Queue\nqueue:\n    # On or off\n    enabled: true\n";

    private static String update(String text) throws Exception {
        return YamlUpdater.addMissing(text, DEFAULTS, key -> key.endsWith(".header"));
    }

    @Test
    void addsMissingKeysAndKeepsTheRest() throws Exception {
        String result = update("# mine\r\nprefix: \"ž\" # own\r\ngui:\r\n  # c\r\n  title: \"T\"\r\nown: 1");
        assertTrue(result.startsWith("# mine\r\nprefix: \"ž\" # own\r\ngui:\r\n"), result);
        assertTrue(result.contains("  # Pot\r\n  pot:\r\n      name: \"n\"\r\n"), result);
        assertTrue(result.contains("# Queue\r\nqueue:\r\n    # On or off\r\n    enabled: true"), result);

        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString(result);
        assertEquals("T", yaml.getString("gui.title"));
        assertEquals("x", yaml.getStringList("gui.pot.lore").get(1));
        assertEquals(1, yaml.getInt("own"));
        assertFalse(yaml.contains("gui.header")); // removed on purpose
        assertEquals(result, update(result));
    }

    @Test
    void handlesUnusualFormatting() throws Exception {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString(update("prefix: b\ngui: {title: T}\nqueue: false\n"));
        assertEquals("T", yaml.getString("gui.title"));
        assertEquals("n", yaml.getString("gui.pot.name"));
        assertFalse(yaml.getBoolean("queue"));
    }

    @Test
    void everyBundledTextIsInBothLanguages() throws Exception {
        YamlConfiguration en = new YamlConfiguration();
        YamlConfiguration cz = new YamlConfiguration();
        en.loadFromString(Utils.readResource("messages_en.yml"));
        cz.loadFromString(Utils.readResource("messages_cz.yml"));
        assertEquals(en.getKeys(true), cz.getKeys(true).stream().filter(en::contains).collect(java.util.stream.Collectors.toSet()));
        assertEquals(cz.getKeys(true).size(), en.getKeys(true).size());
    }

    @Test
    void comparesVersionsByPart() {
        assertTrue(RequestHttp.isOlder("1.5.10", "1.6.0"));
        assertTrue(RequestHttp.isOlder("1.5.9", "1.5.10"));
        assertTrue(RequestHttp.isOlder("1.5", "1.5.1"));
        assertFalse(RequestHttp.isOlder("1.6", "1.5.10"));
        assertFalse(RequestHttp.isOlder("1.5.6", "1.5.6"));
    }
}
