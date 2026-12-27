package com.zhiwen.education.controller;

import com.zhiwen.common.core.web.controller.BaseController;
import com.zhiwen.common.core.web.domain.AjaxResult;
import com.zhiwen.common.security.annotation.InnerAuth;
import com.zhiwen.education.service.IEduCourseService;
import com.zhiwen.education.service.IEduLearningService;
import com.zhiwen.education.service.IEduRecommendService;
import java.util.Map;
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
}
