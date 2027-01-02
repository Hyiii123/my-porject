import { defineStore } from 'pinia';
import {
  hydrateRememberedSession,
  saveSessionAuth,
  updateRememberedUserInfo,
  clearSessionAuth,
} from '@zhiwen/shared';
import { TOKEN_NAME } from '@/config/global';
import  store  from '@/store';
import {tryRefreshToken} from "@/utils/refreshToken";

const InitUserInfo = {};

// 启动前同步水合未过期的 7 天免登录态至 sessionStorage，兼容全站既有 sessionStorage 读取
hydrateRememberedSession(TOKEN_NAME, 'userInfo');

function readInitialUserInfo() {
  try {
    const raw = sessionStorage.getItem('userInfo');
    return raw ? JSON.parse(raw) : null;
  } catch {
    return null;
  }
}

export const useUserStore = defineStore('user', {
  id:"userInfo",
  state: () => ({
    token: sessionStorage.getItem(TOKEN_NAME),
    userInfo: readInitialUserInfo(),
  }),
  persist: {
    enabled: true,
    strategies: [
      { storage: sessionStorage, paths: ["token", "userInfo"] },
    ],
  },
  getters: {
    getToken: (state) => {
      return state.token;
    },
    getUserInfo: (state) => {
      return state.userInfo;
    },
  },
  actions: {
    // 记录用户token（支持 7 天免登录持久化）
    async setToken(token, options = {}) {
      this.token = token;
      saveSessionAuth({
        tokenKey: TOKEN_NAME,
        userInfoKey: 'userInfo',
        token,
        rememberMe: options?.rememberMe,
        ttlSeconds: options?.ttlSeconds,
      });
    },
    // 记录登录时获取的用户信息
    async setUserInfo(userInfo) {
      this.userInfo = userInfo;
      sessionStorage.setItem('userInfo', JSON.stringify(userInfo));
      updateRememberedUserInfo(TOKEN_NAME, userInfo);
    },
    async logout() {
      clearSessionAuth(TOKEN_NAME, 'userInfo');
      this.token = '';
      this.userInfo = InitUserInfo;
    },
    async removeToken() {
      clearSessionAuth(TOKEN_NAME);
      this.token = '';
    },
  },
  
});
async function refresh(){
  return await tryRefreshToken();
}
export function getToken() {
  return useUserStore(store);
}
export function isLogin(token) {
  if(!!hydrateRememberedSession(TOKEN_NAME, 'userInfo')){
    return true;
  }
  return refresh()
}
