package eu.xap3y.connectfour.manager;

import eu.xap3y.connectfour.ConnectFour;
import eu.xap3y.connectfour.api.dto.TexterObjDto;
import eu.xap3y.connectfour.api.model.ConfigModel;
import eu.xap3y.connectfour.api.model.PlayerStatModel;
import eu.xap3y.connectfour.service.Texter;
import eu.xap3y.connectfour.util.Utils;
import eu.xap3y.connectfour.util.YamlUpdater;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

public class ConfigLoader {

    public final Map<String, PlayerStatModel> data = new ConcurrentHashMap<>();

    private File dataFile;
    private YamlConfiguration dataConfig;

    public synchronized void reload() {
        // Betting stays off on a server that comes from a version without it
        YamlUpdater.update(new File(ConnectFour.getInstance().getDataFolder(), "config.yml"),
                Utils.readResource("config.yml").replace("vault: true", "vault: false"), key -> false);
        ConnectFour.getInstance().reloadConfig();
        FileConfiguration cfg = ConnectFour.getInstance().getConfig();

        LangManager.prefix = cfg.getString("prefix", "&8[&6ConnectFour&8] &7");
        ConnectFour.language = cfg.getString("lang", "en");

        ConnectFour.setTexter(new Texter(new TexterObjDto(
                cfg.getString("prefix", "&8[&6ConnectFour&8] &7"),
                false,
                null
        )));

        ConnectFour.setConfigModel(new ConfigModel(
                cfg.getInt("inviteTimeout", 60),
                cfg.getBoolean("tokenFallAnimation", true),
                cfg.getLong("tokenFallSpeed", 120L),
                cfg.getBoolean("inviterStarts", false),
                cfg.getBoolean("winRewards.enabled", false),
                cfg.getStringList("winRewards.commands"),
                cfg.getBoolean("hooks.placeholderAPI", true),
                cfg.getBoolean("hooks.miniPlaceholders", false),
                cfg.getBoolean("hooks.vault", false),
                cfg.getBoolean("metrics", true),
                cfg.getBoolean("updateCheck", true),
                cfg.getBoolean("doubleEscape", true),
                cfg.getInt("moveTimeout", 0),
                cfg.getBoolean("rematch.enabled", true),
                cfg.getInt("rematch.timeout", 15),
                cfg.getBoolean("inviteBlocking.enabled", true),
                cfg.getInt("inviteBlocking.cooldown", 30),
                cfg.getBoolean("computer.enabled", true),
                cfg.getBoolean("queue.enabled", true)
        ));
        LangManager.reload();

        dataFile = new File(ConnectFour.getInstance().getDataFolder(), "data.yml");
        if (!dataFile.exists()) {
            File oldData = new File(ConnectFour.getInstance().getDataFolder(), "storage.json");
            if (oldData.exists()) {
                ConnectFour.getTexter().console(LangManager.getStringPrefixed("console.migration_start"));
                boolean migrated = eu.xap3y.connectfour.util.StorageMigrator.migrate(ConnectFour.getInstance(), true, false);
                if (migrated) {
                    ConnectFour.getTexter().console(LangManager.getStringPrefixed("console.migration_done"));
                } else {
                    ConnectFour.getTexter().console(LangManager.getStringPrefixed("console.migration_failed"));
                }
            } else {
                ConnectFour.getInstance().saveResource("data.yml", false);
            }
        }

        dataConfig = YamlConfiguration.loadConfiguration(dataFile);
    }

    public void loadData() {
        if (!ConnectFour.getInstance().getDataFolder().exists()) return;

        if (dataConfig.getConfigurationSection("players") == null) {
            return;
        }
        for (String key : dataConfig.getConfigurationSection("players").getKeys(false)) {
            String path = "players." + key + ".";
            PlayerStatModel psm = new PlayerStatModel(
                    key,
                    dataConfig.getString(path + "name", "Unknown"),
                    dataConfig.getInt(path + "gamesPlayed", 0),
                    dataConfig.getInt(path + "wins", 0),
                    dataConfig.getInt(path + "losses", 0),
                    dataConfig.getInt(path + "draws", 0),
                    dataConfig.getInt(path + "bets.totalbet", 0),
                    dataConfig.getInt(path + "bets.won", 0),
                    dataConfig.getInt(path + "bets.lost", 0)
            );
            data.put(key, psm);
        }
    }

    /*public void saveData() {
        File dataFile = new File(ConnectFour.getInstance().getDataFolder(), "storage.json");

        try (FileWriter writer = new FileWriter(dataFile, false)) {
            StorageModel storage = new StorageModel(new ArrayList<>(data.values()));
            prettyGson.toJson(storage, writer);
        } catch (Exception ignored) {
        }
    }*/

    public synchronized void savePlayerData(Player p0) {
        PlayerStatModel psm = data.get(p0.getUniqueId().toString());
        if (psm == null) {
            saveDefaultPlayerData(p0);
        }
        String path = "players." + p0.getUniqueId() + ".";
        dataConfig.set(path + "name", p0.getName());
        dataConfig.set(path + "gamesPlayed", psm.getGamesPlayed());
        dataConfig.set(path + "wins", psm.getWins());
        dataConfig.set(path + "losses", psm.getLosses());
        dataConfig.set(path + "draws", psm.getDraws());
        dataConfig.set(path + "bets.totalbet", psm.getTotalBet());
        dataConfig.set(path + "bets.won", psm.getTotalWon());
        dataConfig.set(path + "bets.lost", psm.getTotalLost());
        try {
            dataConfig.save(dataFile);
        } catch (IOException e) {
            ConnectFour.getTexter().console(LangManager.getStringPrefixed("console.save_failed", Utils.mapOf("player", p0.getName())));
        }
    }

    public synchronized void saveDefaultPlayerData(Player p0) {
        String key = p0.getUniqueId().toString();
        if (!data.containsKey(key)) {
            data.put(key, new PlayerStatModel(
                    p0.getUniqueId().toString(),
                    p0.getName(),
                    0,
                    0,
                    0,
                    0,
                    0,
                    0,
                    0
            ));
            savePlayerData(p0);
        }
    }

    public synchronized void checkPlayer(Player player) {
        String key = player.getUniqueId().toString();
        if (!data.containsKey(key)) {
            data.put(key, new PlayerStatModel(
                    player.getUniqueId().toString(),
                    player.getName(),
                    0,
                    0,
                    0,
                    0,
                    0,
                    0,
                    0
            ));
        }
    }

    public PlayerStatModel getPlayerStats(OfflinePlayer player) {
        return data.get(player.getUniqueId().toString());
    }

    public List<PlayerStatModel> getLeaderboard() {
        int limit = LangManager.getInt("leaderboard.entries", 10);
        return data.values()
                .stream()
                .sorted(Comparator.comparingInt(PlayerStatModel::getWins).reversed())
                .limit(limit)
                .collect(Collectors.toList());
    }

    public synchronized boolean isInvitesOff(UUID player) {
        return dataConfig.getBoolean("invites." + player + ".off", false);
    }

    public synchronized void setInvitesOff(UUID player, boolean off) {
        dataConfig.set("invites." + player + ".off", off ? true : null);
        saveInviteSettings();
    }

    public synchronized boolean isBlocked(UUID player, UUID blocked) {
        return dataConfig.getStringList("invites." + player + ".blocked").contains(blocked.toString());
    }

    /** Returns false if nothing changed. */
    public synchronized boolean setBlocked(UUID player, UUID blocked, boolean block) {
        String path = "invites." + player + ".blocked";
        List<String> list = dataConfig.getStringList(path);
        if (list.contains(blocked.toString()) == block) return false;
        if (block) list.add(blocked.toString());
        else list.remove(blocked.toString());
        dataConfig.set(path, list.isEmpty() ? null : list);
        saveInviteSettings();
        return true;
    }

    private void saveInviteSettings() {
        try {
            dataConfig.save(dataFile);
        } catch (IOException e) {
            ConnectFour.getTexter().console(LangManager.getStringPrefixed("console.save_failed", Utils.mapOf("player", "invites")));
        }
    }
}
