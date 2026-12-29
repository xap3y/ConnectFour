package eu.xap3y.connectfour.manager;

import com.cryptomorin.xseries.XMaterial;
import com.cryptomorin.xseries.XSound;
import com.destroystokyo.paper.profile.PlayerProfile;
import eu.xap3y.connectfour.ConnectFour;
import eu.xap3y.connectfour.api.model.PlayerStatModel;
import eu.xap3y.connectfour.api.model.StaticItems;
import eu.xap3y.connectfour.manager.ComputerPlayer.Difficulty;
import eu.xap3y.connectfour.service.Texter;
import eu.xap3y.connectfour.util.PlayerExtensions;
import eu.xap3y.connectfour.util.Tasks;
import eu.xap3y.xagui.GuiMenu;
import eu.xap3y.xagui.models.GuiButton;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

import static eu.xap3y.connectfour.util.Utils.mapOf;

public class GameManager {

    private static final int[] BORDER_SWITCH_SLOTS = {16, 25, 34, 43};
    private static final int PLAYER_SKULL_SLOT = 17;
    private static final int OPPONENT_SKULL_SLOT = 44;
    private static final int PLAYER_PANE_SLOT = 8;
    private static final int OPPONENT_PANE_SLOT = 53;
    private static final int REMATCH_SLOT = 7;
    private static final int RED = 0;

    private final ConnectFour plugin;
    private final Map<UUID, Game> games = new ConcurrentHashMap<>();

    public GameManager() {
        this(ConnectFour.getInstance());
    }

    public GameManager(ConnectFour plugin) {
        this.plugin = plugin;
    }

    public boolean isPlaying(Player player) {
        return games.containsKey(player.getUniqueId());
    }

    // Cancel game due to player quit
    public void cancelGame(Player quitPlayer, boolean refundBoth) {
        Game game = games.get(quitPlayer.getUniqueId());
        if (game != null) game.quit(quitPlayer, refundBoth);
    }

    public void startGame(Player player, Player opponent, Integer bet) {
        ConnectFour.getConfigLoader().checkPlayer(player);
        ConnectFour.getConfigLoader().checkPlayer(opponent);

        Game game = new Game(player, opponent, bet == null ? 0 : bet, null);
        games.put(player.getUniqueId(), game);
        games.put(opponent.getUniqueId(), game);
        game.start();
    }

    /** Game against the computer: no bet, no rewards, not counted in stats. */
    public void startComputerGame(Player player, Difficulty difficulty) {
        Game game = new Game(player, null, 0, difficulty);
        games.put(player.getUniqueId(), game);
        game.start();
    }

    /**
     * One running game. Its methods are called from both players' threads and from async tasks (on Folia the
     * players can be on different region threads), so state is guarded by the monitor of this object.
     * Each player has an own menu, which is only touched on the thread of that player.
     */
    private final class Game {

        private final Player player;
        private final Player opponent; // null = the computer
        private final Difficulty difficulty; // null if the opponent is a player
        private final int bet; // 0 = no bet
        private final int playerColor = ThreadLocalRandom.current().nextInt(0, 2); // 0 - red, 1 - yellow
        private final GuiMenu playerGui;
        private final GuiMenu opponentGui;
        private final int[][] grid = new int[6][7];
        private final Set<UUID> exitingPlayers = new HashSet<>();
        private final Set<Player> rematchReady = new HashSet<>();
        private final int skullLoreSize = LangManager.getListPrefixed("gui.skull.lore").size();

        private int onMove;
        private int totalMoves = 0;
        private boolean falling = false;
        private boolean ended = false; // win or draw reached, menus still open
        private boolean closed = false;
        private Tasks.Task moveTimer;
        private Tasks.Task fallingTask;

        Game(Player player, Player opponent, int bet, Difficulty difficulty) {
            this.player = player;
            this.opponent = opponent;
            this.difficulty = difficulty;
            this.bet = bet;
            this.onMove = ConnectFour.getConfigModel().isInviterStart() ? playerColor : ThreadLocalRandom.current().nextInt(0, 2);
            this.playerGui = createGui();
            this.opponentGui = opponent == null ? null : createGui();
        }

        private GuiMenu createGui() {
            String additionTitle = bet > 0 ? LangManager.getStringPrefixed("gui.pot.title", betPlaceholders()) : "";
            GuiMenu gui = ConnectFour.getXagui().createMenu(Texter.colored(lang("gui.title", "&6&lConnectFour") + additionTitle), 6);
            gui.setOnClick(event -> click((Player) event.getWhoClicked(), event.getRawSlot()));
            gui.setOnClose(event -> menuClosed((Player) event.getPlayer()));
            return gui;
        }

        synchronized void start() {
            draw(this::drawStatic);
            drawTurn();

            for (Player p : players()) {
                plugin.getOpenedGuis().add(p);
                open(p);
            }
            sound(XSound.BLOCK_CHEST_OPEN);
            ConnectFour.totalGames++;
            nextMove();
        }

        private void nextMove() {
            startMoveTimer(playerOf(onMove));
            if (playerOf(onMove) == null) Tasks.asyncLater(this::computerMove, 600L);
        }

        private void computerMove() {
            int[][] board = new int[6][];
            synchronized (this) {
                for (int row = 0; row < 6; row++) board[row] = grid[row].clone();
            }
            // Outside of the lock: the search takes a while and clicks wait for the lock on the main thread
            int column = ComputerPlayer.chooseColumn(board, 2 - playerColor, difficulty);
            synchronized (this) {
                if (!closed && !ended) play(1 - playerColor, column);
            }
        }

        private void drawStatic(GuiMenu gui) {
            // Static border (frame)
            gui.fillSlots(gui.getCurrentPageIndex(), new GuiButton(StaticItems.borderPane.clone()).setName(" "), 26, 35, 7, 52);

            drawSkull(gui, player, PLAYER_SKULL_SLOT);
            drawSkull(gui, opponent, OPPONENT_SKULL_SLOT);

            // Show pot amount with a gold bar if there is a bet
            if (bet > 0) {
                String pot = String.valueOf(bet * 2);
                gui.setSlot(52, new GuiButton(XMaterial.GOLD_INGOT.parseItem())
                        .setName(Texter.colored(LangManager.getStringPrefixed("gui.pot.name", mapOf("pot", pot))))
                        .setLoreList(colored(LangManager.getListPrefixed("gui.pot.lore", mapOf("pot", pot, "bet", String.valueOf(bet))))));
            }
        }

        private void drawSkull(GuiMenu gui, Player owner, int slot) {
            String color = colorOf(owner) == RED ? lang("gui.red", "&cRed") : lang("gui.yellow", "&eYellow");
            gui.setSlot(slot, new GuiButton(createSkull(owner))
                    .setName(Texter.colored(LangManager.getStringPrefixed("gui.skull.name", mapOf("player", nameOf(owner)))))
                    .setLoreList(colored(LangManager.getListPrefixed("gui.skull.lore", mapOf("color", color)))));
        }

        /** Shows who is on move. */
        private void drawTurn() {
            boolean red = onMove == RED;
            Player next = playerOf(onMove);
            int paneSlot = paneSlotOf(next);
            draw(gui -> {
                ItemStack glow = (red ? StaticItems.redPaneGlow : StaticItems.yellowPaneGlow).getItem();
                GuiButton border = new GuiButton(glow.clone())
                        .setName(Texter.colored(red ? lang("gui.red", "&cRed") : lang("gui.yellow", "&eYellow")))
                        .setLoreList(colored(LangManager.getListPrefixed("gui.border_item_lore", mapOf("player", nameOf(next)))));
                gui.fillSlots(gui.getCurrentPageIndex(), border, BORDER_SWITCH_SLOTS);

                gui.setSlot(paneSlot, new GuiButton(glow.clone())
                        .setName(Texter.colored(red ? lang("gui.red", "&cRed") : lang("gui.yellow", "&eYellow"))));
                gui.setSlot(paneSlot == PLAYER_PANE_SLOT ? OPPONENT_PANE_SLOT : PLAYER_PANE_SLOT,
                        (red ? StaticItems.yellowPane : StaticItems.redPane).clone());
            });
        }

        private synchronized void click(Player clicker, int slot) {
            if (closed) return;
            if (ended && slot == REMATCH_SLOT) {
                rematch(clicker);
                return;
            }
            if (ended || falling) return;

            int column = slot % 9;
            // Slots from 54 are the player's own inventory
            if (slot < 0 || slot >= 54 || column > 6) return;

            int color = colorOf(clicker);
            if (onMove == color) play(color, column);
        }

        private void play(int color, int column) {
            int row = dropToken(grid, column, color + 1);
            if (row < 0) return;

            totalMoves++;
            falling = true;
            sound(XSound.BLOCK_NOTE_BLOCK_HARP);
            stopMoveTimer();

            if (!ConnectFour.getConfigModel().isTokenFallAnimation()) {
                drawToken(color, row, column);
                Tasks.asyncLater(() -> land(color), 0L);
                return;
            }

            final int[] step = {0};
            fallingTask = Tasks.asyncTimer(() -> {
                synchronized (this) {
                    if (closed || step[0] > row + 1) return; // late run of a finished animation
                    int current = step[0]++;
                    if (current <= row) {
                        drawToken(color, current, column);
                        return;
                    }
                    fallingTask.cancel();
                    land(color);
                }
            }, ConnectFour.getConfigModel().getTokenFallSpeed());
        }

        /** Draws the token and clears the slot above it. */
        private void drawToken(int color, int row, int column) {
            boolean animated = ConnectFour.getConfigModel().isTokenFallAnimation();
            draw(gui -> {
                if (animated && row > 0) gui.clearSlot(gui.getCurrentPageIndex(), (row - 1) * 9 + column);
                gui.setSlot(row * 9 + column, (color == RED ? StaticItems.redPane : StaticItems.yellowPane).clone());
            });
        }

        private synchronized void land(int color) {
            if (closed) return;
            falling = false;

            Set<Integer> win = findWinningSlots(grid, color + 1);
            if (win.isEmpty() && totalMoves < 42) {
                onMove = 1 - onMove;
                drawTurn();
                nextMove();
                return;
            }

            ended = true;
            stopMoveTimer();
            if (win.isEmpty()) draw();
            else win(playerOf(color), win);

            boolean rematch = ConnectFour.getConfigModel().isRematch();
            if (rematch) drawRematch();
            Tasks.asyncLater(() -> close(null), rematch ? ConnectFour.getConfigModel().getRematchTimeout() * 1000L : 2500L);
        }

        private void drawRematch() {
            Map<String, String> placeholders = mapOf("ready", String.valueOf(rematchReady.size()),
                    "needed", String.valueOf(players().size()), "bet", String.valueOf(bet));
            List<String> lore = new ArrayList<>(LangManager.getListPrefixed("gui.rematch.lore", placeholders));
            if (bet > 0) lore.addAll(LangManager.getListPrefixed("gui.rematch.bet_lore", placeholders));
            draw(gui -> gui.setSlot(REMATCH_SLOT, new GuiButton(XMaterial.EMERALD.parseItem())
                    .setName(Texter.colored(LangManager.getStringPrefixed("gui.rematch.name")))
                    .setLoreList(colored(lore))));
        }

        private void rematch(Player clicker) {
            if (!ConnectFour.getConfigModel().isRematch() || !rematchReady.add(clicker)) return;
            if (rematchReady.size() < players().size()) {
                drawRematch();
                message(other(clicker), "rematch_request", mapOf("player", clicker.getName()));
                return;
            }

            finish();
            // Without the lock of this game, bets may be taken by a slow economy plugin
            Tasks.asyncLater(() -> {
                InviteManager starter = ConnectFour.getInviteManager();
                // Swapped, so the other player starts if the config says that the inviter starts
                boolean started = opponent == null
                        ? starter.startComputerGame(player, difficulty)
                        : starter.startGame(opponent, player, bet > 0 ? bet : null);
                if (!started) closeMenus(null);
            }, 0L);
        }

        private void draw() {
            draw(gui -> gui.fillSlots(gui.getCurrentPageIndex(),
                    new GuiButton(StaticItems.orangePane.clone()).setName(Texter.colored(lang("gui.draw", "&6&lDRAW"))), BORDER_SWITCH_SLOTS));

            if (bet > 0) {
                deposit(player, bet);
                deposit(opponent, bet);
                message(player, "draw_pot", betPlaceholders());
                message(opponent, "draw_pot", betPlaceholders());
            }

            ConnectFour.totalDraws++;
            if (opponent == null) return;
            for (Player p : players()) {
                PlayerStatModel stats = ConnectFour.getConfigLoader().getPlayerStats(p);
                if (stats == null) continue;
                stats.setGamesPlayed(stats.getGamesPlayed() + 1);
                stats.setDraws(stats.getDraws() + 1);
            }
            saveStats();
        }

        private void saveStats() {
            Tasks.asyncLater(() -> {
                for (Player p : players()) ConnectFour.getConfigLoader().savePlayerData(p);
            }, 0L);
        }

        private void recordResult(Player winner, Player loser) {
            if (opponent == null) return;
            PlayerStatModel winnerStats = ConnectFour.getConfigLoader().getPlayerStats(winner);
            if (winnerStats != null) {
                winnerStats.setGamesPlayed(winnerStats.getGamesPlayed() + 1);
                winnerStats.setWins(winnerStats.getWins() + 1);
                winnerStats.setTotalWon(winnerStats.getTotalWon() + bet);
            }
            PlayerStatModel loserStats = ConnectFour.getConfigLoader().getPlayerStats(loser);
            if (loserStats != null) {
                loserStats.setGamesPlayed(loserStats.getGamesPlayed() + 1);
                loserStats.setLosses(loserStats.getLosses() + 1);
                loserStats.setTotalLost(loserStats.getTotalLost() + bet);
            }
            saveStats();
        }

        private void win(Player winner, Set<Integer> winningSlots) {
            Player loser = other(winner);

            if (bet > 0) {
                deposit(winner, bet * 2);
                message(winner, "won_bet", betPlaceholders());
                message(loser, "lost_bet", betPlaceholders());
            }

            PlayerExtensions.ps(winner, XSound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.0f);

            recordResult(winner, loser);
            if (opponent != null) runWinRewards(winner);

            int paneSlot = paneSlotOf(winner);
            // The label spans two slots: the pane of the winner and the border next to it
            int upperSlot = Math.min(paneSlot, paneSlot == PLAYER_PANE_SLOT ? paneSlot + 18 : paneSlot - 18);
            draw(gui -> {
                for (int slot : winningSlots) {
                    gui.setSlot(slot, new GuiButton(StaticItems.greenPane.clone()).setName(Texter.colored(lang("gui.win", "&a&lWIN"))));
                }
                gui.fillSlots(gui.getCurrentPageIndex(),
                        new GuiButton(StaticItems.borderPane.clone()).setName(Texter.colored(lang("gui.win_border", "&a&l►"))), BORDER_SWITCH_SLOTS);

                Map<String, String> winnerText = mapOf("winner", lang("gui.winner", "&e&lWINNER"));
                gui.setSlot(upperSlot, new GuiButton(StaticItems.greenPaneGlow.getItem().clone())
                        .setName(Texter.colored(LangManager.getStringPrefixed("gui.winner_top", winnerText))));
                gui.setSlot(upperSlot + 18, new GuiButton(StaticItems.greenPaneGlow.getItem().clone())
                        .setName(Texter.colored(LangManager.getStringPrefixed("gui.winner_bottom", winnerText))));
            });
        }

        private void startMoveTimer(Player playerToMove) {
            stopMoveTimer();
            draw(gui -> {
                setTimeLeft(gui, PLAYER_SKULL_SLOT, skullLoreSize, null);
                setTimeLeft(gui, OPPONENT_SKULL_SLOT, skullLoreSize, null);
            });

            int timeout = ConnectFour.getConfigModel().getMoveTimeout();
            if (timeout <= 0 || playerToMove == null) return;

            int move = totalMoves;
            int slot = isPlayer(playerToMove) ? PLAYER_SKULL_SLOT : OPPONENT_SKULL_SLOT;
            final int[] elapsed = {0};
            moveTimer = Tasks.asyncTimer(() -> {
                synchronized (this) {
                    if (closed || ended || totalMoves != move) return;
                    int left = timeout - elapsed[0]++;
                    if (left > 0) {
                        draw(gui -> setTimeLeft(gui, slot, skullLoreSize, left));
                        return;
                    }
                    Map<String, String> placeholders = mapOf("player", playerToMove.getDisplayName());
                    message(player, "move_timeout", placeholders);
                    message(opponent, "move_timeout", placeholders);
                    forfeit(playerToMove);
                    close(null);
                }
            }, 1000L);
        }

        private void stopMoveTimer() {
            if (moveTimer != null) moveTimer.cancel();
            moveTimer = null;
        }

        private synchronized void menuClosed(Player who) {
            // An offline player is settled by quit()
            if (closed || !player.isOnline() || (opponent != null && !opponent.isOnline())) return;

            UUID id = who.getUniqueId();
            if (!ended && ConnectFour.getConfigModel().isDoubleEscape() && exitingPlayers.add(id)) {
                message(who, "esp_confirm", null);
                Tasks.asyncLater(() -> {
                    synchronized (this) {
                        exitingPlayers.remove(id);
                    }
                }, 1500L);
                Tasks.asyncLater(() -> open(who), 250L);
                return;
            }

            if (!ended) forfeit(who);
            close(who);
        }

        /** The given player gave the game up: settle the bet and tell both. */
        private void forfeit(Player loser) {
            if (bet > 0 && totalMoves > 1) {
                Player refundTo = other(loser);
                deposit(refundTo, bet * 2);
                message(refundTo, "game_refund_other_cancel", betPlaceholders());
                message(loser, "game_lost_due_cancel", betPlaceholders());
            } else if (bet > 0) {
                // Refund bet if no moves were made
                deposit(player, bet);
                deposit(opponent, bet);
                message(player, "game_refund_cancel", betPlaceholders());
                message(opponent, "game_refund_cancel", betPlaceholders());
            }
            // A game that is left before both players moved does not count
            if (totalMoves > 1) recordResult(other(loser), loser);
            message(player, "game_closed", null);
            message(opponent, "game_closed", null);
            sound(XSound.BLOCK_ANVIL_LAND);
        }

        private synchronized void quit(Player quitPlayer, boolean refundBoth) {
            if (closed) return;

            if (!ended && opponent != null) {
                Player other = other(quitPlayer);
                if (refundBoth) {
                    message(other, "opponent_left_refund", null);
                    if (bet > 0) {
                        deposit(other, bet);
                        deposit(quitPlayer, bet);
                    }
                } else {
                    if (bet > 0) {
                        message(other, "game_refund_other_cancel", betPlaceholders());
                        deposit(other, bet * 2);
                    } else {
                        message(other, "opponent_left_win", null);
                    }
                    if (totalMoves > 1 || bet > 0) recordResult(other, quitPlayer);
                    runWinRewards(other);
                }
                PlayerExtensions.ps(other, XSound.BLOCK_ANVIL_LAND, 1.0f, 1.0f);
            }
            close(quitPlayer);
        }

        /** Ends the game and closes the menus, except the one of a player who already closed it. */
        private synchronized void close(Player alreadyClosed) {
            if (closed) return;
            finish();
            for (Player p : rematchReady) {
                if (p != alreadyClosed) message(p, "rematch_declined", null);
            }
            closeMenus(alreadyClosed);
        }

        private void finish() {
            closed = true;
            stopMoveTimer();
            if (fallingTask != null) fallingTask.cancel();
            for (Player p : players()) {
                games.remove(p.getUniqueId(), this);
                plugin.getOpenedGuis().remove(p);
            }
        }

        private void closeMenus(Player except) {
            for (Player p : players()) {
                if (p != except) Tasks.player(p, p::closeInventory);
            }
        }

        // Not GuiMenu#open: it uses the Bukkit scheduler if it does not find a class that newer Paper forks lack
        private synchronized void open(Player who) {
            if (closed) return;
            GuiMenu gui = isPlayer(who) ? playerGui : opponentGui;
            Tasks.player(who, () -> {
                synchronized (this) {
                    if (closed) return;
                }
                if (who.isOnline()) who.openInventory(gui.getInventory());
            });
        }

        private void draw(Consumer<GuiMenu> drawing) {
            Tasks.player(player, () -> drawing.accept(playerGui));
            if (opponent != null) Tasks.player(opponent, () -> drawing.accept(opponentGui));
        }

        private void sound(XSound sound) {
            PlayerExtensions.ps(player, sound, 1.0f, 1.0f);
            PlayerExtensions.ps(opponent, sound, 1.0f, 1.0f);
        }

        private Map<String, String> betPlaceholders() {
            return mapOf("bet", String.valueOf(bet), "pot", String.valueOf(bet * 2));
        }

        private int colorOf(Player who) {
            return isPlayer(who) ? playerColor : 1 - playerColor;
        }

        private Player playerOf(int color) {
            return color == playerColor ? player : opponent;
        }

        private int paneSlotOf(Player who) {
            return isPlayer(who) ? PLAYER_PANE_SLOT : OPPONENT_PANE_SLOT;
        }

        private Player other(Player who) {
            return isPlayer(who) ? opponent : player;
        }

        /** Real players of this game. */
        private List<Player> players() {
            return opponent == null ? Collections.singletonList(player) : Arrays.asList(player, opponent);
        }

        private String nameOf(Player who) {
            if (who != null) return who.getName();
            String level = lang("computer.difficulty." + difficulty.name().toLowerCase(Locale.ROOT), difficulty.name());
            return LangManager.getStringPrefixed("computer.name", mapOf("difficulty", level));
        }

        private boolean isPlayer(Player who) {
            return who != null && who.getUniqueId().equals(player.getUniqueId());
        }
    }

    private static String lang(String path, String fallback) {
        return Optional.ofNullable(LangManager.getString(path)).orElse(fallback);
    }

    private static List<String> colored(List<String> lines) {
        List<String> colored = new ArrayList<>(lines.size());
        for (String line : lines) colored.add(Texter.colored(line));
        return colored;
    }

    private static void message(Player to, String path, Map<String, String> placeholders) {
        if (to == null) return; // the computer
        ConnectFour.getTexter().response(to, LangManager.getStringPrefixed(path, placeholders), true, false);
    }

    // Global, not on the player's thread: it must run even if the player has just left
    private static void deposit(Player to, int amount) {
        Tasks.global(() -> {
            if (ConnectFour.getInstance().getEconomy() != null) {
                ConnectFour.getInstance().getEconomy().depositPlayer(to, amount);
            }
        });
    }

    private static void runWinRewards(Player winner) {
        if (!ConnectFour.getConfigModel().isWinRewardsEnable()) return;
        Tasks.global(() -> {
            List<String> cmds = ConnectFour.getConfigModel().getWinRewards();
            if (cmds == null) return;
            for (String command : cmds) {
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command.replace("%player%", winner.getName()));
            }
        });
    }

    /** Sets the time left lines below the normal lore of a skull, or removes them if seconds is null. */
    private static void setTimeLeft(GuiMenu gui, int slot, int skullLoreSize, Integer seconds) {
        ItemStack item = gui.getInventory().getItem(slot);
        if (item == null) return;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return;
        List<String> lore = meta.getLore();
        if (lore == null) return;

        while (lore.size() > skullLoreSize) lore.remove(lore.size() - 1);
        if (seconds != null) {
            lore.add(" ");
            lore.add(Texter.colored(LangManager.getStringPrefixed("gui.time_left", mapOf("seconds", String.valueOf(seconds)))));
        }
        meta.setLore(lore);
        item.setItemMeta(meta);
        gui.getInventory().setItem(slot, item);
    }

    /** Returns the row where the token landed, or -1 if the column is full. */
    static int dropToken(int[][] grid, int column, int token) {
        for (int row = 5; row >= 0; row--) {
            if (grid[row][column] == 0) {
                grid[row][column] = token;
                return row;
            }
        }
        return -1;
    }

    /** Returns inventory slots of all lines of four or more, empty if there are none. */
    static Set<Integer> findWinningSlots(int[][] grid, int token) {
        int[][] directions = {{1, 0}, {0, 1}, {1, 1}, {1, -1}};
        Set<Integer> winning = new HashSet<>();
        for (int row = 0; row < grid.length; row++) {
            for (int col = 0; col < grid[0].length; col++) {
                for (int[] d : directions) {
                    List<Integer> line = new ArrayList<>();
                    int r = row, c = col;
                    while (r < grid.length && c >= 0 && c < grid[0].length && grid[r][c] == token) {
                        line.add(r * 9 + c);
                        r += d[0];
                        c += d[1];
                    }
                    if (line.size() >= 4) winning.addAll(line);
                }
            }
        }
        return winning;
    }

    @SuppressWarnings("deprecation")
    private static ItemStack createSkull(Player owner) {
        if (owner == null) return XMaterial.PLAYER_HEAD.parseItem();
        if (!ConnectFour.useOld && ConnectFour.isPaper) {
            return getTexturedSkull(owner);
        }
        ItemStack skull = XMaterial.PLAYER_HEAD.parseItem();
        SkullMeta meta = (SkullMeta) skull.getItemMeta();
        if (meta != null) {
            if (ConnectFour.useOld) meta.setOwner(owner.getName());
            else meta.setOwningPlayer(owner);
            skull.setItemMeta(meta);
        }
        return skull;
    }

    private static ItemStack getTexturedSkull(Player owner) {
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        PlayerProfile profile = owner.getPlayerProfile();
        // Without a skin (offline mode) the server would ask Mojang for it on every change of the item
        if (profile.hasTextures()) head.editMeta(SkullMeta.class, meta -> meta.setPlayerProfile(profile));
        return head;
    }
}
