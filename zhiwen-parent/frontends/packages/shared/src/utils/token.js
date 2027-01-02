import axios from 'axios';
import { TOKEN_NAME } from '../constants/index.js';

const sleep = (delay) => new Promise((resolve) => setTimeout(resolve, delay));
const REMEMBER_STORAGE_PREFIX = 'zhiwen_remember_';
const DEFAULT_REMEMBER_TTL_SEC = 7 * 24 * 3600;
let isRefresh = false;
let success = false;

function rememberKey(tokenKey = TOKEN_NAME) {
  return `${REMEMBER_STORAGE_PREFIX}${tokenKey}`;
}

function readRememberedRecord(tokenKey = TOKEN_NAME) {
  if (typeof localStorage === 'undefined') return null;
  try {
    const raw = localStorage.getItem(rememberKey(tokenKey));
    if (!raw) return null;
    const parsed = JSON.parse(raw);
    if (!parsed || typeof parsed !== 'object' || !parsed.token) {
      localStorage.removeItem(rememberKey(tokenKey));
      return null;
    }
    const expiresAt = Number(parsed.expiresAt || 0);
    if (!expiresAt || Date.now() >= expiresAt) {
      localStorage.removeItem(rememberKey(tokenKey));
      return null;
    }
    return parsed;
  } catch {
    try {
      localStorage.removeItem(rememberKey(tokenKey));
    } catch {}
    return null;
  }
}

/**
 * 若当前标签页 sessionStorage 无令牌，自动从 localStorage 恢复未过期的「7天免登录」会话。
 */
export function hydrateRememberedSession(tokenKey = TOKEN_NAME, userInfoKey = '') {
  if (typeof sessionStorage === 'undefined') return null;
  const existing = sessionStorage.getItem(tokenKey);
  if (existing && existing !== 'null' && existing !== 'undefined') {
    return existing;
  }
  const rec = readRememberedRecord(tokenKey);
  if (!rec) return null;
  try {
    sessionStorage.setItem(tokenKey, rec.token);
    if (userInfoKey && rec.userInfo && !sessionStorage.getItem(userInfoKey)) {
      sessionStorage.setItem(userInfoKey, JSON.stringify(rec.userInfo));
    }
  } catch {}
  return rec.token;
}

/**
 * 获取当前用户令牌（优先 sessionStorage，若无则自动水合未过期的 7 天免登录令牌）
 */
export function getStoredToken(tokenKey = TOKEN_NAME, userInfoKey = '') {
  if (typeof sessionStorage === 'undefined') return null;
  const existing = sessionStorage.getItem(tokenKey);
  if (existing && existing !== 'null' && existing !== 'undefined') {
    return existing;
  }
  return hydrateRememberedSession(tokenKey, userInfoKey);
}

/**
 * 保存登录令牌：始终写入 sessionStorage；勾选 rememberMe 时同时写入带过期时间的 localStorage，
 * 未勾选时主动清除历史免登录缓存，避免切换为非免登录后仍残留旧会话。
 */
export function saveSessionAuth({
  tokenKey = TOKEN_NAME,
  userInfoKey = '',
  token,
  userInfo,
  rememberMe,
  ttlSeconds,
} = {}) {
  if (!token) return;
  if (typeof sessionStorage !== 'undefined') {
    sessionStorage.setItem(tokenKey, token);
    if (userInfoKey && userInfo) {
      sessionStorage.setItem(userInfoKey, JSON.stringify(userInfo));
    }
  }
  if (typeof localStorage === 'undefined') return;
  const rKey = rememberKey(tokenKey);
  if (rememberMe === true) {
    const ttl = Number(ttlSeconds) > 0 ? Number(ttlSeconds) : DEFAULT_REMEMBER_TTL_SEC;
    const prev = readRememberedRecord(tokenKey);
    const payload = {
      token,
      userInfo: userInfo !== undefined ? userInfo : (prev?.userInfo || null),
      expiresAt: Date.now() + ttl * 1000,
      rememberMe: true,
    };
    try {
      localStorage.setItem(rKey, JSON.stringify(payload));
    } catch {}
  } else if (rememberMe === false) {
    try {
      localStorage.removeItem(rKey);
    } catch {}
  } else {
    // 未显式传 rememberMe（如刷新令牌场景）：若当前本就处于 7 天免登录态，同步更新令牌与过期时间
    const prev = readRememberedRecord(tokenKey);
    if (prev) {
      const ttl = Number(ttlSeconds) > 0 ? Number(ttlSeconds) : DEFAULT_REMEMBER_TTL_SEC;
      try {
        localStorage.setItem(
          rKey,
          JSON.stringify({
            ...prev,
            token,
            userInfo: userInfo !== undefined ? userInfo : prev.userInfo,
            expiresAt: Date.now() + ttl * 1000,
          })
        );
      } catch {}
    }
  }
}

/**
 * 若当前处于 7 天免登录态，同步更新持久化的用户信息快照
 */
export function updateRememberedUserInfo(tokenKey = TOKEN_NAME, userInfo) {
  if (!userInfo || typeof localStorage === 'undefined') return;
  const prev = readRememberedRecord(tokenKey);
  if (!prev) return;
  try {
    localStorage.setItem(
      rememberKey(tokenKey),
      JSON.stringify({
        ...prev,
        userInfo,
      })
    );
  } catch {}
}

/**
 * 清理当前会话与 7 天免登录持久化凭证（退出登录 / 401 失效时两端同步清除）
 */
export function clearSessionAuth(tokenKey = TOKEN_NAME, userInfoKey = '') {
  if (typeof sessionStorage !== 'undefined') {
    try {
      sessionStorage.removeItem(tokenKey);
      if (userInfoKey) sessionStorage.removeItem(userInfoKey);
    } catch {}
  }
  if (typeof localStorage !== 'undefined') {
    try {
      localStorage.removeItem(rememberKey(tokenKey));
    } catch {}
  }
}

/**
 * 获取当前用户令牌
 */
export function getToken() {
  return getStoredToken(TOKEN_NAME);
}

/**
 * 存储用户令牌
 */
export function setToken(token, options = {}) {
  saveSessionAuth({
    tokenKey: TOKEN_NAME,
    token,
    rememberMe: options.rememberMe,
    ttlSeconds: options.ttlSeconds,
  });
}

/**
 * 移除用户令牌
 */
export function removeToken() {
  clearSessionAuth(TOKEN_NAME);
}

/**
 * 全局统一无感刷新令牌 (Silent Token Refresh)
 *
 * @param {string} customHost 自定义网关地址，默认按同源空前缀或本地8080探测
 * @returns {Promise<boolean>} 是否刷新成功
 */
export async function tryRefreshToken(customHost) {
  if (isRefresh) {
    while (isRefresh) {
      await sleep(10);
    }
    return success;
  }
  isRefresh = true;
  try {
    const token = getToken();
    // 没有旧令牌时无法刷新，避免向受保护的刷新接口发送匿名请求
    if (!token) {
      success = false;
      return success;
    }

    const host = customHost !== undefined ? customHost.replace(/\/$/, '') : '';
    const resp = await axios.get(host + '/as/accounts/refresh', {
      headers: { Authorization: token },
      withCredentials: false,
    });

    const refreshedToken =
      resp.status === 200 && resp.data?.code === 200
        ? resp.data.data?.access_token || resp.data.data?.token || resp.data.data
        : null;

    if (refreshedToken) {
      const ttlSeconds = resp.data?.data?.expires_in_seconds || resp.data?.data?.expires_in;
      setToken(refreshedToken, { ttlSeconds });
      success = true;
    } else {
      removeToken();
      success = false;
    }
  } catch (error) {
    removeToken();
    success = false;
  } finally {
    isRefresh = false;
  }
  return success;
}
