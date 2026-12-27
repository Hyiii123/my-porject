import { ref, reactive } from 'vue';
import { ElMessage } from 'element-plus';

/**
 * 统一提取后台分页接口数据（同时兼容 { data: { list, total } } 与若依 { rows, total }）
 */
export function extractPageData(res) {
  const payload = res?.data ?? res ?? {};
  const list = Array.isArray(payload.list)
    ? payload.list
    : Array.isArray(payload.rows)
      ? payload.rows
      : Array.isArray(res?.rows)
        ? res.rows
        : Array.isArray(payload)
          ? payload
          : [];
  const total = Number(payload.total ?? res?.total ?? list.length) || 0;
  return { list, total, payload };
}

/**
 * 统一校验后端业务响应码
 */
export function ensureApiSuccess(res, fallbackMsg = '操作失败') {
  if (!res || (res.code !== 200 && res.code !== 0)) {
    throw new Error(res?.msg || res?.data?.msg || fallbackMsg);
  }
  return res.data ?? res;
}

/**
 * 机构管理端 CRUD 表格通用 Composable (Template Method Pattern)
 */
export function useAdminTable({
  fetcher,
  initialQuery = {},
  pageSize = 10,
  pageParamKey = 'pageNo',
  transformParams,
  onLoaded,
  errorText = '数据加载失败',
}) {
  const loading = ref(false);
  const list = ref([]);
  const searchForm = reactive({ ...initialQuery });
  const pagination = reactive({
    page: 1,
    pageSize,
    total: 0,
  });

  const buildParams = () => {
    const base = {
      ...searchForm,
      [pageParamKey]: pagination.page,
      pageSize: pagination.pageSize,
    };
    return typeof transformParams === 'function' ? transformParams(base) : base;
  };

  const fetchList = async () => {
    loading.value = true;
    try {
      const res = await fetcher(buildParams());
      const { list: rows, total, payload } = extractPageData(res);
      list.value = rows;
      pagination.total = total;
      if (typeof onLoaded === 'function') onLoaded(payload, res);
      return res;
    } catch (err) {
      ElMessage.error(err?.message || errorText);
      return null;
    } finally {
      loading.value = false;
    }
  };

  const handleSearch = () => {
    pagination.page = 1;
    return fetchList();
  };

  const handleReset = () => {
    Object.keys(searchForm).forEach((k) => {
      searchForm[k] = k in initialQuery ? initialQuery[k] : '';
    });
    pagination.page = 1;
    return fetchList();
  };

  const handleSizeChange = (size) => {
    pagination.pageSize = size;
    pagination.page = 1;
    return fetchList();
  };

  const handleCurrentChange = (page) => {
    pagination.page = page;
    return fetchList();
  };

  return {
    loading,
    list,
    searchForm,
    pagination,
    fetchList,
    handleSearch,
    handleReset,
    handleSizeChange,
    handleCurrentChange,
  };
}
