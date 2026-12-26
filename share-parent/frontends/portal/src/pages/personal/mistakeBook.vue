<template>
  <div class="hub-page">
    <div class="hub-head">
      <div>
        <h2>错题本与翻转闪卡</h2>
        <p>汇总题库/面经「不熟悉」条目与模拟面试低分追问，按艾宾浩斯遗忘曲线间隔速刷巩固</p>
      </div>
      <div class="head-actions">
        <el-button @click="handleSync" :loading="syncing">一键同步薄弱项</el-button>
        <el-button type="primary" @click="handleRemind" :loading="reminding">推送今日提醒</el-button>
        <el-button @click="showAdd = true">新增错题</el-button>
      </div>
    </div>

    <div class="kpi-strip">
      <div class="kpi-card">
        <span class="kpi-label">今日待复习（曲线）</span>
        <strong class="kpi-val">{{ due.dueCount || 0 }}</strong>
      </div>
      <div class="kpi-card">
        <span class="kpi-label">待巩固闪卡</span>
        <strong class="kpi-val warn">{{ due.mistakeDueCount || 0 }}</strong>
      </div>
      <div class="kpi-card">
        <span class="kpi-label">错题总数</span>
        <strong class="kpi-val">{{ mistakes.length }}</strong>
      </div>
      <div class="kpi-card">
        <span class="kpi-label">未读通知</span>
        <strong class="kpi-val teal">{{ due.unreadNotifications || 0 }}</strong>
      </div>
    </div>

    <el-tabs v-model="activeTab" class="hub-tabs">
      <el-tab-pane label="翻转闪卡速刷" name="flashcard">
        <div v-if="flashList.length === 0" class="empty-box">
          <p>暂无待刷闪卡，点击右上角「一键同步薄弱项」或手动新增错题开始速刷。</p>
        </div>
        <div v-else class="flash-stage">
          <div class="flash-progress">
            <span>第 {{ flashIdx + 1 }} / {{ flashList.length }} 张</span>
            <el-tag size="small" effect="plain">{{ currentCard.category }}</el-tag>
            <el-tag size="small" type="info">{{ srcLabel(currentCard.sourceType) }}</el-tag>
          </div>
          <div class="flash-card" :class="{ flipped }" @click="flipped = !flipped">
            <div class="flash-face flash-front">
              <div class="face-tag">题目 · 点击卡片翻转查看解析</div>
              <div class="face-body">{{ currentCard.questionText }}</div>
            </div>
            <div class="flash-face flash-back">
              <div class="face-tag">参考要点 / 复盘笔记</div>
              <div class="face-body">{{ currentCard.answerText || '暂无参考答案，建议结合课程与面经补齐复盘要点。' }}</div>
              <div v-if="currentCard.userNote" class="face-note">我的笔记：{{ currentCard.userNote }}</div>
            </div>
          </div>
          <div class="flash-controls">
            <el-button class="btn-unfam" @click="gradeCard('unfamiliar')">不熟悉 · 12h 后再刷</el-button>
            <el-button class="btn-fam" @click="gradeCard('familiar')">比较熟悉 · 2d 后复习</el-button>
            <el-button class="btn-mas" @click="gradeCard('mastered')">完全掌握 · 拉长间隔</el-button>
          </div>
        </div>
      </el-tab-pane>

      <el-tab-pane label="统一错题列表" name="list">
        <div class="filter-bar">
          <el-select v-model="filterSource" clearable placeholder="全部来源" style="width: 140px" @change="loadData">
            <el-option label="面试题库" value="question" />
            <el-option label="2026 面经" value="experience" />
            <el-option label="模拟面试" value="interview" />
            <el-option label="课程测验" value="exam" />
          </el-select>
          <el-select v-model="filterStatus" clearable placeholder="全部状态" style="width: 140px" @change="loadData">
            <el-option label="不熟悉" value="unfamiliar" />
            <el-option label="比较熟悉" value="familiar" />
            <el-option label="完全掌握" value="mastered" />
          </el-select>
          <el-input v-model="keyword" placeholder="搜索题目或分类" clearable style="width: 220px" @keyup.enter="loadData" />
          <el-button @click="loadData">查询</el-button>
        </div>

        <el-table :data="mistakes" stripe class="hub-table">
          <el-table-column prop="category" label="分类/维度" width="150" show-overflow-tooltip />
          <el-table-column prop="questionText" label="题目内容" min-width="260" show-overflow-tooltip />
          <el-table-column label="来源" width="100">
            <template #default="{ row }">{{ srcLabel(row.sourceType) }}</template>
          </el-table-column>
          <el-table-column label="掌握度" width="100">
            <template #default="{ row }">
              <el-tag size="small" :type="row.masteryStatus === 'mastered' ? 'success' : row.masteryStatus === 'familiar' ? 'warning' : 'danger'">
                {{ statusLabel(row.masteryStatus) }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="nextReviewAt" label="下次复习" width="160" />
          <el-table-column label="操作" width="160">
            <template #default="{ row }">
              <el-button link type="primary" @click="goPractice(row)">专项面试</el-button>
              <el-button link type="danger" @click="handleDelete(row.id)">移除</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>
    </el-tabs>

    <el-dialog v-model="showAdd" title="手动新增错题闪卡" width="520px">
      <el-form label-width="88px">
        <el-form-item label="来源类型">
          <el-select v-model="form.sourceType" style="width: 100%">
            <el-option label="面试题库" value="question" />
            <el-option label="模拟面试" value="interview" />
            <el-option label="课程测验" value="exam" />
            <el-option label="2026 面经" value="experience" />
          </el-select>
        </el-form-item>
        <el-form-item label="分类/标签">
          <el-input v-model="form.category" placeholder="如：JVM调优 / 分布式事务" />
        </el-form-item>
        <el-form-item label="题目内容">
          <el-input v-model="form.questionText" type="textarea" :rows="3" placeholder="闪卡正面问题" />
        </el-form-item>
        <el-form-item label="参考要点">
          <el-input v-model="form.answerText" type="textarea" :rows="3" placeholder="闪卡背面答案/复盘" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showAdd = false">取消</el-button>
        <el-button type="primary" @click="submitAdd">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, computed, onMounted } from 'vue';
import { useRouter } from 'vue-router';
import { ElMessage } from 'element-plus';
import { getDueReviews, getMistakes, addMistake, reviewMistake, deleteMistake, syncMistakesFromMastery, triggerReviewReminder } from '@/api/growth.js';

const router = useRouter();
const activeTab = ref('flashcard');
const due = ref({});
const mistakes = ref([]);
const filterSource = ref('');
const filterStatus = ref('');
const keyword = ref('');
const syncing = ref(false);
const reminding = ref(false);
const flipped = ref(false);
const flashIdx = ref(0);
const showAdd = ref(false);
const form = ref({ sourceType: 'question', category: '', questionText: '', answerText: '' });

const flashList = computed(() => mistakes.value.filter((m) => m.masteryStatus !== 'mastered').concat(mistakes.value.filter((m) => m.masteryStatus === 'mastered')));
const currentCard = computed(() => flashList.value[flashIdx.value] || {});

const srcLabel = (s) => ({ question: '面试题库', experience: '2026面经', interview: '模拟面试', exam: '课程测验' }[s] || s);
const statusLabel = (s) => ({ mastered: '完全掌握', familiar: '比较熟悉', unfamiliar: '不熟悉' }[s] || s);

const loadData = async () => {
  const [dRes, mRes] = await Promise.all([
    getDueReviews(),
    getMistakes({ sourceType: filterSource.value || undefined, status: filterStatus.value || undefined, keyword: keyword.value || undefined }),
  ]);
  if (dRes?.code === 200) due.value = dRes.data || {};
  if (mRes?.code === 200) mistakes.value = mRes.data?.list || [];
  if (flashIdx.value >= flashList.value.length) flashIdx.value = 0;
};

const handleSync = async () => {
  syncing.value = true;
  try {
    const res = await syncMistakesFromMastery();
    ElMessage.success(res?.msg || '同步完成');
    await loadData();
  } finally { syncing.value = false; }
};

const handleRemind = async () => {
  reminding.value = true;
  try {
    const res = await triggerReviewReminder();
    ElMessage.success(res?.msg || '已发送复习提醒');
    await loadData();
  } finally { reminding.value = false; }
};

const gradeCard = async (status) => {
  if (!currentCard.value?.id) return;
  await reviewMistake(currentCard.value.id, { status });
  ElMessage.success(`已标记为「${statusLabel(status)}」并更新艾宾浩斯间隔`);
  flipped.value = false;
  flashIdx.value = (flashIdx.value + 1) % Math.max(1, flashList.value.length);
  await loadData();
};

const submitAdd = async () => {
  await addMistake(form.value);
  ElMessage.success('已加入错题本');
  showAdd.value = false;
  form.value = { sourceType: 'question', category: '', questionText: '', answerText: '' };
  await loadData();
};

const handleDelete = async (id) => {
  await deleteMistake(id);
  ElMessage.success('已移除');
  await loadData();
};

const goPractice = (row) => {
  router.push({ path: '/interview/index', query: { focusCategory: row.category || '核心技术' } });
};

onMounted(loadData);
</script>

<style scoped lang="scss">
.hub-page { padding: 24px; background: #fcfcfa; border-radius: 16px; border: 1px solid #e4e2dc; }
.hub-head { display: flex; justify-content: space-between; align-items: flex-start; gap: 16px; flex-wrap: wrap; margin-bottom: 18px;
  h2 { margin: 0 0 6px; font-size: 20px; color: #1d232a; }
  p { margin: 0; font-size: 13px; color: #64707c; }
}
.head-actions { display: flex; gap: 8px; flex-wrap: wrap; }
.kpi-strip { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 12px; margin-bottom: 18px; }
.kpi-card { background: #f4f3ef; border: 1px solid #e5e2d9; border-radius: 12px; padding: 14px 16px;
  .kpi-label { display: block; font-size: 12px; color: #64707c; margin-bottom: 6px; }
  .kpi-val { font-size: 24px; color: #1d232a; font-variant-numeric: tabular-nums;
    &.warn { color: #a96e24; }
    &.teal { color: #245b63; }
  }
}
.flash-stage { max-width: 720px; margin: 16px auto; }
.flash-progress { display: flex; align-items: center; gap: 10px; margin-bottom: 12px; font-size: 13px; color: #5c6670; }
.flash-card { min-height: 240px; border-radius: 16px; border: 1px solid #d7dcd9; background: #ffffff; padding: 28px; cursor: pointer;
  display: flex; flex-direction: column; justify-content: center; transition: transform 0.28s ease, box-shadow 0.28s ease;
  box-shadow: 0 8px 24px rgba(29, 35, 42, 0.05);
  &:hover { transform: translateY(-2px); box-shadow: 0 12px 30px rgba(36, 91, 99, 0.1); }
  .flash-back { display: none; }
  &.flipped { background: #f2f7f6; border-color: #245b63;
    .flash-front { display: none; }
    .flash-back { display: block; }
  }
}
.face-tag { font-size: 12px; color: #245b63; margin-bottom: 12px; font-weight: 600; letter-spacing: 0.03em; }
.face-body { font-size: 16px; line-height: 1.75; color: #1d232a; white-space: pre-wrap; }
.face-note { margin-top: 14px; padding-top: 10px; border-top: 1px dashed #c8d2d0; font-size: 13px; color: #4b5661; }
.flash-controls { display: flex; justify-content: center; gap: 12px; margin-top: 18px; flex-wrap: wrap;
  .btn-unfam { color: #a93b32; border-color: #e6c6c3; background: #fdf5f4; }
  .btn-fam { color: #a96e24; border-color: #ead5b6; background: #fcf7ef; }
  .btn-mas { color: #2e7d5b; border-color: #bedcc9; background: #f1f8f4; }
}
.filter-bar { display: flex; gap: 10px; margin-bottom: 14px; flex-wrap: wrap; }
.empty-box { text-align: center; padding: 48px 20px; color: #64707c; background: #f4f3ef; border-radius: 12px; }
@media (max-width: 768px) { .kpi-strip { grid-template-columns: repeat(2, 1fr); } }
</style>
