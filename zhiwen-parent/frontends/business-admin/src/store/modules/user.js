import { defineStore } from "pinia";
import {
  hydrateRememberedSession,
  saveSessionAuth,
  updateRememberedUserInfo,
  clearSessionAuth,
} from "@zhiwen/shared";
import { TOKEN_NAME, USER_KEY } from "@/config/global";
import store from "@/store";

const InitUserInfo = {};

// 启动前同步水合未过期的 7 天免登录态至 sessionStorage
hydrateRememberedSession(TOKEN_NAME, USER_KEY);

function readInitialAdminUserInfo() {
  try {
    const raw = sessionStorage.getItem(USER_KEY);
    return raw ? JSON.parse(raw) : null;
  } catch {
    return null;
  }
}

export const useUserStore = defineStore("user", {
  id: "userInfo",
  state: () => ({
    token: sessionStorage.getItem(TOKEN_NAME),
    adminUserInfo: readInitialAdminUserInfo(),
    active: localStorage.getItem("active"),
    stepNumber: JSON.parse(localStorage.getItem("step")),
    tabNumber:localStorage.getItem("tabNumber"),
  }),
  persist: {
    enabled: true,
    strategies: [
      { storage: localStorage, paths: ["active", "step","tabNumber"] },
      { storage: sessionStorage, paths: [TOKEN_NAME, USER_KEY] },
    ],
  },
  getters: {
    // 获取token
    getToken: (state) => {
      return state.token;
    },
    // 获取用户信息
    getUserInfo: (state) => {
      return state.adminUserInfo;
    },
    // 获取课程管理步骤条的当前状态
    getStepActive: (state) => {
      return state.active;
    },
    // 获取课程管理步骤条的可以触发的状态
    getStepNum: (state) => {
      return state.stepNumber;
    },
    // 获取课程管理tab切换值
    getTabNumber: (state) => {
      return state.tabNumber;
    },
  },
  actions: {
    // 记录用户token（支持 7 天免登录持久化）
    async setToken(token, options = {}) {
      this.token = token;
      saveSessionAuth({
        tokenKey: TOKEN_NAME,
        userInfoKey: USER_KEY,
        token,
        rememberMe: options?.rememberMe,
        ttlSeconds: options?.ttlSeconds,
      });
    },
    // 记录登录时获取的用户信息
    async setUserInfo(userInfo) {
      this.adminUserInfo = userInfo;
      sessionStorage.setItem(USER_KEY, JSON.stringify(userInfo));
      updateRememberedUserInfo(TOKEN_NAME, userInfo);
    },
    async logout() {
      clearSessionAuth(TOKEN_NAME, USER_KEY);
      localStorage.removeItem("tabNumber");
      this.token = "";
      this.adminUserInfo = InitUserInfo;
    },
    async removeToken() {
      clearSessionAuth(TOKEN_NAME);
      this.token = "";
    },
    //设置课程管理步骤条
    async setStepActive(active) {
      this.active = active;
      localStorage.setItem("active", active);
    },
    // 设置课程管理步骤条的可以触发的状态
    async setStepNum(step) {
      this.stepNumber = step;
      localStorage.setItem("step", step);
    },
    // 设置课程管理tab切换值
    async setTabNumber(tab) {
      this.tabNumber = tab;
      localStorage.setItem("tabNumber", tab);
    },
  },
});

export function getToken() {
  return useUserStore(store);
}
