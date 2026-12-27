<!-- 我的收藏 -->
<template>
  <div class="collect-page">
    <div class="collect-head">
      <div>
        <h2>我的收藏</h2>
        <p>集中管理您收藏的精品课程、高频题解与技术专栏</p>
      </div>
      <el-button type="primary" round @click="$router.push('/classList/index')">去发现课程</el-button>
    </div>
    <div class="collect-empty">
      <el-empty description="暂未收藏内容，去课程中心或面试题库挑选感兴趣的学习资料吧" />
    </div>
  </div>
</template>
<script setup>
</script>
<style scoped lang="scss">
.collect-page {
  padding: 24px 28px;
  background: var(--surface, #FCFCFA);
  border: 1px solid #E2DFD6;
  border-radius: 16px;
  box-shadow: var(--shadow);
}
.collect-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16px;
  padding-bottom: 16px;
  margin-bottom: 18px;
  border-bottom: 1px solid #EAE7DF;
  h2 { margin: 0 0 6px; font-size: 20px; font-weight: 700; color: #1D232A; }
  p { margin: 0; font-size: 13px; color: #5B6470; }
}
.collect-empty {
  padding: 40px 20px;
  background: #F4F3EF;
  border: 1px dashed #DCD8CD;
  border-radius: 12px;
}
</style>
