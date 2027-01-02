package com.zhiwen.education.ai.composite.node;

import com.zhiwen.education.ai.composite.state.DebateBlackboardState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Map;
import java.util.HashMap;

import static java.util.Map.entry;

/**
 * 复合架构模式 2：动态路由分发节点 (IntentDispatcherNode)。
 * 负责分析用户输入意向与上下文特征，完成首道意图精准分流，并支持自然语言岗位意向实体提取。
 */
@Component
public class IntentDispatcherNode {

    private static final Logger log = LoggerFactory.getLogger(IntentDispatcherNode.class);

    public static final String ROUTE_ACTION_CARD = "ROUTE_ACTION_CARD";
    public static final String ROUTE_MOCK_INTERVIEW = "ROUTE_MOCK_INTERVIEW";
    public static final String ROUTE_MULTI_AGENT_DEBATE = "ROUTE_MULTI_AGENT_DEBATE";

    private static final List<String> INTERVIEW_KEYWORDS = List.of(
        "模拟面试", "面试考场", "全真面试", "技术面", "hr面", "八股文", "面试题", "代码考核", "mock interview",
        "面试押题", "一面真题", "二面真题", "三面真题", "面试复盘", "简历深挖", "手撕算法"
    );

    private static final List<String> ACTION_KEYWORDS = List.of(
        "退款", "退课", "退费", "开票", "发票", "我的订单", "历史订单", "订单记录", "购物车",
        "打卡", "签到", "积分天梯", "优惠券", "领券", "查学分", "排行榜", "买过的课"
    );

    /**
     * 轻量字符二元组语义原型库：用于规则未命中时的口语化意图语义消歧 (零外部依赖, <0.2ms)
     */
    private static final List<String> INTERVIEW_PROTOTYPES = List.of(
        "大厂模拟面试押题真题演练考前突击",
        "一面二面技术问答简历深挖手撕代码考核",
        "帮我出几道后端八股文面试练习题"
    );

    private static final List<String> ACTION_PROTOTYPES = List.of(
        "查询历史订单记录退课退费进度开具电子发票",
        "打开我的购物车领取满减优惠券每日签到打卡",
        "查看我的学分积分排行榜和已购课程明细"
    );

    private static final List<String> DEBATE_PROTOTYPES = List.of(
        "零基础转行规划完整学习路线推荐入门到架构课程",
        "系统学习后端前端大模型算法嵌入式网络安全职业进阶方案",
        "定制分阶段选课路线补齐技术短板提升岗位胜任力"
    );

    // 有序规则列表（按关键词长度降序与业务优先级匹配，消除 Map.ofEntries 哈希随机漂移）
    private static final List<Map.Entry<String, String>> ROLE_INTENT_MAPPINGS = List.of(
        entry("推荐算法", "推荐系统与机器学习算法工程师"),
        entry("推荐系统", "推荐系统与机器学习算法工程师"),
        entry("机器学习", "推荐系统与机器学习算法工程师"),
        entry("网络安全", "网络安全与渗透防御工程师"),
        entry("测试开发", "测试开发与质量效能架构师"),
        entry("数据分析", "Python数据分析与算法开发"),
        entry("大模型", "大语言模型应用工程师"),
        entry("大数据", "大数据开发工程师"),
        entry("嵌入式", "嵌入式与物联网(C/C++)工程师"),
        entry("单片机", "嵌入式与物联网(C/C++)工程师"),
        entry("python", "Python数据分析与算法开发"),
        entry("golang", "Go云原生架构师"),
        entry("flink", "大数据开发工程师"),
        entry("spark", "大数据开发工程师"),
        entry("agent", "大语言模型应用工程师"),
        entry("react", "前端技术专家"),
        entry("flutter", "移动端跨平台工程师"),
        entry("llm", "大语言模型应用工程师"),
        entry("k8s", "Go云原生架构师"),
        entry("c++", "嵌入式与物联网(C/C++)工程师"),
        entry("vue", "前端技术专家"),
        entry("鸿蒙", "移动端跨平台工程师"),
        entry("测开", "测试开发与质量效能架构师"),
        entry("渗透", "网络安全与渗透防御工程师"),
        entry("前端", "前端技术专家"),
        entry("go", "Go云原生架构师"),
        entry("ai", "大语言模型应用工程师")
    );

    /**
     * 判定当前请求流向并提取意向实体
     */
    public String dispatch(String content, DebateBlackboardState state) {
        if (!StringUtils.hasText(content)) {
            return ROUTE_MULTI_AGENT_DEBATE;
        }
        String lower = content.toLowerCase().trim();

        // 1. 模拟面试意图精确规则快筛
        for (String kw : INTERVIEW_KEYWORDS) {
            if (lower.contains(kw)) {
                log.info("[IntentDispatcherNode] 命中模拟面试意图: kw={}, 路由至全真考场智能体", kw);
                return ROUTE_MOCK_INTERVIEW;
            }
        }

        // 2. 事务性卡片意图精确规则快筛 (订单、退款、加购、打卡、优惠券等)
        for (String kw : ACTION_KEYWORDS) {
            if (lower.contains(kw)) {
                log.info("[IntentDispatcherNode] 命中标准事务卡片意图: kw={}, 路由至客服动作工厂", kw);
                return ROUTE_ACTION_CARD;
            }
        }

        // 2.5 轻量字符二元组余弦语义原型兜底（提升口语化表达识别覆盖率，同时严控假阳性）
        String semanticRoute = classifyBySemanticPrototype(lower);
        if (semanticRoute != null) {
            log.info("[IntentDispatcherNode] 命中语义原型路由: query={}, route={}", lower, semanticRoute);
            return semanticRoute;
        }

        // 3. 岗位意向实体动态提取（按最长关键词优先级确定性匹配，并对短 ASCII 词使用词边界避免 go/ai 误触发）
        if (state.getIntendedRole() == null || "全栈开发工程师".equals(state.getIntendedRole()) || "Java全栈架构师".equals(state.getIntendedRole())) {
            for (Map.Entry<String, String> entry : ROLE_INTENT_MAPPINGS) {
                String kw = entry.getKey();
                boolean asciiShort = kw.chars().allMatch(c -> c < 128) && kw.length() <= 4;
                boolean matched = asciiShort
                        ? java.util.regex.Pattern.compile("(?<![a-z0-9_+#])" + java.util.regex.Pattern.quote(kw) + "(?![a-z0-9_+#])").matcher(lower).find()
                        : lower.contains(kw);
                if (matched) {
                    state.setIntendedRole(entry.getValue());
                    log.info("[IntentDispatcherNode] 从输入意图自动提取目标岗位: kw={}, 岗位锁定={}", kw, entry.getValue());
                    break;
                }
            }
        }

        // 3.5 难度意向实体动态提取
        if (state.getCustomOverrides() != null && !state.getCustomOverrides().containsKey("preferredDifficulty")) {
            Map<String, Object> overrides = state.getCustomOverrides();
            try {
                if (lower.contains("零基础") || lower.contains("小白") || lower.contains("初学") || lower.contains("入门")) {
                    overrides.put("preferredDifficulty", 1);
                    overrides.put("difficulty", 1);
                    log.info("[IntentDispatcherNode] 从输入意图识别初级难度偏好 (Level 1)");
                } else if (lower.contains("高并发") || lower.contains("架构师") || lower.contains("专家") || lower.contains("底层源码")) {
                    overrides.put("preferredDifficulty", 3);
                    overrides.put("difficulty", 3);
                    log.info("[IntentDispatcherNode] 从输入意图识别高阶架构难度偏好 (Level 3)");
                }
            } catch (UnsupportedOperationException e) {
                Map<String, Object> mutable = new HashMap<>(overrides);
                state.setCustomOverrides(mutable);
                if (lower.contains("零基础") || lower.contains("小白") || lower.contains("初学") || lower.contains("入门")) {
                    mutable.put("preferredDifficulty", 1);
                    mutable.put("difficulty", 1);
                } else if (lower.contains("高并发") || lower.contains("架构师") || lower.contains("专家") || lower.contains("底层源码")) {
                    mutable.put("preferredDifficulty", 3);
                    mutable.put("difficulty", 3);
                }
            }
        }

        // 4. 成长路线与导学规划意图 (激活圆桌博弈子图)
        log.info("[IntentDispatcherNode] 命中导学规划意图，激活多智能体圆桌博弈子图: {}", state.getIntendedRole());
        return ROUTE_MULTI_AGENT_DEBATE;
    }

    private String classifyBySemanticPrototype(String text) {
        Map<String, Double> qVec = toCharBigramVector(text);
        if (qVec.isEmpty()) {
            return null;
        }
        double interviewSim = maxProtoSimilarity(qVec, INTERVIEW_PROTOTYPES);
        double actionSim = maxProtoSimilarity(qVec, ACTION_PROTOTYPES);
        double debateSim = maxProtoSimilarity(qVec, DEBATE_PROTOTYPES);

        // 仅在高置信度且明显高于导学规划原型时分流快捷通道，杜绝将导学主诉求误分流
        if (interviewSim >= 0.22 && interviewSim > actionSim + 0.04 && interviewSim > debateSim + 0.05) {
            return ROUTE_MOCK_INTERVIEW;
        }
        if (actionSim >= 0.22 && actionSim > interviewSim + 0.04 && actionSim > debateSim + 0.05) {
            return ROUTE_ACTION_CARD;
        }
        return null;
    }

    private double maxProtoSimilarity(Map<String, Double> qVec, List<String> protos) {
        double best = 0.0;
        for (String p : protos) {
            best = Math.max(best, cosineSim(qVec, toCharBigramVector(p)));
        }
        return best;
    }

    private Map<String, Double> toCharBigramVector(String s) {
        String clean = s.replaceAll("[\\s\\p{Punct}，。！？、；：“”‘’（）()]+", "").toLowerCase();
        Map<String, Double> vec = new HashMap<>();
        for (int i = 0; i < clean.length(); i++) {
            String uni = clean.substring(i, i + 1);
            vec.merge(uni, 0.5, Double::sum);
            if (i + 1 < clean.length()) {
                String bi = clean.substring(i, i + 2);
                vec.merge(bi, 1.5, Double::sum);
            }
        }
        return vec;
    }

    private double cosineSim(Map<String, Double> a, Map<String, Double> b) {
        double dot = 0.0, normA = 0.0, normB = 0.0;
        for (Map.Entry<String, Double> e : a.entrySet()) {
            double va = e.getValue();
            normA += va * va;
            Double vb = b.get(e.getKey());
            if (vb != null) {
                dot += va * vb;
            }
        }
        for (double vb : b.values()) {
            normB += vb * vb;
        }
        if (normA <= 0.0 || normB <= 0.0) {
            return 0.0;
        }
        return dot / (Math.sqrt(normA) * Math.sqrt(normB));
    }
}

