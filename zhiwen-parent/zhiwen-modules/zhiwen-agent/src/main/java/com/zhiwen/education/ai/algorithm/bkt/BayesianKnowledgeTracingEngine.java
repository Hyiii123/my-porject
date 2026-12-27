package com.zhiwen.education.ai.algorithm.bkt;

import org.springframework.stereotype.Component;

/**
 * 工业级贝叶斯知识追踪算法引擎 (Bayesian Knowledge Tracing Engine, BKT)
 *
 * <p>基于认知科学与教育数据挖掘标准隐马尔可夫模型 (Corbett & Anderson HMM)，
 * 动态根据学员的做题正误序列实时后验推导微知识点掌握概率 $P(L_t)$。</p>
 */
@Component
public class BayesianKnowledgeTracingEngine {

    // 默认 BKT 认知参数 (针对计算机工科高难度算法与微服务场景标定)
    private static final double DEFAULT_P_L0 = 0.25; // 初始掌握先验概率 P(L0)
    private static final double DEFAULT_P_T  = 0.18; // 学懂转移概率 P(T) (经过单次练习从未掌握跃迁至掌握)
    private static final double DEFAULT_P_G  = 0.15; // 猜对概率 P(G) (未掌握但蒙对，编程题猜对概率低)
    private static final double DEFAULT_P_S  = 0.08; // 失误概率 P(S) (已掌握因粗心答错)

    public static final double MASTERY_THRESHOLD = 0.85;   // 达标精通阈值
    public static final double STRUGGLING_THRESHOLD = 0.50;// 薄弱卡点阈值

    /**
     * 分题型认知参数档案 (BKT-MultiType)：区分选择题高猜对率与编程/面试低猜对率
     */
    public enum QuestionType {
        CHOICE(0.22, 0.07, 0.16),
        CODING(0.04, 0.10, 0.22),
        INTERVIEW(0.08, 0.09, 0.20),
        ESSAY(0.10, 0.09, 0.18),
        DEFAULT(DEFAULT_P_G, DEFAULT_P_S, DEFAULT_P_T);

        public final double pG;
        public final double pS;
        public final double pT;

        QuestionType(double pG, double pS, double pT) {
            this.pG = pG;
            this.pS = pS;
            this.pT = pT;
        }

        public static QuestionType fromString(String raw) {
            if (raw == null || raw.isBlank()) return DEFAULT;
            String up = raw.trim().toUpperCase();
            for (QuestionType qt : values()) {
                if (qt.name().equals(up)) return qt;
            }
            if (up.contains("CODE") || up.contains("SANDBOX")) return CODING;
            if (up.contains("INTERVIEW")) return INTERVIEW;
            if (up.contains("CHOICE") || up.contains("QUIZ")) return CHOICE;
            return DEFAULT;
        }
    }

    /**
     * BKT-Forget 艾宾浩斯时间衰减先验修正：P'(L_{t-1}) = max(0.05, P(L_{t-1}) * exp(-Δt / S))
     */
    public double applyForgettingDecay(double prior, double daysSinceLastPractice, int attemptCount) {
        double safePrior = Math.max(0.01, Math.min(0.99, prior <= 0.0 ? DEFAULT_P_L0 : prior));
        if (daysSinceLastPractice <= 0.5) {
            return safePrior;
        }
        double stabilityDays = Math.max(7.0, 14.0 + 4.0 * Math.min(Math.max(attemptCount, 0), 10));
        double decayed = safePrior * Math.exp(-daysSinceLastPractice / stabilityDays);
        return Math.round(Math.max(0.05, Math.min(0.99, decayed)) * 1000.0) / 1000.0;
    }

    /**
     * 根据单次作答结果更新掌握度后验概率 (向后兼容默认参数)
     */
    public double updateMastery(double currentPrior, boolean correct) {
        return updateMastery(currentPrior, correct, 0.0, 1, QuestionType.DEFAULT);
    }

    /**
     * 融合艾宾浩斯遗忘衰减与分题型参数的 BKT-Forget 后验更新
     */
    public double updateMastery(double currentPrior, boolean correct, double daysSinceLastPractice,
                                int attemptCount, QuestionType type) {
        QuestionType qt = type != null ? type : QuestionType.DEFAULT;
        double prior = applyForgettingDecay(currentPrior, daysSinceLastPractice, attemptCount);
        double pG = qt.pG;
        double pS = qt.pS;
        double pT = qt.pT;

        double posteriorGivenObs;
        if (correct) {
            double numerator = prior * (1.0 - pS);
            double denominator = numerator + ((1.0 - prior) * pG);
            posteriorGivenObs = denominator > 0.0 ? numerator / denominator : prior;
        } else {
            double numerator = prior * pS;
            double denominator = numerator + ((1.0 - prior) * (1.0 - pG));
            posteriorGivenObs = denominator > 0.0 ? numerator / denominator : prior;
        }

        double updatedMastery = posteriorGivenObs + ((1.0 - posteriorGivenObs) * pT);
        // BKT Degeneracy Defense：作答错误时，掌握度严禁反向暴涨
        if (!correct && updatedMastery >= prior) {
            updatedMastery = Math.min(prior * 0.85, posteriorGivenObs);
        }
        return Math.round(Math.max(0.0, Math.min(1.0, updatedMastery)) * 1000.0) / 1000.0;
    }

    /**
     * 判断当前知识点认知掌握状态
     */
    public String resolveStatus(double mastery) {
        if (mastery >= MASTERY_THRESHOLD) {
            return "MASTERED"; // 已精通
        } else if (mastery >= STRUGGLING_THRESHOLD) {
            return "PRACTICING"; // 练习强化中
        } else {
            return "STRUGGLING"; // 严重薄弱/断层
        }
    }
}
