<template>
  <header class="bg-wt">
    <div class="admin-nav-scan"></div>
    <div class="fx headerInfo">
      <div class="fx-1 marg-lt-20">
        <div class="breadcrumb-container" v-show="route.meta.title != '首页'">
          <span class="crumb-root" @click="() => $router.push('/')">工作台</span>
          <span class="crumb-sep">/</span>
          <span
            v-if="route.matched && route.matched[0]"
            class="crumb-parent"
            @click="() => $router.push({ path: route.matched[0].path })"
            >{{ route.matched[0]?.meta?.title }}</span
          >
          <span v-if="route.matched && route.matched[0] && (route.meta?.fmeta || route.matched[1])" class="crumb-sep">/</span>
          <span
            v-if="route.meta && route.meta.fmeta"
            class="crumb-parent"
            @click="() => $router.push({ path: route.meta.fmeta.path })"
            >{{ route.meta.fmeta.title }}</span
          >
          <span v-if="route.meta && route.meta.fmeta && route.matched && route.matched[1]" class="crumb-sep">/</span>
          <span
            v-if="route.matched && route.matched[1]"
            class="crumb-active"
            @click="() => $router.push({ path: route.matched[1].path })"
            >{{ route.matched[1]?.meta?.title }}</span
          >
        </div>
        <div class="breadcrumb-container" v-show="route.meta.title == '首页'">
          <span class="crumb-active">工作台大盘</span>
        </div>
      </div>

      <!-- 中间与右侧：快捷搜索与系统遥测 -->
      <div class="fx-al-ct header-right-actions">
        <!-- Command Palette 胶囊 -->
        <div class="command-palette-trigger" @click="openCommandPalette">
          <span class="search-icon">⚡</span>
          <span class="search-placeholder">⌘K 快速导航与功能检索...</span>
          <span class="kbd-tag">Ctrl K</span>
        </div>

        <!-- 集群健康微脉冲 -->
        <div class="telemetry-pill">
          <span class="pulse-dot"></span>
          <span class="telemetry-label">微服务协同正常 · 16ms</span>
        </div>

        <!-- 用户资料与退出 -->
        <div class="fx-al-ct user-profile-box" v-if="isToken && userInfo">
          <router-link to="/my/index" class="user-link">
            <img
              class="headIcon"
              :src="userInfo.icon"
              :onerror="onerrorImg"
              alt=""
            />
            <span class="user-name">{{ userInfo.name || "admin" }}</span>
          </router-link>
          <span class="vline"></span>
          <div class="back" title="退出登录" @click="goLogin()">
            <img src="@/assets/out.png" alt="" style="width:16px;height: 16px;" class="out"/>
          </div>
        </div>
      </div>
    </div>

    <!-- 全局 Command Palette 快捷弹窗（append-to-body 避免被 header 的 backdrop-filter 裁剪） -->
    <el-dialog
      v-model="commandDialogVisible"
      append-to-body
      title="全局指令导航 (Command Palette)"
      width="540px"
      top="14vh"
      destroy-on-close
      :show-close="true"
      @opened="focusCommandInput"
    >
      <div class="command-dialog-body">
        <el-input
          ref="commandInputRef"
          v-model="commandSearch"
          placeholder="输入页面、功能关键词（如：课程、订单、教师、题库）"
          prefix-icon="Search"
          clearable
          size="large"
          @keydown.enter.prevent="jumpToFirst"
        />
        <div class="command-list">
          <div
            v-for="item in filteredNavs"
            :key="item.path"
            class="command-item"
            @click="jumpTo(item.path)"
          >
            <div class="command-item-left">
              <span class="item-icon">{{ item.icon }}</span>
              <div>
                <div class="item-title">{{ item.title }}</div>
                <div class="item-desc">{{ item.desc }}</div>
              </div>
            </div>
            <span class="jump-hint">跳转 ↵</span>
          </div>
          <div v-if="!filteredNavs.length" class="command-empty">未匹配到相关页面</div>
        </div>
      </div>
    </el-dialog>
  </header>
</template>

<script setup>
import { onMounted, onUnmounted, ref, computed, watchEffect, nextTick } from "vue";
import defaultImage from "@/assets/icon.jpeg";
import { useUserStore } from "@/store";
import router from "@/router";
import { useRoute } from "vue-router";
import { TOKEN_NAME } from "@/config/global";
import request from "@/utils/request";
import { ElMessage } from "element-plus";

const store = useUserStore();
const userInfo = ref({});
const isToken = ref(false);
const route = useRoute();

const commandDialogVisible = ref(false);
const commandSearch = ref("");
const commandInputRef = ref(null);

const allNavs = [
  { title: "工作台协同大盘", desc: "总览访问趋势、今日营收与实时指标", path: "/main/index", icon: "📊" },
  { title: "课程管理", desc: "查看全站课程、价格上架与课时编排", path: "/curriculum/index", icon: "📚" },
  { title: "课程分类设置", desc: "IT研发核心技术分类与权重", path: "/curriculum/type", icon: "🏷️" },
  { title: "媒资视频管理", desc: "高清课时视频库与1080P资源池", path: "/curriculum/media", icon: "🎬" },
  { title: "题目与题库管理", desc: "各领域专项题目与测评题库", path: "/title/index", icon: "📝" },
  { title: "互动问答社区", desc: "学员答疑交流与高质量题解管理", path: "/interactive/index", icon: "💬" },
  { title: "笔记管理", desc: "审核和维护学习者课程笔记", path: "/interactive/note", icon: "📒" },
  { title: "营销中心 (优惠券)", desc: "优惠券发行、满减面额与核销追踪", path: "/marketing/index", icon: "🎟️" },
  { title: "订单与交易管理", desc: "订单流水、支付渠道与退款审批", path: "/order/index", icon: "💳" },
  { title: "退款审批管理", desc: "处理学员退款申请与原路逆向退款", path: "/order/refund", icon: "🔄" },
  { title: "学员用户管理", desc: "全站学员账号状态与认证管理", path: "/user/index", icon: "👥" },
  { title: "教师管理", desc: "教师账号、10分制教学评分与资质管理", path: "/user/teacher", icon: "👨‍🏫" },
  { title: "后台用户管理", desc: "管理员与运营人员账号管理", path: "/user/users", icon: "🛡️" },
  { title: "AI客服工作台", desc: "知识库、FAQ 与客服会话记录", path: "/customer-service/index", icon: "🤖" },
  { title: "面试运营台", desc: "面经库、模拟面试与编程题运营", path: "/interview-ops/index", icon: "🎯" },
  { title: "班级与督学", desc: "机构组织、班级进度与督学提醒", path: "/institution/index", icon: "🏫" },
  { title: "审核与风控", desc: "内容审核、评价管理与敏感词配置", path: "/governance/index", icon: "⚖️" },
  { title: "BI 与财务", desc: "营收分析、发票开具与讲师结算", path: "/commerce-bi/index", icon: "💹" }
];

const filteredNavs = computed(() => {
  if (!commandSearch.value.trim()) return allNavs;
  const kw = commandSearch.value.trim().toLowerCase();
  return allNavs.filter(item => item.title.toLowerCase().includes(kw) || item.desc.toLowerCase().includes(kw));
});

const focusCommandInput = () => {
  nextTick(() => commandInputRef.value?.focus?.());
};

const openCommandPalette = () => {
  commandSearch.value = "";
  commandDialogVisible.value = true;
};

const jumpTo = (path) => {
  commandDialogVisible.value = false;
  router.push(path);
};

const jumpToFirst = () => {
  if (filteredNavs.value.length > 0) {
    jumpTo(filteredNavs.value[0].path);
  }
};

// 全局快捷键监听 Ctrl+K / Cmd+K
const handleKeyDown = (e) => {
  if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === "k") {
    e.preventDefault();
    openCommandPalette();
  }
};

onMounted(() => {
  isToken.value = sessionStorage.getItem(TOKEN_NAME) ? true : false;
  window.addEventListener("keydown", handleKeyDown);
});

onUnmounted(() => {
  window.removeEventListener("keydown", handleKeyDown);
});

watchEffect(() => {
  userInfo.value = store.getUserInfo;
});

const goLogin = async () => {
  try {
    await request.post("/as/accounts/logout");
  } catch {
    // 忽略过期/网络异常
  }
  try {
    await store.logout();
  } catch {
    sessionStorage.removeItem(TOKEN_NAME);
  }
  sessionStorage.clear();
  isToken.value = false;
  ElMessage.success("已安全退出登录");
  router.push("/login");
};

const onerrorImg = () => {
  userInfo.value.icon = defaultImage;
};
</script>

<style lang="scss" scoped>
header {
  position: fixed;
  top: 0;
  left: 226px;
  z-index: 998;
  width: calc(100% - 226px);
  background: rgba(252, 252, 250, 0.96);
  border-bottom: 1px solid var(--line);
  box-shadow: inset 0 -1px 0 rgba(255, 255, 255, 0.7);
  text-align: left;
  padding: 0 28px;
  height: 60px;
  display: flex;
  align-items: center;
  font-size: 14px;
  box-sizing: border-box;
  transition: all 0.25s ease;

  .headerInfo {
    width: 100%;
    display: flex;
    justify-content: space-between;
    align-items: center;
  }

  .breadcrumb-container {
    display: flex;
    align-items: center;
    gap: 8px;
    font-size: 13.5px;

    .crumb-root, .crumb-parent {
      color: var(--ink-muted);
      font-weight: 500;
      cursor: pointer;
      transition: color 0.2s;
      &:hover { color: var(--accent); }
    }
    .crumb-sep {
      color: var(--line-strong);
      font-size: 12px;
    }
    .crumb-active {
      color: var(--ink);
      font-weight: 600;
      cursor: default;
    }
  }

  .header-right-actions {
    display: flex;
    align-items: center;
    gap: 16px;
  }

  .command-palette-trigger {
    display: flex;
    align-items: center;
    gap: 8px;
    padding: 6px 14px;
    background: var(--bg);
    border: 1px solid var(--line);
    border-radius: 9999px;
    cursor: pointer;
    transition: border-color 0.2s ease, background-color 0.2s ease;

    &:hover {
      background: var(--surface);
      border-color: var(--accent-line);
    }

    .search-icon { font-size: 13px; }
    .search-placeholder {
      font-size: 12.5px;
      color: var(--ink-muted);
    }
    .kbd-tag {
      background: var(--surface);
      border: 1px solid var(--line-strong);
      border-radius: 999px;
      padding: 1px 7px;
      font-size: 11px;
      color: var(--ink-muted);
      font-weight: 600;
      font-family: var(--mono);
    }
  }

  .telemetry-pill {
    display: flex;
    align-items: center;
    gap: 7px;
    padding: 5px 12px;
    background: var(--signal-soft);
    border: 1px solid rgba(46, 125, 91, 0.24);
    border-radius: 9999px;

    .pulse-dot {
      width: 7px;
      height: 7px;
      border-radius: 50%;
      background: var(--signal);
      animation: pulse-telemetry 2.4s infinite;
    }

    .telemetry-label {
      font-size: 12px;
      color: var(--signal);
      font-weight: 600;
    }
  }

  .user-profile-box {
    display: flex;
    align-items: center;

    .user-link {
      display: flex;
      align-items: center;
      text-decoration: none;
      .user-name {
        color: #1D232A;
        font-weight: 600;
        font-size: 13.5px;
      }
    }
    .headIcon {
      width: 32px;
      height: 32px;
      border-radius: 50%;
      margin-right: 8px;
      object-fit: cover;
      border: 1px solid #E0DDD5;
    }
    .vline {
      margin: 0 14px;
      background: #E0DDD5;
      width: 1px;
      height: 16px;
    }
    .back {
      padding: 6px;
      border-radius: 6px;
      cursor: pointer;
      display: flex;
      align-items: center;
      transition: background 0.2s;
      &:hover { background: #ECEAE3; }
    }
  }
}

.command-dialog-body {
  .command-list {
    margin-top: 14px;
    max-height: 380px;
    overflow-y: auto;
    display: flex;
    flex-direction: column;
    gap: 6px;

    .command-item {
      display: flex;
      justify-content: space-between;
      align-items: center;
      padding: 10px 14px;
      border-radius: 8px;
      cursor: pointer;
      transition: all 0.15s ease;

      &:hover {
        background: var(--surface-2);
        .jump-hint { color: var(--accent); }
      }

      .command-item-left {
        display: flex;
        align-items: center;
        gap: 12px;

        .item-icon { font-size: 20px; }
        .item-title {
          font-size: 14px;
          font-weight: 600;
          color: #1D232A;
        }
        .item-desc {
          font-size: 12px;
          color: #5B6470;
          margin-top: 2px;
        }
      }

      .jump-hint {
        font-size: 12px;
        color: #6C7582;
        font-weight: 500;
      }
    }

    .command-empty {
      padding: 28px 0;
      text-align: center;
      font-size: 13px;
      color: var(--ink-muted, #6C7582);
    }
  }
}

@keyframes pulse-telemetry {
  0% { transform: scale(0.95); opacity: 0.8; }
  50% { transform: scale(1.15); opacity: 1; }
  100% { transform: scale(0.95); opacity: 0.8; }
}
</style>
