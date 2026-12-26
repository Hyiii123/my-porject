<template>
  <div class="hub-page">
    <div class="hub-head">
      <div>
        <h2>会员权益与 AI 配额</h2>
        <p>实时查看今日 AI 调用余额，演示环境支持一键体验套餐扩容</p>
      </div>
      <el-tag :type="membership.active ? 'success' : 'info'" size="large">
        当前方案：{{ membership.active ? membership.detail?.planName : '基础自学版' }}
      </el-tag>
    </div>

    <div class="quota-grid">
      <div v-for="q in quotas" :key="q.quotaKey" class="quota-card">
        <div class="q-top">
          <span>{{ q.quotaLabel }}</span>
          <b>{{ q.used }} / {{ q.limit }}</b>
        </div>
        <el-progress :percentage="Math.min(100, Math.round((q.used / Math.max(1, q.limit)) * 100))" :stroke-width="8" color="#245b63" />
      </div>
    </div>

    <div class="plan-grid">
      <div v-for="p in plans" :key="p.code" class="plan-card" :class="{ featured: p.code === 'pro_month' }">
        <div class="p-badge">{{ p.badge }}</div>
        <h3>{{ p.name }}</h3>
        <div class="p-price">
          <span v-if="Number(p.priceAmount) === 0">免费</span>
          <span v-else>¥{{ Number(p.priceAmount).toFixed(0) }}<small> / {{ p.durationDays }}天</small></span>
        </div>
        <ul class="p-feats">
          <li v-for="(f, i) in parseFeatures(p.featuresJson)" :key="i">✓ {{ f }}</li>
        </ul>
        <el-button v-if="p.code !== 'free'" type="primary" style="width: 100%" @click="handleSubscribe(p.code)">演示环境立即开通</el-button>
        <el-button v-else disabled style="width: 100%">当前默认可用</el-button>
      </div>
    </div>
  </div>
</template>

<script setup>
import { ref, onMounted } from 'vue';
import { ElMessage } from 'element-plus';
import { getMyQuotas, getMembershipPlans, getMyMembership, subscribeMembership } from '@/api/growth.js';

const quotas = ref([]);
const plans = ref([]);
const membership = ref({ active: false });

const parseFeatures = (raw) => {
  try { return Array.isArray(raw) ? raw : JSON.parse(raw || '[]'); } catch { return []; }
};

const load = async () => {
  const [q, p, m] = await Promise.all([getMyQuotas(), getMembershipPlans(), getMyMembership()]);
  if (q?.code === 200) quotas.value = q.data || [];
  if (p?.code === 200) plans.value = p.data || [];
  if (m?.code === 200) membership.value = m.data || { active: false };
};

const handleSubscribe = async (planCode) => {
  const res = await subscribeMembership(planCode);
  if (res?.code === 200) {
    ElMessage.success(res.msg || '开通成功');
    await load();
  }
};

onMounted(load);
</script>

<style scoped lang="scss">
.hub-page { padding: 24px; background: #fcfcfa; border-radius: 16px; border: 1px solid #e4e2dc; }
.hub-head { display: flex; justify-content: space-between; align-items: center; gap: 16px; flex-wrap: wrap; margin-bottom: 18px;
  h2 { margin: 0 0 6px; font-size: 20px; color: #1d232a; }
  p { margin: 0; font-size: 13px; color: #64707c; }
}
.quota-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 12px; margin-bottom: 22px; }
.quota-card { background: #f4f3ef; border: 1px solid #e5e2d9; border-radius: 12px; padding: 12px 14px;
  .q-top { display: flex; justify-content: space-between; font-size: 13px; color: #1d232a; margin-bottom: 8px; }
}
.plan-grid { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 14px; }
.plan-card { background: #f4f3ef; border: 1px solid #e5e2d9; border-radius: 14px; padding: 20px; position: relative;
  &.featured { background: #f2f7f6; border-color: #245b63; box-shadow: 0 10px 24px rgba(36, 91, 99, 0.08); }
  .p-badge { position: absolute; right: 14px; top: 14px; font-size: 11px; color: #245b63; background: #e3eeec; padding: 2px 8px; border-radius: 99px; }
  h3 { margin: 0 0 8px; font-size: 17px; color: #1d232a; }
  .p-price { font-size: 28px; font-weight: 700; color: #245b63; margin-bottom: 14px; small { font-size: 12px; font-weight: 400; color: #64707c; } }
  .p-feats { list-style: none; padding: 0; margin: 0 0 16px; font-size: 13px; color: #4a5560; li { margin-bottom: 6px; } }
}
@media (max-width: 900px) { .quota-grid, .plan-grid { grid-template-columns: 1fr; } }
</style>
