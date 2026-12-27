package com.zhiwen.education.ai.tools.market;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.*;
import java.util.function.Function;

/**
 * 产业前沿岗位招聘行情与技能需求雷达工具 (JobMarketRadarTool)。
 * 为推荐智能体和技术总监辩论节点提供实时大厂岗位需求、核心框架热度与薪资指数。
 */
@Component("jobMarketRadarTool")
public class JobMarketRadarTool implements Function<JobMarketQueryRequest, JobMarketTrackInfo> {

    private static final Logger log = LoggerFactory.getLogger(JobMarketRadarTool.class);

    private static final Map<String, JobMarketTrackInfo> TRACK_DATABASE = new LinkedHashMap<>();

    static {
        TRACK_DATABASE.put("LLM", new JobMarketTrackInfo(
                "TRACK_LLM", "大语言模型应用工程师", 98, "爆发增长 (环比+42%)", "28k - 55k",
                List.of("LangChain", "Spring AI", "Qdrant", "RAG架构", "Prompt Engineering", "Actor-Critic", "LoRA微调"),
                List.of("向量相似度混合检索召回", "多智能体状态图编排", "复杂业务反思闭环", "模型评测Eval体系"),
                "创造与架构级综合", "生产级知识库问答与自治Agent系统"
        ));
        TRACK_DATABASE.put("JAVA", new JobMarketTrackInfo(
                "TRACK_JAVA", "Java高性能后端架构师", 92, "稳步上升", "25k - 45k",
                List.of("Spring Boot 3", "Spring Cloud Alibaba", "RocketMQ 5", "Netty", "Redis分布式锁", "MySQL内核与分库分表"),
                List.of("千万级秒杀高并发削峰", "分布式事务Seata/TCC", "JVM性能故障诊断调优", "DDD领域驱动设计"),
                "分析与评价", "亿级流量订单中台与实时风控系统"
        ));
        TRACK_DATABASE.put("DEVOPS", new JobMarketTrackInfo(
                "TRACK_DEVOPS", "云原生 & DevOps平台架构师", 88, "持续走高", "22k - 40k",
                List.of("Kubernetes", "Docker", "Istio服务网格", "CI/CD流水线", "Prometheus", "Terraform"),
                List.of("K8s容器化生产编排", "微服务可观测性全链路监控", "容灾备份与多活架构", "GitOps自动化交付"),
                "应用与分析", "企业级混合多云容器持续交付平台"
        ));
        TRACK_DATABASE.put("FRONTEND", new JobMarketTrackInfo(
                "TRACK_FRONTEND", "前端全栈工程专家", 85, "平稳健康", "20k - 38k",
                List.of("Vue 3", "TypeScript", "Vite", "Pinia", "Node.js", "WebAssembly", "Tailwind CSS"),
                List.of("前端工程化架构与微前端", "SSR服务端渲染性能首屏优化", "跨端跨平台响应式UI套件", "富文本与低代码引擎"),
                "应用与分析", "现代化产业级大数据可视化交互大屏"
        ));
        TRACK_DATABASE.put("BIGDATA", new JobMarketTrackInfo(
                "TRACK_BIGDATA", "大数据与实时计算工程师", 87, "平稳增长", "24k - 42k",
                List.of("Flink", "Spark", "Kafka", "ClickHouse", "Doris", "Hudi/Iceberg数据湖"),
                List.of("实时数仓构建与流批一体", "百亿级日志实时聚合分析", "复杂事件处理CEP", "实时特征工程"),
                "分析与评价", "实时风控与用户全景画像计算中台"
        ));
        TRACK_DATABASE.put("GO", new JobMarketTrackInfo(
                "TRACK_GO", "Go云原生高并发架构师", 91, "持续走高 (环比+18%)", "26k - 48k",
                List.of("Golang", "gRPC", "Kubernetes", "Etcd", "Redis Cluster", "Prometheus"),
                List.of("高并发网关与协程池调度", "微服务网格与服务治理", "分布式存储与Raft共识", "云原生Operator开发"),
                "分析与评价", "高吞吐分布式即时通讯与云原生调度引擎"
        ));
        TRACK_DATABASE.put("SECURITY", new JobMarketTrackInfo(
                "TRACK_SECURITY", "网络安全与渗透防御工程师", 89, "刚需攀升 (环比+21%)", "22k - 42k",
                List.of("OWASP Top10", "Web渗透测试", "零信任架构", "WAF/IDS", "内网安全", "密码学与TLS"),
                List.of("漏洞挖掘与红蓝对抗演练", "云安全基线与容器逃逸防护", "代码审计与DevSecOps", "应急响应与溯源分析"),
                "分析与评价", "企业级攻防演练与自动化安全审计平台"
        ));
        TRACK_DATABASE.put("EMBEDDED", new JobMarketTrackInfo(
                "TRACK_EMBEDDED", "嵌入式与物联网(C/C++)工程师", 90, "硬科技高增 (环比+24%)", "22k - 44k",
                List.of("C/C++", "Linux驱动", "FreeRTOS", "STM32/ARM", "CAN/MQTT", "边缘AI推理"),
                List.of("嵌入式Linux内核裁剪与驱动开发", "低功耗物联网协议栈调优", "实时系统中断与内存管理", "车规级/工业级端侧推理部署"),
                "应用与分析", "智能网联边缘网关与工业实时控制系统"
        ));
        TRACK_DATABASE.put("PYTHON_DATA", new JobMarketTrackInfo(
                "TRACK_PYTHON_DATA", "Python数据分析与算法开发", 86, "稳健需求", "18k - 35k",
                List.of("Python", "Pandas/NumPy", "SQL优化", "Scikit-learn", "FastAPI", "数据可视化"),
                List.of("自动化数据清洗与指标体系搭建", "AB实验统计检验与因果推断", "特征工程与预测模型构建", "业务增长漏斗归因分析"),
                "应用与分析", "电商/在线教育用户增长归因与预测看板"
        ));
        TRACK_DATABASE.put("QA", new JobMarketTrackInfo(
                "TRACK_QA", "测试开发与质量效能架构师", 84, "平稳升级", "18k - 34k",
                List.of("Pytest", "Playwright/Selenium", "JMeter/Locust", "CI/CD质量门禁", "契约测试", "混沌工程"),
                List.of("微服务全链路自动化测试平台", "高并发压测与性能瓶颈定位", "精准测试与代码覆盖率门禁", "AI辅助测试用例生成"),
                "应用与分析", "高并发微服务持续测试与混沌故障注入平台"
        ));
        TRACK_DATABASE.put("MOBILE", new JobMarketTrackInfo(
                "TRACK_MOBILE", "移动端与鸿蒙跨平台工程师", 88, "鸿蒙生态拉动 (+29%)", "22k - 40k",
                List.of("HarmonyOS ArkTS", "Flutter", "Android Jetpack", "Kotlin", "跨端性能调优", "端侧存储"),
                List.of("鸿蒙原生应用与元服务架构", "跨端渲染帧率与内存泄漏治理", "弱网同步与离线缓存体系", "音视频低延迟播放引擎"),
                "应用与分析", "全场景多端协同在线学习与离线播控应用"
        ));
        TRACK_DATABASE.put("ALGORITHM", new JobMarketTrackInfo(
                "TRACK_ALGORITHM", "推荐系统与机器学习算法工程师", 94, "高薪紧缺 (环比+19%)", "30k - 60k",
                List.of("PyTorch", "多路召回", "序列推荐", "多目标重排", "向量检索HNSW", "知识图谱"),
                List.of("亿级候选多路召回与精排建模", "相关性/多样性/新颖性帕累托权衡", "冷启动图谱知识增强推理", "在线AB测试与模型量化加速"),
                "创造与架构级综合", "知识图谱增强个性化推荐与多目标重排引擎"
        ));
    }

    @Override
    public JobMarketTrackInfo apply(JobMarketQueryRequest request) {
        String kw = request != null && StringUtils.hasText(request.getRoleOrKeyword()) ? request.getRoleOrKeyword().trim().toUpperCase() : "";
        log.info("[JobMarketRadarTool] 收到智能体产业行情查询: {}", kw);

        // 1. 精准赛道键与细分领域优先匹配
        if (kw.contains("推荐") || kw.contains("机器学习") || kw.contains("深度学习") || kw.contains("CV") || kw.contains("视觉") || kw.contains("算法")) {
            return kw.contains("大模型") || kw.contains("LLM") || kw.contains("AGENT") ? TRACK_DATABASE.get("LLM") : TRACK_DATABASE.get("ALGORITHM");
        }
        if (kw.contains("安全") || kw.contains("渗透") || kw.contains("网安") || kw.contains("SEC") || kw.contains("密码")) {
            return TRACK_DATABASE.get("SECURITY");
        }
        if (kw.contains("嵌入") || kw.contains("物联网") || kw.contains("IOT") || kw.contains("C++") || kw.contains("单片机") || kw.contains("RTOS") || kw.contains("驱动")) {
            return TRACK_DATABASE.get("EMBEDDED");
        }
        if (kw.contains("测试") || kw.contains("测开") || kw.contains("QA") || kw.contains("质量")) {
            return TRACK_DATABASE.get("QA");
        }
        if (kw.contains("鸿蒙") || kw.contains("移动") || kw.contains("ANDROID") || kw.contains("IOS") || kw.contains("FLUTTER") || kw.contains("小程序")) {
            return TRACK_DATABASE.get("MOBILE");
        }
        if (kw.contains("PYTHON") || kw.contains("数据分析") || kw.contains("数分") || kw.contains("量化")) {
            return TRACK_DATABASE.get("PYTHON_DATA");
        }
        if (kw.contains("GOLANG") || kw.contains("GO云") || kw.equals("GO") || kw.startsWith("GO ") || kw.contains("GO高并发")) {
            return TRACK_DATABASE.get("GO");
        }
        if (kw.contains("LLM") || kw.contains("大模型") || kw.contains("AI") || kw.contains("AGENT") || kw.contains("RAG")) {
            return TRACK_DATABASE.get("LLM");
        }
        if (kw.contains("大数据") || kw.contains("FLINK") || kw.contains("SPARK") || kw.contains("数仓") || kw.contains("KAFKA")) {
            return TRACK_DATABASE.get("BIGDATA");
        }
        if (kw.contains("运维") || kw.contains("DEVOPS") || kw.contains("容器") || kw.contains("CLOUD") || kw.contains("K8S")) {
            return TRACK_DATABASE.get("DEVOPS");
        }
        if (kw.contains("前端") || kw.contains("页面") || kw.contains("VUE") || kw.contains("REACT") || kw.contains("WEB") || kw.contains("UI")) {
            return TRACK_DATABASE.get("FRONTEND");
        }
        if (kw.contains("JAVA") || kw.contains("架构") || kw.contains("后端") || kw.contains("SPRING") || kw.contains("分布式")) {
            return TRACK_DATABASE.get("JAVA");
        }

        for (Map.Entry<String, JobMarketTrackInfo> entry : TRACK_DATABASE.entrySet()) {
            if (kw.contains(entry.getKey()) || entry.getValue().getTrackName().toUpperCase().contains(kw)) {
                return entry.getValue();
            }
        }

        // 默认返回综合热门岗位
        return TRACK_DATABASE.get("JAVA");
    }

    public List<JobMarketTrackInfo> getAllTracks() {
        return new ArrayList<>(TRACK_DATABASE.values());
    }
}
