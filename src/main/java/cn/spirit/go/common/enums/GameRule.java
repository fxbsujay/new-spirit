package cn.spirit.go.common.enums;

/**
 * 对局规则
 */
public enum GameRule {

    /**
     * 中国规则-数子法（子空皆地）
     * 计算：己方存活棋子 + 己方围空，黑棋贴 3又3/4 子（7.5 目）
     */
    CHINESE("中国规则-数子法", 7.5, ScoringType.AREA),
    /**
     * 日韩规则-点目法
     * 计算：己方围空 + 己方提子，黑棋贴 6.5 目
     */
    JAPANESE("日韩规则-点目法", 6.5, ScoringType.TERRITORY);

    public final String label;

    /**
     * 黑棋贴目数，单位：目
     */
    public final double komi;

    /**
     * 计分方式
     */
    public final ScoringType scoringType;

    GameRule(String label, double komi, ScoringType scoringType) {
        this.label = label;
        this.komi = komi;
        this.scoringType = scoringType;
    }

    /**
     * 折合到计分单位的贴目数：数子法单位为“子”（1 子 = 2 目），点目法单位为“目”
     */
    public double handicap() {
        return scoringType == ScoringType.AREA ? komi / 2.0 : komi;
    }

    public enum ScoringType {
        /**
         * 数子法：己方存活棋子 + 己方围空
         */
        AREA,
        /**
         * 点目法：己方围空 + 己方提子
         */
        TERRITORY
    }
}
