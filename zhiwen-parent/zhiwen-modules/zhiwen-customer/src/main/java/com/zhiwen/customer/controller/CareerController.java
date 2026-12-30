package com.zhiwen.customer.controller;

import com.zhiwen.common.core.exception.ServiceException;
import com.zhiwen.common.core.web.controller.BaseController;
import com.zhiwen.common.core.web.domain.AjaxResult;
import com.zhiwen.common.security.annotation.RequiresLogin;
import com.zhiwen.common.security.utils.SecurityUtils;
import com.zhiwen.customer.service.support.CustomerAiHelper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 求职实战工具链：JD 人岗匹配、STAR 项目经历润色（Diff 视图）、投递看板（Kanban）。
 */
@RestController
@RequestMapping("/career")
@RequiresLogin
public class CareerController extends BaseController {

    private static final List<String> SKILL_DICT = List.of(
            "Java", "Spring", "SpringBoot", "SpringCloud", "MySQL", "Redis", "RocketMQ", "Kafka",
            "RabbitMQ", "JVM", "JUC", "多线程", "分布式", "微服务", "Docker", "Kubernetes", "K8s",
            "Linux", "Nginx", "Go", "Golang", "C#", ".NET", "Unity", "C++", "Python", "PyTorch",
            "LLM", "RAG", "Agent", "Vue", "React", "TypeScript", "JavaScript", "Node.js", "Webpack",
            "Vite", "Spark", "Flink", "Hive", "SQL", "测试", "自动化", "压测", "安全", "高并发", "缓存"
    );

    private static final Set<String> VALID_STAGES = Set.of("applied", "written", "first", "second", "hr", "offer", "rejected");
    private static final Set<String> VALID_REJECTED_STAGES = Set.of("resume", "written", "first", "second", "third", "hr", "oc");

    private final JdbcTemplate jdbcTemplate;
    private final CustomerAiHelper aiHelper;

    public CareerController(JdbcTemplate jdbcTemplate, CustomerAiHelper aiHelper) {
        this.jdbcTemplate = jdbcTemplate;
        this.aiHelper = aiHelper;
    }

    private Long uid() {
        Long id = SecurityUtils.getUserId();
        if (id == null || id <= 0) throw new ServiceException("请先登录");
        return id;
    }

    /** JD 人岗匹配与技能缺口分析 */
    @PostMapping("/jd-match")
    public AjaxResult jdMatch(@RequestBody Map<String, Object> body) {
        Long userId = uid();
        String jdText = body != null && body.get("jdText") != null ? String.valueOf(body.get("jdText")).trim() : "";
        String customResume = body != null && body.get("resumeText") != null ? String.valueOf(body.get("resumeText")).trim() : "";
        if (!StringUtils.hasText(jdText)) {
            throw new ServiceException("请粘贴目标岗位 JD 内容");
        }
        aiHelper.checkAndConsumeQuota(userId, "jd_match");

        String resumeText = customResume;
        if (!StringUtils.hasText(resumeText)) {
            List<Map<String, Object>> rRows = jdbcTemplate.queryForList(
                    "SELECT raw_content, tech_tags, project_highlights FROM cs_user_resume WHERE user_id = ? ORDER BY id DESC LIMIT 1",
                    userId);
            if (!rRows.isEmpty()) {
                Map<String, Object> r = rRows.get(0);
                resumeText = String.valueOf(r.get("raw_content") != null ? r.get("raw_content") : "")
                        + " " + String.valueOf(r.get("tech_tags") != null ? r.get("tech_tags") : "")
                        + " " + String.valueOf(r.get("project_highlights") != null ? r.get("project_highlights") : "");
            }
        }

        String jdLower = jdText.toLowerCase(Locale.ROOT);
        String resLower = resumeText.toLowerCase(Locale.ROOT);
        Set<String> matched = new LinkedHashSet<>();
        Set<String> missing = new LinkedHashSet<>();
        for (String skill : SKILL_DICT) {
            String sl = skill.toLowerCase(Locale.ROOT);
            if (jdLower.contains(sl)) {
                if (resLower.contains(sl)) matched.add(skill);
                else missing.add(skill);
            }
        }
        int totalSkills = matched.size() + missing.size();
        int score = totalSkills == 0 ? (StringUtils.hasText(resumeText) ? 55 : 0) : (int) Math.round(matched.size() * 100.0 / totalSkills);

        String aiAdvice = aiHelper.callAi(
                "你是资深互联网招聘专家。请基于候选人简历和目标 JD，用简洁中文给出：1) 核心匹配优势（2点）；2) 关键能力缺口与 7 天补学优先级（3点）；3) 面试官最可能追问的 2 道问题。",
                "目标 JD：\n" + jdText + "\n\n候选人简历：\n" + (StringUtils.hasText(resumeText) ? resumeText : "（尚未上传简历）"));
        if (!StringUtils.hasText(aiAdvice)) {
            aiAdvice = missing.isEmpty()
                    ? "当前技能关键词基本覆盖目标 JD，建议重点打磨项目量化指标与高频架构追问。"
                    : "检测到缺失关键词：" + String.join("、", missing) + "。建议先通过题库和课程中心针对性补齐，再发起一场专项模拟面试。";
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("matchScore", score);
        result.put("hasResume", StringUtils.hasText(resumeText));
        result.put("matchedSkills", new ArrayList<>(matched));
        result.put("missingSkills", new ArrayList<>(missing));
        result.put("advice", aiAdvice);
        return success(result);
    }

    /** STAR 法则逐句润色 */
    @PostMapping("/star-rewrite")
    public AjaxResult starRewrite(@RequestBody Map<String, Object> body) {
        Long userId = uid();
        String original = body != null && body.get("original") != null ? String.valueOf(body.get("original")).trim() : "";
        String targetRole = body != null && body.get("targetRole") != null ? String.valueOf(body.get("targetRole")).trim() : "后端开发工程师";
        if (!StringUtils.hasText(original)) {
            throw new ServiceException("请填写需要润色的项目经历原文");
        }
        aiHelper.checkAndConsumeQuota(userId, "star_rewrite");

        String sys = "你是顶尖技术简历教练。请将候选人的项目经历按 STAR 法则（背景-任务-行动-可量化结果）润色为更专业的一段表述（不要虚构具体数字，若缺数据用 [如: X%/Y ms] 占位提示候选人自填）。";
        String rewritten = aiHelper.callAi(sys, "目标岗位：" + targetRole + "\n原文：" + original);
        List<String> highlights = new ArrayList<>();
        if (!StringUtils.hasText(rewritten)) {
            rewritten = "【背景/目标】面向 " + targetRole + " 核心业务场景，解决原有流程瓶颈；\n"
                    + "【核心行动】" + original + "，并梳理关键异常降级与性能监控链路；\n"
                    + "【量化结果】将响应耗时/稳定性提升至 [请补充真实数据，如：P95 从 X ms 降至 Y ms / 成功率达 99.9%]。";
            highlights.add("结构化拆解为 STAR 四要素，便于面试官快速抓取重点");
            highlights.add("保留事实占位符，避免简历虚构数据造成背调/追问风险");
        } else {
            highlights.add("强化了技术行动动词与工程闭环表达");
            highlights.add("补充了待填量化指标提示，可直接用于终版简历");
        }
        return success(Map.of(
                "original", original,
                "rewritten", rewritten,
                "targetRole", targetRole,
                "highlights", highlights));
    }

    /** 投递看板 CRUD */
    @GetMapping("/applications")
    public AjaxResult listApplications() {
        Long userId = uid();
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT id, company, position, city, salary_range AS salaryRange, stage, "
                        + "rejected_stage AS rejectedStage, "
                        + "DATE_FORMAT(applied_date, '%Y-%m-%d') AS appliedDate, "
                        + "DATE_FORMAT(next_step_at, '%Y-%m-%d %H:%i') AS nextStepAt, "
                        + "source_url AS sourceUrl, jd_text AS jdText, notes, "
                        + "linked_experience_id AS linkedExperienceId, linked_session_id AS linkedSessionId, "
                        + "DATE_FORMAT(update_time, '%Y-%m-%d %H:%i') AS updateTime "
                        + "FROM cs_job_application WHERE user_id = ? ORDER BY update_time DESC, id DESC",
                userId);
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (String st : List.of("applied", "written", "first", "second", "hr", "offer", "rejected")) {
            counts.put(st, 0);
        }
        Map<String, Integer> rejectedCounts = new LinkedHashMap<>();
        for (String rs : List.of("resume", "written", "first", "second", "third", "hr", "oc")) {
            rejectedCounts.put(rs, 0);
        }
        for (Map<String, Object> r : rows) {
            String st = String.valueOf(r.get("stage"));
            counts.put(st, counts.getOrDefault(st, 0) + 1);
            if ("rejected".equals(st)) {
                Object rs = r.get("rejectedStage");
                if (rs != null && !String.valueOf(rs).isBlank()) {
                    String rsk = String.valueOf(rs);
                    rejectedCounts.put(rsk, rejectedCounts.getOrDefault(rsk, 0) + 1);
                }
            }
        }
        return success(Map.of(
                "list", rows,
                "stageCounts", counts,
                "rejectedStageCounts", rejectedCounts,
                "total", rows.size()));
    }

    @PostMapping("/applications")
    public AjaxResult addApplication(@RequestBody Map<String, Object> body) {
        Long userId = uid();
        String company = str(body, "company");
        String position = str(body, "position");
        if (!StringUtils.hasText(company) || !StringUtils.hasText(position)) {
            throw new ServiceException("公司与岗位不能为空");
        }
        String stage = VALID_STAGES.contains(str(body, "stage")) ? str(body, "stage") : "applied";
        String rawRej = str(body, "rejectedStage");
        String rejectedStage = ("rejected".equals(stage) && VALID_REJECTED_STAGES.contains(rawRej)) ? rawRej : null;
        String appliedDate = str(body, "appliedDate");
        jdbcTemplate.update(
                "INSERT INTO cs_job_application (user_id, company, position, city, salary_range, stage, rejected_stage, applied_date, source_url, jd_text, notes, linked_experience_id, linked_session_id) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, NULLIF(?, ''), ?, ?, ?, ?, ?)",
                userId, company, position, str(body, "city"), str(body, "salaryRange"), stage, rejectedStage, appliedDate,
                str(body, "sourceUrl"), str(body, "jdText"), str(body, "notes"),
                longOrNull(body.get("linkedExperienceId")), longOrNull(body.get("linkedSessionId")));
        return AjaxResult.success("已添加投递记录");
    }

    @PutMapping("/applications/{id}")
    public AjaxResult updateApplication(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        Long userId = uid();
        if (body == null) {
            return AjaxResult.success("已更新投递进度");
        }
        List<Map<String, Object>> existingList = jdbcTemplate.queryForList(
                "SELECT company, position, city, salary_range, stage, rejected_stage, applied_date, source_url, jd_text, notes "
                        + "FROM cs_job_application WHERE id = ? AND user_id = ? LIMIT 1",
                id, userId);
        if (existingList.isEmpty()) {
            throw new ServiceException("投递记录不存在或无权修改");
        }
        Map<String, Object> cur = existingList.get(0);

        String company = body.containsKey("company") && StringUtils.hasText(str(body, "company"))
                ? str(body, "company") : str(cur, "company");
        String position = body.containsKey("position") && StringUtils.hasText(str(body, "position"))
                ? str(body, "position") : str(cur, "position");
        String city = body.containsKey("city") ? str(body, "city") : str(cur, "city");
        String salaryRange = body.containsKey("salaryRange") ? str(body, "salaryRange") : str(cur, "salary_range");
        String sourceUrl = body.containsKey("sourceUrl") ? str(body, "sourceUrl") : str(cur, "source_url");
        String jdText = body.containsKey("jdText") ? str(body, "jdText") : str(cur, "jd_text");
        String notes = body.containsKey("notes") ? str(body, "notes") : str(cur, "notes");
        String appliedDate = body.containsKey("appliedDate") ? str(body, "appliedDate") : "";

        String stage = str(cur, "stage");
        if (body.containsKey("stage") && StringUtils.hasText(str(body, "stage"))) {
            String nextStage = str(body, "stage");
            if (!VALID_STAGES.contains(nextStage)) {
                throw new ServiceException("不支持的投递阶段：" + nextStage);
            }
            stage = nextStage;
        }

        String rejectedStage = null;
        if ("rejected".equals(stage)) {
            if (body.containsKey("rejectedStage")) {
                String rawRej = str(body, "rejectedStage");
                rejectedStage = VALID_REJECTED_STAGES.contains(rawRej) ? rawRej : null;
            } else {
                String curRej = str(cur, "rejected_stage");
                rejectedStage = VALID_REJECTED_STAGES.contains(curRej) ? curRej : null;
            }
        }

        jdbcTemplate.update(
                "UPDATE cs_job_application SET "
                        + "company = ?, position = ?, city = ?, salary_range = ?, "
                        + "stage = ?, rejected_stage = ?, "
                        + "applied_date = COALESCE(NULLIF(?, ''), applied_date), "
                        + "source_url = ?, jd_text = ?, notes = ? "
                        + "WHERE id = ? AND user_id = ?",
                company, position, city, salaryRange,
                stage, rejectedStage, appliedDate, sourceUrl, jdText, notes,
                id, userId);
        return AjaxResult.success("已更新投递进度");
    }

    @DeleteMapping("/applications/{id}")
    public AjaxResult deleteApplication(@PathVariable Long id) {
        jdbcTemplate.update("DELETE FROM cs_job_application WHERE id = ? AND user_id = ?", id, uid());
        return success();
    }

    private static String str(Map<String, Object> m, String key) {
        if (m == null || m.get(key) == null) return "";
        return String.valueOf(m.get(key)).trim();
    }

    private static Long longOrNull(Object v) {
        if (v == null || "".equals(String.valueOf(v).trim())) return null;
        try { return Long.valueOf(String.valueOf(v).trim()); } catch (Exception e) { return null; }
    }
}
