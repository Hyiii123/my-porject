package com.zhiwen.customer.controller;

import com.zhiwen.common.core.exception.ServiceException;
import com.zhiwen.common.core.utils.CsvExportUtils;
import com.zhiwen.common.core.utils.ParamUtils;
import com.zhiwen.common.core.web.controller.BaseController;
import com.zhiwen.common.core.web.domain.AjaxResult;
import com.zhiwen.common.security.annotation.RequiresPermissions;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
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
 * 机构管理端：面试题库 / 2026面试经验 / 模拟面试记录 / OJ题库 / AI配额 / 隐私审计 / 教研盲区待办 运营中心。
 */
@RestController
@RequestMapping("/admin/interview-ops")
@RequiresPermissions("customer:statistics:view")
public class InterviewOpsAdminController extends BaseController {

    private static final Pattern NOWCODER_EMOTICON = Pattern.compile("\\[(牛泪|offer喷雾|赞|牛气|捂脸|狗头|哭笑|玫瑰|比心|发呆|微笑|鼓掌|害羞|无语|疑问|生气|惊讶|赞同|牛油果|干杯|加油|冲鸭|蹲|摸鱼|汗|叹气|谢谢|打call)[^\\]]{0,6}\\]");

    private final JdbcTemplate jdbcTemplate;

    public InterviewOpsAdminController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @GetMapping("/overview")
    public AjaxResult overview() {
        Integer techQ;
        try {
            techQ = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM cs_knowledge k INNER JOIN cs_knowledge_category_meta m ON m.category_name = k.category WHERE k.status = 1 AND k.del_flag = 0 AND m.is_tech_bank = 1",
                    Integer.class);
        } catch (Exception ex) {
            techQ = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM cs_knowledge WHERE status = 1 AND del_flag = 0 AND category NOT IN ('课程学习','账号与登录','订单支付','优惠活动','在线实训与实验','客服服务','订单售后','技术答疑与导师','就业与认证','发票与财税')",
                    Integer.class);
        }
        Integer faqQ = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM cs_knowledge WHERE status = 1 AND del_flag = 0", Integer.class);
        Integer expCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM cs_interview_experience", Integer.class);
        Integer sessionCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM cs_interview_session", Integer.class);
        Integer recCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM cs_interview_recording", Integer.class);
        Long recBytes = jdbcTemplate.queryForObject("SELECT COALESCE(SUM(file_size), 0) FROM cs_interview_recording", Long.class);
        Double avgScore = jdbcTemplate.queryForObject("SELECT COALESCE(ROUND(AVG(score), 1), 0) FROM cs_interview_session WHERE score IS NOT NULL", Double.class);
        Integer ojCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM cs_oj_problem WHERE status = 1", Integer.class);
        Integer openGaps = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM cs_knowledge_gap_ticket WHERE status IN ('open','in_progress')", Integer.class);

        List<Map<String, Object>> byDirection = jdbcTemplate.queryForList(
                "SELECT direction, COUNT(*) AS cnt FROM cs_interview_experience GROUP BY direction ORDER BY cnt DESC");
        List<Map<String, Object>> byPlatform = jdbcTemplate.queryForList(
                "SELECT source_platform AS platform, COUNT(*) AS cnt FROM cs_interview_experience GROUP BY source_platform ORDER BY cnt DESC");
        List<Map<String, Object>> weakDims = jdbcTemplate.queryForList(
                "SELECT dimension, COUNT(*) AS lowCount, ROUND(AVG(turn_score), 1) AS avgScore FROM cs_interview_turn "
                        + "WHERE turn_score IS NOT NULL AND turn_score < 75 GROUP BY dimension ORDER BY lowCount DESC LIMIT 10");

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("techQuestionCount", techQ != null ? techQ : 0);
        data.put("totalKnowledgeCount", faqQ != null ? faqQ : 0);
        data.put("experienceCount", expCount != null ? expCount : 0);
        data.put("sessionCount", sessionCount != null ? sessionCount : 0);
        data.put("recordingCount", recCount != null ? recCount : 0);
        data.put("recordingStorageMb", recBytes != null ? Math.round(recBytes / 1024.0 / 10.24) / 100.0 : 0.0);
        data.put("avgInterviewScore", avgScore != null ? avgScore : 0.0);
        data.put("ojProblemCount", ojCount != null ? ojCount : 0);
        data.put("openGapCount", openGaps != null ? openGaps : 0);
        data.put("byDirection", byDirection);
        data.put("byPlatform", byPlatform);
        data.put("weakDimensions", weakDims);
        return success(data);
    }

    @GetMapping("/experiences")
    public AjaxResult listExperiences(
            @RequestParam(required = false) String direction,
            @RequestParam(required = false) String platform,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "15") int pageSize) {
        StringBuilder where = new StringBuilder("WHERE 1=1 ");
        List<Object> args = new ArrayList<>();
        if (StringUtils.hasText(direction)) { where.append("AND direction = ? "); args.add(direction.trim()); }
        if (StringUtils.hasText(platform)) { where.append("AND source_platform = ? "); args.add(platform.trim()); }
        if (StringUtils.hasText(keyword)) {
            where.append("AND (title LIKE ? OR company LIKE ? OR position LIKE ?) ");
            String kw = "%" + keyword.trim() + "%";
            args.add(kw); args.add(kw); args.add(kw);
        }
        Long total = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM cs_interview_experience " + where, Long.class, args.toArray());
        List<Object> qArgs = new ArrayList<>(args);
        qArgs.add(Math.max(1, Math.min(pageSize, 100)));
        qArgs.add((Math.max(1, pageNum) - 1) * Math.max(1, Math.min(pageSize, 100)));
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT id, direction, sub_track AS subTrack, company, position, source_platform AS sourcePlatform, "
                        + "title, summary, source_url AS sourceUrl, DATE_FORMAT(publish_date, '%Y-%m-%d') AS publishDate, question_count AS questionCount "
                        + "FROM cs_interview_experience " + where + " ORDER BY publish_date DESC, id DESC LIMIT ? OFFSET ?",
                qArgs.toArray());
        return success(Map.of("list", rows, "total", total != null ? total : 0));
    }

    @PutMapping("/experiences/{id}")
    @RequiresPermissions("customer:knowledge:edit")
    public AjaxResult updateExperience(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        jdbcTemplate.update(
                "UPDATE cs_interview_experience SET company = ?, position = ?, title = ?, summary = ? WHERE id = ?",
                str(body, "company"), str(body, "position"), str(body, "title"), str(body, "summary"), id);
        return AjaxResult.success("已更新面经信息");
    }

    @DeleteMapping("/experiences/{id}")
    @RequiresPermissions("customer:knowledge:remove")
    public AjaxResult deleteExperience(@PathVariable Long id) {
        jdbcTemplate.update("DELETE FROM cs_interview_experience WHERE id = ?", id);
        return success();
    }

    /** 一键清洗牛客网原始表情占位符（如 [牛泪][offer喷雾]） */
    @PostMapping("/experiences/clean-emoticons")
    @RequiresPermissions("customer:knowledge:edit")
    public AjaxResult cleanEmoticons() {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT id, title, summary FROM cs_interview_experience WHERE title LIKE '%[%' OR summary LIKE '%[%'");
        int cleaned = 0;
        for (Map<String, Object> r : rows) {
            String t = String.valueOf(r.get("title") != null ? r.get("title") : "");
            String s = String.valueOf(r.get("summary") != null ? r.get("summary") : "");
            String nt = NOWCODER_EMOTICON.matcher(t).replaceAll("").trim();
            String ns = NOWCODER_EMOTICON.matcher(s).replaceAll("").trim();
            if (!nt.equals(t) || !ns.equals(s)) {
                jdbcTemplate.update("UPDATE cs_interview_experience SET title = ?, summary = ? WHERE id = ?", nt, ns, r.get("id"));
                cleaned++;
            }
        }
        return AjaxResult.success("已清洗 " + cleaned + " 条面经中的表情占位符", Map.of("cleaned", cleaned));
    }

    /** UTF-8 BOM CSV 导出面试经验报表 */
    @GetMapping("/export/experiences")
    public ResponseEntity<byte[]> exportExperiences() {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT id, direction, company, position, source_platform, publish_date, title, source_url FROM cs_interview_experience ORDER BY publish_date DESC LIMIT 2000");
        return CsvExportUtils.exportMapRows(
                "interview-experiences-2026.csv",
                "ID,方向,公司,岗位,来源平台,发布日期,标题,出处链接",
                rows,
                "id", "direction", "company", "position", "source_platform", "publish_date", "title", "source_url");
    }

    @GetMapping("/sessions")
    public AjaxResult listSessions(@RequestParam(defaultValue = "1") int pageNum, @RequestParam(defaultValue = "15") int pageSize) {
        int size = Math.max(1, Math.min(pageSize, 100));
        int offset = (Math.max(1, pageNum) - 1) * size;
        Long total = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM cs_interview_session", Long.class);
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT s.id, s.user_id AS userId, s.user_name AS userName, s.target_job AS targetJob, s.company_target AS companyTarget, "
                        + "s.interviewer_style AS interviewerStyle, s.status, s.score, s.duration_seconds AS durationSeconds, "
                        + "(SELECT COUNT(*) FROM cs_interview_recording r WHERE r.session_id = s.id) AS recordingCount, "
                        + "DATE_FORMAT(s.create_time, '%Y-%m-%d %H:%i:%s') AS createTime "
                        + "FROM cs_interview_session s ORDER BY s.id DESC LIMIT ? OFFSET ?",
                size, offset);
        return success(Map.of("list", rows, "total", total != null ? total : 0));
    }

    @GetMapping("/oj-problems")
    public AjaxResult listOjAdmin() {
        return success(jdbcTemplate.queryForList(
                "SELECT id, slug, title, difficulty, category, tags, supported_langs AS supportedLangs, "
                        + "submit_count AS submitCount, accept_count AS acceptCount, status FROM cs_oj_problem ORDER BY id DESC"));
    }

    @PostMapping("/oj-problems")
    @RequiresPermissions("customer:knowledge:add")
    public AjaxResult addOj(@RequestBody Map<String, Object> body) {
        String title = str(body, "title");
        String slug = str(body, "slug");
        if (!StringUtils.hasText(title) || !StringUtils.hasText(slug)) {
            throw new ServiceException("标题与唯一标识 slug 不能为空");
        }
        jdbcTemplate.update(
                "INSERT INTO cs_oj_problem (slug, title, difficulty, category, tags, description, sample_input, sample_output, supported_langs, status) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 1)",
                slug, title, StringUtils.hasText(str(body, "difficulty")) ? str(body, "difficulty") : "medium",
                StringUtils.hasText(str(body, "category")) ? str(body, "category") : "算法与数据结构",
                str(body, "tags"), str(body, "description"), str(body, "sampleInput"), str(body, "sampleOutput"),
                StringUtils.hasText(str(body, "supportedLangs")) ? str(body, "supportedLangs") : "javascript,java,python,csharp,go,cpp");
        return AjaxResult.success("已新增编程题");
    }

    @PutMapping("/oj-problems/{id}/status")
    @RequiresPermissions("customer:knowledge:edit")
    public AjaxResult toggleOj(@PathVariable Long id, @RequestBody(required = false) Map<String, Object> body) {
        int st = ParamUtils.intValue(body == null ? null : body.get("status"), 1);
        jdbcTemplate.update("UPDATE cs_oj_problem SET status = ? WHERE id = ?", st == 1 ? 1 : 0, id);
        return success();
    }

    /** AI 每日调用配额配置与用量监控 */
    @GetMapping("/quotas")
    public AjaxResult listQuotas() {
        List<Map<String, Object>> configs = jdbcTemplate.queryForList(
                "SELECT id, quota_key AS quotaKey, quota_label AS quotaLabel, daily_limit AS dailyLimit, vip_daily_limit AS vipDailyLimit, enabled FROM cs_ai_quota_config ORDER BY id");
        List<Map<String, Object>> todayUsage = jdbcTemplate.queryForList(
                "SELECT quota_key AS quotaKey, COALESCE(SUM(used_count), 0) AS todayCalls, COUNT(DISTINCT user_id) AS activeUsers "
                        + "FROM cs_ai_usage_daily WHERE usage_date = CURDATE() GROUP BY quota_key");
        return success(Map.of("configs", configs, "todayUsage", todayUsage));
    }

    @PutMapping("/quotas/{id}")
    @RequiresPermissions("customer:ai:edit")
    public AjaxResult updateQuota(@PathVariable Long id, @RequestBody(required = false) Map<String, Object> body) {
        if (body == null || body.get("dailyLimit") == null || body.get("vipDailyLimit") == null || body.get("enabled") == null) {
            throw new ServiceException("配额参数 dailyLimit / vipDailyLimit / enabled 不能为空");
        }
        int daily = ParamUtils.intValue(body.get("dailyLimit"), 0);
        int vip = ParamUtils.intValue(body.get("vipDailyLimit"), 0);
        int enabled = ParamUtils.intValue(body.get("enabled"), 1);
        jdbcTemplate.update(
                "UPDATE cs_ai_quota_config SET daily_limit = ?, vip_daily_limit = ?, enabled = ? WHERE id = ?",
                Math.max(0, daily), Math.max(0, vip), enabled == 1 ? 1 : 0, id);
        return AjaxResult.success("配额已更新");
    }

    /** 隐私授权与数据销毁审计记录 */
    @GetMapping("/consents")
    public AjaxResult listConsents() {
        return success(jdbcTemplate.queryForList(
                "SELECT id, user_id AS userId, user_name AS userName, consent_type AS consentType, consent_version AS consentVersion, "
                        + "action, detail, DATE_FORMAT(create_time, '%Y-%m-%d %H:%i:%s') AS createTime "
                        + "FROM cs_user_consent_log ORDER BY id DESC LIMIT 100"));
    }

    /** 教研知识盲区缺口待办 */
    @GetMapping("/knowledge-gaps")
    public AjaxResult listGaps(@RequestParam(required = false) String status) {
        String sql = "SELECT id, source_type AS sourceType, topic, category, hit_count AS hitCount, sample_context AS sampleContext, "
                + "status, assignee, resolution_note AS resolutionNote, DATE_FORMAT(update_time, '%Y-%m-%d %H:%i') AS updateTime "
                + "FROM cs_knowledge_gap_ticket " + (StringUtils.hasText(status) ? "WHERE status = ? " : "")
                + "ORDER BY FIELD(status,'open','in_progress','resolved','ignored'), hit_count DESC LIMIT 100";
        return success(StringUtils.hasText(status) ? jdbcTemplate.queryForList(sql, status.trim()) : jdbcTemplate.queryForList(sql));
    }

    @PostMapping("/knowledge-gaps/scan")
    @RequiresPermissions("customer:knowledge:edit")
    public AjaxResult scanGaps() {
        int added = 0;
        List<Map<String, Object>> unf = jdbcTemplate.queryForList(
                "SELECT category, COUNT(*) AS cnt, MAX(title) AS sample FROM cs_study_mastery WHERE status = 'unfamiliar' GROUP BY category HAVING cnt >= 1 ORDER BY cnt DESC LIMIT 15");
        for (Map<String, Object> r : unf) {
            String cat = String.valueOf(r.get("category"));
            int cnt = ((Number) r.get("cnt")).intValue();
            List<Map<String, Object>> ex = jdbcTemplate.queryForList(
                    "SELECT id FROM cs_knowledge_gap_ticket WHERE source_type = 'mastery_unfamiliar' AND topic = ?", cat);
            if (ex.isEmpty()) {
                jdbcTemplate.update(
                        "INSERT INTO cs_knowledge_gap_ticket (source_type, topic, category, hit_count, sample_context, status) VALUES ('mastery_unfamiliar', ?, ?, ?, ?, 'open')",
                        cat, cat, cnt, "代表性薄弱题：" + r.get("sample"));
                added++;
            } else {
                jdbcTemplate.update("UPDATE cs_knowledge_gap_ticket SET hit_count = ? WHERE id = ?", cnt, ex.get(0).get("id"));
            }
        }
        List<Map<String, Object>> turns = jdbcTemplate.queryForList(
                "SELECT dimension, COUNT(*) AS cnt, MAX(question) AS sample FROM cs_interview_turn WHERE turn_score IS NOT NULL AND turn_score < 70 GROUP BY dimension ORDER BY cnt DESC LIMIT 10");
        for (Map<String, Object> r : turns) {
            String dim = String.valueOf(r.get("dimension"));
            int cnt = ((Number) r.get("cnt")).intValue();
            List<Map<String, Object>> ex = jdbcTemplate.queryForList(
                    "SELECT id FROM cs_knowledge_gap_ticket WHERE source_type = 'interview_weak' AND topic = ?", dim);
            if (ex.isEmpty()) {
                jdbcTemplate.update(
                        "INSERT INTO cs_knowledge_gap_ticket (source_type, topic, category, hit_count, sample_context, status) VALUES ('interview_weak', ?, '模拟面试低分维', ?, ?, 'open')",
                        dim, cnt, "高频失分题：" + r.get("sample"));
                added++;
            } else {
                jdbcTemplate.update("UPDATE cs_knowledge_gap_ticket SET hit_count = ? WHERE id = ?", cnt, ex.get(0).get("id"));
            }
        }
        return AjaxResult.success("扫描完成，新增 " + added + " 条教研盲区待办", Map.of("added", added));
    }

    @PutMapping("/knowledge-gaps/{id}")
    @RequiresPermissions("customer:knowledge:edit")
    public AjaxResult updateGap(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        jdbcTemplate.update(
                "UPDATE cs_knowledge_gap_ticket SET status = ?, assignee = ?, resolution_note = ? WHERE id = ?",
                str(body, "status"), str(body, "assignee"), str(body, "resolutionNote"), id);
        return AjaxResult.success("已更新教研待办");
    }

    private static String str(Map<String, Object> m, String key) {
        return ParamUtils.defaultText(m == null ? null : m.get(key), "");
    }
}
