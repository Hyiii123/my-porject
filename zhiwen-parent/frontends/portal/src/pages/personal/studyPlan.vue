<template>
  <div class="hub-page">
    <div class="hub-head">
      <div>
        <h2>备考计划、成长周报与认证证书</h2>
        <p>倒排目标 Offer 日期，自动汇总近 7 天真实学习投入，签发可公开核验的能力数字证书</p>
      </div>
      <el-button type="primary" :loading="issuing" @click="handleIssueCert">签发综合能力认证卡</el-button>
    </div>

    <div class="weekly-grid">
      <div class="wk-card"><span>近 7 天学习时长</span><strong>{{ weekly.learnMinutes || 0 }} <small>分钟</small></strong></div>
      <div class="wk-card"><span>活跃课程</span><strong>{{ weekly.activeCourses || 0 }} <small>门</small></strong></div>
      <div class="wk-card"><span>完成测验</span><strong>{{ weekly.examsTaken || 0 }} <small>场</small></strong></div>
      <div class="wk-card"><span>小组打卡</span><strong>{{ weekly.checkins || 0 }} <small>次</small></strong></div>
      <div class="wk-card"><span>产出笔记</span><strong>{{ weekly.notesWritten || 0 }} <small>篇</small></strong></div>
    </div>

    <div class="two-col">
      <div class="panel">
        <h3>目标 Offer 倒排计划</h3>
        <el-form label-width="108px">
          <el-form-item label="目标岗位"><el-input v-model="plan.targetRole" placeholder="如：Java 后端开发" /></el-form-item>
          <el-form-item label="目标 Offer 日期"><el-date-picker v-model="plan.targetOfferDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" /></el-form-item>
          <el-form-item label="每日学习分钟"><el-input-number v-model="plan.dailyMinutes" :min="15" :max="480" /></el-form-item>
          <el-form-item label="每日刷题量"><el-input-number v-model="plan.dailyQuestions" :min="1" :max="100" /></el-form-item>
          <el-form-item label="每周模拟面试"><el-input-number v-model="plan.weeklyInterviews" :min="1" :max="14" /></el-form-item>
          <el-form-item label="重点赛道"><el-input v-model="plan.focusTracks" placeholder="如：JVM,Redis,系统设计" /></el-form-item>
          <el-form-item>
            <el-button type="primary" @click="handleSavePlan">保存计划</el-button>
            <span v-if="daysLeft !== null" class="countdown">距目标日期剩 <b>{{ daysLeft }}</b> 天</span>
          </el-form-item>
        </el-form>
      </div>

      <div class="panel">
        <h3>我的电子认证证书</h3>
        <div v-if="certs.length === 0" class="empty">暂未签发证书，点击右上角即可基于你的真实学习记录生成防伪编号证书。</div>
        <div v-for="c in certs" :key="c.certNo" class="cert-card">
          <div class="cert-top">
            <span class="cert-title">{{ c.title }}</span>
            <el-tag size="small" type="success">有效</el-tag>
          </div>
          <div class="cert-no">核验编号：<code>{{ c.certNo }}</code> · {{ c.issuedAt }}</div>
          <div class="cert-actions">
            <el-button size="small" @click="$router.push(`/verify/${c.certNo}`)">查看核验页</el-button>
            <el-button size="small" @click="copyVerifyUrl(c.certNo)">复制核验链接</el-button>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, computed, onMounted } from 'vue';
import { ElMessage } from 'element-plus';
import { getStudyPlan, saveStudyPlan, getWeeklyReport, getMyCertificates, issueCertificate } from '@/api/growth.js';

const plan = ref({ targetRole: 'Java 后端开发', targetOfferDate: '', dailyMinutes: 90, dailyQuestions: 10, weeklyInterviews: 2, focusTracks: '' });
const weekly = ref({});
const certs = ref([]);
const issuing = ref(false);

const daysLeft = computed(() => {
  if (!plan.value.targetOfferDate) return null;
  const diff = Math.ceil((new Date(plan.value.targetOfferDate) - new Date()) / 86400000);
  return diff >= 0 ? diff : 0;
});

const load = async () => {
  const [p, w, c] = await Promise.all([getStudyPlan(), getWeeklyReport(), getMyCertificates()]);
  if (p?.code === 200 && p.data?.targetRole) plan.value = { ...plan.value, ...p.data };
  if (w?.code === 200) weekly.value = w.data || {};
  if (c?.code === 200) certs.value = c.data || [];
};

const handleSavePlan = async () => {
  await saveStudyPlan(plan.value);
  ElMessage.success('备考计划已保存');
};

const handleIssueCert = async () => {
  issuing.value = true;
  try {
    const res = await issueCertificate({ certType: 'skill_profile' });
    if (res?.code === 200) {
      ElMessage.success(`签发成功：${res.data.certNo}`);
      await load();
    }
  } finally { issuing.value = false; }
};

const copyVerifyUrl = (no) => {
  const url = `${window.location.origin}/#/verify/${no}`;
  navigator.clipboard?.writeText(url);
  ElMessage.success('核验链接已复制，可直接附在简历中');
};

onMounted(load);
</script>

<style scoped lang="scss">
.hub-page { padding: 24px; background: #fcfcfa; border-radius: 16px; border: 1px solid #e4e2dc; }
.hub-head { display: flex; justify-content: space-between; align-items: flex-start; gap: 16px; margin-bottom: 18px;
  h2 { margin: 0 0 6px; font-size: 20px; color: #1d232a; }
  p { margin: 0; font-size: 13px; color: #64707c; }
}
.weekly-grid { display: grid; grid-template-columns: repeat(5, minmax(0, 1fr)); gap: 10px; margin-bottom: 18px; }
.wk-card { background: #f4f3ef; border: 1px solid #e5e2d9; border-radius: 12px; padding: 14px;
  span { display: block; font-size: 12px; color: #64707c; margin-bottom: 6px; }
  strong { font-size: 22px; color: #245b63; small { font-size: 12px; font-weight: 400; color: #74808b; } }
}
.two-col { display: grid; grid-template-columns: 1fr 1fr; gap: 16px; }
.panel { background: #f4f3ef; border: 1px solid #e5e2d9; border-radius: 12px; padding: 18px;
  h3 { margin: 0 0 14px; font-size: 15px; color: #1d232a; }
}
.countdown { margin-left: 12px; font-size: 13px; color: #5c6670; b { color: #a96e24; } }
.cert-card { background: #FCFCFA; border: 1px solid #DCD9CE; border-radius: 10px; padding: 12px; margin-bottom: 10px;
  .cert-top { display: flex; justify-content: space-between; align-items: center; margin-bottom: 6px; }
  .cert-title { font-weight: 600; color: #1d232a; font-size: 14px; }
  .cert-no { font-size: 12px; color: #64707c; margin-bottom: 10px; code { color: #245b63; font-weight: 600; } }
  .cert-actions { display: flex; gap: 8px; }
}
.empty { font-size: 13px; color: #78828c; padding: 20px 0; }
@media (max-width: 900px) { .weekly-grid { grid-template-columns: repeat(2, 1fr); } .two-col { grid-template-columns: 1fr; } }
</style>
