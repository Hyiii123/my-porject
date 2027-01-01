package com.zhiwen.education.ai.algorithm.bkt;

import com.zhiwen.common.redis.service.RedisService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * 微知识点学情追踪中枢服务 (KnowledgeTracingService)
 */
@Service
public class KnowledgeTracingService {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeTracingService.class);
    private static final String REDIS_PREFIX_BKT = "edu:ai:bkt:mastery:";

    private final BayesianKnowledgeTracingEngine bktEngine;
    private final RedisService redisService;

    // 有界内存兜底存储 (防止匿名 userId 轮询撑爆 JVM 堆)
    private final Map<Long, Map<String, KnowledgePointMasteryVO>> fallbackStore = com.github.benmanes.caffeine.cache.Caffeine.newBuilder()
            .maximumSize(2000)
            .expireAfterAccess(1, TimeUnit.HOURS)
            .<Long, Map<String, KnowledgePointMasteryVO>>build()
            .asMap();

    // 标杆体系前沿微知识点词典
    private static final List<SeedSkill> SEED_SKILLS = List.of(
            new SeedSkill("redis_lock", "Redis 分布式锁与看门狗续期", "缓存与中间件"),
            new SeedSkill("mysql_bplus", "MySQL 聚簇索引与 B+ 树阶数分裂", "数据库与存储"),
            new SeedSkill("spring_cycle_ref", "Spring 三级缓存与循环依赖解决机制", "框架底层"),
            new SeedSkill("jvm_gc", "JVM G1/ZGC 垃圾回收与停顿优化", "底层核心与运行时"),
            new SeedSkill("rocketmq_dledger", "RocketMQ 事务消息与 DLedger 仲裁选举", "消息总线"),
            new SeedSkill("netty_zero_copy", "Netty ByteBuf 内存池与零拷贝实现", "网络与高并发"),
            new SeedSkill("vue3_proxy", "Vue 3 响应式原理与 Proxy 深度拦截", "前端核心架构"),
            new SeedSkill("dist_tx_seata", "Seata 2.0 分布式事务 AT 模式 undo_log", "微服务与分布式")
    );

    public record SeedSkill(String id, String name, String category) {}

    @Autowired
    public KnowledgeTracingService(BayesianKnowledgeTracingEngine bktEngine,
                                  @Autowired(required = false) RedisService redisService) {
        this.bktEngine = bktEngine;
        this.redisService = redisService;
    }

    /**
     * 获取指定学员的微知识点掌握度全景画像 (若首次进入则自动初始化标准题库知识点)
     */
    public List<KnowledgePointMasteryVO> getLearnerMasteryProfile(Long userId) {
        if (userId == null) userId = 1L;
        Map<String, KnowledgePointMasteryVO> map = loadUserMap(userId);
        return new ArrayList<>(map.values());
    }

    /**
     * 记录一次知识点作答反馈并触发 BKT-Forget 贝叶斯后验迭代更新 (向后兼容默认题型)
     */
    public KnowledgePointMasteryVO updateSkillObservation(Long userId, String skillId, boolean correct) {
        return updateSkillObservation(userId, skillId, skillId, correct, BayesianKnowledgeTracingEngine.QuestionType.DEFAULT);
    }

    /**
     * 融合艾宾浩斯遗忘衰减与分题型（选择题/编程沙箱/模拟面试）的 BKT-Forget 学情闭环更新
     */
    public KnowledgePointMasteryVO updateSkillObservation(Long userId, String skillId, String skillName,
                                                          boolean correct, BayesianKnowledgeTracingEngine.QuestionType type) {
        if (userId == null) userId = 1L;
        if (skillId == null || skillId.isBlank()) skillId = "general_skill";
        Map<String, KnowledgePointMasteryVO> map = loadUserMap(userId);
        KnowledgePointMasteryVO vo = map.get(skillId);
        long now = System.currentTimeMillis();
        if (vo == null) {
            String displayName = (skillName != null && !skillName.isBlank()) ? skillName : skillId;
            vo = new KnowledgePointMasteryVO(skillId, displayName, "多行为学情闭环", 0.35, "PRACTICING", now, 0, 0);
            map.put(skillId, vo);
        }

        double prior = vo.getMasteryProbability();
        double daysSinceLast = vo.getLastPracticeTime() > 0
                ? Math.max(0.0, (now - vo.getLastPracticeTime()) / 86_400_000.0)
                : 0.0;
        double newMastery = bktEngine.updateMastery(prior, correct, daysSinceLast, vo.getAttemptCount(), type);
        vo.setMasteryProbability(newMastery);
        vo.setStatus(bktEngine.resolveStatus(newMastery));
        vo.setLastPracticeTime(now);
        vo.setAttemptCount(vo.getAttemptCount() + 1);
        if (correct) {
            vo.setCorrectCount(vo.getCorrectCount() + 1);
        }

        saveUserMap(userId, map);
        log.info("[BKT-Forget] 学员 {} 技能 {} (type={}, Δt={}d) 掌握度 {} -> {} ({})",
                userId, skillId, type, String.format("%.1f", daysSinceLast), prior, newMastery, vo.getStatus());
        return vo;
    }

    /**
     * 批量回流模拟面试/综合测验暴露的薄弱项与擅长项，打通“考/面 -> 评 -> 推 -> 补”闭环
     */
    public List<KnowledgePointMasteryVO> recordInterviewFeedback(Long userId, List<String> weakSkills, List<String> strongSkills) {
        List<KnowledgePointMasteryVO> updated = new ArrayList<>();
        if (weakSkills != null) {
            for (String w : weakSkills) {
                if (w != null && !w.isBlank()) {
                    String key = w.trim().toLowerCase().replaceAll("\\s+", "_");
                    updated.add(updateSkillObservation(userId, key, w.trim(), false, BayesianKnowledgeTracingEngine.QuestionType.INTERVIEW));
                }
            }
        }
        if (strongSkills != null) {
            for (String s : strongSkills) {
                if (s != null && !s.isBlank()) {
                    String key = s.trim().toLowerCase().replaceAll("\\s+", "_");
                    updated.add(updateSkillObservation(userId, key, s.trim(), true, BayesianKnowledgeTracingEngine.QuestionType.INTERVIEW));
                }
            }
        }
        return updated;
    }

    /**
     * 获取该学员需要重点补救强化的薄弱微知识点 (掌握度 < 0.50)
     */
    public List<KnowledgePointMasteryVO> getStrugglingSkills(Long userId) {
        return getLearnerMasteryProfile(userId).stream()
                .filter(s -> "STRUGGLING".equals(s.getStatus()) || s.getMasteryProbability() < 0.55)
                .sorted(Comparator.comparingDouble(KnowledgePointMasteryVO::getMasteryProbability))
                .toList();
    }

    @SuppressWarnings("unchecked")
    private Map<String, KnowledgePointMasteryVO> loadUserMap(Long userId) {
        String key = REDIS_PREFIX_BKT + userId;
        if (redisService != null) {
            try {
                Map<?, ?> cached = redisService.getCacheMap(key);
                if (cached != null && !cached.isEmpty()) {
                    Map<String, KnowledgePointMasteryVO> converted = new ConcurrentHashMap<>();
                    for (Map.Entry<?, ?> entry : cached.entrySet()) {
                        String k = String.valueOf(entry.getKey());
                        Object v = entry.getValue();
                        if (v instanceof KnowledgePointMasteryVO vo) {
                            converted.put(k, vo);
                        } else if (v instanceof Map<?, ?> valMap) {
                            converted.put(k, parseMasteryMap(k, valMap));
                        }
                    }
                    if (!converted.isEmpty()) {
                        return converted;
                    }
                }
            } catch (Exception ex) {
                log.debug("[BKT] Redis读取异常: {}", ex.getMessage());
            }
        }
        Map<String, KnowledgePointMasteryVO> local = fallbackStore.computeIfAbsent(userId, k -> new ConcurrentHashMap<>());
        if (local.isEmpty()) {
            // 初始化预置知识点先验
            for (SeedSkill seed : SEED_SKILLS) {
                double p0 = 0.40 + (Math.abs(seed.id().hashCode() % 35) / 100.0); // 0.40 ~ 0.74 初始离散先验
                p0 = Math.round(p0 * 100.0) / 100.0;
                KnowledgePointMasteryVO vo = new KnowledgePointMasteryVO(
                        seed.id(), seed.name(), seed.category(),
                        p0, bktEngine.resolveStatus(p0),
                        System.currentTimeMillis() - (seed.id().hashCode() % 86400000L),
                        3, (int) Math.round(p0 * 3)
                );
                local.put(seed.id(), vo);
            }
            saveUserMap(userId, local);
        }
        return local;
    }

    private KnowledgePointMasteryVO parseMasteryMap(String skillId, Map<?, ?> map) {
        String name = map.containsKey("skillName") && map.get("skillName") != null ? map.get("skillName").toString() : skillId;
        String cat = map.containsKey("category") && map.get("category") != null ? map.get("category").toString() : "专业技能";
        double prob = 0.35;
        if (map.containsKey("masteryProbability") && map.get("masteryProbability") instanceof Number num) {
            prob = num.doubleValue();
        }
        String status = map.containsKey("status") && map.get("status") != null ? map.get("status").toString() : bktEngine.resolveStatus(prob);
        long lastTime = System.currentTimeMillis();
        if (map.containsKey("lastPracticeTime") && map.get("lastPracticeTime") instanceof Number num) {
            lastTime = num.longValue();
        }
        int attempts = map.containsKey("attemptCount") && map.get("attemptCount") instanceof Number num ? num.intValue() : 0;
        int correct = map.containsKey("correctCount") && map.get("correctCount") instanceof Number num ? num.intValue() : 0;
        return new KnowledgePointMasteryVO(skillId, name, cat, prob, status, lastTime, attempts, correct);
    }

    private void saveUserMap(Long userId, Map<String, KnowledgePointMasteryVO> map) {
        fallbackStore.put(userId, map);
        String key = REDIS_PREFIX_BKT + userId;
        if (redisService != null) {
            try {
                redisService.setCacheMap(key, map);
                redisService.expire(key, 30, TimeUnit.DAYS);
            } catch (Exception ex) {
                log.debug("[BKT] Redis持久化异常: {}", ex.getMessage());
            }
        }
    }
}
