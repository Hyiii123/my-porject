import axios from 'axios';

export const HTTP_BIZ_CODE = {
  LOGIN_TIMEOUT: 1000,
  REQUEST_SUCCESS: 200,
  REQUEST_FORBID: 1001,
  UNAUTHORIZED: 401,
};

/**
 * 统一 Axios 请求客户端工厂 (Factory Pattern)
 * 合并 Portal 与 Business-Admin 的 Token 注入、FormData 边界自动处理、
 * 历史响应结构兼容以及 401 并发弹窗去重逻辑。
 */
export function createRequestClient({
  tokenKey = 'token',
  router,
  getRouter,
  baseURL,
  timeout = 5000,
  confirmRelogin,
  onAuthExpired,
} = {}) {
  const resolveRouter = () => (typeof getRouter === 'function' ? getRouter() : router);
  const defaultBaseURL =
    typeof import.meta !== 'undefined' && import.meta.env?.MODE === 'production'
      ? ''
      : 'http://localhost:8080';

  const instance = axios.create({
    baseURL:
      baseURL !== undefined
        ? baseURL
        : (typeof import.meta !== 'undefined' && import.meta.env?.VITE_API_BASE_URL) || defaultBaseURL,
    timeout,
    withCredentials: false,
  });

  instance.interceptors.request.use((config) => {
    const token = typeof sessionStorage !== 'undefined' ? sessionStorage.getItem(tokenKey) : null;
    config.headers = {
      ...(config.headers || {}),
    };
    if (token && token !== 'null' && token !== 'undefined') {
      config.headers.authorization = token;
    }
    // FormData 需由浏览器自动携带 multipart boundary，不能覆盖为 application/json
    if (typeof FormData !== 'undefined' && config.data instanceof FormData) {
      delete config.headers['Content-Type'];
      delete config.headers['content-type'];
    } else if (!config.headers['Content-Type'] && !config.headers['content-type']) {
      config.headers['Content-Type'] = 'application/json';
    }
    return config;
  });

  let isAuthModalOpen = false;

  const triggerAuthExpired = () => {
    const activeRouter = resolveRouter();
    if (isAuthModalOpen || activeRouter?.currentRoute?.value?.path === '/login') {
      return;
    }
    isAuthModalOpen = true;
    const clearSession = () => {
      try {
        if (typeof onAuthExpired === 'function') {
          onAuthExpired();
        } else if (typeof sessionStorage !== 'undefined') {
          sessionStorage.removeItem(tokenKey);
        }
      } catch {
        // ignore storage clear error
      }
    };
    if (typeof confirmRelogin !== 'function') {
      clearSession();
      activeRouter?.push('/login');
      isAuthModalOpen = false;
      return;
    }
    Promise.resolve(confirmRelogin())
      .then(() => {
        clearSession();
        activeRouter?.push('/login');
      })
      .catch(() => {
        // 用户选择继续浏览时也必须清除已失效凭证，避免路由守卫死循环
        clearSession();
      })
      .finally(() => {
        isAuthModalOpen = false;
      });
  };

  instance.interceptors.response.use(
    async (response) => {
      // 兼容历史代码读取 res.data.msg 或 res.msg，防止 res.data 为 null 时触发 TypeError
      if (response.data && typeof response.data === 'object') {
        if (response.data.data === null || response.data.data === undefined) {
          response.data.data = { msg: response.data.msg || '' };
        } else if (typeof response.data.data === 'object' && !('msg' in response.data.data)) {
          response.data.data.msg = response.data.msg;
        }
      }

      const code = response.data?.code;
      if (code === HTTP_BIZ_CODE.REQUEST_SUCCESS) {
        return response.data;
      }

      if (code === HTTP_BIZ_CODE.UNAUTHORIZED) {
        triggerAuthExpired();
      }

      return response.data;
    },
    (err) => {
      if (err?.response?.status === HTTP_BIZ_CODE.UNAUTHORIZED) {
        triggerAuthExpired();
      }
      return Promise.reject(err);
    }
  );

  return instance;
}
