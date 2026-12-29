package eu.xap3y.connectfour;

import eu.xap3y.connectfour.api.model.ConfigModel;
import eu.xap3y.connectfour.command.RootCommand;
import eu.xap3y.connectfour.listener.PlayerQuitListener;
import eu.xap3y.connectfour.manager.*;
import eu.xap3y.connectfour.service.Texter;
import eu.xap3y.connectfour.util.RequestHttp;
import eu.xap3y.connectfour.util.Tasks;
import eu.xap3y.connectfour.util.Utils;
import eu.xap3y.connectfour.util.hooks.ConnectPlaceholderApi;
import eu.xap3y.xagui.XaGui;
import lombok.Getter;
import lombok.Setter;
import net.milkbowl.vault.economy.Economy;
import org.bstats.bukkit.Metrics;
import org.bstats.charts.SimplePie;
import org.bstats.charts.SingleLineChart;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.logging.Level;

public final class ConnectFour extends JavaPlugin {

    @Getter
    private static ConnectFour instance;

    @Getter
    @Setter
    private static Texter texter;

    public static boolean useOld = false;
    public static boolean useTextComponents = true;
    public static boolean isPaper = false;
    public static final String VERSION_UPSTREAM_URL = "https://raw.githubusercontent.com/xap3y/ConnectFour/main/VER";
    public static int totalGames = 0;
    public static int totalDraws = 0;
    public static String VERSION; // from plugin.yml, which Gradle fills from gradle.properties
    public static String language = "en";

    @Getter
    @Setter
    private static XaGui xagui;

    @Setter
    @Getter
    private static GameManager gameManager;

    @Getter
    @Setter
    private static InviteManager inviteManager;

    @Setter
    @Getter
    private static ConfigModel configModel;

    @Getter
    private static ConfigLoader configLoader;

    @Getter
    private static boolean isFolia = false;

    @Getter
    private final Set<Player> openedGuis = Collections.synchronizedSet(new HashSet<>());

    @Getter
    private volatile Economy economy = null;

    @Override
    public void onEnable() {
        instance = this;
        VERSION = getDescription().getVersion();
        try {
            Class.forName("io.papermc.paper.threadedregions.RegionizedServer");
            isFolia = true;
        } catch (ClassNotFoundException ignored) {}
        xagui = new XaGui(this);
        gameManager = new GameManager();
        inviteManager = new InviteManager();
        configLoader = new ConfigLoader();

        //  Creating parser & Parsing command classes below  \\
        CommandManager cmdManager = new CommandManager();
        cmdManager.parse(new RootCommand());

        ConfigManager.reloadConfig();

        configLoader.reload();
        configLoader.loadData();

        nms();

        if (configModel != null && configModel.isMetrics()) {
            Metrics metrics = new Metrics(this, 22557);
            metrics.addCustomChart(new SingleLineChart("total_games", () -> totalGames));
            metrics.addCustomChart(new SingleLineChart("total_draws", () -> totalDraws));
            metrics.addCustomChart(new SimplePie("used_language", () -> getConfig().getString("lang", "en")));
        }

        if (configModel.isUpdates()) {
            RequestHttp.isNewest().whenComplete((result, ex) -> {
                if ((ex != null || result.latestVersion() == null) && !result.isUpToDate()) {
                    console("update_failed");
                    return;
                } else if (result.isUpToDate()){
                    console("update_latest", "version", VERSION);
                    return;
                }
                if (!result.isUpToDate()) {
                    console("update_available", "version", VERSION, "latest", result.latestVersion());
                    console("update_download");
                }
            });
        }

        //  Registering PlaceholderAPI  \\
        if (configModel.isHookPapi()) {
            registerPapi();
        }

        if (configModel.isHookMiniPlaceholders()) {
            registerMini();
        }

        // Delayed, economy plugins can register after this plugin
        Tasks.asyncLater(() -> Tasks.asyncTimer(() -> {
            if (economy == null) setupEconomy();
        }, 5 * 60 * 1000L), 3000L);

        Bukkit.getPluginManager().registerEvents(new PlayerQuitListener(), this);
    }

    @Override
    public void onDisable() {
        synchronized (openedGuis) {
            for (Player p : openedGuis) {
                try { p.closeInventory(); } catch (Throwable ignored) {}
            }
            openedGuis.clear();
        }
    }

    @Override
    public void reloadConfig() {
        super.reloadConfig();
        File file = new File(getDataFolder(), "config.yml");
        if (file.exists()) Utils.loadYaml(getConfig(), file);
    }

    @Override
    public void saveConfig() {
        try {
            Utils.saveYaml(getConfig(), new File(getDataFolder(), "config.yml"));
        } catch (IOException e) {
            getLogger().log(Level.SEVERE, "Could not save config.yml", e);
        }
    }

    private static void console(String key, String... placeholders) {
        texter.console(LangManager.getStringPrefixed("console." + key, Utils.mapOf(placeholders)));
    }

    private void setupEconomy() {
        if (getServer().getPluginManager().getPlugin("Vault") == null) {
            console("vault_missing");
            return;
        }
        RegisteredServiceProvider<Economy> rsp = getServer().getServicesManager().getRegistration(Economy.class);
        if (rsp == null) {
            console("economy_missing");
            return;
        }
        economy = rsp.getProvider();
    }

    private void registerPapi() {
        if (Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null) {
            new ConnectPlaceholderApi().register();
        }
    }

    private void registerMini() {
        if (Bukkit.getPluginManager().getPlugin("MiniPlaceholders") != null) {
            //new ConnectMiniPlaceholders().register();
        }
    }

    private void nms() {
        String nmsver = Bukkit.getServer().getClass().getPackage().getName();
        nmsver = nmsver.substring(nmsver.lastIndexOf(".") + 1);

        if (nmsver.startsWith("v1_8_") || nmsver.startsWith("v1_7_") || nmsver.startsWith("v1_9_") || nmsver.startsWith("v1_10_") || nmsver.startsWith("v1_11_")) {
            useOld = true;
        }

        isPaper = hasNativeAdventure();

        try {
            Class.forName("net.md_5.bungee.api.chat.TextComponent");
        } catch (ClassNotFoundException ex) {
            useTextComponents = false;
        }
    }

    /** True if the server itself has Adventure with MiniMessage and click callbacks (Paper 1.19.4+ and forks). */
    private static boolean hasNativeAdventure() {
        ClassLoader server = Bukkit.class.getClassLoader();
        try {
            Class.forName("net.kyori.adventure.text.minimessage.MiniMessage", false, server);
            Class.forName("net.kyori.adventure.text.event.ClickCallback", false, server);
            return Class.forName("net.kyori.adventure.audience.Audience", false, server).isAssignableFrom(CommandSender.class);
        } catch (ClassNotFoundException ex) {
            return false;
        }
    }
}
