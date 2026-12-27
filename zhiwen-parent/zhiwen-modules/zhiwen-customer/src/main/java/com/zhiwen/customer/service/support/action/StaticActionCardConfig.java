package com.zhiwen.customer.service.support.action;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhiwen.customer.service.support.semantic.SemanticIntentRouter.UserIntent;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 声明式全端用户动作卡片注册表：覆盖用户端全部核心操作（签到直执、领券/兑券、订单管理、购物车、
 * 电子发票与会员配额、站内通知已读、错题本与复习曲线、学习周报与证书小组、刷题/面经/OJ/求职看板等）。
 */
@Configuration
public class StaticActionCardConfig {

    private static final Pattern COUPON_CODE_PATTERN = Pattern.compile("(?i)(?:兑换码|兑券|兑换)[：:\\s]*([A-Za-z0-9_-]{4,32})");

    private static final class DeclarativeActionCardHandler extends AbstractActionCardHandler {
        private final int order;
        private final UserIntent intent;
        private final BiPredicate<String, String> matcher;
        private final BiFunction<String, Long, Map<String, Object>> payloadFactory;
        private final BiFunction<String, Long, String> markdownFactory;

        DeclarativeActionCardHandler(ObjectMapper objectMapper, int order, UserIntent intent,
                                     BiPredicate<String, String> matcher,
                                     BiFunction<String, Long, Map<String, Object>> payloadFactory,
                                     BiFunction<String, Long, String> markdownFactory) {
            super(objectMapper);
            this.order = order;
            this.intent = intent;
            this.matcher = matcher;
            this.payloadFactory = payloadFactory;
            this.markdownFactory = markdownFactory;
        }

        @Override
        public boolean supports(String content, String lowerContent) {
            return matcher.test(content, lowerContent);
        }

        @Override
        public String handle(String content, String lowerContent, Long userId, String userName) {
            return renderCard(markdownFactory.apply(content, userId), payloadFactory.apply(content, userId));
        }

        @Override
        public int getOrder() {
            return order;
        }

        @Override
        public UserIntent semanticIntent() {
            return intent;
        }
    }

    private static BiPredicate<String, String> anyOf(String... keywords) {
        return (content, lower) -> AbstractActionCardHandler.containsAny(lower, keywords);
    }

    private static boolean hasDirectExecuteVerb(String content) {
        String lower = content == null ? "" : content.toLowerCase();
        return AbstractActionCardHandler.containsAny(lower, "帮我", "给我", "直接", "一键", "立即", "马上", "自动", "替我");
    }

    private static String extractCouponCode(String content) {
        if (content == null) return "";
        Matcher m = COUPON_CODE_PATTERN.matcher(content);
        return m.find() ? m.group(1).trim() : "";
    }

    @Bean
    public List<CustomerActionHandler> staticActionCardHandlers(ObjectMapper objectMapper) {
        return List.of(
                // 1. 订单与交易管理（支持展开查看实时订单、去支付、取消待付款、申请退款/开票）
                new DeclarativeActionCardHandler(
                        objectMapper, 30, null,
                        anyOf("订单", "我的订单", "查订单", "买了什么", "买的课", "待付款", "退款", "退课", "取消订单"),
                        (content, uid) -> {
                            String lower = content.toLowerCase();
                            Map<String, Object> card = new LinkedHashMap<>();
                            card.put("action", "order_manage");
                            card.put("autoLoad", true);
                            if (lower.contains("待付款") || lower.contains("取消")) {
                                card.put("filter", "unpaid");
                            }
                            return card;
                        },
                        (content, uid) -> "📦 **个人订单与交易管理中枢**\n\n"
                                + "• **防越权安全保障**：已严格绑定当前登录用户（ID: " + uid + "），所有订单查询、取消待付款及退款申请均受行级隔离保护。\n"
                                + "• **支持对话内直办**：可直接在下方卡片查看最近订单明细、一键取消待付款订单或直达结算/退款。\n\n"
                ),

                // 2. 优惠券中心（高优先级：避免如“兑换码 VIP2026”被会员词 vip 抢占；支持对话内一键领券 + 兑换码直接兑券）
                new DeclarativeActionCardHandler(
                        objectMapper, 32, UserIntent.COUPON_CENTER,
                        anyOf("优惠券", "领券", "卡券", "减免", "打折券", "兑换码", "兑券"),
                        (content, uid) -> {
                            Map<String, Object> card = new LinkedHashMap<>();
                            card.put("action", "coupon_center");
                            String code = extractCouponCode(content);
                            if (!code.isEmpty()) {
                                card.put("exchangeCode", code);
                                card.put("autoExecute", true);
                            } else if (hasDirectExecuteVerb(content) && AbstractActionCardHandler.containsAny(content.toLowerCase(), "领", "抢")) {
                                card.put("autoClaim", true);
                            }
                            return card;
                        },
                        (content, uid) -> "🎟️ **优惠券与专属权益中心**\n\n"
                                + "• **权益归属**：已匹配当前账户（ID: " + uid + "）的可领平台好券，支持在对话中直接一键领取或输入兑换码兑券，结算时自动抵扣。\n\n"
                ),

                // 3. 会员权益、AI 配额与电子发票中心
                new DeclarativeActionCardHandler(
                        objectMapper, 35, null,
                        (content, lower) -> !AbstractActionCardHandler.containsAny(lower, "兑换码", "兑券", "优惠券")
                                && AbstractActionCardHandler.containsAny(lower, "会员", "vip", "订阅", "配额", "额度", "电子发票", "发票", "开票", "我的发票"),
                        (content, uid) -> {
                            String lower = content.toLowerCase();
                            Map<String, Object> card = new LinkedHashMap<>();
                            card.put("action", "membership_invoice");
                            card.put("mode", AbstractActionCardHandler.containsAny(lower, "发票", "开票") ? "invoice" : "membership");
                            card.put("autoLoad", true);
                            return card;
                        },
                        (content, uid) -> {
                            boolean isInvoice = AbstractActionCardHandler.containsAny(content.toLowerCase(), "发票", "开票");
                            return (isInvoice ? "🧾 **电子发票申请与开票记录中心**\n\n" : "💎 **会员权益订阅与 AI 每日配额中心**\n\n")
                                    + "• **账户归属**：已实时关联当前账户（ID: " + uid + "）的会员状态、今日 AI 可用配额与历史开票记录。\n\n";
                        }
                ),

                // 4. 购物车管理（支持对话内加载购物车商品、移出商品、一键结算）
                new DeclarativeActionCardHandler(
                        objectMapper, 50, UserIntent.CART_VIEW,
                        (content, lower) -> {
                            String withoutCart = lower.replace("购物车", "").replace("购物车里", "").replace("购物车内", "");
                            if (AbstractActionCardHandler.containsAny(withoutCart, "加", "进", "放", "买", "购")) {
                                return false;
                            }
                            return AbstractActionCardHandler.containsAny(lower, "购物车", "车里有", "查看购物车", "清空购物车");
                        },
                        (content, uid) -> {
                            Map<String, Object> card = new LinkedHashMap<>();
                            card.put("action", "cart_view");
                            card.put("autoLoad", true);
                            if (content.contains("清空")) {
                                card.put("clearHint", true);
                            }
                            return card;
                        },
                        (content, uid) -> "🛒 **我的购物车资产清单**\n\n"
                                + "• **数据隔离**：严格绑定当前登录用户（ID: " + uid + "），支持在卡片中实时展开明细、移出课程或一键去结算。\n\n"
                ),

                // 5. 每日签到打卡（说“帮我签到/给我打卡/一键签到”直接自动代执行签到！）
                new DeclarativeActionCardHandler(
                        objectMapper, 70, UserIntent.SIGN_IN,
                        anyOf("签到", "打卡", "今日打卡", "领积分", "每日签到"),
                        (content, uid) -> {
                            Map<String, Object> card = new LinkedHashMap<>();
                            card.put("action", "sign_in");
                            card.put("dailyPoints", 10);
                            card.put("autoExecute", hasDirectExecuteVerb(content)
                                    || AbstractActionCardHandler.containsAny(content.toLowerCase(), "今日打卡", "每日签到", "签到打卡"));
                            return card;
                        },
                        (content, uid) -> "✨ **每日学情打卡与积分中心**\n\n"
                                + (hasDirectExecuteVerb(content)
                                ? "收到！正在为您直接执行今日学情打卡签到（+10 学分），连续打卡更有惊喜加成：\n\n"
                                : "坚持每日签到打卡，每天可固定获得 **+10 学分** 奖励，积分可购课抵现或兑换专属大额优惠券：\n\n")
                ),

                // 6. 站内消息、通知中心与复习提醒（支持实时读取未读通知 + 一键全部已读）
                new DeclarativeActionCardHandler(
                        objectMapper, 75, null,
                        anyOf("我的消息", "站内消息", "通知中心", "未读消息", "系统通知", "全部已读", "查通知", "看消息", "复习提醒"),
                        (content, uid) -> {
                            Map<String, Object> card = new LinkedHashMap<>();
                            card.put("action", "notifications_hub");
                            card.put("autoLoad", true);
                            if (AbstractActionCardHandler.containsAny(content, "全部已读", "标为已读", "清空未读")) {
                                card.put("autoMarkRead", true);
                            }
                            return card;
                        },
                        (content, uid) -> "🔔 **站内消息与学情提醒中心**\n\n"
                                + "• **实时同步**：已连接当前账户（ID: " + uid + "）的站内通知与艾宾浩斯复习提醒，可在下方直接查看或一键全部标为已读。\n\n"
                ),

                // 7. 积分与学霸天梯榜（支持卡片内实时拉取今日积分）
                new DeclarativeActionCardHandler(
                        objectMapper, 80, UserIntent.POINTS_RANKING,
                        (content, lower) -> !AbstractActionCardHandler.containsAny(lower, "微积分", "定积分", "不定积分", "重积分", "积分方程", "蒙特卡洛")
                                && AbstractActionCardHandler.containsAny(lower, "学霸", "天梯", "排行榜", "学霸榜", "天梯榜", "积分榜",
                                "积分排行", "积分明细", "我的积分", "多少积分", "积分中心", "查积分", "学分", "领积分"),
                        (content, uid) -> Map.of("action", "points_ranking", "autoLoad", true),
                        (content, uid) -> "🏆 **赛季学霸天梯榜与积分资产**\n\n"
                                + "• **用户资产核验**：已实时关联当前用户（ID: " + uid + "）的今日学分与赛季排名数据。\n\n"
                ),

                // 8. 刷题/面经/代码演练场 OJ/求职投递看板/问答社区/收藏 全生态实战工作台
                new DeclarativeActionCardHandler(
                        objectMapper, 85, null,
                        (content, lower) -> !AbstractActionCardHandler.containsAny(lower, "买课", "购课", "下单", "模拟面试", "我要面试")
                                && AbstractActionCardHandler.containsAny(lower, "题库", "八股文", "刷面试题", "刷题", "面经", "面试经验",
                                "编程训练", "代码演练", "刷算法", "oj", "投递看板", "求职看板", "jd匹配", "star润色", "我的收藏", "收藏夹", "发帖提问", "去提问"),
                        (content, uid) -> {
                            String lower = content.toLowerCase();
                            String subType = "question_bank";
                            if (AbstractActionCardHandler.containsAny(lower, "面经", "面试经验")) subType = "interview_exp";
                            else if (AbstractActionCardHandler.containsAny(lower, "oj", "编程训练", "代码演练", "刷算法")) subType = "coding_arena";
                            else if (AbstractActionCardHandler.containsAny(lower, "投递", "求职看板", "jd匹配", "star润色")) subType = "career_hub";
                            else if (AbstractActionCardHandler.containsAny(lower, "收藏")) subType = "collect";
                            else if (AbstractActionCardHandler.containsAny(lower, "发帖", "去提问")) subType = "ask";
                            return Map.of("action", "practice_arena", "subType", subType);
                        },
                        (content, uid) -> "🚀 **智问实战刷题与求职加速工作台**\n\n"
                                + "已为您精准匹配对应全端实战模块（涵盖八股文题库、2026 大厂面经、多语言 OJ 代码沙箱、JD 匹配与求职看板），一键直达：\n\n"
                ),

                // 9. 学情考试与测验
                new DeclarativeActionCardHandler(
                        objectMapper, 90, UserIntent.EXAM_QUERY,
                        anyOf("考试", "测验", "查分", "考试成绩", "考试记录", "答卷"),
                        (content, uid) -> Map.of("action", "exam_query"),
                        (content, uid) -> "📝 **学情考试与测验考核中心**\n\n"
                                + "• **专属成绩档案**：考试记录严格绑定当前学员（ID: " + uid + "），可查阅期末考核与随堂小测成绩单。\n\n"
                ),

                // 10. 错题本、艾宾浩斯复习曲线与薄弱题一键同步
                new DeclarativeActionCardHandler(
                        objectMapper, 95, null,
                        anyOf("错题", "错题本", "闪卡", "复习曲线", "艾宾浩斯", "待复习", "薄弱题", "同步错题"),
                        (content, uid) -> {
                            Map<String, Object> card = new LinkedHashMap<>();
                            card.put("action", "mistake_review");
                            card.put("autoLoad", true);
                            if (AbstractActionCardHandler.containsAny(content, "同步", "加入错题")) {
                                card.put("autoSync", true);
                            }
                            return card;
                        },
                        (content, uid) -> "🧠 **错题本闪卡与艾宾浩斯复习曲线**\n\n"
                                + "• **智能巩固**：已对接您的记忆曲线引擎，可在卡片中直接查看今日待复习数量、一键同步薄弱题或开启闪卡刷题。\n\n"
                ),

                // 11. 学习画像与能力雷达
                new DeclarativeActionCardHandler(
                        objectMapper, 120, UserIntent.LEARNING_PORTRAIT,
                        anyOf("学习画像", "技能图谱", "我的画像", "能力雷达", "技能雷达", "能力画像"),
                        (content, uid) -> Map.of("action", "learning_portrait"),
                        (content, uid) -> "📊 **学员多维动态学习画像与能力雷达**\n\n"
                                + "• **动态构建**：基于您当前账户（ID: " + uid + "）的课程进度、面试打分与随堂测验实时推演。\n\n"
                ),

                // 12. 学习计划、每周学情周报、结课电子证书与学习小组
                new DeclarativeActionCardHandler(
                        objectMapper, 125, null,
                        anyOf("学习周报", "学情周报", "周报", "电子证书", "结课证书", "查证书", "学习小组", "打卡小组", "组队学习"),
                        (content, uid) -> {
                            String lower = content.toLowerCase();
                            String mode = lower.contains("证书") ? "cert" : (lower.contains("小组") || lower.contains("组队") ? "group" : "weekly");
                            return Map.of("action", "study_plan_cert", "mode", mode, "autoLoad", true);
                        },
                        (content, uid) -> "🏅 **学习周报、电子证书与同伴学习小组**\n\n"
                                + "• **成长沉淀**：实时汇总您本周的学习投入、可核验电子结课证书与同方向打卡学习小组。\n\n"
                ),

                // 13. 我的课表与继续学习（支持卡片内直接展示在学课程与进度，一键继续播放！）
                new DeclarativeActionCardHandler(
                        objectMapper, 130, null,
                        anyOf("学到哪了", "继续学习", "我的进度", "课表", "我的课表", "继续上课", "我的课程"),
                        (content, uid) -> Map.of("action", "continue_learning", "autoLoad", true),
                        (content, uid) -> "📚 **学伴学习进度接力**\n\n"
                                + "已为您实时同步个人课表与在学进度，可直接在下方卡片中点击对应课程无缝续播：\n\n"
                )
        );
    }
}
