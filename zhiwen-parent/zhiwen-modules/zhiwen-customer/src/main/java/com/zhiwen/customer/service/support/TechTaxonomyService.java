package com.zhiwen.customer.service.support;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 统一技术词典与赛道分类工具（单一真相源 + 词边界精确匹配）。
 * 彻底消除 Java 误中 JavaScript、Go 误中 MongoDB / Django / Google 等子串碰撞缺陷，
 * 并统一 CareerController、ResumeScoringEngine、InterviewExperienceController、StudyMasteryController 的口径。
 */
@Component
public class TechTaxonomyService {

    public static final List<String> UNIFIED_SKILLS = List.of(
            "Java", "Spring", "SpringBoot", "SpringCloud", "MyBatis", "JVM", "JUC", "Netty", "Tomcat", "Dubbo", "Seata",
            "MySQL", "PostgreSQL", "Oracle", "SQL", "Redis", "MongoDB", "Elasticsearch", "ClickHouse", "TiDB",
            "RocketMQ", "Kafka", "RabbitMQ", "Nginx", "Docker", "Kubernetes", "K8s", "Linux", "Git", "CI/CD",
            "Prometheus", "Grafana", "Istio", "Go", "Golang", "C#", ".NET", "Unity", "C++", "Rust", "Python",
            "Django", "FastAPI", "Flask", "PyTorch", "TensorFlow", "LLM", "RAG", "Agent", "LangChain", "Transformer",
            "Vue", "Vue3", "React", "TypeScript", "JavaScript", "Node.js", "HTML", "CSS", "Webpack", "Vite",
            "Flutter", "Android", "iOS", "HarmonyOS", "Spark", "Flink", "Hadoop", "Hive", "Doris", "Airflow",
            "多线程", "高并发", "分布式", "微服务", "缓存", "消息队列", "分库分表", "事务", "索引",
            "测试", "自动化", "压测", "安全", "渗透"
    );

    public static final Map<String, String> DIRECTION_LABELS;

    static {
        Map<String, String> map = new LinkedHashMap<>();
        map.put("java", "Java 后端");
        map.put("csharp", "C# / .NET / Unity");
        map.put("frontend", "前端工程");
        map.put("ai", "AI / 大模型 / 算法");
        map.put("cpp", "C++ 系统与研发");
        map.put("qa", "测试开发 / QA");
        map.put("product", "产品 / 运营 / 设计");
        map.put("go", "Go / 云原生");
        map.put("ops", "运维 / SRE / 安全");
        map.put("bigdata", "大数据 / 数据研发");
        map.put("mobile", "移动端 / 客户端");
        map.put("embedded", "嵌入式 / 硬件");
        DIRECTION_LABELS = Collections.unmodifiableMap(map);
    }

    private static final Map<String, Pattern> SKILL_PATTERNS = buildPatterns();

    private static Map<String, Pattern> buildPatterns() {
        Map<String, Pattern> map = new LinkedHashMap<>();
        for (String skill : UNIFIED_SKILLS) {
            boolean asciiTerm = skill.chars().allMatch(c -> c < 128);
            if (asciiTerm) {
                String quoted = Pattern.quote(skill.toLowerCase(Locale.ROOT));
                // 严格 ASCII 词边界：防止 java 命中 javascript、go 命中 mongodb/google/django、c 命中 css
                String regex = "(?<![a-z0-9_+#.])" + quoted + "(?![a-z0-9_+#.])";
                map.put(skill, Pattern.compile(regex, Pattern.CASE_INSENSITIVE));
            } else {
                map.put(skill, Pattern.compile(Pattern.quote(skill), Pattern.CASE_INSENSITIVE));
            }
        }
        return Collections.unmodifiableMap(map);
    }

    public static boolean containsTerm(String text, String term) {
        if (!StringUtils.hasText(text) || !StringUtils.hasText(term)) {
            return false;
        }
        Pattern cached = SKILL_PATTERNS.get(term);
        if (cached != null) {
            return cached.matcher(text).find();
        }
        boolean ascii = term.chars().allMatch(c -> c < 128);
        if (ascii) {
            String regex = "(?<![a-z0-9_+#.])" + Pattern.quote(term.trim()) + "(?![a-z0-9_+#.])";
            return Pattern.compile(regex, Pattern.CASE_INSENSITIVE).matcher(text).find();
        }
        return text.toLowerCase(Locale.ROOT).contains(term.trim().toLowerCase(Locale.ROOT));
    }

    public static boolean containsAnyTerm(String text, String... terms) {
        if (!StringUtils.hasText(text) || terms == null) {
            return false;
        }
        for (String t : terms) {
            if (containsTerm(text, t)) {
                return true;
            }
        }
        return false;
    }

    public Set<String> extractMatchedSkills(String text) {
        if (!StringUtils.hasText(text)) {
            return Collections.emptySet();
        }
        Set<String> matched = new LinkedHashSet<>();
        for (Map.Entry<String, Pattern> e : SKILL_PATTERNS.entrySet()) {
            if (e.getValue().matcher(text).find()) {
                matched.add(e.getKey());
            }
        }
        return matched;
    }

    public static String directionLabel(String code) {
        if (!StringUtils.hasText(code)) {
            return "综合技术";
        }
        return DIRECTION_LABELS.getOrDefault(code.trim().toLowerCase(Locale.ROOT), code);
    }
}
