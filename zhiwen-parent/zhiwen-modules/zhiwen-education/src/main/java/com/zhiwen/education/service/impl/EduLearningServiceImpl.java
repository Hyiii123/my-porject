package com.zhiwen.education.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zhiwen.education.domain.EduCourse;
import com.zhiwen.education.domain.EduCourseCatalog;
import com.zhiwen.education.domain.EduLearningPlan;
import com.zhiwen.education.domain.EduLearningRecord;
import com.zhiwen.education.mapper.EduCourseCatalogMapper;
import com.zhiwen.education.mapper.EduCourseMapper;
import com.zhiwen.education.mapper.EduLearningPlanMapper;
import com.zhiwen.education.mapper.EduLearningRecordMapper;
import com.zhiwen.education.service.IEduCourseService;
import com.zhiwen.education.service.IEduLearningService;
import com.zhiwen.common.security.utils.SecurityUtils;
import lombok.extern.slf4j.Slf4j;
import com.alibaba.fastjson2.JSON;
import com.zhiwen.education.mq.EduRocketMQConstants;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Primary;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.*;

import static com.zhiwen.education.service.support.EduUtils.*;

/**
 * 学习进度、选课报名与学习计划领域服务实现
 */
@Slf4j
@Service
@Primary
public class EduLearningServiceImpl implements IEduLearningService {

    private static final int ENABLED = 1;

    private final EduLearningRecordMapper learningMapper;
    private final EduLearningPlanMapper planMapper;
    private final EduCourseMapper courseMapper;
    private final EduCourseCatalogMapper catalogMapper;
    private final IEduCourseService courseService;

    @Autowired(required = false)
    private RocketMQTemplate rocketMQTemplate;

    @Autowired(required = false)
    private com.zhiwen.common.redis.service.RedisService redisService;

    public EduLearningServiceImpl(EduLearningRecordMapper learningMapper,
                                  EduLearningPlanMapper planMapper,
                                  EduCourseMapper courseMapper,
                                  EduCourseCatalogMapper catalogMapper,
                                  IEduCourseService courseService) {
        this.learningMapper = learningMapper;
        this.planMapper = planMapper;
        this.courseMapper = courseMapper;
        this.catalogMapper = catalogMapper;
        this.courseService = courseService;
    }

    @Override
    public Map<String, Object> learningCourse(Long courseId) {
        Long userId = currentUserId();
        if (userId == null || courseId == null) {
            return null;
        }
        // 优先返回课程级汇总记录 (catalog_id IS NULL)，避免误把单个已学完小节的 95%/100% 当作整门课进度
        EduLearningRecord summary = learningMapper.selectOne(new LambdaQueryWrapper<EduLearningRecord>()
                .eq(EduLearningRecord::getUserId, userId)
                .eq(EduLearningRecord::getCourseId, courseId)
                .isNull(EduLearningRecord::getCatalogId)
                .orderByDesc(EduLearningRecord::getUpdateTime)
                .last("limit 1"));
        List<EduLearningRecord> lessonRecords = learningMapper.selectList(new LambdaQueryWrapper<EduLearningRecord>()
                .eq(EduLearningRecord::getUserId, userId)
                .eq(EduLearningRecord::getCourseId, courseId)
                .isNotNull(EduLearningRecord::getCatalogId)
                .orderByDesc(EduLearningRecord::getLastLearnTime)
                .orderByDesc(EduLearningRecord::getUpdateTime));
        if (summary != null) {
            EduLearningRecord view = new EduLearningRecord();
            view.setId(summary.getId());
            view.setUserId(summary.getUserId());
            view.setCourseId(summary.getCourseId());
            view.setCatalogId(lessonRecords.isEmpty() ? summary.getCatalogId() : lessonRecords.get(0).getCatalogId());
            view.setProgressPercent(summary.getProgressPercent());
            view.setProgressSeconds(summary.getProgressSeconds());
            view.setLearnDurationSeconds(summary.getLearnDurationSeconds());
            view.setCompletedLessons(summary.getCompletedLessons());
            view.setTotalLessons(summary.getTotalLessons());
            view.setStatus(summary.getStatus());
            view.setLastLearnTime(summary.getLastLearnTime());
            view.setCreateTime(summary.getCreateTime());
            view.setUpdateTime(summary.getUpdateTime());
            return learningView(view);
        }
        if (lessonRecords.isEmpty()) {
            return null;
        }
        int totalLessons = courseService.courseLessonCount(courseId);
        long completedCount = lessonRecords.stream()
                .filter(r -> (r.getProgressPercent() != null && r.getProgressPercent().compareTo(BigDecimal.valueOf(90)) >= 0)
                        || Integer.valueOf(2).equals(r.getStatus()))
                .count();
        EduLearningRecord latest = lessonRecords.get(0);
        EduLearningRecord aggregated = new EduLearningRecord();
        aggregated.setId(latest.getId());
        aggregated.setUserId(userId);
        aggregated.setCourseId(courseId);
        aggregated.setCatalogId(latest.getCatalogId());
        aggregated.setCompletedLessons((int) completedCount);
        int safeTotal = totalLessons > 0 ? totalLessons : Math.max(1, (int) completedCount);
        aggregated.setTotalLessons(safeTotal);
        BigDecimal pct = BigDecimal.valueOf(completedCount * 100.0 / safeTotal).setScale(2, RoundingMode.HALF_UP);
        aggregated.setProgressPercent(pct.min(BigDecimal.valueOf(100)));
        aggregated.setProgressSeconds(latest.getProgressSeconds());
        aggregated.setLearnDurationSeconds(lessonRecords.stream().mapToInt(r -> defaultValue(r.getLearnDurationSeconds(), 0)).sum());
        aggregated.setStatus(aggregated.getProgressPercent().compareTo(BigDecimal.valueOf(100)) >= 0 ? 2 : 1);
        aggregated.setLastLearnTime(latest.getLastLearnTime());
        aggregated.setCreateTime(latest.getCreateTime());
        aggregated.setUpdateTime(latest.getUpdateTime());
        return learningView(aggregated);
    }

    @Override
    public Map<String, Object> learningRecord(Long lessonId) {
        require(lessonId != null, "小节编号不能为空");
        EduLearningRecord record = learningMapper.selectOne(new LambdaQueryWrapper<EduLearningRecord>()
                .eq(EduLearningRecord::getUserId, currentUserId())
                .eq(EduLearningRecord::getCatalogId, lessonId)
                .orderByDesc(EduLearningRecord::getUpdateTime)
                .last("limit 1"));
        return record == null ? null : learningView(record);
    }

    @Override
    @Transactional
    public Map<String, Object> enrollCourse(Long courseId) {
        return enrollCourseForUser(requireCurrentUserId(), courseId);
    }

    @Override
    @Transactional
    public Map<String, Object> enrollCourseForUser(Long userId, Long courseId) {
        if (userId == null || courseId == null) {
            return Map.of();
        }
        EduCourse course = courseService.requireCourse(courseId);
        EduLearningRecord record = learningMapper.selectOne(new LambdaQueryWrapper<EduLearningRecord>()
                .eq(EduLearningRecord::getUserId, userId)
                .eq(EduLearningRecord::getCourseId, courseId)
                .orderByDesc(EduLearningRecord::getUpdateTime)
                .last("limit 1"));
        if (record != null) {
            return learningView(record);
        }
        LocalDateTime now = LocalDateTime.now();
        record = new EduLearningRecord();
        record.setId(newId());
        record.setUserId(userId);
        record.setCourseId(courseId);
        record.setCatalogId(null);
        record.setProgressPercent(BigDecimal.ZERO);
        record.setProgressSeconds(0);
        record.setLearnDurationSeconds(0);
        record.setCompletedLessons(0);
        record.setTotalLessons(defaultValue(course.getLessonCount(), 0));
        record.setStatus(ENABLED);
        record.setLastLearnTime(now);
        record.setCreateTime(now);
        record.setUpdateTime(now);
        record.setDelFlag(0);
        record.setVersion(0);
        learningMapper.insert(record);
        return learningView(record);
    }

    @Override
    @Transactional
    public Map<String, Object> revokeCourse(Long courseId) {
        return revokeCourseForUser(requireCurrentUserId(), courseId);
    }

    @Override
    @Transactional
    public Map<String, Object> revokeCourseForUser(Long userId, Long courseId) {
        if (userId == null || courseId == null) {
            return Map.of();
        }
        learningMapper.delete(new LambdaQueryWrapper<EduLearningRecord>()
                .eq(EduLearningRecord::getUserId, userId)
                .eq(EduLearningRecord::getCourseId, courseId));
        planMapper.delete(new LambdaQueryWrapper<EduLearningPlan>()
                .eq(EduLearningPlan::getUserId, userId)
                .eq(EduLearningPlan::getCourseId, courseId));
        return Map.of("revoked", true, "courseId", courseId, "userId", userId);
    }

    @Override
    @Transactional
    public Map<String, Object> restartLearning(Long courseId) {
        EduCourse course = courseService.requireCourse(courseId);
        Long userId = requireCurrentUserId();
        List<EduLearningRecord> records = learningMapper.selectList(new LambdaQueryWrapper<EduLearningRecord>()
                .eq(EduLearningRecord::getUserId, userId)
                .eq(EduLearningRecord::getCourseId, courseId)
                .orderByAsc(EduLearningRecord::getCatalogId)
                .orderByDesc(EduLearningRecord::getUpdateTime));
        require(!records.isEmpty(), "未找到该课程的学习记录");

        LocalDateTime now = LocalDateTime.now();
        int totalLessons = defaultValue(course.getLessonCount(), 0);
        for (EduLearningRecord record : records) {
            record.setProgressPercent(BigDecimal.ZERO);
            record.setProgressSeconds(0);
            record.setLearnDurationSeconds(0);
            record.setCompletedLessons(0);
            record.setTotalLessons(totalLessons);
            record.setStatus(ENABLED);
            record.setLastLearnTime(now);
            record.setUpdateTime(now);
            learningMapper.updateById(record);
        }

        List<EduLearningPlan> plans = planMapper.selectList(new LambdaQueryWrapper<EduLearningPlan>()
                .eq(EduLearningPlan::getUserId, userId)
                .eq(EduLearningPlan::getCourseId, courseId));
        for (EduLearningPlan plan : plans) {
            plan.setProgressPercent(BigDecimal.ZERO);
            plan.setStatus(ENABLED);
            plan.setUpdateTime(now);
            planMapper.updateById(plan);
        }

        EduLearningRecord summary = records.stream()
                .filter(item -> item.getCatalogId() == null)
                .findFirst()
                .orElse(records.get(0));
        return learningView(summary);
    }

    @Override
    public Map<String, Object> learningPage(long pageNo, long pageSize, boolean current) {
        Long userId = currentUserId();
        if (userId == null) {
            return pageView(0, Collections.emptyList());
        }
        String cacheKey = "edu:learning:page:" + userId + ":" + pageNo + ":" + pageSize + ":" + current;
        if (redisService != null) {
            Map<String, Object> cached = redisService.getCacheObject(cacheKey);
            if (cached != null && !cached.isEmpty()) {
                return cached;
            }
        }
        List<EduLearningRecord> allRecords = learningMapper.selectList(new LambdaQueryWrapper<EduLearningRecord>()
                .eq(EduLearningRecord::getUserId, userId)
                .orderByDesc(EduLearningRecord::getLastLearnTime)
                .orderByDesc(EduLearningRecord::getUpdateTime));

        Map<Long, EduLearningRecord> summaryByCourse = new HashMap<>();
        Map<Long, List<EduLearningRecord>> lessonsByCourse = new HashMap<>();
        List<Long> courseOrder = new ArrayList<>();
        Set<Long> seenCourses = new HashSet<>();
        for (EduLearningRecord record : allRecords) {
            Long cid = record.getCourseId();
            if (cid == null) continue;
            if (seenCourses.add(cid)) {
                courseOrder.add(cid);
            }
            if (record.getCatalogId() == null) {
                summaryByCourse.putIfAbsent(cid, record);
            } else {
                lessonsByCourse.computeIfAbsent(cid, k -> new ArrayList<>()).add(record);
            }
        }

        List<EduLearningRecord> distinctList = new ArrayList<>(courseOrder.size());
        for (Long cid : courseOrder) {
            EduLearningRecord summary = summaryByCourse.get(cid);
            List<EduLearningRecord> lessons = lessonsByCourse.getOrDefault(cid, Collections.emptyList());
            if (summary != null) {
                // 以课程级汇总行为进度权威来源，严禁单小节记录的 95%/100% 覆盖整门课进度
                EduLearningRecord copy = new EduLearningRecord();
                copy.setId(summary.getId());
                copy.setUserId(summary.getUserId());
                copy.setCourseId(cid);
                copy.setCatalogId(summary.getCatalogId());
                copy.setProgressPercent(summary.getProgressPercent());
                copy.setProgressSeconds(summary.getProgressSeconds());
                copy.setLearnDurationSeconds(summary.getLearnDurationSeconds());
                copy.setCompletedLessons(summary.getCompletedLessons());
                copy.setTotalLessons(summary.getTotalLessons());
                copy.setStatus(summary.getStatus());
                copy.setLastLearnTime(summary.getLastLearnTime());
                copy.setCreateTime(summary.getCreateTime());
                copy.setUpdateTime(summary.getUpdateTime());
                for (EduLearningRecord l : lessons) {
                    if (l.getLastLearnTime() != null && (copy.getLastLearnTime() == null || l.getLastLearnTime().isAfter(copy.getLastLearnTime()))) {
                        copy.setLastLearnTime(l.getLastLearnTime());
                        copy.setCatalogId(l.getCatalogId());
                    }
                }
                distinctList.add(copy);
            } else if (!lessons.isEmpty()) {
                EduLearningRecord latest = lessons.get(0);
                int totalLessons = courseService.courseLessonCount(cid);
                long completedCount = lessons.stream()
                        .filter(r -> (r.getProgressPercent() != null && r.getProgressPercent().compareTo(BigDecimal.valueOf(90)) >= 0)
                                || Integer.valueOf(2).equals(r.getStatus()))
                        .count();
                int safeTotal = totalLessons > 0 ? totalLessons : Math.max(1, (int) completedCount);
                BigDecimal pct = BigDecimal.valueOf(completedCount * 100.0 / safeTotal).setScale(2, RoundingMode.HALF_UP);
                EduLearningRecord copy = new EduLearningRecord();
                copy.setId(latest.getId());
                copy.setUserId(userId);
                copy.setCourseId(cid);
                copy.setCatalogId(latest.getCatalogId());
                copy.setProgressPercent(pct.min(BigDecimal.valueOf(100)));
                copy.setProgressSeconds(latest.getProgressSeconds());
                copy.setLearnDurationSeconds(lessons.stream().mapToInt(r -> defaultValue(r.getLearnDurationSeconds(), 0)).sum());
                copy.setCompletedLessons((int) completedCount);
                copy.setTotalLessons(safeTotal);
                copy.setStatus(copy.getProgressPercent().compareTo(BigDecimal.valueOf(100)) >= 0 ? 2 : 1);
                copy.setLastLearnTime(latest.getLastLearnTime());
                copy.setCreateTime(latest.getCreateTime());
                copy.setUpdateTime(latest.getUpdateTime());
                distinctList.add(copy);
            }
        }
        if (current) {
            distinctList = distinctList.stream()
                    .filter(r -> r.getProgressPercent() == null || r.getProgressPercent().compareTo(BigDecimal.valueOf(100)) < 0)
                    .toList();
        }

        long total = distinctList.size();
        int safePageNo = (int) safePage(pageNo);
        int safePageSize = (int) safeSize(pageSize);
        int fromIndex = Math.min((safePageNo - 1) * safePageSize, (int) total);
        int toIndex = Math.min(fromIndex + safePageSize, (int) total);
        List<EduLearningRecord> pagedList = distinctList.subList(fromIndex, toIndex);

        Map<String, Object> result = pageView(total, pagedList.stream().map(this::learningView).toList());
        if (redisService != null && result != null) {
            redisService.setCacheObject(cacheKey, result, 30L, java.util.concurrent.TimeUnit.SECONDS);
        }
        return result;
    }

    @Override
    public List<Map<String, Object>> plans() {
        return planMapper.selectList(new LambdaQueryWrapper<EduLearningPlan>()
                .eq(EduLearningPlan::getUserId, currentUserId()).orderByAsc(EduLearningPlan::getTargetDate))
                .stream().map(this::planView).toList();
    }

    @Override
    @Transactional
    public EduLearningPlan savePlan(EduLearningPlan value) {
        require(value != null && value.getCourseId() != null, "课程不能为空");
        value.setUserId(currentUserId());
        if (value.getId() == null) {
            value.setId(newId());
            value.setDailyMinutes(defaultValue(value.getDailyMinutes(), 30));
            value.setProgressPercent(defaultValue(value.getProgressPercent(), BigDecimal.ZERO));
            value.setStatus(defaultValue(value.getStatus(), ENABLED));
            value.setCreateTime(LocalDateTime.now());
            value.setUpdateTime(LocalDateTime.now());
            value.setDelFlag(0);
            value.setVersion(0);
            planMapper.insert(value);
        } else {
            EduLearningPlan existing = planMapper.selectById(value.getId());
            require(existing != null, "学习计划不存在");
            require(Objects.equals(existing.getUserId(), currentUserId()) || SecurityUtils.isAdmin(currentUserId()), "无权操作该学习计划");
            value.setUpdateTime(LocalDateTime.now());
            planMapper.updateById(value);
        }
        return value;
    }

    @Override
    @Transactional
    public void removeLearning(Long courseId) {
        learningMapper.delete(new LambdaQueryWrapper<EduLearningRecord>()
                .eq(EduLearningRecord::getUserId, currentUserId()).eq(EduLearningRecord::getCourseId, courseId));
        planMapper.delete(new LambdaQueryWrapper<EduLearningPlan>()
                .eq(EduLearningPlan::getUserId, currentUserId()).eq(EduLearningPlan::getCourseId, courseId));
    }

    @Override
    @Transactional
    public EduLearningRecord saveLearning(EduLearningRecord value) {
        require(value != null && value.getCourseId() != null, "课程不能为空");
        Long userId = currentUserId();
        LocalDateTime now = LocalDateTime.now();

        EduLearningRecord old = null;
        if (value.getCatalogId() != null) {
            old = learningMapper.selectOne(new LambdaQueryWrapper<EduLearningRecord>()
                    .eq(EduLearningRecord::getUserId, userId)
                    .eq(EduLearningRecord::getCourseId, value.getCourseId())
                    .eq(EduLearningRecord::getCatalogId, value.getCatalogId())
                    .last("limit 1"));
            if (old == null) {
                value.setId(newId());
                value.setUserId(userId);
                value.setProgressPercent(defaultValue(value.getProgressPercent(), BigDecimal.ZERO));
                value.setProgressSeconds(defaultValue(value.getProgressSeconds(), 0));
                value.setLearnDurationSeconds(defaultValue(value.getLearnDurationSeconds(), 0));
                value.setCompletedLessons(defaultValue(value.getCompletedLessons(), 0));
                value.setTotalLessons(defaultValue(value.getTotalLessons(), courseService.courseLessonCount(value.getCourseId())));
                value.setStatus(defaultValue(value.getStatus(), 1));
                value.setLastLearnTime(now);
                value.setCreateTime(now);
                value.setUpdateTime(now);
                value.setDelFlag(0);
                value.setVersion(0);
                learningMapper.insert(value);
                old = value;
            } else {
                if (value.getProgressPercent() != null) {
                    BigDecimal newPercent = value.getProgressPercent().max(BigDecimal.ZERO).min(BigDecimal.valueOf(100));
                    // 仅当新进度大于旧进度时更新，避免学员回看或重温视频时进度被覆盖为 0%
                    if (old.getProgressPercent() == null || newPercent.compareTo(old.getProgressPercent()) > 0) {
                        old.setProgressPercent(newPercent);
                    }
                }
                if (value.getProgressSeconds() != null) {
                    old.setProgressSeconds(Math.max(0, value.getProgressSeconds()));
                }
                if (value.getLearnDurationSeconds() != null) {
                    int oldDuration = old.getLearnDurationSeconds() != null ? old.getLearnDurationSeconds() : 0;
                    old.setLearnDurationSeconds(Math.max(oldDuration, value.getLearnDurationSeconds()));
                }
                if (value.getCompletedLessons() != null) old.setCompletedLessons(value.getCompletedLessons());
                if (value.getTotalLessons() != null) old.setTotalLessons(value.getTotalLessons());
                if (value.getStatus() != null) {
                    // 若旧状态已为 2 (已完成)，则不能被重看视频冲刷降级为 1 (学习中)
                    if (old.getStatus() == null || old.getStatus() != 2 || value.getStatus() == 2) {
                        old.setStatus(value.getStatus());
                    }
                }
                old.setLastLearnTime(now);
                old.setUpdateTime(now);
                learningMapper.updateById(old);
            }
        }

        EduLearningRecord summary = learningMapper.selectOne(new LambdaQueryWrapper<EduLearningRecord>()
                .eq(EduLearningRecord::getUserId, userId)
                .eq(EduLearningRecord::getCourseId, value.getCourseId())
                .isNull(EduLearningRecord::getCatalogId)
                .last("limit 1"));

        int totalLessons = courseService.courseLessonCount(value.getCourseId());
        long completedCount = learningMapper.selectCount(new LambdaQueryWrapper<EduLearningRecord>()
                .eq(EduLearningRecord::getUserId, userId)
                .eq(EduLearningRecord::getCourseId, value.getCourseId())
                .isNotNull(EduLearningRecord::getCatalogId)
                .and(w -> w.ge(EduLearningRecord::getProgressPercent, 90).or().eq(EduLearningRecord::getStatus, 2)));
        BigDecimal overallPercent;
        if (totalLessons <= 0) {
            overallPercent = value.getProgressPercent() != null ? value.getProgressPercent() : BigDecimal.ZERO;
            totalLessons = Math.max(1, (int) completedCount);
        } else {
            overallPercent = BigDecimal.valueOf(completedCount * 100.0 / totalLessons)
                    .setScale(2, RoundingMode.HALF_UP);
            if (overallPercent.compareTo(BigDecimal.valueOf(100)) > 0) {
                overallPercent = BigDecimal.valueOf(100);
            }
            if (completedCount == 0 && value.getProgressPercent() != null) {
                overallPercent = value.getProgressPercent().divide(BigDecimal.valueOf(totalLessons), 2, RoundingMode.HALF_UP);
            }
        }

        Integer oldStatus = summary != null ? summary.getStatus() : null;

        if (summary == null) {
            summary = new EduLearningRecord();
            summary.setId(newId());
            summary.setUserId(userId);
            summary.setCourseId(value.getCourseId());
            summary.setCatalogId(null);
            summary.setProgressPercent(overallPercent);
            summary.setProgressSeconds(defaultValue(value.getProgressSeconds(), 0));
            summary.setLearnDurationSeconds(defaultValue(value.getLearnDurationSeconds(), 0));
            summary.setCompletedLessons((int) completedCount);
            summary.setTotalLessons(totalLessons);
            summary.setStatus(overallPercent.compareTo(BigDecimal.valueOf(100)) >= 0 ? 2 : 1);
            summary.setLastLearnTime(now);
            summary.setCreateTime(now);
            summary.setUpdateTime(now);
            summary.setDelFlag(0);
            summary.setVersion(0);
            learningMapper.insert(summary);
        } else {
            // 防倒退保护：课程总体学习进度保持单调递增，避免重温视频将已获得的进度覆盖冲刷为更低值
            if (summary.getProgressPercent() == null || overallPercent.compareTo(summary.getProgressPercent()) > 0) {
                summary.setProgressPercent(overallPercent);
            }
            summary.setCompletedLessons((int) completedCount);
            summary.setTotalLessons(totalLessons);
            summary.setLastLearnTime(now);
            summary.setUpdateTime(now);
            if (summary.getProgressPercent().compareTo(BigDecimal.valueOf(100)) >= 0) {
                summary.setStatus(2);
            }
            learningMapper.updateById(summary);
        }

        // 完课状态跃迁判定：若从非完成跃迁为已完成(status=2)，触发 RocketMQ 完课打卡异步广播
        boolean wasCompleted = oldStatus != null && oldStatus == 2;
        boolean isCompleted = summary.getStatus() != null && summary.getStatus() == 2;
        if (!wasCompleted && isCompleted) {
            sendCourseCompletedMessage(userId, value.getCourseId(), overallPercent);
        }

        try {
            List<EduLearningPlan> plans = planMapper.selectList(new LambdaQueryWrapper<EduLearningPlan>()
                    .eq(EduLearningPlan::getUserId, userId)
                    .eq(EduLearningPlan::getCourseId, value.getCourseId()));
            for (EduLearningPlan plan : plans) {
                plan.setProgressPercent(overallPercent);
                if (overallPercent.compareTo(BigDecimal.valueOf(100)) >= 0) {
                    plan.setStatus(2);
                } else if (overallPercent.compareTo(BigDecimal.ZERO) > 0) {
                    plan.setStatus(1);
                }
                plan.setUpdateTime(now);
                planMapper.updateById(plan);
            }
        } catch (Exception ex) {
            log.warn("联动更新学习计划异常: {}", ex.getMessage());
        }

        return summary;
    }

    private void sendCourseCompletedMessage(Long userId, Long courseId, BigDecimal percent) {
        if (rocketMQTemplate == null) {
            log.warn("RocketMQTemplate not available, skipping course completed message for user {} course {}", userId, courseId);
            return;
        }
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("userId", userId);
            payload.put("courseId", courseId);
            payload.put("progressPercent", percent != null ? percent : BigDecimal.valueOf(100));
            payload.put("rewardPoints", 50);
            payload.put("badge", "COURSE_MASTER");
            payload.put("completedTime", LocalDateTime.now().toString());

            rocketMQTemplate.syncSend(
                EduRocketMQConstants.EDU_COURSE_COMPLETED_TOPIC,
                MessageBuilder.withPayload(JSON.toJSONString(payload)).build(),
                3000
            );
            log.info("【RocketMQ】成功发送学员完课打卡广播, userId={}, courseId={}, percent={}", userId, courseId, percent);
        } catch (Exception e) {
            log.error("【RocketMQ】发送学员完课打卡广播失败, userId={}, courseId={}", userId, courseId, e);
        }
    }

    @Override
    public Map<String, Object> learningView(EduLearningRecord item) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", item.getId());
        result.put("userId", item.getUserId());
        result.put("courseId", item.getCourseId());
        result.put("catalogId", item.getCatalogId());
        result.put("progress", item.getProgressPercent());
        result.put("progressPercent", item.getProgressPercent());
        result.put("progressSeconds", item.getProgressSeconds());
        result.put("learnDurationSeconds", item.getLearnDurationSeconds());
        result.put("completedLessons", item.getCompletedLessons());
        result.put("totalLessons", item.getTotalLessons());
        result.put("learnedSections", item.getCompletedLessons() != null ? item.getCompletedLessons() : 0);
        result.put("status", item.getStatus());
        result.put("lastLearnTime", item.getLastLearnTime());
        result.put("createTime", item.getCreateTime() != null ? item.getCreateTime() : item.getLastLearnTime());
        result.put("expireTime", null);
        EduCourse course = courseMapper.selectById(item.getCourseId());
        if (course != null) {
            result.put("courseName", course.getCourseName());
            result.put("title", course.getCourseName());
            result.put("cover", course.getCoverUrl());
            result.put("coverUrl", course.getCoverUrl());
            result.put("courseCoverUrl", course.getCoverUrl());
            result.put("sections", item.getTotalLessons() != null ? item.getTotalLessons() : course.getLessonCount());
        } else {
            String fallbackName = "课程 " + (item.getCourseId() != null ? item.getCourseId() : "");
            result.put("courseName", fallbackName);
            result.put("title", fallbackName);
            result.put("cover", "");
            result.put("coverUrl", "");
            result.put("courseCoverUrl", "");
            result.put("sections", item.getTotalLessons() != null ? item.getTotalLessons() : 0);
        }
        EduCourseCatalog section = null;
        if (item.getCatalogId() != null) {
            try {
                section = catalogMapper.selectById(item.getCatalogId());
            } catch (Exception ignored) {}
        }
        if (section == null && item.getCourseId() != null) {
            try {
                List<EduCourseCatalog> firstSections = catalogMapper.selectList(new LambdaQueryWrapper<EduCourseCatalog>()
                        .eq(EduCourseCatalog::getCourseId, item.getCourseId())
                        .orderByAsc(EduCourseCatalog::getSortNum)
                        .last("limit 1"));
                if (firstSections != null && !firstSections.isEmpty()) {
                    section = firstSections.get(0);
                }
            } catch (Exception ignored) {}
        }
        if (section != null) {
            result.put("latestSectionName", section.getCatalogTitle());
            result.put("latestSectionIndex", section.getSortNum() != null ? section.getSortNum() : 1);
        } else {
            result.put("latestSectionName", "课程导学");
            result.put("latestSectionIndex", 1);
        }
        return result;
    }

    @Override
    public Map<String, Object> planView(EduLearningPlan item) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", item.getId());
        result.put("courseId", item.getCourseId());
        result.put("planName", item.getPlanName());
        result.put("courseName", Optional.ofNullable(courseMapper.selectById(item.getCourseId())).map(EduCourse::getCourseName).orElse("课程"));
        result.put("targetDate", item.getTargetDate());
        result.put("planDate", item.getTargetDate());
        result.put("dailyMinutes", item.getDailyMinutes());
        result.put("progressPercent", item.getProgressPercent());
        result.put("status", item.getStatus());
        return result;
    }
}

