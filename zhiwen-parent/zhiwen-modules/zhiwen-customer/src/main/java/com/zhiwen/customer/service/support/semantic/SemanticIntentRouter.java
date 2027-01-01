package com.zhiwen.customer.service.support.semantic;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestTemplate;

/**
 * 语义向量意图路由与结构化槽位提取器 (Semantic Intent Router & Slot Extractor)。
 * 基于泛型锚点检索与表驱动降级规则，消除多组重复余弦相似度循环。
 */
@Slf4j
@Component
public class SemanticIntentRouter {

    @Value("${zhiwen.embedding.enabled:true}")
    private boolean embeddingEnabled = true;

    @Value("${zhiwen.embedding.url:http://zhiwen-embedding:8000/embed}")
    private String embeddingServiceUrl;

    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;

    public enum UserIntent {
        PATH_PLANNING,
        PAGE_NAVIGATOR,
        SIGN_IN,
        COUPON_CENTER,
        CART_VIEW,
        RESUME_DIAGNOSIS,
        LEARNING_PORTRAIT,
        POINTS_RANKING,
        EXAM_QUERY,
        INTERVIEW_MOCK,
        COURSE_PURCHASE,
        GENERAL_QA
    }

    private record ScoredMatch<K>(K key, double score) {
    }

    private record RoleOverride(String roleName, String guardToken, String[] keywords) {
    }

    private final Map<UserIntent, float[]> intentCentroids = new ConcurrentHashMap<>();
    private final Map<String, float[]> roleVectors = new ConcurrentHashMap<>();
    private final Map<Integer, float[]> difficultyVectors = new ConcurrentHashMap<>();

    // 使用 Caffeine 有界 LRU 缓存替换非淘汰 ConcurrentHashMap，防止常驻 40–60MB 堆内存
    private final Map<String, float[]> localEmbeddingCache = com.github.benmanes.caffeine.cache.Caffeine.newBuilder()
            .maximumSize(2000)
            .expireAfterAccess(30, java.util.concurrent.TimeUnit.MINUTES)
            .<String, float[]>build()
            .asMap();
    private final Map<String, UserIntent> localIntentCache = com.github.benmanes.caffeine.cache.Caffeine.newBuilder()
            .maximumSize(2000)
            .expireAfterAccess(30, java.util.concurrent.TimeUnit.MINUTES)
            .<String, UserIntent>build()
            .asMap();

    private final AtomicLong cacheHitCount = new AtomicLong(0);
    private final AtomicLong cacheMissCount = new AtomicLong(0);

    private static final Map<UserIntent, List<String>> INTENT_ANCHORS = Map.ofEntries(
            Map.entry(UserIntent.PATH_PLANNING, List.of(
                    "制定系统化学习路线与成长规划",
                    "大二在校生想找日常实习怎么准备",
                    "如何从零开始掌握后端微服务技术栈",
                    "根据我现在的水平推荐适合的学习路径",
                    "零基础转行程序员该怎么系统化学起",
                    "想去大厂做开发求指路和选课规划方案",
                    "学习路线图谱与课程推荐",
                    "帮我推荐几门课程",
                    "有什么好课程推荐吗",
                    "推荐几门优质实战课程",
                    "请帮我推荐一些好课",
                    "我想学技术推荐一些适合的课程"
            )),
            Map.entry(UserIntent.PAGE_NAVIGATOR, List.of(
                    "带我去个人中心或者个人资料设置页面",
                    "跳转到平台首页浏览全部课程",
                    "打开问答社区参与技术提问讨论",
                    "我想修改登录密码和账户安全配置",
                    "前往课程搜索页面检索课程"
            )),
            Map.entry(UserIntent.SIGN_IN, List.of(
                    "每日签到打卡领取学分积分",
                    "今天还没打卡我要完成每日签到",
                    "签到赚取积分兑换奖品或者抵扣学费"
            )),
            Map.entry(UserIntent.COUPON_CENTER, List.of(
                    "前往领券中心领取专属大额优惠券",
                    "查看我账户里拥有的可用打折优惠券",
                    "有没有满减券或者新人折扣可以领"
            )),
            Map.entry(UserIntent.CART_VIEW, List.of(
                    "打开我的购物车查看待支付课程",
                    "查看购物车里添加了哪些课程准备结算"
            )),
            Map.entry(UserIntent.RESUME_DIAGNOSIS, List.of(
                    "帮我在线诊断和优化个人技术简历",
                    "简历技术亮点润色与求职面试指导",
                    "我的简历写得怎么样帮我看看"
            )),
            Map.entry(UserIntent.LEARNING_PORTRAIT, List.of(
                    "查看我的能力雷达图与学情多维画像",
                    "我现在的知识掌握度和薄弱环节评估"
            )),
            Map.entry(UserIntent.POINTS_RANKING, List.of(
                    "查看全站学员积分学分排行榜",
                    "看看谁的学分排在全校第一名"
            )),
            Map.entry(UserIntent.EXAM_QUERY, List.of(
                    "查询我的阶段测试与结课考试安排",
                    "查看最近的课程考试试卷与考核成绩"
            )),
            Map.entry(UserIntent.INTERVIEW_MOCK, List.of(
                    "开启一场全真技术模拟面试测评",
                    "大厂后端核心岗位模拟面试专项考场"
            )),
            Map.entry(UserIntent.COURSE_PURCHASE, List.of(
                    "我想购买这门付费专业课",
                    "立即购买并加入购物车结算",
                    "立即报名课程并下单支付",
                    "购买这门课程进行结算"
            ))
    );

    private static final Map<String, String> ROLE_ANCHORS = Map.of(
            "Java 后端开发工程师 (日常实习/校招)", "Java后端日常实习暑期实习在校生大二大三校招后端初学者入门C语言零基础转Java后端实习生",
            "Java 后端开发工程师", "Java后端开发工程师微服务SpringBoot分布式缓存MySQL高并发业务系统Java开发路线",
            "Java 全栈架构师", "分布式高并发系统架构师百万QPS源码内核性能调优海量数据高可用架构Java架构师",
            "Go 云原生架构师", "Go语言Golang云原生微服务K8sDocker容器化Linux网络编程Go开发路线云原生架构师",
            "Web 前端架构专家", "Web前端开发工程师前端架构专家Vue3ReactTypeScript前端工程化网页制作转行前端前端学习路线前端程序员",
            "大数据流批一体工程师", "大数据数仓FlinkSparkHadoop实时计算离线分析流批一体架构大数据开发路线",
            "大语言模型应用工程师", "大语言模型LLM人工智能AI应用RAGAgent智能体LangChainPrompt工程大模型开发路线",
            "移动与跨端开发工程师", "移动端跨平台开发FlutterAndroidiOS鸿蒙HarmonyOSApp开发移动端学习路线"
    );

    private static final Map<Integer, String> DIFFICULTY_ANCHORS = Map.of(
            1, "大一在校生大二学生计算机基础零基础日常实习筑基入门小白新手只学过C语言",
            2, "日常业务开发核心进阶实战项目熟练使用主流框架熟练掌握",
            3, "架构师高并发系统调优源码内核高可用百万QPS底层原理性能压测"
    );

    private static final List<RoleOverride> ROLE_OVERRIDES = List.of(
            new RoleOverride("Web 前端架构专家", "前端", new String[]{"前端", "vue", "react", "网页"}),
            new RoleOverride("大数据流批一体工程师", "大数据", new String[]{"大数据", "spark", "flink", "数仓"}),
            new RoleOverride("大语言模型应用工程师", "大模型", new String[]{"大模型", "llm", "rag", "人工智能"}),
            new RoleOverride("移动与跨端开发工程师", "移动", new String[]{"鸿蒙", "flutter", "harmony"}),
            new RoleOverride("Go 云原生架构师", "Go", new String[]{"go语言", "golang", "云原生"})
    );

    private static final List<Map.Entry<UserIntent, String[]>> FALLBACK_INTENT_RULES = List.of(
            Map.entry(UserIntent.PATH_PLANNING, new String[]{"路线", "路径", "规划", "推荐", "学什么", "怎么学", "如何进阶", "学习方案", "选课", "想转行"}),
            Map.entry(UserIntent.COURSE_PURCHASE, new String[]{"买课", "购课", "买课程", "我要买", "想买", "购买", "加购", "加购物车", "加入购物车"}),
            Map.entry(UserIntent.SIGN_IN, new String[]{"签到", "打卡"}),
            Map.entry(UserIntent.COUPON_CENTER, new String[]{"优惠券", "领券"}),
            Map.entry(UserIntent.CART_VIEW, new String[]{"购物车"}),
            Map.entry(UserIntent.RESUME_DIAGNOSIS, new String[]{"简历"}),
            Map.entry(UserIntent.LEARNING_PORTRAIT, new String[]{"画像", "雷达"}),
            Map.entry(UserIntent.POINTS_RANKING, new String[]{"积分榜", "排行榜"}),
            Map.entry(UserIntent.EXAM_QUERY, new String[]{"考试", "测验"}),
            Map.entry(UserIntent.INTERVIEW_MOCK, new String[]{"面试"}),
            Map.entry(UserIntent.PAGE_NAVIGATOR, new String[]{"前往", "个人中心", "去首页"})
    );

    private static final List<Map.Entry<String, String[]>> FALLBACK_ROLE_RULES = List.of(
            Map.entry("大语言模型应用工程师", new String[]{"大模型", "llm", "rag", "人工智能"}),
            Map.entry("Go 云原生架构师", new String[]{"go", "golang", "云原生"}),
            Map.entry("Web 前端架构专家", new String[]{"前端", "vue", "react"}),
            Map.entry("大数据流批一体工程师", new String[]{"大数据", "spark", "flink"}),
            Map.entry("移动与跨端开发工程师", new String[]{"鸿蒙", "flutter", "移动端"}),
            Map.entry("Java 后端开发工程师 (日常实习/校招)", new String[]{"实习", "校招", "大二", "c语言"}),
            Map.entry("Java 全栈架构师", new String[]{"架构"})
    );

    public SemanticIntentRouter(RestTemplate restTemplate, ObjectMapper objectMapper) {
        this.restTemplate = restTemplate;
        this.objectMapper = objectMapper;
    }

    @PostConstruct
    public void init() {
        new Thread(this::warmUpVectors, "semantic-router-warmup").start();
    }

    private void warmUpVectors() {
        try {
            if (!embeddingEnabled) {
                for (Map.Entry<UserIntent, List<String>> entry : INTENT_ANCHORS.entrySet()) {
                    for (String text : entry.getValue()) {
                        localIntentCache.put(text.trim(), entry.getKey());
                    }
                }
                log.info("[SemanticIntentRouter] 向量服务已禁用 (zhiwen.embedding.enabled=false)，启用零开销规则意图路由模式，预载锚点 {} 条",
                        localIntentCache.size());
                return;
            }
            log.info("[SemanticIntentRouter] 正在初始化意图锚点向量库...");
            for (Map.Entry<UserIntent, List<String>> entry : INTENT_ANCHORS.entrySet()) {
                List<float[]> vecs = new ArrayList<>();
                for (String text : entry.getValue()) {
                    float[] v = fetchEmbedding(text);
                    if (v != null) vecs.add(v);
                    localIntentCache.put(text.trim(), entry.getKey());
                }
                if (!vecs.isEmpty()) {
                    intentCentroids.put(entry.getKey(), computeCentroid(vecs));
                }
            }
            ROLE_ANCHORS.forEach((role, text) -> {
                float[] v = fetchEmbedding(text);
                if (v != null) roleVectors.put(role, v);
            });
            DIFFICULTY_ANCHORS.forEach((level, text) -> {
                float[] v = fetchEmbedding(text);
                if (v != null) difficultyVectors.put(level, v);
            });
            log.info("[SemanticIntentRouter] 意图锚点向量库加载完毕: {} 个意图, {} 个角色, {} 个难度等级, 预热本地缓存 {} 条",
                    intentCentroids.size(), roleVectors.size(), difficultyVectors.size(), localIntentCache.size());
        } catch (Exception ex) {
            log.warn("[SemanticIntentRouter] 预热向量库失败，将在请求时按需动态推断: {}", ex.getMessage());
        }
    }

    public UserIntent routeIntent(String query) {
        if (!StringUtils.hasText(query)) {
            return UserIntent.GENERAL_QA;
        }
        String trimmed = query.trim();
        UserIntent cached = localIntentCache.get(trimmed);
        if (cached != null) {
            cacheHitCount.incrementAndGet();
            return cached;
        }

        ScoredMatch<UserIntent> match = findBestAnchor(fetchEmbedding(trimmed), intentCentroids);
        UserIntent finalIntent = (match != null && match.score() >= 0.65)
                ? match.key() : ruleBasedFallbackIntent(trimmed);
        if (match != null) {
            log.debug("[SemanticIntentRouter] 意图识别结果: query='{}', intent={}, similarity={}", trimmed, match.key(), match.score());
        }
        if (localIntentCache.size() < 10000) {
            localIntentCache.put(trimmed, finalIntent);
        }
        return finalIntent;
    }

    public String extractTargetRole(String query) {
        if (!StringUtils.hasText(query)) {
            return "Java 后端开发工程师";
        }
        ScoredMatch<String> match = findBestAnchor(fetchEmbedding(query), roleVectors);
        if (match == null) {
            return ruleBasedFallbackRole(query);
        }
        String bestRole = match.key();
        String lower = query.toLowerCase();
        for (RoleOverride override : ROLE_OVERRIDES) {
            if (containsAny(lower, override.keywords()) && !bestRole.contains(override.guardToken())) {
                return override.roleName();
            }
        }
        return match.score() >= 0.55 ? bestRole : ruleBasedFallbackRole(query);
    }

    public Integer extractTargetDifficulty(String query) {
        if (!StringUtils.hasText(query)) {
            return 1;
        }
        ScoredMatch<Integer> match = findBestAnchor(fetchEmbedding(query), difficultyVectors);
        return (match != null && match.score() >= 0.50) ? match.key() : ruleBasedFallbackDifficulty(query);
    }

    public float[] fetchEmbedding(String text) {
        if (!embeddingEnabled || !StringUtils.hasText(text)) {
            return null;
        }
        String trimmed = text.trim();
        float[] cached = localEmbeddingCache.get(trimmed);
        if (cached != null) {
            cacheHitCount.incrementAndGet();
            return cached;
        }
        cacheMissCount.incrementAndGet();
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            String response = restTemplate.postForObject(
                    embeddingServiceUrl, new HttpEntity<>(Map.of("text", trimmed), headers), String.class);
            if (!StringUtils.hasText(response)) {
                return null;
            }
            JsonNode vectorNode = objectMapper.readTree(response).get("vector");
            if (vectorNode != null && vectorNode.isArray()) {
                float[] vec = new float[vectorNode.size()];
                for (int i = 0; i < vectorNode.size(); i++) {
                    vec[i] = (float) vectorNode.get(i).asDouble();
                }
                if (localEmbeddingCache.size() < 10000) {
                    localEmbeddingCache.put(trimmed, vec);
                }
                return vec;
            }
        } catch (Exception ex) {
            log.debug("[SemanticIntentRouter] 获取 Embedding 失败，降级规则: {}", ex.getMessage());
        }
        return null;
    }

    private <K> ScoredMatch<K> findBestAnchor(float[] queryVec, Map<K, float[]> anchors) {
        if (queryVec == null || anchors == null || anchors.isEmpty()) {
            return null;
        }
        K bestKey = null;
        double maxSim = 0.0;
        for (Map.Entry<K, float[]> entry : anchors.entrySet()) {
            double sim = cosineSimilarity(queryVec, entry.getValue());
            if (sim > maxSim) {
                maxSim = sim;
                bestKey = entry.getKey();
            }
        }
        return bestKey == null ? null : new ScoredMatch<>(bestKey, maxSim);
    }

    private static boolean containsAny(String lower, String... keywords) {
        for (String kw : keywords) {
            if (lower.contains(kw)) {
                return true;
            }
        }
        return false;
    }

    private static double cosineSimilarity(float[] v1, float[] v2) {
        if (v1 == null || v2 == null || v1.length != v2.length) {
            return 0.0;
        }
        double dot = 0.0, norm1 = 0.0, norm2 = 0.0;
        for (int i = 0; i < v1.length; i++) {
            dot += v1[i] * v2[i];
            norm1 += v1[i] * v1[i];
            norm2 += v2[i] * v2[i];
        }
        return (norm1 <= 1e-9 || norm2 <= 1e-9) ? 0.0 : dot / (Math.sqrt(norm1) * Math.sqrt(norm2));
    }

    private static float[] computeCentroid(List<float[]> vectors) {
        if (vectors == null || vectors.isEmpty()) {
            return null;
        }
        int dim = vectors.get(0).length;
        float[] centroid = new float[dim];
        for (float[] v : vectors) {
            for (int i = 0; i < dim; i++) {
                centroid[i] += v[i];
            }
        }
        for (int i = 0; i < dim; i++) {
            centroid[i] /= vectors.size();
        }
        return centroid;
    }

    private UserIntent ruleBasedFallbackIntent(String content) {
        String lower = content.toLowerCase();
        for (Map.Entry<UserIntent, String[]> rule : FALLBACK_INTENT_RULES) {
            if (containsAny(lower, rule.getValue())) {
                return rule.getKey();
            }
        }
        return UserIntent.GENERAL_QA;
    }

    private String ruleBasedFallbackRole(String content) {
        String lower = content.toLowerCase();
        for (Map.Entry<String, String[]> rule : FALLBACK_ROLE_RULES) {
            if (containsAny(lower, rule.getValue())) {
                return rule.getKey();
            }
        }
        return "Java 后端开发工程师";
    }

    private Integer ruleBasedFallbackDifficulty(String content) {
        String lower = content.toLowerCase();
        if (containsAny(lower, "实习", "校招", "大一", "大二", "c语言", "零基础", "入门")) {
            return 1;
        }
        if (containsAny(lower, "架构", "百万qps", "源码", "内核")) {
            return 3;
        }
        return 2;
    }

    public Map<String, Object> getCacheStats() {
        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("embeddingCacheSize", localEmbeddingCache.size());
        stats.put("intentCacheSize", localIntentCache.size());
        stats.put("roleSlotCacheSize", 0);
        stats.put("diffSlotCacheSize", 0);
        stats.put("intentCentroidsReady", !intentCentroids.isEmpty());
        stats.put("cacheHits", cacheHitCount.get());
        stats.put("cacheMisses", cacheMissCount.get());
        long total = cacheHitCount.get() + cacheMissCount.get();
        stats.put("hitRate", total == 0 ? "100.0%" : String.format("%.2f%%", (cacheHitCount.get() * 100.0) / total));
        return stats;
    }
}
