package com.zhiwen.customer.controller;

import com.zhiwen.common.core.web.controller.BaseController;
import com.zhiwen.common.core.web.domain.AjaxResult;
import com.zhiwen.customer.service.support.TechTaxonomyService;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 统一面试与技术分类元数据接口（供门户与管理端统一消费，消除多端硬编码漂移）。
 */
@RestController
@RequestMapping("/taxonomy")
public class TaxonomyMetaController extends BaseController {

    private final JdbcTemplate jdbcTemplate;

    public TaxonomyMetaController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @GetMapping("/personas")
    public AjaxResult personas() {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT style_code AS value, display_name AS name, short_name AS shortName, role_label AS role, sort_order AS sortOrder "
                        + "FROM cs_interviewer_persona WHERE is_active = 1 ORDER BY sort_order ASC, id ASC");
        return success(rows);
    }

    @GetMapping("/directions")
    public AjaxResult directions() {
        List<Map<String, Object>> list = new ArrayList<>();
        TechTaxonomyService.DIRECTION_LABELS.forEach((k, v) -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("value", k);
            item.put("label", v);
            list.add(item);
        });
        return success(list);
    }

    @GetMapping("/skills")
    public AjaxResult skills() {
        return success(TechTaxonomyService.UNIFIED_SKILLS);
    }

    @GetMapping("/categories")
    public AjaxResult knowledgeCategories() {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT category_name AS categoryName, group_key AS groupKey, group_name AS groupName, "
                        + "group_desc AS groupDesc, is_tech_bank AS isTechBank, sort_order AS sortOrder "
                        + "FROM cs_knowledge_category_meta ORDER BY sort_order ASC, id ASC");
        return success(rows);
    }
}
