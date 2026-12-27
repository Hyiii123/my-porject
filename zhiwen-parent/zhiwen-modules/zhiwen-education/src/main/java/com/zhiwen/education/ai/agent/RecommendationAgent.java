package com.zhiwen.education.ai.agent;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zhiwen.education.ai.algorithm.DefaultHybridAlgorithmEngine;
import com.zhiwen.education.ai.algorithm.IRecommendAlgorithmEngine;
import com.zhiwen.education.ai.model.AlgorithmCandidateDTO;
import com.zhiwen.education.ai.model.CandidateCourseDTO;
import com.zhiwen.education.ai.model.UserProfileContext;
import com.zhiwen.education.domain.EduCategory;
import com.zhiwen.education.domain.EduCourse;
import com.zhiwen.education.mapper.EduCategoryMapper;
import com.zhiwen.education.mapper.EduCourseMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 智能体 2：推荐 Agent (RecommendationAgent)。
 *
 * <p>【核心职责与算法插槽】：
 * 1. 负责调用算法实验层 SPI (IRecommendAlgorithmEngine) 召回核心候选集（支持用户训练好的算法无缝替换）；
 * 2. 结合分类多样性 (Diversity)、排除已购课程、冷启动保护等多路召回机制；
 * 3. 产出结构化的候选课程集合，输入给下一环“课程分析 Agent”。</p>
 */
@Component
public class RecommendationAgent {

    private static final Logger log = LoggerFactory.getLogger(RecommendationAgent.class);

    private final IRecommendAlgorithmEngine algorithmEngine;
    private final EduCourseMapper courseMapper;
    private final EduCategoryMapper categoryMapper;

    public RecommendationAgent(IRecommendAlgorithmEngine algorithmEngine,
                               EduCourseMapper courseMapper,
                               EduCategoryMapper categoryMapper) {
        this.algorithmEngine = algorithmEngine;
        this.courseMapper = courseMapper;
        this.categoryMapper = categoryMapper;
    }

    /**
     * 推荐候选集召回与多路打散
     *
     * @param profile 学员画像上下文
     * @param targetCount 期望初筛候选数量 (通常为 8 ~ 12 门，供后续路径规划与分析)
     * @return 结构化候选课程列表
     */
    public List<CandidateCourseDTO> recallCandidates(UserProfileContext profile, int targetCount) {
        // 1. 调用可插拔/实验算法引擎召回基础候选池
        List<AlgorithmCandidateDTO> algoCandidates = algorithmEngine.recallCandidates(profile.getUserId(), profile, targetCount * 2);

        if (algoCandidates == null || algoCandidates.isEmpty()) {
            return fallbackRecall(profile, targetCount);
        }

        // 2. 批量拉取课程实体与分类
        List<Long> courseIds = algoCandidates.stream()
            .map(AlgorithmCandidateDTO::getCourseId)
            .collect(Collectors.toList());

        List<EduCourse> courses = courseMapper.selectBatchIds(courseIds);
        Map<Long, EduCourse> courseMap = courses.stream()
            .filter(c -> c.getStatus() != null && c.getStatus() == 1)
            .collect(Collectors.toMap(EduCourse::getId, c -> c, (c1, c2) -> c1));

        // 3. 批量拉取分类信息
        Set<Long> categoryIds = courses.stream()
            .map(EduCourse::getCategoryId)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());

        Map<Long, String> categoryMap = categoryIds.isEmpty() ? Collections.emptyMap() :
            categoryMapper.selectBatchIds(categoryIds).stream()
                .collect(Collectors.toMap(EduCategory::getId, EduCategory::getCategoryName, (cat1, cat2) -> cat1));

        // 4. 多样性控制与重排组装 (每个分类至多保留 5 门，避免后端专业课程被生硬截断)
        List<CandidateCourseDTO> result = new ArrayList<>();
        Set<Long> pickedIds = new HashSet<>();
        Map<Long, Integer> categoryCount = new HashMap<>();
        DefaultHybridAlgorithmEngine.DisciplineDomain domain = DefaultHybridAlgorithmEngine.resolveDomain(
            profile != null ? profile.getIntendedRole() : ""
        );

        for (AlgorithmCandidateDTO ac : algoCandidates) {
            EduCourse c = courseMap.get(ac.getCourseId());
            if (c == null) continue;
            if (pickedIds.contains(c.getId())) continue;

            // 学科领域硬隔离：严格过滤非本领域技术课程
            if (!DefaultHybridAlgorithmEngine.isCourseAllowedForDomain(c, domain)) {
                continue;
            }

            // 过滤用户已购课程
            if (profile != null && profile.getEnrolledCourseIds() != null
                && profile.getEnrolledCourseIds().contains(c.getId())) {
                continue;
            }

            Long catId = c.getCategoryId();
            int currentCatCount = categoryCount.getOrDefault(catId, 0);

            // 多样性控制：单门类不超过 5 门
            if (currentCatCount >= 5 && result.size() < targetCount) {
                continue;
            }

            categoryCount.put(catId, currentCatCount + 1);
            pickedIds.add(c.getId());

            result.add(CandidateCourseDTO.builder()
                .courseId(c.getId())
                .courseName(c.getCourseName())
                .coverUrl(c.getCoverUrl())
                .categoryId(catId)
                .categoryName(categoryMap.getOrDefault(catId, "前沿技术"))
                .price(c.getPrice() != null ? c.getPrice().multiply(BigDecimal.valueOf(100)).longValue() : 0L)
                .originalPrice(c.getOriginalPrice() != null ? c.getOriginalPrice().multiply(BigDecimal.valueOf(100)).longValue() : 0L)
                .teacherName("智问教研团队")
                .difficultyLevel(c.getDifficultyLevel() != null ? c.getDifficultyLevel() : 2)
                .skills(c.getSkills())
                .targetRole(c.getTargetRole())
                .learnerCount(c.getLearnerCount() != null ? c.getLearnerCount() : 0)
                .algorithmScore(ac.getScore())
                .recallChannel(algorithmEngine.getEngineName())
                .matchTag(ac.getMatchTag())
                .evidencePaths(ac.getEvidencePaths())
                .featureMap(ac.getFeatureMap())
                .build());

            if (result.size() >= targetCount) {
                break;
            }
        }

        // 若受分类数量限制未达到 targetCount，从已有 algoCandidates 中按得分继续补齐
        if (result.size() < targetCount) {
            for (AlgorithmCandidateDTO ac : algoCandidates) {
                if (result.size() >= targetCount) break;
                if (pickedIds.contains(ac.getCourseId())) continue;
                EduCourse c = courseMap.get(ac.getCourseId());
                if (c == null) continue;
                if (!DefaultHybridAlgorithmEngine.isCourseAllowedForDomain(c, domain)) continue;
                if (profile != null && profile.getEnrolledCourseIds() != null
                    && profile.getEnrolledCourseIds().contains(c.getId())) continue;

                Long catId = c.getCategoryId();
                pickedIds.add(c.getId());
                result.add(CandidateCourseDTO.builder()
                    .courseId(c.getId())
                    .courseName(c.getCourseName())
                    .coverUrl(c.getCoverUrl())
                    .categoryId(catId)
                    .categoryName(categoryMap.getOrDefault(catId, "前沿技术"))
                    .price(c.getPrice() != null ? c.getPrice().multiply(BigDecimal.valueOf(100)).longValue() : 0L)
                    .originalPrice(c.getOriginalPrice() != null ? c.getOriginalPrice().multiply(BigDecimal.valueOf(100)).longValue() : 0L)
                    .teacherName("智问教研团队")
                    .difficultyLevel(c.getDifficultyLevel() != null ? c.getDifficultyLevel() : 2)
                    .skills(c.getSkills())
                    .targetRole(c.getTargetRole())
                    .learnerCount(c.getLearnerCount() != null ? c.getLearnerCount() : 0)
                    .algorithmScore(ac.getScore())
                    .recallChannel(algorithmEngine.getEngineName())
                    .matchTag(ac.getMatchTag())
                    .evidencePaths(ac.getEvidencePaths())
                    .featureMap(ac.getFeatureMap())
                    .build());
            }
        }

        // 兜底补齐：若依然未达到目标数，从数据库中拉取对口学科的优质好课
        if (result.size() < targetCount) {
            List<EduCourse> domainHots = courseMapper.selectList(
                new LambdaQueryWrapper<EduCourse>()
                    .eq(EduCourse::getStatus, 1)
                    .orderByDesc(EduCourse::getLearnerCount)
            ).stream()
                .filter(c -> !pickedIds.contains(c.getId()))
                .filter(c -> profile == null || profile.getEnrolledCourseIds() == null || !profile.getEnrolledCourseIds().contains(c.getId()))
                .filter(c -> DefaultHybridAlgorithmEngine.isCourseAllowedForDomain(c, domain))
                .limit(targetCount - result.size())
                .toList();

            for (EduCourse c : domainHots) {
                Long catId = c.getCategoryId();
                pickedIds.add(c.getId());
                result.add(CandidateCourseDTO.builder()
                    .courseId(c.getId())
                    .courseName(c.getCourseName())
                    .coverUrl(c.getCoverUrl())
                    .categoryId(catId)
                    .categoryName(categoryMap.getOrDefault(catId, "前沿技术"))
                    .price(c.getPrice() != null ? c.getPrice().multiply(BigDecimal.valueOf(100)).longValue() : 0L)
                    .originalPrice(c.getOriginalPrice() != null ? c.getOriginalPrice().multiply(BigDecimal.valueOf(100)).longValue() : 0L)
                    .teacherName("智问教研团队")
                    .difficultyLevel(c.getDifficultyLevel() != null ? c.getDifficultyLevel() : 2)
                    .skills(c.getSkills())
                    .targetRole(c.getTargetRole())
                    .learnerCount(c.getLearnerCount() != null ? c.getLearnerCount() : 0)
                    .algorithmScore(85.0)
                    .recallChannel("DOMAIN_BASELINE_RECALL")
                    .matchTag("学科核心精选")
                    .evidencePaths(Collections.emptyList())
                    .featureMap(Collections.emptyMap())
                    .build());
            }
        }

        return result;
    }

    private List<CandidateCourseDTO> fallbackRecall(UserProfileContext profile, int targetCount) {
        String role = profile != null ? profile.getIntendedRole() : "";
        DefaultHybridAlgorithmEngine.DisciplineDomain domain = DefaultHybridAlgorithmEngine.resolveDomain(role);

        List<EduCourse> hots = courseMapper.selectList(
            new LambdaQueryWrapper<EduCourse>()
                .eq(EduCourse::getStatus, 1)
                .orderByDesc(EduCourse::getLearnerCount)
        );

        List<EduCourse> domainHots = hots.stream()
            .filter(c -> DefaultHybridAlgorithmEngine.isCourseAllowedForDomain(c, domain))
            .limit(targetCount)
            .toList();

        if (domainHots.isEmpty()) {
            domainHots = hots.stream().limit(targetCount).toList();
        }

        return domainHots.stream().map(c -> CandidateCourseDTO.builder()
            .courseId(c.getId())
            .courseName(c.getCourseName())
            .coverUrl(c.getCoverUrl())
            .categoryId(c.getCategoryId())
            .categoryName("热门好课")
            .price(c.getPrice() != null ? c.getPrice().multiply(BigDecimal.valueOf(100)).longValue() : 0L)
            .originalPrice(c.getOriginalPrice() != null ? c.getOriginalPrice().multiply(BigDecimal.valueOf(100)).longValue() : 0L)
            .teacherName("智问教研团队")
            .difficultyLevel(c.getDifficultyLevel() != null ? c.getDifficultyLevel() : 2)
            .skills(c.getSkills())
            .targetRole(c.getTargetRole())
            .learnerCount(c.getLearnerCount() != null ? c.getLearnerCount() : 0)
            .algorithmScore(88.0)
            .recallChannel("FALLBACK_POPULAR")
            .build()
        ).collect(Collectors.toList());
    }
}
