<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { api } from '@/api'
import PageHeader from '@/components/PageHeader.vue'
import MetricCell from '@/components/MetricCell.vue'
import ChartPanel from '@/components/ChartPanel.vue'
import EChart from '@/components/EChart.vue'
import ProgressBar from '@/components/ProgressBar.vue'
import AppIcon from '@/components/AppIcon.vue'

const data = ref<any>(null)
const loading = ref(true)
const running = ref(false)
const error = ref('')

const workflow = [
  { no: '01', title: '数据治理与解析', caption: '数据接入、百万 JD 治理、结构化解析与人工修订', to: '/parsing', icon: 'database' },
  { no: '02', title: '岗位探新', caption: '由前一年 JD 预测目标年的高潜新岗位', to: '/emerging', icon: 'spark' },
  { no: '03', title: '年度验证', caption: '用目标年真实 JD 回测预测准确率与可信度', to: '/forecast', icon: 'target' },
  { no: '04', title: '能力演化', caption: '识别技能新增、弱化与要求变化', to: '/evolution', icon: 'pulse' },
  { no: '05', title: '能力图谱', caption: '技能点级岗位全景关系网络', to: '/graph', icon: 'network' },
  { no: '06', title: '人岗匹配', caption: '简历解析、差距诊断与多维匹配', to: '/matching', icon: 'match' }
]

async function load(refresh = false) {
  loading.value = true
  error.value = ''
  try {
    data.value = await api.dashboard(refresh)
  } catch (err: any) {
    error.value = err.message
  } finally {
    loading.value = false
  }
}

async function run() {
  running.value = true
  error.value = ''
  try {
    await api.runPipeline()
    await load(true)
  } catch (err: any) {
    error.value = err.message
  } finally {
    running.value = false
  }
}

onMounted(() => load(false))

const maxStack = computed(() => Math.max(1, ...(data.value?.stacks || []).map((item: any) => Number(item.value || 0))))
const trustScore = computed(() => Math.round((data.value?.quality?.avg_quality || 0) * 100))
const sourceLabel = computed(() => data.value?.dataSource === 'MYSQL_GOVERNED_MILLION_JD' ? '百万治理数据' : '演示数据')

const trendOption = computed(() => ({
  animationDuration: 900,
  animationEasing: 'cubicOut',
  tooltip: { trigger: 'axis', backgroundColor: '#1f2d29', borderWidth: 0, textStyle: { color: '#fff' } },
  grid: { left: 42, right: 18, top: 24, bottom: 30 },
  xAxis: {
    type: 'category',
    data: (data.value?.trend || []).map((item: any) => item.day),
    axisLabel: { color: '#7c8581', fontSize: 10 },
    axisLine: { lineStyle: { color: '#dde3de' } },
    axisTick: { show: false }
  },
  yAxis: {
    type: 'value',
    axisLabel: { color: '#7c8581', fontSize: 10 },
    splitLine: { lineStyle: { color: '#edf0ed' } }
  },
  series: [{
    type: 'line',
    smooth: 0.35,
    data: (data.value?.trend || []).map((item: any) => item.value),
    showSymbol: true,
    symbolSize: 7,
    lineStyle: { width: 3, color: '#4d8c78' },
    itemStyle: { color: '#4d8c78', borderColor: '#fff', borderWidth: 2 },
    areaStyle: {
      color: {
        type: 'linear', x: 0, y: 0, x2: 0, y2: 1,
        colorStops: [
          { offset: 0, color: 'rgba(77,140,120,.24)' },
          { offset: 1, color: 'rgba(77,140,120,0)' }
        ]
      }
    }
  }]
}))

const skillOption = computed(() => ({
  animationDuration: 900,
  animationDelay: (index: number) => index * 55,
  tooltip: { trigger: 'item', backgroundColor: '#1f2d29', borderWidth: 0, textStyle: { color: '#fff' } },
  grid: { left: 100, right: 20, top: 12, bottom: 16 },
  xAxis: {
    type: 'value',
    axisLabel: { color: '#7c8581' },
    splitLine: { lineStyle: { color: '#edf0ed' } }
  },
  yAxis: {
    type: 'category',
    inverse: true,
    data: (data.value?.topSkills || []).slice(0, 8).map((item: any) => item.name),
    axisLabel: { color: '#3d4945', fontSize: 11 },
    axisLine: { show: false },
    axisTick: { show: false }
  },
  series: [{
    type: 'bar',
    data: (data.value?.topSkills || []).slice(0, 8).map((item: any) => item.value),
    barWidth: 9,
    itemStyle: { borderRadius: 2, color: '#d0a23a' }
  }]
}))
</script>

<template>
  <div>
    <PageHeader
      eyebrow="系统总览"
      title="岗位能力动态演化驾驶舱"
      description="总览指标已接入百万治理 JD：从数据接入与结构化解析、新岗位探新、年度回测、能力演化、全景图谱到人岗匹配形成可跳转、可追踪的完整闭环。"
    >
      <button class="button secondary" type="button" @click="load(true)">
        <AppIcon name="refresh" :size="16" /> 刷新
      </button>
      <button class="button primary" type="button" :disabled="running" @click="run">
        <AppIcon name="play" :size="15" /> {{ running ? '正在运行' : '运行完整流水线' }}
      </button>
    </PageHeader>

    <div v-if="error" class="inline-alert error"><b>系统处理失败</b><span>{{ error }}</span></div>

    <div v-if="loading" class="loading-layout" aria-label="正在加载">
      <div v-for="index in 6" :key="index" class="skeleton-block" />
    </div>

    <template v-else-if="data">
      <section class="metric-row">
        <MetricCell label="已治理岗位" :value="data.metrics.jobs" :foot="`${sourceLabel} · 有效 ${data.metrics.validJobs || data.metrics.jobs}`" tone="mint">
          <template #icon><AppIcon name="database" :size="18" /></template>
        </MetricCell>
        <MetricCell label="技能证据关系" :value="data.metrics.relations" foot="技能点级可信证据" tone="cream">
          <template #icon><AppIcon name="network" :size="18" /></template>
        </MetricCell>
        <MetricCell label="标准岗位 / 候选" :value="`${data.metrics.roles} / ${data.metrics.emerging}`" foot="治理岗位与探新结果">
          <template #icon><AppIcon name="spark" :size="18" /></template>
        </MetricCell>
        <MetricCell label="匹配报告" :value="data.metrics.matches" foot="五维可解释诊断">
          <template #icon><AppIcon name="match" :size="18" /></template>
        </MetricCell>
      </section>

      <!-- 按用户要求：完整业务闭环放在技术栈岗位分布之前，并且 01~06 全部可点击跳转。 -->
      <section class="surface pipeline-card workflow-first" v-reveal>
        <header class="surface-head">
          <div>
            <h2>完整业务闭环</h2>
            <p>点击任一阶段可直接进入对应功能页；每一步都以百万治理数据或上一阶段结果作为输入。</p>
          </div>
          <span class="status-badge good">01 → 06 全链路可达</span>
        </header>
        <div class="pipeline-flow clickable-pipeline">
          <RouterLink
            v-for="(step, index) in workflow"
            :key="step.no"
            :to="step.to"
            class="pipeline-step pipeline-link"
            v-reveal="index * 65"
          >
            <div class="pipeline-step-top">
              <span>{{ step.no }}</span>
              <AppIcon :name="step.icon" :size="17" />
            </div>
            <b>{{ step.title }}</b>
            <small>{{ step.caption }}</small>
            <em>进入功能 <AppIcon name="arrow" :size="13" /></em>
            <i v-if="index < workflow.length - 1" />
          </RouterLink>
        </div>
      </section>

      <section class="overview-grid">
        <article class="surface progress-overview" v-reveal>
          <header class="surface-head">
            <div><h2>技术栈岗位分布</h2><p>直接按百万治理后、允许进入分析的岗位记录统计。</p></div>
            <span class="meta-number">{{ data.metrics.roles }} 个标准岗位名称</span>
          </header>
          <div class="surface-body progress-list">
            <div v-for="(stack, index) in data.stacks" :key="stack.name" class="progress-item" v-reveal="index * 55">
              <div class="progress-label"><b>{{ stack.name || '未分类' }}</b><span>{{ Number(stack.value || 0).toLocaleString() }} 条岗位</span></div>
              <ProgressBar :value="Number(stack.value || 0)" :max="maxStack" :tone="index % 3 === 1 ? 'gold' : 'mint'" />
            </div>
          </div>
        </article>

        <article class="surface agent-overview" v-reveal="80">
          <header class="surface-head">
            <div><h2>可信运行状态</h2><p>数据质量、审核队列与六智能体协同状态。</p></div>
            <span class="status-badge good">{{ sourceLabel }}</span>
          </header>
          <div class="notice-strip"><AppIcon name="audit" :size="18" /><span>重复模板保留但降低证据权重；低质量 JD 不直接进入探新、演化和图谱统计。</span></div>
          <div class="score-summary">
            <div><strong>{{ trustScore }}%</strong><span>数据可信指数</span></div>
            <div><strong>{{ data.pendingAudits }}</strong><span>待审核事项</span></div>
            <div><strong>6/6</strong><span>智能体模块</span></div>
          </div>
          <div class="agent-list">
            <div v-for="(agent, index) in data.agents" :key="agent.name" class="agent-row" v-reveal="index * 45">
              <i class="agent-dot" />
              <div><b>{{ agent.name }}</b><span>{{ agent.status }} · {{ agent.durationMs || 0 }} ms</span></div>
              <span class="agent-state">就绪</span>
            </div>
          </div>
        </article>
      </section>

      <section class="two-column-grid">
        <ChartPanel title="岗位年度数据量" subtitle="按治理后招聘发布年份统计有效岗位数量">
          <EChart :option="trendOption" height="310px" />
        </ChartPanel>
        <ChartPanel title="高频技能点" subtitle="重复模板降权后的百万 JD 技能证据强度">
          <EChart :option="skillOption" height="310px" />
        </ChartPanel>
      </section>
    </template>
  </div>
</template>
