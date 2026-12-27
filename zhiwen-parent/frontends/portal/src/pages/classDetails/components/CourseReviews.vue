<template>
  <div class="rev-box">
    <div class="rev-head">
      <div class="rev-score">
        <strong>{{ avgRating.toFixed(1) }}</strong>
        <el-rate :model-value="avgRating" disabled allow-half size="small" />
        <span>共 {{ total }} 条真实评价</span>
      </div>
      <el-button type="primary" size="small" @click="showForm = !showForm">{{ showForm ? '收起' : '写评价' }}</el-button>
    </div>

    <div v-if="showForm" class="rev-form">
      <div style="margin-bottom:8px;display:flex;align-items:center;gap:8px;">
        <span style="font-size:13px;color:#5c6670;">评分：</span>
        <el-rate v-model="rating" />
      </div>
      <el-input v-model="content" type="textarea" :rows="3" maxlength="500" show-word-limit placeholder="分享你对课程内容、难度与实战价值的真实感受..." />
      <div style="margin-top:8px;text-align:right;">
        <el-button type="primary" size="small" :loading="submitting" @click="submit">发布评价</el-button>
      </div>
    </div>

    <div v-if="list.length === 0" class="rev-empty">暂无学员评价，快来发表第一条真实口碑吧。</div>
    <div v-for="r in list" :key="r.id" class="rev-item">
      <div class="ri-top">
        <b>{{ r.nickname }}</b>
        <el-rate :model-value="r.rating" disabled size="small" />
        <span class="ri-time">{{ r.createTime }}</span>
      </div>
      <p>{{ r.content }}</p>
    </div>
  </div>
</template>

<script setup>
import { ref, watch } from 'vue';
import { ElMessage } from 'element-plus';
import { getCourseReviews, submitCourseReview } from '@/api/growth.js';

const props = defineProps({ courseId: { type: [Number, String], required: true } });
const list = ref([]);
const total = ref(0);
const avgRating = ref(0);
const showForm = ref(false);
const rating = ref(5);
const content = ref('');
const submitting = ref(false);

const load = async () => {
  if (!props.courseId) return;
  const res = await getCourseReviews(props.courseId);
  if (res?.code === 200) {
    list.value = res.data?.list || [];
    total.value = res.data?.total || 0;
    avgRating.value = Number(res.data?.avgRating || 0);
  }
};

const submit = async () => {
  if (!sessionStorage.getItem('token')) { ElMessage.warning('请先登录后评价'); return; }
  if (!content.value.trim()) { ElMessage.warning('请输入评价内容'); return; }
  submitting.value = true;
  try {
    const res = await submitCourseReview({ courseId: props.courseId, rating: rating.value, content: content.value.trim() });
    if (res?.code === 200) {
      ElMessage.success(res.msg || '评价已提交');
      content.value = '';
      showForm.value = false;
      await load();
    }
  } finally { submitting.value = false; }
};

watch(() => props.courseId, load, { immediate: true });
</script>

<style scoped lang="scss">
.rev-box { padding: 8px 0; }
.rev-head { display: flex; justify-content: space-between; align-items: center; background: #f4f3ef; padding: 14px 16px; border-radius: 12px; margin-bottom: 14px; }
.rev-score { display: flex; align-items: center; gap: 10px; strong { font-size: 26px; color: #245b63; } span { font-size: 12px; color: #64707c; } }
.rev-form { background: #fcfcfa; border: 1px solid #d5e0de; border-radius: 12px; padding: 14px; margin-bottom: 14px; }
.rev-empty { color: #7e8891; font-size: 13px; padding: 20px 0; text-align: center; }
.rev-item { border-bottom: 1px solid #e7e5df; padding: 12px 0;
  .ri-top { display: flex; align-items: center; gap: 10px; margin-bottom: 6px; font-size: 13px; .ri-time { margin-left: auto; font-size: 12px; color: #8c959e; } }
  p { margin: 0; font-size: 13px; color: #2f3841; line-height: 1.65; }
}
</style>
