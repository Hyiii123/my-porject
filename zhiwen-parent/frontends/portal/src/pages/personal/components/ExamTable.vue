<!-- 我的考试 - 列表表格  -->
<template>
  <div class="classCards fx-1">
    <el-table class="table" :data="data" style="">
      <el-table-column prop="courseName" center label="课程">
        <template #default="scope">
          <div>{{scope.row.courseName || scope.row.examName || '未关联课程'}}</div>
        </template>
      </el-table-column>
      <el-table-column center prop="sectionName" label="考试名称" align="center" min-width="160">
        <template #default="scope">
          <span>{{ scope.row.sectionName || scope.row.examName || '阶段测试' }}</span>
        </template>
      </el-table-column>
      <el-table-column prop="commitTime" align="center" label="考试时间" width="180" >
        <template #default="scope">
          <span>{{scope.row.commitTime || scope.row.submittedAt || scope.row.startedAt || '--'}}</span>
        </template>
      </el-table-column>
      <el-table-column prop="commitTime" align="center" label="类型" width="100" >
        <template #default="scope">
          <span>{{scope.row.type == 0 ? '练习' : '考试'}}</span>
        </template>
      </el-table-column>
      <el-table-column prop="score" align="center" label="分数" width="60" >
        <template #default="scope">
          <span>{{scope.row.score || 0}}</span>
        </template>
      </el-table-column>
      <el-table-column label="操作" align="center" width="100">
        <template #default="scope">
          <div class="font-bt1" @click="() => $router.push({ name: 'myExamDetails', query: { id: scope.row.id } })">查看</div>
        </template>
      </el-table-column>
    </el-table>
  </div>
</template>
<script setup>

// 介绍父组件传来的标题
defineProps({
  data:{
    type: Array,
    default: []
  }
})  
</script>
<style lang="scss" scoped>
.classCards{
  margin-top: 20px;
  line-height: 30px;
  
  .table{
    border: 1px solid #E5E2D9;
    border-radius: 12px;
    overflow: hidden;
  }
  img{
    width: 236px;
    height: 132px;
    border-radius: 10px;
  }
  .info{
    line-height: 30px;
    font-size: 14px;
    .tit{
      font-size: 18px;
      font-weight: 600;
      color: var(--ink, #1D232A);
      line-height: 36px;
    }
  }
}
</style>
