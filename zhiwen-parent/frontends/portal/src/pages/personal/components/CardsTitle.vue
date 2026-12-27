<!-- 我的课程 - 标题  -->
<template>
  <div class="cardsTitle fx-sb">
    <div class="cards-title-main">
      <span class="title-accent-bar"></span>
      <span>{{ title }}</span>
    </div>
    <slot />
  </div>
</template>
<script setup>
defineProps({
  title:{
    type: String,
    default: '最近学习'
  }
})  
</script>
<style lang="scss" scoped>
.cardsTitle{
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-weight: 700;
  font-size: 19px;
  color: var(--ink, #1D232A);
  padding-bottom: 14px;
  border-bottom: 1px solid #EAE7DF;

  .cards-title-main {
    display: inline-flex;
    align-items: center;
    gap: 10px;
  }

  .title-accent-bar {
    width: 4px;
    height: 18px;
    border-radius: 999px;
    background: linear-gradient(180deg, #245B63 0%, #2E7D5B 100%);
    flex-shrink: 0;
  }
}
</style>
