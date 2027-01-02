package com.zhiwen.education.controller;

import com.zhiwen.common.core.exception.ServiceException;
import com.zhiwen.common.core.web.controller.BaseController;
import com.zhiwen.common.core.web.domain.AjaxResult;
import com.zhiwen.common.security.annotation.RequiresLogin;
import com.zhiwen.common.security.utils.SecurityUtils;
import java.security.SecureRandom;
import java.time.LocalDate;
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
 * 学员成长闭环接口：课程评价、防伪电子证书、备考倒排计划与周报、学习小组打卡与互面、全站搜索、考试监考事件。
 */
@RestController
@RequestMapping("/growth")
public class PortalGrowthController extends BaseController {

    private static final String CERT_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final JdbcTemplate jdbcTemplate;

    public PortalGrowthController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    private Long uid() {
        Long id = SecurityUtils.getUserId();
        if (id == null || id <= 0) throw new ServiceException("请先登录");
        return id;
    }

    private String uname() {
        String n = SecurityUtils.getUsername();
        return StringUtils.hasText(n) ? n : "学员";
    }

    /** 公开查询课程真实评价与均分 */
    @GetMapping("/reviews/{courseId}")
    public AjaxResult listReviews(@PathVariable Long courseId) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT id, course_id AS courseId, user_id AS userId, nickname, rating, content, "
                        + "DATE_FORMAT(create_time, '%Y-%m-%d %H:%i') AS createTime "
                        + "FROM edu_course_review WHERE course_id = ? AND status = 1 ORDER BY id DESC LIMIT 100",
                courseId);
        double avg = rows.stream().mapToInt(r -> ((Number) r.get("rating")).intValue()).average().orElse(0.0);
        return success(Map.of(
                "list", rows,
                "total", rows.size(),
                "avgRating", Math.round(avg * 10.0) / 10.0));
    }

    /** 提交课程评价（内置敏感词实时初审） */
    @RequiresLogin
    @PostMapping("/reviews")
    public AjaxResult addReview(@RequestBody Map<String, Object> body) {
        Long userId = uid();
        if (body == null || body.get("courseId") == null) throw new ServiceException("课程ID不能为空");
        Long courseId = Long.valueOf(String.valueOf(body.get("courseId")));
        String content = body.get("content") != null ? String.valueOf(body.get("content")).trim() : "";
        if (!StringUtils.hasText(content)) throw new ServiceException("评价内容不能为空");
        int rating = body.get("rating") != null ? Math.max(1, Math.min(5, ((Number) body.get("rating")).intValue())) : 5;

        // 提交课程评价：付费课程校验已购，禁止覆盖管理员已驳回评价
        List<Map<String, Object>> courseRows = jdbcTemplate.queryForList(
                "SELECT is_free, price FROM edu_course WHERE id = ? AND del_flag = 0 LIMIT 1", courseId);
        if (!courseRows.isEmpty()) {
            int isFree = courseRows.get(0).get("is_free") instanceof Number n ? n.intValue() : 0;
            java.math.BigDecimal price = courseRows.get(0).get("price") instanceof java.math.BigDecimal b ? b : java.math.BigDecimal.ZERO;
            if (isFree != 1 && price.compareTo(java.math.BigDecimal.ZERO) > 0) {
                Integer enrolled = jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM edu_learning_record WHERE user_id = ? AND course_id = ? AND catalog_id IS NULL AND del_flag = 0",
                        Integer.class, userId, courseId);
                if (enrolled == null || enrolled == 0) {
                    throw new ServiceException("请先购买课程后再发表评价");
                }
            }
        }
        List<Map<String, Object>> existingRev = jdbcTemplate.queryForList(
                "SELECT status FROM edu_course_review WHERE course_id = ? AND user_id = ? LIMIT 1", courseId, userId);
        if (!existingRev.isEmpty() && Integer.valueOf(2).equals(((Number) existingRev.get(0).get("status")).intValue())) {
            throw new ServiceException("该评价已被审核驳回，如需申诉请联系客服");
        }
        String hitAction = checkSensitiveWords(content);
        if ("block".equals(hitAction)) {
            throw new ServiceException("内容包含违规或引流词汇，已被拦截，请修改后重发");
        }
        int status = "review".equals(hitAction) ? 0 : 1;
        jdbcTemplate.update(
                "INSERT INTO edu_course_review (course_id, user_id, nickname, rating, content, status) VALUES (?, ?, ?, ?, ?, ?) "
                        + "ON DUPLICATE KEY UPDATE nickname=VALUES(nickname), rating=VALUES(rating), content=VALUES(content), status=VALUES(status), create_time=CURRENT_TIMESTAMP",
                courseId, userId, uname(), rating, content, status);
        String msg = status == 1 ? "评价已发布" : "评价触发关键词复核，已提交人工审核";
        return AjaxResult.success(msg, Map.of("status", status));
    }

    /** 签发可核验的完课/能力认证电子证书 */
    @RequiresLogin
    @PostMapping("/certificates/issue")
    public AjaxResult issueCertificate(@RequestBody(required = false) Map<String, Object> body) {
        Long userId = uid();
        String certType = body != null && body.get("certType") != null ? String.valueOf(body.get("certType")).trim() : "skill_profile";
        Long courseId = body != null && body.get("courseId") != null ? Long.valueOf(String.valueOf(body.get("courseId"))) : null;

        Integer completedCourses = jdbcTemplate.queryForObject(
                "SELECT COUNT(DISTINCT course_id) FROM edu_learning_record WHERE user_id = ? AND catalog_id IS NULL AND del_flag = 0 AND progress_percent >= 80",
                Integer.class, userId);
        Integer examPassed = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM edu_exam_record WHERE user_id = ? AND del_flag = 0 AND score >= 60",
                Integer.class, userId);
        Integer notesCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM edu_note WHERE user_id = ? AND del_flag = 0",
                Integer.class, userId);

        String title;
        String summary;
        if ("course".equals(certType) && courseId != null) {
            Integer qualified = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM edu_learning_record WHERE user_id = ? AND course_id = ? AND catalog_id IS NULL AND del_flag = 0 AND (status = 2 OR progress_percent >= 80)",
                    Integer.class, userId, courseId);
            if (qualified == null || qualified == 0) {
                throw new ServiceException("需完成该课程至少 80% 进度后方可签发结业证书");
            }
            List<Map<String, Object>> cs = jdbcTemplate.queryForList("SELECT course_name FROM edu_course WHERE id = ? LIMIT 1", courseId);
            String cname = cs.isEmpty() ? ("课程 #" + courseId) : String.valueOf(cs.get(0).get("course_name"));
            title = "《" + cname + "》结业证书";
            summary = "已通过平台核验完成《" + cname + "》核心课程学习与评测。";
        } else {
            certType = "skill_profile";
            courseId = null;
            if ((completedCourses == null || completedCourses == 0) && (examPassed == null || examPassed == 0)) {
                throw new ServiceException("至少完成 1 门课程（≥80%）或通过 1 场测评后方可签发综合能力认证卡");
            }
            title = "智问学伴 · 软件工程综合能力认证卡";
            summary = "基于真实学习进度、测验成绩与技术问答记录生成的可核验数字档案。";
        }

        List<Map<String, Object>> existingCert = courseId == null
                ? jdbcTemplate.queryForList("SELECT cert_no AS certNo, title FROM edu_certificate WHERE user_id = ? AND cert_type = ? AND course_id IS NULL LIMIT 1", userId, certType)
                : jdbcTemplate.queryForList("SELECT cert_no AS certNo, title FROM edu_certificate WHERE user_id = ? AND cert_type = ? AND course_id = ? LIMIT 1", userId, certType, courseId);
        if (!existingCert.isEmpty()) {
            return AjaxResult.success("已存在有效证书", existingCert.get(0));
        }

        String certNo = generateCertNo();
        String metricsJson = String.format("{\"completedCourses\":%d,\"examPassed\":%d,\"notesCount\":%d}",
                completedCourses != null ? completedCourses : 0,
                examPassed != null ? examPassed : 0,
                notesCount != null ? notesCount : 0);

        jdbcTemplate.update(
                "INSERT INTO edu_certificate (cert_no, user_id, holder_name, course_id, cert_type, title, summary, metrics_json, status) VALUES (?, ?, ?, ?, ?, ?, ?, ?, 1)",
                certNo, userId, uname(), courseId, certType, title, summary, metricsJson);
        return AjaxResult.success("电子证书签发成功", Map.of("certNo", certNo, "title", title));
    }

    @RequiresLogin
    @GetMapping("/certificates/my")
    public AjaxResult myCertificates() {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT id, cert_no AS certNo, holder_name AS holderName, course_id AS courseId, cert_type AS certType, "
                        + "title, summary, metrics_json AS metricsJson, DATE_FORMAT(issued_at, '%Y-%m-%d %H:%i:%s') AS issuedAt, status "
                        + "FROM edu_certificate WHERE user_id = ? ORDER BY id DESC",
                uid());
        return success(rows);
    }

    /** 公开证书防伪核验接口 */
    @GetMapping("/certificates/verify/{certNo}")
    public AjaxResult verifyCertificate(@PathVariable String certNo) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT cert_no AS certNo, holder_name AS holderName, cert_type AS certType, title, summary, "
                        + "metrics_json AS metricsJson, DATE_FORMAT(issued_at, '%Y-%m-%d %H:%i:%s') AS issuedAt, status "
                        + "FROM edu_certificate WHERE cert_no = ? LIMIT 1",
                certNo.trim());
        if (rows.isEmpty()) {
            return AjaxResult.error(404, "未检索到该证书编号，请核对后重试");
        }
        return success(rows.get(0));
    }

    /** 备考倒排计划 */
    @RequiresLogin
    @GetMapping("/plan")
    public AjaxResult getPlan() {
        Long userId = uid();
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT target_role AS targetRole, DATE_FORMAT(target_offer_date, '%Y-%m-%d') AS targetOfferDate, "
                        + "daily_minutes AS dailyMinutes, daily_questions AS dailyQuestions, "
                        + "weekly_interviews AS weeklyInterviews, focus_tracks AS focusTracks "
                        + "FROM edu_study_plan_goal WHERE user_id = ? LIMIT 1",
                userId);
        return success(rows.isEmpty() ? Map.of() : rows.get(0));
    }

    @RequiresLogin
    @PostMapping("/plan")
    public AjaxResult savePlan(@RequestBody Map<String, Object> body) {
        Long userId = uid();
        String role = str(body, "targetRole", "Java 后端开发");
        String offerDate = str(body, "targetOfferDate", "");
        int dailyMin = intVal(body.get("dailyMinutes"), 90);
        int dailyQ = intVal(body.get("dailyQuestions"), 10);
        int weeklyInt = intVal(body.get("weeklyInterviews"), 2);
        String tracks = str(body, "focusTracks", "");
        jdbcTemplate.update(
                "INSERT INTO edu_study_plan_goal (user_id, target_role, target_offer_date, daily_minutes, daily_questions, weekly_interviews, focus_tracks) "
                        + "VALUES (?, ?, NULLIF(?, ''), ?, ?, ?, ?) "
                        + "ON DUPLICATE KEY UPDATE target_role=VALUES(target_role), target_offer_date=VALUES(target_offer_date), "
                        + "daily_minutes=VALUES(daily_minutes), daily_questions=VALUES(daily_questions), weekly_interviews=VALUES(weekly_interviews), focus_tracks=VALUES(focus_tracks)",
                userId, role, offerDate, Math.max(15, dailyMin), Math.max(1, dailyQ), Math.max(1, weeklyInt), tracks);
        return AjaxResult.success("备考计划已保存");
    }

    /** 真实 7 天学习周报 */
    @RequiresLogin
    @GetMapping("/weekly-report")
    public AjaxResult weeklyReport() {
        Long userId = uid();
        Integer learnSec = jdbcTemplate.queryForObject(
                "SELECT COALESCE(SUM(learn_duration_seconds), 0) FROM edu_learning_record WHERE user_id = ? AND update_time >= DATE_SUB(NOW(), INTERVAL 7 DAY)",
                Integer.class, userId);
        Integer activeCourses = jdbcTemplate.queryForObject(
                "SELECT COUNT(DISTINCT course_id) FROM edu_learning_record WHERE user_id = ? AND update_time >= DATE_SUB(NOW(), INTERVAL 7 DAY)",
                Integer.class, userId);
        Integer exams = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM edu_exam_record WHERE user_id = ? AND create_time >= DATE_SUB(NOW(), INTERVAL 7 DAY)",
                Integer.class, userId);
        Integer checkins = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM edu_study_checkin WHERE user_id = ? AND checkin_date >= DATE_SUB(CURDATE(), INTERVAL 7 DAY)",
                Integer.class, userId);
        Integer notes = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM edu_note WHERE user_id = ? AND create_time >= DATE_SUB(NOW(), INTERVAL 7 DAY)",
                Integer.class, userId);
        return success(Map.of(
                "learnMinutes", (learnSec != null ? learnSec : 0) / 60,
                "activeCourses", activeCourses != null ? activeCourses : 0,
                "examsTaken", exams != null ? exams : 0,
                "checkins", checkins != null ? checkins : 0,
                "notesWritten", notes != null ? notes : 0,
                "weekEnd", LocalDate.now().toString()));
    }

    /** 公开学习小组列表 */
    @GetMapping("/groups")
    public AjaxResult listGroups(@RequestParam(required = false) String track) {
        String sql = "SELECT id, name, track, description, peer_mock_open AS peerMockOpen, owner_name AS ownerName, "
                + "member_count AS memberCount, DATE_FORMAT(create_time, '%Y-%m-%d') AS createTime "
                + "FROM edu_study_group WHERE status = 1 "
                + (StringUtils.hasText(track) ? "AND track = ? " : "")
                + "ORDER BY member_count DESC, id ASC";
        List<Map<String, Object>> rows = StringUtils.hasText(track)
                ? jdbcTemplate.queryForList(sql, track.trim())
                : jdbcTemplate.queryForList(sql);
        Long userId = SecurityUtils.getUserId();
        if (userId != null && userId > 0) {
            List<Map<String, Object>> joined = jdbcTemplate.queryForList(
                    "SELECT group_id, streak_days, mock_ready, DATE_FORMAT(last_checkin_date, '%Y-%m-%d') AS lastDate "
                            + "FROM edu_study_group_member WHERE user_id = ?", userId);
            Map<Long, Map<String, Object>> jMap = new LinkedHashMap<>();
            for (Map<String, Object> j : joined) jMap.put(((Number) j.get("group_id")).longValue(), j);
            for (Map<String, Object> g : rows) {
                Map<String, Object> jm = jMap.get(((Number) g.get("id")).longValue());
                g.put("joined", jm != null);
                g.put("streakDays", jm != null ? jm.get("streak_days") : 0);
                g.put("checkedToday", jm != null && LocalDate.now().toString().equals(String.valueOf(jm.get("lastDate"))));
            }
        }
        return success(rows);
    }

    @RequiresLogin
    @org.springframework.transaction.annotation.Transactional
    @PostMapping("/groups")
    public AjaxResult createGroup(@RequestBody Map<String, Object> body) {
        Long userId = uid();
        String name = str(body, "name", "");
        if (!StringUtils.hasText(name)) throw new ServiceException("小组名称不能为空");
        String track = str(body, "track", "Java 后端");
        String desc = str(body, "description", "");
        org.springframework.jdbc.support.KeyHolder kh = new org.springframework.jdbc.support.GeneratedKeyHolder();
        jdbcTemplate.update(con -> {
            java.sql.PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO edu_study_group (name, track, description, peer_mock_open, owner_id, owner_name, member_count, status) VALUES (?, ?, ?, 1, ?, ?, 1, 1)",
                    java.sql.Statement.RETURN_GENERATED_KEYS);
            ps.setString(1, name);
            ps.setString(2, track);
            ps.setString(3, desc);
            ps.setLong(4, userId);
            ps.setString(5, uname());
            return ps;
        }, kh);
        Number key = kh.getKey();
        Long gid = key != null ? key.longValue() : null;
        if (gid != null) {
            jdbcTemplate.update("INSERT IGNORE INTO edu_study_group_member (group_id, user_id, user_name, mock_ready) VALUES (?, ?, ?, 1)",
                    gid, userId, uname());
        }
        return AjaxResult.success("学习小组已创建", Map.of("id", gid != null ? gid : 0L));
    }

    @RequiresLogin
    @PostMapping("/groups/{id}/join")
    public AjaxResult joinGroup(@PathVariable Long id) {
        Long userId = uid();
        int ins = jdbcTemplate.update(
                "INSERT IGNORE INTO edu_study_group_member (group_id, user_id, user_name, mock_ready) VALUES (?, ?, ?, 0)",
                id, userId, uname());
        if (ins > 0) {
            jdbcTemplate.update("UPDATE edu_study_group SET member_count = member_count + 1 WHERE id = ?", id);
        }
        return AjaxResult.success(ins > 0 ? "已加入小组" : "你已在该小组中");
    }

    @RequiresLogin
    @PostMapping("/groups/{id}/checkin")
    public AjaxResult checkin(@PathVariable Long id, @RequestBody(required = false) Map<String, Object> body) {
        Long userId = uid();
        String summary = body != null ? str(body, "summary", "完成今日课程与刷题打卡") : "完成今日课程与刷题打卡";
        jdbcTemplate.update("INSERT IGNORE INTO edu_study_group_member (group_id, user_id, user_name) VALUES (?, ?, ?)", id, userId, uname());
        int ins = jdbcTemplate.update(
                "INSERT IGNORE INTO edu_study_checkin (group_id, user_id, checkin_date, summary) VALUES (?, ?, CURDATE(), ?)",
                id, userId, summary);
        if (ins > 0) {
            jdbcTemplate.update(
                    "UPDATE edu_study_group_member SET streak_days = IF(last_checkin_date = DATE_SUB(CURDATE(), INTERVAL 1 DAY), streak_days + 1, 1), last_checkin_date = CURDATE() WHERE group_id = ? AND user_id = ?",
                    id, userId);
            return AjaxResult.success("打卡成功，连续天数 +1");
        }
        return AjaxResult.success("今日已完成打卡");
    }

    /** 公开全站统一搜索（课程 + 问答 + 公开笔记；前端并行合并题库与面经） */
    @GetMapping("/search")
    public AjaxResult unifiedSearch(@RequestParam String q) {
        String kw = "%" + (q == null ? "" : q.trim()) + "%";
        if (!StringUtils.hasText(q)) {
            return success(Map.of("courses", List.of(), "questions", List.of(), "notes", List.of()));
        }
        List<Map<String, Object>> courses = jdbcTemplate.queryForList(
                "SELECT id, course_name AS name, cover_url AS coverUrl, price, learner_count AS soldCount, is_free AS free FROM edu_course WHERE status = 1 AND del_flag = 0 AND (course_name LIKE ? OR description LIKE ?) LIMIT 12",
                kw, kw);
        List<Map<String, Object>> questions = jdbcTemplate.queryForList(
                "SELECT id, title, reply_count AS replyCount, view_count AS viewCount, DATE_FORMAT(create_time, '%Y-%m-%d') AS createTime FROM edu_question WHERE hidden = 0 AND del_flag = 0 AND (title LIKE ? OR content LIKE ?) LIMIT 12",
                kw, kw);
        List<Map<String, Object>> notes = jdbcTemplate.queryForList(
                "SELECT id, course_id AS courseId, title, like_count AS likeCount, DATE_FORMAT(create_time, '%Y-%m-%d') AS createTime FROM edu_note WHERE visibility = 1 AND hidden = 0 AND del_flag = 0 AND (title LIKE ? OR content LIKE ?) LIMIT 10",
                kw, kw);
        return success(Map.of("courses", courses, "questions", questions, "notes", notes));
    }

    /** 考试防作弊监考事件上报（强制校验考卷归属权，防止诬陷他人） */
    @RequiresLogin
    @PostMapping("/exams/proctor-event")
    public AjaxResult reportProctorEvent(@RequestBody Map<String, Object> body) {
        Long userId = uid();
        if (body == null || body.get("examRecordId") == null) throw new ServiceException("examRecordId 不能为空");
        Long recordId = Long.valueOf(String.valueOf(body.get("examRecordId")));
        Integer owned = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM edu_exam_record WHERE id = ? AND user_id = ? AND del_flag = 0",
                Integer.class, recordId, userId);
        if (owned == null || owned == 0) {
            throw new ServiceException("无权上报他人考试记录的监考事件", 403);
        }
        jdbcTemplate.update(
                "INSERT INTO edu_exam_proctor_event (exam_record_id, user_id, event_type, detail) VALUES (?, ?, ?, ?)",
                recordId, userId,
                str(body, "eventType", "tab_switch"), str(body, "detail", ""));
        return success();
    }

    private String checkSensitiveWords(String content) {
        try {
            List<Map<String, Object>> words = jdbcTemplate.queryForList(
                    "SELECT word, action FROM edu_sensitive_word WHERE enabled = 1");
            boolean needReview = false;
            for (Map<String, Object> w : words) {
                String word = String.valueOf(w.get("word"));
                if (StringUtils.hasText(word) && content.contains(word)) {
                    if ("block".equals(String.valueOf(w.get("action")))) return "block";
                    needReview = true;
                }
            }
            return needReview ? "review" : "pass";
        } catch (Exception e) {
            return "pass";
        }
    }

    private String generateCertNo() {
        StringBuilder sb = new StringBuilder("ZW-" + java.time.LocalDate.now().getYear() + "-");
        for (int i = 0; i < 8; i++) sb.append(CERT_CHARS.charAt(RANDOM.nextInt(CERT_CHARS.length())));
        return sb.toString();
    }

    private static String str(Map<String, Object> m, String key, String def) {
        if (m == null || m.get(key) == null) return def;
        String s = String.valueOf(m.get(key)).trim();
        return s.isEmpty() ? def : s;
    }

    private static int intVal(Object v, int def) {
        if (v instanceof Number n) return n.intValue();
        try { return Integer.parseInt(String.valueOf(v)); } catch (Exception e) { return def; }
    }
}
