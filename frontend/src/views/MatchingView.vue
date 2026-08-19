<script setup lang="ts">
import { computed, nextTick, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { api } from '@/api'
import PageHeader from '@/components/PageHeader.vue'
import EmptyState from '@/components/EmptyState.vue'
import EChart from '@/components/EChart.vue'
import ProgressBar from '@/components/ProgressBar.vue'
import AppIcon from '@/components/AppIcon.vue'

const resumes = ref<any[]>([])
const roles = ref<any[]>([])
const resumeId = ref<number>()
const roleId = ref<number>()
const report = ref<any>(null)
const parseResult = ref<any>(null)
const loading = ref(false)
const parsing = ref(false)
const refreshing = ref(false)
const planningVisible = ref(false)
const planning = ref(false)
const pathDetail = ref<any>(null)
const weeks = ref(12)
const hours = ref(8)
const planningSection = ref<HTMLElement>()
const resumeText = ref('姓名：李同学\n本科，1 年开发经验。掌握 Java、Spring Boot、MySQL、Redis、Docker、Git。参与企业知识库与微服务项目。')

async function load() {
  const [resumeRows, roleRows] = await Promise.all([api.resumes(), api.roles()])
  resumes.value = resumeRows as unknown as any[]
  roles.value = roleRows as unknown as any[]
  if (!resumeId.value && resumes.value[0]) resumeId.value = resumes.value[0].id
  if (!roleId.value && roles.value[0]) roleId.value = roles.value[0].id
}

async function refreshSnapshotRoles() {
  refreshing.value = true
  try {
    await load()
    ElMessage.success('已从当前治理快照更新目标岗位目录')
  } catch (err: any) {
    ElMessage.error(err.message)
  } finally {
    refreshing.value = false
  }
}

async function upload(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  if (!file) return
  parsing.value = true
  try {
    const result: any = await api.parseResume(file)
    parseResult.value = result
    await load()
    resumeId.value = result.resumeId
    ElMessage.success(`已识别 ${result.extraction.personName}，字段解析完整率 ${result.metrics.parseRate}%`)
  } catch (err: any) {
    ElMessage.error(err.message)
  } finally {
    parsing.value = false
    input.value = ''
  }
}

async function parseText() {
  parsing.value = true
  try {
    const result: any = await api.parseResumeText(resumeText.value)
    parseResult.value = result
    await load()
    resumeId.value = result.resumeId
    ElMessage.success(`文本简历解析完成，字段解析完整率 ${result.metrics.parseRate}%`)
  } catch (err: any) {
    ElMessage.error(err.message)
  } finally {
    parsing.value = false
  }
}

async function match() {
  if (!resumeId.value || !roleId.value) {
    ElMessage.warning('请选择个人画像和目标岗位')
    return
  }
  loading.value = true
  try {
    report.value = await api.analyzeMatch(resumeId.value, roleId.value)
    planningVisible.value = false
    pathDetail.value = null
  } catch (err: any) {
    ElMessage.error(err.message)
  } finally {
    loading.value = false
  }
}

async function openPlanning() {
  planningVisible.value = true
  await nextTick()
  planningSection.value?.scrollIntoView({ behavior: 'smooth', block: 'start' })
}

async function generatePath() {
  if (!report.value?.id) {
    ElMessage.warning('请先生成匹配诊断')
    return
  }
  planning.value = true
  try {
    pathDetail.value = await api.generatePath(report.value.id, weeks.value, hours.value)
    ElMessage.success(pathDetail.value?.plannerMode === 'AI_DEEP_PLAN' ? '大模型深度学习路径已生成' : '详细学习路径已生成')
  } catch (err: any) {
    ElMessage.error(err.message)
  } finally {
    planning.value = false
  }
}

function parsePercent(item: any) {
  return Math.round(Number(item?.parse_confidence || 0) * 100)
}

function asList(value: unknown): string[] {
  if (Array.isArray(value)) return value.map(String).filter(Boolean)
  if (value == null || value === '') return []
  return String(value).split(/[；;\n]/).map(item => item.trim()).filter(Boolean)
}

onMounted(load)

const radar = computed(() => {
  const dimensions = report.value?.dimensions || {}
  return {
    animationDuration: 900,
    radar: {
      indicator: Object.keys(dimensions).map(name => ({ name, max: 100 })),
      axisName: { color: '#65716c', fontSize: 11 },
      splitLine: { lineStyle: { color: '#e3e8e4' } },
      splitArea: { areaStyle: { color: ['#fbfcfa', '#f3f6f3'] } },
      axisLine: { lineStyle: { color: '#d9dfda' } }
    },
    series: [{
      type: 'radar',
      data: [{
        value: Object.values(dimensions),
        areaStyle: { color: 'rgba(82,142,120,.22)' },
        lineStyle: { color: '#4f8874', width: 2.5 },
        itemStyle: { color: '#d0a23a' }
      }]
    }]
  }
})
</script>

<template>
  <div>
    <PageHeader
      eyebrow="画像、匹配与成长"
      title="人岗匹配诊断与深度学习规划"
      description="先解析简历形成能力画像并完成岗位匹配；确认差距后，再由用户主动调用大模型生成分阶段、可考核的学习路径。"
    >
      <button class="button secondary" type="button" :disabled="refreshing" @click="refreshSnapshotRoles"><AppIcon name="refresh" :size="16" />{{ refreshing ? '更新中' : '更新当前岗位库' }}</button>
      <button class="button primary" type="button" :disabled="loading" @click="match"><AppIcon name="match" :size="16" />{{ loading ? '诊断中' : '开始匹配诊断' }}</button>
    </PageHeader>

    <section class="input-workspace">
      <article class="surface resume-input" v-reveal>
        <header class="surface-head"><div><h2>输入个人技能数据</h2><p>支持 PDF、Word 和纯文本，多策略提取姓名、技能、项目、学历、经验与联系方式。</p></div></header>
        <div class="resume-input-grid">
          <label class="upload-card" :class="{ busy: parsing }">
            <input type="file" accept=".pdf,.doc,.docx,.txt" :disabled="parsing" @change="upload" />
            <span class="import-icon"><AppIcon name="upload" :size="23" /></span>
            <h3>{{ parsing ? '正在解析简历…' : '上传简历文件' }}</h3>
            <p>兼容无“姓名：”标签、表格布局、空格姓名与多种日期格式。</p>
            <span class="button secondary">选择简历</span>
          </label>
          <div class="text-resume">
            <label>或粘贴简历文本</label>
            <textarea v-model="resumeText" class="textarea" rows="7" />
            <button class="button secondary" type="button" :disabled="parsing" @click="parseText"><AppIcon name="file" :size="16" />解析文本</button>
          </div>
        </div>

        <div v-if="parseResult" class="parse-quality">
          <div class="parse-score" :class="{ excellent: parseResult.metrics.parseRate >= 90 }">
            <strong>{{ parseResult.metrics.parseRate }}%</strong>
            <span>{{ parseResult.metrics.metricName }}</span>
          </div>
          <div class="parse-summary">
            <div class="parse-summary-head">
              <div><span class="eyebrow">解析结果</span><h3>{{ parseResult.extraction.personName }}</h3></div>
              <span class="status-badge good">解析器 V2</span>
            </div>
            <div class="parse-facts">
              <span>{{ parseResult.metrics.skillCount }} 项技能</span>
              <span>{{ parseResult.metrics.projectCount }} 个项目</span>
              <span>{{ parseResult.extraction.education }}</span>
              <span>{{ parseResult.extraction.experienceYears }} 年经验</span>
            </div>
            <div class="parse-fields">
              <span v-for="field in parseResult.metrics.recognizedFields" :key="field" class="tag green">已识别 · {{ field }}</span>
              <span v-for="field in parseResult.metrics.missingFields" :key="field" class="tag red">待补充 · {{ field }}</span>
            </div>
            <small>该指标为关键字段解析完整率，用于提示信息是否抽取充分，不等同于外部标注测试集上的模型准确率。</small>
          </div>
        </div>
      </article>

      <aside class="surface target-select" v-reveal="70">
        <header class="surface-head"><div><h2>选择诊断目标</h2><p>匹配前确认当前画像和目标岗位。</p></div></header>
        <label class="field"><span>个人画像</span><select v-model="resumeId" class="select"><option v-for="item in resumes" :key="item.id" :value="item.id">{{ item.person_name }} · {{ item.education }} · 解析 {{ parsePercent(item) }}%</option></select></label>
        <label class="field"><span>目标岗位</span><select v-model="roleId" class="select"><option v-for="item in roles" :key="item.id" :value="item.id">{{ item.role_name }} · {{ item.level_name }}</option></select></label>
        <div class="notice-strip"><AppIcon name="audit" :size="18" /><span>先执行匹配获取真实技能差距；学习规划不会自动生成，需由用户确认后主动调用。</span></div>
      </aside>
    </section>

    <template v-if="report">
      <section class="report-grid">
        <article class="surface score-report" v-reveal>
          <header class="surface-head"><div><h2>{{ report.person_name }} → {{ report.role_name }}</h2><p>{{ report.explanation }}</p></div></header>
          <div class="score-report-body">
            <div class="score-display"><strong>{{ report.overall_score }}</strong><span>综合匹配度</span></div>
            <div class="dimension-list">
              <div v-for="(value, key) in report.dimensions" :key="key" class="dimension-item">
                <div class="progress-label"><b>{{ key }}</b><span>{{ value }}%</span></div>
                <ProgressBar :value="Number(value)" :tone="Number(value) >= 70 ? 'mint' : 'gold'" />
              </div>
            </div>
          </div>
        </article>
        <article class="surface radar-card" v-reveal="60">
          <header class="surface-head"><div><h2>五维表现</h2><p>能力结构而非单点分数。</p></div></header>
          <EChart :option="radar" height="300px" />
        </article>
      </section>

      <section class="two-column-grid">
        <article class="surface" v-reveal>
          <header class="surface-head"><div><h2>技能证据对照</h2><p>区分已掌握能力与关键技能缺口。</p></div></header>
          <div class="skill-compare">
            <div><span class="eyebrow">已匹配技能</span><div class="skill-cloud"><span v-for="skill in report.matchedSkills" :key="skill" class="tag green">{{ skill }}</span></div></div>
            <div><span class="eyebrow danger-text">关键技能缺口</span><div class="skill-cloud"><span v-for="skill in report.missingSkills" :key="skill" class="tag red">{{ skill }}</span></div></div>
          </div>
        </article>
        <article class="surface" v-reveal="60">
          <header class="surface-head"><div><h2>针对性建议</h2><p>按优先级补齐岗位核心能力。</p></div></header>
          <ol class="suggestion-list"><li v-for="item in report.suggestionList" :key="item">{{ item }}</li></ol>
          <button class="button dark full-width" type="button" @click="openPlanning"><AppIcon name="route" :size="16" />下一步：制定学习路径</button>
        </article>
      </section>

      <section v-if="planningVisible" ref="planningSection" class="planning-stage">
        <article class="surface planning-control" v-reveal>
          <header class="surface-head">
            <div><span class="flow-step">步骤 2</span><h2>确认投入并生成深度路径</h2><p>大模型会结合本次匹配、简历项目、技能前置关系与时间预算规划；只有点击后才会发起生成。</p></div>
          </header>
          <div class="planning-controls">
            <label class="field"><span>计划周期（周）</span><input v-model.number="weeks" class="input" type="number" min="4" max="52" /></label>
            <label class="field"><span>每周投入（小时）</span><input v-model.number="hours" class="input" type="number" min="2" max="40" /></label>
            <button class="button primary planning-button" type="button" :disabled="planning" @click="generatePath"><AppIcon name="spark" :size="17" />{{ planning ? '大模型规划中…' : '调用大模型生成详细路径' }}</button>
          </div>
        </article>

        <article v-if="pathDetail" class="surface learning-path deep-path" v-reveal>
          <header class="surface-head">
            <div><span class="eyebrow">{{ pathDetail.plannerMode === 'AI_DEEP_PLAN' ? 'AI 深度规划' : '规则增强规划' }}</span><h2>{{ pathDetail.title }}</h2><p>{{ pathDetail.objective }}</p></div>
            <div class="plan-meta"><span class="status-badge good">{{ pathDetail.weeks }} 周</span><small>{{ pathDetail.modelName }}</small></div>
          </header>
          <div v-if="asList(pathDetail.strategy).length" class="strategy-strip">
            <span v-for="item in asList(pathDetail.strategy)" :key="item"><AppIcon name="check" :size="14" />{{ item }}</span>
          </div>
          <div class="path-list">
            <article v-for="(step, index) in pathDetail.steps" :key="`${step.phase}-${step.skill}`" class="path-card deep" v-reveal="index * 50">
              <div class="path-index">{{ String(step.phase).padStart(2, '0') }}</div>
              <div class="path-main">
                <div class="path-stage-head"><div><span class="eyebrow">{{ step.weekRange }} · {{ step.theme }}</span><h3>{{ step.skill }}</h3></div><div class="path-hours"><strong>{{ step.hours }}</strong><span>小时</span></div></div>
                <p class="path-goal">{{ step.goal }}</p>
                <p v-if="step.rationale" class="path-rationale"><b>为什么现在学：</b>{{ step.rationale }}</p>
                <div class="path-detail-grid">
                  <section><h4>核心知识</h4><ul><li v-for="item in asList(step.topics)" :key="item">{{ item }}</li></ul></section>
                  <section><h4>每周行动</h4><ul><li v-for="item in asList(step.weeklyTasks)" :key="item">{{ item }}</li></ul></section>
                  <section><h4>作品与交付</h4><ul><li v-for="item in asList(step.deliverables)" :key="item">{{ item }}</li></ul></section>
                  <section><h4>考核与达标线</h4><ul><li v-for="item in [...asList(step.assessment), ...asList(step.successCriteria)]" :key="item">{{ item }}</li></ul></section>
                </div>
                <div class="path-foot"><span v-if="step.dependency"><b>前置依赖：</b>{{ step.dependency }}</span><span v-if="asList(step.resources).length"><b>资源建议：</b>{{ asList(step.resources).join('、') }}</span></div>
              </div>
            </article>
          </div>
        </article>
      </section>
    </template>

    <EmptyState v-else title="尚未生成诊断报告" description="选择个人画像与目标岗位，然后启动匹配诊断。学习路径将在诊断完成并由你确认后生成。" />
  </div>
</template>
