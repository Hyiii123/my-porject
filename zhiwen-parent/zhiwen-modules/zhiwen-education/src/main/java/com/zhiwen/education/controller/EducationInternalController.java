package com.zhiwen.education.controller;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.zhiwen.common.core.web.controller.BaseController;
import com.zhiwen.common.core.web.domain.AjaxResult;
import com.zhiwen.common.security.annotation.InnerAuth;
import com.zhiwen.education.service.IEduCourseService;
import com.zhiwen.education.service.IEduLearningService;
import com.zhiwen.education.service.IEduRecommendService;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 教育服务内部接口，只供微服务间 Feign 调用。 */
@RestController
@RequestMapping("/internal")
public class EducationInternalController extends BaseController {

    private final IEduCourseService courseService;
    private final IEduRecommendService recommendService;
    private final IEduLearningService learningService;

    @Autowired(required = false)
    private JdbcTemplate jdbcTemplate;

    public EducationInternalController(IEduCourseService courseService,
                                       IEduRecommendService recommendService,
                                       IEduLearningService learningService) {
        this.courseService = courseService;
        this.recommendService = recommendService;
        this.learningService = learningService;
    }

    @InnerAuth
    @GetMapping("/teachers/by-user/{userId}")
    public AjaxResult teacherByUser(@PathVariable Long userId) {
        return success(courseService.teacherProfile(userId));
    }

    @InnerAuth
    @PostMapping("/teachers/profile")
    public AjaxResult saveTeacher(@RequestBody Map<String, Object> profile) {
        return success(courseService.saveTeacherProfile(profile));
    }

    @InnerAuth
    @DeleteMapping("/teachers/by-user/{userId}")
    public AjaxResult deleteTeacher(@PathVariable Long userId) {
        courseService.deleteTeacherProfile(userId);
        return success();
    }

    /** 触发多智能体协同推荐与路径规划 (供客服/其他微服务 Feign 调用) */
    @InnerAuth
    @PostMapping("/ai/agent/orchestrate")
    public AjaxResult orchestrateAgentRecommend(
            @RequestParam(value = "userId", required = false) Long userId,
            @RequestParam(value = "targetRole", required = false) String targetRole,
            @RequestParam(value = "limit", required = false, defaultValue = "4") Integer limit,
            @RequestParam(value = "difficulty", required = false) Integer difficulty) {
        return success(recommendService.orchestrateAgentRecommend(userId, targetRole, limit, difficulty));
    }

    /** 供 Zhiwen-MQ / 内部微服务调用：为指定用户开通课程学习权限 (受 @InnerAuth 保护) */
    @InnerAuth
    @PostMapping("/enrollments/{courseId}")
    public AjaxResult enrollCourseForUser(
            @PathVariable Long courseId,
            @RequestParam(value = "userId", required = false) Long userId) {
        if (userId != null) {
            return success(learningService.enrollCourseForUser(userId, courseId));
        }
        return success(learningService.enrollCourse(courseId));
    }

    /** 供 Zhiwen-MQ / 内部微服务调用：为指定用户撤销课程学习权限与学情 (受 @InnerAuth 保护) */
    @InnerAuth
    @PostMapping("/enrollments/{courseId}/revoke")
    public AjaxResult revokeCourseForUser(
            @PathVariable Long courseId,
            @RequestParam(value = "userId", required = false) Long userId) {
        if (userId != null) {
            return success(learningService.revokeCourseForUser(userId, courseId));
        }
        return success(learningService.revokeCourse(courseId));
    }

    /** 供 Zhiwen-MQ 调用：幂等发放完课奖励学分（防重复发分） */
    @InnerAuth
    @PostMapping("/courses/{courseId}/complete-reward")
    public AjaxResult grantCourseCompleteReward(
            @PathVariable Long courseId,
            @RequestParam("userId") Long userId,
            @RequestParam(value = "points", defaultValue = "50") int points) {
        if (jdbcTemplate == null || userId == null || courseId == null) {
            return AjaxResult.success("skipped");
        }
        String bizId = String.valueOf(courseId);
        Integer existing = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM edu_points_ledger WHERE user_id = ? AND source_type = 'course_complete' AND biz_id = ?",
                Integer.class, userId, bizId);
        if (existing != null && existing > 0) {
            return AjaxResult.success("already_granted");
        }
        Integer bal = jdbcTemplate.queryForObject(
                "SELECT COALESCE(balance_after, 0) FROM edu_points_ledger WHERE user_id = ? ORDER BY id DESC LIMIT 1",
                Integer.class, userId);
        int safePoints = Math.max(0, Math.min(points, 500));
        int nextBal = (bal != null ? bal : 0) + safePoints;
        jdbcTemplate.update(
                "INSERT INTO edu_points_ledger (id, user_id, change_amount, balance_after, source_type, biz_id, remark, create_time) "
                        + "VALUES (?, ?, ?, ?, 'course_complete', ?, ?, NOW())",
                IdWorker.getId(), userId, safePoints, nextBal, bizId, "完成课程 #" + courseId + " 奖励");
        return AjaxResult.success("granted");
    }
}
