package eu.xap3y.connectfour.manager;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/** Chooses moves for the computer. The board is two bit masks, 7 bits per column from the bottom, the 7th stays empty. */
public final class ComputerPlayer {

    public enum Difficulty {
        EASY(0), NORMAL(4), HARD(12);

        private final int depth; // moves to look ahead, 0 = only takes a win, otherwise random

        Difficulty(int depth) {
            this.depth = depth;
        }
    }

    private static final int WIN = 10_000;
    private static final int[] COLUMNS = {3, 2, 4, 1, 5, 0, 6}; // the middle is usually best, which speeds up the search
    private static final long[] LINES = lines();

    private ComputerPlayer() {}

    /** Returns a column that is not full. The board must have one. */
    static int chooseColumn(int[][] grid, int token, Difficulty difficulty) {
        long mine = 0, all = 0;
        for (int row = 0; row < 6; row++) {
            for (int col = 0; col < 7; col++) {
                if (grid[row][col] == 0) continue;
                long bit = 1L << (col * 7 + 5 - row);
                all |= bit;
                if (grid[row][col] == token) mine |= bit;
            }
        }

        List<Integer> best = new ArrayList<>();
        int bestScore = -WIN * 2;
        for (int col : COLUMNS) {
            long move = move(all, col);
            if (move == 0) continue;
            int score;
            if (wins(mine | move)) score = WIN * 2;
            else if (difficulty.depth == 0) score = 0;
            else score = -search(all ^ mine, all | move, difficulty.depth - 1, -WIN * 2, -bestScore + 1);

            if (score > bestScore) {
                best.clear();
                bestScore = score;
            }
            if (score == bestScore) best.add(col);
        }
        return best.get(ThreadLocalRandom.current().nextInt(best.size()));
    }

    /** Negamax with alpha-beta. Score for the side to move; a sooner win is worth more. */
    private static int search(long mine, long all, int depth, int alpha, int beta) {
        boolean full = true;
        for (int col : COLUMNS) {
            long move = move(all, col);
            if (move == 0) continue;
            full = false;
            if (wins(mine | move)) return WIN + depth;
        }
        if (full) return 0;
        if (depth == 0) return evaluate(mine, all ^ mine);

        for (int col : COLUMNS) {
            long move = move(all, col);
            if (move == 0) continue;
            int score = -search(all ^ mine, all | move, depth - 1, -beta, -alpha);
            if (score >= beta) return score;
            if (score > alpha) alpha = score;
        }
        return alpha;
    }

    /** Bit where a token dropped to the column lands, 0 if the column is full. */
    private static long move(long all, int col) {
        return (all + (1L << (col * 7))) & (0b111111L << (col * 7));
    }

    private static boolean wins(long tokens) {
        for (int step : new int[]{1, 7, 6, 8}) {
            long pairs = tokens & (tokens >> step);
            if ((pairs & (pairs >> (2 * step))) != 0) return true;
        }
        return false;
    }

    /** Counts lines that only one side can still complete. */
    private static int evaluate(long mine, long theirs) {
        int score = 0;
        for (long line : LINES) {
            boolean hasMine = (mine & line) != 0;
            boolean hasTheirs = (theirs & line) != 0;
            if (hasMine == hasTheirs) continue;
            int count = Long.bitCount((mine | theirs) & line);
            score += (hasMine ? 1 : -1) * count * count * count;
        }
        return score;
    }

    private static long[] lines() {
        List<Long> lines = new ArrayList<>();
        int[][] directions = {{0, 1}, {1, 0}, {1, 1}, {1, -1}};
        for (int col = 0; col < 7; col++) {
            for (int row = 0; row < 6; row++) {
                for (int[] d : directions) {
                    int endCol = col + 3 * d[0], endRow = row + 3 * d[1];
                    if (endCol > 6 || endRow > 5 || endRow < 0) continue;
                    long line = 0;
                    for (int i = 0; i < 4; i++) line |= 1L << ((col + i * d[0]) * 7 + row + i * d[1]);
                    lines.add(line);
                }
            }
        }
        return lines.stream().mapToLong(Long::longValue).toArray();
    }
}
