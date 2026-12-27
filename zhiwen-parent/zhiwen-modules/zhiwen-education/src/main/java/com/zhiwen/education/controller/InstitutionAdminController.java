package com.zhiwen.education.controller;

import com.zhiwen.common.core.exception.ServiceException;
import com.zhiwen.common.core.web.controller.BaseController;
import com.zhiwen.common.core.web.domain.AjaxResult;
import com.zhiwen.common.security.annotation.RequiresPermissions;
import com.zhiwen.common.security.utils.SecurityUtils;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 机构端综合管理控制器：
 * - 多租户机构空间与 SSO/Webhook 配置
 * - 班级/训练营督学与流失预警、CSV 报表导出
 * - 内容审核队列（评价/问答/笔记）与敏感词库
 * - 考试防作弊监考记录与主观题人工复核
 * - 教研 AI 大纲与随堂测验草稿生成器
 */
@RestController
@RequestMapping("/admin/institution")
@RequiresPermissions("education:course:list")
public class InstitutionAdminController extends BaseController {

    private final JdbcTemplate jdbcTemplate;

    public InstitutionAdminController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /** ===== 多租户机构与 SSO ===== */
    @GetMapping("/orgs")
    public AjaxResult listOrgs() {
        return success(jdbcTemplate.queryForList(
                "SELECT id, name, code, org_type AS orgType, contact_name AS contactName, contact_email AS contactEmail, "
                        + "brand_color AS brandColor, sso_protocol AS ssoProtocol, sso_issuer_url AS ssoIssuerUrl, "
                        + "webhook_url AS webhookUrl, status, DATE_FORMAT(create_time, '%Y-%m-%d') AS createTime "
                        + "FROM edu_organization ORDER BY id ASC"));
    }

    @PostMapping("/orgs")
    public AjaxResult saveOrg(@RequestBody Map<String, Object> body) {
        String name = str(body, "name");
        String code = str(body, "code");
        if (!StringUtils.hasText(name) || !StringUtils.hasText(code)) throw new ServiceException("机构名称与编码不能为空");
        Long id = body.get("id") != null && !"".equals(String.valueOf(body.get("id"))) ? Long.valueOf(String.valueOf(body.get("id"))) : null;
        if (id == null) {
            jdbcTemplate.update(
                    "INSERT INTO edu_organization (name, code, org_type, contact_name, contact_email, brand_color, sso_protocol, sso_issuer_url, webhook_url, status) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 1)",
                    name, code, def(str(body, "orgType"), "university"), str(body, "contactName"), str(body, "contactEmail"),
                    def(str(body, "brandColor"), "#245B63"), def(str(body, "ssoProtocol"), "none"), str(body, "ssoIssuerUrl"), str(body, "webhookUrl"));
        } else {
            jdbcTemplate.update(
                    "UPDATE edu_organization SET name=?, org_type=?, contact_name=?, contact_email=?, brand_color=?, sso_protocol=?, sso_issuer_url=?, webhook_url=? WHERE id=?",
                    name, def(str(body, "orgType"), "university"), str(body, "contactName"), str(body, "contactEmail"),
                    def(str(body, "brandColor"), "#245B63"), def(str(body, "ssoProtocol"), "none"), str(body, "ssoIssuerUrl"), str(body, "webhookUrl"), id);
        }
        return AjaxResult.success("机构空间配置已保存");
    }

    /** ===== 班级 / 训练营 / 督学预警 ===== */
    @GetMapping("/cohorts")
    public AjaxResult listCohorts() {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT c.id, c.org_id AS orgId, COALESCE(o.name, '直营中心') AS orgName, c.name, c.track, c.owner_name AS ownerName, "
                        + "DATE_FORMAT(c.start_date, '%Y-%m-%d') AS startDate, DATE_FORMAT(c.end_date, '%Y-%m-%d') AS endDate, "
                        + "c.target_course_count AS targetCourseCount, c.status, "
                        + "(SELECT COUNT(*) FROM edu_cohort_member m WHERE m.cohort_id = c.id) AS memberCount "
                        + "FROM edu_cohort c LEFT JOIN edu_organization o ON o.id = c.org_id ORDER BY c.id DESC");
        return success(rows);
    }

    @PostMapping("/cohorts")
    public AjaxResult createCohort(@RequestBody Map<String, Object> body) {
        String name = str(body, "name");
        if (!StringUtils.hasText(name)) throw new ServiceException("班级名称不能为空");
        Long orgId = body.get("orgId") != null && !"".equals(String.valueOf(body.get("orgId"))) ? Long.valueOf(String.valueOf(body.get("orgId"))) : 1L;
        jdbcTemplate.update(
                "INSERT INTO edu_cohort (org_id, name, track, owner_name, start_date, end_date, target_course_count, status) VALUES (?, ?, ?, ?, NULLIF(?, ''), NULLIF(?, ''), ?, 1)",
                orgId, name, def(str(body, "track"), "Java 后端"), def(str(body, "ownerName"), "班主任"),
                str(body, "startDate"), str(body, "endDate"), intVal(body.get("targetCourseCount"), 4));
        return AjaxResult.success("班级/训练营已创建");
    }

    @GetMapping("/cohorts/{id}/analytics")
    public AjaxResult cohortAnalytics(@PathVariable Long id) {
        List<Map<String, Object>> members = jdbcTemplate.queryForList(
                "SELECT m.id, m.user_id AS userId, m.user_name AS userName, m.note, "
                        + "COALESCE((SELECT ROUND(AVG(lr.progress_percent), 1) FROM edu_learning_record lr WHERE lr.user_id = m.user_id), 0) AS avgProgress, "
                        + "(SELECT DATE_FORMAT(MAX(lr.update_time), '%Y-%m-%d %H:%i') FROM edu_learning_record lr WHERE lr.user_id = m.user_id) AS lastActiveAt, "
                        + "COALESCE((SELECT DATEDIFF(NOW(), MAX(lr.update_time)) FROM edu_learning_record lr WHERE lr.user_id = m.user_id), 999) AS inactiveDays "
                        + "FROM edu_cohort_member m WHERE m.cohort_id = ? ORDER BY inactiveDays DESC, avgProgress ASC",
                id);
        int atRisk = 0;
        for (Map<String, Object> m : members) {
            int days = ((Number) m.get("inactiveDays")).intValue();
            double prog = ((Number) m.get("avgProgress")).doubleValue();
            String risk = (days >= 7 || prog < 20.0) ? "high" : (days >= 3 || prog < 50.0 ? "medium" : "low");
            if (!"low".equals(risk)) atRisk++;
            m.put("riskLevel", risk);
        }
        List<Map<String, Object>> nudges = jdbcTemplate.queryForList(
                "SELECT id, target_user_id AS targetUserId, channel, message, sent_by AS sentBy, DATE_FORMAT(sent_at, '%Y-%m-%d %H:%i') AS sentAt "
                        + "FROM edu_cohort_nudge WHERE cohort_id = ? ORDER BY id DESC LIMIT 20", id);
        return success(Map.of("members", members, "totalMembers", members.size(), "atRiskCount", atRisk, "nudges", nudges));
    }

    @PostMapping("/cohorts/{id}/members")
    public AjaxResult addCohortMember(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        Long userId = Long.valueOf(String.valueOf(body.get("userId")));
        String userName = def(str(body, "userName"), "学员#" + userId);
        jdbcTemplate.update(
                "INSERT IGNORE INTO edu_cohort_member (cohort_id, user_id, user_name, note) VALUES (?, ?, ?, ?)",
                id, userId, userName, str(body, "note"));
        return AjaxResult.success("学员已入班");
    }

    @PostMapping("/cohorts/{id}/nudge")
    public AjaxResult sendNudge(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        String msg = str(body, "message");
        if (!StringUtils.hasText(msg)) throw new ServiceException("督学提醒内容不能为空");
        Long targetUserId = body.get("targetUserId") != null && !"".equals(String.valueOf(body.get("targetUserId")))
                ? Long.valueOf(String.valueOf(body.get("targetUserId"))) : null;
        String sender = def(SecurityUtils.getUsername(), "班主任");
        jdbcTemplate.update(
                "INSERT INTO edu_cohort_nudge (cohort_id, target_user_id, channel, message, sent_by) VALUES (?, ?, ?, ?, ?)",
                id, targetUserId, def(str(body, "channel"), "in_app"), msg, sender);
        // 同步写入站内提醒表（跨库若权限允许）
        try {
            if (targetUserId != null) {
                jdbcTemplate.update(
                        "INSERT INTO zhiwen_customer.cs_user_notification (user_id, category, title, content, link_path, is_read) VALUES (?, 'nudge', '班主任督学提醒', ?, '/my-class/index', 0)",
                        targetUserId, msg);
            } else {
                List<Long> uids = jdbcTemplate.queryForList("SELECT user_id FROM edu_cohort_member WHERE cohort_id = ?", Long.class, id);
                for (Long uid : uids) {
                    jdbcTemplate.update(
                            "INSERT INTO zhiwen_customer.cs_user_notification (user_id, category, title, content, link_path, is_read) VALUES (?, 'nudge', '班级督学通知', ?, '/my-class/index', 0)",
                            uid, msg);
                }
            }
        } catch (Exception ignored) {}
        return AjaxResult.success("督学提醒已发送并留痕");
    }

    @GetMapping("/cohorts/{id}/export")
    public ResponseEntity<byte[]> exportCohortCsv(@PathVariable Long id) {
        List<Map<String, Object>> members = jdbcTemplate.queryForList(
                "SELECT m.user_id, m.user_name, "
                        + "COALESCE((SELECT ROUND(AVG(lr.progress_percent), 1) FROM edu_learning_record lr WHERE lr.user_id = m.user_id), 0) AS avg_progress, "
                        + "COALESCE((SELECT DATE_FORMAT(MAX(lr.update_time), '%Y-%m-%d %H:%i') FROM edu_learning_record lr WHERE lr.user_id = m.user_id), '无记录') AS last_active "
                        + "FROM edu_cohort_member m WHERE m.cohort_id = ?", id);
        StringBuilder sb = new StringBuilder("\uFEFF学员ID,学员姓名,平均学习进度(%),最近活跃时间\n");
        for (Map<String, Object> m : members) {
            sb.append(m.get("user_id")).append(',').append(csv(m.get("user_name"))).append(',')
                    .append(m.get("avg_progress")).append(',').append(csv(m.get("last_active"))).append('\n');
        }
        HttpHeaders h = new HttpHeaders();
        h.set(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=cohort-" + id + "-report.csv");
        h.setContentType(new MediaType("text", "csv", StandardCharsets.UTF_8));
        return ResponseEntity.ok().headers(h).body(sb.toString().getBytes(StandardCharsets.UTF_8));
    }

    /** ===== 内容审核队列与敏感词库 ===== */
    @GetMapping("/moderation")
    public AjaxResult moderationQueue() {
        List<Map<String, Object>> reviews = jdbcTemplate.queryForList(
                "SELECT id, 'review' AS itemType, course_id AS refId, nickname AS author, CONCAT(rating, '星评价') AS title, content, status, DATE_FORMAT(create_time, '%Y-%m-%d %H:%i') AS createTime "
                        + "FROM edu_course_review ORDER BY FIELD(status,0,2,1), id DESC LIMIT 50");
        List<Map<String, Object>> questions = jdbcTemplate.queryForList(
                "SELECT id, 'question' AS itemType, course_id AS refId, CONCAT('UID:', user_id) AS author, title, content, IF(hidden=1,2,1) AS status, DATE_FORMAT(create_time, '%Y-%m-%d %H:%i') AS createTime "
                        + "FROM edu_question WHERE del_flag = 0 ORDER BY hidden DESC, id DESC LIMIT 30");
        List<Map<String, Object>> queue = new ArrayList<>();
        queue.addAll(reviews);
        queue.addAll(questions);
        return success(queue);
    }

    @PostMapping("/moderation/{type}/{id}/action")
    public AjaxResult moderateItem(@PathVariable String type, @PathVariable Long id, @RequestBody Map<String, Object> body) {
        String action = str(body, "action");
        String note = str(body, "note");
        if ("review".equals(type)) {
            int st = "approve".equals(action) ? 1 : 2;
            jdbcTemplate.update("UPDATE edu_course_review SET status = ?, audit_note = ? WHERE id = ?", st, note, id);
        } else if ("question".equals(type)) {
            int hidden = "approve".equals(action) ? 0 : 1;
            jdbcTemplate.update("UPDATE edu_question SET hidden = ? WHERE id = ?", hidden, id);
        }
        return AjaxResult.success("审核处置已完成");
    }

    @GetMapping("/sensitive-words")
    public AjaxResult listWords() {
        return success(jdbcTemplate.queryForList("SELECT id, word, category, action, enabled FROM edu_sensitive_word ORDER BY id DESC"));
    }

    @PostMapping("/sensitive-words")
    public AjaxResult addWord(@RequestBody Map<String, Object> body) {
        String word = str(body, "word");
        if (!StringUtils.hasText(word)) throw new ServiceException("敏感词不能为空");
        jdbcTemplate.update(
                "INSERT INTO edu_sensitive_word (word, category, action, enabled) VALUES (?, ?, ?, 1) ON DUPLICATE KEY UPDATE category=VALUES(category), action=VALUES(action), enabled=1",
                word, def(str(body, "category"), "ad"), def(str(body, "action"), "review"));
        return AjaxResult.success("敏感词已保存");
    }

    @DeleteMapping("/sensitive-words/{id}")
    public AjaxResult deleteWord(@PathVariable Long id) {
        jdbcTemplate.update("DELETE FROM edu_sensitive_word WHERE id = ?", id);
        return success();
    }

    /** ===== 考试监考事件与主观题人工复核 ===== */
    @GetMapping("/exams/records")
    public AjaxResult examRecords() {
        return success(jdbcTemplate.queryForList(
                "SELECT r.id, r.user_id AS userId, r.exam_id AS examId, r.score, r.total_score AS totalScore, "
                        + "r.correct_count AS correctCount, r.question_count AS questionCount, r.status, "
                        + "(SELECT COUNT(*) FROM edu_exam_proctor_event p WHERE p.exam_record_id = r.id) AS proctorAlerts, "
                        + "DATE_FORMAT(r.submitted_at, '%Y-%m-%d %H:%i') AS submittedAt "
                        + "FROM edu_exam_record r WHERE r.del_flag = 0 ORDER BY r.id DESC LIMIT 80"));
    }

    @PutMapping("/exams/records/{id}/score")
    public AjaxResult manualGrade(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        double score = Double.parseDouble(String.valueOf(body.get("score")));
        jdbcTemplate.update("UPDATE edu_exam_record SET score = ?, status = 2 WHERE id = ?", Math.max(0, Math.min(100, score)), id);
        return AjaxResult.success("已更新复核成绩");
    }

    /** ===== AI 辅助教研大纲与随堂测验草稿生成器（规则结构化生成，人工确认入库） ===== */
    @PostMapping("/ai-syllabus-draft")
    public AjaxResult aiSyllabusDraft(@RequestBody Map<String, Object> body) {
        String topic = str(body, "topic");
        if (!StringUtils.hasText(topic)) throw new ServiceException("请填写课程主题或章节方向");
        String level = def(str(body, "level"), "进阶");
        List<Map<String, Object>> chapters = List.of(
                Map.of("chapter", "第1章：" + topic + " 核心概念与架构全景", "durationMin", 45, "goal", "掌握核心原理、关键术语与适用边界"),
                Map.of("chapter", "第2章：底层源码/机制与性能关键路径", "durationMin", 65, "goal", "理解内部执行模型、常见瓶颈与调优指标"),
                Map.of("chapter", "第3章：生产级高可用与异常降级实战", "durationMin", 80, "goal", "完成熔断、重试、幂等与观测监控闭环设计"),
                Map.of("chapter", "第4章：综合项目验收与大厂高频面试拆解", "durationMin", 60, "goal", "复盘核心权衡并输出可量化项目简历亮点")
        );
        List<Map<String, String>> quizDrafts = List.of(
                Map.of("type", "单选题", "stem", "在 " + topic + " 生产部署中，以下哪项最先触发稳定性风险？", "answerHint", "资源池/超时/缺乏降级熔断边界"),
                Map.of("type", "简答题", "stem", "请对比 " + topic + " 在低并发与高并发场景下的方案取舍及可观测指标。", "answerHint", "结合 P95/P99、吞吐、一致性与运维成本作答")
        );
        return success(Map.of(
                "topic", topic,
                "level", level,
                "chapters", chapters,
                "quizDrafts", quizDrafts,
                "suggestedPrerequisites", List.of("计算机网络基础", "数据库索引与事务", "Linux 常用排障命令")));
    }

    private static String str(Map<String, Object> m, String key) {
        return (m == null || m.get(key) == null) ? "" : String.valueOf(m.get(key)).trim();
    }

    private static String def(String v, String fallback) {
        return StringUtils.hasText(v) ? v : fallback;
    }

    private static int intVal(Object v, int def) {
        if (v instanceof Number n) return n.intValue();
        try { return Integer.parseInt(String.valueOf(v)); } catch (Exception e) { return def; }
    }

    private static String csv(Object v) {
        return "\"" + (v == null ? "" : String.valueOf(v).replace("\"", "\"\"")) + "\"";
    }
}
