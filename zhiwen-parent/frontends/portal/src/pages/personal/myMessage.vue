<!-- 个人中心 - 消息与督学提醒中心 -->
<template>
  <div class="msg-page">
    <div class="msg-head">
      <div>
        <h2>消息与复习提醒</h2>
        <p>实时汇总艾宾浩斯记忆衰减提醒、班主任督学通知与系统动态（未读 {{ unreadCount }} 条）</p>
      </div>
      <div class="msg-actions">
        <el-button @click="handleRemindNow" :loading="generating">生成今日复习提醒</el-button>
        <el-button type="primary" :disabled="unreadCount === 0" @click="handleReadAll">全部标为已读</el-button>
      </div>
    </div>

    <div v-if="list.length === 0" class="msg-empty">
      <p>暂无站内通知，点击「生成今日复习提醒」可即刻检查待巩固考点。</p>
    </div>

    <div v-for="n in list" :key="n.id" class="msg-card" :class="{ unread: n.isRead === 0 }">
      <div class="msg-top">
        <el-tag size="small" :type="n.category === 'nudge' ? 'warning' : n.category === 'review' ? 'success' : 'info'">
          {{ catLabel(n.category) }}
        </el-tag>
        <strong class="msg-title">{{ n.title }}</strong>
        <span class="msg-time">{{ n.createTime }}</span>
      </div>
      <p class="msg-content">{{ n.content }}</p>
      <div class="msg-foot">
        <el-button v-if="n.linkPath" size="small" type="primary" plain @click="goLink(n)">前往处理</el-button>
        <el-button v-if="n.isRead === 0" size="small" link @click="readOne(n.id)">标为已读</el-button>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, onMounted } from 'vue';
import { useRouter } from 'vue-router';
import { ElMessage } from 'element-plus';
import { getNotifications, markNotificationRead, markAllNotificationsRead, triggerReviewReminder } from '@/api/growth.js';

const router = useRouter();
const list = ref([]);
const unreadCount = ref(0);
const generating = ref(false);

const catLabel = (c) => ({ review: '复习提醒', nudge: '督学通知', interview: '面试提醒', system: '系统通知' }[c] || c);

const load = async () => {
  const res = await getNotifications(50);
  if (res?.code === 200) {
    list.value = res.data?.list || [];
    unreadCount.value = res.data?.unreadCount || 0;
  }
};

const readOne = async (id) => {
  await markNotificationRead(id);
  await load();
};

const handleReadAll = async () => {
  await markAllNotificationsRead();
  ElMessage.success('已全部标为已读');
  await load();
};

const handleRemindNow = async () => {
  generating.value = true;
  try {
    const res = await triggerReviewReminder();
    ElMessage.success(res?.msg || '提醒已生成');
    await load();
  } finally { generating.value = false; }
};

const goLink = async (n) => {
  if (n.isRead === 0) await markNotificationRead(n.id);
  router.push(n.linkPath);
};

onMounted(load);
</script>

<style scoped lang="scss">
.msg-page { padding: 24px; background: #fcfcfa; border-radius: 16px; border: 1px solid #e4e2dc; }
.msg-head { display: flex; justify-content: space-between; align-items: flex-start; gap: 16px; flex-wrap: wrap; margin-bottom: 18px;
  h2 { margin: 0 0 6px; font-size: 20px; color: #1d232a; }
  p { margin: 0; font-size: 13px; color: #64707c; }
}
.msg-actions { display: flex; gap: 8px; }
.msg-empty { padding: 48px 20px; text-align: center; color: #64707c; background: #f4f3ef; border-radius: 12px; }
.msg-card { background: #f4f3ef; border: 1px solid #e5e2d9; border-radius: 12px; padding: 14px 16px; margin-bottom: 10px;
  &.unread { background: #f1f7f6; border-color: #245b63; }
  .msg-top { display: flex; align-items: center; gap: 10px; margin-bottom: 6px; }
  .msg-title { font-size: 14px; color: #1d232a; }
  .msg-time { margin-left: auto; font-size: 12px; color: #7e8891; }
  .msg-content { margin: 0 0 10px; font-size: 13px; color: #4c5762; line-height: 1.65; }
  .msg-foot { display: flex; gap: 8px; align-items: center; }
}
</style>
