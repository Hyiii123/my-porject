<!-- 个人中心 - 左侧导航  -->
<template>
  <aside class="LeftNav">
    <div class="nav-brand-cap">
      <span class="cap-dot"></span>
      <span class="cap-text">个人中心</span>
    </div>
    <div class="nav-links">
      <router-link class="nav-link fx-sb" :class="{'active': activeClass(item)}" v-for="item in personalRoute" :key="item.name || item.path" :to="item.path">
        <span class="nav-label">{{item.meta.title}}</span>
        <i class="iconfont" v-html="item.meta.icon"></i>
      </router-link>
    </div>
    <div class="nav-divider"></div>
    <a class="nav-link nav-logout fx-sb" @click="logout">
      <span class="nav-label">退出登录</span>
      <i class="iconfont">&#xe60c;</i>
    </a>
  </aside>
</template>
<script setup>
import { onMounted, ref, watchEffect, computed } from 'vue'
import {useRoute, useRouter} from 'vue-router'
import {userLogout} from "@/api/user"
import { useUserStore } from '@/store'
const store = useUserStore();
const route = useRoute()
const router = useRouter()
// 使用路由
const personalRoute = ref([])
const currentPath = ref('')

const activeClass = computed(() => item => {
  const active = item.meta?.active || item.path.split('/').filter(Boolean).at(-1)
  if (item.path.endsWith('/overview') && (currentPath.value === 'main' || currentPath.value === 'overview' || currentPath.value === '')) {
    return true
  }
  return active ? currentPath.value === active || currentPath.value.startsWith(`${active}/`) : false
})

const loadPersonalRoutes = () => {
  const personalMain = router.currentRoute.value.matched.find(item => item.name === 'personalMain')
  const basePath = personalMain?.path || '/personal/main'
  personalRoute.value = (personalMain?.children || [])
    .filter(item => item.meta && !item.meta.hidden && item.path)
    .map(item => ({
      ...item,
      path: `${basePath.replace(/\/$/, '')}/${item.path}`,
    }))
}

onMounted(() => {
  // 获取个人中心实际内容路由的子路由作为导航，避免取到 /personal 的外层 children。
  loadPersonalRoutes()
  // 获取当前的路由作为默认项
  currentPath.value = route.path.split('/').at(-1);
})
// 通过监听实现 更新当前页面状态
watchEffect(() => {
  loadPersonalRoutes()
  currentPath.value = route.path.split('/').at(-1);
})

// 退出登录
const logout = () => {
  userLogout().then(res => {
    if (res.code === 200) {
      store.logout();
      location.href = "/"
    }
  }).catch(err => console.log(err))
}

</script>
<style lang="scss" scoped>
.LeftNav{
  width: 196px;
  min-width: 196px;
  flex-shrink: 0;
  height: fit-content;
  background: var(--surface, #FCFCFA);
  border: 1px solid #E2DFD6;
  border-radius: 16px;
  box-shadow: var(--shadow);
  padding: 14px 10px 10px;
  margin-right: 20px;

  .nav-brand-cap {
    display: flex;
    align-items: center;
    gap: 8px;
    padding: 4px 12px 12px;
    margin-bottom: 6px;
    border-bottom: 1px solid #EAE7DF;

    .cap-dot {
      width: 7px;
      height: 7px;
      border-radius: 50%;
      background: var(--accent, #245B63);
      box-shadow: 0 0 0 3px rgba(36, 91, 99, 0.14);
    }

    .cap-text {
      font-size: 12.5px;
      font-weight: 700;
      letter-spacing: 0.04em;
      color: var(--ink-muted, #5B6470);
    }
  }

  .nav-links {
    display: flex;
    flex-direction: column;
    gap: 3px;
  }

  .nav-link {
    width: 100%;
    white-space: nowrap;
    padding: 9px 12px;
    border-radius: 10px;
    border: 1px solid transparent;
    font-size: 13.5px;
    font-weight: 500;
    line-height: 22px;
    color: var(--ink-muted, #5B6470);
    text-decoration: none;
    cursor: pointer;
    transition: background-color 0.18s ease, color 0.18s ease, border-color 0.18s ease;

    i {
      font-size: 18px;
      opacity: 0.72;
      transition: opacity 0.18s ease, color 0.18s ease;
    }

    &:hover {
      background: var(--bg, #F4F3EF);
      color: var(--ink, #1D232A);
      i {
        opacity: 1;
        color: var(--accent, #245B63);
      }
    }
  }

  .active {
    background: var(--accent-soft, rgba(36, 91, 99, 0.10));
    border-color: rgba(36, 91, 99, 0.18);
    color: var(--accent, #245B63);
    font-weight: 600;

    i {
      opacity: 1;
      color: var(--accent, #245B63);
    }
  }

  .nav-divider {
    height: 1px;
    background: #EAE7DF;
    margin: 10px 6px 8px;
  }

  .nav-logout {
    color: var(--ink-soft, #6C7582);
    &:hover {
      background: rgba(180, 65, 60, 0.08);
      color: #B4413C;
      i {
        color: #B4413C;
      }
    }
  }
}
</style>
