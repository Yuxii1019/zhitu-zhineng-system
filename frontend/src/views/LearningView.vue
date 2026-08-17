<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { api } from '@/api'
import PageHeader from '@/components/PageHeader.vue'
import EmptyState from '@/components/EmptyState.vue'
import AppIcon from '@/components/AppIcon.vue'

const matches = ref<any[]>([])
const paths = ref<any[]>([])
const matchId = ref<number>()
const weeks = ref(12)
const hours = ref(8)
const detail = ref<any>(null)
const loading = ref(false)
const refreshing = ref(false)

async function load() {
  const [matchRows, pathRows] = await Promise.all([api.matches(), api.paths()])
  matches.value = matchRows as unknown as any[]
  paths.value = pathRows as unknown as any[]
  if (!matchId.value && matches.value[0]) matchId.value = matches.value[0].id
  if (!detail.value && paths.value[0]) detail.value = await api.path(paths.value[0].id)
}

async function refreshData() {
  refreshing.value = true
  try {
    await load()
    ElMessage.success('已更新最新匹配报告与学习路径列表')
  } catch (err: any) {
    ElMessage.error(err.message)
  } finally {
    refreshing.value = false
  }
}

async function generate() {
  if (!matchId.value) {
    ElMessage.warning('请先完成人岗匹配')
    return
  }
  loading.value = true
  try {
    detail.value = await api.generatePath(matchId.value, weeks.value, hours.value)
    await load()
    ElMessage.success('个性化学习路径已生成')
  } catch (err: any) {
    ElMessage.error(err.message)
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>

<template>
  <div>
    <PageHeader
      eyebrow="学习规划智能体"
      title="个性化岗位学习路径"
      description="依据最新匹配报告中的技能缺口、图谱重要度和前置依赖，把建议转化为分阶段、可验证、可执行的职业成长计划。每次重新匹配后可先刷新，再生成新的学习路径。"
    >
      <button class="button secondary" type="button" :disabled="refreshing" @click="refreshData"><AppIcon name="refresh" :size="16" />{{ refreshing ? '刷新中' : '刷新最新匹配' }}</button>
      <button class="button primary" type="button" :disabled="loading" @click="generate"><AppIcon name="route" :size="16" />{{ loading ? '规划中' : '生成新路径' }}</button>
    </PageHeader>

    <section class="planning-grid">
      <article class="surface" v-reveal>
        <header class="surface-head"><div><h2>规划参数</h2><p>根据时间预算调整学习节奏。</p></div></header>
        <div class="form-grid three">
          <label class="field"><span>匹配报告</span><select v-model="matchId" class="select"><option v-for="item in matches" :key="item.id" :value="item.id">{{ item.person_name }} → {{ item.role_name }}（{{ item.overall_score }}）</option></select></label>
          <label class="field"><span>计划周期（周）</span><input v-model.number="weeks" class="input" type="number" min="4" max="52" /></label>
          <label class="field"><span>每周投入（小时）</span><input v-model.number="hours" class="input" type="number" min="2" max="40" /></label>
        </div>
      </article>
      <aside class="surface principle-card" v-reveal="70">
        <div class="inspector-icon"><AppIcon name="book" :size="22" /></div>
        <h2>规划原则</h2>
        <p>先补前置能力，再攻克岗位必备技能。每个阶段都应产生项目、代码、测验或证书等可验证证据。</p>
      </aside>
    </section>

    <section v-if="detail" class="surface learning-path" v-reveal>
      <header class="surface-head">
        <div><h2>{{ detail.title }}</h2><p>{{ detail.objective }}</p></div>
        <span class="status-badge good">{{ detail.weeks }} 周计划</span>
      </header>
      <div class="path-list">
        <article v-for="(step, index) in detail.steps" :key="step.phase" class="path-card" v-reveal="index * 70">
          <div class="path-index">{{ String(step.phase).padStart(2, '0') }}</div>
          <div class="path-main">
            <span class="eyebrow">{{ step.weekRange }}</span>
            <h3>{{ step.skill }}</h3>
            <p>{{ step.goal }}</p>
            <div class="path-deliverables"><span>产出：{{ step.deliverable }}</span><span>评估：{{ step.assessment }}</span></div>
          </div>
          <div class="path-hours"><strong>{{ step.hours }}</strong><span>小时</span></div>
        </article>
      </div>
    </section>
    <EmptyState v-else title="暂无学习路径" description="完成人岗匹配后，系统会依据缺失技能和前置依赖生成路径。" />
  </div>
</template>
