package com.zhiwen.customer.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhiwen.common.core.constant.HttpStatus;
import com.zhiwen.common.core.exception.ServiceException;
import com.zhiwen.common.core.web.controller.BaseController;
import com.zhiwen.common.core.web.domain.AjaxResult;
import com.zhiwen.common.core.web.page.TableDataInfo;
import com.zhiwen.common.security.annotation.RequiresLogin;
import com.zhiwen.common.security.utils.SecurityUtils;
import com.zhiwen.customer.domain.CustomerKnowledge;
import com.zhiwen.customer.domain.interview.InterviewExperience;
import com.zhiwen.customer.domain.interview.StudyMastery;
import com.zhiwen.customer.domain.interview.StudyMasteryLog;
import com.zhiwen.customer.mapper.CustomerKnowledgeMapper;
import com.zhiwen.customer.mapper.InterviewExperienceMapper;
import com.zhiwen.customer.mapper.StudyMasteryLogMapper;
import com.zhiwen.customer.mapper.StudyMasteryMapper;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.Data;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 面试题与面试经验掌握度标记、不可变历史时间线与艾宾浩斯遗忘曲线分析接口。
 */
@RestController
@RequestMapping("/mastery")
@RequiresLogin
public class StudyMasteryController extends BaseController {

    private static final Set<String> VALID_TYPES = Set.of("question", "experience");
    private static final Set<String> VALID_STATUSES = Set.of("mastered", "familiar", "unfamiliar");
    private static final int[] EBBINGHAUS_DAYS = {1, 2, 4, 7, 15, 30};
    private static final DateTimeFormatter DT_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final StudyMasteryMapper masteryMapper;
    private final StudyMasteryLogMapper logMapper;
    private final CustomerKnowledgeMapper knowledgeMapper;
    private final InterviewExperienceMapper experienceMapper;

    public StudyMasteryController(
            StudyMasteryMapper masteryMapper,
            StudyMasteryLogMapper logMapper,
            CustomerKnowledgeMapper knowledgeMapper,
            InterviewExperienceMapper experienceMapper) {
        this.masteryMapper = masteryMapper;
        this.logMapper = logMapper;
        this.knowledgeMapper = knowledgeMapper;
        this.experienceMapper = experienceMapper;
    }

    @Data
    public static class MarkRequest {
        private String targetType;
        private Long targetId;
        private String status;
        private String title;
        private String category;
    }

    @PostMapping("/mark")
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult mark(@RequestBody MarkRequest request) {
        Long userId = currentUserId();
        if (request == null || request.getTargetId() == null) {
            throw new ServiceException("目标条目ID不能为空");
        }
        String type = request.getTargetType() != null ? request.getTargetType().trim().toLowerCase() : "";
        String status = request.getStatus() != null ? request.getStatus().trim().toLowerCase() : "";
        if (!VALID_TYPES.contains(type)) {
            throw new ServiceException("不支持的目标类型：" + type);
        }
        if (!VALID_STATUSES.contains(status)) {
            throw new ServiceException("不支持的掌握度状态：" + status);
        }

        // 以数据库真实记录为准校验目标存在性并补齐快照标题与分类
        String resolvedTitle = safeTrim(request.getTitle(), 250);
        String resolvedCategory = safeTrim(request.getCategory(), 120);
        if ("question".equals(type)) {
            CustomerKnowledge q = knowledgeMapper.selectOne(new LambdaQueryWrapper<CustomerKnowledge>()
                    .select(CustomerKnowledge::getId, CustomerKnowledge::getQuestion, CustomerKnowledge::getCategory)
                    .eq(CustomerKnowledge::getId, request.getTargetId())
                    .eq(CustomerKnowledge::getDelFlag, 0));
            if (q == null) {
                throw new ServiceException("面试题不存在或已下架");
            }
            resolvedTitle = safeTrim(q.getQuestion(), 250);
            resolvedCategory = safeTrim(q.getCategory(), 120);
        } else {
            InterviewExperience exp = experienceMapper.selectOne(new LambdaQueryWrapper<InterviewExperience>()
                    .select(InterviewExperience::getId, InterviewExperience::getTitle,
                            InterviewExperience::getCompany, InterviewExperience::getDirection,
                            InterviewExperience::getSubTrack)
                    .eq(InterviewExperience::getId, request.getTargetId()));
            if (exp == null) {
                throw new ServiceException("面试经验不存在");
            }
            resolvedTitle = safeTrim(exp.getTitle(), 250);
            String dirKey = exp.getDirection() != null ? exp.getDirection().toLowerCase() : "";
            String dirLabel = switch (dirKey) {
                case "csharp" -> "C#";
                case "frontend" -> "前端";
                case "cpp" -> "C++";
                case "go" -> "Go";
                case "ai" -> "AI/算法";
                case "qa" -> "测开";
                case "embedded" -> "嵌入式";
                case "data" -> "大数据";
                case "ops" -> "运维/安全";
                case "mobile" -> "移动端";
                case "product" -> "产品/运营";
                case "java" -> "Java";
                default -> StringUtils.hasText(exp.getDirection()) ? exp.getDirection() : "综合";
            };
            String cat = dirLabel + (StringUtils.hasText(exp.getSubTrack()) ? " · " + exp.getSubTrack() : "");
            if (StringUtils.hasText(exp.getCompany()) && !"未标注公司".equals(exp.getCompany())) {
                cat = exp.getCompany() + " · " + cat;
            }
            resolvedCategory = safeTrim(cat, 120);
        }

        LocalDateTime now = LocalDateTime.now();
        StudyMastery existing = masteryMapper.selectOne(new LambdaQueryWrapper<StudyMastery>()
                .eq(StudyMastery::getUserId, userId)
                .eq(StudyMastery::getTargetType, type)
                .eq(StudyMastery::getTargetId, request.getTargetId()));

        String prevStatus = existing != null ? existing.getStatus() : null;
        int nextCount = existing != null ? ((existing.getMarkCount() != null ? existing.getMarkCount() : 0) + 1) : 1;
        LocalDateTime nextReviewAt = computeNextReviewTime(now, status, nextCount);

        if (existing == null) {
            existing = new StudyMastery();
            existing.setUserId(userId);
            existing.setTargetType(type);
            existing.setTargetId(request.getTargetId());
            existing.setTitle(resolvedTitle);
            existing.setCategory(resolvedCategory);
            existing.setStatus(status);
            existing.setMarkCount(nextCount);
            existing.setLastMarkedAt(now);
            existing.setNextReviewAt(nextReviewAt);
            existing.setCreateTime(now);
            existing.setUpdateTime(now);
            masteryMapper.insert(existing);
        } else {
            existing.setTitle(resolvedTitle);
            existing.setCategory(resolvedCategory);
            existing.setStatus(status);
            existing.setMarkCount(nextCount);
            existing.setLastMarkedAt(now);
            existing.setNextReviewAt(nextReviewAt);
            existing.setUpdateTime(now);
            masteryMapper.updateById(existing);
        }

        // 每次标记都追加一条不可变历史时间线记录
        StudyMasteryLog logRow = new StudyMasteryLog();
        logRow.setUserId(userId);
        logRow.setTargetType(type);
        logRow.setTargetId(request.getTargetId());
        logRow.setTitle(resolvedTitle);
        logRow.setCategory(resolvedCategory);
        logRow.setPrevStatus(prevStatus);
        logRow.setStatus(status);
        logRow.setMarkedAt(now);
        logMapper.insert(logRow);

        enrichMetrics(existing, now);
        return AjaxResult.success(existing);
    }

    @GetMapping("/map")
    public AjaxResult mapByIds(
            @RequestParam String targetType,
            @RequestParam(required = false) String ids) {
        Long userId = currentUserId();
        String type = targetType != null ? targetType.trim().toLowerCase() : "";
        if (!VALID_TYPES.contains(type) || !StringUtils.hasText(ids)) {
            return AjaxResult.success(Collections.emptyMap());
        }
        List<Long> idList = new ArrayList<>();
        for (String part : ids.split(",")) {
            String trimmed = part.trim();
            if (trimmed.isEmpty()) continue;
            try {
                idList.add(Long.parseLong(trimmed));
            } catch (NumberFormatException ignored) {}
            if (idList.size() >= 100) break;
        }
        if (idList.isEmpty()) {
            return AjaxResult.success(Collections.emptyMap());
        }

        LocalDateTime now = LocalDateTime.now();
        List<StudyMastery> rows = masteryMapper.selectList(new LambdaQueryWrapper<StudyMastery>()
                .eq(StudyMastery::getUserId, userId)
                .eq(StudyMastery::getTargetType, type)
                .in(StudyMastery::getTargetId, idList));

        Map<String, Object> result = new LinkedHashMap<>();
        for (StudyMastery row : rows) {
            enrichMetrics(row, now);
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("status", row.getStatus());
            entry.put("markCount", row.getMarkCount());
            entry.put("lastMarkedAt", row.getLastMarkedAt() != null ? row.getLastMarkedAt().format(DT_FMT) : null);
            entry.put("nextReviewAt", row.getNextReviewAt() != null ? row.getNextReviewAt().format(DT_FMT) : null);
            entry.put("retentionPct", row.getRetentionPct());
            entry.put("dueForReview", row.getDueForReview());
            result.put(String.valueOf(row.getTargetId()), entry);
        }
        return AjaxResult.success(result);
    }

    @GetMapping("/list")
    public TableDataInfo list(
            @RequestParam(required = false) String targetType,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "15") long pageSize) {
        Long userId = currentUserId();
        long safePage = Math.max(1L, pageNum);
        long safeSize = Math.min(50L, Math.max(1L, pageSize));

        LambdaQueryWrapper<StudyMastery> wrapper = new LambdaQueryWrapper<StudyMastery>()
                .eq(StudyMastery::getUserId, userId);
        if (StringUtils.hasText(targetType) && VALID_TYPES.contains(targetType.trim().toLowerCase())) {
            wrapper.eq(StudyMastery::getTargetType, targetType.trim().toLowerCase());
        }
        if (StringUtils.hasText(status) && VALID_STATUSES.contains(status.trim().toLowerCase())) {
            wrapper.eq(StudyMastery::getStatus, status.trim().toLowerCase());
        }
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            wrapper.and(w -> w.like(StudyMastery::getTitle, kw).or().like(StudyMastery::getCategory, kw));
        }
        wrapper.orderByDesc(StudyMastery::getLastMarkedAt)
                .orderByDesc(StudyMastery::getId);

        LocalDateTime now = LocalDateTime.now();
        IPage<StudyMastery> pageData = masteryMapper.selectPage(new Page<>(safePage, safeSize), wrapper);
        if (pageData.getRecords() != null) {
            for (StudyMastery row : pageData.getRecords()) {
                enrichMetrics(row, now);
            }
        }
        return toTableDataInfo(pageData);
    }

    @GetMapping("/history")
    public TableDataInfo history(
            @RequestParam(required = false) String targetType,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "20") long pageSize) {
        Long userId = currentUserId();
        long safePage = Math.max(1L, pageNum);
        long safeSize = Math.min(50L, Math.max(1L, pageSize));

        LambdaQueryWrapper<StudyMasteryLog> wrapper = new LambdaQueryWrapper<StudyMasteryLog>()
                .eq(StudyMasteryLog::getUserId, userId);
        if (StringUtils.hasText(targetType) && VALID_TYPES.contains(targetType.trim().toLowerCase())) {
            wrapper.eq(StudyMasteryLog::getTargetType, targetType.trim().toLowerCase());
        }
        if (StringUtils.hasText(status) && VALID_STATUSES.contains(status.trim().toLowerCase())) {
            wrapper.eq(StudyMasteryLog::getStatus, status.trim().toLowerCase());
        }
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            wrapper.and(w -> w.like(StudyMasteryLog::getTitle, kw).or().like(StudyMasteryLog::getCategory, kw));
        }
        wrapper.orderByDesc(StudyMasteryLog::getMarkedAt)
                .orderByDesc(StudyMasteryLog::getId);

        IPage<StudyMasteryLog> pageData = logMapper.selectPage(new Page<>(safePage, safeSize), wrapper);
        return toTableDataInfo(pageData);
    }

    @GetMapping("/item-history")
    public AjaxResult itemHistory(
            @RequestParam String targetType,
            @RequestParam Long targetId) {
        Long userId = currentUserId();
        String type = targetType != null ? targetType.trim().toLowerCase() : "";
        if (!VALID_TYPES.contains(type) || targetId == null) {
            return AjaxResult.success(Collections.emptyList());
        }
        List<StudyMasteryLog> logs = logMapper.selectList(new LambdaQueryWrapper<StudyMasteryLog>()
                .eq(StudyMasteryLog::getUserId, userId)
                .eq(StudyMasteryLog::getTargetType, type)
                .eq(StudyMasteryLog::getTargetId, targetId)
                .orderByDesc(StudyMasteryLog::getMarkedAt)
                .orderByDesc(StudyMasteryLog::getId)
                .last("LIMIT 50"));
        return AjaxResult.success(logs);
    }

    @GetMapping("/analytics")
    public AjaxResult analytics(@RequestParam(required = false) String targetType) {
        Long userId = currentUserId();
        LambdaQueryWrapper<StudyMastery> wrapper = new LambdaQueryWrapper<StudyMastery>()
                .eq(StudyMastery::getUserId, userId);
        if (StringUtils.hasText(targetType) && VALID_TYPES.contains(targetType.trim().toLowerCase())) {
            wrapper.eq(StudyMastery::getTargetType, targetType.trim().toLowerCase());
        }
        List<StudyMastery> all = masteryMapper.selectList(wrapper);
        long totalLogs = logMapper.selectCount(new LambdaQueryWrapper<StudyMasteryLog>()
                .eq(StudyMasteryLog::getUserId, userId));

        LocalDateTime now = LocalDateTime.now();
        int mastered = 0;
        int familiar = 0;
        int unfamiliar = 0;
        int dueCount = 0;
        int qCount = 0;
        int expCount = 0;
        double retentionSum = 0.0;

        Map<String, List<StudyMastery>> byCategory = new LinkedHashMap<>();
        for (StudyMastery row : all) {
            enrichMetrics(row, now);
            if ("mastered".equals(row.getStatus())) mastered++;
            else if ("familiar".equals(row.getStatus())) familiar++;
            else unfamiliar++;

            if (Boolean.TRUE.equals(row.getDueForReview())) dueCount++;
            if ("question".equals(row.getTargetType())) qCount++;
            else expCount++;
            retentionSum += row.getRetentionPct();

            String cat = StringUtils.hasText(row.getCategory()) ? row.getCategory() : "未分类";
            byCategory.computeIfAbsent(cat, k -> new ArrayList<>()).add(row);
        }

        double avgRetention = all.isEmpty() ? 0.0 : round1(retentionSum / all.size());

        // 优先复习队列（按保持率由低到高）
        List<StudyMastery> dueList = all.stream()
                .sorted(Comparator.comparingDouble((StudyMastery r) -> r.getRetentionPct() != null ? r.getRetentionPct() : 0.0)
                        .thenComparing(r -> r.getNextReviewAt() != null ? r.getNextReviewAt() : now))
                .limit(15)
                .collect(Collectors.toList());

        // 绘制在艾宾浩斯遗忘曲线上的真实条目散点（最多 60 个）
        List<Map<String, Object>> plottedPoints = all.stream()
                .sorted(Comparator.comparingDouble((StudyMastery r) -> r.getRetentionPct() != null ? r.getRetentionPct() : 0.0))
                .limit(60)
                .map(r -> {
                    Map<String, Object> pt = new LinkedHashMap<>();
                    pt.put("id", String.valueOf(r.getTargetId()));
                    pt.put("targetType", r.getTargetType());
                    pt.put("title", r.getTitle());
                    pt.put("category", r.getCategory());
                    pt.put("status", r.getStatus());
                    pt.put("markCount", r.getMarkCount());
                    pt.put("elapsedDays", Math.min(30.0, r.getElapsedDays()));
                    pt.put("rawElapsedDays", r.getElapsedDays());
                    pt.put("retentionPct", r.getRetentionPct());
                    pt.put("lastMarkedAt", r.getLastMarkedAt() != null ? r.getLastMarkedAt().format(DT_FMT) : null);
                    pt.put("nextReviewAt", r.getNextReviewAt() != null ? r.getNextReviewAt().format(DT_FMT) : null);
                    pt.put("dueForReview", r.getDueForReview());
                    return pt;
                })
                .collect(Collectors.toList());

        // 经典艾宾浩斯 0~30 天理论保持率曲线点位
        int[] sampleDays = {0, 1, 2, 4, 7, 10, 15, 21, 30};
        List<Map<String, Object>> curveNodes = new ArrayList<>();
        for (int d : sampleDays) {
            Map<String, Object> node = new LinkedHashMap<>();
            node.put("day", d);
            node.put("unfamiliar", round1(100.0 * Math.exp(-d / 1.0)));
            node.put("familiar", round1(100.0 * Math.exp(-d / 4.2)));
            node.put("mastered", round1(100.0 * Math.exp(-d / 16.0)));
            curveNodes.add(node);
        }

        // 薄弱分类排行（按平均记忆保持率从低到高）
        List<Map<String, Object>> categoryWeakness = byCategory.entrySet().stream()
                .map(e -> {
                    List<StudyMastery> grp = e.getValue();
                    double avg = grp.stream().mapToDouble(r -> r.getRetentionPct() != null ? r.getRetentionPct() : 0.0).average().orElse(0.0);
                    long unf = grp.stream().filter(r -> "unfamiliar".equals(r.getStatus())).count();
                    long fam = grp.stream().filter(r -> "familiar".equals(r.getStatus())).count();
                    long mas = grp.stream().filter(r -> "mastered".equals(r.getStatus())).count();
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("category", e.getKey());
                    m.put("count", grp.size());
                    m.put("avgRetentionPct", round1(avg));
                    m.put("unfamiliarCount", unf);
                    m.put("familiarCount", fam);
                    m.put("masteredCount", mas);
                    return m;
                })
                .sorted(Comparator.comparingDouble((Map<String, Object> m) -> (Double) m.get("avgRetentionPct"))
                        .thenComparingLong(m -> -((Long) m.get("unfamiliarCount"))))
                .limit(10)
                .collect(Collectors.toList());

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total", all.size());
        result.put("totalHistoryLogs", totalLogs);
        result.put("masteredCount", mastered);
        result.put("familiarCount", familiar);
        result.put("unfamiliarCount", unfamiliar);
        result.put("dueCount", dueCount);
        result.put("questionCount", qCount);
        result.put("experienceCount", expCount);
        result.put("avgRetentionPct", avgRetention);
        result.put("checkpoints", EBBINGHAUS_DAYS);
        result.put("curveNodes", curveNodes);
        result.put("plottedPoints", plottedPoints);
        result.put("dueList", dueList);
        result.put("categoryWeakness", categoryWeakness);
        return AjaxResult.success(result);
    }

    private void enrichMetrics(StudyMastery row, LocalDateTime now) {
        LocalDateTime last = row.getLastMarkedAt() != null ? row.getLastMarkedAt() : now;
        long minutes = Math.max(0L, Duration.between(last, now).toMinutes());
        double elapsedDays = minutes / 1440.0;
        int count = Math.max(1, row.getMarkCount() != null ? row.getMarkCount() : 1);
        double stability = computeStabilityDays(row.getStatus(), count);
        double retention = Math.max(1.0, Math.min(100.0, 100.0 * Math.exp(-elapsedDays / stability)));
        boolean due = (row.getNextReviewAt() != null && !row.getNextReviewAt().isAfter(now))
                || "unfamiliar".equals(row.getStatus()) && elapsedDays >= 0.5
                || retention < 60.0;
        row.setElapsedDays(round2(elapsedDays));
        row.setStabilityDays(round1(stability));
        row.setRetentionPct(round1(retention));
        row.setDueForReview(due);
    }

    private double computeStabilityDays(String status, int markCount) {
        int boostSteps = Math.min(Math.max(0, markCount - 1), 6);
        if ("mastered".equals(status)) {
            return 16.0 * Math.pow(1.4, boostSteps);
        }
        if ("familiar".equals(status)) {
            return 4.2 * Math.pow(1.35, boostSteps);
        }
        return 1.0 * Math.pow(1.25, Math.min(boostSteps, 4));
    }

    private LocalDateTime computeNextReviewTime(LocalDateTime now, String status, int markCount) {
        int idx;
        if ("unfamiliar".equals(status)) {
            idx = 0; // 1 天内复盘
        } else if ("familiar".equals(status)) {
            idx = Math.min(3, 1 + Math.max(0, markCount - 1)); // 2 / 4 / 7 天
        } else {
            idx = Math.min(EBBINGHAUS_DAYS.length - 1, 3 + Math.max(0, markCount - 1)); // 7 / 15 / 30 天
        }
        return now.plusDays(EBBINGHAUS_DAYS[idx]);
    }

    private Long currentUserId() {
        Long userId = SecurityUtils.getUserId();
        if (userId == null) {
            throw new ServiceException("请先登录后再标记掌握度");
        }
        return userId;
    }

    private TableDataInfo toTableDataInfo(IPage<?> pageData) {
        TableDataInfo rsp = new TableDataInfo();
        rsp.setCode(HttpStatus.SUCCESS);
        rsp.setMsg("查询成功");
        rsp.setRows(pageData.getRecords());
        rsp.setTotal(pageData.getTotal());
        return rsp;
    }

    private String safeTrim(String s, int maxLen) {
        if (s == null) return "";
        String t = s.trim();
        return t.length() > maxLen ? t.substring(0, maxLen) : t;
    }

    private double round1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }

    private double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }
}
