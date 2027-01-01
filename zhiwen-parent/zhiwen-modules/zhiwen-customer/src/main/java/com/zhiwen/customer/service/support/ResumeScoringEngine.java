package com.zhiwen.customer.service.support;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhiwen.customer.domain.interview.UserResume;
import com.zhiwen.customer.domain.interview.dto.ResumeAnalysisRequest;
import com.zhiwen.customer.domain.interview.vo.ResumeAnalysisVO;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 简历技术栈与实战工程启发式智能评测引擎（表驱动分层评分与赛道映射）
 */
@Slf4j
@Component
public class ResumeScoringEngine {

    private record TrackKeywordSpec(List<String> triggers, List<String> keywords) {
    }

    private record ScoreTier(int maxInclusive, String rating, String desc) {
    }

    public static final List<String> TECH_DICTIONARY = List.of(
            "Java", "Python", "Go", "Golang", "C++", "Rust", "Node.js", "TypeScript", "JavaScript",
            "Spring Boot", "Spring Cloud", "Spring Security", "MyBatis-Plus", "MyBatis", "Dubbo", "Netty", "gRPC", "GraalVM",
            "Redis", "Kafka", "RocketMQ", "RabbitMQ", "Elasticsearch", "Nacos", "Sentinel", "Canal", "Seata", "Zookeeper",
            "MySQL", "PostgreSQL", "Oracle", "MongoDB", "ClickHouse", "TiDB", "ShardingSphere",
            "Docker", "Kubernetes", "K8s", "Linux", "Nginx", "CI/CD", "Jenkins", "Prometheus", "Grafana", "SkyWalking",
            "Flink", "Spark", "Hadoop", "Hive", "PyTorch", "TensorFlow", "LangChain", "RAG", "Agent", "大模型", "LLM",
            "Vue3", "Vue", "React", "Element-Plus",
            "分布式锁", "分库分表", "读写分离", "多级缓存", "消息幂等", "DDD", "领域驱动设计", "JVM调优", "SQL优化", "高可用架构"
    );

    private static final List<String[]> TECH_LAYERS = List.of(
            new String[]{"java", "go", "python", "c++", "spring", "vue", "react", "js", "ts"},
            new String[]{"redis", "kafka", "rocketmq", "netty", "mq", "dubbo"},
            new String[]{"mysql", "elasticsearch", "tidb", "clickhouse", "oracle", "mongodb"},
            new String[]{"docker", "k8s", "kubernetes", "linux", "nginx", "rag", "大模型", "ci/cd"},
            new String[]{"分布式", "分库分表", "缓存", "调优", "ddd", "锁", "架构"}
    );

    private static final List<TrackKeywordSpec> TRACK_SPECS = List.of(
            new TrackKeywordSpec(List.of("java"), List.of("java", "spring", "jvm", "mybatis", "netty", "tomcat", "maven", "spring boot", "微服务")),
            new TrackKeywordSpec(List.of("go", "golang"), List.of("go", "golang", "gin", "gorm", "协程", "channel", "grpc")),
            new TrackKeywordSpec(List.of("c++", "cpp"), List.of("c++", "cpp", "stl", "linux", "指针", "内存", "makefile", "cmake")),
            new TrackKeywordSpec(List.of("python"), List.of("python", "django", "fastapi", "flask", "numpy", "pandas", "pytorch")),
            new TrackKeywordSpec(List.of("前端", "web", "vue", "react"), List.of("vue", "react", "javascript", "typescript", "js", "ts", "css", "html", "vite", "webpack", "前端", "node")),
            new TrackKeywordSpec(List.of("ai", "大模型", "llm", "算法", "nlp", "cv", "rag", "agent"), List.of("llm", "大模型", "rag", "agent", "nlp", "cv", "算法", "pytorch", "tensorflow", "transformer", "embedding", "向量", "微调", "prompt")),
            new TrackKeywordSpec(List.of("大数据", "spark", "flink", "hadoop", "数仓"), List.of("spark", "flink", "hadoop", "hive", "hbase", "kafka", "数仓", "数据仓库", "clickhouse", "etl", "离线", "实时计算")),
            new TrackKeywordSpec(List.of("数据库", "dba", "存储"), List.of("mysql", "redis", "dba", "sql", "索引", "事务", "tidb", "clickhouse", "elasticsearch", "分库分表", "慢查询", "调优")),
            new TrackKeywordSpec(List.of("云原生", "sre", "运维", "k8s", "devops"), List.of("k8s", "kubernetes", "docker", "devops", "ci/cd", "prometheus", "sre", "linux", "运维", "容器", "监控", "grafana")),
            new TrackKeywordSpec(List.of("测试", "sdet", "安全"), List.of("测试", "自动化", "jmeter", "pytest", "selenium", "压测", "用例", "安全", "渗透", "漏洞", "sdet"))
    );

    private static final Pattern PROJECT_PREFIX_PATTERN = Pattern.compile("(?:项目名称|项目经历|项目经验|核心项目|项目)[：:\\s]+([\\u4e00-\\u9fa5A-Za-z0-9_（）()\\-—]{3,30})");
    private static final Pattern PROJECT_BRACKET_PATTERN = Pattern.compile("【([\\u4e00-\\u9fa5A-Za-z0-9_（）()\\-—]{3,25}(?:系统|平台|中台|中心|工程|引擎|助手|商城|后台|架构|组件|小程序|APP))】");
    private static final Pattern METRIC_PATTERN = Pattern.compile("([0-9]+[万Ww千Kk+]*\\s*(?:QPS|TPS|PV|UV|并发)|(?:降低|提升|减少|增加|压降|优化|缩减)[了为\\s]*[0-9]+(?:\\.[0-9]+)?%|(?:由|从)[0-9a-zA-Z\\.]+[降提高至压到]+[0-9]+(?:\\.[0-9]+)?(?:ms|毫秒|秒|s|%)|[0-9]+(?:\\.[0-9]+)?(?:ms|毫秒)\\s*(?:响应|延迟|耗时)|(?:千万|百万|亿)级[0-9\\u4e00-\\u9fa5]{0,6})");

    private final ObjectMapper objectMapper;

    public ResumeScoringEngine(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public void applyHeuristicAnalysis(UserResume resume, ResumeAnalysisRequest request) {
        String text = request.getResumeContent() != null ? request.getResumeContent() : "";
        String targetJob = StringUtils.hasText(request.getTargetJob()) ? request.getTargetJob() : "后端高级开发工程师";
        String targetCompany = StringUtils.hasText(request.getCompanyTarget()) ? request.getCompanyTarget() : "一线互联网大厂";

        List<String> detectedTags = extractTechTags(text);
        List<String> detectedProjects = extractProjects(text);
        List<String> detectedMetrics = extractMetrics(text);

        int score;
        if (detectedProjects.isEmpty() && detectedTags.isEmpty()) {
            score = 30;
        } else {
            int raw = 50 + calcTechStackScore(detectedTags) + calcProjectScore(detectedProjects, text)
                    + calcMetricsScore(detectedMetrics, text) + calcEngineeringScore(text)
                    + calcFitScore(targetJob, targetCompany, detectedTags, text);
            score = Math.max(35, Math.min(raw, 100));
        }

        String level = score >= 92 ? "阿里P7+/字节2-2 资深技术专家"
                : score >= 85 ? "阿里P6+/字节2-1 骨干级研发标杆"
                : score >= 75 ? "大厂标准中高级工程师"
                : score >= 60 ? "技术扎实准入级开发者"
                : "初阶成长型 / 亟待丰富实战项目";

        List<String> highlights = new ArrayList<>();
        if (detectedProjects.isEmpty() && detectedTags.isEmpty()) {
            highlights.add("【无对口技术亮点】：简历未检测到与【" + targetJob + "】相关的对口工程项目或核心技术栈，实战积累严重不足");
            highlights.add("【工程实战缺失】：履历内容未体现该技术方向所需的系统研发、架构设计或攻坚成果");
        } else if (!detectedProjects.isEmpty()) {
            String p1 = detectedProjects.get(0);
            String tagSummary = !detectedTags.isEmpty() ? String.join("、", detectedTags.subList(0, Math.min(4, detectedTags.size()))) : "业务核心";
            highlights.add("深度参与/主导【" + p1 + "】核心模块研发，技术体系涵盖 " + tagSummary + "，具备扎实的工程落地经验");
            if (!detectedMetrics.isEmpty()) {
                highlights.add("履历体现清晰的技术产出量化意识（如：" + String.join("、", detectedMetrics.subList(0, Math.min(2, detectedMetrics.size()))) + "），架构攻坚成效显著");
            } else if (detectedProjects.size() >= 2) {
                highlights.add("在【" + detectedProjects.get(1) + "】中展现出良好的业务抽象与系统演进能力，具备多系统开发经验");
            } else {
                highlights.add("具备【" + p1 + "】完整的业务功能交付记录，建议进一步强化底层架构与技术攻坚深度");
            }
        } else {
            String tagSummary = String.join("、", detectedTags.subList(0, Math.min(4, detectedTags.size())));
            highlights.add("具备 " + tagSummary + " 等基础技能储备，但简历中未呈现独立完整的端到端实战项目");
            highlights.add("掌握相关技术基础语法与应用，建议尽快补充对口项目落地沉淀，提升工程说服力");
        }

        List<String> gaps = new ArrayList<>();
        if (detectedTags.isEmpty()) {
            gaps.add("【技术栈脱节】：简历未出现与目标岗位【" + targetJob + "】相关的对口编程语言与技术栈，专业储备不足");
        }
        if (detectedProjects.isEmpty()) {
            gaps.add("【工程项目缺失】：简历中无明确命名的技术/系统研发项目经历，大厂技术初筛通过率极低");
        } else {
            gaps.add("在【" + detectedProjects.get(0) + "】中针对极端网络抖动、服务雪崩及分布式一致性异常的容灾兜底策略阐述相对精简");
        }
        if (detectedMetrics.isEmpty()) {
            gaps.add("【缺乏量化成效】：项目职责以日常工作罗列为主，缺少量化业务收益（如核心接口QPS吞吐、SQL耗时压降比、系统SLA可用性）");
        } else {
            gaps.add("对简历中提及的量化指标（" + detectedMetrics.get(0) + "）建议在面试前准备详尽的压测火焰图或监控基准数据，增强面试答辩可信度");
        }

        List<String> questions = buildPredictedQuestions(targetJob, targetCompany, detectedTags, detectedProjects, detectedMetrics);
        String star = (detectedProjects.isEmpty() && detectedTags.isEmpty())
                ? "当前简历内容与技术岗位【" + targetJob + "】严重脱节，无法套用现有经历进行技术面 STAR 重塑。强烈建议：首先围绕【" + targetJob + "】核心技术栈动手落地至少一个完整的端到端实战项目，再按 S(业务场景/技术难点) ➔ T(架构攻坚目标) ➔ A(具体技术选型与实现细节) ➔ R(性能压测或实际量化成效) 的规范标准重新撰写履历。"
                : "针对目标岗位【" + targetJob + "】与目标企业【" + targetCompany + "】，建议紧扣 STAR 原则重构"
                + (!detectedProjects.isEmpty() ? "【" + detectedProjects.get(0) + "】" : "核心项目")
                + "描述：明确 S(面临的业务洪峰/瓶颈痛点) ➔ T(架构攻坚与稳定性目标) ➔ A(采用的具体底层机制与重构方案) ➔ R(以量化数据呈现吞吐量与可用性提升)，大厂招聘委员会非常看重量化结果。";

        resume.setMatchScore(score);
        resume.setMatchLevel(level);
        try {
            resume.setTechTags(objectMapper.writeValueAsString(detectedTags));
            resume.setProjectHighlights(objectMapper.writeValueAsString(highlights));
            resume.setResumeGaps(objectMapper.writeValueAsString(gaps));
            resume.setPredictedQuestions(objectMapper.writeValueAsString(questions));
        } catch (Exception ignore) {
        }
        resume.setStarAdvice(star);
    }

    private List<String> buildPredictedQuestions(String targetJob, String targetCompany,
                                                 List<String> tags, List<String> projects, List<String> metrics) {
        List<String> questions = new ArrayList<>();
        if (projects.isEmpty() && tags.isEmpty()) {
            questions.add("【经历真实性核查】：简历中未出现与【" + targetJob + "】对口的技术研发项目，请如实说明你跨界应聘该岗位的动机与真实水平？");
            questions.add("【实际动手能力】：针对【" + targetJob + "】专业领域，你目前是否有可供核验的独立代码工程、开源实践或个人作品？");
            questions.add("【大厂门槛与差距】：面对【" + targetCompany + "】的技术招聘门槛，你打算如何系统性补齐缺乏真实业务项目的短板？");
        } else if (!projects.isEmpty()) {
            String p1 = projects.get(0);
            String primaryTag = !tags.isEmpty() ? tags.get(0) : "核心模块";
            questions.add("结合你在【" + p1 + "】中使用 " + primaryTag + " 的真实场景，请详细说明其核心架构设计是怎样的？遇到过最棘手的线上故障或性能瓶颈是什么？");
            if (projects.size() >= 2) {
                questions.add("在【" + projects.get(1) + "】的设计与落地过程中，你承担的最核心技术职责是什么？与【" + p1 + "】相比在架构复杂度上有何演进？");
            } else if (tags.size() >= 2) {
                questions.add("你在【" + p1 + "】中同时使用了 " + primaryTag + " 与 " + tags.get(1) + "，两者的职责边界如何划分？数据一致性或网络调用超时如何保证？");
            } else {
                questions.add("针对【" + p1 + "】，如果核心业务流量未来增长 10 倍，你认为系统最先面临瓶颈的单点是什么？你将如何重构？");
            }
            questions.add(!metrics.isEmpty()
                    ? "你在简历中提到【" + metrics.get(0) + "】的量化成效，请复盘其测量基准、优化方案及最终验证方法论？"
                    : "简历在【" + p1 + "】中并未列出具体吞吐与响应耗时指标，请如实复盘该系统上线后的真实流量规模与线上稳定性表现？");
        } else {
            String primaryTag = tags.get(0);
            questions.add("简历提及你掌握 " + primaryTag + "，请结合底层原理详细阐述其核心实现机制？你在哪些实际场景中动手应用过？");
            questions.add("当前履历中缺少明确的技术项目经历，请说明你在学习或实践 " + primaryTag + " 过程中完成过哪些实验或作品？");
            questions.add("如果面试官要求现场针对【" + targetJob + "】手撕一段生产级代码，你最有把握实现的业务或算法模块是什么？");
        }
        return questions;
    }

    public List<String> extractTechTags(String text) {
        List<String> found = new ArrayList<>();
        if (!StringUtils.hasText(text)) {
            return found;
        }
        for (String tag : TECH_DICTIONARY) {
            Pattern p = tag.matches("^[A-Za-z0-9_+#.-]+$")
                    ? Pattern.compile("(?i)(?<=^|[^A-Za-z0-9_])" + Pattern.quote(tag) + "(?=[^A-Za-z0-9_]|$)")
                    : Pattern.compile(Pattern.quote(tag), Pattern.CASE_INSENSITIVE);
            if (p.matcher(text).find()) {
                found.add(tag);
            }
        }
        return found;
    }

    public List<String> extractProjects(String text) {
        List<String> projects = new ArrayList<>();
        if (!StringUtils.hasText(text)) {
            return projects;
        }
        collectMatches(PROJECT_PREFIX_PATTERN, text, projects);
        collectMatches(PROJECT_BRACKET_PATTERN, text, projects);
        if (projects.size() < 2) {
            for (String line : text.split("\n")) {
                String trimmed = line.trim();
                if (trimmed.length() >= 4 && trimmed.length() <= 28
                        && endsWithAny(trimmed, "系统", "平台", "中台", "中心", "商城", "引擎")
                        && isValidProjectName(trimmed) && !projects.contains(trimmed)) {
                    projects.add(trimmed);
                    if (projects.size() >= 4) break;
                }
            }
        }
        return projects;
    }

    private void collectMatches(Pattern pattern, String text, List<String> target) {
        Matcher m = pattern.matcher(text);
        while (m.find() && target.size() < 4) {
            String pName = m.group(1).trim();
            if (isValidProjectName(pName) && !target.contains(pName)) {
                target.add(pName);
            }
        }
    }

    public boolean isValidProjectName(String name) {
        return StringUtils.hasText(name)
                && !containsAny(name, "职责", "业绩", "描述", "背景", "技术栈", "环境", "经验", "http");
    }

    public List<String> extractMetrics(String text) {
        List<String> metrics = new ArrayList<>();
        if (!StringUtils.hasText(text)) {
            return metrics;
        }
        Matcher m = METRIC_PATTERN.matcher(text);
        while (m.find() && metrics.size() < 4) {
            String val = m.group().trim();
            if (!metrics.contains(val)) {
                metrics.add(val);
            }
        }
        return metrics;
    }

    public ResumeAnalysisVO toVO(UserResume resume) {
        ResumeAnalysisVO vo = new ResumeAnalysisVO();
        vo.setId(resume.getId());
        vo.setFileName(resume.getFileName());
        vo.setRawContent(resume.getRawContent());
        vo.setTargetJob(resume.getTargetJob());
        vo.setTargetCompany(resume.getTargetCompany());
        vo.setMatchScore(resume.getMatchScore());
        vo.setMatchLevel(resume.getMatchLevel());
        vo.setStarAdvice(resume.getStarAdvice());
        vo.setUpdateTime(resume.getUpdateTime());
        vo.setTechTags(parseJsonList(resume.getTechTags()));
        vo.setProjectHighlights(parseJsonList(resume.getProjectHighlights()));
        vo.setResumeGaps(parseJsonList(resume.getResumeGaps()));
        vo.setPredictedQuestions(parseJsonList(resume.getPredictedQuestions()));
        vo.setScoreDetails(buildScoreDetails(resume));
        return vo;
    }

    public List<ResumeAnalysisVO.ScoreDimensionItem> buildScoreDetails(UserResume resume) {
        String text = resume.getRawContent() != null ? resume.getRawContent() : "";
        List<String> tags = parseJsonList(resume.getTechTags());
        List<String> projects = extractProjects(text);
        List<String> metrics = extractMetrics(text);

        int[] caps = {10, 10, 10, 5, 5};
        int[] raw = {
                calcTechStackScore(tags),
                calcProjectScore(projects, text),
                calcMetricsScore(metrics, text),
                calcEngineeringScore(text),
                calcFitScore(resume.getTargetJob(), resume.getTargetCompany(), tags, text)
        };
        int targetScore = Math.max(60, Math.min(resume.getMatchScore() != null ? resume.getMatchScore() : 60, 100));
        int[] adj = normalizeScores(raw, caps, targetScore - 60);

        String projectStr = String.join("、", projects);
        String metricStr = String.join("、", metrics.subList(0, Math.min(2, metrics.size())));
        String targetJobStr = StringUtils.hasText(resume.getTargetJob()) ? resume.getTargetJob() : "后端开发";
        String targetCompStr = StringUtils.hasText(resume.getTargetCompany()) ? resume.getTargetCompany() : "一线互联网大厂";

        List<ResumeAnalysisVO.ScoreDimensionItem> list = new ArrayList<>();
        int sumAdj = adj[0] + adj[1] + adj[2] + adj[3] + adj[4];
        int baseScore = Math.max(0, Math.min(60, (tags.isEmpty() && projects.isEmpty() && sumAdj == 0) ? 0 : 60));
        list.add(new ResumeAnalysisVO.ScoreDimensionItem("基准及格门槛", baseScore, 60,
                baseScore >= 60 ? "合格" : "未达标",
                baseScore >= 60 ? "包含规范合法履历文本，享有大厂技术准入及格起评分" : "简历缺少基础工程与技术栈要素，未达基准门槛"));
        list.add(scoreItem("核心技术栈广度与深度", adj[0], 10,
                new ScoreTier(0, "匮乏", "未检测到核心技术栈标签，缺乏专业编程语言与工程组件说明"),
                new ScoreTier(3, "初浅", "仅掌握基础单一技术（已识别 " + tags.size() + " 项技能），缺乏中间件与存储架构体系"),
                new ScoreTier(6, "基础", "掌握常用编程语言与组件（已识别 " + tags.size() + " 项技能），建议进一步拓展微服务与分布式体系"),
                new ScoreTier(8, "良好", "具备较完善的技术栈体系（覆盖语言、数据库与核心中间件等 " + tags.size() + " 项技能）"),
                new ScoreTier(10, "卓越", "技术栈全面且具备深度（涵盖核心语言、微服务、中间件、持久化与分布式高级架构等 " + tags.size() + " 项技能）")));
        list.add(scoreItem("项目经历与系统复杂度", adj[1], 10,
                new ScoreTier(0, "匮乏", "未提取到明确命名的软件工程项目经历，建议以规范标题（如【核心项目经历】）陈述"),
                new ScoreTier(5, "基础", "已识别【" + projectStr + "】，业务体量与架构深度相对初阶"),
                new ScoreTier(8, "良好", "已识别【" + projectStr + "】等核心系统，具备分布式业务演进深度"),
                new ScoreTier(10, "卓越", "核心系统架构复杂度突出，具备高并发、分布式微服务或海量业务深厚实战落地沉淀")));
        list.add(scoreItem("STAR量化业务成效", adj[2], 10,
                new ScoreTier(0, "偏弱", "项目职责缺乏量化指标，建议补充 QPS 吞吐、耗时压降与故障降幅等量化成果"),
                new ScoreTier(5, "基础", "体现部分量化描述，建议进一步按照 STAR 原则明确业务成果对比（Before vs After）"),
                new ScoreTier(8, "良好", "体现清晰量化收益（如：" + metricStr + "），说服力显著"),
                new ScoreTier(10, "卓越", "量化成果详实且突出（如：" + metricStr + "），架构攻坚与业务价值说服力极强")));
        list.add(scoreItem("高可用工程与容灾规范", adj[3], 5,
                new ScoreTier(0, "缺失", "未体现高可用容灾架构或工程规范，建议补充限流熔断、监控报警及自动化测试"),
                new ScoreTier(2, "基础", "体现基础工程规范，建议补充全链路压测、分布式事务回滚及高可用防击穿策略"),
                new ScoreTier(5, "优异", "体现限流熔断、监控告警、容灾逃生或单元测试等成熟工程防护防线")));
        list.add(scoreItem("目标岗位与名企契合度", adj[4], 5,
                new ScoreTier(0, "严重脱节", "简历专业领域与【" + targetJobStr + "】严重脱离，未检索到对口技术栈，跨赛道匹配度极低"),
                new ScoreTier(1, "微弱相关", "仅具备少量边缘关联技能，缺乏【" + targetJobStr + "】核心专业沉淀"),
                new ScoreTier(2, "偏弱匹配", "具备部分基础技术，但与【" + targetJobStr + "】主流技术要求匹配度较低，建议补充垂直对口项目"),
                new ScoreTier(3, "基本对口", "基本掌握【" + targetJobStr + "】核心基础，但距【" + targetCompStr + "】名企岗位的技术深度与工程体量仍有差距"),
                new ScoreTier(4, "良好契合", "技术栈与经历紧扣【" + targetJobStr + "】，符合【" + targetCompStr + "】主流用人标准"),
                new ScoreTier(5, "深度对标", "深度对标【" + targetJobStr + "】及【" + targetCompStr + "】技术要求，技术架构与业务体量高度契合")));
        return list;
    }

    private int[] normalizeScores(int[] raw, int[] caps, int targetBonus) {
        int[] adjusted = new int[raw.length];
        if (targetBonus == 0) {
            return adjusted;
        }
        int rawSum = Arrays.stream(raw).sum();
        if (rawSum == 0) {
            int rem = targetBonus;
            for (int i = 0; i < raw.length && rem > 0; i++) {
                int alloc = Math.min(rem, caps[i] * targetBonus / 40);
                adjusted[i] = alloc;
                rem -= alloc;
            }
            for (int idx = 0; rem > 0; idx++) {
                int pos = idx % raw.length;
                if (adjusted[pos] < caps[pos]) {
                    adjusted[pos]++;
                    rem--;
                }
            }
            return adjusted;
        }
        double factor = (double) targetBonus / rawSum;
        int curSum = 0;
        for (int i = 0; i < raw.length; i++) {
            adjusted[i] = Math.min(caps[i], Math.max(0, (int) Math.round(raw[i] * factor)));
            curSum += adjusted[i];
        }
        while (curSum < targetBonus) {
            boolean changed = false;
            for (int i = 0; i < raw.length && curSum < targetBonus; i++) {
                if (adjusted[i] < caps[i]) { adjusted[i]++; curSum++; changed = true; }
            }
            if (!changed) break;
        }
        while (curSum > targetBonus) {
            boolean changed = false;
            for (int i = raw.length - 1; i >= 0 && curSum > targetBonus; i--) {
                if (adjusted[i] > 0) { adjusted[i]--; curSum--; changed = true; }
            }
            if (!changed) break;
        }
        return adjusted;
    }

    private static ResumeAnalysisVO.ScoreDimensionItem scoreItem(String name, int score, int max, ScoreTier... tiers) {
        ScoreTier chosen = tiers[tiers.length - 1];
        for (ScoreTier tier : tiers) {
            if (score <= tier.maxInclusive()) {
                chosen = tier;
                break;
            }
        }
        return new ResumeAnalysisVO.ScoreDimensionItem(name, score, max, chosen.rating(), chosen.desc());
    }

    public List<String> parseJsonList(String json) {
        if (!StringUtils.hasText(json)) {
            return Collections.emptyList();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<String>>() {});
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }

    public int calcTechStackScore(List<String> tags) {
        if (tags == null || tags.isEmpty()) {
            return 0;
        }
        int score = 0;
        for (String[] layer : TECH_LAYERS) {
            if (tags.stream().anyMatch(t -> containsAny(t.toLowerCase(), layer))) {
                score += 2;
            }
        }
        return Math.min(score == 0 ? Math.min(tags.size(), 2) : score, 10);
    }

    public int calcProjectScore(List<String> projects, String text) {
        if (projects == null || projects.isEmpty()) {
            return 0;
        }
        int score = 3 + (projects.size() >= 2 ? 3 : 0);
        if (StringUtils.hasText(text) && containsAny(text, "高并发", "分布式", "微服务", "千万", "亿级", "集群", "海量")) {
            score += 4;
        }
        return Math.min(score, 10);
    }

    public int calcMetricsScore(List<String> metrics, String text) {
        if (!StringUtils.hasText(text)) {
            return 0;
        }
        int score = 0;
        if (metrics != null && !metrics.isEmpty()) {
            score += metrics.size() >= 2 ? 6 : 4;
        }
        if (containsAny(text, "压降", "提升", "降低", "缩短", "优化至", "提速")) score += 2;
        if (containsAny(text, "故障", "可用性", "资损", "SLA", "99.")) score += 2;
        return Math.min(score, 10);
    }

    public int calcEngineeringScore(String text) {
        if (!StringUtils.hasText(text)) {
            return 0;
        }
        int score = 0;
        if (containsAny(text, "熔断", "降级", "限流", "Sentinel", "容灾", "链路追踪", "SkyWalking", "监控", "压测")) score += 3;
        if (containsAny(text, "单元测试", "Code Review", "代码规范", "CI/CD", "重构", "DDD", "自动化")) score += 2;
        return Math.min(score, 5);
    }

    public int calcFitScore(String targetJob, String targetCompany, List<String> tags, String text) {
        if (!StringUtils.hasText(text)) {
            return 0;
        }
        String lowerText = text.toLowerCase();
        List<String> trackKeywords = getJobTrackKeywords(StringUtils.hasText(targetJob) ? targetJob : "");
        int trackHits = 0;
        for (String kw : trackKeywords) {
            if (lowerText.contains(kw.toLowerCase())) trackHits++;
        }
        if (tags != null) {
            for (String tag : tags) {
                if (trackKeywords.stream().anyMatch(kw -> tag.equalsIgnoreCase(kw))) trackHits++;
            }
        }
        int trackScore = trackHits >= 4 ? 3 : trackHits >= 2 ? 2 : trackHits >= 1 ? 1 : 0;
        int companyScore = 0;
        if (trackScore > 0) {
            boolean hasHighScale = containsAny(text, "高并发", "海量", "千万", "亿级", "分布式", "QPS", "架构", "SLA", "99.", "调优", "微服务", "容灾");
            boolean hasNormalScale = containsAny(text, "项目", "系统", "重构", "上线", "核心");
            companyScore = (hasHighScale && trackScore >= 2) ? 2 : ((hasNormalScale || hasHighScale) ? 1 : 0);
        }
        return Math.min(trackScore + companyScore, 5);
    }

    public List<String> getJobTrackKeywords(String job) {
        if (!StringUtils.hasText(job)) {
            return List.of("开发", "系统", "软件", "工程");
        }
        String lower = job.toLowerCase();
        for (TrackKeywordSpec spec : TRACK_SPECS) {
            if (spec.triggers().stream().anyMatch(lower::contains)) {
                return spec.keywords();
            }
        }
        String clean = job.replaceAll("工程师|开发|专家|架构师|高级|资深|初级|助理", "").trim();
        return clean.length() >= 2 ? List.of(clean) : List.of();
    }

    private static boolean containsAny(String text, String... keywords) {
        for (String kw : keywords) {
            if (text.contains(kw)) {
                return true;
            }
        }
        return false;
    }

    private static boolean endsWithAny(String text, String... suffixes) {
        for (String s : suffixes) {
            if (text.endsWith(s)) {
                return true;
            }
        }
        return false;
    }
}
