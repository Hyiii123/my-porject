package com.zhiwen.customer.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.zhiwen.common.core.web.controller.BaseController;
import com.zhiwen.common.core.web.domain.AjaxResult;
import com.zhiwen.common.core.web.page.TableDataInfo;
import com.zhiwen.customer.domain.CustomerKnowledge;
import com.zhiwen.customer.mapper.CustomerKnowledgeMapper;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 公开面试题库接口（全量透出 cs_knowledge 知识库并支持宏观分组 + 细分分类 + 关键词检索）。
 */
@RestController
@RequestMapping("/question-bank")
public class QuestionBankController extends BaseController {

    private static final Set<String> EXCLUDED_CATEGORIES = Set.of(
            "课程学习", "账号与登录", "订单支付", "优惠活动", "在线实训与实验",
            "客服服务", "订单售后", "技术答疑与导师", "就业与认证", "发票与财税"
    );

    private static final List<GroupDef> GROUPS = List.of(
            new GroupDef("java", "Java 与 JVM", "核心基础、并发集合、JUC、JVM 原理与调优", List.of(
                    "Java核心与并发", "JVM虚拟机与调优", "Java与后端开发"
            )),
            new GroupDef("spring", "Spring 与微服务", "Spring 源码、SpringCloud、分布式治理与消息队列", List.of(
                    "Spring源码机制", "Spring微服务与生态", "SpringCloud微服务", "Spring与微服务",
                    "分布式与微服务架构", "消息队列与中间件"
            )),
            new GroupDef("db", "数据库与缓存", "MySQL 索引事务锁、Redis 底层与高并发缓存", List.of(
                    "MySQL数据库原理", "MySQL与数据存储", "Redis与高性能缓存", "Redis高并发与缓存"
            )),
            new GroupDef("algo", "数据结构与算法", "高频算法、数据结构、复杂度分析与题型模板", List.of(
                    "数据结构与算法分析", "数据结构与算法"
            )),
            new GroupDef("arch", "系统架构与设计", "高可用架构、秒杀与海量流量设计、设计模式", List.of(
                    "高可用与系统架构设计", "后端综合与系统设计", "架构与设计模式",
                    "软件工程与架构规范", "系统架构与设计模式"
            )),
            new GroupDef("sys", "操作系统与网络", "OS、Linux、计算机网络、云原生 K8s 与信息安全", List.of(
                    "操作系统与Linux运维", "Linux操作系统与运维", "计算机网络与安全",
                    "计算机网络与协议", "信息安全与认证", "云原生与K8s", "云原生与Linux运维"
            )),
            new GroupDef("ai", "AI 与大数据", "大模型应用、RAG、智能体工程与实时大数据", List.of(
                    "AI大模型与智能工程", "人工智能与大模型", "大数据与实时计算"
            )),
            new GroupDef("polyglot", "多语言与全栈", "Go、C++、Python 与前端全栈工程", List.of(
                    "Go语言与微服务", "C++底层高性能", "Python与数据科学", "前端与全栈工程"
            )),
            new GroupDef("qa", "测试与质量保障", "自动化测试、性能压测与质量体系", List.of(
                    "自动化测试与质量"
            ))
    );

    private static final Map<String, String> CATEGORY_TO_GROUP = buildCategoryToGroup();

    private final CustomerKnowledgeMapper knowledgeMapper;

    private final Cache<String, Map<String, Object>> categoryCache = Caffeine.newBuilder()
            .maximumSize(4)
            .expireAfterWrite(5, TimeUnit.MINUTES)
            .build();

    private final Cache<String, TableDataInfo> listCache = Caffeine.newBuilder()
            .maximumSize(500)
            .expireAfterWrite(60, TimeUnit.SECONDS)
            .build();

    public QuestionBankController(CustomerKnowledgeMapper knowledgeMapper) {
        this.knowledgeMapper = knowledgeMapper;
    }

    private record GroupDef(String key, String name, String desc, List<String> categories) {}

    private static Map<String, String> buildCategoryToGroup() {
        Map<String, String> map = new LinkedHashMap<>();
        for (GroupDef g : GROUPS) {
            for (String c : g.categories()) {
                map.put(c, g.key());
            }
        }
        return map;
    }

    @GetMapping("/categories")
    public AjaxResult categories() {
        Map<String, Object> cached = categoryCache.getIfPresent("all");
        if (cached != null) {
            return AjaxResult.success(cached);
        }

        QueryWrapper<CustomerKnowledge> qw = new QueryWrapper<>();
        qw.select("category", "COUNT(*) AS cnt")
                .eq("status", 1)
                .eq("del_flag", 0)
                .groupBy("category");
        List<Map<String, Object>> rows = knowledgeMapper.selectMaps(qw);

        Map<String, Long> countByCategory = new LinkedHashMap<>();
        long total = 0L;
        for (Map<String, Object> row : rows) {
            Object catObj = row.get("category");
            Object cntObj = row.get("cnt");
            if (catObj == null || cntObj == null) {
                continue;
            }
            String cat = String.valueOf(catObj).trim();
            if (EXCLUDED_CATEGORIES.contains(cat)) {
                continue;
            }
            long cnt = ((Number) cntObj).longValue();
            countByCategory.put(cat, cnt);
            total += cnt;
        }

        List<Map<String, Object>> groupList = new ArrayList<>();
        Set<String> matched = new java.util.HashSet<>();
        for (GroupDef g : GROUPS) {
            List<Map<String, Object>> subCats = new ArrayList<>();
            long groupTotal = 0L;
            for (String c : g.categories()) {
                Long cnt = countByCategory.get(c);
                if (cnt != null && cnt > 0) {
                    Map<String, Object> sub = new LinkedHashMap<>();
                    sub.put("name", c);
                    sub.put("count", cnt);
                    subCats.add(sub);
                    groupTotal += cnt;
                    matched.add(c);
                }
            }
            subCats.sort((a, b) -> Long.compare((Long) b.get("count"), (Long) a.get("count")));
            if (groupTotal > 0) {
                Map<String, Object> gMap = new LinkedHashMap<>();
                gMap.put("key", g.key());
                gMap.put("name", g.name());
                gMap.put("desc", g.desc());
                gMap.put("count", groupTotal);
                gMap.put("categories", subCats);
                groupList.add(gMap);
            }
        }

        // 未匹配的新分类动态归入“其他分类”，确保 100% 覆盖知识库所有题目
        List<Map<String, Object>> otherCats = new ArrayList<>();
        long otherTotal = 0L;
        for (Map.Entry<String, Long> e : countByCategory.entrySet()) {
            if (!matched.contains(e.getKey()) && e.getValue() > 0) {
                Map<String, Object> sub = new LinkedHashMap<>();
                sub.put("name", e.getKey());
                sub.put("count", e.getValue());
                otherCats.add(sub);
                otherTotal += e.getValue();
            }
        }
        if (otherTotal > 0) {
            otherCats.sort((a, b) -> Long.compare((Long) b.get("count"), (Long) a.get("count")));
            Map<String, Object> gMap = new LinkedHashMap<>();
            gMap.put("key", "other");
            gMap.put("name", "其他分类");
            gMap.put("desc", "知识库扩展与未归类条目");
            gMap.put("count", otherTotal);
            gMap.put("categories", otherCats);
            groupList.add(gMap);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total", total);
        result.put("categoryCount", countByCategory.size());
        result.put("groups", groupList);
        categoryCache.put("all", result);
        return AjaxResult.success(result);
    }

    @GetMapping("/list")
    public TableDataInfo list(
            @RequestParam(required = false) String group,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "20") long pageSize) {
        long safePage = Math.max(1L, pageNum);
        long safeSize = Math.min(50L, Math.max(1L, pageSize));
        String gKey = StringUtils.hasText(group) ? group.trim() : "";
        String cat = StringUtils.hasText(category) ? category.trim() : "";
        String kw = StringUtils.hasText(keyword) ? keyword.trim() : "";

        boolean cacheable = kw.isEmpty();
        String cacheKey = gKey + "|" + cat + "|" + safePage + "|" + safeSize;
        if (cacheable) {
            TableDataInfo cached = listCache.getIfPresent(cacheKey);
            if (cached != null) {
                return cached;
            }
        }

        LambdaQueryWrapper<CustomerKnowledge> wrapper = new LambdaQueryWrapper<>();
        wrapper.select(
                CustomerKnowledge::getId,
                CustomerKnowledge::getQuestion,
                CustomerKnowledge::getAnswer,
                CustomerKnowledge::getKeywords,
                CustomerKnowledge::getCategory,
                CustomerKnowledge::getHitCount,
                CustomerKnowledge::getUpdateTime
        );
        wrapper.eq(CustomerKnowledge::getStatus, 1)
                .eq(CustomerKnowledge::getDelFlag, 0)
                .notIn(CustomerKnowledge::getCategory, EXCLUDED_CATEGORIES);

        if (!cat.isEmpty()) {
            if (EXCLUDED_CATEGORIES.contains(cat)) {
                Page<CustomerKnowledge> empty = new Page<>(safePage, safeSize, 0);
                empty.setRecords(Collections.emptyList());
                return toTableDataInfo(empty);
            }
            wrapper.eq(CustomerKnowledge::getCategory, cat);
        } else if (!gKey.isEmpty() && !"all".equalsIgnoreCase(gKey)) {
            if ("other".equalsIgnoreCase(gKey)) {
                wrapper.notIn(CustomerKnowledge::getCategory, CATEGORY_TO_GROUP.keySet());
            } else {
                List<String> cats = resolveGroupCategories(gKey);
                if (cats.isEmpty()) {
                    Page<CustomerKnowledge> empty = new Page<>(safePage, safeSize, 0);
                    empty.setRecords(Collections.emptyList());
                    return toTableDataInfo(empty);
                }
                wrapper.in(CustomerKnowledge::getCategory, cats);
            }
        }

        if (!kw.isEmpty()) {
            wrapper.and(w -> w.like(CustomerKnowledge::getQuestion, kw)
                    .or().like(CustomerKnowledge::getKeywords, kw)
                    .or().like(CustomerKnowledge::getAnswer, kw));
        }

        wrapper.orderByAsc(CustomerKnowledge::getId);
        IPage<CustomerKnowledge> resPage = knowledgeMapper.selectPage(new Page<>(safePage, safeSize), wrapper);
        TableDataInfo info = toTableDataInfo(resPage);
        if (cacheable) {
            listCache.put(cacheKey, info);
        }
        return info;
    }

    @GetMapping("/{id}")
    public AjaxResult detail(@PathVariable Long id) {
        LambdaQueryWrapper<CustomerKnowledge> wrapper = new LambdaQueryWrapper<>();
        wrapper.select(
                CustomerKnowledge::getId,
                CustomerKnowledge::getQuestion,
                CustomerKnowledge::getAnswer,
                CustomerKnowledge::getKeywords,
                CustomerKnowledge::getCategory,
                CustomerKnowledge::getHitCount,
                CustomerKnowledge::getUpdateTime
        ).eq(CustomerKnowledge::getId, id)
                .eq(CustomerKnowledge::getStatus, 1)
                .eq(CustomerKnowledge::getDelFlag, 0)
                .notIn(CustomerKnowledge::getCategory, EXCLUDED_CATEGORIES);
        CustomerKnowledge item = knowledgeMapper.selectOne(wrapper);
        if (item == null) {
            return AjaxResult.error("题目不存在或已下架");
        }
        return AjaxResult.success(item);
    }

    private TableDataInfo toTableDataInfo(IPage<?> pageData) {
        TableDataInfo rsp = new TableDataInfo();
        rsp.setCode(com.zhiwen.common.core.constant.HttpStatus.SUCCESS);
        rsp.setMsg("查询成功");
        rsp.setRows(pageData.getRecords());
        rsp.setTotal(pageData.getTotal());
        return rsp;
    }

    private List<String> resolveGroupCategories(String groupKey) {
        for (GroupDef g : GROUPS) {
            if (g.key().equalsIgnoreCase(groupKey)) {
                return g.categories();
            }
        }
        return Collections.emptyList();
    }
}
