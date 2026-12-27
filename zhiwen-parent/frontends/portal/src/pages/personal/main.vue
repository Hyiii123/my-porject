<template>
  <div class="personal-container" v-loading="loading">
    <div class="container">
      <div class="overview-head">
        <div>
          <div class="overview-eyebrow">PERSONAL LEARNING PORTRAIT</div>
          <h2 class="page-title">学习画像与成长总览</h2>
        </div>
      </div>

      <!-- 用户信息卡片 -->
      <el-card class="user-card" shadow="hover">
        <div class="user-info">
          <div class="user-avatar">
            <img :src="formatAvatarUrl(userInfo.avatar || userInfo.icon) || defaultAvatar" @error="handleAvatarError" alt="用户头像" />
          </div>
          <div class="user-detail">
            <h2>{{ userInfo.nickname || userInfo.name || userInfo.nickName || '用户' }}</h2>
            <p>ID: {{ userInfo.id || userInfo.userId || '-' }} | 手机: {{ userInfo.phone || userInfo.phonenumber || '未绑定' }}</p>
          </div>
        </div>
      </el-card>

      <!-- 统计数据 -->
      <div class="stats-grid">
        <el-card shadow="hover" class="stat-card">
          <div class="stat-value">{{ stats.learning }}</div>
          <div class="stat-label">在学课程</div>
        </el-card>
        <el-card shadow="hover" class="stat-card">
          <div class="stat-value">{{ stats.points }}</div>
          <div class="stat-label">积分</div>
        </el-card>
        <el-card shadow="hover" class="stat-card">
          <div class="stat-value">{{ stats.orders }}</div>
          <div class="stat-label">订单</div>
        </el-card>
        <el-card shadow="hover" class="stat-card">
          <div class="stat-value">{{ stats.coupons }}</div>
          <div class="stat-label">优惠券</div>
        </el-card>
      </div>

      <!-- 功能菜单 -->
      <div class="menu-grid">
        <div class="menu-item" @click="$router.push('/my-class/index')">
          <div class="menu-icon icon-primary">
            <span>课</span>
          </div>
          <div class="menu-text">我的课表</div>
        </div>
        <div class="menu-item" @click="$router.push('/notes/index')">
          <div class="menu-icon icon-success">
            <span>笔</span>
          </div>
          <div class="menu-text">我的笔记</div>
        </div>
        <div class="menu-item" @click="$router.push('/points/index')">
          <div class="menu-icon icon-warning">
            <span>分</span>
          </div>
          <div class="menu-text">我的积分</div>
        </div>
        <div class="menu-item" @click="$router.push('/pay/carts')">
          <div class="menu-icon icon-slate">
            <span>车</span>
          </div>
          <div class="menu-text">购物车</div>
        </div>
      </div>

      <!-- 智能学习画像与技能雷达 -->
      <el-card class="portrait-card" shadow="hover">
        <template #header>
          <div class="portrait-header">
            <div class="header-left">
              <span class="portrait-title">🎯 智能学习画像与技能图谱</span>
              <span class="portrait-sub">基于公开 IT 课程数据集参数与您的学习行为多维建模</span>
            </div>
            <el-button type="primary" size="small" plain @click="openPrefDialog">定制偏好</el-button>
          </div>
        </template>
        
        <div class="portrait-content" v-loading="portraitLoading">
          <div class="portrait-meta-row">
            <div class="meta-item">
              <span class="meta-label">目标岗位</span>
              <span class="meta-val role-badge">{{ portrait.intendedRole || '全栈开发工程师' }}</span>
            </div>
            <div class="meta-item">
              <span class="meta-label">自适应阶段</span>
              <span class="meta-val diff-badge">{{ portrait.difficultyName || '中级进阶' }}</span>
            </div>
            <div class="meta-item">
              <span class="meta-label">自律完课率</span>
              <span class="meta-val highlight-val">{{ portrait.completionRate || 0 }}%</span>
            </div>
            <div class="meta-item">
              <span class="meta-label">有效学时</span>
              <span class="meta-val highlight-val">{{ portrait.totalStudyHours || 0 }}h</span>
            </div>
          </div>

          <!-- 画像特征标签 -->
          <div class="portrait-tags" v-if="portrait.tags && portrait.tags.length">
            <span class="tag-title">特征标签：</span>
            <el-tag v-for="(tag, idx) in portrait.tags" :key="idx" class="persona-tag" effect="light" round>
              {{ tag }}
            </el-tag>
          </div>

          <!-- 核心技能掌握度评估与多维雷达图 -->
          <div class="skills-section" v-if="portrait.skillsRadar && portrait.skillsRadar.length">
            <div class="skills-heading">🎯 核心技能多维雷达图与掌握度评估</div>
            <div class="radar-container">
              <!-- 左侧：动态 SVG 技能雷达图 -->
              <div class="radar-chart-wrapper">
                <svg viewBox="0 0 380 320" class="radar-svg">
                  <!-- 同心多边形背景网格 (20%, 40%, 60%, 80%, 100%) -->
                  <polygon
                    v-for="level in [0.2, 0.4, 0.6, 0.8, 1.0]"
                    :key="level"
                    :points="getWebPolygonPoints(level)"
                    class="radar-web-grid"
                  />
                  <!-- 辐射轴线 -->
                  <line
                    v-for="(axis, idx) in radarAxes"
                    :key="idx"
                    :x1="190"
                    :y1="160"
                    :x2="axis.x"
                    :y2="axis.y"
                    class="radar-axis-line"
                  />
                  <!-- 技能数据多边形 -->
                  <polygon
                    :points="radarDataPolygon"
                    class="radar-data-polygon"
                  />
                  <!-- 各技能顶点数据小圆点 -->
                  <circle
                    v-for="(pt, idx) in radarDataPoints"
                    :key="idx"
                    :cx="pt.x"
                    :cy="pt.y"
                    r="4"
                    class="radar-data-dot"
                  />
                  <!-- 技能与分值标签 -->
                  <text
                    v-for="(label, idx) in radarLabels"
                    :key="idx"
                    :x="label.x"
                    :y="label.y"
                    :text-anchor="label.anchor"
                    class="radar-label-text"
                  >
                    {{ label.text }} ({{ label.score }}分)
                  </text>
                </svg>
              </div>

              <!-- 右侧：技能进度明细条 -->
              <div class="skills-grid">
                <div v-for="s in portrait.skillsRadar" :key="s.skill" class="skill-item">
                  <div class="skill-info">
                    <span class="skill-name">{{ s.skill }}</span>
                    <span class="skill-score">{{ s.score }} 分</span>
                  </div>
                  <el-progress :percentage="s.score" :stroke-width="8" :color="getSkillColor(s.score)" :show-text="false" />
                </div>
              </div>
            </div>
          </div>
        </div>
      </el-card>

      <!-- 偏好调整弹窗 -->
      <el-dialog v-model="prefDialogVisible" title="定制您的学习画像与推荐偏好" width="460px">
        <el-form :model="prefForm" label-width="110px">
          <el-form-item label="目标岗位角色">
            <el-select v-model="prefForm.intendedRole" placeholder="请选择目标技术岗位" style="width: 100%">
              <el-option label="Java后端工程师" value="Java后端工程师" />
              <el-option label="前端开发工程师" value="前端开发工程师" />
              <el-option label="Python全栈工程师" value="Python全栈工程师" />
              <el-option label="AI大模型/算法工程师" value="AI算法工程师" />
              <el-option label="Go后端开发工程师" value="Go后端开发工程师" />
              <el-option label="数据库专家/架构师" value="数据库专家/后端架构师" />
              <el-option label="DevOps/运维工程师" value="DevOps/运维工程师" />
            </el-select>
          </el-form-item>
          <el-form-item label="适配难度偏好">
            <el-radio-group v-model="prefForm.preferredDifficulty">
              <el-radio :label="1">初级入门</el-radio>
              <el-radio :label="2">中级进阶</el-radio>
              <el-radio :label="3">高级架构</el-radio>
            </el-radio-group>
          </el-form-item>
        </el-form>
        <template #footer>
          <el-button @click="prefDialogVisible = false">取消</el-button>
          <el-button type="primary" :loading="savingPref" @click="savePreferences">保存生效</el-button>
        </template>
      </el-dialog>

      <!-- 最近学习 -->
      <el-card class="recent-card" shadow="hover">
        <template #header>
          <span>最近学习</span>
        </template>
        <div v-if="recentLearning.length" class="recent-list">
          <div v-for="item in recentLearning" :key="item.courseId" class="recent-item" @click="$router.push(`/learning/index?courseId=${item.courseId}`)">
            <div class="course-cover">
              <img :src="item.cover || item.coverUrl || item.courseCoverUrl || defaultCover" alt="" @error="handleImgError($event, item)" />
            </div>
            <div class="course-info">
              <h4>{{ item.courseName }}</h4>
              <div class="progress-bar">
                <div class="progress-fill" :style="{ width: `${item.progress}%` }"></div>
              </div>
              <span class="progress-text">学习进度 {{ item.progress }}%</span>
            </div>
          </div>
        </div>
        <div v-else class="recent-empty">
          <el-empty description="暂无最近学习记录" />
        </div>
      </el-card>
    </div>
  </div>
</template>

<script setup>
import { ref, computed, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import { getUserInfo } from '@/api/user.js'
import { getMylessons, getTodayPoints, getMyCoupon, getUserPortrait, updateUserPortraitPreferences } from '@/api/class.js'
import { getOrderListes } from '@/api/order.js'
import defaultAvatar from '@/assets/images/users/default-avatar.svg?url'
import defaultCover from '@/assets/images/courses/default-cover.svg?url'

const handleImgError = (e, item) => {
  if (item) {
    item.cover = defaultCover
    item.coverUrl = defaultCover
    item.courseCoverUrl = defaultCover
  }
  if (e?.target && e.target.src !== defaultCover) {
    e.target.src = defaultCover
  }
}

const formatAvatarUrl = (url) => {
  if (!url) return '';
  if (url.startsWith('http://') || url.startsWith('https://') || url.startsWith('blob:') || url.startsWith('data:')) return url;
  const base = (import.meta.env.VITE_API_BASE_URL || '').replace(/\/$/, '');
  return base ? `${base}${url}` : url;
};

const handleAvatarError = (e) => {
  if (e?.target && e.target.src !== defaultAvatar) {
    e.target.src = defaultAvatar;
  }
};

const loading = ref(false)
const userInfo = ref({})
const learning = ref([])
const stats = ref({ learning: 0, points: 0, orders: 0, coupons: 0 })

// 用户学习画像数据与偏好弹窗
const portrait = ref({})
const portraitLoading = ref(false)
const prefDialogVisible = ref(false)
const savingPref = ref(false)
const prefForm = ref({
  intendedRole: 'Java后端工程师',
  preferredDifficulty: 2
})

const getSkillColor = (score) => {
  if (score >= 80) return '#245B63'
  if (score >= 60) return '#2E7D5B'
  if (score >= 40) return '#A96E24'
  return '#6C7582'
}

const RADAR_CX = 190
const RADAR_CY = 160
const RADAR_R = 95

const radarAxes = computed(() => {
  const list = portrait.value.skillsRadar || []
  const n = list.length
  if (!n) return []
  return list.map((_, i) => {
    const angle = -Math.PI / 2 + (2 * Math.PI * i) / n
    return {
      x: Number((RADAR_CX + RADAR_R * Math.cos(angle)).toFixed(1)),
      y: Number((RADAR_CY + RADAR_R * Math.sin(angle)).toFixed(1))
    }
  })
})

const getWebPolygonPoints = (level) => {
  const list = portrait.value.skillsRadar || []
  const n = list.length
  if (!n) return ''
  return list.map((_, i) => {
    const angle = -Math.PI / 2 + (2 * Math.PI * i) / n
    const x = (RADAR_CX + RADAR_R * level * Math.cos(angle)).toFixed(1)
    const y = (RADAR_CY + RADAR_R * level * Math.sin(angle)).toFixed(1)
    return `${x},${y}`
  }).join(' ')
}

const radarDataPolygon = computed(() => {
  const list = portrait.value.skillsRadar || []
  const n = list.length
  if (!n) return ''
  return list.map((s, i) => {
    const angle = -Math.PI / 2 + (2 * Math.PI * i) / n
    const scoreRatio = Math.max(0.1, Math.min(1.0, (s.score || 0) / 100))
    const x = (RADAR_CX + RADAR_R * scoreRatio * Math.cos(angle)).toFixed(1)
    const y = (RADAR_CY + RADAR_R * scoreRatio * Math.sin(angle)).toFixed(1)
    return `${x},${y}`
  }).join(' ')
})

const radarDataPoints = computed(() => {
  const list = portrait.value.skillsRadar || []
  const n = list.length
  if (!n) return []
  return list.map((s, i) => {
    const angle = -Math.PI / 2 + (2 * Math.PI * i) / n
    const scoreRatio = Math.max(0.1, Math.min(1.0, (s.score || 0) / 100))
    return {
      x: Number((RADAR_CX + RADAR_R * scoreRatio * Math.cos(angle)).toFixed(1)),
      y: Number((RADAR_CY + RADAR_R * scoreRatio * Math.sin(angle)).toFixed(1)),
      score: s.score
    }
  })
})

const radarLabels = computed(() => {
  const list = portrait.value.skillsRadar || []
  const n = list.length
  if (!n) return []
  return list.map((s, i) => {
    const angle = -Math.PI / 2 + (2 * Math.PI * i) / n
    const cosVal = Math.cos(angle)
    const sinVal = Math.sin(angle)
    const x = RADAR_CX + (RADAR_R + 24) * cosVal
    const y = RADAR_CY + (RADAR_R + 14) * sinVal + 4
    let anchor = 'middle'
    if (cosVal > 0.3) anchor = 'start'
    else if (cosVal < -0.3) anchor = 'end'
    return {
      text: s.skill,
      score: s.score,
      x: Number(x.toFixed(1)),
      y: Number(y.toFixed(1)),
      anchor
    }
  })
})

const openPrefDialog = () => {
  prefForm.value = {
    intendedRole: portrait.value.intendedRole || 'Java后端工程师',
    preferredDifficulty: Number(portrait.value.preferredDifficulty || 2)
  }
  prefDialogVisible.value = true
}

const savePreferences = async () => {
  savingPref.value = true
  try {
    const res = await updateUserPortraitPreferences(prefForm.value)
    if (res?.code === 200) {
      ElMessage.success('画像偏好更新成功')
      portrait.value = res.data || {}
      prefDialogVisible.value = false
    } else {
      ElMessage.error(res?.msg || '保存失败')
    }
  } catch (err) {
    ElMessage.error(err?.message || '网络请求错误')
  } finally {
    savingPref.value = false
  }
}

const recentLearning = computed(() => learning.value.slice(0, 3))

const listFrom = (data) => Array.isArray(data) ? data : (data?.list || data?.rows || [])

const normalizeLearning = (item = {}) => ({
  ...item,
  courseId: item.courseId || item.id,
  courseName: item.courseName || item.title || '未命名课程',
  cover: item.cover || item.coverUrl || defaultCover,
  progress: Math.min(100, Math.max(0, Number(item.progress ?? item.progressPercent ?? 0)))
})

const loadData = async () => {
  loading.value = true
  try {
    const [userResponse, learningResponse, pointsResponse, orderResponse, couponResponse, portraitResponse] = await Promise.allSettled([
      getUserInfo(),
      getMylessons({ pageNo: 1, pageSize: 20 }),
      getTodayPoints(),
      getOrderListes({ pageNo: 1, pageSize: 1 }),
      getMyCoupon({ pageNo: 1, pageSize: 1, status: 1 }),
      getUserPortrait()
    ])
    if (userResponse.status === 'fulfilled' && userResponse.value?.code === 200) {
      userInfo.value = userResponse.value.data || {}
    }
    if (learningResponse.status === 'fulfilled' && learningResponse.value?.code === 200) {
      learning.value = listFrom(learningResponse.value.data).map(normalizeLearning)
    }
    if (pointsResponse.status === 'fulfilled' && pointsResponse.value?.code === 200) {
      stats.value.points = Number(pointsResponse.value.data?.totalPoints ?? 0)
    }
    if (orderResponse.status === 'fulfilled' && orderResponse.value?.code === 200) {
      stats.value.orders = Number(orderResponse.value.data?.total ?? listFrom(orderResponse.value.data).length)
    }
    if (couponResponse.status === 'fulfilled' && couponResponse.value?.code === 200) {
      stats.value.coupons = Number(couponResponse.value.data?.total ?? listFrom(couponResponse.value.data).length)
    }
    if (portraitResponse.status === 'fulfilled' && portraitResponse.value?.code === 200) {
      portrait.value = portraitResponse.value.data || {}
    }
    stats.value.learning = learning.value.length
  } catch (error) {
    ElMessage.error(error?.message || '个人中心数据加载失败')
  } finally {
    loading.value = false
  }
}

onMounted(loadData)
</script>

<style scoped lang="scss">
.personal-container {
  background: transparent;
  min-height: auto;
  padding: 0;
}

.container {
  max-width: 100%;
  margin: 0;
  padding: 0;
}

.overview-head {
  display: flex;
  justify-content: space-between;
  align-items: flex-end;
  margin-bottom: 18px;
  padding: 20px 24px;
  background: linear-gradient(135deg, #FCFCFA 0%, #EFF3F1 100%);
  border: 1px solid #E2DFD6;
  border-radius: 16px;
  box-shadow: var(--shadow);
}

.overview-eyebrow {
  font-family: var(--mono, monospace);
  font-size: 11px;
  font-weight: 700;
  letter-spacing: 0.08em;
  color: #245B63;
  margin-bottom: 6px;
}

.page-title {
  font-size: 22px;
  font-weight: 700;
  color: #1D232A;
  margin: 0;
}

/* 用户信息卡片 */
.user-card {
  margin-bottom: 18px;
  border-radius: 16px;
  border: 1px solid #E2DFD6;
  background: #FCFCFA;
}

.user-info {
  display: flex;
  align-items: center;
  gap: 20px;
}

.user-avatar {
  width: 72px;
  height: 72px;
  border-radius: 50%;
  overflow: hidden;
  flex-shrink: 0;
  border: 2px solid #E2DFD6;
}

.user-avatar img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.user-detail h2 {
  font-size: 20px;
  font-weight: 700;
  color: #1D232A;
  margin: 0 0 6px;
}

.user-detail p {
  font-size: 13px;
  color: #5B6470;
  margin: 0;
}

/* 统计数据 */
.stats-grid {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 14px;
  margin-bottom: 18px;
}

.stat-card {
  border-radius: 14px;
  border: 1px solid #E2DFD6;
  background: #FCFCFA;
  text-align: center;
  padding: 16px;
}

.stat-value {
  font-family: var(--mono, monospace);
  font-variant-numeric: tabular-nums;
  font-size: 28px;
  font-weight: 700;
  color: #245B63;
  margin-bottom: 4px;
}

.stat-label {
  font-size: 13px;
  color: #5B6470;
}

/* 功能菜单 */
.menu-grid {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 14px;
  margin-bottom: 18px;
}

.menu-item {
  background: #FCFCFA;
  border: 1px solid #E2DFD6;
  border-radius: 14px;
  padding: 18px;
  text-align: center;
  cursor: pointer;
  transition: all 0.2s;
  box-shadow: var(--shadow);
}

.menu-item:hover {
  transform: translateY(-2px);
  border-color: rgba(36, 91, 99, 0.35);
  box-shadow: var(--shadow-lg);
}

.menu-icon {
  width: 48px;
  height: 48px;
  border-radius: 8px;
  display: flex;
  align-items: center;
  justify-content: center;
  margin: 0 auto 10px;

  &.icon-primary { background: #E6EFEF; span { color: #245B63; } }
  &.icon-success { background: #E8F2ED; span { color: #2E7D5B; } }
  &.icon-warning { background: #F5EDE0; span { color: #A96E24; } }
  &.icon-slate { background: #ECEAE3; span { color: #4F5965; } }
}

.menu-icon span {
  font-size: 20px;
  font-weight: 700;
}

.menu-text {
  font-size: 14px;
  font-weight: 600;
  color: #1D232A;
}

/* 学习画像卡片 */
.portrait-card {
  border-radius: 16px;
  border: 1px solid #E2DFD6;
  background: #FCFCFA;
  margin-bottom: 18px;
}

.portrait-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.portrait-title {
  font-size: 16px;
  font-weight: 600;
  color: #1D232A;
  display: block;
}

.portrait-sub {
  font-size: 12px;
  color: #5B6470;
  margin-top: 4px;
  display: block;
}

.portrait-meta-row {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 16px;
  padding: 16px;
  background: #F8F7F3;
  border-radius: 8px;
  margin-bottom: 18px;
}

.meta-item {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.meta-label {
  font-size: 12px;
  color: #5B6470;
}

.meta-val {
  font-size: 14px;
  font-weight: 600;
  color: #1D232A;

  &.role-badge {
    color: #245B63;
  }

  &.diff-badge {
    color: #2E7D5B;
  }

  &.highlight-val {
    font-size: 16px;
    font-weight: 700;
    color: #1D232A;
  }
}

.portrait-tags {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 18px;
}

.tag-title {
  font-size: 13px;
  color: #5B6470;
}

.persona-tag {
  background: #E6EFEF;
  border-color: #B8CCCE;
  color: #1B464C;
  font-size: 12px;
  font-weight: 500;
}

.skills-section {
  border-top: 1px dashed #E0DDD5;
  padding-top: 16px;
}

.skills-heading {
  font-size: 14px;
  font-weight: 600;
  color: #242C34;
  margin-bottom: 14px;
}

.radar-container {
  display: flex;
  align-items: center;
  gap: 20px;
  background: #F8F7F3;
  padding: 16px;
  border-radius: 12px;
  border: 1px solid #E0DDD5;

  @media (max-width: 900px) {
    flex-direction: column;
  }
}

.radar-chart-wrapper {
  flex: 0 0 380px;
  display: flex;
  justify-content: center;
  align-items: center;
  background: #FCFCFA;
  border-radius: 12px;
  padding: 8px;
  border: 1px solid #E2DFD6;
  box-shadow: 0 1px 3px rgba(0,0,0,0.02);

  @media (max-width: 900px) {
    flex: 1;
    width: 100%;
  }
}

.radar-svg {
  width: 100%;
  max-width: 380px;
  height: auto;
  overflow: visible;
}

.radar-web-grid {
  fill: none;
  stroke: #CEC9BE;
  stroke-width: 1;
  stroke-dasharray: 2, 2;
}

.radar-axis-line {
  stroke: #E0DDD5;
  stroke-width: 1;
}

.radar-data-polygon {
  fill: rgba(36, 91, 99, 0.22);
  stroke: #245B63;
  stroke-width: 2.5;
  transition: all 0.4s ease;
}

.radar-data-dot {
  fill: #245B63;
  stroke: #ffffff;
  stroke-width: 2;
  transition: all 0.3s ease;
}

.radar-label-text {
  font-size: 11px;
  fill: #3A444F;
  font-weight: 500;
}

.skills-grid {
  flex: 1;
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 12px;

  @media (max-width: 600px) {
    grid-template-columns: 1fr;
  }
}

.skill-item {
  background: #F8F7F3;
  padding: 10px 14px;
  border-radius: 6px;
  border: 1px solid #ECEAE3;
}

.skill-info {
  display: flex;
  justify-content: space-between;
  margin-bottom: 6px;
}

.skill-name {
  font-size: 13px;
  font-weight: 500;
  color: #242C34;
}

.skill-score {
  font-size: 12px;
  font-weight: 600;
  color: #245B63;
}

/* 最近学习 */
.recent-card {
  border-radius: 16px;
  border: 1px solid #E2DFD6;
  background: #FCFCFA;
  margin-bottom: 20px;
}

.recent-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.recent-empty {
  padding: 20px 0;
}

.recent-item {
  display: flex;
  align-items: center;
  gap: 16px;
  padding: 14px 16px;
  background: #F4F3EF;
  border: 1px solid #E5E2D9;
  border-radius: 12px;
  cursor: pointer;
  transition: background 0.2s, border-color 0.2s;
}

.recent-item:hover {
  background: #E6EFEF;
  border-color: rgba(36, 91, 99, 0.25);
}

.course-cover {
  width: 80px;
  height: 45px;
  border-radius: 8px;
  overflow: hidden;
  flex-shrink: 0;
  border: 1px solid #E2DFD6;
}

.course-cover img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.course-info {
  flex: 1;
}

.course-info h4 {
  font-size: 14.5px;
  font-weight: 600;
  color: #1D232A;
  margin: 0 0 8px;
}

.progress-bar {
  height: 6px;
  background: #E2DFD6;
  border-radius: 999px;
  overflow: hidden;
  margin-bottom: 4px;
}

.progress-fill {
  height: 100%;
  background: linear-gradient(90deg, #245B63 0%, #2E7D5B 100%);
  border-radius: 999px;
}

.progress-text {
  font-size: 12px;
  color: #5B6470;
}

/* 响应式 */
@media (max-width: 768px) {
  .stats-grid,
  .menu-grid {
    grid-template-columns: repeat(2, 1fr);
  }
}
</style>
