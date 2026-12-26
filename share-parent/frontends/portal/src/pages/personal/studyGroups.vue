<template>
  <div class="hub-page">
    <div class="hub-head">
      <div>
        <h2>学习小组与同赛道互面</h2>
        <p>结伴打卡对抗拖延，按技术赛道组队冲刺 2026 面试与项目复盘</p>
      </div>
      <el-button type="primary" @click="showCreate = true">+ 发起新小组</el-button>
    </div>

    <div class="group-grid">
      <div v-for="g in groups" :key="g.id" class="group-card">
        <div class="g-top">
          <el-tag size="small" effect="plain">{{ g.track }}</el-tag>
          <span class="g-members">{{ g.memberCount }} 人在学</span>
        </div>
        <h3>{{ g.name }}</h3>
        <p>{{ g.description }}</p>
        <div class="g-foot">
          <span v-if="g.joined" class="streak">连续打卡 <b>{{ g.streakDays || 0 }}</b> 天</span>
          <span v-else class="streak muted">发起人：{{ g.ownerName }}</span>
          <div class="g-btns">
            <el-button v-if="!g.joined" size="small" type="primary" plain @click="handleJoin(g.id)">加入小组</el-button>
            <el-button v-else size="small" :type="g.checkedToday ? 'success' : 'primary'" :disabled="g.checkedToday" @click="handleCheckin(g.id)">
              {{ g.checkedToday ? '今日已打卡' : '立即打卡' }}
            </el-button>
          </div>
        </div>
      </div>
    </div>

    <el-dialog v-model="showCreate" title="创建学习小组" width="460px">
      <el-form label-width="84px">
        <el-form-item label="小组名称"><el-input v-model="form.name" placeholder="如：Go 云原生秋招组" /></el-form-item>
        <el-form-item label="赛道方向"><el-input v-model="form.track" placeholder="Java 后端 / 前端工程 / AI..." /></el-form-item>
        <el-form-item label="小组简介"><el-input v-model="form.description" type="textarea" :rows="3" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showCreate = false">取消</el-button>
        <el-button type="primary" @click="submitCreate">创建</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, onMounted } from 'vue';
import { ElMessage } from 'element-plus';
import { getStudyGroups, createStudyGroup, joinStudyGroup, checkinStudyGroup } from '@/api/growth.js';

const groups = ref([]);
const showCreate = ref(false);
const form = ref({ name: '', track: 'Java 后端', description: '' });

const load = async () => {
  const res = await getStudyGroups();
  if (res?.code === 200) groups.value = res.data || [];
};

const handleJoin = async (id) => {
  const res = await joinStudyGroup(id);
  ElMessage.success(res?.msg || '已加入');
  await load();
};

const handleCheckin = async (id) => {
  const res = await checkinStudyGroup(id, '今日完成刷题与课程复习');
  ElMessage.success(res?.msg || '打卡成功');
  await load();
};

const submitCreate = async () => {
  await createStudyGroup(form.value);
  ElMessage.success('学习小组已创建');
  showCreate.value = false;
  form.value = { name: '', track: 'Java 后端', description: '' };
  await load();
};

onMounted(load);
</script>

<style scoped lang="scss">
.hub-page { padding: 24px; background: #fcfcfa; border-radius: 16px; border: 1px solid #e4e2dc; }
.hub-head { display: flex; justify-content: space-between; align-items: flex-start; gap: 16px; margin-bottom: 18px;
  h2 { margin: 0 0 6px; font-size: 20px; color: #1d232a; }
  p { margin: 0; font-size: 13px; color: #64707c; }
}
.group-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 14px; }
.group-card { background: #f4f3ef; border: 1px solid #e5e2d9; border-radius: 14px; padding: 18px;
  .g-top { display: flex; justify-content: space-between; align-items: center; margin-bottom: 10px; }
  .g-members { font-size: 12px; color: #64707c; }
  h3 { margin: 0 0 6px; font-size: 16px; color: #1d232a; }
  p { margin: 0 0 14px; font-size: 13px; color: #5c6670; line-height: 1.6; min-height: 40px; }
  .g-foot { display: flex; justify-content: space-between; align-items: center; }
  .streak { font-size: 12px; color: #2e7d5b; &.muted { color: #7e8891; } b { font-size: 14px; } }
}
@media (max-width: 768px) { .group-grid { grid-template-columns: 1fr; } }
</style>
