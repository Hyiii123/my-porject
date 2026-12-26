package com.share.customer.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.share.common.core.web.controller.BaseController;
import com.share.common.core.web.domain.AjaxResult;
import com.share.common.core.web.page.TableDataInfo;
import com.share.customer.domain.interview.InterviewExperience;
import com.share.customer.mapper.InterviewExperienceMapper;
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

    private final InterviewExperienceMapper experienceMapper;
    private final ObjectMapper objectMapper;

    private final Cache<String, Map<String, Object>> statsCache = Caffeine.newBuilder()
            .maximumSize(4)
            .expireAfterWrite(5, TimeUnit.MINUTES)
            .build();

    private final Cache<String, TableDataInfo> listCache = Caffeine.newBuilder()
            .maximumSize(300)
            .expireAfterWrite(60, TimeUnit.SECONDS)
            .build();

    public InterviewExperienceController(InterviewExperienceMapper experienceMapper, ObjectMapper objectMapper) {
        this.experienceMapper = experienceMapper;
        this.objectMapper = objectMapper;
    }

    @GetMapping("/stats")
    public AjaxResult stats(@RequestParam(required = false) String direction) {
        String key = StringUtils.hasText(direction) ? direction.trim().toLowerCase() : "all";
        Map<String, Object> cached = statsCache.getIfPresent(key);
        if (cached != null) {
            return AjaxResult.success(cached);
        }

        // 各方向人数统计
        QueryWrapper<InterviewExperience> dirQw = new QueryWrapper<>();
        dirQw.select("direction", "COUNT(*) AS cnt", "MAX(publish_date) AS latest_date", "MIN(publish_date) AS earliest_date")
                .groupBy("direction");
        List<Map<String, Object>> dirRows = experienceMapper.selectMaps(dirQw);
        Map<String, Long> directionCounts = new LinkedHashMap<>();
        long total = 0L;
        String latestDate = null;
        for (Map<String, Object> r : dirRows) {
            String dir = String.valueOf(r.get("direction"));
            long cnt = ((Number) r.get("cnt")).longValue();
            directionCounts.put(dir, cnt);
            total += cnt;
            Object ld = r.get("latest_date");
            if (ld != null) {
                String lds = String.valueOf(ld);
                if (latestDate == null || lds.compareTo(latestDate) > 0) {
                    latestDate = lds;
                }
            }
        }

        // 细分方向统计（按 direction 过滤）
        QueryWrapper<InterviewExperience> subQw = new QueryWrapper<>();
        subQw.select("sub_track", "COUNT(*) AS cnt");
        if (!"all".equals(key)) {
            subQw.eq("direction", key);
        }
        subQw.groupBy("sub_track").orderByDesc("cnt");
        List<Map<String, Object>> subTracks = new ArrayList<>();
        for (Map<String, Object> r : experienceMapper.selectMaps(subQw)) {
            Object st = r.get("sub_track");
            if (st == null || String.valueOf(st).isBlank()) continue;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", String.valueOf(st));
            m.put("count", ((Number) r.get("cnt")).longValue());
            subTracks.add(m);
        }

        // 高频公司统计 Top 18（排除“未标注公司”）
        QueryWrapper<InterviewExperience> compQw = new QueryWrapper<>();
        compQw.select("company", "COUNT(*) AS cnt")
                .ne("company", "未标注公司")
                .ne("company", "");
        if (!"all".equals(key)) {
            compQw.eq("direction", key);
        }
        compQw.groupBy("company").orderByDesc("cnt").last("LIMIT 18");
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
        res.put("javaCount", directionCounts.getOrDefault("java", 0L));
        res.put("csharpCount", directionCounts.getOrDefault("csharp", 0L));
        res.put("latestDate", latestDate);
        res.put("subTracks", subTracks);
        res.put("companies", companies);
        statsCache.put(key, res);
        return AjaxResult.success(res);
    }

    @GetMapping("/list")
    public TableDataInfo list(
            @RequestParam(required = false) String direction,
            @RequestParam(required = false) String subTrack,
            @RequestParam(required = false) String company,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "12") long pageSize) {
        long safePage = Math.max(1L, pageNum);
        long safeSize = Math.min(50L, Math.max(1L, pageSize));
        String dir = StringUtils.hasText(direction) ? direction.trim().toLowerCase() : "";
        String st = StringUtils.hasText(subTrack) ? subTrack.trim() : "";
        String comp = StringUtils.hasText(company) ? company.trim() : "";
        String kw = StringUtils.hasText(keyword) ? keyword.trim() : "";

        boolean cacheable = kw.isEmpty();
        String cacheKey = dir + "|" + st + "|" + comp + "|" + safePage + "|" + safeSize;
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
        rsp.setCode(com.share.common.core.constant.HttpStatus.SUCCESS);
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
