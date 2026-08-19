<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { api } from '@/api'
import PageHeader from '@/components/PageHeader.vue'
import EmptyState from '@/components/EmptyState.vue'
import TrustBadge from '@/components/TrustBadge.vue'
import AppIcon from '@/components/AppIcon.vue'

const events = ref<any[]>([])
const filter = ref('ALL')
const loading = ref(false)
const shown = computed(() => filter.value === 'ALL' ? events.value : events.value.filter(item => item.change_type === filter.value))
const counts = computed(() => ({
  added: events.value.filter(item => item.change_type === 'ADDED').length,
  weakened: events.value.filter(item => item.change_type === 'WEAKENED').length,
  modified: events.value.filter(item => item.change_type === 'MODIFIED').length
}))

async function load() {
  events.value = await api.evolutions() as unknown as any[]
}

async function analyze() {
  loading.value = true
  try {
    await api.analyzeEvolution()
    await load()
    ElMessage.success('岗位能力演化分析已完成')
  } catch (err: any) {
    ElMessage.error(err.message)
  } finally {
    loading.value = false
  }
}

function changeLabel(type: string) {
  return type === 'ADDED' ? '新增' : type === 'WEAKENED' ? '弱化' : '修改'
}

onMounted(load)
</script>

<template>
  <div>
    <PageHeader
      eyebrow="动态能力更新"
      title="既有岗位能力演化"
      description="直接比较百万治理 JD 最近两个有效年份的岗位—技能证据，明确标注新增、弱化和要求类型修改，并保留证据数量、分析周期与可信度。"
    >
      <select v-model="filter" class="select compact-select">
        <option value="ALL">全部变化</option><option value="ADDED">新增</option><option value="WEAKENED">弱化</option><option value="MODIFIED">修改</option>
      </select>
      <button class="button secondary" type="button" @click="load"><AppIcon name="refresh" :size="16" />刷新</button>
      <button class="button primary" type="button" :disabled="loading" @click="analyze"><AppIcon name="pulse" :size="16" />{{ loading ? '分析中' : '执行演化分析' }}</button>
    </PageHeader>

    <section class="metric-row compact three">
      <article class="metric-card tone-mint" v-reveal><span class="metric-label">新增能力</span><strong class="metric-value">{{ counts.added }}</strong><p>市场需求正在上升</p></article>
      <article class="metric-card tone-cream" v-reveal="45"><span class="metric-label">弱化能力</span><strong class="metric-value">{{ counts.weakened }}</strong><p>建议降低权重或删除</p></article>
      <article class="metric-card" v-reveal="90"><span class="metric-label">修改能力</span><strong class="metric-value">{{ counts.modified }}</strong><p>要求层级或表达发生变化</p></article>
    </section>

    <section class="content-sidebar-grid evolution-grid">
      <div class="surface" v-reveal>
        <header class="surface-head"><div><h2>能力演化时间线</h2><p>{{ shown.length }} 个变化事件，按最新分析结果展示。</p></div></header>
        <div v-if="shown.length" class="evolution-list">
          <article v-for="(event, index) in shown" :key="event.id" class="evolution-item" v-reveal="index * 55">
            <div class="evolution-marker"><i /></div>
            <div class="evolution-content">
              <div class="evolution-top">
                <span class="change-badge" :class="event.change_type.toLowerCase()">{{ changeLabel(event.change_type) }}</span>
                <TrustBadge :score="event.confidence || 0" />
              </div>
              <h3>{{ event.role_name }} · {{ event.skill_name }}</h3>
              <p>{{ event.explanation }}</p>
              <div class="evolution-tags">
                <span class="tag blue">{{ event.old_value }} → {{ event.new_value }}</span>
                <span class="tag">{{ event.evidence_count }} 条证据</span>
                <span class="tag">{{ event.period_from }} 至 {{ event.period_to }}</span>
              </div>
            </div>
          </article>
        </div>
        <EmptyState v-else title="暂无演化事件" description="执行能力演化分析后，系统会按变化类型生成时间线。" />
      </div>

      <aside class="surface rule-panel" v-reveal="80">
        <header class="surface-head"><div><h2>发布约束</h2><p>演化结论需满足证据和审核要求。</p></div></header>
        <div class="notice-strip"><AppIcon name="audit" :size="18" /><span>低证据、单一来源和高模板相似技能会被标为高风险。</span></div>
        <div class="rule-list compact-rules">
          <div class="rule-item"><span>01</span><div><b>证据覆盖</b><p>统计技能在不同平台、企业和时间段中的出现情况。</p></div></div>
          <div class="rule-item"><span>02</span><div><b>时序对比</b><p>比较前后周期的频率、权重和岗位等级变化。</p></div></div>
          <div class="rule-item"><span>03</span><div><b>人工确认</b><p>审核人可通过、驳回或修改能力变化。</p></div></div>
        </div>
        <RouterLink to="/audit" class="button dark full-width">查看待审核事件</RouterLink>
      </aside>
    </section>
  </div>
</template>
