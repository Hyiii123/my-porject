<!-- 登录页面 - 1:1 逆向 IAIC 科技蓝视觉规范 -->
<template>
  <div class="login-page">
    <!-- 宣纸柔白微点阵背景 -->
    <div class="ambient-layer" aria-hidden="true">
      <div class="ambient-grid"></div>
      <div class="ambient-glow"></div>
    </div>

    <!-- 登录主卡片 -->
    <div class="login-card">
      <div class="corner c1"></div>
      <div class="corner c2"></div>

      <div class="login-header">
        <div class="login-logo">
          <div class="login-logo-icon">智</div>
        </div>
        <h1 class="title">智问学伴 · <span class="accent">学习者登录</span></h1>
        <p class="subtitle">AI 产学研协同导学平台 · 持续赋能每一位求知者</p>
      </div>

      <!-- IAIC 胶囊切换器 -->
      <div class="login-tabs">
        <button
          :class="['tab-pill', { active: act === 'pass' }]"
          @click="changeLoginType('pass')"
        >
          账号密码登录
        </button>
        <button
          :class="['tab-pill', { active: act === 'phone' || act === 'email' }]"
          @click="changeLoginType('email')"
        >
          QQ邮箱验证码
        </button>
      </div>

      <!-- 用户名密码登录 -->
      <LoginPass v-if="act === 'pass'" @goHandle="goHandle"></LoginPass>

      <!-- 邮箱验证码登录 -->
      <LoginPhone v-if="act === 'phone' || act === 'email'" @goHandle="goHandle"></LoginPhone>

      <!-- 注册 -->
      <Register v-if="act === 'register'" @goHandle="goHandle"></Register>
    </div>

    <!-- 底部版权信息 -->
    <div class="login-footer">
      <p>© {{ new Date().getFullYear() }} 智问学伴 在线教育系统 · 产学研协同教育工程</p>
    </div>
  </div>
</template>

<script setup>
import { ref, watchEffect } from 'vue';
import { useRoute } from 'vue-router';
import LoginPass from './components/LoginPass.vue';
import LoginPhone from './components/LoginPhone.vue';
import Register from './components/Register.vue';

const route = useRoute();

// 选中的登录方式
const act = ref('pass');

// 切换登录方式
const changeLoginType = (type) => {
  act.value = type;
};

// 去注册/去登录
const goHandle = (val) => {
  act.value = val;
};

// 监听路由参数
watchEffect(() => {
  if (route.query.md) {
    goHandle(route.query.md);
  }
});
</script>

<style lang="scss" scoped>
.login-page {
  min-height: 100vh;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  position: relative;
  overflow: hidden;
  padding: 32px 16px;
  background: var(--bg);
}

.login-card {
  position: relative;
  width: 440px;
  max-width: 100%;
  background: var(--surface);
  border: 1px solid var(--line-strong);
  border-radius: 22px;
  padding: 40px 36px 32px;
  box-shadow: inset 0 1px 0 var(--specular), 0 18px 42px -18px rgba(24, 28, 32, 0.14);
  z-index: 2;
  animation: login-rise 0.55s cubic-bezier(0.22, 1, 0.36, 1) both;

  .corner {
    position: absolute;
    width: 14px;
    height: 14px;
    border: 1.5px solid var(--accent-line);
    opacity: 0.9;
    pointer-events: none;

    &.c1 { top: 14px; left: 14px; border-right: none; border-bottom: none; border-top-left-radius: 6px; }
    &.c2 { bottom: 14px; right: 14px; border-left: none; border-top: none; border-bottom-right-radius: 6px; }
  }
}

@keyframes login-rise {
  from { opacity: 0; transform: translate3d(0, 14px, 0); }
  to { opacity: 1; transform: translate3d(0, 0, 0); }
}

.login-header {
  text-align: center;
  margin-bottom: 24px;
}

.login-logo {
  display: inline-flex;
  margin-bottom: 12px;
}

.login-logo-icon {
  width: 50px;
  height: 50px;
  background: var(--accent);
  border-radius: 999px;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #F8F7F3;
  font-family: var(--display);
  font-size: 24px;
  font-weight: 800;
  box-shadow: 0 6px 16px rgba(36, 91, 99, 0.24);
}

.title {
  font-size: 21px;
  font-weight: 700;
  color: var(--ink);
  margin: 0 0 6px 0;
  letter-spacing: -0.02em;

  .accent {
    color: var(--accent);
  }
}

.subtitle {
  font-size: 13px;
  color: var(--ink-muted);
  margin: 0;
}

.login-tabs {
  display: flex;
  background: var(--surface-2);
  border-radius: 999px;
  padding: 4px;
  margin-bottom: 24px;
  border: 1px solid var(--line);
}

.tab-pill {
  flex: 1;
  background: transparent;
  border: none;
  padding: 8px 12px;
  font-size: 13.5px;
  font-weight: 600;
  color: var(--ink-muted);
  border-radius: 999px;
  cursor: pointer;
  transition: background-color 0.22s ease, color 0.22s ease, box-shadow 0.22s ease;

  &:hover {
    color: var(--ink);
  }

  &.active {
    background: var(--surface);
    color: var(--accent);
    box-shadow: 0 2px 8px rgba(24, 28, 32, 0.08);
  }
}

.login-footer {
  margin-top: 28px;
  color: var(--ink-soft);
  font-size: 12px;
  text-align: center;
  position: relative;
  z-index: 2;
  font-family: var(--mono);
}

@media (max-width: 480px) {
  .login-card {
    padding: 28px 20px;
  }
}
</style>
