package com.zhiwen.customer.service.support;

import java.time.Duration;
import java.time.LocalDateTime;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * 统一艾宾浩斯遗忘曲线与复习间隔计算服务。
 * 消除 StudyHubController 与 StudyMasteryController 双处公式与天数口径冲突。
 */
@Service
public class EbbinghausRetentionService {

    private static final int[] DEFAULT_CHECKPOINTS = {1, 2, 4, 7, 15, 30};

    @Value("${zhiwen.ebbinghaus.stability.mastered:16.0}")
    private double masteredBaseStability;

    @Value("${zhiwen.ebbinghaus.stability.familiar:4.2}")
    private double familiarBaseStability;

    @Value("${zhiwen.ebbinghaus.stability.unfamiliar:1.0}")
    private double unfamiliarBaseStability;

    @Value("${zhiwen.ebbinghaus.due-threshold-pct:60.0}")
    private double dueThresholdPct;

    public int[] getCheckpoints() {
        return DEFAULT_CHECKPOINTS;
    }

    public double getMasteredBaseStability() {
        return masteredBaseStability > 0 ? masteredBaseStability : 16.0;
    }

    public double getFamiliarBaseStability() {
        return familiarBaseStability > 0 ? familiarBaseStability : 4.2;
    }

    public double getUnfamiliarBaseStability() {
        return unfamiliarBaseStability > 0 ? unfamiliarBaseStability : 1.0;
    }

    public double getDueThresholdPct() {
        return dueThresholdPct > 0 ? dueThresholdPct : 60.0;
    }

    public double computeStabilityDays(String status, int markCount) {
        int safeCount = Math.max(1, markCount);
        int boostSteps = Math.min(Math.max(0, safeCount - 1), 6);
        if ("mastered".equals(status)) {
            return getMasteredBaseStability() * Math.pow(1.4, boostSteps);
        }
        if ("familiar".equals(status)) {
            return getFamiliarBaseStability() * Math.pow(1.35, boostSteps);
        }
        return getUnfamiliarBaseStability() * Math.pow(1.25, Math.min(boostSteps, 4));
    }

    public double computeRetentionPct(String status, int markCount, LocalDateTime lastMarked, LocalDateTime now) {
        if (lastMarked == null) {
            return 0.0;
        }
        LocalDateTime refNow = now != null ? now : LocalDateTime.now();
        double elapsedDays = Math.max(0L, Duration.between(lastMarked, refNow).toMinutes()) / 1440.0;
        double stability = computeStabilityDays(status, markCount);
        double pct = 100.0 * Math.exp(-elapsedDays / stability);
        return round1(Math.max(1.0, Math.min(100.0, pct)));
    }

    public double theoreticalRetentionPct(String status, int day) {
        double s = switch (status == null ? "unfamiliar" : status) {
            case "mastered" -> getMasteredBaseStability();
            case "familiar" -> getFamiliarBaseStability();
            default -> getUnfamiliarBaseStability();
        };
        return round1(100.0 * Math.exp(-Math.max(0, day) / s));
    }

    public LocalDateTime computeNextReviewTime(LocalDateTime now, String status, int markCount) {
        LocalDateTime base = now != null ? now : LocalDateTime.now();
        if ("unfamiliar".equals(status)) {
            return base.plusDays(DEFAULT_CHECKPOINTS[0]);
        }
        if ("familiar".equals(status)) {
            int idx = Math.min(3, 1 + Math.max(0, markCount - 1));
            return base.plusDays(DEFAULT_CHECKPOINTS[idx]);
        }
        int idx = Math.min(DEFAULT_CHECKPOINTS.length - 1, 3 + Math.max(0, markCount - 1));
        return base.plusDays(DEFAULT_CHECKPOINTS[idx]);
    }

    public boolean isDueForReview(String status, double elapsedDays, double retentionPct, LocalDateTime nextReviewAt, LocalDateTime now) {
        LocalDateTime refNow = now != null ? now : LocalDateTime.now();
        return (nextReviewAt != null && !nextReviewAt.isAfter(refNow))
                || ("unfamiliar".equals(status) && elapsedDays >= 0.5)
                || retentionPct < getDueThresholdPct();
    }

    private static double round1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }
}
