<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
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
const loading = ref(false)
const refreshing = ref(false)
const resumeText = ref('姓名：李同学\n本科，2年开发经验。掌握 Java、Spring Boot、MySQL、Redis、Docker、Git。参与企业知识库与微服务项目。')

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
  const file = (event.target as HTMLInputElement).files?.[0]
  if (!file) return
  try {
    const result: any = await api.parseResume(file)
    ElMessage.success(`解析到 ${result.extraction.skills.length} 个技能`)
    await load()
    resumeId.value = result.resumeId
  } catch (err: any) {
    ElMessage.error(err.message)
  }
}

async function parseText() {
  try {
    const result: any = await api.parseResumeText(resumeText.value)
    await load()
    resumeId.value = result.resumeId
    ElMessage.success('文本简历解析完成')
  } catch (err: any) {
    ElMessage.error(err.message)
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
  } catch (err: any) {
    ElMessage.error(err.message)
  } finally {
    loading.value = false
  }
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
      eyebrow="用户画像与匹配"
      title="人岗匹配度诊断与差距分析"
      description="解析 PDF、Word 或文字简历形成技能画像。V10 中目标岗位目录与岗位技能要求可随当前 JD 治理快照持续更新；每新增约 100 条治理数据后，先点击更新岗位目录，再执行匹配即可使用最新证据。"
    >
      <button class="button secondary" type="button" :disabled="refreshing" @click="refreshSnapshotRoles"><AppIcon name="refresh" :size="16" />{{ refreshing ? '更新中' : '更新当前岗位库' }}</button>
      <button class="button primary" type="button" :disabled="loading" @click="match"><AppIcon name="match" :size="16" />{{ loading ? '诊断中' : '开始匹配诊断' }}</button>
    </PageHeader>

    <section class="input-workspace">
      <article class="surface resume-input" v-reveal>
        <header class="surface-head"><div><h2>输入个人技能数据</h2><p>支持 PDF、Word、文本三种方式。</p></div></header>
        <div class="resume-input-grid">
          <label class="upload-card">
            <input type="file" accept=".pdf,.doc,.docx,.txt" @change="upload" />
            <span class="import-icon"><AppIcon name="upload" :size="23" /></span>
            <h3>上传简历文件</h3>
            <p>自动抽取技能、项目、学历与经验。</p>
            <span class="button secondary">选择简历</span>
          </label>
          <div class="text-resume">
            <label>或粘贴简历文本</label>
            <textarea v-model="resumeText" class="textarea" rows="7" ></textarea>
            <button class="button secondary" type="button" @click="parseText"><AppIcon name="file" :size="16" />解析文本</button>
          </div>
        </div>
      </article>

      <aside class="surface target-select" v-reveal="70">
        <header class="surface-head"><div><h2>选择诊断目标</h2><p>匹配前确认当前画像和目标岗位。</p></div></header>
        <label class="field"><span>个人画像</span><select v-model="resumeId" class="select"><option v-for="item in resumes" :key="item.id" :value="item.id">{{ item.person_name }} · {{ item.education }}</option></select></label>
        <label class="field"><span>目标岗位</span><select v-model="roleId" class="select"><option v-for="item in roles" :key="item.id" :value="item.id">{{ item.role_name }} · {{ item.level_name }}</option></select></label>
        <div class="notice-strip"><AppIcon name="audit" :size="18" /><span>点击“更新当前岗位库”会同步当前治理快照；执行匹配时还会再次从 MySQL 快照聚合目标岗位技能要求。</span></div>
      </aside>
    </section>

    <template v-if="report">
      <section class="report-grid">
        <article class="surface score-report" v-reveal>
          <header class="surface-head"><div><h2>{{ report.person_name }} → {{ report.role_name }}</h2><p>{{ report.explanation }}</p></div></header>
          <div class="score-report-body">
            <div class="score-display">
              <strong>{{ report.overall_score }}</strong><span>综合匹配度</span>
            </div>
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
          <RouterLink to="/learning" class="button dark full-width">生成学习路径</RouterLink>
        </article>
      </section>
    </template>

    <EmptyState v-else title="尚未生成诊断报告" description="选择个人画像与目标岗位，然后启动匹配诊断。" />
  </div>
</template>
