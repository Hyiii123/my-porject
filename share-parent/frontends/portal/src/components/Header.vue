<template>
  <header class="home-nav">
    <!-- 顶部动态扫描光线 (独立轨道裁剪溢出，彻底消除横向滚动条晃动) -->
    <div class="home-nav-scan-track">
      <div class="home-nav-scan"></div>
    </div>

    <div class="home-wrap home-nav-inner">
      <!-- 品牌标识 -->
      <router-link to="/" class="home-brand">
        <div class="home-brand-icon">智</div>
        <div class="home-brand-text">
          <span class="name">智问学伴</span>
          <span class="sub">AI-POWERED EDUCATION</span>
        </div>
      </router-link>

      <!-- 导航主菜单（共享元素滑动胶囊指示器） -->
      <nav ref="menuRef" class="home-menu">
        <router-link to="/main/index" :class="{ active: route.path === '/main/index' || route.path === '/' }">
          首页
        </router-link>
        <router-link to="/classList/index" :class="{ active: route.path.startsWith('/classList') }">
          课程中心
        </router-link>
        <router-link to="/ask/index" :class="{ active: route.path.startsWith('/ask') }">
          问答社区
        </router-link>
        <router-link to="/questionBank/index" :class="{ active: route.path.startsWith('/questionBank') }">
          面试题
        </router-link>
        <router-link to="/interviewExp/index" :class="{ active: route.path.startsWith('/interviewExp') }">
          面试经验
        </router-link>
        <router-link :to="{ name: 'interviewIndex' }" :class="{ active: route.path.startsWith('/interview') && !route.path.startsWith('/interviewExp') }">
          全真考场
        </router-link>
        <router-link :to="{ name: 'customerServiceIndex' }" :class="{ active: route.path.startsWith('/customer-service') }">
          智能客服
        </router-link>
      </nav>

      <!-- 磨砂微型搜索框 -->
      <div class="home-nav-search">
        <el-input
          v-model="input"
          placeholder="搜索课程、技术栈..."
          size="small"
          class="nav-search-input"
          @keyup.enter="SearchHandle"
        >
          <template #prefix>
            <el-icon><Search /></el-icon>
          </template>
        </el-input>
      </div>

      <!-- 右侧操作区 -->
      <div class="home-nav-actions">
        <!-- 购物车 -->
        <div class="nav-icon-btn" @click="$router.push('/pay/carts')" title="购物车">
          <el-badge :value="cartCount" :hidden="cartCount === 0" class="badge">
            <el-icon :size="18"><ShoppingCart /></el-icon>
          </el-badge>
        </div>

        <!-- 我的学习 -->
        <div class="nav-icon-btn" @click="$router.push('/my-class/index')" title="我的学习">
          <el-icon :size="18"><Reading /></el-icon>
        </div>

        <!-- 用户头像 / 登录按钮 -->
        <div v-if="isLoggedIn" class="home-user-menu">
          <el-dropdown trigger="click" @command="handleCommand">
            <button class="home-user-avatar-btn">
              <div class="home-user-avatar">
                <img
                  v-if="userInfo.avatar && userInfo.avatar !== defaultAvatar"
                  :src="formatAvatarUrl(userInfo.avatar)"
                  alt="avatar"
                  class="avatar-img"
                  @error="handleAvatarError"
                />
                <span v-else>{{ (userInfo.nickname || userInfo.name || '智')[0] }}</span>
              </div>
            </button>
            <template #dropdown>
              <el-dropdown-menu class="home-dropdown-menu">
                <div class="home-user-dropdown-head">
                  <div class="home-user-avatar home-user-avatar-lg">
                    <img
                      v-if="userInfo.avatar && userInfo.avatar !== defaultAvatar"
                      :src="formatAvatarUrl(userInfo.avatar)"
                      alt="avatar"
                      class="avatar-img"
                      @error="handleAvatarError"
                    />
                    <span v-else>{{ (userInfo.nickname || userInfo.name || '智')[0] }}</span>
                  </div>
                  <div class="home-user-info">
                    <div class="home-user-name">{{ userInfo.nickname || userInfo.name || '学习者' }}</div>
                    <div class="home-user-role">学员认证</div>
                  </div>
                </div>
                <div class="home-user-dropdown-divider"></div>
                <el-dropdown-item command="personal">
                  <el-icon><User /></el-icon>
                  <span>个人中心</span>
                </el-dropdown-item>
                <el-dropdown-item command="myClass">
                  <el-icon><Reading /></el-icon>
                  <span>我的课表</span>
                </el-dropdown-item>
                <el-dropdown-item command="notes">
                  <el-icon><Edit /></el-icon>
                  <span>我的笔记</span>
                </el-dropdown-item>
                <el-dropdown-item command="points">
                  <el-icon><Star /></el-icon>
                  <span>我的积分</span>
                </el-dropdown-item>
                <el-dropdown-item command="orders">
                  <el-icon><Collection /></el-icon>
                  <span>我的订单</span>
                </el-dropdown-item>
                <div class="home-user-dropdown-divider"></div>
                <el-dropdown-item command="logout" class="logout-item">
                  <el-icon><SwitchButton /></el-icon>
                  <span>退出登录</span>
                </el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>

        <div v-else class="home-nav-auth">
          <router-link to="/login" class="home-btn-login">登录 / 注册</router-link>
        </div>
      </div>
    </div>
  </header>
</template>

<script setup>
import { ref, onMounted, onUnmounted, watch, nextTick } from "vue";
import {
  Search, ShoppingCart, Reading, User, Edit, Star,
  Collection, SwitchButton
} from "@element-plus/icons-vue";
import { useRouter, useRoute } from "vue-router";
import { ElMessage } from "element-plus";

import { getUserInfo } from "@/api/user.js";
import { getCarts } from "@/api/order.js";
import { createSlidingPill } from "@/utils/motion.js";
import defaultAvatar from "@/assets/images/users/default-avatar.svg?url";

const router = useRouter();
const route = useRoute();
const menuRef = ref(null);
let navPill = null;

const isLoggedIn = ref(false);
const userInfo = ref({
  nickname: '用户',
  avatar: defaultAvatar
});

const formatAvatarUrl = (url) => {
  if (!url) return '';
  if (url.startsWith('http://') || url.startsWith('https://') || url.startsWith('blob:') || url.startsWith('data:')) return url;
  const base = (import.meta.env.VITE_API_BASE_URL || '').replace(/\/$/, '');
  return base ? `${base}${url}` : url;
};

const handleAvatarError = () => {
  userInfo.value.avatar = defaultAvatar;
};

const cartCount = ref(0);

const updateCartCount = async () => {
  const token = sessionStorage.getItem('token');
  if (!token) {
    cartCount.value = 0;
    return;
  }
  try {
    const res = await getCarts();
    if (res && res.code === 200) {
      const rows = Array.isArray(res.data) ? res.data : (res.data?.list || []);
      cartCount.value = rows.length;
    } else {
      cartCount.value = 0;
    }
  } catch (e) {
    cartCount.value = 0;
  }
};

const input = ref('');

const checkLoginStatus = async () => {
  const token = sessionStorage.getItem('token');
  isLoggedIn.value = !!token;

  if (isLoggedIn.value) {
    updateCartCount();
    const savedUserInfo = sessionStorage.getItem('userInfo');
    if (savedUserInfo) {
      try {
        userInfo.value = JSON.parse(savedUserInfo);
      } catch (e) {
        console.error('Failed to parse user info:', e);
      }
    }
    try {
      const res = await getUserInfo();
      if (res && res.code === 200 && res.data) {
        userInfo.value = { ...userInfo.value, ...res.data };
        sessionStorage.setItem('userInfo', JSON.stringify(userInfo.value));
      }
    } catch (e) {
      console.error('Failed to fetch user info:', e);
    }
  } else {
    cartCount.value = 0;
  }
};

const handleCommand = (command) => {
  switch (command) {
    case 'personal':
      router.push({ name: 'personalOverview' });
      break;
    case 'myClass':
      router.push('/my-class/index');
      break;
    case 'notes':
      router.push({ name: 'notes' });
      break;
    case 'points':
      router.push({ name: 'myIntegral' });
      break;
    case 'orders':
      router.push({ name: 'myOrder' });
      break;
    case 'logout':
      sessionStorage.clear();
      isLoggedIn.value = false;
      cartCount.value = 0;
      ElMessage.success('已安全退出登录');
      router.push('/');
      break;
  }
};

const SearchHandle = () => {
  if (input.value.trim() === '') {
    router.push({ path: '/classList/index' });
  } else {
    router.push({
      path: '/classList/index',
      query: { keyword: input.value.trim() }
    });
  }
};

watch(() => route.path, () => {
  checkLoginStatus();
  nextTick(() => navPill && navPill.update(false));
});

const handleCartUpdated = (e) => {
  if (e?.detail != null && typeof e.detail === 'number') {
    cartCount.value = e.detail;
  } else {
    updateCartCount();
  }
};

onMounted(() => {
  checkLoginStatus();
  updateCartCount();
  if (menuRef.value) {
    navPill = createSlidingPill(menuRef.value, 'a.active', 'glide-pill');
  }
  window.addEventListener('user-profile-updated', checkLoginStatus);
  window.addEventListener('cart-updated', handleCartUpdated);
});

onUnmounted(() => {
  if (navPill && navPill.destroy) navPill.destroy();
  window.removeEventListener('user-profile-updated', checkLoginStatus);
  window.removeEventListener('cart-updated', handleCartUpdated);
});
</script>

<style lang="scss" scoped>
.home-nav {
  position: sticky;
  top: 12px;
  z-index: 100;
  width: 100%;
  padding: 0 20px;
  pointer-events: none;
}

.home-nav-scan-track {
  display: none;
}

.home-wrap {
  max-width: 1240px;
  margin: 0 auto;
  padding: 0 10px 0 14px;
}

.home-nav-inner {
  pointer-events: auto;
  display: flex;
  align-items: center;
  gap: 14px;
  height: 56px;
  border-radius: 999px;
  background: rgba(252, 252, 250, 0.96);
  border: 1px solid var(--line-strong);
  box-shadow: inset 0 1px 0 var(--specular), 0 8px 24px rgba(24, 28, 32, 0.06);
}

.home-brand {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-shrink: 0;
  text-decoration: none;
}

.home-brand-icon {
  width: 32px;
  height: 32px;
  border-radius: 999px;
  background: var(--accent);
  color: #F8F7F3;
  font-family: var(--display);
  font-weight: 800;
  font-size: 15px;
  display: flex;
  align-items: center;
  justify-content: center;
}

.home-brand-text {
  display: flex;
  flex-direction: column;
  .name {
    font-family: var(--display);
    font-weight: 700;
    font-size: 15.5px;
    letter-spacing: -0.02em;
    color: var(--ink);
    line-height: 1.1;
    white-space: nowrap;
  }
  .sub {
    display: none;
  }
}

.home-menu {
  position: relative;
  display: flex;
  align-items: center;
  gap: 2px;
  flex: 1;
  justify-content: center;

  :deep(.glide-pill) {
    position: absolute;
    left: 0;
    top: 0;
    border-radius: 999px;
    background: var(--accent-soft);
    border: 1px solid rgba(36, 91, 99, 0.16);
    pointer-events: none;
    z-index: 0;
    transition: transform 0.36s cubic-bezier(0.22, 1, 0.36, 1), inline-size 0.36s cubic-bezier(0.22, 1, 0.36, 1), opacity 0.2s ease;
  }

  a {
    position: relative;
    z-index: 1;
    font-size: 13px;
    font-weight: 500;
    color: var(--ink-muted);
    text-decoration: none;
    padding: 6px 11px;
    border-radius: 999px;
    transition: color 0.2s ease;
    white-space: nowrap;

    &:hover {
      color: var(--ink);
    }

    &.active {
      color: var(--accent);
      font-weight: 600;
    }
  }
}

.home-nav-search {
  width: 170px;
  flex-shrink: 0;
  .nav-search-input {
    :deep(.el-input__wrapper) {
      background: var(--bg);
      border-radius: 999px;
      border: 1px solid var(--line);
      box-shadow: none;
      color: var(--ink);
      padding-left: 10px;
      height: 34px;

      &:hover, &.is-focus {
        background: var(--surface);
        border-color: var(--accent-line);
      }
    }
    :deep(.el-input__inner) {
      color: var(--ink);
      font-size: 12.5px;
      &::placeholder {
        color: var(--ink-soft);
      }
    }
    :deep(.el-icon) {
      color: var(--ink-soft);
    }
  }
}

.home-nav-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}

.nav-icon-btn {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 34px;
  height: 34px;
  border-radius: 999px;
  color: var(--ink-muted);
  background: transparent;
  border: 1px solid transparent;
  cursor: pointer;
  line-height: 1;
  transition: background-color 0.2s ease, color 0.2s ease, border-color 0.2s ease;

  :deep(.badge),
  :deep(.el-badge) {
    display: inline-flex;
    align-items: center;
    justify-content: center;
    line-height: 1;
  }

  :deep(.el-icon) {
    display: inline-flex;
    align-items: center;
    justify-content: center;
    line-height: 1;
  }

  :deep(.el-badge__content.is-fixed) {
    top: 0;
    right: 2px;
    transform: translateY(-45%) translateX(55%);
  }

  &:hover {
    background: var(--surface-2);
    color: var(--ink);
    border-color: var(--line);
  }
}

.home-login-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  padding: 8px 18px;
  border-radius: 8px;
  background: #1D232A;
  color: #ffffff;
  font-size: 13.5px;
  font-weight: 600;
  text-decoration: none;
  box-shadow: 0 2px 6px rgba(15, 23, 42, 0.12);
  transition: all 0.2s;

  &:hover {
    background: #242C34;
    box-shadow: 0 4px 12px rgba(15, 23, 42, 0.18);
    transform: translateY(-1px);
  }
}

.home-user-menu {
  position: relative;
}

.home-user-avatar-btn {
  display: flex;
  align-items: center;
  justify-content: center;
  background: transparent;
  border: none;
  padding: 0;
  cursor: pointer;
}

.home-user-avatar {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 36px;
  border-radius: 50%;
  font-size: 14px;
  font-weight: 600;
  color: #fff;
  background: var(--accent);
  border: 2px solid var(--surface);
  overflow: hidden;
  box-shadow: 0 2px 8px rgba(36, 91, 99, 0.22);

  .avatar-img {
    width: 100%;
    height: 100%;
    object-fit: cover;
  }
}

.home-user-avatar-lg {
  width: 42px;
  height: 42px;
  font-size: 16px;
  flex-shrink: 0;
}

.home-user-dropdown-head {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 14px 16px;
}

.home-user-info {
  min-width: 0;
  .home-user-name {
    font-size: 14px;
    font-weight: 700;
    color: var(--ink);
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
  }
  .home-user-role {
    font-size: 11px;
    color: var(--slate);
    margin-top: 2px;
  }
}

.home-user-dropdown-divider {
  height: 1px;
  background: var(--line);
  margin: 4px 0;
}

.home-btn-login {
  font-size: 13px;
  font-weight: 600;
  color: #F8F7F3;
  background: var(--ink);
  border: 1px solid var(--ink);
  padding: 7px 16px;
  border-radius: 999px;
  text-decoration: none;
  transition: transform 0.2s cubic-bezier(0.22, 1, 0.36, 1), background-color 0.2s ease;
  white-space: nowrap;

  &:hover {
    background: var(--accent);
    border-color: var(--accent);
    color: #F8F7F3;
    transform: translateY(-1px);
  }
}

@media (max-width: 1200px) {
  .home-menu a {
    padding: 6px 8px;
    font-size: 12.5px;
  }
  .home-nav-search {
    width: 136px;
  }
}

@media (max-width: 1024px) {
  .home-menu {
    gap: 2px;
    overflow-x: auto;
    scrollbar-width: none;
  }
  .home-menu::-webkit-scrollbar {
    display: none;
  }
  .home-nav-search {
    display: none;
  }
}
</style>
