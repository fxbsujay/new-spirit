package cn.spirit.go.service;

import cn.spirit.go.common.enums.GameRule;
import cn.spirit.go.common.enums.GameWinner;
import cn.spirit.go.model.Room;
import io.vertx.core.json.JsonObject;

import java.util.ArrayDeque;
import java.util.Queue;

/**
 * 围棋胜负计算。
 *
 * <p>支持两种规则：
 * <ul>
 *   <li>中国规则（数子法）：己方存活棋子 + 己方围空，黑贴 3又3/4 子；</li>
 *   <li>日韩规则（点目法）：己方围空 + 己方提子，黑贴 6.5 目。</li>
 * </ul>
 *
 * <p>空点按连通区域统计：只与一方棋子相邻的区域计入该方围空，与双方相邻的区域为中立空点。
 * 当棋盘上不存在中立空点（所有空区域都已被一方围定）或一方棋子被全部提掉时，
 * 认为局面已经收官，可以按规则判定胜负。
 */
public class GoScoring {

    private static final int[][] DIRS = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}};

    /**
     * 按房间当前的棋盘、规则和提子数计算比分与胜负。
     */
    public static Result evaluate(Room room) {
        return evaluate(room.board, room.info.rule, room.blackCaptured, room.whiteCaptured);
    }

    /**
     * 按规则计算当前局面的比分、胜负，以及是否已经收官（可以自动数棋结束）。
     *
     * @param board          棋盘，board[x][y] 为 空点 / 黑子 / 白子
     * @param rule           对局规则（决定计分方式与贴目）
     * @param blackCaptured  黑方提子数
     * @param whiteCaptured  白方提子数
     */
    public static Result evaluate(char[][] board, GameRule rule, int blackCaptured, int whiteCaptured) {
        int size = board.length;
        int blackStones = 0;
        int whiteStones = 0;
        for (char[] chars : board) {
            for (int j = 0; j < size; j++) {
                char c = chars[j];
                if (c == Room.BLACK) {
                    blackStones++;
                } else if (c == Room.WHITE) {
                    whiteStones++;
                }
            }
        }
        Territory territory = computeTerritory(board);

        Result result = new Result();
        result.blackStones = blackStones;
        result.whiteStones = whiteStones;
        result.blackTerritory = territory.black;
        result.whiteTerritory = territory.white;
        result.komi = rule.handicap();
        result.unit = rule.scoringType == GameRule.ScoringType.AREA ? "子" : "目";

        if (rule.scoringType == GameRule.ScoringType.AREA) {
            // 数子法：己方存活棋子 + 己方围空
            result.blackScore = blackStones + territory.black;
            result.whiteScore = whiteStones + territory.white;
        } else {
            // 点目法：己方围空 + 己方提子
            result.blackScore = territory.black + blackCaptured;
            result.whiteScore = territory.white + whiteCaptured;
        }

        result.margin = result.blackScore - result.whiteScore - result.komi;
        if (result.margin > 0) {
            result.winner = GameWinner.BLACK;
        } else if (result.margin < 0) {
            result.winner = GameWinner.WHITE;
        } else {
            result.winner = GameWinner.TIE;
        }

        result.settled = isSettled(blackStones, whiteStones, territory.neutral);
        return result;
    }

    /**
     * 局面是否已经“收官”：
     * 一方棋子被全部提掉，或双方棋子都在且所有空点区域都只与一方棋子相邻（无中立空点/单官）。
     *
     * @param neutralRegions 中立空区域数量
     */
    private static boolean isSettled(int blackStones, int whiteStones, int neutralRegions) {
        if (blackStones == 0 && whiteStones == 0) {
            return false;
        }
        if (blackStones == 0 || whiteStones == 0) {
            // 一方棋子被全部提掉，胜负已分
            return true;
        }
        return neutralRegions == 0;
    }

    /**
     * 统计棋盘上的空点区域：只与一方棋子相邻的区域计入该方围空，其余计为中立空区域。
     * 使用 BFS 遍历每个未访问的空点，每个空点只访问一次。
     */
    private static Territory computeTerritory(char[][] board) {
        int size = board.length;
        boolean[][] visited = new boolean[size][size];
        Territory territory = new Territory();

        for (int i = 0; i < size; i++) {
            for (int j = 0; j < size; j++) {
                if (board[i][j] != Room.EMPTY || visited[i][j]) {
                    continue;
                }
                boolean hasBlack = false;
                boolean hasWhite = false;
                int count = 0;
                Queue<int[]> queue = new ArrayDeque<>();
                queue.add(new int[]{i, j});
                visited[i][j] = true;
                while (!queue.isEmpty()) {
                    int[] p = queue.poll();
                    count++;
                    for (int[] d : DIRS) {
                        int nx = p[0] + d[0];
                        int ny = p[1] + d[1];
                        if (nx < 0 || nx >= size || ny < 0 || ny >= size) {
                            continue;
                        }
                        char c = board[nx][ny];
                        if (c == Room.EMPTY) {
                            if (!visited[nx][ny]) {
                                visited[nx][ny] = true;
                                queue.add(new int[]{nx, ny});
                            }
                        } else if (c == Room.BLACK) {
                            hasBlack = true;
                        } else if (c == Room.WHITE) {
                            hasWhite = true;
                        }
                    }
                }
                if (hasBlack && !hasWhite) {
                    territory.black += count;
                } else if (hasWhite && !hasBlack) {
                    territory.white += count;
                } else {
                    territory.neutral++;
                }
            }
        }
        return territory;
    }

    /**
     * 空点区域统计结果（内部使用，避免返回数组）。
     */
    private static class Territory {
        int black;
        int white;
        int neutral;
    }

    /**
     * 数棋结果。
     */
    public static class Result {

        /**
         * 按当前局面和规则计算出的胜方（BLACK / WHITE / TIE）
         */
        public GameWinner winner;

        /**
         * 黑方得分，单位见 {@link #unit}（数子法为“子”，点目法为“目”，不扣除贴目）
         */
        public double blackScore;

        /**
         * 白方得分，单位见 {@link #unit}（数子法为“子”，点目法为“目”，不扣除贴目）
         */
        public double whiteScore;

        /**
         * 黑方贴目数，已折合为计分单位（中国规则 3.75 子，日韩规则 6.5 目）
         */
        public double komi;

        /**
         * 胜负差距：blackScore - whiteScore - komi，大于 0 黑胜、小于 0 白胜、等于 0 和棋
         */
        public double margin;

        /**
         * 得分单位：“子”（数子法）或“目”（点目法）
         */
        public String unit;

        /**
         * 黑方棋盘上存活的棋子数
         */
        public int blackStones;

        /**
         * 白方棋盘上存活的棋子数
         */
        public int whiteStones;

        /**
         * 黑方围空数（空点数）
         */
        public int blackTerritory;

        /**
         * 白方围空数（空点数）
         */
        public int whiteTerritory;

        /**
         * 局面是否已经收官（所有空点均已被一方围定，或一方棋子被全部提掉）
         */
        public boolean settled;

        public JsonObject toJson() {
            return new JsonObject()
                    .put("winner", winner.name())
                    .put("black", blackScore)
                    .put("white", whiteScore)
                    .put("komi", komi)
                    .put("unit", unit)
                    .put("margin", margin)
                    .put("blackStones", blackStones)
                    .put("whiteStones", whiteStones)
                    .put("blackTerritory", blackTerritory)
                    .put("whiteTerritory", whiteTerritory)
                    .put("settled", settled);
        }
    }
}
