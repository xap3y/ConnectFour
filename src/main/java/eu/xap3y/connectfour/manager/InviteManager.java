package eu.xap3y.connectfour.manager;

import com.cryptomorin.xseries.XSound;
import eu.xap3y.connectfour.ConnectFour;
import eu.xap3y.connectfour.adapter.PaperAdapter;
import eu.xap3y.connectfour.api.model.PlayerStatModel;
import eu.xap3y.connectfour.manager.ComputerPlayer.Difficulty;
import eu.xap3y.connectfour.service.Texter;
import eu.xap3y.connectfour.util.PlayerExtensions;
import eu.xap3y.connectfour.util.Tasks;
import lombok.RequiredArgsConstructor;
import net.milkbowl.vault.economy.Economy;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

import static eu.xap3y.connectfour.util.Utils.mapOf;

public class InviteManager {

    private final ConnectFour plugin;

    @RequiredArgsConstructor
    private static class Invite {
        final Player inviter;
        final Player invited;
        final Integer bet;
        Tasks.Task expiry;
    }

    private final List<Invite> inviteMapper = new ArrayList<>();
    private final Queue<Player> queue = new ConcurrentLinkedQueue<>();
    private final Map<String, Long> rejectedUntil = new ConcurrentHashMap<>();

    public InviteManager() {
        this(ConnectFour.getInstance());
    }

    public InviteManager(ConnectFour plugin) {
        this.plugin = plugin;
    }

    public void invite(Player player, Player target) {
        invite(player, target, null);
    }

    public void invite(Player player, Player target, Integer bet) {
        Invite invite = new Invite(player, target, bet);
        synchronized (inviteMapper) {
            inviteMapper.add(invite);
            invite.expiry = Tasks.asyncLater(() -> {
                synchronized (inviteMapper) {
                    if (!inviteMapper.remove(invite)) return;
                }
                ConnectFour.getTexter().response(player, LangManager.getStringPrefixed("invite_expired"), true, false);
            }, ConnectFour.getConfigModel().getInviteTimeout() * 1000L);
        }

        String lineHeader = LangManager.getString("invite.header");
        String lineFooter = LangManager.getString("invite.footer");
        String line2 = LangManager.getStringPrefixed("invite.text", mapOf("player", player.getName()));

        String button1 = Optional.ofNullable(LangManager.getString("invite.accept.text")).orElse("&7[&aACCEPT&7]");
        String button2 = Optional.ofNullable(LangManager.getString("invite.reject.text")).orElse("&7[&cREJECT&7]");
        String button1Hover = Optional.ofNullable(LangManager.getString("invite.accept.hover")).orElse("&aClick to accept");
        String button2Hover = Optional.ofNullable(LangManager.getString("invite.reject.hover")).orElse("&cClick to reject");

        String acceptExtraLore = null;
        if (bet != null) {
            int pot = bet * 2;
            acceptExtraLore =
                    Texter.colored(LangManager.getStringPrefixed("invite.bet_hover", mapOf("bet", bet + "", "pot", pot + "")));
        }

        String additionalInfo = (bet == null) ? "" : LangManager.getStringPrefixed("invite.bet_info", mapOf("bet", bet + ""));

        String textButtons = LangManager.getString("invite.buttons");
        if (textButtons == null) textButtons = button1 + "    " + button2;
        textButtons = textButtons.replace("{button1}", button1).replace("{button2}", button2);
        String recreateMid = Texter.centered(textButtons);

        int spaces = recreateMid.indexOf(button1.charAt(0));
        if (spaces < 0) spaces = 0;
        String spacesText = recreateMid.substring(0, spaces);

        if (!ConnectFour.useTextComponents) {
            String text = LangManager.getStringPrefixed("invite.bukkit_invite", mapOf("player", player.getName()));
            ConnectFour.getTexter().response(target, text, true, false);
        } else if (ConnectFour.isPaper) {
            try {
                String acceptHoverText = acceptExtraLore != null ? button1Hover + "\n" + acceptExtraLore : button1Hover;
                PaperAdapter.sendInviteText(target, player, lineHeader, line2, lineFooter,
                        button1, acceptHoverText, button2, button2Hover, additionalInfo, spacesText);
            } catch (Exception e) {
                ConnectFour.getTexter().response(target, LangManager.getStringPrefixed("invite_err"), true, false);
            }
        } else {
            TextComponent compSpaces = new TextComponent(spacesText);
            String acceptHoverText = Texter.colored(button1Hover);
            if (acceptExtraLore != null) {
                acceptHoverText = acceptHoverText + "\n" + acceptExtraLore;
            }
            TextComponent comp1 = bungee(Texter.colored(button1));
            comp1.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, new BaseComponent[]{bungee(acceptHoverText)}));
            comp1.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/connectfour accept " + player.getName()));
            TextComponent compSpaceMid = new TextComponent("    ");
            TextComponent comp2 = bungee(Texter.colored(button2));
            comp2.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, new BaseComponent[]{bungee(Texter.colored(button2Hover))}));
            comp2.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/connectfour reject " + player.getName()));

            TextComponent comp3 = bungee(Texter.colored(additionalInfo));

            if (lineHeader != null) target.sendMessage(Texter.colored(lineHeader));
            target.sendMessage(Texter.colored(Texter.centered(line2)));
            target.spigot().sendMessage(compSpaces, comp1, compSpaceMid, comp2, comp3);
            if (lineFooter != null) target.sendMessage(Texter.colored(lineFooter));
        }

        PlayerExtensions.ps(target, XSound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.0f);
        PlayerExtensions.ps(player, XSound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.0f);

        System.gc();
    }

    private static TextComponent bungee(String legacyText) {
        return new TextComponent(TextComponent.fromLegacyText(legacyText));
    }

    public boolean inviter(Player player) {
        synchronized (inviteMapper) {
            for (Invite i : inviteMapper) {
                if (i.inviter.getUniqueId().equals(player.getUniqueId())) return true;
            }
        }
        return false;
    }

    public boolean isInvitedBy(Player inviter, Player player) {
        synchronized (inviteMapper) {
            for (Invite i : inviteMapper) {
                if (i.inviter.getUniqueId().equals(inviter.getUniqueId()) && i.invited.getUniqueId().equals(player.getUniqueId())) return true;
            }
        }
        return false;
    }

    /** Removes and returns the invite, or null if there is none. */
    private Invite takeInvite(Player invited, Player inviter) {
        synchronized (inviteMapper) {
            for (Invite i : inviteMapper) {
                if (i.invited.getUniqueId().equals(invited.getUniqueId()) && i.inviter.getUniqueId().equals(inviter.getUniqueId())) {
                    inviteMapper.remove(i);
                    i.expiry.cancel();
                    return i;
                }
            }
        }
        return null;
    }

    /** Drops the place in the queue and all invites from and to a player who left, they hold a Player object that is no longer valid. */
    public void cancelInvites(Player quitPlayer) {
        leaveQueue(quitPlayer);
        UUID id = quitPlayer.getUniqueId();
        List<Invite> cancelled = new ArrayList<>();
        synchronized (inviteMapper) {
            for (Invite i : inviteMapper) {
                if (i.inviter.getUniqueId().equals(id) || i.invited.getUniqueId().equals(id)) cancelled.add(i);
            }
            inviteMapper.removeAll(cancelled);
        }
        for (Invite i : cancelled) {
            i.expiry.cancel();
            Player other = i.inviter.getUniqueId().equals(id) ? i.invited : i.inviter;
            ConnectFour.getTexter().response(other, LangManager.getStringPrefixed("invite_expired"), true, false);
        }
    }

    // Synchronized, so two invites accepted at once cannot put a player in two games
    public synchronized void accept(Player player, Player inviter) {
        Invite data = takeInvite(player, inviter);
        if (data == null) return;

        if (ConnectFour.getGameManager().isPlaying(player)) {
            ConnectFour.getTexter().response(player, LangManager.getStringPrefixed("self_already_playing"), true, false);
            return;
        }
        if (ConnectFour.getGameManager().isPlaying(inviter)) {
            ConnectFour.getTexter().response(player, LangManager.getStringPrefixed("player_already_playing"), true, false);
            return;
        }

        if (!startGame(data.inviter, player, data.bet)) return;
        ConnectFour.getTexter().response(data.inviter, LangManager.getStringPrefixed("invite_accept_other", mapOf("player", player.getName())), true, false);
        ConnectFour.getTexter().response(player, LangManager.getStringPrefixed("invite_accept_self"), true, false);
    }

    public void reject(Player player, Player inviter) {
        Invite data = takeInvite(player, inviter);
        if (data == null) return;

        long now = System.currentTimeMillis();
        rejectedUntil.values().removeIf(until -> until < now);
        rejectedUntil.put(rejectKey(data.inviter, player), now + ConnectFour.getConfigModel().getInviteCooldown() * 1000L);

        PlayerExtensions.ps(data.inviter, XSound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
        ConnectFour.getTexter().response(data.inviter, LangManager.getStringPrefixed("invite_reject_other", mapOf("player", player.getName())), true, false);
        ConnectFour.getTexter().response(player, LangManager.getStringPrefixed("invite_reject_self"), true, false);
    }

    /**
     * Takes the bets and starts the game. Returns false if it cannot start.
     * Synchronized like all ways into a game, so a player cannot get into two games at once.
     */
    public synchronized boolean startGame(Player first, Player second, Integer bet) {
        for (Player p : new Player[]{first, second}) {
            if (!p.isOnline() || ConnectFour.getGameManager().isPlaying(p)) return false;
        }
        if (bet != null && !takeBets(first, second, bet)) return false;

        leaveQueue(first);
        leaveQueue(second);
        ConnectFour.getGameManager().startGame(first, second, bet);
        return true;
    }

    public synchronized boolean startComputerGame(Player player, Difficulty difficulty) {
        if (!player.isOnline() || ConnectFour.getGameManager().isPlaying(player)) return false;
        leaveQueue(player);
        ConnectFour.getGameManager().startComputerGame(player, difficulty);
        return true;
    }

    private boolean takeBets(Player first, Player second, int bet) {
        Economy economy = ConnectFour.getInstance().getEconomy();
        if (economy == null || !ConnectFour.getConfigModel().isHookVault()) {
            message(first, "betting_disabled");
            message(second, "betting_disabled");
            return false;
        }
        for (Player p : new Player[]{first, second}) {
            if (economy.getBalance(p) >= bet) continue;
            message(p, "not_enough_money", "bet", bet + "");
            message(p == first ? second : first, "invite_accept_no_money_target", "player", p.getName(), "bet", bet + "");
            return false;
        }
        for (Player p : new Player[]{first, second}) {
            economy.withdrawPlayer(p, bet);
            ConnectFour.getConfigLoader().checkPlayer(p);
            PlayerStatModel stats = ConnectFour.getConfigLoader().getPlayerStats(p);
            stats.setTotalBet(stats.getTotalBet() + bet);
            ConnectFour.getConfigLoader().savePlayerData(p);
            message(p, "invite_accept_bet_withdraw", "bet", bet + "");
        }
        return true;
    }

    /** Joins the queue and starts a game if somebody is waiting, or leaves the queue if the player is in it. */
    public synchronized void toggleQueue(Player player) {
        if (leaveQueue(player)) {
            message(player, "queue_left");
            return;
        }
        for (Player waiting : queue) {
            if (isBlockedBetween(player, waiting)) continue;
            if (!startGame(waiting, player, null)) continue;
            message(waiting, "queue_found", "player", player.getName());
            message(player, "queue_found", "player", waiting.getName());
            return;
        }
        queue.add(player);
        message(player, "queue_joined");
    }

    /** Not synchronized: also called when a player quits, on the main thread. */
    private boolean leaveQueue(Player player) {
        return queue.removeIf(p -> p.getUniqueId().equals(player.getUniqueId()));
    }

    private static boolean isBlockedBetween(Player a, Player b) {
        if (!ConnectFour.getConfigModel().isInviteBlocking()) return false;
        ConfigLoader settings = ConnectFour.getConfigLoader();
        return settings.isBlocked(a.getUniqueId(), b.getUniqueId()) || settings.isBlocked(b.getUniqueId(), a.getUniqueId());
    }

    /** Tells the inviter and returns false if the target does not want this invite. */
    public boolean checkInviteAllowed(Player inviter, Player target) {
        if (!ConnectFour.getConfigModel().isInviteBlocking()) return true;
        ConfigLoader settings = ConnectFour.getConfigLoader();
        if (settings.isInvitesOff(target.getUniqueId()) || settings.isBlocked(target.getUniqueId(), inviter.getUniqueId())) {
            // Same text for both, a blocked player does not have to know
            message(inviter, "invites_not_accepted", "player", target.getName());
            return false;
        }
        long left = rejectedUntil.getOrDefault(rejectKey(inviter, target), 0L) - System.currentTimeMillis();
        if (left > 0) {
            message(inviter, "invite_cooldown", "player", target.getName(), "seconds", String.valueOf(left / 1000 + 1));
            return false;
        }
        return true;
    }

    private static String rejectKey(Player inviter, Player target) {
        return inviter.getUniqueId() + ":" + target.getUniqueId();
    }

    private static void message(Player to, String path, String... placeholders) {
        ConnectFour.getTexter().response(to, LangManager.getStringPrefixed(path, mapOf(placeholders)), true, false);
    }
}
