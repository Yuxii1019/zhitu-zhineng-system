<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { api } from '@/api'
import PageHeader from '@/components/PageHeader.vue'
import EmptyState from '@/components/EmptyState.vue'
import TrustBadge from '@/components/TrustBadge.vue'
import ProgressBar from '@/components/ProgressBar.vue'
import AppIcon from '@/components/AppIcon.vue'

const jobs = ref<any[]>([])
const documents = ref<any[]>([])
const dataQuality = ref<any>({})

const rawOverview = ref<any>({
  connected: false,
  rawTable: 'dataset_job_raw',
  rawTotal: 0,
  holdoutYear: 2026,
  holdoutTarget: 1000,
  holdoutRows: 0,
  trainingTarget: 0,
  governedRows: 0,
  remainingRows: 0,
  validRows: 0,
  duplicateRows: 0,
  lowQualityRows: 0,
  deletedRows: 0,
  skillRelations: 0,
  progress: 0,
  readyForAnalysis: false,
  snapshotReady: false,
  fullGovernanceComplete: false,
  analysisMinGovernedRows: 100,
  snapshotVersion: 0,
  minimumQuality: 0.45,
  schema: {},
  latestRun: {},
  quality: {}
})

const rawProgressState = ref<any>({
  connected: false,
  status: 'CONNECTING',
  running: false,
  pauseRequested: false,
  processedCount: 0,
  validCount: 0,
  failedCount: 0,
  lastRawId: 0,
  targetCount: 0,
  holdoutRows: 0,
  holdoutTarget: 1000,
  rawTotalApprox: 0,
  remainingCount: 0,
  progress: 0,
  readyForAnalysis: false,
  snapshotReady: false,
  fullGovernanceComplete: false,
  analysisMinGovernedRows: 100,
  snapshotVersion: 0,
  currentStage: '',
  batchSize: 0
})

const loading = ref(false)
const rawOverviewLoading = ref(true)
const rawProgressLoading = ref(true)
const dataLoading = ref(false)
const actionLoading = ref(false)
const rawError = ref('')
const batchSize = ref(100)
const url = ref('')

const managedJobs = ref<any[]>([])
const managementLoading = ref(false)
const managementError = ref('')
const managePage = ref(1)
const manageSize = ref(30)
const manageTotal = ref(0)
const manageTotalPages = ref(0)
const manageKeyword = ref('')
const manageYear = ref<number | null>(null)
const manageState = ref('ACTIVE')

let progressPoller: number | undefined
let overviewPoller: number | undefined
let managementPoller: number | undefined

const editVisible = ref(false)
const editLoading = ref(false)
const editForm = ref<any>({})
const editSkills = ref<any[]>([])
const newSkill = ref({ skillName: '', requirementType: 'REQUIRED', techStack: '', category: '' })

const parsedCount = computed(() => jobs.value.filter(item => item.parsed).length)
const parsedPercent = computed(() => jobs.value.length ? Math.round(parsedCount.value / jobs.value.length * 100) : 0)

const latestStatus = computed(() => {
  const status = String(rawProgressState.value?.status || rawOverview.value?.latestRun?.status || '').toUpperCase()
  if (rawError.value && !rawProgressState.value?.connected) return 'OFFLINE'
  if (rawProgressLoading.value && !rawProgressState.value?.connected) return 'CONNECTING'
  if (fullGovernanceComplete.value) return 'COMPLETED'
  return status || 'IDLE'
})

const isRawRunning = computed(() =>
  Boolean(rawProgressState.value?.running) || latestStatus.value === 'RUNNING' || latestStatus.value === 'PAUSING'
)

const rawReady = computed(() =>
  Boolean(
    rawProgressState.value?.snapshotReady
    || rawOverview.value?.snapshotReady
    || rawProgressState.value?.readyForAnalysis
    || rawOverview.value?.readyForAnalysis
  )
)

const fullGovernanceComplete = computed(() =>
  Boolean(
    rawProgressState.value?.fullGovernanceComplete
    || rawOverview.value?.fullGovernanceComplete
  )
)

const snapshotVersion = computed(() =>
  Number(
    rawProgressState.value?.snapshotVersion
    || rawOverview.value?.snapshotVersion
    || 0
  )
)

const rawProgress = computed(() => {
  const value = Number(rawProgressState.value?.progress ?? rawOverview.value?.progress ?? 0)
  return Math.round(value * 10000) / 100
})

const rawTotalDisplay = computed(() =>
  Number(rawOverview.value?.rawTotal || rawProgressState.value?.rawTotalApprox || 0)
)
const targetDisplay = computed(() =>
  Number(rawOverview.value?.trainingTarget || rawProgressState.value?.targetCount || 0)
)
const governedDisplay = computed(() =>
  Number(rawProgressState.value?.processedCount || rawOverview.value?.governedRows || 0)
)
const validDisplay = computed(() =>
  Number(rawProgressState.value?.validCount || rawOverview.value?.validRows || 0)
)
const holdoutDisplay = computed(() =>
  Number(rawOverview.value?.holdoutRows || rawProgressState.value?.holdoutRows || 0)
)
const holdoutTargetDisplay = computed(() =>
  Number(rawOverview.value?.holdoutTarget || rawProgressState.value?.holdoutTarget || 1000)
)
const remainingDisplay = computed(() =>
  Number(rawProgressState.value?.remainingCount || rawOverview.value?.remainingRows || Math.max(0, targetDisplay.value - governedDisplay.value))
)
const currentStage = computed(() =>
  rawProgressState.value?.currentStage || rawOverview.value?.latestRun?.current_stage || '等待读取治理状态'
)

function fmtInt(value: unknown) {
  return new Intl.NumberFormat('zh-CN').format(Number(value || 0))
}

function pct(value: unknown) {
  return `${Math.round(Number(value || 0) * 100)}%`
}

function fieldLabel(value: unknown) {
  return value == null || value === '' ? '正在读取 / 未检测到' : String(value)
}

function requirementLabel(value: unknown) {
  const type = String(value || '').toUpperCase()
  if (type === 'REQUIRED') return '必备'
  if (type === 'BONUS' || type === 'PREFERRED') return '加分'
  return '提及'
}

function stateLabel(row: any) {
  if (row.is_deleted) return '已删除'
  if (row.manual_modified) return '人工修订'
  return row.valid_for_analysis ? '可分析' : (row.governance_status || '待复核')
}

function stateClass(row: any) {
  if (row.is_deleted) return 'risk'
  if (row.valid_for_analysis) return 'good'
  return 'warn'
}

async function loadDemoJobs() {
  try {
    jobs.value = await api.jobs(300) as unknown as any[]
  } catch {
    jobs.value = []
  }
}

async function loadDataSources() {
  dataLoading.value = true
  try {
    const [docs, quality] = await Promise.all([api.documents(60), api.quality()])
    documents.value = docs as unknown as any[]
    dataQuality.value = quality || {}
  } catch (err: any) {
    ElMessage.error(err.message)
  } finally {
    dataLoading.value = false
  }
}

/**
 * 轻量进度接口：页面一打开就调用，并且每 2 秒轮询。
 * 它不会扫描百万原表，因此不会阻塞整个治理板块的出现。
 */
async function loadRawProgress() {
  try {
    const data: any = await api.rawGovernanceProgress()
    rawProgressState.value = { ...rawProgressState.value, ...(data || {}), connected: true }
    rawError.value = ''
  } catch (err: any) {
    rawError.value = err.message || '无法连接百万岗位数据库'
    rawProgressState.value = { ...rawProgressState.value, connected: false, status: 'OFFLINE', running: false }
  } finally {
    rawProgressLoading.value = false
  }
}

/**
 * 完整统计只在首次进入、手动刷新及低频定时刷新时调用。
 */
async function loadRawOverview() {
  rawOverviewLoading.value = true
  try {
    const data: any = await api.rawGovernanceOverview()
    rawOverview.value = { ...rawOverview.value, ...(data || {}), connected: true }
    rawError.value = ''
  } catch (err: any) {
    rawError.value = err.message || '无法读取百万岗位完整统计'
  } finally {
    rawOverviewLoading.value = false
  }
}

/**
 * 已治理 JD 管理与治理任务完全解耦。
 * 不论 RUNNING / PAUSED / COMPLETED / IDLE，只要 MySQL 可访问就允许查询和人工修改。
 */
async function loadGovernedJobs(resetPage = false) {
  if (resetPage) managePage.value = 1
  managementLoading.value = true
  managementError.value = ''
  try {
    const result: any = await api.governedJobs({
      page: managePage.value,
      size: manageSize.value,
      year: manageYear.value,
      keyword: manageKeyword.value,
      state: manageState.value
    })
    managedJobs.value = result?.items || []
    manageTotal.value = Number(result?.total || 0)
    manageTotalPages.value = Number(result?.totalPages || 0)
  } catch (err: any) {
    managementError.value = err.message || '无法读取已治理 JD'
  } finally {
    managementLoading.value = false
  }
}

async function refreshAll() {
  await Promise.allSettled([
    loadRawProgress(),
    loadRawOverview(),
    loadGovernedJobs(false),
    loadDataSources(),
    loadDemoJobs()
  ])
}

async function collectUrl() {
  if (!url.value.trim()) return
  dataLoading.value = true
  try {
    await api.importUrl(url.value.trim(), 'WEB')
    ElMessage.success('公开网页资料已进入数据治理区')
    url.value = ''
    await loadDataSources()
  } catch (err: any) {
    ElMessage.error(err.message)
  } finally {
    dataLoading.value = false
  }
}

async function choose(event: Event, type: 'csv' | 'file') {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  if (!file) return
  dataLoading.value = true
  try {
    if (type === 'csv') {
      const result: any = await api.importCsv(file)
      ElMessage.success(`新增岗位 JD 已导入 ${result?.inserted ?? 0} 条，可在本页下方执行即时解析`)
      await loadDemoJobs()
    } else {
      await api.uploadData(file, 'REPORT')
      ElMessage.success('行业资料 / 岗位标准已接入证据库')
    }
    await loadDataSources()
  } catch (err: any) {
    ElMessage.error(err.message)
  } finally {
    dataLoading.value = false
    input.value = ''
  }
}

async function startRaw() {
  actionLoading.value = true
  try {
    const result: any = await api.startRawGovernance(batchSize.value, false)
    ElMessage.success(result?.message || '百万 JD 连续治理已启动')
    await Promise.allSettled([loadRawProgress(), loadRawOverview(), loadGovernedJobs(false)])
  } catch (err: any) {
    ElMessage.error(err.message)
  } finally {
    actionLoading.value = false
  }
}

async function pauseRaw() {
  actionLoading.value = true
  try {
    const result: any = await api.pauseRawGovernance()
    ElMessage.success(result?.message || '已请求暂停')
    await loadRawProgress()
  } catch (err: any) {
    ElMessage.error(err.message)
  } finally {
    actionLoading.value = false
  }
}

async function resumeRaw() {
  actionLoading.value = true
  try {
    const result: any = await api.resumeRawGovernance(batchSize.value)
    ElMessage.success(result?.message || '治理任务已继续')
    await Promise.allSettled([loadRawProgress(), loadGovernedJobs(false)])
  } catch (err: any) {
    ElMessage.error(err.message)
  } finally {
    actionLoading.value = false
  }
}

async function parseDemo() {
  loading.value = true
  try {
    const result: any = await api.parseAll()
    ElMessage.success(`已解析 ${result.parsed} 条新增 / 系统内 JD`)
    await loadDemoJobs()
  } catch (err: any) {
    ElMessage.error(err.message)
  } finally {
    loading.value = false
  }
}

async function openEdit(row: any) {
  if (row.is_deleted) return
  editLoading.value = true
  try {
    const detail: any = await api.governedJob(Number(row.raw_job_id))
    const job = detail.job || {}
    editForm.value = {
      rawJobId: Number(job.raw_job_id),
      titleStandard: job.title_standard || '',
      company: job.company || '',
      city: job.city || '',
      publishedYear: job.published_year || null,
      techStack: job.tech_stack || '',
      levelName: job.level_name || '',
      descriptionClean: job.description_clean || '',
      validForAnalysis: Boolean(job.valid_for_analysis)
    }
    editSkills.value = detail.skills || []
    newSkill.value = { skillName: '', requirementType: 'REQUIRED', techStack: '', category: '' }
    editVisible.value = true
  } catch (err: any) {
    ElMessage.error(err.message)
  } finally {
    editLoading.value = false
  }
}

async function reloadEditDetail() {
  if (!editForm.value.rawJobId) return
  const detail: any = await api.governedJob(Number(editForm.value.rawJobId))
  editSkills.value = detail.skills || []
}

async function saveEdit() {
  if (!editForm.value.rawJobId) return
  editLoading.value = true
  try {
    await api.updateGovernedJob(Number(editForm.value.rawJobId), {
      titleStandard: editForm.value.titleStandard,
      company: editForm.value.company,
      city: editForm.value.city,
      publishedYear: editForm.value.publishedYear ? Number(editForm.value.publishedYear) : null,
      techStack: editForm.value.techStack,
      levelName: editForm.value.levelName,
      descriptionClean: editForm.value.descriptionClean,
      validForAnalysis: Boolean(editForm.value.validForAnalysis)
    })
    ElMessage.success('JD 已更新；人工结果已锁定，后续自动治理不会覆盖')
    await Promise.allSettled([reloadEditDetail(), loadGovernedJobs(false), loadRawOverview()])
  } catch (err: any) {
    ElMessage.error(err.message)
  } finally {
    editLoading.value = false
  }
}

async function addSkill() {
  if (!editForm.value.rawJobId || !newSkill.value.skillName.trim()) return
  editLoading.value = true
  try {
    await api.addGovernedSkill(Number(editForm.value.rawJobId), {
      skillName: newSkill.value.skillName.trim(),
      requirementType: newSkill.value.requirementType,
      techStack: newSkill.value.techStack.trim() || null,
      category: newSkill.value.category.trim() || null,
      confidence: 1
    })
    newSkill.value = { skillName: '', requirementType: 'REQUIRED', techStack: '', category: '' }
    await Promise.allSettled([reloadEditDetail(), loadGovernedJobs(false)])
    ElMessage.success('能力项已添加并标记为 MANUAL，自动治理不会覆盖')
  } catch (err: any) {
    ElMessage.error(err.message)
  } finally {
    editLoading.value = false
  }
}

async function removeSkill(skill: any) {
  if (!editForm.value.rawJobId) return
  if (!window.confirm(`确认删除能力项“${skill.skill_name}”吗？`)) return
  editLoading.value = true
  try {
    await api.deleteGovernedSkill(Number(editForm.value.rawJobId), Number(skill.id))
    await Promise.allSettled([reloadEditDetail(), loadGovernedJobs(false)])
    ElMessage.success('能力项已删除')
  } catch (err: any) {
    ElMessage.error(err.message)
  } finally {
    editLoading.value = false
  }
}

async function deleteRow(row: any) {
  const name = row.title_standard || row.title_raw || `Raw #${row.raw_job_id}`
  if (!window.confirm(`确认从分析层删除 JD“${name}”吗？\n\n原始 dataset_job_raw 记录仍会保留，不会破坏原始证据。`)) return
  try {
    await api.deleteGovernedJob(Number(row.raw_job_id))
    if (editForm.value.rawJobId === Number(row.raw_job_id)) editVisible.value = false
    await Promise.allSettled([loadGovernedJobs(false), loadRawOverview()])
    ElMessage.success('JD 已从后续分析中删除，原始数据仍保留')
  } catch (err: any) {
    ElMessage.error(err.message)
  }
}

function searchManagedJobs() {
  loadGovernedJobs(true)
}

function resetManagedFilters() {
  manageKeyword.value = ''
  manageYear.value = null
  manageState.value = 'ACTIVE'
  manageSize.value = 30
  loadGovernedJobs(true)
}

async function changePage(next: number) {
  const upper = Math.max(1, manageTotalPages.value || 1)
  managePage.value = Math.max(1, Math.min(next, upper))
  await loadGovernedJobs(false)
}

function startPolling() {
  if (progressPoller) window.clearInterval(progressPoller)
  progressPoller = window.setInterval(() => {
    loadRawProgress()
  }, 2000)

  if (overviewPoller) window.clearInterval(overviewPoller)
  overviewPoller = window.setInterval(() => {
    loadRawOverview()
  }, 30000)

  if (managementPoller) window.clearInterval(managementPoller)
  managementPoller = window.setInterval(() => {
    if (isRawRunning.value && !editVisible.value && managePage.value === 1 && !manageKeyword.value.trim()) {
      loadGovernedJobs(false)
    }
  }, 10000)
}

onMounted(() => {
  // 不串行等待。页面骨架立即渲染，四类数据源并行加载。
  loadRawProgress()
  loadRawOverview()
  loadGovernedJobs(false)
  loadDataSources()
  loadDemoJobs()
  startPolling()
})

onUnmounted(() => {
  if (progressPoller) window.clearInterval(progressPoller)
  if (overviewPoller) window.clearInterval(overviewPoller)
  if (managementPoller) window.clearInterval(managementPoller)
})
</script>

<template>
  <div>
    <PageHeader
      eyebrow="数据治理智能体 × 岗位洞察智能体"
      title="数据接入、治理与 JD 结构化解析"
      description="数据与解析合并为一个工作台：百万治理任务与人工数据管理彻底解耦。V10 采用 100 条一批的增量快照机制，每完成 100 条治理记录，各业务页面刷新或重新分析即可使用最新数据。"
    >
      <button class="button secondary" type="button" :disabled="dataLoading" @click="refreshAll">
        <AppIcon name="refresh" :size="16" /> 刷新全部
      </button>

      <button
        v-if="latestStatus === 'PAUSED' && !isRawRunning"
        class="button primary"
        type="button"
        :disabled="actionLoading"
        @click="resumeRaw"
      >
        <AppIcon name="play" :size="16" /> 从断点继续
      </button>

      <button
        v-else-if="isRawRunning"
        class="button danger"
        type="button"
        :disabled="actionLoading"
        @click="pauseRaw"
      >
        <AppIcon name="pulse" :size="16" /> 安全暂停
      </button>

      <button
        v-else
        class="button primary"
        type="button"
        :disabled="actionLoading || fullGovernanceComplete || latestStatus === 'OFFLINE' || latestStatus === 'CONNECTING'"
        @click="startRaw"
      >
        <AppIcon name="play" :size="16" /> {{ fullGovernanceComplete ? '训练数据已治理完成' : '开始连续治理' }}
      </button>
    </PageHeader>

    <!-- 01 数据接入：固定显示 -->
    <section class="surface integrated-data-panel" v-reveal>
      <header class="surface-head">
        <div>
          <span class="eyebrow">01 · 数据接入</span>
          <h2>新增数据进入同一解析工作台</h2>
          <p>新增岗位 CSV 会进入系统内待解析 JD；PDF/Word/网页用于行业资料、岗位标准和可信证据补充。</p>
        </div>
        <span class="status-badge good">DATA + PARSING MERGED</span>
      </header>

      <div class="import-grid embedded-import-grid">
        <label class="import-card primary-import">
          <input type="file" accept=".csv" @change="choose($event, 'csv')" />
          <span class="import-icon"><AppIcon name="database" :size="23" /></span>
          <div><h2>导入新增岗位 JD</h2><p>CSV 导入后会出现在本页“系统内即时解析记录”，可继续执行结构化解析。</p></div>
          <span class="button dark">选择 CSV</span>
        </label>
        <label class="import-card">
          <input type="file" accept=".pdf,.doc,.docx,.txt,.html" @change="choose($event, 'file')" />
          <span class="import-icon"><AppIcon name="upload" :size="23" /></span>
          <div><h2>上传行业资料 / 岗位标准</h2><p>用于新岗位定义、人工审核与能力图谱的补充证据。</p></div>
          <span class="button secondary">选择文件</span>
        </label>
      </div>

      <div class="inline-form compact-web-form">
        <div class="input-with-icon">
          <AppIcon name="link" :size="17" />
          <input v-model="url" class="input" placeholder="https://example.com/job-or-report" @keydown.enter.prevent="collectUrl" />
        </div>
        <button class="button primary" type="button" :disabled="dataLoading || !url.trim()" @click="collectUrl">采集公开网页</button>
      </div>

      <div class="data-source-summary">
        <div><span>新增证据文档</span><b>{{ fmtInt(dataQuality.total) }}</b></div>
        <div><span>平均质量</span><b>{{ pct(dataQuality.avg_quality) }}</b></div>
        <div><span>近重复</span><b>{{ fmtInt(dataQuality.near_duplicates) }}</b></div>
        <div><span>低质量</span><b>{{ fmtInt(dataQuality.low_quality) }}</b></div>
      </div>

      <div class="recent-source-strip" v-if="documents.length">
        <span v-for="doc in documents.slice(0, 8)" :key="doc.id">
          <AppIcon name="file" :size="13" />
          {{ doc.source_name }}
          <small>{{ doc.status }}</small>
        </span>
      </div>
    </section>

    <!-- 02 百万治理：永远存在于 DOM，不再使用 v-if 整块隐藏 -->
    <section class="surface million-progress million-governance-shell" v-reveal>
      <header class="surface-head">
        <div>
          <span class="eyebrow">02 · 百万历史 JD 连续治理</span>
          <h2>百万训练 JD 连续治理与结构化解析</h2>
          <p>板块永久显示。页面打开后先读取轻量断点，再异步补充百万统计；不会再因为数据库统计较慢而“过很久才突然弹出”。</p>
        </div>
        <span
          class="status-badge"
          :class="latestStatus === 'COMPLETED' ? 'good' : latestStatus === 'OFFLINE' ? 'risk' : 'warn'"
        >
          {{ latestStatus }}
        </span>
      </header>

      <div v-if="rawProgressLoading && !rawProgressState.connected" class="governance-instant-state">
        <div class="governance-skeleton-grid">
          <div v-for="i in 4" :key="i" class="governance-skeleton-card">
            <span></span><b></b><small></small>
          </div>
        </div>
        <div class="governance-connecting-line">
          <span class="connecting-dot"></span>
          正在连接 career_data_governance，并读取最近治理断点……
        </div>
      </div>

      <div v-else-if="rawError && !rawProgressState.connected" class="governance-offline-state">
        <div>
          <b>百万数据源暂不可用</b>
          <p>{{ rawError }}</p>
        </div>
        <button class="button secondary" type="button" @click="loadRawProgress(); loadRawOverview(); loadGovernedJobs(false)">
          <AppIcon name="refresh" :size="15" />重新连接
        </button>
      </div>

      <template v-else>
        <section class="metric-row compact raw-governance-metrics embedded-governance-metrics">
          <article class="metric-card tone-mint">
            <span class="metric-label">原始岗位总量</span>
            <strong class="metric-value">{{ rawTotalDisplay ? fmtInt(rawTotalDisplay) : '—' }}</strong>
            <p>{{ rawOverview.rawTable || 'dataset_job_raw' }} · 原表只读</p>
          </article>
          <article class="metric-card tone-cream">
            <span class="metric-label">2026 最终测试集</span>
            <strong class="metric-value">{{ fmtInt(holdoutDisplay) }} / {{ fmtInt(holdoutTargetDisplay) }}</strong>
            <p>这些 ID 在训练治理阶段严格排除</p>
          </article>
          <article class="metric-card">
            <span class="metric-label">训练集已治理</span>
            <strong class="metric-value">{{ fmtInt(governedDisplay) }}</strong>
            <p>目标 {{ targetDisplay ? fmtInt(targetDisplay) : '读取中' }} · 剩余 {{ fmtInt(remainingDisplay) }}</p>
          </article>
          <article class="metric-card">
            <span class="metric-label">可用于后续分析</span>
            <strong class="metric-value">{{ fmtInt(validDisplay) }}</strong>
            <p>{{ rawOverview.skillRelations ? fmtInt(rawOverview.skillRelations) : '—' }} 条技能证据关系</p>
            <small v-if="rawReady" class="snapshot-ready-note">当前快照 V{{ fmtInt(snapshotVersion) }} 已可用于各业务模块</small>
          </article>
        </section>

        <div class="million-progress-body">
          <div class="progress-hero">
            <div>
              <span class="eyebrow">治理完成率</span>
              <strong>{{ rawProgress }}%</strong>
              <p>{{ currentStage }}</p>
            </div>
            <div class="progress-main">
              <div class="progress-label">
                <b>{{ fmtInt(governedDisplay) }} / {{ targetDisplay ? fmtInt(targetDisplay) : '—' }}</b>
                <span>仅训练池，不含 2026 Holdout</span>
              </div>
              <ProgressBar :value="rawProgress" tone="mint" />
              <div class="progress-mini-grid">
                <div><b>{{ fmtInt(validDisplay) }}</b><span>有效分析记录</span></div>
                <div><b>{{ fmtInt(rawOverview.duplicateRows) }}</b><span>重复模板记录</span></div>
                <div><b>{{ fmtInt(rawOverview.lowQualityRows) }}</b><span>低质量保留记录</span></div>
                <div><b>{{ rawOverview.quality?.avg_quality != null ? pct(rawOverview.quality.avg_quality) : '—' }}</b><span>平均质量分</span></div>
              </div>
            </div>
            <div class="batch-control">
              <label class="field">
                <span>每批处理数量</span>
                <select v-model.number="batchSize" class="select" :disabled="isRawRunning">
                  <option :value="100">100（推荐 · 每批形成一个可分析快照）</option>
                  <option :value="500">500</option>
                  <option :value="1000">1000</option>
                  <option :value="2000">2000</option>
                </select>
              </label>
              <small>推荐 100：每完成 100 条即提交一个新快照；之后刷新总览、探新、验证、演化、图谱、匹配等页面即可使用最新数据。</small>
            </div>
          </div>
        </div>

        <section class="two-column-grid governance-logic-grid embedded-governance-logic">
          <article class="governance-inner-card">
            <header class="governance-inner-head">
              <div><h3>自动识别原始表字段</h3><p>完整字段映射在后台异步读取，不阻塞治理进度板块出现。</p></div>
              <span class="status-badge" :class="rawOverviewLoading ? 'warn' : 'good'">{{ rawOverviewLoading ? 'READING' : 'SCHEMA DETECTED' }}</span>
            </header>
            <div class="schema-map">
              <div><span>岗位名称</span><b>{{ fieldLabel(rawOverview.schema?.title) }}</b></div>
              <div><span>企业名称</span><b>{{ fieldLabel(rawOverview.schema?.company) }}</b></div>
              <div><span>职位描述</span><b>{{ fieldLabel(rawOverview.schema?.description) }}</b></div>
              <div><span>发布日期</span><b>{{ fieldLabel(rawOverview.schema?.publishedAt) }}</b></div>
              <div><span>发布年份</span><b>{{ fieldLabel(rawOverview.schema?.publishedYear) }}</b></div>
              <div><span>来源平台</span><b>{{ fieldLabel(rawOverview.schema?.source) }}</b></div>
            </div>
          </article>

          <article class="governance-inner-card">
            <header class="governance-inner-head"><div><h3>每条 JD 的治理流水线</h3><p>自动治理与人工修订相互独立。</p></div></header>
            <div class="governance-steps compact-governance-steps">
              <div><span>01</span><p><b>字段统一</b>：统一岗位、企业、描述、城市和年份。</p></div>
              <div><span>02</span><p><b>清洗去噪</b>：去除 HTML、广告、联系方式和异常空白。</p></div>
              <div><span>03</span><p><b>结构化解析</b>：抽取岗位、技术栈、级别、薪资和技能。</p></div>
              <div><span>04</span><p><b>质量可信</b>：计算质量、时滞和分析准入。</p></div>
              <div><span>05</span><p><b>重复降权</b>：保留数据但降低重复模板证据权重。</p></div>
              <div><span>06</span><p><b>人工优先</b>：人工 JD/技能一经修改，自动治理不得覆盖。</p></div>
            </div>
          </article>
        </section>
      </template>
    </section>

    <!-- 03 人工数据管理：永久显示、与治理任务状态完全解耦 -->
    <section class="surface table-surface governed-management-panel" v-reveal>
      <header class="surface-head">
        <div>
          <span class="eyebrow">03 · 已治理 JD 数据管理</span>
          <h2>随时检索、修改、删除 JD 与能力项</h2>
          <p>该区域不依赖百万治理任务状态。RUNNING、PAUSED、COMPLETED、IDLE 均可编辑；所有人工修改留痕且优先级高于自动治理。</p>
        </div>
        <span class="status-badge good">ALWAYS EDITABLE</span>
      </header>

      <div class="governed-management-toolbar">
        <input
          v-model="manageKeyword"
          class="input"
          placeholder="搜索岗位名称 / 企业 / 城市 / 技术栈"
          @keydown.enter.prevent="searchManagedJobs"
        />
        <input v-model.number="manageYear" class="input compact-year-input" type="number" min="2000" max="2100" placeholder="年份" />
        <select v-model="manageState" class="select">
          <option value="ACTIVE">未删除全部</option>
          <option value="VALID">仅可分析</option>
          <option value="LOW_QUALITY">低质量 / 待复核</option>
          <option value="MANUAL">人工修订</option>
          <option value="DELETED">已删除</option>
          <option value="ALL">全部状态</option>
        </select>
        <select v-model.number="manageSize" class="select" @change="loadGovernedJobs(true)">
          <option :value="20">20 条/页</option>
          <option :value="30">30 条/页</option>
          <option :value="50">50 条/页</option>
          <option :value="100">100 条/页</option>
        </select>
        <button class="button primary" type="button" :disabled="managementLoading" @click="searchManagedJobs">查询</button>
        <button class="button secondary" type="button" :disabled="managementLoading" @click="resetManagedFilters">重置</button>
      </div>

      <div v-if="managementError" class="management-inline-error">
        <span>{{ managementError }}</span>
        <button class="button secondary" type="button" @click="loadGovernedJobs(false)">重新读取</button>
      </div>

      <div class="management-meta-line">
        <span>共 {{ fmtInt(manageTotal) }} 条匹配记录</span>
        <span>第 {{ managePage }} / {{ Math.max(1, manageTotalPages) }} 页</span>
        <span>当前治理状态：{{ latestStatus }}</span>
        <b>人工编辑始终可用</b>
      </div>

      <div class="table-wrap scroll-table-panel governed-results-scroll">
        <div v-if="managementLoading && !managedJobs.length" class="management-table-skeleton">
          <div v-for="i in 7" :key="i"></div>
        </div>

        <table v-else-if="managedJobs.length" class="data-table governed-sample-table editable-governed-table">
          <thead>
            <tr>
              <th>Raw ID</th><th>标准岗位</th><th>企业 / 城市</th><th>年份</th><th>技术栈 / 级别</th>
              <th>技能数</th><th>质量</th><th>状态</th><th class="action-column">操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="row in managedJobs" :key="row.raw_job_id" :class="{ 'deleted-row': row.is_deleted }">
              <td class="mono">#{{ row.raw_job_id }}</td>
              <td>
                <b>{{ row.title_standard || row.title_raw || '未命名岗位' }}</b>
                <small class="block muted">{{ row.title_raw }}</small>
                <span v-if="row.manual_modified" class="mini-manual-badge">人工修订</span>
              </td>
              <td>{{ row.company || '—' }}<small class="block muted">{{ row.city || '—' }}</small></td>
              <td class="mono">{{ row.published_year || '—' }}</td>
              <td><span class="tag">{{ row.tech_stack || '其他' }}</span><small class="block muted">{{ row.level_name }}</small></td>
              <td class="mono">{{ row.skill_count || 0 }}</td>
              <td>{{ pct(row.quality_score) }}</td>
              <td><span class="status-badge" :class="stateClass(row)">{{ stateLabel(row) }}</span></td>
              <td class="action-column">
                <div class="row-actions">
                  <button class="table-action edit" type="button" :disabled="editLoading || row.is_deleted" @click="openEdit(row)">
                    <AppIcon name="edit" :size="14" />修改
                  </button>
                  <button class="table-action delete" type="button" :disabled="row.is_deleted" @click="deleteRow(row)">
                    <AppIcon name="trash" :size="14" />删除
                  </button>
                </div>
              </td>
            </tr>
          </tbody>
        </table>

        <EmptyState
          v-else
          title="当前筛选条件下没有已治理 JD"
          description="治理任务是否运行不会影响这里；可清空筛选条件后重新查询。"
        />
      </div>

      <footer class="governed-management-pager">
        <button class="button secondary" type="button" :disabled="managePage <= 1 || managementLoading" @click="changePage(managePage - 1)">上一页</button>
        <span>{{ fmtInt((managePage - 1) * manageSize + (managedJobs.length ? 1 : 0)) }} - {{ fmtInt((managePage - 1) * manageSize + managedJobs.length) }} / {{ fmtInt(manageTotal) }}</span>
        <button class="button secondary" type="button" :disabled="managePage >= Math.max(1, manageTotalPages) || managementLoading" @click="changePage(managePage + 1)">下一页</button>
      </footer>
    </section>

    <!-- 04 新增 JD 即时解析 -->
    <section class="surface parsing-summary local-parsing-summary" v-reveal>
      <div>
        <span class="eyebrow">04 · 新增 JD 即时解析</span>
        <strong>{{ parsedCount }} / {{ jobs.length }}</strong>
        <p>上方新导入 CSV 与系统演示 JD 共用这一解析队列</p>
      </div>
      <div class="parsing-progress">
        <div class="progress-label"><b>即时解析完成率</b><span>{{ parsedPercent }}%</span></div>
        <ProgressBar :value="parsedPercent" tone="gold" />
      </div>
      <div class="summary-note">
        <AppIcon name="audit" :size="19" />
        <span>CSV 新增岗位会先进入待处理状态；点击右侧按钮后统一抽取岗位职责、技能、技术栈和场景。</span>
      </div>
      <button class="button secondary" type="button" :disabled="loading" @click="parseDemo">
        <AppIcon name="scan" :size="16" />{{ loading ? '解析中' : '解析新增 / 待处理 JD' }}
      </button>
    </section>

    <section class="surface table-surface" v-reveal>
      <header class="surface-head">
        <div><h2>系统内即时解析记录</h2><p>新增 CSV 岗位和演示 JD 的即时解析队列；表格独立滚动，不会无限拉长页面。</p></div>
        <span class="status-badge good">{{ parsedCount }} 条已完成</span>
      </header>
      <div class="table-wrap scroll-table-panel instant-parsing-scroll">
        <table v-if="jobs.length" class="data-table">
          <thead><tr><th>岗位</th><th>企业 / 城市</th><th>技术栈</th><th>等级</th><th>发布日期</th><th>解析状态</th><th>可信度</th></tr></thead>
          <tbody>
            <tr v-for="job in jobs" :key="job.id">
              <td><b>{{ job.job_title }}</b><small class="block mono">JD-{{ job.id }}</small></td>
              <td>{{ job.company }}<small class="block">{{ job.city }}</small></td>
              <td><span class="tag">{{ job.tech_stack }}</span></td>
              <td>{{ job.level_name }}</td>
              <td class="muted">{{ job.posted_at }}</td>
              <td><span class="status-badge" :class="job.parsed ? 'good' : 'warn'">{{ job.parsed ? '已解析' : '待处理' }}</span></td>
              <td><TrustBadge v-if="job.parsed" :score="job.parse_confidence || 0" /><span v-else>—</span></td>
            </tr>
          </tbody>
        </table>
        <EmptyState v-else title="没有新增 / 系统内 JD" description="可在页面顶部导入岗位 CSV，再在这里执行即时解析。" />
      </div>
    </section>

    <Teleport to="body">
      <div v-if="editVisible" class="edit-modal-backdrop" @click.self="editVisible = false">
        <section class="edit-modal" role="dialog" aria-modal="true" aria-label="修改治理后 JD">
          <header class="edit-modal-head">
            <div>
              <span class="eyebrow">人工修订 · Raw #{{ editForm.rawJobId }}</span>
              <h2>修改 JD 与能力项</h2>
              <p>人工修改与百万治理任务状态无关；保存后会锁定为 MANUAL，自动治理不得覆盖。原始 dataset_job_raw 永远保留。</p>
            </div>
            <button class="modal-close" type="button" @click="editVisible = false"><AppIcon name="close" :size="19" /></button>
          </header>

          <div class="edit-modal-body">
            <div class="edit-form-grid">
              <label class="field field-wide"><span>标准岗位名称</span><input v-model="editForm.titleStandard" class="input" /></label>
              <label class="field"><span>企业名称</span><input v-model="editForm.company" class="input" /></label>
              <label class="field"><span>城市</span><input v-model="editForm.city" class="input" /></label>
              <label class="field"><span>发布年份</span><input v-model.number="editForm.publishedYear" class="input" type="number" min="2000" max="2100" /></label>
              <label class="field"><span>技术栈</span><input v-model="editForm.techStack" class="input" /></label>
              <label class="field"><span>岗位级别</span><select v-model="editForm.levelName" class="select"><option>初级</option><option>中级</option><option>高级</option><option>未标注</option></select></label>
              <label class="field checkbox-field"><input v-model="editForm.validForAnalysis" type="checkbox" /><span>允许进入后续分析</span></label>
              <label class="field field-wide"><span>清洗后职位描述</span><textarea v-model="editForm.descriptionClean" class="textarea edit-description" rows="7"></textarea></label>
            </div>

            <div class="skill-editor">
              <div class="skill-editor-head">
                <div><h3>能力项（技能项）</h3><p>可以逐项添加或删除；人工添加的技能标记为 MANUAL，并在后续重新治理时优先保留。</p></div>
                <span class="status-badge good">{{ editSkills.length }} 项</span>
              </div>

              <div class="editable-skill-list">
                <span v-for="skill in editSkills" :key="skill.id" class="editable-skill-chip" :class="String(skill.requirement_type).toLowerCase()">
                  <b>{{ skill.skill_name }}</b>
                  <small>{{ requirementLabel(skill.requirement_type) }} · {{ skill.origin_type || 'AUTO' }}</small>
                  <button type="button" title="删除技能" @click="removeSkill(skill)"><AppIcon name="close" :size="12" /></button>
                </span>
                <span v-if="!editSkills.length" class="muted">当前 JD 暂无技能项。</span>
              </div>

              <div class="add-skill-row">
                <input v-model="newSkill.skillName" class="input" placeholder="技能名称，例如 LangGraph" @keydown.enter.prevent="addSkill" />
                <select v-model="newSkill.requirementType" class="select">
                  <option value="REQUIRED">必备技能</option>
                  <option value="BONUS">加分技能</option>
                  <option value="MENTIONED">一般提及</option>
                </select>
                <input v-model="newSkill.techStack" class="input" placeholder="技术栈（可选）" />
                <button class="button primary" type="button" :disabled="editLoading || !newSkill.skillName.trim()" @click="addSkill"><AppIcon name="plus" :size="14" />添加技能</button>
              </div>
            </div>
          </div>

          <footer class="edit-modal-foot">
            <button class="button danger" type="button" @click="deleteRow({ raw_job_id: editForm.rawJobId, title_standard: editForm.titleStandard })"><AppIcon name="trash" :size="14" />删除整个 JD</button>
            <div class="modal-foot-actions">
              <button class="button secondary" type="button" @click="editVisible = false">取消</button>
              <button class="button primary" type="button" :disabled="editLoading" @click="saveEdit"><AppIcon name="check" :size="14" />保存修改</button>
            </div>
          </footer>
        </section>
      </div>
    </Teleport>
  </div>
</template>
