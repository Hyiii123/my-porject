<!-- 架构页面 - 宣纸柔白 × 深松石青 光学环境壳 -->
<template>
  <div class="layoutsWrapper">
    <div class="ambient-layer" aria-hidden="true">
      <div class="ambient-grid"></div>
      <div class="ambient-glow"></div>
    </div>
    <LeftSide></LeftSide>
    <div class="contain fx-1">
      <Header></Header>
      <div class="mainWrapper">
        <router-view v-slot="{ Component, route }">
          <transition name="page-rise" mode="out-in">
            <component :is="Component" :key="route.fullPath" />
          </transition>
        </router-view>
      </div>
    </div>
  </div>
</template>
<script setup>
import LeftSide from "./components/LeftSide.vue";
import Header from "./components/Header.vue";
</script>
<style lang="scss" scoped>
.layoutsWrapper {
  min-height: 100vh;
  display: flex;
  position: relative;
  background-color: var(--bg);

  .contain {
    position: relative;
    z-index: 1;
    padding-left: 226px;
    width: 100%;
    min-width: 0;
    overflow-x: hidden;
  }
  .mainWrapper {
    padding-top: 64px;
    padding-left: 24px;
    padding-right: 24px;
    padding-bottom: 32px;
    box-sizing: border-box;
  }
}
</style>
