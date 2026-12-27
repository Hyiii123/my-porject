package com.zhiwen.customer.service.support.action.handler;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhiwen.common.core.web.domain.AjaxResult;
import com.zhiwen.customer.service.support.action.AbstractActionCardHandler;
import com.zhiwen.customer.service.support.semantic.SemanticIntentRouter.UserIntent;
import com.zhiwen.education.api.RemoteEducationService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 课程购买与加购动作处理器
 */
@Component
public class CoursePurchaseActionHandler extends AbstractActionCardHandler {

    private static final List<Map.Entry<String, String[]>> KEYWORD_RULES = List.of(
            Map.entry("微服务", new String[]{"微服务", "springcloud", "cloud"}),
            Map.entry("SpringBoot", new String[]{"springboot", "boot"}),
            Map.entry("Node", new String[]{"node", "nodejs"}),
            Map.entry("前端", new String[]{"vue", "前端", "react"}),
            Map.entry("Python", new String[]{"python", "爬虫", "机器学习"}),
            Map.entry("Go", new String[]{"go", "golang"}),
            Map.entry("云原生", new String[]{"docker", "k8s", "云原生"}),
            Map.entry("MySQL", new String[]{"mysql", "数据库", "sql"}),
            Map.entry("Redis", new String[]{"redis", "缓存"}),
            Map.entry("大模型", new String[]{"大模型", "ai", "llm"}),
            Map.entry("算法", new String[]{"算法", "数据结构"}),
            Map.entry("Java", new String[]{"java"})
    );

    private final RemoteEducationService remoteEducationService;

    public CoursePurchaseActionHandler(RemoteEducationService remoteEducationService, ObjectMapper objectMapper) {
        super(objectMapper);
        this.remoteEducationService = remoteEducationService;
    }

    @Override
    public UserIntent semanticIntent() {
        return UserIntent.COURSE_PURCHASE;
    }

    @Override
    public boolean supports(String content, String lower) {
        if (containsAny(lower, "退款", "退课", "发票", "开票", "密码")) {
            return false;
        }
        if (lower.contains("推荐") && !containsAny(lower, "买", "购", "下单", "加购", "加购物车", "结算")) {
            return false;
        }
        return containsAny(lower, "买课", "买课程", "购课", "我要买", "想买", "购买",
                "加购", "加购物车", "加入购物车", "报名", "选购课程")
                || (lower.contains("课程") && containsAny(lower, "买", "购", "加", "下单"));
    }

    private String extractCourseKeyword(String lower) {
        if (!StringUtils.hasText(lower)) {
            return "";
        }
        for (Map.Entry<String, String[]> rule : KEYWORD_RULES) {
            if (containsAny(lower, rule.getValue())) {
                return rule.getKey();
            }
        }
        return "";
    }

    @Override
    @SuppressWarnings("unchecked")
    public String handle(String content, String lower, Long userId, String userName) {
        if (!supports(content, lower)) {
            return null;
        }
        try {
            AjaxResult res = remoteEducationService.searchCourses(extractCourseKeyword(lower), 5);
            if (res == null || !res.isSuccess() || !(res.get("data") instanceof Map<?, ?> dataMap)) {
                return null;
            }
            if (!(dataMap.get("list") instanceof List<?> list) || list.isEmpty() || !(list.get(0) instanceof Map<?, ?> rawCourse)) {
                return null;
            }
            Map<String, Object> course = (Map<String, Object>) rawCourse;
            String title = course.get("title") != null ? course.get("title").toString() : String.valueOf(course.get("courseName"));
            String cover = course.get("cover") != null ? course.get("cover").toString() : "/src/assets/images/courses/default-cover.svg";
            Number priceNum = course.get("price") instanceof Number n ? n : 0;
            Number originalPriceNum = course.get("originalPrice") instanceof Number n ? n : priceNum;
            String teacherName = course.get("teacherName") != null ? course.get("teacherName").toString() : "资深讲师团队";
            Object lessons = course.getOrDefault("lessons", 0);
            Object isFree = course.getOrDefault("isFree", 0);
            String desc = course.get("shortDescription") != null ? course.get("shortDescription").toString() : "";

            Map<String, Object> card = new LinkedHashMap<>();
            card.put("action", "course_purchase");
            card.put("courseId", String.valueOf(course.get("id")));
            card.put("title", title);
            card.put("cover", cover);
            card.put("price", priceNum);
            card.put("originalPrice", originalPriceNum);
            card.put("teacherName", teacherName);
            card.put("lessons", lessons);
            card.put("isFree", isFree);

            BigDecimal priceYuan = new BigDecimal(priceNum.toString()).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            StringBuilder sb = new StringBuilder();
            sb.append("🛒 **已为您精准匹配目标课程！**\n\n");
            sb.append("已为您调取最受学员好评的精品好课《").append(title).append("》：\n");
            if (StringUtils.hasText(desc)) {
                sb.append("• **课程介绍**：").append(desc).append("\n");
            }
            sb.append("• **主讲名师**：").append(teacherName).append(" ｜ **总课时**：").append(lessons).append(" 讲\n");
            sb.append("• **课程价格**：")
                    .append(("1".equals(String.valueOf(isFree)) || priceYuan.compareTo(BigDecimal.ZERO) == 0) ? "【限时免费】" : "¥" + priceYuan + " 元")
                    .append("\n\n我已为您生成专属购课操作卡片，您可以直接点击【加入购物车】或【立即结算】一键发起购买：\n\n");
            return renderCard(sb.toString(), card);
        } catch (Exception ex) {
            log.error("智能体搜索并生成购课卡片异常: {}", ex.getMessage(), ex);
            return null;
        }
    }

    @Override
    public int getOrder() {
        return 60;
    }
}
