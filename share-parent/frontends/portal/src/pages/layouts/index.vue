<!-- 架构页面 - 宣纸柔白 × 深松石青 光学环境壳 -->
<template>
  <div class="layoutsWrapper fx-fd-col">
    <div class="scroll-progress" aria-hidden="true"></div>
    <div class="ambient-layer" aria-hidden="true">
      <div class="ambient-grid"></div>
      <div class="ambient-glow"></div>
    </div>
    <Header></Header>
    <main class="fx-1 portal-main-stage">
      <router-view v-slot="{ Component, route }">
        <transition name="page-rise" mode="out-in">
          <component :is="Component" :key="route.fullPath" />
        </transition>
      </router-view>
    </main>
    <Footer></Footer>
  </div>
</template>
<script setup>
import Footer from '@/components/Footer.vue';
import Header from '@/components/Header.vue';
</script>
<style lang="scss" scoped>
.layoutsWrapper {
  min-height: 100vh;
  position: relative;
  background: transparent;
}
.portal-main-stage {
  position: relative;
  z-index: 1;
}
</style>
