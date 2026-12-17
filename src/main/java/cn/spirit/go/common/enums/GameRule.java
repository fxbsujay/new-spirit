package cn.spirit.go.common.enums;

/**
 * 对局规则
 */
public enum GameRule {

    /**
     * 中国规则-数子法
     * 计算：己方棋子数 + 围空数，黑棋贴 3又3/4 子（7.5 目）
     */
    CHINESE("中国规则-数子法", 7.5),
    /**
     * 日韩规则-点目法
     * 计算：围空数 + 提子数，黑棋贴 6.5 目
     */
    JAPANESE("日韩规则-点目法", 6.5);

    public final String label;

    /**
     * 黑棋贴目数
     */
    public final double komi;

    GameRule(String label, double komi) {
        this.label = label;
        this.komi = komi;
    }
}
