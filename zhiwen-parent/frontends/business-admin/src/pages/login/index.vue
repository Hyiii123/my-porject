<template>
  <div class="login-container">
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
        <div class="logo-box">
          <span class="logo-text">智</span>
        </div>
        <h1 class="title">智问学伴 · <span class="accent">业务管理后台</span></h1>
        <p class="subtitle">高校产学研协同教育工程 · 统一权限管理系统</p>
      </div>

      <el-form
        ref="loginFormRef"
        :model="loginForm"
        :rules="loginRules"
        class="login-form"
        size="large"
      >
        <el-form-item prop="username">
          <el-input
            v-model="loginForm.username"
            placeholder="请输入管理员用户名/手机号"
            :prefix-icon="User"
            class="iaic-input"
            clearable
          />
        </el-form-item>

        <el-form-item prop="password">
          <el-input
            v-model="loginForm.password"
            type="password"
            placeholder="请输入密码"
            :prefix-icon="Lock"
            show-password
            class="iaic-input"
            @keyup.enter="handleLogin"
          />
        </el-form-item>

        <div class="form-options">
          <el-checkbox v-model="loginForm.remember">记住密码 (7天)</el-checkbox>
          <a class="forgot-link" @click="handleForgot">忘记密码？</a>
        </div>

        <el-form-item>
          <button
            type="button"
            class="iaic-login-btn"
            :disabled="loading"
            @click="handleLogin"
          >
            <span v-if="!loading">安全登录 ➔</span>
            <span v-else>正在验证管理员身份...</span>
          </button>
        </el-form-item>
      </el-form>
    </div>

    <!-- 底部版权信息 -->
    <div class="footer">
      <p>© {{ new Date().getFullYear() }} 智问学伴在线教育系统 · 业务管理后台 (Enterprise Edition)</p>
    </div>
  </div>
</template>

<script setup>
import { ref, reactive } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { User, Lock } from '@element-plus/icons-vue'
import { userLogins, getUserInfo } from '@/api/user'
import { useUserStore } from '@/store'

const router = useRouter()
const route = useRoute()
const loginFormRef = ref(null)
const loading = ref(false)
const userStore = useUserStore()

const loginForm = reactive({
  username: '',
  password: '',
  remember: false
})

const loginRules = {
  username: [
    { required: true, message: '请输入管理员账号', trigger: 'blur' }
  ],
  password: [
    { required: true, message: '请输入密码', trigger: 'blur' },
    { min: 6, message: '密码长度不能少于6位', trigger: 'blur' }
  ]
}

const handleLogin = async () => {
  const formEl = loginFormRef.value
  if (!formEl) return

  await formEl.validate(async (valid) => {
    if (!valid) return

    loading.value = true
    try {
      const response = await userLogins({
        username: loginForm.username.trim(),
        password: loginForm.password,
        rememberMe: loginForm.remember,
      })
      if (response.code !== 200 || !response.data) {
        throw new Error(response.msg || response.message || '用户名或密码错误')
      }
      const token = response.data?.access_token || response.data?.token || response.data
      await userStore.setToken(token)
      sessionStorage.setItem('token', token)

      const userResponse = await getUserInfo()
      if (userResponse.code === 200 && userResponse.data) {
        await userStore.setUserInfo(userResponse.data)
        sessionStorage.setItem('userInfo', JSON.stringify(userResponse.data))
      }
      ElMessage.success('登录成功！欢迎使用业务管理后台')
      const rawRedirect = route.query.redirect ? decodeURIComponent(route.query.redirect) : '/main/index'
      const target = (rawRedirect === '/login' || rawRedirect.startsWith('/login')) ? '/main/index' : rawRedirect
      router.push(target)
    } catch (error) {
      ElMessage.error(error.message || '登录失败，请检查账号密码')
    } finally {
      loading.value = false
    }
  })
}

const handleForgot = () => {
  ElMessage.info('请联系系统管理员或运维人员协助重置密码')
}
</script>

<style scoped lang="scss">
@keyframes scan {
  0% { transform: translateX(-100%); }
  100% { transform: translateX(100%); }
}

@keyframes pulseGlow {
  0%, 100% { opacity: 0.35; transform: translate(-50%, -50%) scale(1); }
  50% { opacity: 0.55; transform: translate(-50%, -50%) scale(1.08); }
}

@keyframes floatUp {
  0% { transform: translateY(0) scale(0.8); opacity: 0; }
  15% { opacity: 0.8; }
  85% { opacity: 0.6; }
  100% { transform: translateY(-500px) scale(1.2); opacity: 0; }
}

@keyframes shine {
  0% { left: -75%; }
  100% { left: 125%; }
}

.login-container {
  min-height: 100vh;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  position: relative;
  overflow: hidden;
  padding: 32px 16px;
  background: var(--bg);
  font-family: var(--display);
}

.login-card {
  position: relative;
  width: 440px;
  max-width: 100%;
  background: var(--surface);
  border-radius: 22px;
  border: 1px solid var(--line-strong);
  padding: 40px 36px 32px;
  box-shadow: inset 0 1px 0 var(--specular), 0 18px 42px -18px rgba(24, 28, 32, 0.14);
  z-index: 2;
  animation: admin-login-rise 0.55s cubic-bezier(0.22, 1, 0.36, 1) both;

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

@keyframes admin-login-rise {
  from { opacity: 0; transform: translate3d(0, 14px, 0); }
  to { opacity: 1; transform: translate3d(0, 0, 0); }
}

.login-header {
  text-align: center;
  margin-bottom: 24px;
}

.logo-box {
  width: 50px;
  height: 50px;
  background: var(--accent);
  border-radius: 999px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  margin-bottom: 14px;
  box-shadow: 0 6px 16px rgba(36, 91, 99, 0.24);
}

.logo-text {
  color: #F8F7F3;
  font-size: 24px;
  font-weight: 800;
  font-family: var(--display);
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

.login-form {
  margin-top: 20px;
}

.iaic-input {
  :deep(.el-input__wrapper) {
    border-radius: 10px;
    border: 1px solid var(--line);
    background: var(--bg);
    box-shadow: none;
    transition: border-color 0.2s ease, background-color 0.2s ease, box-shadow 0.2s ease;

    &:hover, &.is-focus {
      background: var(--surface);
      border-color: var(--accent);
      box-shadow: 0 0 0 3px var(--accent-soft);
    }
  }
}

.form-options {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 22px;
  font-size: 13px;
}

.forgot-link {
  color: var(--accent);
  cursor: pointer;
  font-size: 13px;
  transition: color 0.2s;

  &:hover {
    color: var(--accent-hover);
  }
}

.iaic-login-btn {
  width: 100%;
  height: 44px;
  border-radius: 999px;
  font-size: 14.5px;
  font-weight: 600;
  color: #F8F7F3;
  background: var(--accent);
  border: 1px solid var(--accent);
  cursor: pointer;
  box-shadow: 0 6px 18px -6px rgba(36, 91, 99, 0.45);
  transition: transform 0.22s cubic-bezier(0.22, 1, 0.36, 1), background-color 0.2s ease, box-shadow 0.2s ease;

  &:hover {
    background: var(--accent-hover);
    border-color: var(--accent-hover);
    transform: translateY(-1px);
    box-shadow: 0 10px 22px -6px rgba(36, 91, 99, 0.5);
  }

  &:disabled {
    cursor: not-allowed;
    transform: none;
    background: #8C959E;
    border-color: #8C959E;
    box-shadow: none;
  }
}

.footer {
  margin-top: 32px;
  color: var(--ink-soft);
  font-size: 12px;
  text-align: center;
  font-family: var(--mono);
  position: relative;
  z-index: 2;
}

@media (max-width: 480px) {
  .login-card {
    padding: 28px 20px;
  }
}
</style>
