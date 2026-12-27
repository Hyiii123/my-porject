package com.zhiwen.customer.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.zhiwen.common.core.web.controller.BaseController;
import com.zhiwen.common.core.web.domain.AjaxResult;
import com.zhiwen.common.core.web.page.TableDataInfo;
import com.zhiwen.customer.domain.interview.InterviewExperience;
import com.zhiwen.customer.mapper.InterviewExperienceMapper;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 公开面试经验档案接口（收录牛客网 2026 年 Java / C# 真实面经，按作者去重并标注出处）。
 */
@RestController
@RequestMapping("/interview-experience")
public class InterviewExperienceController extends BaseController {

    private static final TypeReference<List<String>> STRING_LIST_TYPE = new TypeReference<>() {};

    private static final Map<String, String> DIRECTION_LABELS = buildDirectionLabels();

    private static Map<String, String> buildDirectionLabels() {
        Map<String, String> map = new LinkedHashMap<>();
        map.put("java", "Java 后端");
        map.put("csharp", "C# / .NET / Unity");
        map.put("frontend", "前端工程");
        map.put("cpp", "C++ 系统与研发");
        map.put("go", "Go / 云原生");
        map.put("ai", "AI / 大模型 / 算法");
        map.put("qa", "测试开发 / QA");
        map.put("embedded", "嵌入式 / 硬件");
        map.put("data", "大数据 / 数据研发");
        map.put("ops", "运维 / SRE / 安全");
        map.put("mobile", "移动端 / 客户端");
        map.put("product", "产品 / 运营 / 设计");
        return map;
    }

    private final InterviewExperienceMapper experienceMapper;
    private final ObjectMapper objectMapper;

    private final Cache<String, Map<String, Object>> statsCache = Caffeine.newBuilder()
            .maximumSize(32)
            .expireAfterWrite(5, TimeUnit.MINUTES)
            .build();

    private final Cache<String, TableDataInfo> listCache = Caffeine.newBuilder()
            .maximumSize(500)
            .expireAfterWrite(60, TimeUnit.SECONDS)
            .build();

    public InterviewExperienceController(InterviewExperienceMapper experienceMapper, ObjectMapper objectMapper) {
        this.experienceMapper = experienceMapper;
        this.objectMapper = objectMapper;
    }

    @GetMapping("/stats")
    public AjaxResult stats(
            @RequestParam(required = false) String direction,
            @RequestParam(required = false) String platform) {
        String dirKey = StringUtils.hasText(direction) ? direction.trim().toLowerCase() : "all";
        String platKey = StringUtils.hasText(platform) ? platform.trim() : "all";
        String cacheKey = dirKey + "|" + platKey;
        Map<String, Object> cached = statsCache.getIfPresent(cacheKey);
        if (cached != null) {
            return AjaxResult.success(cached);
        }

        // 各方向人数统计（受平台筛选联动可选? 保持全局方向总览便于切换）
        QueryWrapper<InterviewExperience> dirQw = new QueryWrapper<>();
        dirQw.select("direction", "COUNT(*) AS cnt", "MAX(publish_date) AS latest_date")
                .groupBy("direction");
        if (!"all".equals(platKey)) {
            dirQw.eq("source_platform", platKey);
        }
        List<Map<String, Object>> dirRows = experienceMapper.selectMaps(dirQw);
        Map<String, Long> directionMap = new LinkedHashMap<>();
        long total = 0L;
        String latestDate = null;
        for (Map<String, Object> r : dirRows) {
            String dir = String.valueOf(r.get("direction"));
            long cnt = ((Number) r.get("cnt")).longValue();
            directionMap.put(dir, cnt);
            total += cnt;
            Object ld = r.get("latest_date");
            if (ld != null) {
                String lds = String.valueOf(ld);
                if (latestDate == null || lds.compareTo(latestDate) > 0) {
                    latestDate = lds;
                }
            }
        }

        List<Map<String, Object>> directionCounts = new ArrayList<>();
        for (Map.Entry<String, String> e : DIRECTION_LABELS.entrySet()) {
            long cnt = directionMap.getOrDefault(e.getKey(), 0L);
            if (cnt > 0) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("key", e.getKey());
                item.put("label", e.getValue());
                item.put("count", cnt);
                directionCounts.add(item);
            }
        }
        for (Map.Entry<String, Long> e : directionMap.entrySet()) {
            if (!DIRECTION_LABELS.containsKey(e.getKey()) && e.getValue() > 0) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("key", e.getKey());
                item.put("label", e.getKey());
                item.put("count", e.getValue());
                directionCounts.add(item);
            }
        }
        directionCounts.sort((a, b) -> Long.compare((Long) b.get("count"), (Long) a.get("count")));

        // 来源平台统计（受当前 direction 筛选）
        QueryWrapper<InterviewExperience> platQw = new QueryWrapper<>();
        platQw.select("source_platform", "COUNT(*) AS cnt");
        if (!"all".equals(dirKey)) {
            platQw.eq("direction", dirKey);
        }
        platQw.groupBy("source_platform").orderByDesc("cnt");
        List<Map<String, Object>> platformCounts = new ArrayList<>();
        for (Map<String, Object> r : experienceMapper.selectMaps(platQw)) {
            Object p = r.get("source_platform");
            if (p == null) continue;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", String.valueOf(p));
            m.put("count", ((Number) r.get("cnt")).longValue());
            platformCounts.add(m);
        }

        // 细分方向统计（按 direction + platform 过滤）
        QueryWrapper<InterviewExperience> subQw = new QueryWrapper<>();
        subQw.select("sub_track", "COUNT(*) AS cnt");
        if (!"all".equals(dirKey)) {
            subQw.eq("direction", dirKey);
        }
        if (!"all".equals(platKey)) {
            subQw.eq("source_platform", platKey);
        }
        subQw.groupBy("sub_track").orderByDesc("cnt").last("LIMIT 16");
        List<Map<String, Object>> subTracks = new ArrayList<>();
        for (Map<String, Object> r : experienceMapper.selectMaps(subQw)) {
            Object st = r.get("sub_track");
            if (st == null || String.valueOf(st).isBlank()) continue;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", String.valueOf(st));
            m.put("count", ((Number) r.get("cnt")).longValue());
            subTracks.add(m);
        }

        // 高频公司统计 Top 20（排除“未标注公司”）
        QueryWrapper<InterviewExperience> compQw = new QueryWrapper<>();
        compQw.select("company", "COUNT(*) AS cnt")
                .ne("company", "未标注公司")
                .ne("company", "");
        if (!"all".equals(dirKey)) {
            compQw.eq("direction", dirKey);
        }
        if (!"all".equals(platKey)) {
            compQw.eq("source_platform", platKey);
        }
        compQw.groupBy("company").orderByDesc("cnt").last("LIMIT 20");
        List<Map<String, Object>> companies = new ArrayList<>();
        for (Map<String, Object> r : experienceMapper.selectMaps(compQw)) {
            Object c = r.get("company");
            if (c == null) continue;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", String.valueOf(c));
            m.put("count", ((Number) r.get("cnt")).longValue());
            companies.add(m);
        }

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("total", total);
        res.put("javaCount", directionMap.getOrDefault("java", 0L));
        res.put("csharpCount", directionMap.getOrDefault("csharp", 0L));
        res.put("directionCount", directionCounts.size());
        res.put("platformCount", platformCounts.size());
        res.put("latestDate", latestDate);
        res.put("directionCounts", directionCounts);
        res.put("platformCounts", platformCounts);
        res.put("subTracks", subTracks);
        res.put("companies", companies);
        statsCache.put(cacheKey, res);
        return AjaxResult.success(res);
    }

    @GetMapping("/list")
    public TableDataInfo list(
            @RequestParam(required = false) String direction,
            @RequestParam(required = false) String platform,
            @RequestParam(required = false) String subTrack,
            @RequestParam(required = false) String company,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "12") long pageSize) {
        long safePage = Math.max(1L, pageNum);
        long safeSize = Math.min(50L, Math.max(1L, pageSize));
        String dir = StringUtils.hasText(direction) ? direction.trim().toLowerCase() : "";
        String plat = StringUtils.hasText(platform) ? platform.trim() : "";
        String st = StringUtils.hasText(subTrack) ? subTrack.trim() : "";
        String comp = StringUtils.hasText(company) ? company.trim() : "";
        String kw = StringUtils.hasText(keyword) ? keyword.trim() : "";

        boolean cacheable = kw.isEmpty();
        String cacheKey = dir + "|" + plat + "|" + st + "|" + comp + "|" + safePage + "|" + safeSize;
        if (cacheable) {
            TableDataInfo cached = listCache.getIfPresent(cacheKey);
            if (cached != null) {
                return cached;
            }
        }

        LambdaQueryWrapper<InterviewExperience> wrapper = new LambdaQueryWrapper<>();
        if (!dir.isEmpty() && !"all".equals(dir)) {
            wrapper.eq(InterviewExperience::getDirection, dir);
        }
        if (!plat.isEmpty() && !"all".equals(plat)) {
            wrapper.eq(InterviewExperience::getSourcePlatform, plat);
        }
        if (!st.isEmpty()) {
            wrapper.eq(InterviewExperience::getSubTrack, st);
        }
        if (!comp.isEmpty()) {
            wrapper.eq(InterviewExperience::getCompany, comp);
        }
        if (!kw.isEmpty()) {
            wrapper.and(w -> w.like(InterviewExperience::getTitle, kw)
                    .or().like(InterviewExperience::getCompany, kw)
                    .or().like(InterviewExperience::getPosition, kw)
                    .or().like(InterviewExperience::getQuestionsJson, kw)
                    .or().like(InterviewExperience::getSummary, kw));
        }
        wrapper.orderByDesc(InterviewExperience::getPublishDate)
                .orderByDesc(InterviewExperience::getId);

        IPage<InterviewExperience> resPage = experienceMapper.selectPage(new Page<>(safePage, safeSize), wrapper);
        if (resPage.getRecords() != null) {
            resPage.getRecords().forEach(this::hydrateQuestions);
        }
        TableDataInfo info = toTableDataInfo(resPage);
        if (cacheable) {
            listCache.put(cacheKey, info);
        }
        return info;
    }

    @GetMapping("/{id}")
    public AjaxResult detail(@PathVariable Long id) {
        InterviewExperience item = experienceMapper.selectById(id);
        if (item == null) {
            return AjaxResult.error("面经记录不存在");
        }
        hydrateQuestions(item);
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

    private void hydrateQuestions(InterviewExperience item) {
        if (item == null) return;
        String raw = item.getQuestionsJson();
        if (!StringUtils.hasText(raw)) {
            item.setQuestions(Collections.emptyList());
            item.setQuestionCount(0);
            return;
        }
        try {
            List<String> list = objectMapper.readValue(raw, STRING_LIST_TYPE);
            item.setQuestions(list != null ? list : Collections.emptyList());
            item.setQuestionCount(item.getQuestions().size());
        } catch (Exception e) {
            item.setQuestions(Collections.emptyList());
            item.setQuestionCount(0);
        }
    }
}
