package com.zhiwen.customer.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhiwen.common.core.exception.ServiceException;
import com.zhiwen.common.core.web.controller.BaseController;
import com.zhiwen.common.core.web.domain.AjaxResult;
import com.zhiwen.common.security.annotation.RequiresLogin;
import com.zhiwen.common.security.utils.SecurityUtils;
import com.zhiwen.customer.service.support.CustomerAiHelper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 多语言在线编程训练场（OJ）控制器：
 * - JavaScript：浏览器隔离 Web Worker 真实执行测试用例（judge_mode=browser_sandbox）
 * - Java / Python / C# / Go / C++ / SQL：服务端 AI 用例干跑评审与语法检查（judge_mode=ai_dry_run，不伪造原生编译）
 */
@RestController
@RequestMapping("/oj")
public class CodingArenaController extends BaseController {

    private final JdbcTemplate jdbcTemplate;
    private final CustomerAiHelper aiHelper;
    private final ObjectMapper objectMapper;

    public CodingArenaController(JdbcTemplate jdbcTemplate, CustomerAiHelper aiHelper, ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.aiHelper = aiHelper;
        this.objectMapper = objectMapper;
    }

    /** 公开题单 */
    @GetMapping("/problems")
    public AjaxResult problems(
            @RequestParam(required = false) String difficulty,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String keyword) {
        StringBuilder sql = new StringBuilder(
                "SELECT id, slug, title, difficulty, category, tags, supported_langs AS supportedLangs, "
                        + "submit_count AS submitCount, accept_count AS acceptCount FROM cs_oj_problem WHERE status = 1 ");
        List<Object> args = new ArrayList<>();
        if (StringUtils.hasText(difficulty)) {
            sql.append("AND difficulty = ? ");
            args.add(difficulty.trim().toLowerCase());
        }
        if (StringUtils.hasText(category)) {
            sql.append("AND category = ? ");
            args.add(category.trim());
        }
        if (StringUtils.hasText(keyword)) {
            sql.append("AND (title LIKE ? OR tags LIKE ? OR category LIKE ?) ");
            String kw = "%" + keyword.trim() + "%";
            args.add(kw);
            args.add(kw);
            args.add(kw);
        }
        sql.append("ORDER BY id ASC");
        List<Map<String, Object>> list = jdbcTemplate.queryForList(sql.toString(), args.toArray());
        return success(Map.of("list", list, "total", list.size()));
    }

    /** 公开题目详情 */
    @GetMapping("/problems/{id}")
    public AjaxResult detail(@PathVariable Long id) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT id, slug, title, difficulty, category, tags, description, sample_input AS sampleInput, "
                        + "sample_output AS sampleOutput, starter_code_json AS starterCodeJson, test_cases_json AS testCasesJson, "
                        + "supported_langs AS supportedLangs, submit_count AS submitCount, accept_count AS acceptCount "
                        + "FROM cs_oj_problem WHERE id = ? AND status = 1",
                id);
        if (rows.isEmpty()) {
            throw new ServiceException("编程题不存在或已下架");
        }
        Map<String, Object> r = new LinkedHashMap<>(rows.get(0));
        r.put("starterCode", parseJson(r.remove("starterCodeJson")));
        Object parsedCases = parseJson(r.remove("testCasesJson"));
        // 剥离隐藏测试用例，仅向客户端返回公开示例用例
        if (parsedCases instanceof List<?> list) {
            List<Object> visibleCases = new ArrayList<>();
            for (Object tc : list) {
                if (tc instanceof Map<?, ?> m && Boolean.TRUE.equals(m.get("hidden"))) continue;
                visibleCases.add(tc);
            }
            r.put("testCases", visibleCases);
        } else {
            r.put("testCases", parsedCases);
        }
        return success(r);
    }

    /** 提交代码（JavaScript 保存浏览器沙箱实跑结果，其他语言执行 AI 用例干跑评审） */
    @RequiresLogin
    @PostMapping("/submit")
    public AjaxResult submit(@RequestBody Map<String, Object> body) {
        Long userId = SecurityUtils.getUserId();
        if (userId == null || userId <= 0) {
            throw new ServiceException("请先登录");
        }
        if (body == null || body.get("problemId") == null) {
            throw new ServiceException("题目ID不能为空");
        }
        Long problemId = com.zhiwen.common.core.utils.ParamUtils.longValue(body.get("problemId"));
        if (problemId == null) {
            throw new ServiceException("题目ID格式不正确");
        }
        String language = body.get("language") != null ? String.valueOf(body.get("language")).trim().toLowerCase() : "javascript";
        String code = body.get("code") != null ? String.valueOf(body.get("code")) : "";
        if (!StringUtils.hasText(code)) {
            throw new ServiceException("代码不能为空");
        }

        List<Map<String, Object>> pRows = jdbcTemplate.queryForList(
                "SELECT id, title, description, test_cases_json FROM cs_oj_problem WHERE id = ? AND status = 1",
                problemId);
        if (pRows.isEmpty()) {
            throw new ServiceException("编程题不存在");
        }
        Map<String, Object> prob = pRows.get(0);
        String judgeMode;
        String verdict;
        int passed;
        int total;
        int runtimeMs;
        String feedback;

        if ("javascript".equals(language) && body.get("clientSandboxResult") instanceof Map<?, ?> sr) {
            judgeMode = "browser_sandbox";
            passed = intOf(sr.get("passedCases"), 0);
            total = Math.max(1, intOf(sr.get("totalCases"), 1));
            runtimeMs = Math.max(0, intOf(sr.get("runtimeMs"), 0));
            verdict = String.valueOf(sr.get("verdict") != null ? sr.get("verdict") : (passed >= total ? "accepted" : "wrong_answer"));
            feedback = sr.get("feedback") != null ? String.valueOf(sr.get("feedback")) : "";
        } else {
            judgeMode = "ai_dry_run";
            aiHelper.checkAndConsumeQuota(userId, "oj_review");
            String testJson = String.valueOf(prob.get("test_cases_json"));
            String sysPrompt = "你是严谨的算法与SQL代码评审专家。当前服务器未安装本地多语言原生编译器，请诚实说明为「AI 用例干跑评审」，"
                    + "检查语法、边界条件、时间与空间复杂度，并逐个推演给定测试用例。最后一行明确标注：VERDICT: accepted 或 VERDICT: wrong_answer 或 VERDICT: reviewed。";
            String userPrompt = "题目：" + prob.get("title") + "\n描述：" + prob.get("description")
                    + "\n语言：" + language + "\n测试用例：" + testJson + "\n用户代码：\n```" + language + "\n" + code + "\n```";
            String aiReply = aiHelper.callAi(sysPrompt, userPrompt);
            if (StringUtils.hasText(aiReply)) {
                feedback = aiReply;
                // 仅匹配响应最后一行明确标注的 VERDICT，防止用户在代码注释中注入伪造 "VERDICT: ACCEPTED"
                String[] lines = aiReply.trim().split("\\r?\\n");
                String lastLine = lines.length > 0 ? lines[lines.length - 1].trim().toUpperCase() : "";
                if (lastLine.matches("^VERDICT:\\s*ACCEPTED\\b.*")) {
                    verdict = "accepted";
                    passed = 1;
                } else if (lastLine.matches("^VERDICT:\\s*WRONG_ANSWER\\b.*")) {
                    verdict = "wrong_answer";
                    passed = 0;
                } else {
                    verdict = "reviewed";
                    passed = 0;
                }
                total = 1;
            } else {
                // 无 LLM 可用时的诚实静态结构检查
                boolean looksValid = code.trim().length() >= 20 && (code.contains("return") || code.contains("SELECT") || code.contains("select"));
                verdict = looksValid ? "reviewed" : "wrong_answer";
                passed = 0;
                total = 1;
                feedback = looksValid
                        ? "【静态结构检查】当前大模型通道不可用，且服务器无 " + language.toUpperCase() + " 原生编译器。代码包含基础返回/查询结构，建议切换 JavaScript 体验浏览器隔离沙箱实跑验证用例。"
                        : "【静态结构检查】代码过短或缺少 return/SELECT 核心逻辑，请补全后再提交。";
            }
            runtimeMs = 0;
        }

        jdbcTemplate.update(
                "INSERT INTO cs_oj_submission (problem_id, user_id, language, judge_mode, code, verdict, passed_cases, total_cases, runtime_ms, feedback) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                problemId, userId, language, judgeMode, code, verdict, passed, total, runtimeMs, feedback);
        jdbcTemplate.update(
                "UPDATE cs_oj_problem SET submit_count = submit_count + 1, accept_count = accept_count + ? WHERE id = ?",
                "accepted".equals(verdict) ? 1 : 0, problemId);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("judgeMode", judgeMode);
        result.put("verdict", verdict);
        result.put("passedCases", passed);
        result.put("totalCases", total);
        result.put("runtimeMs", runtimeMs);
        result.put("feedback", feedback);
        return success(result);
    }

    @RequiresLogin
    @GetMapping("/submissions/my")
    public AjaxResult mySubmissions(@RequestParam(required = false) Long problemId) {
        Long userId = SecurityUtils.getUserId();
        String sql = "SELECT s.id, s.problem_id AS problemId, p.title AS problemTitle, s.language, s.judge_mode AS judgeMode, "
                + "s.verdict, s.passed_cases AS passedCases, s.total_cases AS totalCases, s.runtime_ms AS runtimeMs, "
                + "s.feedback, DATE_FORMAT(s.create_time, '%Y-%m-%d %H:%i:%s') AS createTime "
                + "FROM cs_oj_submission s JOIN cs_oj_problem p ON p.id = s.problem_id WHERE s.user_id = ? "
                + (problemId != null ? "AND s.problem_id = ? " : "")
                + "ORDER BY s.id DESC LIMIT 50";
        List<Map<String, Object>> rows = problemId != null
                ? jdbcTemplate.queryForList(sql, userId, problemId)
                : jdbcTemplate.queryForList(sql, userId);
        return success(rows);
    }

    @RequiresLogin
    @GetMapping("/stats")
    public AjaxResult myStats() {
        Long userId = SecurityUtils.getUserId();
        Integer totalSub = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM cs_oj_submission WHERE user_id = ?", Integer.class, userId);
        Integer acProblems = jdbcTemplate.queryForObject("SELECT COUNT(DISTINCT problem_id) FROM cs_oj_submission WHERE user_id = ? AND verdict = 'accepted'", Integer.class, userId);
        Integer totalProb = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM cs_oj_problem WHERE status = 1", Integer.class);
        return success(Map.of(
                "totalSubmissions", totalSub != null ? totalSub : 0,
                "solvedProblems", acProblems != null ? acProblems : 0,
                "totalProblems", totalProb != null ? totalProb : 0));
    }

    private Object parseJson(Object raw) {
        if (raw == null) return null;
        try {
            return objectMapper.readValue(String.valueOf(raw), Object.class);
        } catch (Exception e) {
            return raw;
        }
    }

    private static int intOf(Object val, int fallback) {
        if (val instanceof Number n) return n.intValue();
        try { return Integer.parseInt(String.valueOf(val)); } catch (Exception e) { return fallback; }
    }
}
