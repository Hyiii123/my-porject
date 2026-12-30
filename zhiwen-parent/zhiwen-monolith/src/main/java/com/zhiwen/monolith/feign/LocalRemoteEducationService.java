package com.zhiwen.monolith.feign;

import com.zhiwen.common.core.web.domain.AjaxResult;
import com.zhiwen.education.api.RemoteEducationService;
import com.zhiwen.education.service.IEduCourseService;
import com.zhiwen.education.service.IEduLearningService;
import com.zhiwen.education.service.IEduRecommendService;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;

/**
 * RemoteEducationService 进程内零网络开销实现（直连教育领域 Service，无需 HTTP/Nacos）。
 */
@Primary
@Service
public class LocalRemoteEducationService implements RemoteEducationService {

    private final IEduCourseService courseService;
    private final IEduLearningService learningService;
    private final IEduRecommendService recommendService;

    public LocalRemoteEducationService(
            @Lazy IEduCourseService courseService,
            @Lazy IEduLearningService learningService,
            @Lazy IEduRecommendService recommendService) {
        this.courseService = courseService;
        this.learningService = learningService;
        this.recommendService = recommendService;
    }

    @Override
    public AjaxResult getCourse(Long id) {
        return AjaxResult.success(courseService.legacyCourse(id));
    }

    @Override
    public AjaxResult enroll(Long courseId, Long userId, String source) {
        if (userId != null) {
            return AjaxResult.success(learningService.enrollCourseForUser(userId, courseId));
        }
        return AjaxResult.success(learningService.enrollCourse(courseId));
    }

    @Override
    public AjaxResult revokeEnrollment(Long courseId, Long userId, String source) {
        if (userId != null) {
            return AjaxResult.success(learningService.revokeCourseForUser(userId, courseId));
        }
        return AjaxResult.success(learningService.revokeCourse(courseId));
    }

    @Override
    public AjaxResult orchestrateAgentRecommend(Long userId, String targetRole, Integer limit, Integer difficulty, String source) {
        return AjaxResult.success(recommendService.orchestrateAgentRecommend(userId, targetRole, limit, difficulty));
    }

    @Override
    public AjaxResult searchCourses(String keyword, Integer pageSize) {
        Map<String, Object> params = new LinkedHashMap<>();
        if (keyword != null && !keyword.isBlank()) {
            params.put("keyword", keyword);
        }
        params.put("pageSize", pageSize != null ? pageSize : 5);
        return AjaxResult.success(courseService.portalCourses(params));
    }
}
