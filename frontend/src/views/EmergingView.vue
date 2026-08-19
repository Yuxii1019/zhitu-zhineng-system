<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { api } from '@/api'
import PageHeader from '@/components/PageHeader.vue'
import EmptyState from '@/components/EmptyState.vue'
import TrustBadge from '@/components/TrustBadge.vue'
import ProgressBar from '@/components/ProgressBar.vue'
import AppIcon from '@/components/AppIcon.vue'
import TemporalForecastView from '@/views/TemporalForecastView.vue'

const candidates = ref<any[]>([])
const yearOptions = ref<any[]>([])
const targetYear = ref<number | null>(null)
const loading = ref(false)
const loadingYears = ref(false)

const trainingYear = computed(() => targetYear.value ? targetYear.value - 1 : null)
const visibleCandidates = computed(() => candidates.value.filter(item => isPlausibleRoleName(displayRoleName(item.candidate_name))))
const avgConfidence = computed(() => {
  if (!visibleCandidates.value.length) return 0
  return Math.round(
    visibleCandidates.value.reduce((sum, item) => sum + Number(item.confidence || 0), 0)
      / visibleCandidates.value.length * 100
  )
})
const totalSamples = computed(() => visibleCandidates.value.reduce((sum, item) => sum + Number(item.sample_size || 0), 0))

function parseList(raw: unknown): string[] {
  if (Array.isArray(raw)) return raw.map(item => String(item).trim()).filter(Boolean)
  const text = String(raw ?? '').trim()
  if (!text) return []
  try {
    const parsed = JSON.parse(text)
    if (Array.isArray(parsed)) return parsed.map(item => String(item).trim()).filter(Boolean)
  } catch {
    // 兼容旧版逗号分隔内容
  }
  return text
    .replace(/[\[\]"]/g, '')
    .split(/[,，;；]/)
    .map(item => item.trim())
    .filter(Boolean)
}

function displayRoleName(raw: unknown): string {
  let value = String(raw ?? '').normalize('NFKC')
    .replace(/[\r\n\t]+/g, ' ')
    .replace(/[（(【\[].{0,30}?[）)】\]]/g, ' ')
    .replace(/急聘|诚聘|高薪|招聘|直招|五险一金|六险一金|七险一金|双休|大小周|包吃住|包食宿|入职|无实习|不限经验|可居家|居家办公|接受应届生|年终奖/gi, ' ')
    .replace(/(?:月薪|年薪|薪资)?\s*\d+(?:\.\d+)?\s*[kKwW千万元]*\s*[-—~至]\s*\d+(?:\.\d+)?\s*[kKwW千万元]*/g, ' ')
    .replace(/\s+/g, ' ')
    .trim()
  const specialization = value.match(/^(.{2,24}?(?:工程师|架构师|经理|专家|顾问|设计师|分析师|科学家))\s*[-—_]\s*([\u4e00-\u9fa5A-Za-z0-9]{2,12})$/)
  if (specialization) value = `${specialization[1]}（${specialization[2]}方向）`
  return value.replace(/^[,，、;；|丨/\\:：·•\s-]+|[,，、;；|丨/\\:：·•\s-]+$/g, '').trim()
}

function isPlausibleRoleName(value: string): boolean {
  if (value.length < 2 || value.length > 36) return false
  if (/^(?:居家)?(?:客服|电销|审核|标注员|销售|文员|普工|操作工|业务员)(?:专员|人员|岗位)?$/.test(value)) return false
  const parts = value.split(/[,，、/|丨]+/).filter(Boolean)
  const roleParts = parts.filter(part => /(工程师|架构师|经理|专家|顾问|设计师|分析师|科学家|开发|运维|运营|产品|客服|电销|审核|标注员|销售|文员|普工|操作工|业务员)/.test(part)).length
  return !(parts.length > 1 && roleParts > 1)
}

function cleanResponsibility(raw: unknown): string {
  let value = String(raw ?? '').normalize('NFKC').replace(/\s+/g, ' ').trim()
  for (let index = 0; index < 5; index += 1) {
    const previous = value
    value = value
      .replace(/^[\s,，、;；]*(?:第?[0-9一二三四五六七八九十]+(?:[、.．)）:：-]|\s+))+\s*/, '')
    .replace(/^(?:(?:岗位|工作|职位|核心|主要)?职责|职责描述|职位描述|工作内容|核心工作(?:包括)?)\s*[:：]\s*/, '')
      .trim()
    if (value === previous) break
  }
  return value.replace(/^[◆●•·*\-,，、;；:：\s]+/, '').trim()
}

function responsibilityItems(raw: unknown): string[] {
  return [...new Set(parseList(raw)
    .map(cleanResponsibility)
    .filter(item => item.length >= 8)
    .filter(item => !/^(任职要求|岗位要求|任职资格|职位要求|要求|需|须|应聘|具备|持有|年龄|学历|本科|大专|硕士|经验|福利|薪资|待遇|身体|职业健康|无色盲|无色弱)/.test(item))
    .filter(item => !/(证书|作业证|体检|色盲|色弱|薪资|福利|五险|六险|七险|学历|经验要求|任职资格)/.test(item)))]
}

function displayDefinition(candidate: any): string {
  const roleName = displayRoleName(candidate.candidate_name)
  const responsibility = responsibilityItems(candidate.responsibilities)[0] || '完成岗位核心方案设计、实施与持续优化'
  const scenario = parseList(candidate.scenarios)[0] || '相关产业数字化与工程应用场景'
  return `基于 ${candidate.training_year} 年治理 JD 的增长信号、后半年动量和多源证据，预测 ${candidate.target_year} 年高潜岗位“${roleName}”。主要面向${scenario}，核心工作聚焦于${responsibility}。`
}

async function loadYears() {
  loadingYears.value = true
  try {
    yearOptions.value = await api.emergingYears() as unknown as any[]
    if (!targetYear.value && yearOptions.value.length) {
      targetYear.value = Number(yearOptions.value[0].targetYear)
    }
  } catch (err: any) {
    ElMessage.error(err.message)
  } finally {
    loadingYears.value = false
  }
}

async function load() {
  if (!targetYear.value) {
    candidates.value = []
    return
  }
  try {
    candidates.value = await api.candidates(targetYear.value) as unknown as any[]
  } catch (err: any) {
    candidates.value = []
    ElMessage.error(err.message)
  }
}

async function discover() {
  if (!targetYear.value) return
  loading.value = true
  try {
    const result: any = await api.discover(targetYear.value)
    await load()
    ElMessage.success(
      `已使用 ${result?.trainingYear ?? trainingYear.value} 年 JD 预测 ${result?.targetYear ?? targetYear.value} 年，生成 ${result?.candidates ?? candidates.value.length} 个高潜候选岗位`
    )
  } catch (err: any) {
    ElMessage.error(err.message)
  } finally {
    loading.value = false
  }
}

watch(targetYear, async () => {
  await load()
})

onMounted(async () => {
  await loadYears()
  await load()
})
</script>

<template>
  <div>
    <PageHeader
      eyebrow="岗位探新 · 年度动态预测"
      title="岗位探新与年度验证"
      description="同一页面完成两阶段闭环：上方只用前一年治理 JD 探取目标年新岗位，下方随所选年份同步切换，并用该目标年真实 JD 回测探新正确性。"
    >
      <button class="button secondary" type="button" @click="load">
        <AppIcon name="refresh" :size="16" /> 刷新
      </button>
      <button class="button primary" type="button" :disabled="loading || !targetYear" @click="discover">
        <AppIcon name="spark" :size="16" />{{ loading ? '预测中' : '生成该年度高潜候选' }}
      </button>
    </PageHeader>

    <section class="surface emerging-year-console" v-reveal>
      <div class="year-console-copy">
        <span class="eyebrow">年度动态探新</span>
        <h2>{{ trainingYear || '—' }} 年 JD → {{ targetYear || '—' }} 年高潜岗位</h2>
        <p>候选岗位的增长信号、职责、技能和行业场景全部来自 {{ trainingYear || '前一' }} 年治理数据；{{ targetYear || '目标' }} 年真实数据只用于后续验证。</p>
      </div>
      <label class="field year-select-field">
        <span>预测目标年份</span>
        <select v-model.number="targetYear" class="select" :disabled="loadingYears || !yearOptions.length">
          <option v-for="item in yearOptions" :key="item.targetYear" :value="Number(item.targetYear)">
            {{ item.targetYear }} 年（使用 {{ item.trainingYear }} 年 {{ Number(item.trainingRows || 0).toLocaleString() }} 条治理 JD）
          </option>
        </select>
      </label>
      <div class="leakage-badge">
        <AppIcon name="audit" :size="17" />
        <div><b>未来数据隔离</b><span>PREVIOUS YEAR ONLY</span></div>
      </div>
    </section>

    <section class="metric-row compact three">
      <article class="metric-card tone-mint" v-reveal>
        <span class="metric-label">{{ targetYear || '目标年' }} 候选岗位</span>
        <strong class="metric-value">{{ visibleCandidates.length }}</strong>
        <p>由 {{ trainingYear || '前一年' }} 年 JD 预测</p>
      </article>
      <article class="metric-card" v-reveal="45">
        <span class="metric-label">平均可信度</span>
        <strong class="metric-value">{{ avgConfidence }}%</strong>
        <p>样本、来源、质量与企业覆盖联合评分</p>
      </article>
      <article class="metric-card tone-cream" v-reveal="90">
        <span class="metric-label">前一年支持样本</span>
        <strong class="metric-value">{{ totalSamples.toLocaleString() }}</strong>
        <p>重复模板已经进行证据降权</p>
      </article>
    </section>

    <section class="content-sidebar-grid emerging-layout">
      <div class="surface candidate-surface" v-reveal>
        <header class="surface-head">
          <div>
            <h2>{{ targetYear || '目标年度' }} 高潜候选岗位</h2>
            <p>岗位定义包含岗位名称、核心职责、必备技能、加分技能与典型行业应用场景；自动候选需可信审核后正式发布。</p>
          </div>
          <div class="candidate-head-actions">
            <span class="scroll-hint"><AppIcon name="scroll" :size="14" />列表独立滚动</span>
            <span class="status-badge warn">{{ trainingYear || 't-1' }} → {{ targetYear || 't' }}</span>
          </div>
        </header>

        <div v-if="visibleCandidates.length" class="candidate-list emerging-candidate-scroll">
          <article
            v-for="(candidate, index) in visibleCandidates"
            :key="candidate.id"
            class="candidate-card emerging-rich-card"
            v-reveal="index * 55"
          >
            <div class="candidate-main">
              <div class="candidate-meta">
                <span>{{ candidate.cluster_key }}</span>
                <span>{{ candidate.training_year }} → {{ candidate.target_year }}</span>
                <span>训练年样本 {{ Number(candidate.sample_size || 0).toLocaleString() }}</span>
              </div>

              <div class="candidate-definition-block role-name-block">
                <span class="definition-label">岗位名称</span>
                <h3>{{ displayRoleName(candidate.candidate_name) }}</h3>
                <p>{{ displayDefinition(candidate) }}</p>
              </div>

              <div class="candidate-definition-block">
                <span class="definition-label">核心职责</span>
                <div v-if="responsibilityItems(candidate.responsibilities).length" class="responsibility-list">
                  <div v-for="(item, responsibilityIndex) in responsibilityItems(candidate.responsibilities)" :key="item" class="responsibility-item">
                    <span>{{ String(responsibilityIndex + 1).padStart(2, '0') }}</span>
                    <p>{{ item }}</p>
                  </div>
                </div>
                <p v-else class="muted">暂无足够职责证据，建议进入可信审核补充。</p>
              </div>

              <div class="candidate-skill-grid">
                <div class="candidate-definition-block skill-section required-section">
                  <span class="definition-label">必备技能</span>
                  <div class="skill-cloud">
                    <span v-for="skill in parseList(candidate.required_skills)" :key="skill" class="tag green">{{ skill }}</span>
                    <span v-if="!parseList(candidate.required_skills).length" class="muted">待补充</span>
                  </div>
                </div>

                <div class="candidate-definition-block skill-section bonus-section">
                  <span class="definition-label">加分技能</span>
                  <div class="skill-cloud">
                    <span v-for="skill in parseList(candidate.bonus_skills)" :key="skill" class="tag gold-tag">{{ skill }}</span>
                    <span v-if="!parseList(candidate.bonus_skills).length" class="muted">暂无独立加分技能证据</span>
                  </div>
                </div>
              </div>

              <div class="candidate-definition-block scenario-section">
                <span class="definition-label">典型行业应用场景</span>
                <div class="scenario-list">
                  <span v-for="scenario in parseList(candidate.scenarios)" :key="scenario">
                    <AppIcon name="focus" :size="14" />{{ scenario }}
                  </span>
                  <span v-if="!parseList(candidate.scenarios).length" class="muted">待补充行业应用证据</span>
                </div>
              </div>
            </div>

            <aside class="candidate-score">
              <TrustBadge :score="candidate.confidence || 0" />
              <div class="score-line"><span>新颖度</span><b>{{ Math.round((candidate.novelty_score || 0) * 100) }}%</b></div>
              <ProgressBar :value="Number(candidate.novelty_score || 0) * 100" tone="mint" />
              <div class="score-line"><span>训练年动量</span><b>{{ Math.round((candidate.growth_rate || 0) * 100) }}%</b></div>
              <ProgressBar :value="Number(candidate.growth_rate || 0) * 100" tone="gold" />
              <div class="score-line"><span>幻觉风险</span><b>{{ Math.round((candidate.hallucination_risk || 0) * 100) }}%</b></div>
              <ProgressBar :value="Number(candidate.hallucination_risk || 0) * 100" tone="gold" />
              <div class="candidate-foot">
                <span>{{ Number(candidate.sample_size || 0).toLocaleString() }} 条样本</span>
                <span>{{ candidate.source_count }} 个来源</span>
              </div>
              <RouterLink to="/audit" class="button dark full-width candidate-audit-link">进入可信审核</RouterLink>
            </aside>
          </article>
        </div>
        <EmptyState
          v-else
          title="该年度尚未生成高潜候选"
          :description="targetYear ? `点击“生成该年度高潜候选”，系统会仅使用 ${targetYear - 1} 年治理 JD 预测 ${targetYear} 年。` : '当前治理数据中还没有可用年度。'"
        />
      </div>

      <aside class="surface rule-panel" v-reveal="80">
        <header class="surface-head"><div><h2>年度探新判定规则</h2><p>严格 t-1 → t，再由真实 t 年数据验证。</p></div></header>
        <div class="rule-list">
          <div v-for="(rule, index) in [
            ['只读前一年', '预测 Y 年时，只读取 Y-1 年治理 JD，不用 Y 年真实数据参与排序。'],
            ['年内萌芽动量', '比较 Y-1 年上半年和下半年岗位出现强度，识别后半年加速的岗位信号。'],
            ['多源企业支持', '综合企业、来源和治理质量，重复模板不会重复计票。'],
            ['五类岗位定义', '输出岗位名称、职责、必备技能、加分技能和典型行业场景。'],
            ['目标年真实回测', '进入年度验证后，再用 Y 年真实数据计算 Precision、Recall、F1 与可信度。'],
            ['可信审核发布', '自动结果不直接进入正式图谱，需人工确认或修改。']
          ]" :key="rule[0]" class="rule-item">
            <span>{{ String(index + 1).padStart(2, '0') }}</span>
            <div><b>{{ rule[0] }}</b><p>{{ rule[1] }}</p></div>
          </div>
        </div>
      </aside>
    </section>

    <div id="annual-validation" class="annual-validation-anchor" />
    <TemporalForecastView v-if="targetYear" embedded :discovery-target-year="targetYear" />
  </div>
</template>
