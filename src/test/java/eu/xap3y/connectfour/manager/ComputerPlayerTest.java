package eu.xap3y.connectfour.manager;

import eu.xap3y.connectfour.manager.ComputerPlayer.Difficulty;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ComputerPlayerTest {

    @Test
    void takesAWinAndBlocksOne() {
        for (int[] columns : new int[][]{{0, 1, 2}, {6, 5, 4}, {3, 3, 3}}) {
            int winning = 3;
            int[][] grid = new int[6][7];
            for (int column : columns) GameManager.dropToken(grid, column, 1);
            for (Difficulty difficulty : Difficulty.values()) {
                assertEquals(winning, ComputerPlayer.chooseColumn(grid, 1, difficulty), "win " + difficulty);
                if (difficulty != Difficulty.EASY) {
                    assertEquals(winning, ComputerPlayer.chooseColumn(grid, 2, difficulty), "block " + difficulty);
                }
            }
        }
    }

    @Test
    void harderLevelIsStronger() {
        assertTrue(wins(Difficulty.NORMAL, Difficulty.EASY, 40) >= 34);
        assertTrue(wins(Difficulty.HARD, Difficulty.NORMAL, 6) >= 5);
    }

    private static int wins(Difficulty stronger, Difficulty weaker, int games) {
        int wins = 0;
        for (int game = 0; game < games; game++) {
            int[][] grid = new int[6][7];
            for (int move = 0; move < 42; move++) {
                boolean strongerMoves = (move + game) % 2 == 0;
                int token = strongerMoves ? 1 : 2;
                long start = System.nanoTime();
                int column = ComputerPlayer.chooseColumn(grid, token, strongerMoves ? stronger : weaker);
                slowest = Math.max(slowest, System.nanoTime() - start);
                assertTrue(GameManager.dropToken(grid, column, token) >= 0, "full column");
                if (GameManager.findWinningSlots(grid, token).isEmpty()) continue;
                if (strongerMoves) wins++;
                break;
            }
        }
        System.out.println(stronger + " beat " + weaker + " " + wins + "/" + games + ", slowest move " + slowest / 1_000_000 + " ms");
        return wins;
    }

    private static long slowest;
}
