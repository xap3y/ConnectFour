package eu.xap3y.connectfour.listener;

import eu.xap3y.connectfour.ConnectFour;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

public class PlayerQuitListener implements Listener {

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {

        Player player = event.getPlayer();

        ConnectFour.getInviteManager().cancelInvites(player);
        ConnectFour.getGameManager().cancelGame(player, !leftOnPurpose(event));
    }

    private static boolean leftOnPurpose(PlayerQuitEvent event) {
        try {
            return event.getReason() == PlayerQuitEvent.QuitReason.DISCONNECTED;
        } catch (NoSuchMethodError e) {
            return true; // Spigot and old Paper do not tell the reason
        }
    }
}
