<template>
  <div class="verify-page">
    <div class="verify-card" v-if="cert">
      <div class="v-seal">智问学伴 · 官方防伪核验</div>
      <h1>{{ cert.title }}</h1>
      <p class="v-holder">兹证明学员 <b>{{ cert.holderName }}</b> 完成相关课程与能力测评考核，特发此证。</p>
      <div class="v-meta">
        <div><span>证书编号</span><code>{{ cert.certNo }}</code></div>
        <div><span>签发时间</span><b>{{ cert.issuedAt }}</b></div>
        <div><span>核验状态</span><el-tag type="success">真实有效</el-tag></div>
      </div>
      <div class="v-metrics" v-if="metrics">
        <div><strong>{{ metrics.completedCourses || 0 }}</strong><span>结业课程</span></div>
        <div><strong>{{ metrics.examPassed || 0 }}</strong><span>通过测验</span></div>
        <div><strong>{{ metrics.notesCount || 0 }}</strong><span>产出笔记</span></div>
      </div>
      <p class="v-summary">{{ cert.summary }}</p>
    </div>
    <div class="verify-card empty" v-else-if="loaded">
      <h2>未找到对应证书</h2>
      <p>编号 <code>{{ route.params.certNo }}</code> 不存在或已撤销，请核对后重试。</p>
    </div>
  </div>
</template>

<script setup>
import { ref, computed, onMounted } from 'vue';
import { useRoute } from 'vue-router';
import { verifyCertificate } from '@/api/growth.js';

const route = useRoute();
const cert = ref(null);
const loaded = ref(false);
const metrics = computed(() => {
  try { return JSON.parse(cert.value?.metricsJson || '{}'); } catch { return {}; }
});

onMounted(async () => {
  try {
    const res = await verifyCertificate(String(route.params.certNo || ''));
    if (res?.code === 200) cert.value = res.data;
  } finally { loaded.value = true; }
});
</script>

<style scoped lang="scss">
.verify-page { min-height: 75vh; display: flex; align-items: center; justify-content: center; padding: 110px 24px 60px; background: #f4f3ef; }
.verify-card { max-width: 680px; width: 100%; background: #fcfcfa; border: 2px solid #245b63; border-radius: 20px; padding: 40px; text-align: center; box-shadow: 0 18px 40px rgba(36, 91, 99, 0.08);
  .v-seal { font-size: 12px; letter-spacing: 0.14em; color: #245b63; font-weight: 700; margin-bottom: 14px; }
  h1 { margin: 0 0 12px; font-size: 26px; color: #1d232a; }
  .v-holder { font-size: 15px; color: #4c5762; margin-bottom: 24px; }
}
.v-meta { display: grid; grid-template-columns: repeat(3, 1fr); gap: 12px; background: #f4f3ef; border-radius: 12px; padding: 14px; margin-bottom: 20px;
  span { display: block; font-size: 11px; color: #717d88; margin-bottom: 4px; }
  code { color: #245b63; font-weight: 700; }
}
.v-metrics { display: flex; justify-content: center; gap: 36px; margin-bottom: 20px;
  strong { display: block; font-size: 26px; color: #2e7d5b; }
  span { font-size: 12px; color: #64707c; }
}
.v-summary { font-size: 13px; color: #64707c; margin: 0; }
</style>
