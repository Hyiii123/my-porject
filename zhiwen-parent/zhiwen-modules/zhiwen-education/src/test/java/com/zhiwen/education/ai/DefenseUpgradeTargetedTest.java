package com.zhiwen.education.ai;

import com.zhiwen.education.ai.composite.node.IntentDispatcherNode;
import com.zhiwen.education.ai.composite.state.DebateBlackboardState;
import com.zhiwen.education.ai.tools.market.JobMarketQueryRequest;
import com.zhiwen.education.ai.tools.market.JobMarketRadarTool;
import com.zhiwen.education.ai.tools.market.JobMarketTrackInfo;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 定向答辩升级回归测试：验证 12 赛道招聘雷达与 30 句口语化意图语义分流。
 */
class DefenseUpgradeTargetedTest {

    @Test
    void testJobMarketRadar12Tracks() {
        JobMarketRadarTool tool = new JobMarketRadarTool();
        assertThat(tool.getAllTracks()).hasSizeGreaterThanOrEqualTo(12);

        JobMarketTrackInfo sec = tool.apply(new JobMarketQueryRequest("网络安全与渗透测试"));
        assertThat(sec.getTrackCode()).isEqualTo("TRACK_SECURITY");

        JobMarketTrackInfo emb = tool.apply(new JobMarketQueryRequest("C++嵌入式驱动开发"));
        assertThat(emb.getTrackCode()).isEqualTo("TRACK_EMBEDDED");

        JobMarketTrackInfo algo = tool.apply(new JobMarketQueryRequest("推荐系统算法工程师"));
        assertThat(algo.getTrackCode()).isEqualTo("TRACK_ALGORITHM");

        JobMarketTrackInfo qa = tool.apply(new JobMarketQueryRequest("测试开发工程师"));
        assertThat(qa.getTrackCode()).isEqualTo("TRACK_QA");

        JobMarketTrackInfo py = tool.apply(new JobMarketQueryRequest("Python数据分析师"));
        assertThat(py.getTrackCode()).isEqualTo("TRACK_PYTHON_DATA");
    }

    @Test
    void testIntentDispatcher30ColloquialQueries() {
        IntentDispatcherNode node = new IntentDispatcherNode();

        List<String> interviewQueries = List.of(
            "开始模拟面试", "我想做一次技术面", "帮我练练Java八股文", "进入全真面试考场",
            "准备一场HR面演练", "给我出几道后端面试题", "安排一场代码考核", "mock interview practice",
            "给我来点面试押题", "有没有大厂一面真题"
        );
        List<String> actionQueries = List.of(
            "查看我的订单", "我想申请退款", "这门课怎么退课", "帮我开发票",
            "打开购物车结算", "我要每日签到打卡", "看看积分天梯榜", "有什么优惠券可以领券",
            "查一下历史订单记录", "看看我买过的课"
        );
        List<String> debateQueries = List.of(
            "零基础转Java后端怎么学", "帮我规划大模型应用工程师成长路线", "我想系统学习大数据Flink和Spark",
            "前端Vue3进阶路线怎么安排", "Go云原生架构师要学哪些课", "网络安全零基础入门路径",
            "C++嵌入式物联网如何从入门到项目实战", "推荐系统算法工程师学习规划",
            "Python数据分析三个月学习方案", "测试开发工程师进阶课程推荐"
        );

        int hits = 0;
        for (String q : interviewQueries) {
            DebateBlackboardState st = DebateBlackboardState.builder().intendedRole("Java全栈架构师").build();
            if (IntentDispatcherNode.ROUTE_MOCK_INTERVIEW.equals(node.dispatch(q, st))) hits++;
        }
        for (String q : actionQueries) {
            DebateBlackboardState st = DebateBlackboardState.builder().intendedRole("Java全栈架构师").build();
            if (IntentDispatcherNode.ROUTE_ACTION_CARD.equals(node.dispatch(q, st))) hits++;
        }
        for (String q : debateQueries) {
            DebateBlackboardState st = DebateBlackboardState.builder().intendedRole("Java全栈架构师").build();
            if (IntentDispatcherNode.ROUTE_MULTI_AGENT_DEBATE.equals(node.dispatch(q, st))) hits++;
        }

        assertThat(hits).isEqualTo(30);
    }
}
