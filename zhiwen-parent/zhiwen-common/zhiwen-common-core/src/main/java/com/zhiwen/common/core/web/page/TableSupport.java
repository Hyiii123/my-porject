package com.zhiwen.common.core.web.page;

import com.zhiwen.common.core.text.Convert;
import com.zhiwen.common.core.utils.ServletUtils;

/**
 * 表格数据处理
 *
 * @author zhiwen
 */
public class TableSupport
{
    /**
     * 当前记录起始索引
     */
    public static final String PAGE_NUM = "pageNum";

    /**
     * 每页显示记录数
     */
    public static final String PAGE_SIZE = "pageSize";

    /**
     * 排序列
     */
    public static final String ORDER_BY_COLUMN = "orderByColumn";

    /**
     * 排序的方向 "desc" 或者 "asc".
     */
    public static final String IS_ASC = "isAsc";

    /**
     * 分页参数合理化
     */
    public static final String REASONABLE = "reasonable";

    /**
     * 封装分页对象（钳位 pageNum >= 1、pageSize ∈ [1, 200]，防止深分页/大页面拖垮数据库与堆内存）
     */
    public static PageDomain getPageDomain()
    {
        PageDomain pageDomain = new PageDomain();
        int rawPageNum = Convert.toInt(ServletUtils.getParameter(PAGE_NUM), 1);
        int rawPageSize = Convert.toInt(ServletUtils.getParameter(PAGE_SIZE), 10);
        pageDomain.setPageNum(Math.max(1, rawPageNum));
        pageDomain.setPageSize(Math.min(200, Math.max(1, rawPageSize)));
        pageDomain.setOrderByColumn(ServletUtils.getParameter(ORDER_BY_COLUMN));
        pageDomain.setIsAsc(ServletUtils.getParameter(IS_ASC));
        pageDomain.setReasonable(ServletUtils.getParameterToBool(REASONABLE));
        return pageDomain;
    }

    public static PageDomain buildPageRequest()
    {
        return getPageDomain();
    }
}
