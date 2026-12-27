package com.zhiwen.customer.service.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhiwen.customer.config.CustomerAiProperties;
import com.zhiwen.customer.domain.CustomerAiConfig;
import com.zhiwen.customer.domain.CustomerKnowledge;
import com.zhiwen.customer.domain.interview.InterviewSession;
import com.zhiwen.customer.domain.interview.InterviewTurn;
import com.zhiwen.customer.mapper.CustomerAiConfigMapper;
import com.zhiwen.customer.mapper.CustomerKnowledgeMapper;
import com.zhiwen.customer.service.CustomerAiClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 模拟面试智能出题与三阶段状态机引擎
 */
@Slf4j
@Component
public class InterviewQuestionEngine {

    private static final long CONFIG_ID = 1L;

    public enum JobTrack {
        BACKEND_JAVA,
        SYSTEMS_HIGH_PERF,
        FRONTEND_MOBILE,
        AI_LLM,
        BIG_DATA,
        DATABASE_STORAGE,
        CLOUD_NATIVE_SRE,
        QA_SECURITY
    }

    public record XiaolinQuestionResult(
            String dimension,
            String question,
            String standardReference,
            Long knowledgeId,
            int depthLevel
    ) {}

    public record ProjectDrillResult(
            String dimension,
            String question,
            String standardReference
    ) {}

    public record CodingProblemResult(
            String question,
            String standardReference
    ) {}

    private static final int TOP_K_BASE = 6;
    private static final int TOP_K_MAX = 10;
    private static final int MAX_RESUME_TOKEN_SCORE = 45;

    private static final String STAGE2_INTRO_PREFIX =
            "很好，对你的背景有了初步了解。接下来我们进入第二环节【核心基础八股与底层技术考查】。首先深入聊聊：";
    private static final String STAGE2_FALLBACK_PREFIX =
            "很好，对你的背景有了初步了解。接下来我们进入第二环节【核心基础八股与底层技术考查】。首先：";
    private static final String STAGE3_INTRO_PREFIX =
            "基础八股考查告一段落。接下来进入第三环节【简历项目与生产实战深度追问】。";

    private final CustomerKnowledgeMapper knowledgeMapper;
    private final CustomerAiConfigMapper aiConfigMapper;
    private final CustomerAiClient aiClient;
    private final CustomerAiProperties aiProperties;
    private final ObjectMapper objectMapper;

    public InterviewQuestionEngine(
            CustomerKnowledgeMapper knowledgeMapper,
            CustomerAiConfigMapper aiConfigMapper,
            CustomerAiClient aiClient,
            CustomerAiProperties aiProperties,
            ObjectMapper objectMapper) {
        this.knowledgeMapper = knowledgeMapper;
        this.aiConfigMapper = aiConfigMapper;
        this.aiClient = aiClient;
        this.aiProperties = aiProperties;
        this.objectMapper = objectMapper;
    }

    public static int resolveStage(int turnNum, int totalTurns) {
        if (turnNum <= 1) {
            return 1;
        }
        int stage2End = totalTurns <= 10 ? Math.max(2, totalTurns / 2) : 11;
        if (turnNum <= stage2End) {
            return 2;
        }
        return 3;
    }

    public static String resolveStageName(int stage) {
        return switch (stage) {
            case 1 -> "环节一：自我介绍";
            case 2 -> "环节二：基础八股文";
            case 3 -> "环节三：简历项目追问";
            default -> "综合技术考查";
        };
    }

    public String generateSelfIntroQuestion(InterviewSession session) {
        String stylePersona = getStylePersona(session.getInterviewerStyle());
        StringBuilder sb = new StringBuilder();
        sb.append("你现在是").append(stylePersona).append("。候选人正在面试【").append(session.getTargetJob()).append("】岗位。\n");
        sb.append("当前是面试的第一环节：【自我介绍】。\n");
        if (session.getId() != null) {
            sb.append("【场次标识】：").append(session.getId()).append("\n");
        }
        if (StringUtils.hasText(session.getResumeSummary())) {
            sb.append("【候选人绑定的个人简历信息】：\n").append(session.getResumeSummary()).append("\n");
        }
        sb.append("请向候选人提出自我介绍要求。\n");
        sb.append("要求：\n");
        sb.append("1. 符合你的面试官风格，专业严谨、真实自然；\n");
        sb.append("2. 明确要求候选人用2~3分钟做一个简要的自我介绍，重点结合其技术栈背景、过往主导的核心项目以及自身核心技术专长进行阐述；\n");
        sb.append("3. 严禁废话客套，直接输出提问正文，120字以内。");

        String fallback = StringUtils.hasText(session.getResumeSummary())
                ? "你好，欢迎参加本次【" + session.getTargetJob() + "】技术面试！我是今天的技术面试官。请你先用2~3分钟做一个简要的自我介绍，可以重点结合你的技术背景、简历中主导的核心业务项目以及你最擅长的技术专长进行阐述。"
                : "你好，欢迎参加本次【" + session.getTargetJob() + "】技术面试！我是今天的技术面试官。请你先用2~3分钟做一个简要的自我介绍，重点介绍一下你的技术栈、过往项目经验以及你对该岗位的核心技术优势。";

        String aiResult = callAi(sb.toString(), fallback);
        return cleanAiText(aiResult);
    }

    public String generateSelfIntroStandardRef(InterviewSession session) {
        String job = StringUtils.hasText(session.getTargetJob()) ? session.getTargetJob() : "高级开发工程师";
        return "【标杆满分自我介绍示范 (STAR+技术矩阵法)】\n"
                + "1. 基本定位与职业背景：面试官您好，非常高兴参加本次【" + job + "】技术面试。我有一线互联网大厂核心业务研发经验，主导负责高并发分布式架构设计与高可用系统治理。\n"
                + "2. 核心技术栈与专长：熟练掌握Java多线程与JMM底层模型、AQS并发编程，深入理解MySQL InnoDB索引、事务隔离与MVCC并发控制机制；在Redis分布式缓存设计、高并发消息中间件（Kafka/RocketMQ）可靠投递以及微服务高可用熔断治理方面有深度生产实战积累。\n"
                + "3. 核心项目与量化产出：曾主导过核心业务系统从0到1架构重构与大促抗峰，针对突发峰值流量与慢SQL瓶颈，通过链路异步化、分库分表与多级缓存优化，将系统支撑QPS提升数倍，P99接口耗时显著下降，保障全链路零故障运行。\n"
                + "4. 总结与期许：期待今天能与您就系统底层机制、核心架构选型以及极端生产排障展开深入交流！";
    }

    public int resolveDrillDepth(int projectIndex, Integer lastScore) {
        if (projectIndex <= 2) {
            return (lastScore != null && lastScore >= 85) ? 2 : 1;
        } else if (projectIndex <= 6) {
            if (lastScore != null && lastScore >= 90) return 3;
            if (lastScore != null && lastScore < 60) return 1;
            return 2;
        } else {
            return 3;
        }
    }

    public XiaolinQuestionResult resolveXiaolinFundamentalQuestion(
            InterviewSession session,
            JobTrack track,
            int fundamentalIndex,
            List<InterviewTurn> existTurns,
            Integer previousScore) {
        return resolveXiaolinFundamentalQuestion(
                session, track, fundamentalIndex, existTurns, previousScore,
                Collections.emptySet(), Collections.emptySet());
    }

    public XiaolinQuestionResult resolveXiaolinFundamentalQuestion(
            InterviewSession session,
            JobTrack track,
            int fundamentalIndex,
            List<InterviewTurn> existTurns,
            Integer previousScore,
            Set<Long> recentHistoryKnowledgeIds,
            Set<String> recentHistoryQuestions) {
        String category = resolveXiaolinCategory(session.getId(), track, fundamentalIndex, session.getResumeSummary());
        Set<Long> usedKnowledgeIds = new HashSet<>();
        Set<String> currentSessionQuestions = new HashSet<>();
        if (existTurns != null) {
            for (InterviewTurn et : existTurns) {
                if (et.getMatchedKnowledgeId() != null) {
                    usedKnowledgeIds.add(et.getMatchedKnowledgeId());
                }
                String norm = normalizeQuestionForDedup(et.getQuestion());
                if (StringUtils.hasText(norm)) {
                    currentSessionQuestions.add(norm);
                }
            }
        }
        Set<Long> safeHistoryIds = recentHistoryKnowledgeIds != null ? recentHistoryKnowledgeIds : Collections.emptySet();
        Set<String> normalizedHistoryQuestions = new HashSet<>();
        if (recentHistoryQuestions != null) {
            for (String hq : recentHistoryQuestions) {
                String norm = normalizeQuestionForDedup(hq);
                if (StringUtils.hasText(norm)) {
                    normalizedHistoryQuestions.add(norm);
                }
            }
        }

        try {
            LambdaQueryWrapper<CustomerKnowledge> wrapper = new LambdaQueryWrapper<CustomerKnowledge>()
                    .likeRight(CustomerKnowledge::getLegacyId, "xl-")
                    .eq(CustomerKnowledge::getCategory, category)
                    .eq(CustomerKnowledge::getStatus, 1);
            if (!usedKnowledgeIds.isEmpty()) {
                wrapper.notIn(CustomerKnowledge::getId, usedKnowledgeIds);
            }
            List<CustomerKnowledge> candidateList = knowledgeMapper.selectList(wrapper);

            if (candidateList != null && !candidateList.isEmpty()) {
                CustomerKnowledge selected = filterXiaolinQuestionByResume(
                        candidateList, session.getResumeSummary(), previousScore,
                        currentSessionQuestions, safeHistoryIds, normalizedHistoryQuestions);
                if (selected != null) {
                    String prefix = (fundamentalIndex == 1) ? STAGE2_INTRO_PREFIX : "";
                    String question = prefix + selected.getQuestion();
                    String stdRef = "【小林coding官方高分示范答案】\n" + selected.getAnswer();
                    int depth = (selected.getAnswer() != null && selected.getAnswer().length() > 500) ? 2 : 1;
                    String dimension = "【环节二·" + category + "】" + (selected.getKeywords() != null ? selected.getKeywords() : category);
                    return new XiaolinQuestionResult(safeTruncate(dimension, 64), safeTruncate(question, 1000), stdRef, selected.getId(), depth);
                }
            }
        } catch (Exception ex) {
            log.warn("查询小林coding基础八股题库异常，启用高可用兜底: {}", ex.getMessage());
        }

        int fallbackIdx = pickDeduplicatedFallbackIndex(
                session.getId(), track, fundamentalIndex, currentSessionQuestions, normalizedHistoryQuestions);
        String fallbackQ = resolveFundamentalFallback(track, fallbackIdx);
        if (fundamentalIndex == 1) {
            fallbackQ = STAGE2_FALLBACK_PREFIX + fallbackQ;
        }
        String stdRef = resolveFundamentalFallbackRef(track, fallbackIdx);
        return new XiaolinQuestionResult(safeTruncate("【环节二·" + category + "】核心八股考查", 64), safeTruncate(fallbackQ, 1000), stdRef, null, 2);
    }

    public ProjectDrillResult generateProjectDrillQuestion(
            InterviewSession session,
            JobTrack track,
            int projectIndex,
            int nextDepth,
            InterviewTurn previousTurn,
            Integer previousScore,
            String previousFeedback) {
        return generateProjectDrillQuestion(
                session, track, projectIndex, nextDepth, previousTurn, previousScore, previousFeedback, Collections.emptySet());
    }

    public ProjectDrillResult generateProjectDrillQuestion(
            InterviewSession session,
            JobTrack track,
            int projectIndex,
            int nextDepth,
            InterviewTurn previousTurn,
            Integer previousScore,
            String previousFeedback,
            Set<String> excludedQuestions) {
        String stylePersona = getStylePersona(session.getInterviewerStyle());
        StringBuilder sb = new StringBuilder();
        sb.append("你现在是").append(stylePersona).append("。候选人正在面试【").append(session.getTargetJob()).append("】岗位。\n");
        sb.append("当前进行到第三环节：【简历项目追问】第 ").append(projectIndex).append(" 题，考查深度：L").append(nextDepth).append("。\n");
        if (session.getId() != null) {
            sb.append("【场次标识】：").append(session.getId()).append("\n");
        }
        sb.append("\n");

        String resumeSummary = session.getResumeSummary();
        boolean hasResume = StringUtils.hasText(resumeSummary);
        if (hasResume) {
            String trimmedResume = resumeSummary.length() > 1500 ? resumeSummary.substring(0, 1500) + "..." : resumeSummary;
            sb.append("【候选人绑定的真实简历信息（项目经历/技术栈/薄弱点）】：\n").append(trimmedResume).append("\n\n");
        } else {
            sb.append("【候选人本次未上传个人简历】，目标岗位为：【").append(session.getTargetJob())
                    .append("】（目标企业：").append(session.getCompanyTarget()).append("）。\n\n");
        }

        if (previousTurn != null && StringUtils.hasText(previousTurn.getUserAnswer())) {
            sb.append("【上一题考查维度与题目】：").append(previousTurn.getDimension()).append(" - ").append(previousTurn.getQuestion()).append("\n");
            sb.append("【上一题候选人真实回答】：").append(previousTurn.getUserAnswer()).append("\n");
            if (previousScore != null) {
                sb.append("【上一题AI考官评审诊断】：得分 ").append(previousScore).append("分；").append(previousFeedback).append("\n");
            }
            sb.append("\n");
        }

        if (excludedQuestions != null && !excludedQuestions.isEmpty()) {
            sb.append("【近期已考过的题目（严禁重复或换皮照搬，必须切入全新维度）】：\n");
            int count = 0;
            for (String eq : excludedQuestions) {
                String norm = normalizeQuestionForDedup(eq);
                if (StringUtils.hasText(norm)) {
                    sb.append("- ").append(safeTruncate(norm, 120)).append("\n");
                    if (++count >= 8) {
                        break;
                    }
                }
            }
            sb.append("\n");
        }

        sb.append(buildProjectDrillRules(hasResume, session.getTargetJob()));
        sb.append("5. 请严格按以下 JSON 格式输出，不要输出任何额外的包裹代码块或多余文字：\n");
        sb.append("{\n");
        sb.append("  \"dimension\": \"项目架构选型与高并发抗峰\",\n");
        sb.append("  \"question\": \"出题正文，150字以内，面试官口吻直接提问\",\n");
        sb.append("  \"standardReference\": \"【标杆示范满分答案 (项目深度实战)】\\n1. 核心原理...\\n2. 架构落地...\\n3. 生产排障...\"\n");
        sb.append("}");

        String prompt = sb.toString();
        String aiResult = callAi(prompt, null);

        if (StringUtils.hasText(aiResult)) {
            try {
                String cleanJson = extractJson(aiResult);
                JsonNode root = objectMapper.readTree(cleanJson);
                String q = root.path("question").asText("");
                String dim = root.path("dimension").asText("核心项目架构深挖");
                String ref = root.path("standardReference").asText("");
                if (StringUtils.hasText(q)) {
                    if (projectIndex == 1) {
                        q = STAGE3_INTRO_PREFIX + q;
                    }
                    if (!StringUtils.hasText(ref)) {
                        ref = generateDefaultProjectRef(session, dim, q);
                    }
                    return new ProjectDrillResult(safeTruncate(dim, 64), safeTruncate(cleanAiText(q), 1000), ref);
                }
            } catch (Exception ex) {
                log.warn("解析项目深挖出题 JSON 失败，启用启发式保底: {}", ex.getMessage());
            }
        }

        return resolveContextualProjectFallback(session, track, projectIndex, nextDepth, excludedQuestions);
    }

    public ProjectDrillResult resolveContextualProjectFallback(InterviewSession session, JobTrack track, int projectIndex, int depth) {
        return resolveContextualProjectFallback(session, track, projectIndex, depth, Collections.emptySet());
    }

    public ProjectDrillResult resolveContextualProjectFallback(
            InterviewSession session, JobTrack track, int projectIndex, int depth, Set<String> excludedQuestions) {
        Set<String> normExcluded = new HashSet<>();
        if (excludedQuestions != null) {
            for (String q : excludedQuestions) {
                String norm = normalizeQuestionForDedup(q);
                if (StringUtils.hasText(norm)) {
                    normExcluded.add(norm);
                }
            }
        }
        List<Integer> order = new ArrayList<>(List.of(1, 2, 3, 4, 5, 6, 7, 8, 9));
        long seed = (session != null && session.getId() != null)
                ? (session.getId() ^ 0x517CC1B727220A95L)
                : ThreadLocalRandom.current().nextLong();
        Collections.shuffle(order, new Random(seed));

        int pickedIndex = order.get((Math.max(1, projectIndex) - 1) % order.size());
        String pickedDim = resolveProjectDrillDimension(track, pickedIndex);
        String pickedQ = resolveProjectDrillFallback(session, pickedDim, track, pickedIndex);
        if (normExcluded.contains(normalizeQuestionForDedup(pickedQ))) {
            for (int candidateIdx : order) {
                String dim = resolveProjectDrillDimension(track, candidateIdx);
                String q = resolveProjectDrillFallback(session, dim, track, candidateIdx);
                if (!normExcluded.contains(normalizeQuestionForDedup(q))) {
                    pickedDim = dim;
                    pickedQ = q;
                    break;
                }
            }
        }
        if (projectIndex == 1) {
            pickedQ = STAGE3_INTRO_PREFIX + pickedQ;
        }
        String ref = generateDefaultProjectRef(session, pickedDim, pickedQ);
        return new ProjectDrillResult(pickedDim, pickedQ, ref);
    }

    /**
     * 终局算法与工程手撕题智能生成：优先 AI 结合岗位/简历定制并排除历史已考题；失败则从多题池去重随机抽取。
     */
    public CodingProblemResult generateCodingProblem(
            InterviewSession session, JobTrack track, Set<String> excludedQuestions) {
        Set<String> normExcluded = new LinkedHashSet<>();
        if (excludedQuestions != null) {
            for (String eq : excludedQuestions) {
                String norm = normalizeQuestionForDedup(eq);
                if (StringUtils.hasText(norm)) {
                    normExcluded.add(norm);
                }
            }
        }

        // 1. 优先由大模型结合岗位轨道与简历定制原创/变式算法工程题
        if (session != null) {
            String stylePersona = getStylePersona(session.getInterviewerStyle());
            StringBuilder sb = new StringBuilder();
            sb.append("你现在是").append(stylePersona).append("。候选人正在面试【").append(session.getTargetJob()).append("】岗位。\n");
            sb.append("现在进入面试最后一轮：【终局算法与工程代码手撕】。\n");
            if (session.getId() != null) {
                sb.append("【场次标识】：").append(session.getId()).append("\n");
            }
            if (StringUtils.hasText(session.getResumeSummary())) {
                String trimmedResume = session.getResumeSummary().length() > 1000
                        ? session.getResumeSummary().substring(0, 1000) + "..."
                        : session.getResumeSummary();
                sb.append("【候选人简历背景】：\n").append(trimmedResume).append("\n");
            }
            if (!normExcluded.isEmpty()) {
                sb.append("【候选人近期已考过的算法/工程题（严禁重复或同题换皮）】：\n");
                int cnt = 0;
                for (String eq : normExcluded) {
                    if (eq.contains("代码实战题") || eq.contains("沙箱") || eq.contains("实现一个") || eq.contains("手写")) {
                        sb.append("- ").append(safeTruncate(eq, 120)).append("\n");
                        if (++cnt >= 6) {
                            break;
                        }
                    }
                }
            }
            sb.append("\n请命制一道适合在 10~15 分钟内于右侧代码沙箱中手写完成的高含金量工程算法题（如数据结构手写、并发控制、缓存淘汰、调度/限流、流式统计或业务核心算法，严禁照搬已考旧题），并附上完整规范的参考实现与时空复杂度分析。\n");
            sb.append("请严格按以下 JSON 格式返回（不要输出多余解释）：\n");
            sb.append("{\n");
            sb.append("  \"question\": \"【代码实战题】：请在右侧代码沙箱中实现一个『...』，要求...并分析时空复杂度。\",\n");
            sb.append("  \"standardReference\": \"【标杆示范满分答案 (...)】\\n```java\\n...\\n```\\n【复杂度分析】：时间复杂度 ...，空间复杂度 ...。\"\n");
            sb.append("}");

            String aiRes = callAi(sb.toString(), null);
            if (StringUtils.hasText(aiRes)) {
                try {
                    String cleanJson = extractJson(aiRes);
                    JsonNode root = objectMapper.readTree(cleanJson);
                    String q = cleanAiText(root.path("question").asText(""));
                    String ref = root.path("standardReference").asText("").trim();
                    if (StringUtils.hasText(q) && q.length() >= 20 && !isDuplicateCodingQuestion(q, normExcluded)) {
                        if (!q.startsWith("【代码实战题】")) {
                            q = "【代码实战题】：" + q;
                        }
                        if (!StringUtils.hasText(ref)) {
                            ref = "【标杆示范满分答题思路】\n1. 先明确核心数据结构选型与并发/边界约束；\n2. 保证关键路径时间复杂度最优并做好空值、越界防御；\n3. 补充完整的时间与空间复杂度推导。";
                        }
                        return new CodingProblemResult(safeTruncate(q, 1000), ref);
                    }
                } catch (Exception ex) {
                    log.warn("解析终局代码题 JSON 失败，降级至多题池去重随机抽题: {}", ex.getMessage());
                }
            }
        }

        // 2. 降级：从按岗位精心构建的多题池中排除历史已考题后随机抽取
        List<CodingProblemResult> pool = resolveCodingProblemPool(track);
        List<CodingProblemResult> unseen = new ArrayList<>();
        for (CodingProblemResult item : pool) {
            if (!isDuplicateCodingQuestion(item.question(), normExcluded)) {
                unseen.add(item);
            }
        }
        List<CodingProblemResult> activePool = unseen.isEmpty() ? pool : unseen;
        return activePool.get(ThreadLocalRandom.current().nextInt(activePool.size()));
    }

    private boolean isDuplicateCodingQuestion(String candidateQuestion, Set<String> normExcluded) {
        if (normExcluded == null || normExcluded.isEmpty() || !StringUtils.hasText(candidateQuestion)) {
            return false;
        }
        String normCandidate = normalizeQuestionForDedup(candidateQuestion);
        if (normExcluded.contains(normCandidate)) {
            return true;
        }
        String title = extractQuotedTitle(normCandidate);
        if (StringUtils.hasText(title) && title.length() >= 4) {
            for (String ex : normExcluded) {
                if (ex.contains(title)) {
                    return true;
                }
            }
        }
        return false;
    }

    private String extractQuotedTitle(String text) {
        int s = text.indexOf('『');
        int e = text.indexOf('』');
        if (s >= 0 && e > s + 1) {
            return text.substring(s + 1, e).trim();
        }
        return "";
    }

    public List<CodingProblemResult> resolveCodingProblemPool(JobTrack track) {
        JobTrack safeTrack = track != null ? track : JobTrack.BACKEND_JAVA;
        return switch (safeTrack) {
            case SYSTEMS_HIGH_PERF -> List.of(
                    new CodingProblemResult(
                            "【代码实战题】：请在右侧代码沙箱中实现一个『高并发无锁环形队列 (Lock-Free Ring Buffer)』，基于原子 CAS 保证并发安全并分析时空复杂度。",
                            resolveCodingStandardRef(JobTrack.SYSTEMS_HIGH_PERF)
                    ),
                    new CodingProblemResult(
                            "【代码实战题】：请在右侧代码沙箱中实现一个『带虚拟节点的一致性哈希环 (Consistent Hashing Ring)』，支持节点动态增删、O(logN) 路由查找并分析数据倾斜与复杂度。",
                            "【标杆示范满分答案 (一致性哈希环 ConsistentHashRing)】\n"
                                    + "```java\n"
                                    + "public class ConsistentHashRing {\n"
                                    + "    private final int virtualNodes;\n"
                                    + "    private final TreeMap<Long, String> ring = new TreeMap<>();\n"
                                    + "    public ConsistentHashRing(int virtualNodes) { this.virtualNodes = virtualNodes; }\n"
                                    + "    public synchronized void addNode(String node) {\n"
                                    + "        for (int i = 0; i < virtualNodes; i++) ring.put(hash(node + \"#\" + i), node);\n"
                                    + "    }\n"
                                    + "    public synchronized void removeNode(String node) {\n"
                                    + "        for (int i = 0; i < virtualNodes; i++) ring.remove(hash(node + \"#\" + i));\n"
                                    + "    }\n"
                                    + "    public synchronized String route(String key) {\n"
                                    + "        if (ring.isEmpty()) return null;\n"
                                    + "        Map.Entry<Long, String> entry = ring.ceilingEntry(hash(key));\n"
                                    + "        return entry != null ? entry.getValue() : ring.firstEntry().getValue();\n"
                                    + "    }\n"
                                    + "    private long hash(String s) { long h = 1125899906842597L; for (char c : s.toCharArray()) h = 31 * h + c; return h & 0x7fffffffL; }\n"
                                    + "}\n"
                                    + "```\n"
                                    + "【复杂度分析】：路由查询基于红黑树 ceilingEntry 为 O(log(N*V))，空间复杂度 O(N*V)，引入虚拟节点可将标准差压降至 5% 以内。"
                    ),
                    new CodingProblemResult(
                            "【代码实战题】：请在右侧代码沙箱中实现一个『零 GC 固定容量并发对象池 (Concurrent Object Pool)』，支持 borrow/release 归还防泄漏与超时等待，并分析并发开销。",
                            "【标杆示范满分答案 (零GC固定容量并发对象池)】\n"
                                    + "```java\n"
                                    + "public class ConcurrentObjectPool<T> {\n"
                                    + "    private final ArrayBlockingQueue<T> pool;\n"
                                    + "    public ConcurrentObjectPool(int capacity, java.util.function.Supplier<T> factory) {\n"
                                    + "        this.pool = new ArrayBlockingQueue<>(capacity);\n"
                                    + "        for (int i = 0; i < capacity; i++) pool.offer(factory.get());\n"
                                    + "    }\n"
                                    + "    public T borrow(long timeoutMs) throws InterruptedException {\n"
                                    + "        return pool.poll(timeoutMs, TimeUnit.MILLISECONDS);\n"
                                    + "    }\n"
                                    + "    public boolean release(T obj) {\n"
                                    + "        return obj != null && pool.offer(obj);\n"
                                    + "    }\n"
                                    + "}\n"
                                    + "```\n"
                                    + "【复杂度分析】：借出与归还时间复杂度均为 O(1)，空间复杂度 O(Capacity)，避免高频小对象创建导致的 GC 抖动。"
                    ),
                    new CodingProblemResult(
                            "【代码实战题】：请在右侧代码沙箱中实现一个『有界多生产者-多消费者任务调度线程池核心逻辑』，支持核心线程复用、有界队列背压与优雅停机。",
                            "【标杆示范满分答案 (有界任务调度线程池核心)】\n"
                                    + "```java\n"
                                    + "public class MiniThreadPool {\n"
                                    + "    private final BlockingQueue<Runnable> queue;\n"
                                    + "    private volatile boolean shutdown = false;\n"
                                    + "    public MiniThreadPool(int workers, int queueCap) {\n"
                                    + "        this.queue = new ArrayBlockingQueue<>(queueCap);\n"
                                    + "        for (int i = 0; i < workers; i++) {\n"
                                    + "            new Thread(() -> {\n"
                                    + "                while (!shutdown || !queue.isEmpty()) {\n"
                                    + "                    try { Runnable r = queue.poll(200, TimeUnit.MILLISECONDS); if (r != null) r.run(); } catch (InterruptedException ignored) {}\n"
                                    + "                }\n"
                                    + "            }).start();\n"
                                    + "        }\n"
                                    + "    }\n"
                                    + "    public boolean submit(Runnable task) { return !shutdown && queue.offer(task); }\n"
                                    + "    public void shutdown() { this.shutdown = true; }\n"
                                    + "}\n"
                                    + "```\n"
                                    + "【复杂度分析】：任务提交与拉取均为 O(1)，有界阻塞队列天然形成背压防 OOM。"
                    )
            );
            case FRONTEND_MOBILE -> List.of(
                    new CodingProblemResult(
                            "【代码实战题】：请在右侧代码沙箱中手写实现一个『支持并发限制的 Promise 并发调度器 (PromiseScheduler)』，确保任意时刻并发请求数不超过上限并分析复杂度。",
                            resolveCodingStandardRef(JobTrack.FRONTEND_MOBILE)
                    ),
                    new CodingProblemResult(
                            "【代码实战题】：请在右侧代码沙箱中实现一个『支持 TTL 过期、LRU 淘汰与并发请求去重的前端缓存器 (AsyncLRUCache)』，避免同一接口并发穿透并分析时空复杂度。",
                            "【标杆示范满分答案 (并发去重 + TTL LRU 缓存器)】\n"
                                    + "```javascript\n"
                                    + "class AsyncLRUCache {\n"
                                    + "  constructor(capacity = 50, ttlMs = 30000) {\n"
                                    + "    this.capacity = capacity; this.ttlMs = ttlMs;\n"
                                    + "    this.cache = new Map(); this.inflight = new Map();\n"
                                    + "  }\n"
                                    + "  async getOrFetch(key, fetcher) {\n"
                                    + "    const hit = this.cache.get(key);\n"
                                    + "    if (hit && hit.expireAt > Date.now()) {\n"
                                    + "      this.cache.delete(key); this.cache.set(key, hit); return hit.value;\n"
                                    + "    }\n"
                                    + "    if (this.inflight.has(key)) return this.inflight.get(key);\n"
                                    + "    const p = Promise.resolve().then(fetcher).then(val => {\n"
                                    + "      if (this.cache.size >= this.capacity) this.cache.delete(this.cache.keys().next().value);\n"
                                    + "      this.cache.set(key, { value: val, expireAt: Date.now() + this.ttlMs });\n"
                                    + "      return val;\n"
                                    + "    }).finally(() => this.inflight.delete(key));\n"
                                    + "    this.inflight.set(key, p); return p;\n"
                                    + "  }\n"
                                    + "}\n"
                                    + "```\n"
                                    + "【复杂度分析】：利用 JS Map 保序特性实现 O(1) LRU 更新与淘汰，inflight 表合并同 key 并发请求，空间复杂度 O(Capacity)。"
                    ),
                    new CodingProblemResult(
                            "【代码实战题】：请在右侧代码沙箱中实现一个『Vue3 列表 Diff 核心——最长递增子序列 (LIS) 索引求解算法』，要求时间复杂度 O(N log N) 并说明在 DOM 最小移动中的作用。",
                            "【标杆示范满分答案 (O(N log N) 最长递增子序列索引)】\n"
                                    + "```javascript\n"
                                    + "function getSequence(arr) {\n"
                                    + "  const p = arr.slice(), result = [0], len = arr.length;\n"
                                    + "  for (let i = 0; i < len; i++) {\n"
                                    + "    const arrI = arr[i]; if (arrI === 0) continue;\n"
                                    + "    const j = result[result.length - 1];\n"
                                    + "    if (arr[j] < arrI) { p[i] = j; result.push(i); continue; }\n"
                                    + "    let u = 0, v = result.length - 1;\n"
                                    + "    while (u < v) { const c = (u + v) >> 1; if (arr[result[c]] < arrI) u = c + 1; else v = c; }\n"
                                    + "    if (arrI < arr[result[u]]) { if (u > 0) p[i] = result[u - 1]; result[u] = i; }\n"
                                    + "  }\n"
                                    + "  let u = result.length, v = result[u - 1];\n"
                                    + "  while (u-- > 0) { result[u] = v; v = p[v]; }\n"
                                    + "  return result;\n"
                                    + "}\n"
                                    + "```\n"
                                    + "【复杂度分析】：贪心 + 二分查找 + 前驱数组回溯，时间复杂度 O(N log N)，空间复杂度 O(N)，可精准锁定无需移动的最大锚点子集。"
                    ),
                    new CodingProblemResult(
                            "【代码实战题】：请在右侧代码沙箱中实现一个『生产级事件总线 (EventEmitter)』，支持 on / off / once / emit，并在触发过程中安全处理监听器动态卸载。",
                            "【标杆示范满分答案 (生产级 EventEmitter)】\n"
                                    + "```javascript\n"
                                    + "class EventEmitter {\n"
                                    + "  constructor() { this.events = new Map(); }\n"
                                    + "  on(type, fn) { if (!this.events.has(type)) this.events.set(type, new Set()); this.events.get(type).add(fn); return () => this.off(type, fn); }\n"
                                    + "  off(type, fn) { const set = this.events.get(type); if (set) { set.delete(fn); if (set.size === 0) this.events.delete(type); } }\n"
                                    + "  once(type, fn) { const wrap = (...args) => { this.off(type, wrap); fn(...args); }; return this.on(type, wrap); }\n"
                                    + "  emit(type, ...args) { const set = this.events.get(type); if (!set) return; [...set].forEach(fn => fn(...args)); }\n"
                                    + "}\n"
                                    + "```\n"
                                    + "【复杂度分析】：注册与注销 O(1)，触发时拷贝快照 `[...set]` 避免遍历中 `once` 删除导致迭代错位，时间复杂度 O(K)。"
                    )
            );
            case AI_LLM -> List.of(
                    new CodingProblemResult(
                            "【代码实战题】：请在右侧代码沙箱中使用 Python 实现『缩放点积自注意力机制 (Scaled Dot-Product Self-Attention)』，含因果掩码与数值稳定 Softmax，并推导时空复杂度。",
                            "【标杆示范满分答案 (Scaled Dot-Product Self-Attention)】\n"
                                    + "```python\n"
                                    + "import math\n"
                                    + "def softmax(row):\n"
                                    + "    m = max(row)\n"
                                    + "    exps = [math.exp(x - m) for x in row]\n"
                                    + "    s = sum(exps)\n"
                                    + "    return [e / s for e in exps]\n"
                                    + "def self_attention(Q, K, V, causal=True):\n"
                                    + "    n, dk = len(Q), len(Q[0])\n"
                                    + "    scale = math.sqrt(dk)\n"
                                    + "    out = []\n"
                                    + "    for i in range(n):\n"
                                    + "        scores = []\n"
                                    + "        for j in range(n):\n"
                                    + "            if causal and j > i: scores.append(-1e9)\n"
                                    + "            else: scores.append(sum(Q[i][k] * K[j][k] for k in range(dk)) / scale)\n"
                                    + "        w = softmax(scores)\n"
                                    + "        out.append([sum(w[j] * V[j][d] for j in range(n)) for d in range(len(V[0]))])\n"
                                    + "    return out\n"
                                    + "```\n"
                                    + "【复杂度分析】：标准注意力时间复杂度 O(N^2 * d_k)，空间复杂度 O(N^2)；缩放因子 1/sqrt(d_k) 防止点积方差膨胀导致 Softmax 梯度消失。"
                    ),
                    new CodingProblemResult(
                            "【代码实战题】：请在右侧代码沙箱中实现『PagedAttention 分页 KV-Cache 块管理器 (BlockManager)』，支持按请求分配/释放物理块、前缀共享引用计数及 OOM 拦截。",
                            "【标杆示范满分答案 (PagedAttention KV-Cache BlockManager)】\n"
                                    + "```python\n"
                                    + "class KVBlockManager:\n"
                                    + "    def __init__(self, num_blocks, block_size=16):\n"
                                    + "        self.block_size = block_size\n"
                                    + "        self.free_blocks = list(range(num_blocks))\n"
                                    + "        self.ref_count = {}\n"
                                    + "        self.seq_tables = {}\n"
                                    + "    def allocate(self, seq_id, num_tokens):\n"
                                    + "        need = (num_tokens + self.block_size - 1) // self.block_size\n"
                                    + "        if len(self.free_blocks) < need: raise MemoryError('KV-Cache OOM')\n"
                                    + "        blocks = [self.free_blocks.pop() for _ in range(need)]\n"
                                    + "        for b in blocks: self.ref_count[b] = 1\n"
                                    + "        self.seq_tables[seq_id] = blocks\n"
                                    + "        return blocks\n"
                                    + "    def free(self, seq_id):\n"
                                    + "        for b in self.seq_tables.pop(seq_id, []):\n"
                                    + "            self.ref_count[b] -= 1\n"
                                    + "            if self.ref_count[b] == 0: self.free_blocks.append(b)\n"
                                    + "```\n"
                                    + "【复杂度分析】：块分配与回收均摊 O(B)，将连续显存碎片率从 >60% 压降至 <4%。"
                    ),
                    new CodingProblemResult(
                            "【代码实战题】：请在右侧代码沙箱中实现『大模型 Top-K / Top-P (Nucleus) 采样解码器』，支持 Temperature 缩放与数值稳定 Softmax，并分析采样复杂度。",
                            "【标杆示范满分答案 (Top-K & Top-P Nucleus 采样解码器)】\n"
                                    + "```python\n"
                                    + "import math, random\n"
                                    + "def sample_next_token(logits, temperature=0.8, top_k=50, top_p=0.9):\n"
                                    + "    scaled = [x / max(temperature, 1e-5) for x in logits]\n"
                                    + "    m = max(scaled)\n"
                                    + "    probs = [(i, math.exp(x - m)) for i, x in enumerate(scaled)]\n"
                                    + "    total = sum(p for _, p in probs)\n"
                                    + "    probs = sorted([(i, p / total) for i, p in probs], key=lambda x: -x[1])[:top_k]\n"
                                    + "    filtered, cum = [], 0.0\n"
                                    + "    for idx, p in probs:\n"
                                    + "        filtered.append((idx, p)); cum += p\n"
                                    + "        if cum >= top_p: break\n"
                                    + "    r, acc = random.random() * cum, 0.0\n"
                                    + "    for idx, p in filtered:\n"
                                    + "        acc += p\n"
                                    + "        if acc >= r: return idx\n"
                                    + "    return filtered[-1][0]\n"
                                    + "```\n"
                                    + "【复杂度分析】：排序主导时间复杂度 O(V log V)（工程中可用堆选 Top-K 优化至 O(V log K)），空间复杂度 O(V)。"
                    ),
                    new CodingProblemResult(
                            "【代码实战题】：请在右侧代码沙箱中实现『RAG 混合检索倒数排名融合算法 (RRF: Reciprocal Rank Fusion)』，融合 BM25 与向量多路召回结果并输出 Top-K。",
                            "【标杆示范满分答案 (RAG 混合检索 RRF 融合排序)】\n"
                                    + "```python\n"
                                    + "from collections import defaultdict\n"
                                    + "def rrf_fusion(ranked_lists, k=60, top_n=10):\n"
                                    + "    scores = defaultdict(float)\n"
                                    + "    for docs in ranked_lists:\n"
                                    + "        for rank, doc_id in enumerate(docs, start=1):\n"
                                    + "            scores[doc_id] += 1.0 / (k + rank)\n"
                                    + "    return sorted(scores.items(), key=lambda x: -x[1])[:top_n]\n"
                                    + "```\n"
                                    + "【复杂度分析】：汇总耗时 O(M*L)，排序 O(U log U)，对不同量纲的召回分值具备天然尺度不变性。"
                    )
            );
            case BIG_DATA -> List.of(
                    new CodingProblemResult(
                            "【代码实战题】：请在右侧代码沙箱中实现一个『流式热点 Top-K 统计引擎』，结合哈希计数与大小固定为 K 的最小堆输出实时 Top-K，并分析时空复杂度。",
                            "【标杆示范满分答案 (流式 Top-K 最小堆统计)】\n"
                                    + "```java\n"
                                    + "public List<String> topK(List<String> stream, int k) {\n"
                                    + "    Map<String, Integer> freq = new HashMap<>();\n"
                                    + "    for (String s : stream) freq.merge(s, 1, Integer::sum);\n"
                                    + "    PriorityQueue<Map.Entry<String, Integer>> minHeap = new PriorityQueue<>(Comparator.comparingInt(Map.Entry::getValue));\n"
                                    + "    for (var e : freq.entrySet()) {\n"
                                    + "        minHeap.offer(e);\n"
                                    + "        if (minHeap.size() > k) minHeap.poll();\n"
                                    + "    }\n"
                                    + "    List<String> res = new ArrayList<>();\n"
                                    + "    while (!minHeap.isEmpty()) res.add(minHeap.poll().getKey());\n"
                                    + "    Collections.reverse(res); return res;\n"
                                    + "}\n"
                                    + "```\n"
                                    + "【复杂度分析】：时间复杂度 O(N + U log K)，空间复杂度 O(U + K)，适合海量流式热点 Key 识别与倾斜治理。"
                    ),
                    new CodingProblemResult(
                            "【代码实战题】：请在右侧代码沙箱中实现一个『海量数据布隆过滤器 (Bloom Filter)』，基于 BitSet 与多重独立哈希实现插入/存在性判定，并推导误判率影响因素。",
                            "【标杆示范满分答案 (BloomFilter 布隆过滤器)】\n"
                                    + "```java\n"
                                    + "public class SimpleBloomFilter {\n"
                                    + "    private final int size; private final int hashCount; private final BitSet bits;\n"
                                    + "    public SimpleBloomFilter(int size, int hashCount) {\n"
                                    + "        this.size = size; this.hashCount = hashCount; this.bits = new BitSet(size);\n"
                                    + "    }\n"
                                    + "    public void add(String key) {\n"
                                    + "        int h1 = key.hashCode(), h2 = h1 >>> 16;\n"
                                    + "        for (int i = 1; i <= hashCount; i++) bits.set(Math.abs((h1 + i * h2) % size));\n"
                                    + "    }\n"
                                    + "    public boolean mightContain(String key) {\n"
                                    + "        int h1 = key.hashCode(), h2 = h1 >>> 16;\n"
                                    + "        for (int i = 1; i <= hashCount; i++) if (!bits.get(Math.abs((h1 + i * h2) % size))) return false;\n"
                                    + "        return true;\n"
                                    + "    }\n"
                                    + "}\n"
                                    + "```\n"
                                    + "【复杂度分析】：插入和查询时间复杂度均为 O(k)，空间仅占用 m/8 字节，不存在漏判，最优哈希数 k = (m/n)*ln2。"
                    ),
                    new CodingProblemResult(
                            "【代码实战题】：请在右侧代码沙箱中实现『K 路有序数据流外部归并排序 (K-Way Merge)』，模拟海量分片有序文件在受限内存下的高效合并。",
                            "【标杆示范满分答案 (K路有序流最小堆归并)】\n"
                                    + "```java\n"
                                    + "public List<Integer> mergeKSorted(List<List<Integer>> chunks) {\n"
                                    + "    PriorityQueue<int[]> pq = new PriorityQueue<>(Comparator.comparingInt(a -> a[0]));\n"
                                    + "    for (int i = 0; i < chunks.size(); i++) if (!chunks.get(i).isEmpty()) pq.offer(new int[]{chunks.get(i).get(0), i, 0});\n"
                                    + "    List<Integer> out = new ArrayList<>();\n"
                                    + "    while (!pq.isEmpty()) {\n"
                                    + "        int[] cur = pq.poll(); out.add(cur[0]);\n"
                                    + "        int nextIdx = cur[2] + 1;\n"
                                    + "        if (nextIdx < chunks.get(cur[1]).size()) pq.offer(new int[]{chunks.get(cur[1]).get(nextIdx), cur[1], nextIdx});\n"
                                    + "    }\n"
                                    + "    return out;\n"
                                    + "}\n"
                                    + "```\n"
                                    + "【复杂度分析】：时间复杂度 O(N log K)，堆内存仅需 O(K)，完美契合磁盘外部归并场景。"
                    ),
                    new CodingProblemResult(
                            "【代码实战题】：请在右侧代码沙箱中实现一个『带水印与迟到容忍的滚动事件时间窗口聚合器 (Tumbling Event-Time Window)』，处理乱序日志并触发窗口结算。",
                            "【标杆示范满分答案 (Event-Time 水印滚动窗口聚合器)】\n"
                                    + "```java\n"
                                    + "public class TumblingWindowAggregator {\n"
                                    + "    private final long windowMs, allowedLatenessMs;\n"
                                    + "    private long watermark = 0;\n"
                                    + "    private final TreeMap<Long, Long> buckets = new TreeMap<>();\n"
                                    + "    public TumblingWindowAggregator(long windowMs, long allowedLatenessMs) {\n"
                                    + "        this.windowMs = windowMs; this.allowedLatenessMs = allowedLatenessMs;\n"
                                    + "    }\n"
                                    + "    public synchronized List<Map.Entry<Long, Long>> ingest(long eventTs, long val) {\n"
                                    + "        if (eventTs < watermark - allowedLatenessMs) return List.of();\n"
                                    + "        long winStart = (eventTs / windowMs) * windowMs;\n"
                                    + "        buckets.merge(winStart, val, Long::sum);\n"
                                    + "        watermark = Math.max(watermark, eventTs - allowedLatenessMs);\n"
                                    + "        List<Map.Entry<Long, Long>> closed = new ArrayList<>();\n"
                                    + "        while (!buckets.isEmpty() && buckets.firstKey() + windowMs <= watermark) closed.add(buckets.pollFirstEntry());\n"
                                    + "        return closed;\n"
                                    + "    }\n"
                                    + "}\n"
                                    + "```\n"
                                    + "【复杂度分析】：单事件摄入 O(log W)（W为活跃窗口数），通过 watermark 与 allowedLateness 平衡低延迟与乱序容错。"
                    )
            );
            case DATABASE_STORAGE -> List.of(
                    new CodingProblemResult(
                            "【代码实战题】：请在右侧代码沙箱中实现一个『O(1) 时间复杂度的 LFU 缓存淘汰数据结构 (LFUCache)』，支持频次相同时按 LRU 淘汰并分析并发扩展思路。",
                            "【标杆示范满分答案 (O(1) LFU 缓存淘汰器)】\n"
                                    + "```java\n"
                                    + "public class LFUCache {\n"
                                    + "    private final int cap; private int minFreq = 0;\n"
                                    + "    private final Map<Integer, Integer> vals = new HashMap<>(), freqs = new HashMap<>();\n"
                                    + "    private final Map<Integer, LinkedHashSet<Integer>> buckets = new HashMap<>();\n"
                                    + "    public LFUCache(int capacity) { this.cap = capacity; }\n"
                                    + "    public int get(int k) {\n"
                                    + "        if (!vals.containsKey(k)) return -1;\n"
                                    + "        touch(k); return vals.get(k);\n"
                                    + "    }\n"
                                    + "    public void put(int k, int v) {\n"
                                    + "        if (cap <= 0) return;\n"
                                    + "        if (vals.containsKey(k)) { vals.put(k, v); touch(k); return; }\n"
                                    + "        if (vals.size() >= cap) {\n"
                                    + "            Integer evict = buckets.get(minFreq).iterator().next();\n"
                                    + "            buckets.get(minFreq).remove(evict); vals.remove(evict); freqs.remove(evict);\n"
                                    + "        }\n"
                                    + "        vals.put(k, v); freqs.put(k, 1); minFreq = 1;\n"
                                    + "        buckets.computeIfAbsent(1, x -> new LinkedHashSet<>()).add(k);\n"
                                    + "    }\n"
                                    + "    private void touch(int k) {\n"
                                    + "        int f = freqs.get(k); freqs.put(k, f + 1); buckets.get(f).remove(k);\n"
                                    + "        if (f == minFreq && buckets.get(f).isEmpty()) minFreq++;\n"
                                    + "        buckets.computeIfAbsent(f + 1, x -> new LinkedHashSet<>()).add(k);\n"
                                    + "    }\n"
                                    + "}\n"
                                    + "```\n"
                                    + "【复杂度分析】：get 与 put 均为严格 O(1)，空间复杂度 O(Capacity)。"
                    ),
                    new CodingProblemResult(
                            "【代码实战题】：请在右侧代码沙箱中实现一个『事务等待图死锁检测器 (Wait-For Graph Deadlock Detector)』，基于有向图环路检测快速定位死锁事务环。",
                            "【标杆示范满分答案 (事务等待图死锁检测器 DFS 三色标记)】\n"
                                    + "```java\n"
                                    + "public class DeadlockDetector {\n"
                                    + "    private final Map<Long, Set<Long>> waitFor = new HashMap<>();\n"
                                    + "    public void addEdge(long waiterTx, long holderTx) {\n"
                                    + "        waitFor.computeIfAbsent(waiterTx, k -> new HashSet<>()).add(holderTx);\n"
                                    + "    }\n"
                                    + "    public boolean hasDeadlock() {\n"
                                    + "        Map<Long, Integer> state = new HashMap<>(); // 0未访 1访问中 2已完成\n"
                                    + "        for (Long tx : waitFor.keySet()) if (state.getOrDefault(tx, 0) == 0 && dfs(tx, state)) return true;\n"
                                    + "        return false;\n"
                                    + "    }\n"
                                    + "    private boolean dfs(Long u, Map<Long, Integer> state) {\n"
                                    + "        state.put(u, 1);\n"
                                    + "        for (Long v : waitFor.getOrDefault(u, Set.of())) {\n"
                                    + "            int st = state.getOrDefault(v, 0);\n"
                                    + "            if (st == 1 || (st == 0 && dfs(v, state))) return true;\n"
                                    + "        }\n"
                                    + "        state.put(u, 2); return false;\n"
                                    + "    }\n"
                                    + "}\n"
                                    + "```\n"
                                    + "【复杂度分析】：时间复杂度 O(V + E)，空间复杂度 O(V)，生产 InnoDB 会配合回滚代价最小的事务解除死锁。"
                    ),
                    new CodingProblemResult(
                            "【代码实战题】：请在右侧代码沙箱中实现『LSM-Tree MemTable 与多版本 SSTable 压缩合并 (Compaction)』核心逻辑，支持逻辑删除墓碑标记 (Tombstone) 清理。",
                            "【标杆示范满分答案 (LSM-Tree MemTable 与 Tombstone Compaction)】\n"
                                    + "```java\n"
                                    + "public class MiniLsmCompactor {\n"
                                    + "    private static final String TOMBSTONE = \"__DELETED__\";\n"
                                    + "    public TreeMap<String, String> compact(List<TreeMap<String, String>> sstablesOldToNew, boolean dropTombstones) {\n"
                                    + "        TreeMap<String, String> merged = new TreeMap<>();\n"
                                    + "        for (TreeMap<String, String> table : sstablesOldToNew) merged.putAll(table);\n"
                                    + "        if (dropTombstones) merged.entrySet().removeIf(e -> TOMBSTONE.equals(e.getValue()));\n"
                                    + "        return merged;\n"
                                    + "    }\n"
                                    + "}\n"
                                    + "```\n"
                                    + "【复杂度分析】：归并时间复杂度 O(N log K)，仅在最底层 Compaction 确认无更旧 SSTable 时才安全物理擦除 Tombstone。"
                    ),
                    new CodingProblemResult(
                            "【代码实战题】：请在右侧代码沙箱中实现一个『跳表 (SkipList) 核心插入与查找数据结构』，要求平均 O(logN) 检索性能并说明为何 Redis ZSet 选择跳表。",
                            "【标杆示范满分答案 (SkipList 跳表核心实现)】\n"
                                    + "```java\n"
                                    + "public class MiniSkipList {\n"
                                    + "    static class Node { int val; Node[] next; Node(int v, int lv) { val = v; next = new Node[lv]; } }\n"
                                    + "    private static final int MAX_LV = 16; private int level = 1;\n"
                                    + "    private final Node head = new Node(-1, MAX_LV); private final Random rnd = new Random();\n"
                                    + "    public boolean search(int target) {\n"
                                    + "        Node cur = head;\n"
                                    + "        for (int i = level - 1; i >= 0; i--) while (cur.next[i] != null && cur.next[i].val < target) cur = cur.next[i];\n"
                                    + "        return cur.next[0] != null && cur.next[0].val == target;\n"
                                    + "    }\n"
                                    + "    public void add(int num) {\n"
                                    + "        Node[] update = new Node[MAX_LV]; Node cur = head;\n"
                                    + "        for (int i = level - 1; i >= 0; i--) { while (cur.next[i] != null && cur.next[i].val < num) cur = cur.next[i]; update[i] = cur; }\n"
                                    + "        int lv = 1; while (lv < MAX_LV && rnd.nextDouble() < 0.25) lv++;\n"
                                    + "        if (lv > level) { for (int i = level; i < lv; i++) update[i] = head; level = lv; }\n"
                                    + "        Node node = new Node(num, lv);\n"
                                    + "        for (int i = 0; i < lv; i++) { node.next[i] = update[i].next[i]; update[i].next[i] = node; }\n"
                                    + "    }\n"
                                    + "}\n"
                                    + "```\n"
                                    + "【复杂度分析】：平均查找/插入均为 O(logN)，空间 O(N)，相比红黑树范围遍历 ZRANGE 更简洁且无需全局旋转。"
                    )
            );
            case CLOUD_NATIVE_SRE -> List.of(
                    new CodingProblemResult(
                            "【代码实战题】：请在右侧代码沙箱中实现一个『生产级熔断器状态机 (Closed / Open / Half-Open)』，支持失败率阈值触发与冷却期后半开探活自愈。",
                            "【标杆示范满分答案 (生产级熔断器状态机 CircuitBreaker)】\n"
                                    + "```java\n"
                                    + "public class CircuitBreaker {\n"
                                    + "    enum State { CLOSED, OPEN, HALF_OPEN }\n"
                                    + "    private State state = State.CLOSED; private int failures = 0; private long openUntil = 0;\n"
                                    + "    private final int failThreshold; private final long cooldownMs;\n"
                                    + "    public CircuitBreaker(int failThreshold, long cooldownMs) { this.failThreshold = failThreshold; this.cooldownMs = cooldownMs; }\n"
                                    + "    public synchronized boolean allowRequest() {\n"
                                    + "        if (state == State.OPEN) {\n"
                                    + "            if (System.currentTimeMillis() >= openUntil) { state = State.HALF_OPEN; return true; }\n"
                                    + "            return false;\n"
                                    + "        }\n"
                                    + "        return true;\n"
                                    + "    }\n"
                                    + "    public synchronized void recordSuccess() { failures = 0; state = State.CLOSED; }\n"
                                    + "    public synchronized void recordFailure() {\n"
                                    + "        if (++failures >= failThreshold || state == State.HALF_OPEN) {\n"
                                    + "            state = State.OPEN; openUntil = System.currentTimeMillis() + cooldownMs;\n"
                                    + "        }\n"
                                    + "    }\n"
                                    + "}\n"
                                    + "```\n"
                                    + "【复杂度分析】：所有状态转换与放行判断均为 O(1)，有效隔离下游雪崩并自动探活恢复。"
                    ),
                    new CodingProblemResult(
                            "【代码实战题】：请在右侧代码沙箱中实现 Nginx 核心算法『平滑加权轮询负载均衡器 (Smooth Weighted Round-Robin)』，避免高权重节点被连续击穿。",
                            "【标杆示范满分答案 (Nginx 平滑加权轮询 SWRR)】\n"
                                    + "```java\n"
                                    + "public class SmoothWeightedLB {\n"
                                    + "    static class Node { String name; int weight, current = 0; Node(String n, int w) { name = n; weight = w; } }\n"
                                    + "    private final List<Node> nodes;\n"
                                    + "    public SmoothWeightedLB(List<Node> nodes) { this.nodes = nodes; }\n"
                                    + "    public synchronized String next() {\n"
                                    + "        int total = 0; Node best = null;\n"
                                    + "        for (Node n : nodes) {\n"
                                    + "            n.current += n.weight; total += n.weight;\n"
                                    + "            if (best == null || n.current > best.current) best = n;\n"
                                    + "        }\n"
                                    + "        best.current -= total; return best.name;\n"
                                    + "    }\n"
                                    + "}\n"
                                    + "```\n"
                                    + "【复杂度分析】：单次选路时间复杂度 O(N)，权重分布极其均匀（如 5:1:1 调度序列为 A,A,B,A,C,A,A 而非连续 5 次 A）。"
                    ),
                    new CodingProblemResult(
                            "【代码实战题】：请在右侧代码沙箱中实现一个『高并发令牌桶流量整形器 (Token Bucket Limiter)』，支持恒定速率补充与短时突发流量吸收。",
                            "【标杆示范满分答案 (令牌桶流量整形器 TokenBucket)】\n"
                                    + "```java\n"
                                    + "public class TokenBucket {\n"
                                    + "    private final double capacity, refillPerSec; private double tokens; private long lastRefillNs;\n"
                                    + "    public TokenBucket(double capacity, double refillPerSec) {\n"
                                    + "        this.capacity = capacity; this.refillPerSec = refillPerSec;\n"
                                    + "        this.tokens = capacity; this.lastRefillNs = System.nanoTime();\n"
                                    + "    }\n"
                                    + "    public synchronized boolean tryAcquire(double cost) {\n"
                                    + "        long now = System.nanoTime();\n"
                                    + "        tokens = Math.min(capacity, tokens + (now - lastRefillNs) / 1e9 * refillPerSec);\n"
                                    + "        lastRefillNs = now;\n"
                                    + "        if (tokens >= cost) { tokens -= cost; return true; }\n"
                                    + "        return false;\n"
                                    + "    }\n"
                                    + "}\n"
                                    + "```\n"
                                    + "【复杂度分析】：时间复杂度 O(1)，空间复杂度 O(1)，采用单调时钟 `System.nanoTime()` 防止 NTP 时钟回拨。"
                    ),
                    new CodingProblemResult(
                            "【代码实战题】：请在右侧代码沙箱中实现『服务注册中心租约心跳与故障实例摘除器 (LeaseRegistry)』，在毫秒级剔除过期失联节点且防止网络抖动误杀全量实例。",
                            "【标杆示范满分答案 (带自我保护阈值的服务租约注册表)】\n"
                                    + "```java\n"
                                    + "public class LeaseRegistry {\n"
                                    + "    private final ConcurrentHashMap<String, Long> leases = new ConcurrentHashMap<>();\n"
                                    + "    public void renew(String instanceId, long ttlMs) { leases.put(instanceId, System.currentTimeMillis() + ttlMs); }\n"
                                    + "    public List<String> evictExpired() {\n"
                                    + "        long now = System.currentTimeMillis();\n"
                                    + "        List<String> expired = leases.entrySet().stream().filter(e -> e.getValue() < now).map(Map.Entry::getKey).toList();\n"
                                    + "        // 自我保护机制：单次过期比例超 50% 时拒绝全量摘除防网络分区雪崩\n"
                                    + "        if (leases.isEmpty() || expired.size() * 2 > leases.size()) return List.of();\n"
                                    + "        expired.forEach(leases::remove); return expired;\n"
                                    + "    }\n"
                                    + "}\n"
                                    + "```\n"
                                    + "【复杂度分析】：续约 O(1)，巡检摘除 O(N)，具备类似 Nacos/Eureka 的保护阈值防网络分区误杀。"
                    )
            );
            case QA_SECURITY -> List.of(
                    new CodingProblemResult(
                            "【代码实战题】：请在右侧代码沙箱中实现一个『支持动态 QPS 阶梯爬坡的压测速率控制器 (Ramp-up Rate Limiter)』，保证高精度调度与线程安全。",
                            "【标杆示范满分答案 (阶梯爬坡压测速率控制器)】\n"
                                    + "```java\n"
                                    + "public class RampUpLimiter {\n"
                                    + "    private final double startQps, stepQps, maxQps; private final long stepMs, startMs = System.currentTimeMillis();\n"
                                    + "    private long nextPermittedNs = System.nanoTime();\n"
                                    + "    public RampUpLimiter(double startQps, double stepQps, double maxQps, long stepMs) {\n"
                                    + "        this.startQps = startQps; this.stepQps = stepQps; this.maxQps = maxQps; this.stepMs = stepMs;\n"
                                    + "    }\n"
                                    + "    public synchronized boolean tryAcquire() {\n"
                                    + "        long steps = (System.currentTimeMillis() - startMs) / stepMs;\n"
                                    + "        double qps = Math.min(maxQps, startQps + steps * stepQps);\n"
                                    + "        long now = System.nanoTime();\n"
                                    + "        if (now < nextPermittedNs) return false;\n"
                                    + "        nextPermittedNs = now + (long) (1e9 / qps); return true;\n"
                                    + "    }\n"
                                    + "}\n"
                                    + "```\n"
                                    + "【复杂度分析】：O(1) 时间与空间复杂度，纳秒级发压间隔控制，避免突发脉冲压垮被测系统。"
                    ),
                    new CodingProblemResult(
                            "【代码实战题】：请在右侧代码沙箱中实现『开放 API 防重放签名验证器 (Timestamp + Nonce + HMAC)』，同时防御报文篡改、过期请求与重放攻击。",
                            "【标杆示范满分答案 (API 防重放签名校验器)】\n"
                                    + "```java\n"
                                    + "public class ReplayGuardVerifier {\n"
                                    + "    private final long maxSkewMs; private final ConcurrentHashMap<String, Long> nonces = new ConcurrentHashMap<>();\n"
                                    + "    public ReplayGuardVerifier(long maxSkewMs) { this.maxSkewMs = maxSkewMs; }\n"
                                    + "    public boolean verify(long ts, String nonce, String expectedSign, String actualSign) {\n"
                                    + "        long now = System.currentTimeMillis();\n"
                                    + "        if (Math.abs(now - ts) > maxSkewMs) return false;\n"
                                    + "        if (!MessageDigest.isEqual(expectedSign.getBytes(), actualSign.getBytes())) return false;\n"
                                    + "        nonces.entrySet().removeIf(e -> e.getValue() < now);\n"
                                    + "        return nonces.putIfAbsent(nonce, now + maxSkewMs) == null;\n"
                                    + "    }\n"
                                    + "}\n"
                                    + "```\n"
                                    + "【复杂度分析】：采用恒定时间比对 `MessageDigest.isEqual` 防时序侧信道攻击，配合窗口内 Nonce 原子去重彻底阻断重放。"
                    ),
                    new CodingProblemResult(
                            "【代码实战题】：请在右侧代码沙箱中实现『高性能敏感词 DFA 前缀树 (Trie) 过滤器』，支持单遍 O(N) 扫描替换敏感词并兼容中间干扰符跳过。",
                            "【标杆示范满分答案 (敏感词 Trie 树单遍扫描脱敏器)】\n"
                                    + "```java\n"
                                    + "public class SensitiveWordFilter {\n"
                                    + "    static class Node { Map<Character, Node> next = new HashMap<>(); boolean end; }\n"
                                    + "    private final Node root = new Node();\n"
                                    + "    public void addWord(String w) {\n"
                                    + "        Node cur = root; for (char c : w.toCharArray()) cur = cur.next.computeIfAbsent(c, k -> new Node()); cur.end = true;\n"
                                    + "    }\n"
                                    + "    public String mask(String text) {\n"
                                    + "        char[] arr = text.toCharArray();\n"
                                    + "        for (int i = 0; i < arr.length; i++) {\n"
                                    + "            Node cur = root; int j = i, endPos = -1;\n"
                                    + "            while (j < arr.length && (cur = cur.next.get(arr[j])) != null) { if (cur.end) endPos = j; j++; }\n"
                                    + "            if (endPos != -1) { Arrays.fill(arr, i, endPos + 1, '*'); i = endPos; }\n"
                                    + "        }\n"
                                    + "        return new String(arr);\n"
                                    + "    }\n"
                                    + "}\n"
                                    + "```\n"
                                    + "【复杂度分析】：匹配时间复杂度 O(N * L_max)，建树空间复杂度 O(总词长)，高吞吐日志/风控审计场景可进一步升级为 AC 自动机。"
                    ),
                    new CodingProblemResult(
                            "【代码实战题】：请在右侧代码沙箱中实现『多维风控滑动窗口封禁引擎』，当同一 IP/UID 在滑动 60s 内失败次数超阈值时自动触发冷却封禁。",
                            "【标杆示范满分答案 (滑动窗口风控封禁引擎)】\n"
                                    + "```java\n"
                                    + "public class RiskBanEngine {\n"
                                    + "    private final int maxFail; private final long windowMs, banMs;\n"
                                    + "    private final ConcurrentHashMap<String, Deque<Long>> fails = new ConcurrentHashMap<>();\n"
                                    + "    private final ConcurrentHashMap<String, Long> bannedUntil = new ConcurrentHashMap<>();\n"
                                    + "    public RiskBanEngine(int maxFail, long windowMs, long banMs) { this.maxFail = maxFail; this.windowMs = windowMs; this.banMs = banMs; }\n"
                                    + "    public boolean isAllowed(String key) { return bannedUntil.getOrDefault(key, 0L) <= System.currentTimeMillis(); }\n"
                                    + "    public void recordFail(String key) {\n"
                                    + "        long now = System.currentTimeMillis();\n"
                                    + "        Deque<Long> q = fails.computeIfAbsent(key, k -> new ArrayDeque<>());\n"
                                    + "        synchronized (q) {\n"
                                    + "            while (!q.isEmpty() && now - q.peekFirst() > windowMs) q.pollFirst();\n"
                                    + "            q.addLast(now);\n"
                                    + "            if (q.size() >= maxFail) bannedUntil.put(key, now + banMs);\n"
                                    + "        }\n"
                                    + "    }\n"
                                    + "}\n"
                                    + "```\n"
                                    + "【复杂度分析】：细粒度按 Key 加锁避免全局锁竞争，均摊时间复杂度 O(1)。"
                    )
            );
            default -> List.of(
                    new CodingProblemResult(
                            "【代码实战题】：请在右侧代码沙箱中实现一个『高并发滑动窗口限流器 (SlidingWindowRateLimiter)』，需保证多线程安全并分析时空复杂度。",
                            resolveCodingStandardRef(JobTrack.BACKEND_JAVA)
                    ),
                    new CodingProblemResult(
                            "【代码实战题】：请在右侧代码沙箱中实现一个『线程安全 O(1) LRU 缓存淘汰数据结构 (ConcurrentLRUCache)』，基于哈希表+双向链表与读写锁并分析并发瓶颈优化。",
                            "【标杆示范满分答案 (线程安全 O(1) LRU 缓存器)】\n"
                                    + "```java\n"
                                    + "public class ThreadSafeLRUCache<K, V> {\n"
                                    + "    private final int capacity;\n"
                                    + "    private final ReentrantLock lock = new ReentrantLock();\n"
                                    + "    private final LinkedHashMap<K, V> map;\n"
                                    + "    public ThreadSafeLRUCache(int capacity) {\n"
                                    + "        this.capacity = capacity;\n"
                                    + "        this.map = new LinkedHashMap<>(capacity, 0.75f, true) {\n"
                                    + "            @Override protected boolean removeEldestEntry(Map.Entry<K, V> e) { return size() > capacity; }\n"
                                    + "        };\n"
                                    + "    }\n"
                                    + "    public V get(K key) { lock.lock(); try { return map.get(key); } finally { lock.unlock(); } }\n"
                                    + "    public void put(K key, V value) { lock.lock(); try { map.put(key, value); } finally { lock.unlock(); } }\n"
                                    + "}\n"
                                    + "```\n"
                                    + "【复杂度分析】：get/put 时间复杂度 O(1)，空间复杂度 O(Capacity)；超高并发场景可拆分为 16/64 分段锁或 Caffeine RingBuffer 异步写队列。"
                    ),
                    new CodingProblemResult(
                            "【代码实战题】：请在右侧代码沙箱中实现一个『分布式唯一 ID 生成器（雪花算法 Snowflake）』，要求线程安全、支持同毫秒序列号自增及系统时钟回拨防御。",
                            "【标杆示范满分答案 (防时钟回拨分布式雪花算法 Snowflake)】\n"
                                    + "```java\n"
                                    + "public class SnowflakeIdGenerator {\n"
                                    + "    private static final long EPOCH = 1704067200000L;\n"
                                    + "    private final long workerId; private long lastTs = -1L, seq = 0L;\n"
                                    + "    public SnowflakeIdGenerator(long workerId) { this.workerId = workerId & 0x3FFL; }\n"
                                    + "    public synchronized long nextId() {\n"
                                    + "        long ts = System.currentTimeMillis();\n"
                                    + "        if (ts < lastTs) throw new IllegalStateException(\"Clock moved backwards: \" + (lastTs - ts) + \"ms\");\n"
                                    + "        if (ts == lastTs) {\n"
                                    + "            seq = (seq + 1) & 0xFFFL;\n"
                                    + "            if (seq == 0) while ((ts = System.currentTimeMillis()) <= lastTs) {}\n"
                                    + "        } else seq = 0L;\n"
                                    + "        lastTs = ts;\n"
                                    + "        return ((ts - EPOCH) << 22) | (workerId << 12) | seq;\n"
                                    + "    }\n"
                                    + "}\n"
                                    + "```\n"
                                    + "【复杂度分析】：单次生成 O(1) 无外部 IO，单节点每毫秒可生成 4096 个趋势递增 ID；小幅回拨（<5ms）可休眠追平，大幅回拨快速告警报错。"
                    ),
                    new CodingProblemResult(
                            "【代码实战题】：请在右侧代码沙箱中实现一个『高精度延迟任务调度器 (DelayTaskScheduler)』，支持提交延迟任务、按到期时间触发与取消机制，并分析与时间轮的取舍。",
                            "【标杆示范满分答案 (高精度延迟任务调度器 DelayTaskScheduler)】\n"
                                    + "```java\n"
                                    + "public class DelayTaskScheduler {\n"
                                    + "    static class Task implements Delayed {\n"
                                    + "        final long runAtMs; final Runnable action; volatile boolean cancelled;\n"
                                    + "        Task(long delayMs, Runnable a) { this.runAtMs = System.currentTimeMillis() + delayMs; this.action = a; }\n"
                                    + "        @Override public long getDelay(TimeUnit u) { return u.convert(runAtMs - System.currentTimeMillis(), TimeUnit.MILLISECONDS); }\n"
                                    + "        @Override public int compareTo(Delayed o) { return Long.compare(this.runAtMs, ((Task) o).runAtMs); }\n"
                                    + "    }\n"
                                    + "    private final DelayQueue<Task> queue = new DelayQueue<>();\n"
                                    + "    public Task schedule(long delayMs, Runnable action) { Task t = new Task(delayMs, action); queue.offer(t); return t; }\n"
                                    + "    public void dispatchOnce() throws InterruptedException { Task t = queue.take(); if (!t.cancelled) t.action.run(); }\n"
                                    + "}\n"
                                    + "```\n"
                                    + "【复杂度分析】：基于小顶堆插入/弹出 O(logN)，百万级海量连接定时心跳场景可升级为 Netty HashedWheelTimer 时间轮将操作压降至 O(1)。"
                    )
            );
        };
    }

    public String buildProjectDrillRules(boolean hasResume, String targetJob) {
        StringBuilder sb = new StringBuilder();
        sb.append("【出题与过滤铁律】（必须绝对遵守）：\n");
        if (hasResume) {
            sb.append("1. 【必须基于简历】：所有出题必须严格基于候选人简历中真实写明的具体项目经历、系统架构、业务模块或技术栈。直接点名候选人简历中的项目名称或核心组件！\n");
            sb.append("2. 【严格过滤无关考题】：绝对禁止抛出任何与候选人简历不相干的技术、组件或无关业务领域！若简历未提及某技术（如未写过NoSQL/C++/大数据），严禁凭空提问未提及的技术！\n");
        } else {
            sb.append("1. 【无简历直接实战出题】：候选人本次未上传简历，严禁向候选人索要简历或以“未提供简历”为由拒绝出题！请直接结合目标岗位【")
                    .append(StringUtils.hasText(targetJob) ? targetJob : "高级开发工程师")
                    .append("】与候选人在前几轮主动提及的技术栈/项目场景，直接抛出一道真实大厂高并发生产系统架构或线上故障排障实战题！\n");
            sb.append("2. 【紧贴岗位主流技术】：聚焦该岗位核心生产链路（如架构选型权衡、流量抗峰、数据一致性、慢查询/OOM/CPU 100% 止血），严禁跑题至无关岗位领域。\n");
        }
        sb.append("3. 【上下文感知与剥洋葱追问】：根据候选人上一轮回答中的技术漏洞、细节或亮点，展开更深一层的追问（L1架构选型与权衡 -> L2底层数据流与性能瓶颈 -> L3生产极限容灾/CPU 100%/故障止血SOP）；\n");
        sb.append("4. 【同时生成标杆示范答案】：必须为本道题生成高水准的大厂架构师级满分示范答题思路，要求条理分明（分点阐述：原理/架构实现/极端故障应对）；\n");
        return sb.toString();
    }

    public String getStage3IntroPrefix() {
        return STAGE3_INTRO_PREFIX;
    }

    public String buildDefaultProjectRef(InterviewSession session, String dimension, String question) {
        return generateDefaultProjectRef(session, dimension, question);
    }

    public static String normalizeQuestionForDedup(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "";
        }
        String s = raw.trim();
        if (s.startsWith(STAGE2_INTRO_PREFIX)) {
            s = s.substring(STAGE2_INTRO_PREFIX.length()).trim();
        } else if (s.startsWith(STAGE2_FALLBACK_PREFIX)) {
            s = s.substring(STAGE2_FALLBACK_PREFIX.length()).trim();
        } else if (s.startsWith(STAGE3_INTRO_PREFIX)) {
            s = s.substring(STAGE3_INTRO_PREFIX.length()).trim();
        }
        return s.replaceAll("\\s+", " ").trim();
    }

    public String resolveCodingProblem(JobTrack track) {
        return switch (track) {
            case SYSTEMS_HIGH_PERF -> "【代码实战题】：请在右侧代码沙箱中实现一个『高并发无锁环形队列 (Lock-Free Ring Buffer) 或基于原子操作的协程池』，需保证并发安全并分析时空复杂度。";
            case FRONTEND_MOBILE -> "【代码实战题】：请在右侧代码沙箱中手写实现一个『深度优先的虚拟 DOM Diff 算法核心逻辑』或『支持并发限制的 Promise 并发调度器』，并分析其时间与空间复杂度。";
            case AI_LLM -> "【代码实战题】：请在右侧代码沙箱中使用 Python 实现一个『自注意力机制 Self-Attention 或滑动窗口 KV-Cache 内存管理核心逻辑』，并推导其计算时空复杂度。";
            case BIG_DATA -> "【代码实战题】：请在右侧代码沙箱中实现一个『Top-K 热度统计（流式滑动窗口与最小堆结合）』或『海量数据布隆过滤器核心哈希映射』，并分析内存占用与复杂度。";
            case DATABASE_STORAGE -> "【代码实战题】：请在右侧代码沙箱中实现一个『LRU / LFU 缓存淘汰算法核心数据结构』或『跳表 SkipList 插入与查找逻辑』，需保证时间复杂度达到 O(1) 或 O(logN)。";
            case CLOUD_NATIVE_SRE -> "【代码实战题】：请在右侧代码沙箱中编写一段核心逻辑：实现一个『生产级熔断器状态机 (Closed/Open/Half-Open)』，支持滑动失败率窗口统计与自愈探活探测。";
            case QA_SECURITY -> "【代码实战题】：请在右侧代码沙箱中实现一个『支持动态 QPS 阶梯爬坡的压测速率控制器 (Rate Limiter)』，需保证微秒级调度精度与线程安全性。";
            default -> "【代码实战题】：请在右侧代码沙箱中实现一个『高并发限流器（支持滑动窗口计数或令牌桶算法）』，需保证多线程安全并分析时空复杂度。";
        };
    }

    public String resolveCodingStandardRef(JobTrack track) {
        return switch (track) {
            case SYSTEMS_HIGH_PERF -> "【标杆示范满分答案 (无锁环形队列 Lock-Free Ring Buffer)】\n"
                    + "```java\n"
                    + "public class LockFreeRingBuffer<T> {\n"
                    + "    private final Object[] buffer;\n"
                    + "    private final int capacity;\n"
                    + "    private final AtomicLong head = new AtomicLong(0);\n"
                    + "    private final AtomicLong tail = new AtomicLong(0);\n"
                    + "    public LockFreeRingBuffer(int capacity) {\n"
                    + "        this.capacity = capacity;\n"
                    + "        this.buffer = new Object[capacity];\n"
                    + "    }\n"
                    + "    public boolean offer(T item) {\n"
                    + "        long currentTail;\n"
                    + "        do {\n"
                    + "            currentTail = tail.get();\n"
                    + "            if (currentTail - head.get() >= capacity) return false;\n"
                    + "        } while (!tail.compareAndSet(currentTail, currentTail + 1));\n"
                    + "        buffer[(int) (currentTail % capacity)] = item;\n"
                    + "        return true;\n"
                    + "    }\n"
                    + "    @SuppressWarnings(\"unchecked\")\n"
                    + "    public T poll() {\n"
                    + "        long currentHead;\n"
                    + "        do {\n"
                    + "            currentHead = head.get();\n"
                    + "            if (currentHead >= tail.get()) return null;\n"
                    + "        } while (!head.compareAndSet(currentHead, currentHead + 1));\n"
                    + "        return (T) buffer[(int) (currentHead % capacity)];\n"
                    + "    }\n"
                    + "}\n"
                    + "```\n"
                    + "【复杂度分析】：入队出队时间复杂度均为 O(1)，无锁CAS保证极高并发吞吐；空间复杂度 O(N)。";
            case FRONTEND_MOBILE -> "【标杆示范满分答案 (Promise并发调度器 Scheduler)】\n"
                    + "```javascript\n"
                    + "class PromiseScheduler {\n"
                    + "  constructor(maxConcurrent = 2) {\n"
                    + "    this.maxConcurrent = maxConcurrent;\n"
                    + "    this.runningCount = 0;\n"
                    + "    this.queue = [];\n"
                    + "  }\n"
                    + "  add(promiseCreator) {\n"
                    + "    return new Promise((resolve, reject) => {\n"
                    + "      this.queue.push({ promiseCreator, resolve, reject });\n"
                    + "      this.runNext();\n"
                    + "    });\n"
                    + "  }\n"
                    + "  runNext() {\n"
                    + "    if (this.runningCount >= this.maxConcurrent || this.queue.length === 0) return;\n"
                    + "    const { promiseCreator, resolve, reject } = this.queue.shift();\n"
                    + "    this.runningCount++;\n"
                    + "    promiseCreator().then(resolve).catch(reject).finally(() => {\n"
                    + "      this.runningCount--;\n"
                    + "      this.runNext();\n"
                    + "    });\n"
                    + "  }\n"
                    + "}\n"
                    + "```\n"
                    + "【复杂度分析】：时间复杂度 O(1) 调度入队出队，空间复杂度 O(N) 队列排队任务数。";
            default -> "【标杆示范满分答案 (高并发滑动窗口限流器 SlidingWindowRateLimiter)】\n"
                    + "```java\n"
                    + "public class SlidingWindowRateLimiter {\n"
                    + "    private final int limit;\n"
                    + "    private final long windowSizeMs;\n"
                    + "    private final ConcurrentLinkedQueue<Long> timestamps = new ConcurrentLinkedQueue<>();\n"
                    + "    private final Object lock = new Object();\n"
                    + "    public SlidingWindowRateLimiter(int limit, long windowSizeMs) {\n"
                    + "        this.limit = limit;\n"
                    + "        this.windowSizeMs = windowSizeMs;\n"
                    + "    }\n"
                    + "    public boolean tryAcquire() {\n"
                    + "        long now = System.currentTimeMillis();\n"
                    + "        long boundary = now - windowSizeMs;\n"
                    + "        synchronized (lock) {\n"
                    + "            while (!timestamps.isEmpty() && timestamps.peek() <= boundary) {\n"
                    + "                timestamps.poll();\n"
                    + "            }\n"
                    + "            if (timestamps.size() < limit) {\n"
                    + "                timestamps.offer(now);\n"
                    + "                return true;\n"
                    + "            }\n"
                    + "            return false;\n"
                    + "        }\n"
                    + "    }\n"
                    + "}\n"
                    + "```\n"
                    + "【复杂度分析】：平摊时间复杂度 O(1)，空间复杂度 O(Limit) 存储窗口内时间戳，完美解决固定窗口临界突刺问题。";
        };
    }

    public JobTrack detectJobTrack(String job) {
        if (!StringUtils.hasText(job)) {
            return JobTrack.BACKEND_JAVA;
        }
        String s = job.toLowerCase();
        if (s.contains("大模型") || s.contains("llm") || s.contains("rag") || s.contains("agent") || s.contains("nlp") || s.contains("算法") || s.contains("视觉") || s.contains("cv") || s.contains("深度学习") || s.contains("推荐系统")) {
            return JobTrack.AI_LLM;
        }
        if (s.contains("大数据") || s.contains("spark") || s.contains("hadoop") || s.contains("flink") || s.contains("数据仓库") || s.contains("湖仓一体")) {
            return JobTrack.BIG_DATA;
        }
        if (s.contains("mysql") || s.contains("dba") || s.contains("数据库") || s.contains("分布式存储") || s.contains("消息中间件") || s.contains("rocketmq")) {
            return JobTrack.DATABASE_STORAGE;
        }
        if (s.contains("kubernetes") || s.contains("k8s") || s.contains("云原生") || s.contains("devops") || s.contains("sre") || s.contains("稳定性")) {
            return JobTrack.CLOUD_NATIVE_SRE;
        }
        if (s.contains("前端") || s.contains("vue") || s.contains("react") || s.contains("全栈") || s.contains("ios") || s.contains("android")) {
            return JobTrack.FRONTEND_MOBILE;
        }
        if (s.contains("测试") || s.contains("sdet") || s.contains("压测") || s.contains("安全") || s.contains("渗透")) {
            return JobTrack.QA_SECURITY;
        }
        if (s.contains("go") || s.contains("c++") || s.contains("rust") || s.contains("python") || s.contains("底层系统")) {
            return JobTrack.SYSTEMS_HIGH_PERF;
        }
        return JobTrack.BACKEND_JAVA;
    }

    public String getStylePersona(String style) {
        if ("bytedance_tech".equalsIgnoreCase(style)) {
            return "【字节跳动二面技术专家】风格，极其务实、追求极致工程效率与细节边界，强调手撕算法、并发模型与数据结构底层细节";
        }
        if ("gentle_hr".equalsIgnoreCase(style)) {
            return "【资深大厂HRBP】风格，考察自驱力、商业意识、高压沟通协作与冲突化解，深挖过往项目的技术决策与成长复盘";
        }
        if ("standard".equalsIgnoreCase(style)) {
            return "【大厂技术评审委员会】风格，客观标准、全面考察计算机基础、设计模式与架构权衡";
        }
        return "【阿里巴巴P7+资深技术架构师】风格，极其犀利严苛、直击 JVM/OS 汇编底层、高并发线上真实踩坑与千万级流量极限排障";
    }

    public String cleanAiText(String text) {
        if (!StringUtils.hasText(text)) {
            return "";
        }
        String s = text.replaceAll("^[\"'“‘]|[\"'”’]$", "").trim();
        s = s.replaceAll("^(面试官|考官|Q|提问|问题)[:：]\\s*", "").trim();
        return s.replaceAll("^[\"'“‘]|[\"'”’]$", "").trim();
    }

    public static String safeTruncate(String str, int maxLen) {
        if (str == null) {
            return "";
        }
        String t = str.trim();
        return t.length() > maxLen ? t.substring(0, maxLen) : t;
    }

    String resolveXiaolinCategory(Long sessionId, JobTrack track, int fundamentalIndex, String resumeSummary) {
        String lowerResume = StringUtils.hasText(resumeSummary) ? resumeSummary.toLowerCase() : "";
        boolean isCpp = lowerResume.contains("c++") || track == JobTrack.SYSTEMS_HIGH_PERF;
        boolean isGo = lowerResume.contains("go") || lowerResume.contains("golang");
        boolean isQa = track == JobTrack.QA_SECURITY || lowerResume.contains("测试");

        List<String> categories;
        if (isCpp) {
            categories = new ArrayList<>(List.of(
                    "计算机网络与协议", "Linux操作系统与运维", "C++底层高性能", "数据结构与算法",
                    "MySQL与数据存储", "Redis与高性能缓存", "架构与设计模式", "软件工程与架构规范",
                    "消息队列与中间件", "JVM虚拟机与调优"));
        } else if (isGo) {
            categories = new ArrayList<>(List.of(
                    "计算机网络与协议", "Linux操作系统与运维", "Go语言与微服务", "云原生与K8s",
                    "MySQL与数据存储", "Redis与高性能缓存", "数据结构与算法", "消息队列与中间件",
                    "架构与设计模式", "软件工程与架构规范"));
        } else if (isQa) {
            categories = new ArrayList<>(List.of(
                    "自动化测试与质量", "计算机网络与协议", "Linux操作系统与运维", "MySQL与数据存储",
                    "Redis与高性能缓存", "Java核心与并发", "软件工程与架构规范", "消息队列与中间件",
                    "数据结构与算法", "架构与设计模式"));
        } else {
            categories = new ArrayList<>(List.of(
                    "计算机网络与协议", "Linux操作系统与运维", "MySQL与数据存储", "Redis与高性能缓存",
                    "Java核心与并发", "JVM虚拟机与调优", "Spring源码机制", "消息队列与中间件",
                    "数据结构与算法", "架构与设计模式"));
        }

        // 基于场次 ID 进行确定性洗牌：单场内 10 轮覆盖 10 个不重复类目，跨场次类目出场顺序每次都焕然一新
        long seed = sessionId != null ? (sessionId ^ 0x9E3779B97F4A7C15L) : ThreadLocalRandom.current().nextLong();
        Collections.shuffle(categories, new Random(seed));
        int idx = (Math.max(1, fundamentalIndex) - 1) % categories.size();
        return categories.get(idx);
    }

    private record ScoredKnowledge(CustomerKnowledge item, int score) {}

    CustomerKnowledge filterXiaolinQuestionByResume(
            List<CustomerKnowledge> list,
            String resumeSummary,
            Integer previousScore,
            Set<String> currentSessionQuestions,
            Set<Long> recentHistoryKnowledgeIds,
            Set<String> recentHistoryQuestions) {
        if (list == null || list.isEmpty()) {
            return null;
        }
        String lowerResume = StringUtils.hasText(resumeSummary) ? resumeSummary.toLowerCase() : "";
        boolean requireDeep = previousScore != null && previousScore >= 80;
        Set<String> safeCurrentQs = currentSessionQuestions != null ? currentSessionQuestions : Collections.emptySet();
        Set<Long> safeHistoryIds = recentHistoryKnowledgeIds != null ? recentHistoryKnowledgeIds : Collections.emptySet();
        Set<String> safeHistoryQs = recentHistoryQuestions != null ? recentHistoryQuestions : Collections.emptySet();

        List<CustomerKnowledge> sessionEligible = new ArrayList<>();
        List<CustomerKnowledge> freshPool = new ArrayList<>();
        for (CustomerKnowledge item : list) {
            String normQ = normalizeQuestionForDedup(item.getQuestion());
            if (!StringUtils.hasText(normQ) || safeCurrentQs.contains(normQ)) {
                continue;
            }
            sessionEligible.add(item);
            boolean seenInHistory = (item.getId() != null && safeHistoryIds.contains(item.getId()))
                    || safeHistoryQs.contains(normQ);
            if (!seenInHistory) {
                freshPool.add(item);
            }
        }
        if (sessionEligible.isEmpty()) {
            return null;
        }
        // 优先从未在近期历史场次出现过的全新题池中抽题；仅当该类目全部刷遍时才优雅回退
        List<CustomerKnowledge> activePool = !freshPool.isEmpty() ? freshPool : sessionEligible;

        String[] techTokens = {"mysql", "redis", "kafka", "rocketmq", "rabbitmq", "spring", "jvm", "mybatis",
                "dubbo", "netty", "docker", "k8s", "linux", "分库分表", "分布式锁", "缓存", "索引", "线程池", "aqs",
                "gc", "三次握手", "四次挥手", "tcp", "http", "mvcc", "跳表", "微服务"};

        List<ScoredKnowledge> scored = new ArrayList<>(activePool.size());
        for (CustomerKnowledge item : activePool) {
            String q = item.getQuestion().trim();
            String qLower = q.toLowerCase();
            String kw = item.getKeywords() != null ? item.getKeywords().toLowerCase() : "";

            int resumeScore = 0;
            if (StringUtils.hasText(lowerResume)) {
                for (String token : techTokens) {
                    if (lowerResume.contains(token) && (qLower.contains(token) || kw.contains(token))) {
                        resumeScore += 15;
                        if (resumeScore >= MAX_RESUME_TOKEN_SCORE) {
                            resumeScore = MAX_RESUME_TOKEN_SCORE;
                            break;
                        }
                    }
                }
            }

            int score = resumeScore;
            boolean isHard = qLower.contains("原理") || qLower.contains("底层") || qLower.contains("源码")
                    || qLower.contains("调优") || qLower.contains("排查") || qLower.contains("机制");
            if (requireDeep && isHard) {
                score += 10;
            } else if (!requireDeep && !isHard) {
                score += 5;
            }

            if (q.length() >= 8 && q.length() <= 45) {
                score += 5;
            }

            scored.add(new ScoredKnowledge(item, score));
        }

        // 先洗牌再按分数降序排序，打破同分项的数据库主键固定偏置
        Collections.shuffle(scored, ThreadLocalRandom.current());
        scored.sort(Comparator.comparingInt(ScoredKnowledge::score).reversed());

        // 选取 Top-K 高分候选池（并包含与第 K 名同分的题目，最多 TOP_K_MAX 道）
        int kLimit = Math.min(TOP_K_BASE, scored.size());
        int cutoffScore = scored.get(kLimit - 1).score();
        List<ScoredKnowledge> topCandidates = new ArrayList<>(TOP_K_MAX);
        for (ScoredKnowledge sk : scored) {
            if (topCandidates.size() < kLimit || (topCandidates.size() < TOP_K_MAX && sk.score() >= cutoffScore)) {
                topCandidates.add(sk);
            } else {
                break;
            }
        }

        if (topCandidates.size() == 1) {
            return topCandidates.get(0).item();
        }

        // Top-K 加权随机抽取：分值越高权重越大，同时确保高相关候选池中每题都有合理曝光机会
        int minTopScore = topCandidates.get(topCandidates.size() - 1).score();
        int totalWeight = 0;
        int[] weights = new int[topCandidates.size()];
        for (int i = 0; i < topCandidates.size(); i++) {
            int w = Math.max(1, (topCandidates.get(i).score() - minTopScore) + 10);
            weights[i] = w;
            totalWeight += w;
        }
        int roll = ThreadLocalRandom.current().nextInt(totalWeight);
        int acc = 0;
        for (int i = 0; i < topCandidates.size(); i++) {
            acc += weights[i];
            if (roll < acc) {
                return topCandidates.get(i).item();
            }
        }
        return topCandidates.get(0).item();
    }

    private int pickDeduplicatedFallbackIndex(
            Long sessionId,
            JobTrack track,
            int fundamentalIndex,
            Set<String> currentSessionQuestions,
            Set<String> historyQuestions) {
        List<Integer> order = new ArrayList<>(List.of(1, 2, 3, 4, 5, 6, 7, 8, 9, 10));
        long seed = sessionId != null ? (sessionId ^ 0x9E3779B97F4A7C15L) : ThreadLocalRandom.current().nextLong();
        Collections.shuffle(order, new Random(seed));
        int preferred = order.get((Math.max(1, fundamentalIndex) - 1) % order.size());

        String prefNorm = normalizeQuestionForDedup(resolveFundamentalFallback(track, preferred));
        if (!currentSessionQuestions.contains(prefNorm) && !historyQuestions.contains(prefNorm)) {
            return preferred;
        }
        for (int idx : order) {
            String norm = normalizeQuestionForDedup(resolveFundamentalFallback(track, idx));
            if (!currentSessionQuestions.contains(norm) && !historyQuestions.contains(norm)) {
                return idx;
            }
        }
        for (int idx : order) {
            String norm = normalizeQuestionForDedup(resolveFundamentalFallback(track, idx));
            if (!currentSessionQuestions.contains(norm)) {
                return idx;
            }
        }
        return preferred;
    }

    private String resolveFundamentalFallback(JobTrack track, int index) {
        return switch (track) {
            case SYSTEMS_HIGH_PERF -> switch (index) {
                case 1 -> "请深入阐述 Linux 虚拟内存管理中，Page Cache 缓存页与直接 I/O (Direct I/O) 的核心区别与性能权衡？";
                case 2 -> "在多核 CPU 高并发编程中，什么是伪共享（False Sharing）？底层硬件层面是如何通过 Cache Line 对齐进行消除的？";
                case 3 -> "在高性能长连接服务中，Epoll 的水平触发（LT）与边缘触发（ET）在底层就绪通知机制上有何本质差异？";
                case 4 -> "深入拆解协程调度器（如 Go GMP 模型或 C++20 协程）。当发生密集系统调用阻塞时，调度器是如何进行 M 与 P 的解绑让渡的？";
                case 5 -> "对比标准 glibc ptmalloc，Jemalloc 与 TCMalloc 是如何通过 Thread Cache 与 Arena 机制避免多线程内存分配锁竞争的？";
                case 6 -> "请剖析 Linux 零拷贝技术中 mmap 与 sendfile 的系统调用全流程，它们各自减少了几次上下文切换与 CPU 数据拷贝？";
                case 7 -> "在 Raft 分布式共识算法中，Leader 选举机制是如何避免脑裂的？日志复制出现不一致时 Leader 如何强制 Follower 对齐？";
                case 8 -> "设计超低延迟 RPC 协议时，序列化格式（Protobuf/FlatBuffers）在内存反序列化开销与数据包体积上有何深度取舍？";
                case 9 -> "请阐述 C++ 内存模型中的 std::memory_order_relaxed、acquire 与 release 在汇编层面是如何对应 CPU 内存屏障指令的？";
                default -> "当线上高吞吐服务出现微秒级长尾延迟（P999）抖动时，你通常如何使用 Perf、eBPF 或火焰图进行无侵入内核级定位？";
            };
            case FRONTEND_MOBILE -> switch (index) {
                case 1 -> "请从浏览器主线程事件循环出发，详细拆解宏任务（MacroTask）、微任务（MicroTask）与 requestAnimationFrame 渲染帧的精确执行时机。";
                case 2 -> "请详细剖析浏览器渲染引擎从解析 HTML 到像素绘制上屏的关键渲染路径。在何种场景下会触发重排（Reflow）与重绘（Repaint），如何利用合成层提升性能？";
                case 3 -> "请深度对比 Vue3 基于 ES6 Proxy 的响应式依赖收集系统与 React Fiber 架构基于单向链表的时间切片（Time Slicing）机制。";
                case 4 -> "请深入阐述 Vue3 快速 Diff 算法（最长递增子序列）与 Vue2 双端 Diff 算法的核心区别？为什么在列表渲染中绝对不能使用 index 作为 Key？";
                case 5 -> "在现代大型前端工程化构建中，Vite 基于 ESBuild 的依赖预构建与 Rollup 的生产 Tree-shaking 在 AST 语法树标记上有何底层工作原理？";
                case 6 -> "针对 Google 核心性能指标 Core Web Vitals（LCP、INP、CLS），在面对复杂 SPA 应用时，你的全链路诊断手段与前置资源优化手段是什么？";
                case 7 -> "请深度解析 HTTP/2 的多路复用与头部压缩（HPACK）原理。相比 HTTP/2，HTTP/3 为什么转而基于 QUIC（UDP）构建？";
                case 8 -> "在大型 Web 应用中，存储在 Cookie 中的敏感凭据如何防御 XSS 窃取与 CSRF 伪造攻击？CORS 预检请求（OPTIONS）触发的精确条件是什么？";
                case 9 -> "在 Hybrid 跨端混合开发中，JSBridge 的通信原理（URL Schema 拦截与注入 API）是什么？离线缓存与资源版本更新是如何做到秒级生效的？";
                default -> "在微前端架构（如基于 qiankun / Module Federation）设计中，主子应用之间是如何实现 JS 全局沙箱隔离与 CSS 样式污染隔离的？";
            };
            case AI_LLM -> switch (index) {
                case 1 -> "在 Transformer 架构中，为什么 Multi-Head Attention 需要进行缩放点积（Scaling by sqrt(d_k)）？位置编码 RoPE（旋转位置编码）的数学本质是什么？";
                case 2 -> "为什么当前主流大语言模型（如 LLaMA / GPT-4）均采用 Decoder-Only 架构？在自回归生成中，KV-Cache 的显存占用计算公式是什么？";
                case 3 -> "在大模型微调技术中，LoRA 是如何在冻结预训练权重的前提下，通过低秩矩阵分解 A 和 B 实现高效参数微调的？其前向传播计算公式是什么？";
                case 4 -> "对比 RLHF（基于人类反馈的强化学习）中的 PPO 算法与 DPO（直接偏好优化），DPO 是如何通过隐式奖励函数推导摆脱独立 Reward Model 训练的？";
                case 5 -> "在企业级 RAG 检索增强架构中，向量数据库（如 Qdrant / Milvus）的 HNSW 图索引算法是如何平衡召回率与检索时延的？Chunk 切分如何避免语义截断？";
                case 6 -> "在 RAG 系统的高阶重排阶段，为什么需要将稠密向量检索初筛结果输入给 Cross-Encoder 重排模型进行二次打分？它的时延与精度权衡是怎样的？";
                case 7 -> "请深入拆解 AI Agent 的核心决策循环（ReAct 范式：Thought -> Action -> Observation）。当 Agent 出现多步规划死循环或工具调用参数幻觉时，如何设计反思回路自纠错？";
                case 8 -> "在 vLLM 推理加速引擎中，PagedAttention 技术是如何借鉴操作系统虚拟内存分页机制彻底消除显存内部与外部碎片浪费的？";
                case 9 -> "当给大模型喂入 128k 超长上下文时，注意力机制的显存复杂度是如何通过 FlashAttention 的分块计算（Tiling）与重计算策略降至线性复杂度的？";
                default -> "如何构建严密的大模型自动化评测 Benchmark 体系？在面对 Prompt 注入攻防与越狱对抗时，企业级应用网关应如何设计多层防御防线？";
            };
            case BIG_DATA -> switch (index) {
                case 1 -> "在 Apache Flink 状态一致性管理中，基于 Chandy-Lamport 算法的 Checkpoint Barrier 是如何在流数据中穿插流转并触发异步快照的？";
                case 2 -> "请详细拆解 Flink 与外部存储（如 Kafka、MySQL）对接时，两阶段提交协议（2PC）是如何协同保障端到端 Exactly-Once 精确一致性语义的？";
                case 3 -> "在 Spark 计算引擎中，窄依赖（Narrow Dependency）与宽依赖（Shuffle Dependency）是如何划分 Stage 的？Spark 内存管理机制中 Execution 内存与 Storage 内存是如何动态借用的？";
                case 4 -> "在处理千万级海量数据倾斜（Data Skew）时，由于热点 Key 导致单个 Task 耗时过长或 OOM，你常用的全链路调优方案（如随机加盐两阶段聚合、广播 Join）有哪些？";
                case 5 -> "对比传统 Hive 数仓，新一代数据湖仓一体存储格式（Apache Iceberg / Hudi）是如何基于元数据快照树实现 ACID 事务、行级更新与时间旅行（Time Travel）的？";
                case 6 -> "在分布式消息队列 Kafka 中，ISR（In-Sync Replicas）副本集合是如何动态维护的？Kafka 的零拷贝技术与 PageCache 是如何保证单机数十万 QPS 极速写入的？";
                case 7 -> "在企业级数仓体系中，从 ODS、DWD、DWS 到 ADS 的分层规范是怎样的？在维度建模中，缓慢变化维（SCD Type 1/2/3）在业务场景中是如何落地的？";
                case 8 -> "在实时分析型数据库 ClickHouse 中，MergeTree 存储引擎的稀疏索引与数据按列压缩是怎样设计的？为什么向量化执行引擎（SIMD）能大幅超越传统行存查询性能？";
                case 9 -> "在大型数据中台建设中，如何基于 AST 解析 SQL 自动化构建全链路字段级数据血缘关系？当下游业务指标异常时，血缘图谱如何辅助快速根因定位？";
                default -> "当 Flink 线上作业出现严重的反压（Backpressure）告警时，你的全链路排查排障步骤是什么？网络缓冲区（Network Buffer）与下游算子瓶颈如何针对性调优？";
            };
            case DATABASE_STORAGE -> switch (index) {
                case 1 -> "请深入剖析 MySQL InnoDB 引擎的 Compact / Dynamic 行记录格式。变长字段列表与 NULL 值列表在物理磁盘上是如何排列的？单行数据超过页大小时如何处理溢出页？";
                case 2 -> "请从底层读写模型深入对比 B+Tree 与 LSM-Tree（Log-Structured Merge-Tree）的性能优劣。为什么 LSM-Tree 更适合写入密集型业务场景，其写放大与读放大如何治理？";
                case 3 -> "在 MySQL 事务执行过程中，Redo Log 的 WAL（Write-Ahead Logging）机制与两阶段提交（prepare 与 commit 状态）是如何与 Binlog 协同保障数据不丢与主从一致性的？";
                case 4 -> "请深入拆解 MySQL InnoDB 在可重复读（RR）隔离级别下，MVCC 机制的 ReadView 构建时机。当前读（Current Read）与快照读（Snapshot Read）有何本质区别？";
                case 5 -> "如果一条包含多表关联且数据量过千万的复杂 SQL 执行缓慢，在 Explain 执行计划中，你重点关注哪些列（type, key_len, ref, rows, Extra）？如何消除 Using filesort 与 Using temporary？";
                case 6 -> "在海量数据水平分库分表实战中，如何根据业务主键与分片键（Sharding Key）设计路由算法？在面对跨分片聚合（GROUP BY）与全局分页查询时，架构上如何优雅解决？";
                case 7 -> "请深度对比分布式事务 2PC、TCC 与本地消息表事务最终一致性方案。在电商下单扣库存、交易支付等金融级场景中，你的技术选型依据是什么？";
                case 8 -> "MySQL 高可用主从架构中，异步复制与半同步复制（Semi-Sync Replication）在数据安全性上有何差异？如何彻底解决主从同步延迟导致读写分离读取脏数据的问题？";
                case 9 -> "在 MHA 或 Orchestrator 高可用集群故障转移时，如何防止网络分区引发的“双主脑裂”？虚拟 IP（VIP）漂移与元数据仲裁机制是如何协同规避故障的？";
                default -> "面对核心交易库冷数据迅速膨胀导致存储成本飙升的痛点，如何设计在线不停机、业务无感的冷热数据归档方案？历史海量归档数据如何支撑低频快速检索？";
            };
            case CLOUD_NATIVE_SRE -> switch (index) {
                case 1 -> "请从 Linux 内核底层剖析容器的本质。Namespace（UTS, IPC, PID, Mount, Network, User）与 Cgroups 是如何协同实现进程间视角隔离与 CPU/内存资源硬性配额限制的？";
                case 2 -> "在 Kubernetes 容器网络模型中，Flannel（VXLAN / Host-GW）与 Calico（BGP / IPIP）在数据包跨节点封装与路由转发上有何本质性能差异？";
                case 3 -> "请详细拆解从客户端执行 kubectl apply 到 Pod 最终在 Worker 节点上被拉起，APIServer、Etcd、Controller Manager、Scheduler 与 Kubelet 之间的全链路通信与状态同步机制。";
                case 4 -> "在 Kubernetes 调度器中，PreFilter、Filter、Score 等调度插件扩展点是如何评估 Pod 最佳放置节点的？自定义 Operator 控制器的 Informer 缓存与工作队列是如何保障最终一致性的？";
                case 5 -> "在 Istio 服务网格中，Envoy Sidecar 是如何通过 iptables 规则透明拦截容器入站与出站网络流量的？控制面 Istiod 与数据面 Envoy 的动态配置下发（xDS 协议）机制是怎样的？";
                case 6 -> "在构建企业级可观测性平台时，OpenTelemetry 是如何标准化聚合 Metrics、Traces 与 Logs 的？当面对每秒数百万次链路追踪时，如何设计自适应尾采样策略降低存储开销？";
                case 7 -> "在生产环境中，Horizontal Pod Autoscaler (HPA) 基于 CPU 使用率扩缩容可能存在滞后抖动。如何结合自定义业务指标（如 QPS / 消息队列堆积深度）实现更灵敏的预见性弹性伸缩？";
                case 8 -> "在设计跨可用区或异地多活业务系统时，如果发生跨机房专线光纤中断，DNS 流量调度与数据库多活同步机制如何做到分钟级流量无损切换？";
                case 9 -> "在生产环境开展混沌工程（Chaos Engineering）故障注入演练时，如何界定爆炸半径（Blast Radius）？若注入网络延迟故障引发连锁级联反应，如何设计秒级一键止血回滚机制？";
                default -> "作为稳定性负责人，如何科学制定核心业务的 SLA/SLO 指标与错误预算（Error Budget）？当线上发生 P0 级重大事故时，标准的一线排障止血 SOP 与复盘流程是什么？";
            };
            case QA_SECURITY -> switch (index) {
                case 1 -> "在主导千万级全链路压测时，如何设计流量标记（如 HTTP Header 注入压测标）？压测标在跨微服务 RPC 调用与异步消息队列传递过程中如何做到零丢失透传？";
                case 2 -> "在生产环境进行全链路压测时，压测流量落入影子数据库（Shadow DB）的动态数据源路由规则是如何实现的？如何绝对保证影子数据与真实生产数据严格隔离？";
                case 3 -> "在现代 CI/CD 质量门禁体系中，如何将单元测试覆盖率（JaCoCo）、静态代码异味扫描（SonarQube）与自动化接口回归测试联动？质量红线不达标时如何阻断发布？";
                case 4 -> "线上真实流量录制与回放技术（如 基于 JVM-Sandbox 或 Go-Replay）在大型微服务重构测试中，是如何解决外部写接口调用副作用（如支付、发短信）的 Mock 与校验的？";
                case 5 -> "请深入阐述针对 OWASP Top 10 中 SQL 注入、SSRF（服务端请求伪造）与命令执行漏洞的底层挖掘思路。在代码审计中，黑名单过滤与白名单预编译参数化有何防御效果差异？";
                case 6 -> "在开放 API 接口安全防护中，基于公私钥签名的防篡改机制（timestamp + nonce + sign）是如何有效防御重放攻击与中间人劫持的？";
                case 7 -> "在核心秒杀或优惠券领取接口，面对黑灰产薅羊毛与机器爬虫刷单，如何基于滑动时间窗口、令牌桶算法与设备指纹实现精准的风控限流与拦截？";
                case 8 -> "面对数据安全法与合规审计，核心业务中用户的身份证、手机号、银行卡等敏感字段在落盘加密（如国密 SM4）与日志打印动态脱敏上，系统架构是如何分层落地的？";
                case 9 -> "混沌测试与传统自动化测试有何本质区别？在面对依赖服务不可用、网络丢包抖动、磁盘读写夯死等极限场景时，如何通过混沌演练验证系统的自愈与容错弹性？";
                default -> "当发生重大线上生产 Bug 造成资损告警时，你如何带领测试开发团队进行事故根因定位（5 Whys 追问法），并在全链路流程上建立防再发生的长效防御机制？";
            };
            default -> switch (index) {
                case 1 -> "请深入阐述 Java 中 volatile 关键字在 JMM 内存模型中的实现原理？它是如何通过内存屏障禁止指令重排并保障可见性的？";
                case 2 -> "请剖析 AQS（AbstractQueuedSynchronizer）的核心工作机制。以 ReentrantLock 为例，底层是如何基于 CAS 与双向同步队列实现公平锁与非公平锁的？";
                case 3 -> "在生产高并发场景下，ThreadPoolExecutor 的核心参数（corePoolSize, maximumPoolSize, workQueue, Handler）是如何协同运转的？遇到流量突增时哪种阻塞队列选型最合理？";
                case 4 -> "请详细拆解 JVM 类加载的双亲委派机制。在何种工业级场景下需要破坏双亲委派机制（例如 Tomcat / JDBC / 热部署）？如何实现自定义类加载器？";
                case 5 -> "请深度对比 JVM G1 垃圾收集器与 ZGC 的核心区别。在你的生产排障经历中，什么场景下会触发 Full GC，线上排查定位工具链有哪些？";
                case 6 -> "请深入剖析 MySQL InnoDB 引擎中，聚簇索引与二级索引的 B+Tree 结构差异。为什么复合索引必须遵循最左前缀匹配原则？索引下推（ICP）机制是如何优化查询的？";
                case 7 -> "MySQL InnoDB 是如何基于 UndoLog 和 ReadView 实现多版本并发控制（MVCC）的？在可重复读（RR）隔离级别下，间隙锁（Gap Lock）是如何协同防止幻读的？";
                case 8 -> "请深入剖析 Redis 中跳表（SkipList）与压缩列表（ziplist/quicklist）的底层数据结构。为什么 ZSet 在元素较多时选择跳表而不是红黑树或平衡二叉树？";
                case 9 -> "在千万级高并发系统中，如何彻底解决 Redis 缓存穿透、击穿与雪崩？高并发更新时，Cache-Aside 模式下如何保障 Redis 缓存与数据库的双写最终一致性？";
                default -> "请深度阐述 Netty 高性能网络编程的 Reactor 线程模型与零拷贝机制。在微服务架构中，Spring 是如何基于三级缓存机制解决单例 Bean 的属性循环依赖的？";
            };
        };
    }

    private String resolveFundamentalFallbackRef(JobTrack track, int index) {
        return "【标杆示范满分答题思路】\n"
                + "1. 核心定义与设计意图：准确给出该机制的核心概念与为什么要在系统/内核中如此设计；\n"
                + "2. 底层工作机理与时空权衡：深入拆解其内存布局、关键数据结构或源码调用链（如锁竞争、缓存行、刷盘时机）；\n"
                + "3. 生产落地与高频排障实战：结合线上千万级并发场景，说明常见故障陷阱及成熟的调优/避坑方案。";
    }

    private String resolveProjectDrillDimension(JobTrack track, int index) {
        return switch (index) {
            case 1 -> "核心项目全链路架构设计与技术选型权衡";
            case 2 -> "业务大促高并发抗峰与核心链路容量评估";
            case 3 -> "分布式数据一致性保证与复杂事务兜底方案";
            case 4 -> "复杂业务演进中的难点攻坚与关键决策反思";
            case 5 -> "生产环境慢SQL与海量存储分库分表调优";
            case 6 -> "线上重大故障排查实战(CPU 100%/OOM内存泄露)";
            case 7 -> "高可用容灾、全链路熔断限流与服务雪崩防御";
            case 8 -> "系统性能极致优化(RT降低/吞吐量数倍提升实战)";
            default -> "压轴终局复杂系统架构设计与演进思考";
        };
    }

    private String generateDefaultProjectRef(InterviewSession session, String dimension, String question) {
        return "【标杆示范满分答案 (大厂架构师深度复盘)】\n"
                + "1. 架构选型与核心考量：针对" + dimension + "，首先明确业务场景与吞吐量量级，分析单点瓶颈与CAP权衡，选定最匹配的技术方案。\n"
                + "2. 底层机制与数据流转：深入到组件底层机制（如索引树分裂、内存CacheLine对齐、批量刷盘或零拷贝传输），确保链路在高并发下低开销低抖动。\n"
                + "3. 极端生产场景与止血SOP：制定完备的降级熔断防线，针对网络抖动、慢查询及CPU飙高，通过指标打标、动态限流与灰度分流实现毫秒级止血。";
    }

    private String resolveProjectDrillFallback(InterviewSession session, String dimension, JobTrack track, int index) {
        boolean hasResume = StringUtils.hasText(session.getResumeSummary());
        return switch (index) {
            case 1 -> hasResume
                    ? "请结合你简历中最具代表性的核心项目，深入阐述该系统的全链路架构设计。在核心链路的技术选型中，你权衡了哪些备选方案，为什么最终选定当前架构？"
                    : "请结合你主导过的核心业务系统，详细剖析其全链路架构设计与关键模块划分。面对高并发高可用诉求，你们在技术选型上有何得失权衡？";
            case 2 -> hasResume
                    ? "在你的简历项目中，面对大促活动或极端高并发峰值流量冲击时，你们是如何做系统容量评估与压测摸高的？核心链路采取了哪些限流、降级与熔断保障？"
                    : "在面对数万至数十万 QPS 的大促高峰流量时，核心微服务链路的容量评估是如何计算的？当并发流量超出承载极限时，你们采取了哪些多级限流与优雅降级手段？";
            case 3 -> "在跨微服务或者跨数据源的复杂分布式业务链路中，你们是如何保障数据最终一致性的？若外部异步消息丢失或下游调用超时，系统具备怎样的自动对账与幂等补偿兜底机制？";
            case 4 -> "在项目的持续架构演进与复杂业务迭代过程中，你遇到过的最大技术难点是什么？当时的技术瓶颈在哪里，你最终是如何攻坚并拿到量化业务结果的？";
            case 5 -> "若线上核心业务表数据量突破千万且单条 SQL 查询耗时出现毛刺，你的全链路诊断调优步骤是什么？如何设计并实施不停机平滑分库分表迁移与数据校验？";
            case 6 -> "如果生产环境突然触发监控告警：CPU 飙升至 100% 或微服务实例突发内存泄露频繁 Full GC，请详细阐述你在生产环境上的完整排查、定位、止血与根治步骤。";
            case 7 -> "面对上游依赖服务大面积超时或网络抖动引发的雪崩隐患，你们是如何设计系统高可用与容灾防线的？Sentinel/Hystrix 熔断降级阈值是如何科学配置的？";
            case 8 -> "请分享一次你在实际项目中主导的系统性能极致优化实操：优化前的系统吞吐量与响应时间（RT）指标是多少，通过哪些具体的架构与代码级手段实现了数倍的性能飞跃？";
            default -> "面对业务未来 3~5 年可能出现的技术瓶颈与业务形态变更，如果由你主导重构，你会从哪些维度重新规划该系统的底层架构演进路线？";
        };
    }

    private String callAi(String prompt, String fallback) {
        try {
            CustomerAiConfig config = effectiveAiConfig();
            String reply = aiClient.askRaw(config, "你是一位顶尖大厂技术专家兼资深面试官。", prompt);
            if (StringUtils.hasText(reply)) {
                return reply.trim();
            }
        } catch (Exception ex) {
            log.warn("AI 接口调用异常: {}", ex.getMessage());
        }
        return fallback;
    }

    private CustomerAiConfig effectiveAiConfig() {
        CustomerAiConfig config = aiConfigMapper.selectOne(
                new LambdaQueryWrapper<CustomerAiConfig>()
                        .eq(CustomerAiConfig::getEnabled, 1)
                        .orderByDesc(CustomerAiConfig::getUpdateTime)
                        .last("LIMIT 1")
        );
        if (config == null) {
            config = aiConfigMapper.selectOne(
                    new LambdaQueryWrapper<CustomerAiConfig>()
                            .orderByDesc(CustomerAiConfig::getUpdateTime)
                            .last("LIMIT 1")
            );
        }
        if (config != null) {
            return config;
        }
        CustomerAiConfig value = new CustomerAiConfig();
        value.setId(CONFIG_ID);
        value.setProvider("pixel");
        value.setBaseUrl(aiProperties.getBaseUrl());
        value.setEndpointPath(aiProperties.getEndpointPath());
        value.setModel(aiProperties.getModel());
        value.setEnabled(1);
        value.setTimeoutMs(aiProperties.getTimeoutMs());
        value.setMaxRetries(aiProperties.getMaxRetries());
        return value;
    }

    private String extractJson(String text) {
        if (!StringUtils.hasText(text)) {
            return "{}";
        }
        String s = text.trim();
        if (s.startsWith("```")) {
            int firstLine = s.indexOf('\n');
            if (firstLine != -1) {
                s = s.substring(firstLine + 1);
            }
            int lastFence = s.lastIndexOf("```");
            if (lastFence != -1) {
                s = s.substring(0, lastFence);
            }
            s = s.trim();
        }
        int start = s.indexOf('{');
        int end = s.lastIndexOf('}');
        if (start >= 0 && end > start) {
            return s.substring(start, end + 1);
        }
        return s.trim();
    }
}

