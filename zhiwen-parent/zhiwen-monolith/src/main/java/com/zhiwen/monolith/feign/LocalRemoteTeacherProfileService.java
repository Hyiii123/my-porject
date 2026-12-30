package com.zhiwen.monolith.feign;

import com.zhiwen.common.core.web.domain.AjaxResult;
import com.zhiwen.education.api.RemoteTeacherProfileService;
import com.zhiwen.education.service.IEduCourseService;
import java.util.Map;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;

/**
 * RemoteTeacherProfileService 进程内零网络开销实现。
 */
@Primary
@Service
public class LocalRemoteTeacherProfileService implements RemoteTeacherProfileService {

    private final IEduCourseService courseService;

    public LocalRemoteTeacherProfileService(@Lazy IEduCourseService courseService) {
        this.courseService = courseService;
    }

    @Override
    public AjaxResult getByUserId(Long userId, String source) {
        return AjaxResult.success(courseService.teacherProfile(userId));
    }

    @Override
    public AjaxResult save(Map<String, Object> profile, String source) {
        return AjaxResult.success(courseService.saveTeacherProfile(profile));
    }

    @Override
    public AjaxResult deleteByUserId(Long userId, String source) {
        courseService.deleteTeacherProfile(userId);
        return AjaxResult.success();
    }
}
