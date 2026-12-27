<!-- table切换头部 -->
<template>
  <div class="tableSwitchBar">
    <span :class="{title:true, act:actId == item.id, 'font-bt2':actId != item.id}" @click="checkHandle(item.id)" v-for="(item, index) in data" :key="index">
      {{item.name}}
    </span>
  </div>
</template>
<script setup>
import { ref, onMounted } from 'vue';
// 接收父组件数据
const props = defineProps({
  data:{
    type: Array,
    default: []
  }
})
// 定义emits
const emit = defineEmits(['changeTable'])

const actId = ref();

onMounted(() => {
  // 默认选项
  actId.value = props.data[0].id
})
// // 点击切换效果
const checkHandle = (id) => {
  actId.value = id
  emit('changeTable', id)
}

</script>
<style lang="scss" scoped>
.tableSwitchBar{
    display: inline-flex;
    align-items: center;
    gap: 4px;
    padding: 4px;
    background: var(--bg, #F4F3EF);
    border: 1px solid #E5E2D9;
    border-radius: 999px;

    .title{
      display: inline-flex;
      align-items: center;
      justify-content: center;
      font-size: 13px;
      min-width: 82px;
      padding: 6px 16px;
      margin-right: 0;
      font-weight: 500;
      color: var(--ink-muted, #5B6470);
      border-radius: 999px;
      text-align: center;
      cursor: pointer;
      transition: all 0.2s ease;

      &:hover:not(.act) {
        color: var(--ink, #1D232A);
      }
    }
    .act{
      font-weight: 600;
      position: relative;
      background-color: var(--accent, #245B63);
      color: #FCFCFA;
      box-shadow: 0 2px 8px rgba(36, 91, 99, 0.22);
    }
  }
</style>
