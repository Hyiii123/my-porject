package com.zhiwen.education.ai.algorithm;

import com.zhiwen.education.ai.algorithm.DefaultHybridAlgorithmEngine.DisciplineDomain;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.util.StringUtils;

/**
 * 学科领域硬隔离与方向识别单一真相源（表驱动配置，供推荐引擎与路径规划智能体共享）
 */
public final class DisciplineDomainRules {

    private record RoleMatcher(DisciplineDomain domain, List<String> keywords) {
    }

    private record DomainRule(Set<Long> allowedCategoryIds, Set<String> excludedKeywords, Set<String> requiredKeywords) {
    }

    private static final List<RoleMatcher> ROLE_MATCHERS = List.of(
            new RoleMatcher(DisciplineDomain.GO_CLOUD_NATIVE, List.of("go", "golang", "云原生")),
            new RoleMatcher(DisciplineDomain.FRONTEND, List.of("前端", "web", "vue", "react")),
            new RoleMatcher(DisciplineDomain.BIG_DATA, List.of("大数据", "数仓", "spark", "flink", "数据开发")),
            new RoleMatcher(DisciplineDomain.MOBILE, List.of("移动", "flutter", "安卓", "android", "ios", "鸿蒙")),
            new RoleMatcher(DisciplineDomain.AI_LLM, List.of("大模型", "大语言模型", "语言模型", "llm", "ai大模型", "人工智能", "nlp", "算法工程")),
            new RoleMatcher(DisciplineDomain.JAVA_BACKEND, List.of("java", "后端", "服务端", "后台", "spring", "架构"))
    );

    private static final Map<DisciplineDomain, DomainRule> RULES = new EnumMap<>(DisciplineDomain.class);

    static {
        RULES.put(DisciplineDomain.JAVA_BACKEND, new DomainRule(
                Set.of(2L, 4L),
                Set.of(
                        "go 语言", "go语言", "golang", "goroutine", "kratos", "geecache", "go后端", "go web",
                        "gin框架", "gin ", "grpc", "protobuf", "rust",
                        "kubernetes", "k8s", "terraform", "istio", "service mesh", "iac",
                        "大数据", "hadoop", "flink", "spark", "datax", "sqoop", "clickhouse", "hive", "hbase",
                        "数仓", "离线计算", "流批一体", "doris", "数据开发",
                        "python", "django", "fastapi", "flask", "nlp", "word2vec",
                        "大模型", "llm", "rag", "langchain", "pytorch", "tensorflow", "深度学习", "机器学习", "算法工程",
                        "vue", "react", "typescript", "javascript", "html/css", "前端",
                        "flutter", "android", "ios", "鸿蒙", "harmonyos", "harmony", "安卓", "移动",
                        "c++20", "c++", "cpp", "node.js", "nodejs", "express", "koa",
                        "区块链", "solidity", "游戏开发", "unity", "unreal", "渗透测试"
                ),
                Set.of(
                        "java", "spring", "springboot", "springcloud", "mybatis", "mysql", "redis", "kafka",
                        "rabbitmq", "rocketmq", "jvm", "linux", "数据库", "sql", "微服务", "高并发", "分布式",
                        "中间件", "网络编程", "数据结构", "算法", "操作系统", "计算机网络", "设计模式",
                        "netty", "juc", "seata", "ddd", "maven", "tomcat", "sharding", "后端"
                )
        ));
        RULES.put(DisciplineDomain.FRONTEND, new DomainRule(
                Set.of(1L),
                Set.of("java", "spring", "rust", "golang", "大数据", "hadoop", "flutter", "鸿蒙"),
                Set.of("vue", "react", "typescript", "javascript", "前端", "html", "css", "web")
        ));
        RULES.put(DisciplineDomain.BIG_DATA, new DomainRule(
                Set.of(7L, 4L),
                Set.of("vue", "react", "前端", "flutter", "ios", "安卓"),
                Set.of("大数据", "hadoop", "flink", "spark", "datax", "sqoop", "clickhouse", "hive", "hbase", "数仓", "数据开发", "mysql")
        ));
        RULES.put(DisciplineDomain.AI_LLM, new DomainRule(
                Set.of(6L),
                Set.of("vue", "react", "前端", "flutter", "安卓", "区块链"),
                Set.of("ai", "人工智能", "大模型", "大语言模型", "语言模型", "llm", "rag", "langchain", "nlp", "word2vec", "pytorch", "tensorflow", "深度学习", "机器学习")
        ));
        RULES.put(DisciplineDomain.GO_CLOUD_NATIVE, new DomainRule(
                Set.of(2L, 5L, 4L),
                Set.of("vue", "react", "前端", "rust", "python", "大数据"),
                Set.of("go", "golang", "goroutine", "k8s", "docker", "云原生")
        ));
        RULES.put(DisciplineDomain.MOBILE, new DomainRule(
                Set.of(3L),
                Set.of(),
                Set.of("flutter", "android", "ios", "鸿蒙", "harmonyos", "安卓", "移动端")
        ));
    }

    private DisciplineDomainRules() {
    }

    public static DisciplineDomain resolveDomain(String intendedRole) {
        if (!StringUtils.hasText(intendedRole)) {
            return DisciplineDomain.JAVA_BACKEND;
        }
        String lower = intendedRole.toLowerCase();
        for (RoleMatcher matcher : ROLE_MATCHERS) {
            for (String kw : matcher.keywords()) {
                if (containsKeyword(lower, kw)) {
                    return matcher.domain();
                }
            }
        }
        return DisciplineDomain.JAVA_BACKEND;
    }

    /**
     * 校验给定分类与文本是否匹配目标学科边界。
     *
     * @param categoryId      课程分类 ID；当 requireCategory 为 true 时必须命中白名单分类
     * @param combinedLower   拼接后的小写文本（课程名 + 技能 + 岗位 + 描述/知识点）
     * @param domain          目标学科领域
     * @param requireCategory 是否强制校验 categoryId 归属白名单
     */
    public static boolean matches(Long categoryId, String combinedLower, DisciplineDomain domain, boolean requireCategory) {
        if (domain == null || domain == DisciplineDomain.GENERAL) {
            return true;
        }
        DomainRule rule = RULES.get(domain);
        if (rule == null) {
            return true;
        }
        if (requireCategory && (categoryId == null || !rule.allowedCategoryIds().contains(categoryId))) {
            return false;
        }
        String text = combinedLower == null ? "" : combinedLower;
        if (!rule.excludedKeywords().isEmpty() && containsAny(text, rule.excludedKeywords())) {
            return false;
        }
        return rule.requiredKeywords().isEmpty() || containsAny(text, rule.requiredKeywords());
    }

    private static boolean containsAny(String text, Set<String> keywords) {
        for (String kw : keywords) {
            if (containsKeyword(text, kw)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 对短纯 ASCII 关键词（如 go/ai/rag/llm/java/react/web 等）执行词边界匹配，
     * 防止 "java" 误命中 "javascript"、"go" 误命中 "django/mongodb"、"react" 误命中 "reactive"。
     */
    private static boolean containsKeyword(String text, String kw) {
        if (text == null || kw == null || kw.isEmpty()) {
            return false;
        }
        if (kw.length() <= 5 && isPureAsciiAlnum(kw)) {
            int from = 0;
            int len = text.length();
            int kwLen = kw.length();
            while (from <= len - kwLen) {
                int idx = text.indexOf(kw, from);
                if (idx < 0) {
                    return false;
                }
                boolean leftOk = idx == 0 || !isAsciiLetter(text.charAt(idx - 1));
                int end = idx + kwLen;
                boolean rightOk = end >= len || !isAsciiLetter(text.charAt(end));
                if (leftOk && rightOk) {
                    return true;
                }
                from = idx + 1;
            }
            return false;
        }
        return text.contains(kw);
    }

    private static boolean isPureAsciiAlnum(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (!((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9'))) {
                return false;
            }
        }
        return true;
    }

    private static boolean isAsciiLetter(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
    }
}
