<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { api } from '@/api'
import PageHeader from '@/components/PageHeader.vue'
import EmptyState from '@/components/EmptyState.vue'
import TrustBadge from '@/components/TrustBadge.vue'
import ProgressBar from '@/components/ProgressBar.vue'
import AppIcon from '@/components/AppIcon.vue'

const candidates = ref<any[]>([])
const yearOptions = ref<any[]>([])
const targetYear = ref<number | null>(null)
const loading = ref(false)
const loadingYears = ref(false)

const trainingYear = computed(() => targetYear.value ? targetYear.value - 1 : null)
const avgConfidence = computed(() => {
  if (!candidates.value.length) return 0
  return Math.round(
    candidates.value.reduce((sum, item) => sum + Number(item.confidence || 0), 0)
      / candidates.value.length * 100
  )
})
const totalSamples = computed(() => candidates.value.reduce((sum, item) => sum + Number(item.sample_size || 0), 0))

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

async function loadYears() {
  loadingYears.value = true
  try {
    yearOptions.value = await api.emergingYears() as any[]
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
    candidates.value = await api.candidates(targetYear.value) as any[]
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
      title="新岗位发现与完整定义"
      description="选择目标年份后，系统严格只读取目标年份前一年的治理 JD 生成高潜候选；目标年份真实 JD 不参与候选排序，只在年度验证模块中用于回测，避免未来数据泄漏。"
    >
      <RouterLink to="/forecast" class="button secondary">
        <AppIcon name="pulse" :size="16" /> 年度回测验证
      </RouterLink>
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
        <strong class="metric-value">{{ candidates.length }}</strong>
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
          <span class="status-badge warn">{{ trainingYear || 't-1' }} → {{ targetYear || 't' }}</span>
        </header>

        <div v-if="candidates.length" class="candidate-list">
          <article
            v-for="(candidate, index) in candidates"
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
                <h3>{{ candidate.candidate_name }}</h3>
                <p>{{ candidate.definition }}</p>
              </div>

              <div class="candidate-definition-block">
                <span class="definition-label">核心职责</span>
                <ol v-if="parseList(candidate.responsibilities).length" class="responsibility-list">
                  <li v-for="item in parseList(candidate.responsibilities)" :key="item">{{ item }}</li>
                </ol>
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
  </div>
</template>
