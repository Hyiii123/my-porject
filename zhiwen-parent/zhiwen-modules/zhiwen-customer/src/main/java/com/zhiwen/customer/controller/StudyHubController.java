package com.zhiwen.customer.controller;

import com.zhiwen.common.core.exception.ServiceException;
import com.zhiwen.common.core.web.controller.BaseController;
import com.zhiwen.common.core.web.domain.AjaxResult;
import com.zhiwen.common.security.annotation.RequiresLogin;
import com.zhiwen.common.security.utils.SecurityUtils;
import com.zhiwen.customer.service.support.CustomerAiHelper;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 学员学习闭环中枢：今日待复习任务、主动通知提醒、统一错题本/翻转闪卡、AI配额查询与隐私合规中心。
 */
@RestController
@RequestMapping("/study-hub")
@RequiresLogin
public class StudyHubController extends BaseController {

    private static final DateTimeFormatter DT_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @org.springframework.beans.factory.annotation.Value("${interview.recording.dir:/app/recordings}")
    private String recordingDir;

    private final JdbcTemplate jdbcTemplate;
    private final CustomerAiHelper aiHelper;

    public StudyHubController(JdbcTemplate jdbcTemplate, CustomerAiHelper aiHelper) {
        this.jdbcTemplate = jdbcTemplate;
        this.aiHelper = aiHelper;
    }

    private Long uid() {
        Long id = SecurityUtils.getUserId();
        if (id == null || id <= 0) {
            throw new ServiceException("请先登录");
        }
        return id;
    }

    private String uname() {
        String n = SecurityUtils.getUsername();
        return StringUtils.hasText(n) ? n : "学员";
    }

    private static LocalDateTime toLdt(Object val) {
        if (val == null) return null;
        if (val instanceof LocalDateTime ldt) return ldt;
        if (val instanceof Timestamp ts) return ts.toLocalDateTime();
        try { return LocalDateTime.parse(String.valueOf(val).replace(' ', 'T')); } catch (Exception e) { return null; }
    }

    private static double computeRetention(String status, int markCount, LocalDateTime lastMarked) {
        if (lastMarked == null) return 0;
        double baseS = switch (status == null ? "unfamiliar" : status) {
            case "mastered" -> 12.0;
            case "familiar" -> 5.0;
            default -> 1.5;
        };
        double stability = baseS * (1.0 + 0.35 * Math.min(markCount, 12));
        double days = Math.max(0.0, Duration.between(lastMarked, LocalDateTime.now()).toMinutes() / 1440.0);
        return Math.round(1000.0 * Math.exp(-days / stability)) / 10.0;
    }

    /** 今日待复习清单（跌破 60% 或到期未复习） */
    @GetMapping("/due-reviews")
    public AjaxResult dueReviews() {
        Long userId = uid();
        List<Map<String, Object>> masteryRows = jdbcTemplate.queryForList(
                "SELECT id, target_type, target_id, title, category, status, mark_count, last_marked_at, next_review_at "
                        + "FROM cs_study_mastery WHERE user_id = ? ORDER BY next_review_at ASC LIMIT 200",
                userId);
        List<Map<String, Object>> dueItems = new ArrayList<>();
        LocalDateTime now = LocalDateTime.now();
        for (Map<String, Object> r : masteryRows) {
            String status = String.valueOf(r.get("status"));
            int cnt = r.get("mark_count") != null ? ((Number) r.get("mark_count")).intValue() : 1;
            LocalDateTime lm = toLdt(r.get("last_marked_at"));
            LocalDateTime nr = toLdt(r.get("next_review_at"));
            double retention = computeRetention(status, cnt, lm);
            boolean overdue = nr == null || !nr.isAfter(now);
            if (retention < 60.0 || overdue || "unfamiliar".equals(status)) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("id", r.get("id"));
                item.put("targetType", r.get("target_type"));
                item.put("targetId", r.get("target_id"));
                item.put("title", r.get("title"));
                item.put("category", r.get("category"));
                item.put("status", status);
                item.put("markCount", cnt);
                item.put("retention", retention);
                item.put("overdue", overdue);
                item.put("lastMarkedAt", lm != null ? lm.format(DT_FMT) : "");
                item.put("nextReviewAt", nr != null ? nr.format(DT_FMT) : "");
                dueItems.add(item);
            }
        }
        dueItems.sort((a, b) -> Double.compare(((Number) a.get("retention")).doubleValue(), ((Number) b.get("retention")).doubleValue()));

        Integer mistakeDue = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM cs_mistake_item WHERE user_id = ? AND (mastery_status <> 'mastered' OR next_review_at <= NOW())",
                Integer.class, userId);
        Integer unreadNotifs = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM cs_user_notification WHERE user_id = ? AND is_read = 0",
                Integer.class, userId);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("dueCount", dueItems.size());
        data.put("mistakeDueCount", mistakeDue != null ? mistakeDue : 0);
        data.put("unreadNotifications", unreadNotifs != null ? unreadNotifs : 0);
        data.put("items", dueItems.size() > 30 ? dueItems.subList(0, 30) : dueItems);
        return success(data);
    }

    /** 主动生成今日复习站内信提醒 */
    @PostMapping("/remind-now")
    public AjaxResult remindNow() {
        Long userId = uid();
        Integer dueMastery = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM cs_study_mastery WHERE user_id = ? AND (status = 'unfamiliar' OR next_review_at <= NOW())",
                Integer.class, userId);
        Integer dueMistakes = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM cs_mistake_item WHERE user_id = ? AND (mastery_status = 'unfamiliar' OR next_review_at <= NOW())",
                Integer.class, userId);
        int dm = dueMastery != null ? dueMastery : 0;
        int dk = dueMistakes != null ? dueMistakes : 0;
        String title = (dm + dk) > 0
                ? "今日艾宾浩斯复习提醒：" + (dm + dk) + " 项待巩固"
                : "今日复习清零：记忆曲线状态良好";
        String content = (dm + dk) > 0
                ? "你有 " + dm + " 道题库/面经条目、" + dk + " 张错题闪卡进入记忆衰减窗口（保持率逼近 60% 阈值），建议立即前往「错题与闪卡」或「复习曲线」完成 10 分钟速刷。"
                : "当前暂无逾期复习项，建议去「编程训练场」或「2026 面试经验」继续推进新考点。";
        jdbcTemplate.update(
                "INSERT INTO cs_user_notification (user_id, category, title, content, link_path, is_read) VALUES (?, 'review', ?, ?, '/personal/main/mistakeBook', 0)",
                userId, title, content);
        return AjaxResult.success("已推送复习提醒至站内消息", Map.of("title", title, "content", content, "dueTotal", dm + dk));
    }

    @GetMapping("/notifications")
    public AjaxResult notifications(@RequestParam(defaultValue = "20") int limit) {
        Long userId = uid();
        int cap = Math.max(1, Math.min(limit, 100));
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT id, category, title, content, link_path AS linkPath, is_read AS isRead, "
                        + "DATE_FORMAT(create_time, '%Y-%m-%d %H:%i:%s') AS createTime "
                        + "FROM cs_user_notification WHERE user_id = ? ORDER BY id DESC LIMIT ?",
                userId, cap);
        Integer unread = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM cs_user_notification WHERE user_id = ? AND is_read = 0",
                Integer.class, userId);
        return success(Map.of("list", rows, "unreadCount", unread != null ? unread : 0));
    }

    @PostMapping("/notifications/read")
    public AjaxResult markNotificationRead(@RequestBody Map<String, Object> body) {
        Long userId = uid();
        if (body != null && body.get("id") != null) {
            jdbcTemplate.update("UPDATE cs_user_notification SET is_read = 1 WHERE id = ? AND user_id = ?",
                    Long.valueOf(String.valueOf(body.get("id"))), userId);
        }
        return success();
    }

    @PostMapping("/notifications/read-all")
    public AjaxResult markAllRead() {
        jdbcTemplate.update("UPDATE cs_user_notification SET is_read = 1 WHERE user_id = ? AND is_read = 0", uid());
        return success();
    }

    /** 统一错题本列表 */
    @GetMapping("/mistakes")
    public AjaxResult listMistakes(
            @RequestParam(required = false) String sourceType,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword) {
        Long userId = uid();
        StringBuilder sql = new StringBuilder(
                "SELECT id, source_type AS sourceType, source_id AS sourceId, category, "
                        + "question_text AS questionText, answer_text AS answerText, user_note AS userNote, "
                        + "mastery_status AS masteryStatus, review_count AS reviewCount, "
                        + "DATE_FORMAT(last_reviewed_at, '%Y-%m-%d %H:%i:%s') AS lastReviewedAt, "
                        + "DATE_FORMAT(next_review_at, '%Y-%m-%d %H:%i:%s') AS nextReviewAt, "
                        + "DATE_FORMAT(create_time, '%Y-%m-%d %H:%i:%s') AS createTime "
                        + "FROM cs_mistake_item WHERE user_id = ? ");
        List<Object> args = new ArrayList<>();
        args.add(userId);
        if (StringUtils.hasText(sourceType)) {
            sql.append("AND source_type = ? ");
            args.add(sourceType.trim());
        }
        if (StringUtils.hasText(status)) {
            sql.append("AND mastery_status = ? ");
            args.add(status.trim());
        }
        if (StringUtils.hasText(keyword)) {
            sql.append("AND (question_text LIKE ? OR category LIKE ?) ");
            String kw = "%" + keyword.trim() + "%";
            args.add(kw);
            args.add(kw);
        }
        sql.append("ORDER BY CASE WHEN mastery_status='unfamiliar' THEN 0 WHEN mastery_status='familiar' THEN 1 ELSE 2 END, next_review_at ASC, id DESC LIMIT 200");
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql.toString(), args.toArray());
        return success(Map.of("list", rows, "total", rows.size()));
    }

    @PostMapping("/mistakes")
    public AjaxResult addMistake(@RequestBody Map<String, Object> body) {
        Long userId = uid();
        String sourceType = body.get("sourceType") != null ? String.valueOf(body.get("sourceType")).trim() : "question";
        Long sourceId = body.get("sourceId") != null ? Long.valueOf(String.valueOf(body.get("sourceId"))) : null;
        String category = body.get("category") != null ? String.valueOf(body.get("category")).trim() : "通用考点";
        String questionText = body.get("questionText") != null ? String.valueOf(body.get("questionText")).trim() : "";
        String answerText = body.get("answerText") != null ? String.valueOf(body.get("answerText")).trim() : "";
        String userNote = body.get("userNote") != null ? String.valueOf(body.get("userNote")).trim() : "";
        if (!StringUtils.hasText(questionText)) {
            throw new ServiceException("错题内容不能为空");
        }
        if (sourceId != null) {
            jdbcTemplate.update(
                    "INSERT INTO cs_mistake_item (user_id, source_type, source_id, category, question_text, answer_text, user_note, mastery_status, next_review_at) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?, 'unfamiliar', NOW()) "
                            + "ON DUPLICATE KEY UPDATE category=VALUES(category), question_text=VALUES(question_text), answer_text=IF(VALUES(answer_text)<>'', VALUES(answer_text), answer_text), user_note=IF(VALUES(user_note)<>'', VALUES(user_note), user_note)",
                    userId, sourceType, sourceId, truncate(category, 120), questionText, answerText, userNote);
        } else {
            jdbcTemplate.update(
                    "INSERT INTO cs_mistake_item (user_id, source_type, source_id, category, question_text, answer_text, user_note, mastery_status, next_review_at) "
                            + "VALUES (?, ?, NULL, ?, ?, ?, ?, 'unfamiliar', NOW())",
                    userId, sourceType, truncate(category, 120), questionText, answerText, userNote);
        }
        return AjaxResult.success("已加入错题本");
    }

    /** 闪卡复习回写：同步更新错题表 + 艾宾浩斯掌握度历史 */
    @PostMapping("/mistakes/{id}/review")
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult reviewMistake(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        Long userId = uid();
        String status = body != null && body.get("status") != null ? String.valueOf(body.get("status")).trim().toLowerCase() : "familiar";
        if (!List.of("mastered", "familiar", "unfamiliar").contains(status)) {
            throw new ServiceException("无效的掌握度状态");
        }
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT id, source_type, source_id, category, question_text, mastery_status, review_count FROM cs_mistake_item WHERE id = ? AND user_id = ?",
                id, userId);
        if (rows.isEmpty()) {
            throw new ServiceException("错题记录不存在");
        }
        Map<String, Object> item = rows.get(0);
        int nextDays = switch (status) {
            case "mastered" -> Math.min(30, 4 + ((Number) item.get("review_count")).intValue() * 3);
            case "familiar" -> 2;
            default -> 1;
        };
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime nextReview = "unfamiliar".equals(status) ? now.plusHours(12) : now.plusDays(nextDays);
        String userNote = body != null && body.get("userNote") != null ? String.valueOf(body.get("userNote")) : null;
        if (userNote != null) {
            jdbcTemplate.update(
                    "UPDATE cs_mistake_item SET mastery_status = ?, review_count = review_count + 1, last_reviewed_at = ?, next_review_at = ?, user_note = ? WHERE id = ? AND user_id = ?",
                    status, Timestamp.valueOf(now), Timestamp.valueOf(nextReview), userNote, id, userId);
        } else {
            jdbcTemplate.update(
                    "UPDATE cs_mistake_item SET mastery_status = ?, review_count = review_count + 1, last_reviewed_at = ?, next_review_at = ? WHERE id = ? AND user_id = ?",
                    status, Timestamp.valueOf(now), Timestamp.valueOf(nextReview), id, userId);
        }

        // 若来源是 question 或 experience，联动同步 cs_study_mastery 和不可变历史日志
        String srcType = String.valueOf(item.get("source_type"));
        Object srcIdObj = item.get("source_id");
        if (srcIdObj != null && ("question".equals(srcType) || "experience".equals(srcType))) {
            Long srcId = ((Number) srcIdObj).longValue();
            String title = truncate(String.valueOf(item.get("question_text")), 240);
            String category = truncate(String.valueOf(item.get("category")), 120);
            List<Map<String, Object>> prev = jdbcTemplate.queryForList(
                    "SELECT status FROM cs_study_mastery WHERE user_id = ? AND target_type = ? AND target_id = ?",
                    userId, srcType, srcId);
            String prevStatus = prev.isEmpty() ? null : String.valueOf(prev.get(0).get("status"));
            jdbcTemplate.update(
                    "INSERT INTO cs_study_mastery (user_id, target_type, target_id, title, category, status, mark_count, last_marked_at, next_review_at) "
                            + "VALUES (?, ?, ?, ?, ?, ?, 1, ?, ?) "
                            + "ON DUPLICATE KEY UPDATE status=VALUES(status), mark_count=mark_count+1, last_marked_at=VALUES(last_marked_at), next_review_at=VALUES(next_review_at)",
                    userId, srcType, srcId, title, category, status, Timestamp.valueOf(now), Timestamp.valueOf(nextReview));
            jdbcTemplate.update(
                    "INSERT INTO cs_study_mastery_log (user_id, target_type, target_id, title, category, prev_status, status, marked_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                    userId, srcType, srcId, title, category, prevStatus, status, Timestamp.valueOf(now));
        }
        return AjaxResult.success("已记录复习结果", Map.of("status", status, "nextReviewAt", nextReview.format(DT_FMT)));
    }

    @DeleteMapping("/mistakes/{id}")
    public AjaxResult deleteMistake(@PathVariable Long id) {
        jdbcTemplate.update("DELETE FROM cs_mistake_item WHERE id = ? AND user_id = ?", id, uid());
        return success();
    }

    /** 一键将「不熟悉」的题库/面经及面试低分追问同步至错题本 */
    @PostMapping("/mistakes/sync-from-mastery")
    public AjaxResult syncFromMastery() {
        Long userId = uid();
        int imported = 0;
        List<Map<String, Object>> mRows = jdbcTemplate.queryForList(
                "SELECT target_type, target_id, title, category FROM cs_study_mastery WHERE user_id = ? AND status = 'unfamiliar'",
                userId);
        for (Map<String, Object> m : mRows) {
            String t = String.valueOf(m.get("target_type"));
            Long tid = ((Number) m.get("target_id")).longValue();
            String ans = "";
            if ("question".equals(t)) {
                List<Map<String, Object>> q = jdbcTemplate.queryForList("SELECT answer FROM cs_knowledge WHERE id = ?", tid);
                if (!q.isEmpty() && q.get(0).get("answer") != null) ans = String.valueOf(q.get(0).get("answer"));
            } else {
                List<Map<String, Object>> e = jdbcTemplate.queryForList("SELECT summary FROM cs_interview_experience WHERE id = ?", tid);
                if (!e.isEmpty() && e.get(0).get("summary") != null) ans = String.valueOf(e.get(0).get("summary"));
            }
            imported += jdbcTemplate.update(
                    "INSERT IGNORE INTO cs_mistake_item (user_id, source_type, source_id, category, question_text, answer_text, mastery_status, next_review_at) "
                            + "VALUES (?, ?, ?, ?, ?, ?, 'unfamiliar', NOW())",
                    userId, t, tid, truncate(String.valueOf(m.get("category")), 120), String.valueOf(m.get("title")), truncate(ans, 4000));
        }

        // 同步模拟面试低分轮次 (turn_score < 70)
        List<Map<String, Object>> turnRows = jdbcTemplate.queryForList(
                "SELECT t.id, t.dimension, t.question, t.standard_reference, t.ai_feedback "
                        + "FROM cs_interview_turn t JOIN cs_interview_session s ON s.id = t.session_id "
                        + "WHERE s.user_id = ? AND t.turn_score IS NOT NULL AND t.turn_score < 70 ORDER BY t.id DESC LIMIT 50",
                userId);
        for (Map<String, Object> t : turnRows) {
            String ans = (t.get("standard_reference") != null ? "参考要点：" + t.get("standard_reference") : "")
                    + (t.get("ai_feedback") != null ? "\n考官反馈：" + t.get("ai_feedback") : "");
            imported += jdbcTemplate.update(
                    "INSERT IGNORE INTO cs_mistake_item (user_id, source_type, source_id, category, question_text, answer_text, mastery_status, next_review_at) "
                            + "VALUES (?, 'interview', ?, ?, ?, ?, 'unfamiliar', NOW())",
                    userId, ((Number) t.get("id")).longValue(), truncate(String.valueOf(t.get("dimension")), 120),
                    String.valueOf(t.get("question")), truncate(ans.trim(), 4000));
        }
        return AjaxResult.success("同步完成，新增 " + imported + " 张错题闪卡", Map.of("imported", imported));
    }

    /** 当前用户 AI 每日配额概览 */
    @GetMapping("/quotas")
    public AjaxResult myQuotas() {
        return success(aiHelper.getQuotaSummary(uid()));
    }

    /** 隐私授权登记 */
    @PostMapping("/consent")
    public AjaxResult recordConsent(@RequestBody Map<String, Object> body) {
        Long userId = uid();
        String type = body != null && body.get("consentType") != null ? String.valueOf(body.get("consentType")).trim() : "ai_processing";
        String action = body != null && body.get("action") != null ? String.valueOf(body.get("action")).trim() : "granted";
        String detail = body != null && body.get("detail") != null ? String.valueOf(body.get("detail")).trim() : "用户主动确认隐私协议";
        jdbcTemplate.update(
                "INSERT INTO cs_user_consent_log (user_id, user_name, consent_type, consent_version, action, detail) VALUES (?, ?, ?, 'v1.0', ?, ?)",
                userId, uname(), truncate(type, 32), truncate(action, 16), truncate(detail, 250));
        return success(Map.of("consentType", type, "action", action));
    }

    @GetMapping("/consent/my")
    public AjaxResult myConsents() {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT id, consent_type AS consentType, consent_version AS consentVersion, action, detail, "
                        + "DATE_FORMAT(create_time, '%Y-%m-%d %H:%i:%s') AS createTime "
                        + "FROM cs_user_consent_log WHERE user_id = ? ORDER BY id DESC LIMIT 50",
                uid());
        return success(rows);
    }

    /** 一键彻底删除个人敏感数据（简历/模拟录音/面试宝典/自定义知识题库，物理文件延至事务提交后删除） */
    @DeleteMapping("/privacy/erase")
    @Transactional(rollbackFor = Exception.class)
    public AjaxResult eraseSensitiveData(@RequestParam(defaultValue = "all") String scope) {
        Long userId = uid();
        int resumes = 0;
        int recordings = 0;
        int sessions = 0;
        int bibleRecords = 0;
        int banks = 0;
        List<Path> filesToDelete = new java.util.ArrayList<>();
        Path recRoot = Paths.get(recordingDir).toAbsolutePath().normalize();
        Path bibleRoot = recRoot.resolve("bible").normalize();

        if ("resume".equals(scope) || "all".equals(scope)) {
            resumes = jdbcTemplate.update("DELETE FROM cs_user_resume WHERE user_id = ?", userId);
        }
        if ("recordings".equals(scope) || "all".equals(scope)) {
            List<Map<String, Object>> recs = jdbcTemplate.queryForList(
                    "SELECT r.id, r.file_name FROM cs_interview_recording r WHERE r.user_id = ?", userId);
            for (Map<String, Object> r : recs) {
                Object fn = r.get("file_name");
                if (fn != null) {
                    Path p = recRoot.resolve(String.valueOf(fn)).normalize();
                    if (p.startsWith(recRoot)) filesToDelete.add(p);
                }
            }
            recordings = jdbcTemplate.update("DELETE FROM cs_interview_recording WHERE user_id = ?", userId);
        }
        if ("all".equals(scope)) {
            List<Long> sids = jdbcTemplate.queryForList("SELECT id FROM cs_interview_session WHERE user_id = ?", Long.class, userId);
            for (Long sid : sids) {
                jdbcTemplate.update("DELETE FROM cs_interview_turn WHERE session_id = ?", sid);
                jdbcTemplate.update("DELETE FROM cs_interview_code WHERE session_id = ?", sid);
                jdbcTemplate.update("DELETE FROM cs_interview_report WHERE session_id = ?", sid);
            }
            sessions = jdbcTemplate.update("DELETE FROM cs_interview_session WHERE user_id = ?", userId);
            // 同步彻底清理面试宝典记录及 /bible 音频
            try {
                List<Map<String, Object>> bRecs = jdbcTemplate.queryForList(
                        "SELECT id, audio_file_name FROM cs_interview_bible_record WHERE user_id = ?", userId);
                for (Map<String, Object> br : bRecs) {
                    Object af = br.get("audio_file_name");
                    if (af != null && !String.valueOf(af).isBlank()) {
                        Path p = bibleRoot.resolve(String.valueOf(af)).normalize();
                        if (p.startsWith(bibleRoot)) filesToDelete.add(p);
                    }
                    jdbcTemplate.update("DELETE FROM cs_interview_bible_item WHERE record_id = ?", br.get("id"));
                }
                bibleRecords = jdbcTemplate.update("DELETE FROM cs_interview_bible_record WHERE user_id = ?", userId);
            } catch (Exception ignored) {}
            // 同步彻底清理用户自定义八股文知识题库
            try {
                List<Long> bankIds = jdbcTemplate.queryForList(
                        "SELECT id FROM cs_user_knowledge_bank WHERE user_id = ?", Long.class, userId);
                for (Long bid : bankIds) {
                    jdbcTemplate.update("DELETE FROM cs_user_knowledge_question WHERE bank_id = ?", bid);
                }
                banks = jdbcTemplate.update("DELETE FROM cs_user_knowledge_bank WHERE user_id = ?", userId);
            } catch (Exception ignored) {}
        }
        jdbcTemplate.update(
                "INSERT INTO cs_user_consent_log (user_id, user_name, consent_type, consent_version, action, detail) VALUES (?, ?, 'data_erasure', 'v1.0', 'erased', ?)",
                userId, uname(), "scope=" + scope + ",resumes=" + resumes + ",recordings=" + recordings
                        + ",sessions=" + sessions + ",bible=" + bibleRecords + ",banks=" + banks);
        if (!filesToDelete.isEmpty() && org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                    new org.springframework.transaction.support.TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            for (Path p : filesToDelete) {
                                try { Files.deleteIfExists(p); } catch (Exception ignored) {}
                            }
                        }
                    });
        }
        return AjaxResult.success("已完成敏感数据永久销毁", Map.of(
                "scope", scope, "resumesDeleted", resumes, "recordingsDeleted", recordings,
                "sessionsDeleted", sessions, "bibleDeleted", bibleRecords, "knowledgeBanksDeleted", banks));
    }

    private static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max);
    }
}
