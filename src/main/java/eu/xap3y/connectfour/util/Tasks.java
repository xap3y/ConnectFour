package eu.xap3y.connectfour.util;

import eu.xap3y.connectfour.ConnectFour;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.concurrent.TimeUnit;

/** Scheduling that works on both Bukkit and Folia. */
public final class Tasks {

    public interface Task {
        void cancel();
    }

    private Tasks() {}

    /** Runs on the thread that owns the player. Skipped on Folia if the player is gone. */
    public static void player(Player player, Runnable task) {
        if (ConnectFour.isFolia()) Folia.player(player, task);
        else Bukkit.getScheduler().runTask(ConnectFour.getInstance(), task);
    }

    /** Runs on the main thread, or on Folia's global region. */
    public static void global(Runnable task) {
        if (ConnectFour.isFolia()) Folia.global(task);
        else Bukkit.getScheduler().runTask(ConnectFour.getInstance(), task);
    }

    public static Task asyncLater(Runnable task, long delayMs) {
        if (ConnectFour.isFolia()) return Folia.asyncLater(task, delayMs);
        BukkitTask handle = Bukkit.getScheduler().runTaskLaterAsynchronously(ConnectFour.getInstance(), task, ticks(delayMs));
        return handle::cancel;
    }

    /** First run is immediate. */
    public static Task asyncTimer(Runnable task, long periodMs) {
        if (ConnectFour.isFolia()) return Folia.asyncTimer(task, Math.max(1, periodMs));
        BukkitTask handle = Bukkit.getScheduler().runTaskTimerAsynchronously(ConnectFour.getInstance(), task, 0L, ticks(periodMs));
        return handle::cancel;
    }

    private static long ticks(long ms) {
        return Math.max(1, (ms + 25) / 50);
    }

    // Separate class, so servers without these APIs never load it
    private static final class Folia {

        static void player(Player player, Runnable task) {
            player.getScheduler().run(ConnectFour.getInstance(), t -> task.run(), null);
        }

        static void global(Runnable task) {
            Bukkit.getGlobalRegionScheduler().run(ConnectFour.getInstance(), t -> task.run());
        }

        static Task asyncLater(Runnable task, long delayMs) {
            return Bukkit.getAsyncScheduler().runDelayed(ConnectFour.getInstance(), t -> task.run(), delayMs, TimeUnit.MILLISECONDS)::cancel;
        }

        static Task asyncTimer(Runnable task, long periodMs) {
            return Bukkit.getAsyncScheduler().runAtFixedRate(ConnectFour.getInstance(), t -> task.run(), 0L, periodMs, TimeUnit.MILLISECONDS)::cancel;
        }
    }
}
