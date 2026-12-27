package com.zhiwen.customer.service.support.action.handler;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhiwen.customer.service.support.action.AbstractActionCardHandler;
import com.zhiwen.customer.service.support.semantic.SemanticIntentRouter.UserIntent;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * 全端页面穿梭与智能路由导航动作处理器（覆盖门户全部 20+ 用户页面）
 */
@Component
public class PageNavigatorActionHandler extends AbstractActionCardHandler {

    private record RouteRule(String route, String title, String[] keywords) {
    }

    private static final List<RouteRule> ROUTE_RULES = List.of(
            new RouteRule("/personal/main/mySet", "个人设置与账号安全", new String[]{"设置", "密码", "头像", "昵称", "注销", "个人资料", "账号安全"}),
            new RouteRule("/main/index", "平台首页", new String[]{"首页", "主页"}),
            new RouteRule("/classList/index", "全部课程中心", new String[]{"课程中心", "全部课程", "课程列表"}),
            new RouteRule("/search/index", "课程搜索", new String[]{"搜索", "找课"}),
            new RouteRule("/ask/index", "问答社区", new String[]{"问答", "社区", "提问"}),
            new RouteRule("/questionBank/index", "面试题库", new String[]{"题库", "八股"}),
            new RouteRule("/interviewExp/index", "2026 面试经验", new String[]{"面经", "面试经验"}),
            new RouteRule("/oj/index", "编程训练场 (OJ)", new String[]{"oj", "编程训练", "代码演练"}),
            new RouteRule("/interview/index", "AI 模拟面试大厅", new String[]{"面试大厅"}),
            new RouteRule("/personal/main/myResume", "我的简历中心", new String[]{"简历中心"}),
            new RouteRule("/personal/main/myClass", "我的课表", new String[]{"课表", "我的课程"}),
            new RouteRule("/personal/main/myOrder", "我的订单", new String[]{"订单页"}),
            new RouteRule("/personal/main/myCoupon", "我的优惠券", new String[]{"卡券包"}),
            new RouteRule("/main/coupon", "领券中心", new String[]{"领券中心"}),
            new RouteRule("/pay/carts", "我的购物车", new String[]{"购物车页"}),
            new RouteRule("/personal/main/myMessage", "我的消息通知", new String[]{"消息中心", "通知中心"}),
            new RouteRule("/personal/main/myCollect", "我的收藏", new String[]{"收藏"}),
            new RouteRule("/personal/main/myMastery", "艾宾浩斯复习曲线", new String[]{"复习曲线"}),
            new RouteRule("/personal/main/mistakeBook", "错题本与闪卡", new String[]{"错题本", "闪卡"}),
            new RouteRule("/personal/main/careerHub", "求职投递看板", new String[]{"求职看板", "投递看板"}),
            new RouteRule("/personal/main/studyPlan", "学习计划与证书", new String[]{"计划与证书", "证书页"}),
            new RouteRule("/personal/main/studyGroups", "学习小组", new String[]{"学习小组"}),
            new RouteRule("/personal/main/membership", "会员与配额中心", new String[]{"会员页", "配额中心"}),
            new RouteRule("/points/index", "积分学霸天梯榜", new String[]{"积分中心", "天梯榜"}),
            new RouteRule("/notes/index", "我的笔记本", new String[]{"笔记本"})
    );

    public PageNavigatorActionHandler(ObjectMapper objectMapper) {
        super(objectMapper);
    }

    @Override
    public UserIntent semanticIntent() {
        return UserIntent.PAGE_NAVIGATOR;
    }

    @Override
    public boolean supports(String content, String lower) {
        boolean hasNavVerb = containsAny(lower, "去", "前往", "跳转", "打开", "进入", "导航", "带我去", "回", "修改", "改");
        if (hasNavVerb) {
            for (RouteRule rule : ROUTE_RULES) {
                if (containsAny(lower, rule.keywords())) {
                    return true;
                }
            }
            if (lower.contains("个人中心")) {
                return true;
            }
        }
        return containsAny(lower, "去首页", "回首页", "打开页面", "个人设置页面", "修改密码", "修改昵称", "修改头像", "注销账号");
    }

    @Override
    public String handle(String content, String lower, Long userId, String userName) {
        RouteRule matched = ROUTE_RULES.stream()
                .filter(r -> containsAny(lower, r.keywords()))
                .findFirst()
                .orElse(new RouteRule("/personal/main/overview", "个人中心", new String[0]));

        Map<String, Object> card = new LinkedHashMap<>();
        card.put("action", "page_navigator");
        card.put("targetRoute", matched.route());
        card.put("pageTitle", matched.title());

        String body = "🧭 **智能页面穿梭通道**\n\n"
                + "已为您定位目标页面【" + matched.title() + "】。\n\n"
                + "点击下方卡片即可立即直达：\n\n";
        return renderCard(body, card);
    }

    @Override
    public int getOrder() {
        return 140;
    }
}
