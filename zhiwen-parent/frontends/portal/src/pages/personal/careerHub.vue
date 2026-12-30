<template>
  <div class="hub-page">
    <div class="hub-head">
      <div>
        <h2>求职实战中枢</h2>
        <p>投递进度看板（Kanban）· 目标岗位 JD 人岗匹配与缺口分析 · STAR 法则项目经历润色对比</p>
      </div>
      <el-button v-if="activeTab === 'kanban'" type="primary" @click="openAdd">+ 新增投递</el-button>
    </div>

    <el-tabs v-model="activeTab">
      <!-- 投递看板 -->
      <el-tab-pane label="投递看板 (Kanban)" name="kanban">
        <div class="kanban-scroll">
          <div v-for="col in stageCols" :key="col.key" class="kanban-col">
            <div class="col-head">
              <span>{{ col.label }}</span>
              <span class="col-count" :class="{ 'is-offer': col.key === 'offer', 'is-rejected': col.key === 'rejected' }">{{ stageCounts[col.key] || 0 }}</span>
            </div>
            <!-- 面试挂列顶部：按挂掉的环节分类筛选 -->
            <div v-if="col.key === 'rejected' && (stageCounts.rejected || 0) > 0" class="rej-filter-wrap">
              <div class="rej-chips">
                <button
                  type="button"
                  class="rej-chip"
                  :class="{ active: rejectedFilter === 'all' }"
                  @click="rejectedFilter = 'all'"
                >
                  全部 {{ stageCounts.rejected || 0 }}
                </button>
                <button
                  v-for="rs in activeRejectedStages"
                  :key="rs.key"
                  type="button"
                  class="rej-chip"
                  :class="{ active: rejectedFilter === rs.key }"
                  @click="rejectedFilter = rs.key"
                >
                  {{ rs.shortLabel }} {{ rejectedStageCounts[rs.key] || 0 }}
                </button>
              </div>
            </div>
            <div v-for="app in byStage(col.key)" :key="app.id" class="app-card">
              <div class="app-card-head">
                <div class="app-company">{{ app.company }}</div>
                <button type="button" class="app-del-btn" title="删除投递记录" @click="removeApp(app)">删除</button>
              </div>
              <div class="app-pos">{{ app.position }}</div>
              <div v-if="app.stage === 'rejected'" class="app-rej-row">
                <span class="rej-stage-pill">{{ rejectedStageLabel(app.rejectedStage) }}</span>
              </div>
              <div class="app-meta">
                <span v-if="app.city">{{ app.city }}</span>
                <span v-if="app.salaryRange">{{ app.salaryRange }}</span>
                <span v-if="app.appliedDate">{{ app.appliedDate }}</span>
              </div>
              <div class="app-actions">
                <el-select :model-value="app.stage" size="small" style="width: 100%" @change="(val) => moveStage(app, val)">
                  <el-option v-for="sc in stageCols" :key="sc.key" :label="sc.label" :value="sc.key" />
                </el-select>
                <el-select
                  v-if="app.stage === 'rejected'"
                  :model-value="app.rejectedStage || ''"
                  size="small"
                  placeholder="选挂掉环节"
                  style="width: 100%"
                  @change="(val) => updateRejectedStage(app, val)"
                >
                  <el-option v-for="rs in rejectedStageOpts" :key="rs.key" :label="rs.label" :value="rs.key" />
                </el-select>
              </div>
            </div>
            <div v-if="byStage(col.key).length === 0" class="col-empty">暂无记录</div>
          </div>
        </div>
      </el-tab-pane>

      <!-- JD 匹配 -->
      <el-tab-pane label="JD 人岗匹配" name="jd">
        <div class="two-col">
          <div class="panel">
            <h3>粘贴目标岗位 JD</h3>
            <el-input v-model="jdText" type="textarea" :rows="9" placeholder="粘贴岗位职责与任职要求，系统将自动提取技能要求并与个人中心已保存的简历比对..." />
            <div class="panel-foot">
              <el-button type="primary" :loading="jdLoading" @click="handleJdMatch">开始匹配分析</el-button>
            </div>
          </div>
          <div class="panel result-panel">
            <h3>匹配诊断报告</h3>
            <div v-if="!jdResult" class="placeholder">左侧提交 JD 后，这里将展示匹配度、命中技能、缺口清单及建议补学入口。</div>
            <template v-else>
              <div class="score-row">
                <span class="score-num">{{ jdResult.matchScore }}<small>%</small></span>
                <span class="score-tip">{{ jdResult.hasResume ? '基于已上传简历实测匹配' : '暂未上传简历，请先去「我的简历」完善以提升精度' }}</span>
              </div>
              <div class="chip-block">
                <div class="chip-title">✅ 已覆盖技能</div>
                <el-tag v-for="s in jdResult.matchedSkills" :key="s" type="success" effect="plain" size="small">{{ s }}</el-tag>
                <span v-if="!jdResult.matchedSkills?.length" class="muted">暂无直接命中</span>
              </div>
              <div class="chip-block">
                <div class="chip-title">⚠️ 缺失技能（点击直达补学）</div>
                <el-tag v-for="s in jdResult.missingSkills" :key="s" type="warning" effect="plain" size="small" class="clickable" @click="$router.push({ path: '/search/index', query: { keyword: s } })">{{ s }} ↗</el-tag>
                <span v-if="!jdResult.missingSkills?.length" class="muted">无明显关键词缺口</span>
              </div>
              <div class="advice-box">{{ jdResult.advice }}</div>
            </template>
          </div>
        </div>
      </el-tab-pane>

      <!-- STAR 润色 -->
      <el-tab-pane label="STAR 简历润色" name="star">
        <div class="two-col">
          <div class="panel">
            <h3>输入项目经历原文</h3>
            <el-input v-model="starRole" placeholder="目标岗位，如：Java 高级后端 / C# 客户端" style="margin-bottom: 10px" />
            <el-input v-model="starOriginal" type="textarea" :rows="7" placeholder="例如：负责公司订单系统接口开发和Redis缓存优化，解决了部分慢查询问题。" />
            <div class="panel-foot">
              <el-button type="primary" :loading="starLoading" @click="handleStar">生成 STAR 润色 Diff</el-button>
            </div>
          </div>
          <div class="panel result-panel">
            <h3>润色前后对比</h3>
            <div v-if="!starResult" class="placeholder">提交后将展示原文 vs STAR 润色版对比（绝不虚构量化指标，需自填部分以占位提示）。</div>
            <template v-else>
              <div class="diff-box diff-old"><div class="diff-label">原文</div>{{ starResult.original }}</div>
              <div class="diff-box diff-new"><div class="diff-label">STAR 润色版</div>{{ starResult.rewritten }}</div>
              <ul class="hl-list"><li v-for="(h, i) in starResult.highlights" :key="i">{{ h }}</li></ul>
              <el-button size="small" @click="copyText(starResult.rewritten)">复制润色版</el-button>
            </template>
          </div>
        </div>
      </el-tab-pane>
    </el-tabs>

    <el-dialog v-model="addVisible" title="新增求职投递" width="520px">
      <el-form label-width="84px">
        <el-form-item label="公司"><el-input v-model="form.company" placeholder="如：字节跳动" /></el-form-item>
        <el-form-item label="岗位"><el-input v-model="form.position" placeholder="如：后端开发实习/校招" /></el-form-item>
        <el-form-item label="城市"><el-input v-model="form.city" placeholder="如：上海 / 深圳" /></el-form-item>
        <el-form-item label="薪资预期"><el-input v-model="form.salaryRange" placeholder="如：25k-35k" /></el-form-item>
        <el-form-item label="当前阶段">
          <el-select v-model="form.stage" style="width: 100%">
            <el-option v-for="sc in stageCols" :key="sc.key" :label="sc.label" :value="sc.key" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="form.stage === 'rejected'" label="挂掉环节">
          <el-select v-model="form.rejectedStage" placeholder="请选择具体挂在哪个环节" style="width: 100%">
            <el-option v-for="rs in rejectedStageOpts" :key="rs.key" :label="rs.label" :value="rs.key" />
          </el-select>
        </el-form-item>
        <el-form-item label="备注"><el-input v-model="form.notes" type="textarea" :rows="2" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="addVisible = false">取消</el-button>
        <el-button type="primary" @click="submitAdd">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, computed, onMounted } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import { getJobApplications, addJobApplication, updateJobApplication, deleteJobApplication, runJdMatch, runStarRewrite } from '@/api/growth.js';

const stageCols = [
  { key: 'applied', label: '已投递' },
  { key: 'written', label: '笔试' },
  { key: 'first', label: '一面' },
  { key: 'second', label: '二面' },
  { key: 'hr', label: 'HR面' },
  { key: 'offer', label: 'Offer' },
  { key: 'rejected', label: '面试挂' },
];

const rejectedStageOpts = [
  { key: 'resume', label: '简历挂', shortLabel: '简历' },
  { key: 'written', label: '笔试挂', shortLabel: '笔试' },
  { key: 'first', label: '一面挂', shortLabel: '一面' },
  { key: 'second', label: '二面挂', shortLabel: '二面' },
  { key: 'third', label: '三面挂', shortLabel: '三面' },
  { key: 'hr', label: 'HR面挂', shortLabel: 'HR' },
  { key: 'oc', label: 'OC/毁约', shortLabel: 'OC' },
];

const activeTab = ref('kanban');
const apps = ref([]);
const stageCounts = ref({});
const rejectedStageCounts = ref({});
const rejectedFilter = ref('all');
const addVisible = ref(false);
const form = ref({ company: '', position: '', city: '', salaryRange: '', stage: 'applied', rejectedStage: 'first', notes: '' });

const jdText = ref('');
const jdLoading = ref(false);
const jdResult = ref(null);

const starRole = ref('Java 后端开发工程师');
const starOriginal = ref('');
const starLoading = ref(false);
const starResult = ref(null);

const activeRejectedStages = computed(() =>
  rejectedStageOpts.filter((rs) => (rejectedStageCounts.value[rs.key] || 0) > 0)
);

const rejectedStageLabel = (key) => {
  const hit = rejectedStageOpts.find((x) => x.key === key);
  return hit ? hit.label : '未分类';
};

const inferRejectedStageFromPrev = (prevStage) => {
  if (prevStage === 'applied') return 'resume';
  if (['written', 'first', 'second', 'hr'].includes(prevStage)) return prevStage;
  if (prevStage === 'offer') return 'oc';
  return 'first';
};

const byStage = (key) => {
  const list = apps.value.filter((a) => a.stage === key);
  if (key === 'rejected' && rejectedFilter.value !== 'all') {
    return list.filter((a) => a.rejectedStage === rejectedFilter.value);
  }
  return list;
};

const loadApps = async () => {
  const res = await getJobApplications();
  if (res?.code === 200) {
    apps.value = res.data?.list || [];
    stageCounts.value = res.data?.stageCounts || {};
    rejectedStageCounts.value = res.data?.rejectedStageCounts || {};
    if (rejectedFilter.value !== 'all' && !(rejectedStageCounts.value[rejectedFilter.value] > 0)) {
      rejectedFilter.value = 'all';
    }
  }
};

const openAdd = () => {
  form.value = { company: '', position: '', city: '', salaryRange: '', stage: 'applied', rejectedStage: 'first', notes: '' };
  addVisible.value = true;
};

const submitAdd = async () => {
  const payload = {
    ...form.value,
    rejectedStage: form.value.stage === 'rejected' ? (form.value.rejectedStage || 'first') : null,
  };
  await addJobApplication(payload);
  ElMessage.success('已添加投递记录');
  addVisible.value = false;
  await loadApps();
};

const moveStage = async (app, nextStage) => {
  const nextRejected = nextStage === 'rejected'
    ? (app.rejectedStage || inferRejectedStageFromPrev(app.stage))
    : null;
  await updateJobApplication(app.id, { ...app, stage: nextStage, rejectedStage: nextRejected });
  ElMessage.success(nextStage === 'rejected' ? `已归档为「${rejectedStageLabel(nextRejected)}」，可在卡片内切换具体环节` : '阶段已更新');
  await loadApps();
};

const updateRejectedStage = async (app, nextRejStage) => {
  await updateJobApplication(app.id, { ...app, stage: 'rejected', rejectedStage: nextRejStage });
  ElMessage.success(`已标记为「${rejectedStageLabel(nextRejStage)}」`);
  await loadApps();
};

const removeApp = async (app) => {
  try {
    await ElMessageBox.confirm(`确定删除「${app.company}${app.position ? ' · ' + app.position : ''}」这条投递记录吗？`, '删除投递记录', {
      type: 'warning',
      confirmButtonText: '删除',
      cancelButtonText: '取消',
    });
    const res = await deleteJobApplication(app.id);
    if (res?.code === 200) {
      ElMessage.success('已删除');
      await loadApps();
    } else {
      ElMessage.error(res?.msg || '删除失败');
    }
  } catch (e) {
    // 取消或忽略
  }
};

const handleJdMatch = async () => {
  jdLoading.value = true;
  try {
    const res = await runJdMatch({ jdText: jdText.value });
    if (res?.code === 200) jdResult.value = res.data;
  } finally { jdLoading.value = false; }
};

const handleStar = async () => {
  starLoading.value = true;
  try {
    const res = await runStarRewrite({ original: starOriginal.value, targetRole: starRole.value });
    if (res?.code === 200) starResult.value = res.data;
  } finally { starLoading.value = false; }
};

const copyText = (t) => {
  navigator.clipboard?.writeText(t);
  ElMessage.success('已复制到剪贴板');
};

onMounted(loadApps);
</script>

<style scoped lang="scss">
.hub-page { padding: 24px; background: #fcfcfa; border-radius: 16px; border: 1px solid #e4e2dc; min-width: 0; width: 100%; max-width: 100%; overflow: hidden; box-sizing: border-box; }
.hub-head { display: flex; justify-content: space-between; align-items: flex-start; gap: 16px; margin-bottom: 16px;
  h2 { margin: 0 0 6px; font-size: 20px; color: #1d232a; }
  p { margin: 0; font-size: 13px; color: #64707c; }
}
.kanban-scroll { display: grid; grid-template-columns: repeat(7, minmax(128px, 1fr)); gap: 8px; width: 100%; max-width: 100%; box-sizing: border-box; overflow-x: auto; padding-bottom: 10px; }
.kanban-col { background: #f4f3ef; border: 1px solid #e5e2d9; border-radius: 12px; padding: 8px; min-height: 260px; }
.col-head { display: flex; justify-content: space-between; align-items: center; font-size: 12.5px; font-weight: 600; color: #1d232a; margin-bottom: 8px;
  .col-count { background: #FCFCFA; padding: 1px 7px; border-radius: 99px; font-size: 11.5px; color: #245b63; border: 1px solid #dce3e1;
    &.is-offer { color: #2e7d5b; border-color: #c3dfd0; background: #f1f8f4; }
    &.is-rejected { color: #b4413c; border-color: #ebd0cd; background: #fdf4f3; }
  }
}
.app-card { background: #FCFCFA; border: 1px solid #E2DFD6; border-radius: 10px; padding: 10px; margin-bottom: 8px; min-width: 0; overflow: hidden; box-sizing: border-box;
  .app-card-head { display: flex; justify-content: space-between; align-items: flex-start; gap: 6px; }
  .app-company { font-weight: 600; font-size: 13px; color: #1d232a; word-break: break-word; flex: 1; min-width: 0; }
  .app-del-btn { flex-shrink: 0; border: 1px solid #ebd0cd; background: #fdf4f3; color: #b4413c; font-size: 11px; font-weight: 600; padding: 1px 6px; border-radius: 4px; cursor: pointer; line-height: 1.5; transition: background-color 0.15s ease, color 0.15s ease;
    &:hover { background: #b4413c; color: #fcfcfa; border-color: #b4413c; }
  }
  .app-pos { font-size: 12px; color: #5c6670; margin: 2px 0 6px; word-break: break-word; }
  .app-rej-row { margin-bottom: 5px; }
  .rej-stage-pill { display: inline-flex; align-items: center; padding: 1px 7px; border-radius: 999px; background: #fdf4f3; border: 1px solid #ebd0cd; color: #b4413c; font-size: 11px; font-weight: 600; }
  .app-meta { font-size: 11px; color: #838d97; display: flex; flex-wrap: wrap; gap: 6px; margin-bottom: 8px; }
  .app-actions { display: flex; flex-direction: column; gap: 6px; width: 100%; }
}
.rej-filter-wrap { margin-bottom: 8px; }
.rej-chips { display: flex; flex-wrap: wrap; gap: 4px; }
.rej-chip { border: 1px solid #e2dfd6; background: #fcfcfa; color: #5c6670; font-size: 10.5px; padding: 1px 6px; border-radius: 999px; cursor: pointer; line-height: 1.5;
  &.active { background: #b4413c; border-color: #b4413c; color: #fcfcfa; font-weight: 600; }
}
.col-empty { font-size: 12px; color: #9aa3ac; text-align: center; padding: 24px 0; }
.two-col { display: grid; grid-template-columns: 1fr 1fr; gap: 16px; }
.panel { background: #f4f3ef; border: 1px solid #e5e2d9; border-radius: 12px; padding: 16px;
  h3 { margin: 0 0 12px; font-size: 15px; color: #1d232a; }
}
.panel-foot { margin-top: 12px; display: flex; justify-content: flex-end; }
.placeholder { color: #7a848e; font-size: 13px; line-height: 1.7; padding: 20px 0; }
.score-row { display: flex; align-items: baseline; gap: 12px; margin-bottom: 12px;
  .score-num { font-size: 36px; font-weight: 700; color: #245b63; small { font-size: 16px; } }
  .score-tip { font-size: 12px; color: #64707c; }
}
.chip-block { margin-bottom: 12px; display: flex; flex-wrap: wrap; gap: 6px; align-items: center;
  .chip-title { width: 100%; font-size: 12px; color: #525d68; margin-bottom: 4px; font-weight: 600; }
  .clickable { cursor: pointer; }
  .muted { font-size: 12px; color: #8d96a0; }
}
.advice-box { background: #FCFCFA; border-radius: 10px; padding: 12px; font-size: 13px; line-height: 1.7; color: #2b343c; white-space: pre-wrap; border: 1px solid #E2DFD6; }
.diff-box { border-radius: 8px; padding: 10px 12px; font-size: 13px; line-height: 1.7; margin-bottom: 10px; white-space: pre-wrap;
  .diff-label { font-size: 11px; font-weight: 700; margin-bottom: 4px; }
  &.diff-old { background: #fdf3f2; border: 1px solid #efd2cf; color: #7a342f; }
  &.diff-new { background: #f1f8f4; border: 1px solid #c3dfd0; color: #1e523a; }
}
.hl-list { margin: 8px 0 12px 18px; padding: 0; font-size: 12px; color: #4e5964; }
@media (max-width: 900px) { .two-col { grid-template-columns: 1fr; } }
</style>
