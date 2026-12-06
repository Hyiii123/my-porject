<template>
  <div class="course-management">
    <!-- 统计卡片 -->
    <div class="stat-cards">
      <el-card v-for="(item, index) in statCards" :key="index" shadow="hover" class="stat-card">
        <div class="stat-card-content">
          <div class="stat-icon"><span class="stat-number tabular-nums">{{ item.value }}</span></div>
          <div class="stat-label">{{ item.label }}</div>
        </div>
      </el-card>
    </div>

    <!-- 搜索区域 -->
    <el-card class="search-card" shadow="hover">
      <div class="search-flex-row">
        <div class="segmented-filter-group">
          <div
            v-for="chip in courseFilterChips"
            :key="chip.value"
            :class="['filter-chip', activeTab === chip.value ? 'active' : '']"
            @click="handleCourseChip(chip.value)"
          >
            <span>{{ chip.label }}</span>
            <span class="chip-count">{{ chip.count }}</span>
          </div>
        </div>
        <div class="search-right-form">
          <el-select v-model="searchForm.categoryId" placeholder="全部分类" clearable style="width: 140px" @change="handleSearch">
            <el-option label="全部类别" value="" />
            <el-option v-for="cat in categories" :key="cat.id" :label="cat.name" :value="cat.id" />
          </el-select>
          <el-input v-model="searchForm.keyword" placeholder="检索课程名称" clearable style="width: 190px" @keyup.enter="handleSearch" />
          <el-button type="primary" @click="handleSearch">搜索</el-button>
          <el-button @click="handleReset">重置</el-button>
        </div>
      </div>
    </el-card>

    <!-- 课程列表 -->
    <el-card class="table-card" shadow="hover">
      <template #header>
        <div class="card-header">
          <span>课程列表</span>
          <div style="display: flex; gap: 10px; align-items: center;">
            <el-button type="success" plain @click="openDagDialog(false)">🔗 知识图谱 DAG 校验</el-button>
            <el-button type="primary" :icon="Plus" @click="handleAdd">新增课程</el-button>
          </div>
        </div>
      </template>

      <el-table :data="courseList" stripe style="width: 100%" v-loading="loading">
        <el-table-column prop="id" label="ID" min-width="190" show-overflow-tooltip class-name="tabular-nums" />
        <el-table-column label="课程信息" min-width="300">
          <template #default="{ row }">
            <div class="course-info">
              <img :src="row.cover || defaultCover" class="course-cover" @error="handleImgError($event, row)" />
              <div class="course-detail">
                <div class="course-title">{{ row.title }}</div>
                <div class="course-meta">{{ row.categoryName }} · {{ row.teacherName }}</div>
              </div>
            </div>
          </template>
        </el-table-column>
        <el-table-column prop="price" label="价格" width="100" align="center">
          <template #default="{ row }">
            <span v-if="!row.price || row.price === 0" style="color: #10B981; font-weight: 600; font-size: 13px;">免费</span>
            <span v-else class="tabular-nums" style="color: #F43F5E; font-weight: 600; font-size: 13.5px;">¥{{ (row.price / 100).toFixed(0) }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="learners" label="学习人数" width="100" align="center">
          <template #default="{ row }">
            <span class="tabular-nums" style="color: #334155; font-size: 13px;">{{ Number(row.learners || 0).toLocaleString() }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="lessons" label="课时" width="80" align="center">
          <template #default="{ row }">
            <span class="tabular-nums" style="color: #334155; font-size: 13px;">{{ row.lessons || 0 }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="status" label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="getStatusType(row.status)" effect="light" round size="small">{{ getStatusText(row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="createTime" label="创建时间" width="170" align="center">
          <template #default="{ row }">
            <span class="tabular-nums" style="color: #64748B; font-size: 12.5px;">{{ formatDateTime(row.createTime) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="150" fixed="right">
          <template #default="{ row }">
            <el-button type="primary" link @click="handleEdit(row)">编辑</el-button>
            <el-button v-if="row.status === 0 || row.status === 2" type="success" link @click="handlePublish(row)">上架</el-button>
            <el-button v-if="row.status === 1" type="warning" link @click="handleUnpublish(row)">下架</el-button>
            <el-button type="danger" link @click="handleDelete(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>

      <!-- 分页 -->
      <div class="pagination">
        <el-pagination
          v-model:current-page="pagination.page"
          v-model:page-size="pagination.pageSize"
          :page-sizes="[10, 20, 50]"
          :total="pagination.total"
          layout="total, sizes, prev, pager, next, jumper"
          @size-change="handleSizeChange"
          @current-change="handleCurrentChange"
        />
      </div>
    </el-card>

    <!-- 新增/编辑弹窗 -->
    <el-dialog
      v-model="dialogVisible"
      :title="dialogTitle"
      width="600px"
      destroy-on-close
    >
      <el-form
        ref="formRef"
        :model="formData"
        :rules="formRules"
        label-width="100px"
      >
        <el-form-item label="课程名称" prop="title">
          <el-input v-model="formData.title" placeholder="请输入课程名称" />
        </el-form-item>
        <el-form-item label="课程分类" prop="categoryId">
          <el-select v-model="formData.categoryId" placeholder="请选择分类" style="width: 100%">
            <el-option v-for="cat in categories" :key="cat.id" :label="cat.name" :value="cat.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="授课教师" prop="teacherId">
          <el-select v-model="formData.teacherId" placeholder="请选择教师" style="width: 100%">
            <el-option v-for="teacher in teachers" :key="teacher.id" :label="teacher.nickname" :value="teacher.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="课程价格" prop="price">
          <el-input-number v-model="formData.price" :min="0" :step="100" />
          <span style="margin-left: 10px; color: #909399">单位：分</span>
        </el-form-item>
        <el-form-item label="课时数" prop="lessons">
          <el-input-number v-model="formData.lessons" :min="1" />
        </el-form-item>
        <el-form-item label="课程简介" prop="description">
          <el-input v-model="formData.description" type="textarea" :rows="3" placeholder="请输入课程简介" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" @click="handleSubmit">确定</el-button>
      </template>
    </el-dialog>

    <!-- 上架确认弹窗 -->
    <el-dialog
      v-model="publishDialogVisible"
      title="课程上架确认"
      width="400px"
    >
      <div class="publish-confirm">
        <el-icon :size="48" color="#67c23a"><SuccessFilled /></el-icon>
        <p>确定要上架课程 <strong>{{ currentCourse?.title }}</strong> 吗？</p>
        <p class="tip">上架后课程将在学员端可见</p>
      </div>
      <template #footer>
        <el-button @click="publishDialogVisible = false">取消</el-button>
        <el-button type="primary" @click="confirmPublish">确定上架</el-button>
      </template>
    </el-dialog>

    <!-- 课程先修知识图谱 Kahn DAG 可视化与环路检测弹窗 -->
    <el-dialog
      v-model="dagDialogVisible"
      title="🔗 课程先修知识图谱可视化与 Kahn DAG 环路质检"
      width="820px"
      destroy-on-close
    >
      <div v-loading="dagLoading" class="dag-modal-body">
        <div class="dag-toolbar">
          <el-tag :type="dagResult?.valid ? 'success' : 'danger'" effect="light" size="large">
            {{ dagResult?.summary || '点击下方按钮执行 Kahn 拓扑环路校验' }}
          </el-tag>
          <div style="display: flex; gap: 8px;">
            <el-button size="small" type="primary" plain @click="openDagDialog(false)">校验真实在架图谱</el-button>
            <el-button size="small" type="warning" plain @click="openDagDialog(true)">模拟环路冲突检测</el-button>
          </div>
        </div>

        <div v-if="dagSvgLayout.nodes.length" class="dag-canvas-wrap">
          <svg :viewBox="`0 0 ${dagSvgLayout.width} ${dagSvgLayout.height}`" class="dag-svg">
            <defs>
              <marker id="dag-arrow" markerWidth="8" markerHeight="6" refX="7" refY="3" orient="auto">
                <polygon points="0 0, 8 3, 0 6" fill="#94a3b8" />
              </marker>
              <marker id="dag-arrow-red" markerWidth="8" markerHeight="6" refX="7" refY="3" orient="auto">
                <polygon points="0 0, 8 3, 0 6" fill="#ef4444" />
              </marker>
            </defs>
            <line
              v-for="(e, idx) in dagSvgLayout.edges"
              :key="'e-' + idx"
              :x1="e.x1" :y1="e.y1" :x2="e.x2" :y2="e.y2"
              :stroke="e.isCycle ? '#ef4444' : '#94a3b8'"
              :stroke-width="e.isCycle ? 2.2 : 1.5"
              :marker-end="e.isCycle ? 'url(#dag-arrow-red)' : 'url(#dag-arrow)'"
            />
            <g v-for="n in dagSvgLayout.nodes" :key="n.id" :transform="`translate(${n.x}, ${n.y})`">
              <rect
                x="0" y="0" width="180" height="36" rx="8"
                :fill="n.isCycle ? '#fef2f2' : '#ffffff'"
                :stroke="n.isCycle ? '#ef4444' : '#2563eb'"
                stroke-width="1.4"
              />
              <text x="10" y="22" font-size="11.5" :fill="n.isCycle ? '#b91c1c' : '#0f172a'">
                D{{ n.difficulty }} · {{ (n.name || '').slice(0, 11) }}
              </text>
            </g>
          </svg>
        </div>

        <div v-if="dagResult?.cycleNodes?.length" class="dag-cycle-alert">
          ⚠️ 检出循环依赖节点：{{ dagResult.cycleNodes.map(c => `${c.name}(#${c.id})`).join(' ⇄ ') }}
        </div>
      </div>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, SuccessFilled } from '@element-plus/icons-vue'
import { getTypeAll } from '@/api/api'
import { getTeacherser } from '@/api/teacher'
import { getCoursesPage, getCourseStatistics, baseInfoSave, baseUpShelf, baseDownShelf, baseBeforeUpShelf, deleteCourses, validateCourseDag } from '@/api/curriculum'
import defaultCover from '@/assets/images/courses/default-cover.svg'

// 分类数据
const categories = ref([])

// 教师数据
const teachers = ref([])

// 统计卡片 (真实数据库全量状态对齐)
const courseStats = reactive({
  total: 0,
  published: 0,
  pending: 0,
  offline: 0,
  finished: 0
})

const statCards = computed(() => [
  { label: '课程总数', value: courseStats.total, bgColor: '#2563eb' },
  { label: '已上架', value: courseStats.published, bgColor: '#16a34a' },
  { label: '待上架', value: courseStats.pending, bgColor: '#ea580c' },
  { label: '已下架', value: courseStats.offline, bgColor: '#64748b' },
  { label: '已完结', value: courseStats.finished, bgColor: '#0d9488' }
])

const handleImgError = (e, item) => {
  if (item) item.cover = defaultCover
  if (e?.target && e.target.src !== defaultCover) {
    e.target.src = defaultCover
  }
}

// 搜索
const searchForm = reactive({
  categoryId: '',
  keyword: ''
})
const activeTab = ref('all')

// 分页
const pagination = reactive({
  page: 1,
  pageSize: 10,
  total: 0
})

// 课程列表
const courseList = ref([])
const loading = ref(false)

// 课程先修知识图谱 DAG 校验弹窗状态
const dagDialogVisible = ref(false)
const dagLoading = ref(false)
const dagResult = ref(null)

const openDagDialog = async (simulateCycle = false) => {
  dagDialogVisible.value = true
  dagLoading.value = true
  try {
    const payload = simulateCycle ? {
      nodes: [
        { id: '101', name: 'Java核心基础', difficulty: 1 },
        { id: '102', name: 'SpringBoot微服务', difficulty: 2 },
        { id: '103', name: '分布式高并发治理', difficulty: 3 }
      ],
      edges: [
        { from: '101', to: '102' },
        { from: '102', to: '103' },
        { from: '103', to: '101' }
      ]
    } : {}
    const res = await validateCourseDag(payload)
    dagResult.value = res?.data || res
  } catch (err) {
    ElMessage.error('知识图谱 DAG 校验调用失败')
  } finally {
    dagLoading.value = false
  }
}

const dagSvgLayout = computed(() => {
  const rawNodes = (dagResult.value?.nodes || []).slice(0, 15)
  const rawEdges = dagResult.value?.edges || []
  const cycleSet = new Set((dagResult.value?.cycleNodes || []).map(c => String(c.id)))
  const cols = { 1: [], 2: [], 3: [] }
  rawNodes.forEach(n => {
    const d = [1, 2, 3].includes(Number(n.difficulty)) ? Number(n.difficulty) : 2
    cols[d].push(n)
  })
  const posMap = {}
  const positioned = []
  const colX = { 1: 24, 2: 290, 3: 556 }
  let maxRows = 1
  ;[1, 2, 3].forEach(d => {
    maxRows = Math.max(maxRows, cols[d].length)
    cols[d].forEach((n, idx) => {
      const item = { ...n, x: colX[d], y: 20 + idx * 54, isCycle: cycleSet.has(String(n.id)) }
      posMap[String(n.id)] = item
      positioned.push(item)
    })
  })
  const edges = rawEdges
    .filter(e => posMap[String(e.from)] && posMap[String(e.to)])
    .map(e => {
      const a = posMap[String(e.from)]
      const b = posMap[String(e.to)]
      const forward = a.x <= b.x
      return {
        x1: forward ? a.x + 180 : a.x,
        y1: a.y + 18,
        x2: forward ? b.x : b.x + 180,
        y2: b.y + 18,
        isCycle: cycleSet.has(String(e.from)) && cycleSet.has(String(e.to))
      }
    })
  return { width: 760, height: Math.max(220, maxRows * 56 + 32), nodes: positioned, edges }
})

// 弹窗
const dialogVisible = ref(false)
const dialogTitle = ref('')
const formRef = ref(null)
const formData = reactive({
  id: null,
  title: '',
  categoryId: '',
  teacherId: '',
  price: 0,
  lessons: 1,
  description: ''
})
const formRules = {
  title: [{ required: true, message: '请输入课程名称', trigger: 'blur' }],
  categoryId: [{ required: true, message: '请选择分类', trigger: 'change' }],
  teacherId: [{ required: true, message: '请选择教师', trigger: 'change' }]
}

// 上架弹窗
const publishDialogVisible = ref(false)
const currentCourse = ref(null)

const normalizeCategory = item => ({ id: item.id, name: item.name || item.categoryName })
const normalizeCourse = item => ({
  ...item,
  title: item.title || item.courseName,
  cover: item.cover || item.coverUrl || defaultCover,
  lessons: item.lessons ?? item.lessonCount ?? 0,
  learners: item.learners ?? item.learnerCount ?? 0,
  price: Number(item.price ?? 0),
  teacherName: item.teacherName || '讲师团队'
})

const loadReferenceData = async () => {
  try {
    const [categoryRes, teacherRes] = await Promise.all([
      getTypeAll({ admin: true, includeDisabled: true }),
      getTeacherser({ pageNo: 1, pageSize: 200 })
    ])
    const categoryData = categoryRes?.data?.list || categoryRes?.data || []
    categories.value = Array.isArray(categoryData) ? categoryData.flatMap(item => [normalizeCategory(item), ...(item.children || []).map(normalizeCategory)]) : []
    const teacherData = teacherRes?.data?.list || teacherRes?.data || []
    teachers.value = (Array.isArray(teacherData) ? teacherData : []).map(item => ({ id: item.id, nickname: item.nickname || item.name || item.teacherName }))
  } catch (error) {
    ElMessage.warning('分类或教师加载失败，课程列表仍可查看')
  }
}

const getCourseList = async () => {
  loading.value = true
  try {
    const params = {
      pageNo: pagination.page,
      pageSize: pagination.pageSize,
      keyword: searchForm.keyword,
      admin: true
    }
    if (activeTab.value !== 'all') params.status = Number(activeTab.value)
    if (searchForm.categoryId) params.categoryId = searchForm.categoryId
    const res = await getCoursesPage(params)
    if (res?.code !== 200) throw new Error(res?.msg || res?.data?.msg || '课程加载失败')
    const data = res.data?.list || res.data?.rows || res.data || []
    courseList.value = (Array.isArray(data) ? data : []).map(normalizeCourse)
    pagination.total = Number(res.data?.total ?? res.total ?? courseList.value.length)
  } catch (error) { ElMessage.error(error?.message || '课程加载失败') }
  finally { loading.value = false }
}

const loadCourseStats = async () => {
  try {
    const res = await getCourseStatistics()
    if (res?.code === 200 && res.data) {
      courseStats.total = Number(res.data.total ?? 0)
      courseStats.published = Number(res.data.published ?? 0)
      courseStats.pending = Number(res.data.pending ?? 0)
      courseStats.offline = Number(res.data.offline ?? 0)
      courseStats.finished = Number(res.data.finished ?? 0)
      return
    }
  } catch (error) {
    console.warn('获取课程统计接口未响应，采用聚合查询兜底', error)
  }
  try {
    const [totalRes, pubRes, pendRes, offRes, finRes] = await Promise.all([
      getCoursesPage({ pageNo: 1, pageSize: 1, admin: true }),
      getCoursesPage({ pageNo: 1, pageSize: 1, status: 1, admin: true }),
      getCoursesPage({ pageNo: 1, pageSize: 1, status: 0, admin: true }),
      getCoursesPage({ pageNo: 1, pageSize: 1, status: 2, admin: true }),
      getCoursesPage({ pageNo: 1, pageSize: 1, status: 3, admin: true })
    ])
    courseStats.total = Number(totalRes.data?.total ?? 0)
    courseStats.published = Number(pubRes.data?.total ?? 0)
    courseStats.pending = Number(pendRes.data?.total ?? 0)
    courseStats.offline = Number(offRes.data?.total ?? 0)
    courseStats.finished = Number(finRes.data?.total ?? 0)
  } catch (e) {
    console.error('兜底统计加载失败', e)
  }
}

// Tab 切换

const courseFilterChips = computed(() => [
  { label: '全部课程', value: 'all', count: courseStats.total },
  { label: '已上架', value: '1', count: courseStats.published },
  { label: '待上架', value: '0', count: courseStats.pending },
  { label: '已下架', value: '2', count: courseStats.offline },
  { label: '已完结', value: '3', count: courseStats.finished }
])

const handleCourseChip = (val) => {
  activeTab.value = val
  handleTabChange(val)
}

const handleTabChange = () => {
  pagination.page = 1
  getCourseList()
}

// 搜索
const handleSearch = () => {
  pagination.page = 1
  getCourseList()
}

// 重置
const handleReset = () => {
  searchForm.categoryId = ''
  searchForm.keyword = ''
  handleSearch()
}

// 分页
const handleSizeChange = () => {
  pagination.page = 1
  getCourseList()
}

const handleCurrentChange = () => {
  getCourseList()
}

// 新增
const handleAdd = () => {
  dialogTitle.value = '新增课程'
  Object.assign(formData, { id: null, title: '', categoryId: '', teacherId: '', price: 0, lessons: 1, description: '' })
  dialogVisible.value = true
}

// 编辑
const handleEdit = (row) => {
  dialogTitle.value = '编辑课程'
  Object.assign(formData, row)
  dialogVisible.value = true
}

// 提交
const handleSubmit = async () => {
  if (!formRef.value || !(await formRef.value.validate().catch(() => false))) return
  try {
    const res = await baseInfoSave({
      id: formData.id,
      name: formData.title,
      categoryId: formData.categoryId,
      thirdCateId: formData.categoryId,
      teacherId: formData.teacherId,
      price: Number(formData.price || 0),
      lessons: Number(formData.lessons || 0),
      description: formData.description,
      introduce: formData.description,
      detail: formData.description,
      free: Number(formData.price || 0) === 0
    })
    if (res?.code !== 200) throw new Error(res?.msg || res?.data?.msg || '保存失败')
    ElMessage.success(formData.id ? '编辑成功' : '新增成功')
    dialogVisible.value = false
    await Promise.all([getCourseList(), loadCourseStats()])
  } catch (error) { ElMessage.error(error?.message || '保存失败') }
}

// 上架
const handlePublish = (row) => {
  currentCourse.value = row
  publishDialogVisible.value = true
}

// 确认上架
const confirmPublish = async () => {
  if (!currentCourse.value) return
  try {
    const check = await baseBeforeUpShelf(currentCourse.value.id)
    if (check?.code !== 200 || check.data?.pass === false) throw new Error(check?.msg || check?.data?.errors?.join('、') || '课程暂不能上架')
    const res = await baseUpShelf({ id: currentCourse.value.id })
    if (res?.code !== 200) throw new Error(res?.msg || res?.data?.msg || '上架失败')
    ElMessage.success('课程已上架'); publishDialogVisible.value = false; await Promise.all([getCourseList(), loadCourseStats()])
  } catch (error) { ElMessage.error(error?.message || '上架失败') }
}

// 下架
const handleUnpublish = row => ElMessageBox.confirm('确定要下架该课程吗？', '提示', { type: 'warning' }).then(async () => {
  try {
    const res = await baseDownShelf({ id: row.id })
    if (res?.code !== 200) throw new Error(res?.msg || res?.data?.msg || '下架失败')
    ElMessage.success('课程已下架'); await Promise.all([getCourseList(), loadCourseStats()])
  } catch (error) { ElMessage.error(error?.message || '下架失败') }
}).catch(() => {})

// 删除
const handleDelete = row => ElMessageBox.confirm('确定要删除该课程吗？', '提示', { type: 'warning' }).then(async () => {
  try {
    const res = await deleteCourses(row.id)
    if (res?.code !== 200) throw new Error(res?.msg || res?.data?.msg || '删除失败')
    ElMessage.success('删除成功'); await Promise.all([getCourseList(), loadCourseStats()])
  } catch (error) { ElMessage.error(error?.message || '删除失败') }
}).catch(() => {})

// 状态类型
const getStatusType = (status) => {
  const map = { 0: 'info', 1: 'success', 2: 'warning', 3: 'danger' }
  return map[status] || 'info'
}

// 状态文本
const formatDateTime = (val) => {
  if (!val) return "-"
  return String(val).replace("T", " ").replace(/\.\d+$/, "").slice(0, 19)
}

const getStatusText = (status) => {
  const map = { 0: '待上架', 1: '已上架', 2: '已下架', 3: '已完结' }
  return map[status] || '未知'
}

onMounted(async () => {
  await loadReferenceData()
  await Promise.all([getCourseList(), loadCourseStats()])
})
</script>

<style scoped>
.course-management {
  padding: 20px;
}

.stat-cards {
  display: grid;
  grid-template-columns: repeat(5, 1fr);
  gap: 16px;
  margin-bottom: 20px;
}

.stat-card {
  border-radius: 8px;
  border: 1px solid #e2e8f0;
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.03);
}

.stat-card-content {
  display: flex;
  align-items: center;
  gap: 14px;
}

.stat-icon {
  width: 44px;
  height: 44px;
  border-radius: 8px;
  display: flex;
  align-items: center;
  justify-content: center;
}

.stat-number {
  font-size: 18px;
  font-weight: 700;
  color: #fff;
}

.stat-label {
  font-size: 13px;
  color: #64748b;
  font-weight: 500;
}

.search-card {
  margin-bottom: 20px;
}

.table-card :deep(.el-card__body) {
  padding: 0;
}

.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.course-info {
  display: flex;
  align-items: center;
  gap: 12px;
}

.course-cover {
  width: 80px;
  height: 45px;
  border-radius: 6px;
  object-fit: cover;
}

.course-detail {
  flex: 1;
}

.course-title {
  font-size: 14px;
  font-weight: 600;
  color: #303133;
  margin-bottom: 4px;
}

.course-meta {
  font-size: 12px;
  color: #909399;
}

.price {
  color: #f56c6c;
  font-weight: 600;
}

.pagination {
  display: flex;
  justify-content: flex-end;
  padding: 20px;
}

.publish-confirm {
  text-align: center;
  padding: 20px;
}

.publish-confirm p {
  margin: 16px 0 8px;
  font-size: 16px;
}

.publish-confirm .tip {
  font-size: 13px;
  color: #909399;
}

.search-flex-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 16px;
}
.search-right-form {
  display: flex;
  align-items: center;
  gap: 10px;
}

.dag-modal-body {
  display: flex;
  flex-direction: column;
  gap: 14px;
}
.dag-toolbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
}
.dag-canvas-wrap {
  background: #f8fafc;
  border: 1px solid #e2e8f0;
  border-radius: 10px;
  padding: 10px;
  overflow-x: auto;
}
.dag-svg {
  width: 100%;
  min-width: 680px;
  height: auto;
  display: block;
}
.dag-cycle-alert {
  padding: 10px 14px;
  background: #fef2f2;
  border: 1px solid #fecaca;
  border-radius: 8px;
  color: #b91c1c;
  font-size: 13px;
  font-weight: 500;
}

</style>
