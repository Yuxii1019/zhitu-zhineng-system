<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { api } from '@/api'
import PageHeader from '@/components/PageHeader.vue'
import EmptyState from '@/components/EmptyState.vue'
import TrustBadge from '@/components/TrustBadge.vue'
import AppIcon from '@/components/AppIcon.vue'

const pending = ref<any[]>([])
const history = ref<any[]>([])
const tab = ref<'pending' | 'history'>('pending')
const shown = computed(() => tab.value === 'pending' ? pending.value : history.value)

async function load() {
  const [pendingRows, historyRows] = await Promise.all([api.pending(), api.auditHistory()])
  pending.value = pendingRows as unknown as any[]
  history.value = historyRows as unknown as any[]
}

async function decide(item: any, action: string) {
  try {
    const result: any = await ElMessageBox.prompt('填写审核意见或证据说明', '可信审核', {
      inputPlaceholder: '说明通过、驳回或修改依据',
      confirmButtonText: '提交',
      cancelButtonText: '取消'
    })
    await api.decide(item.targetType, item.id, action, result.value || '')
    ElMessage.success('审核决策已记录')
    await load()
  } catch (err: any) {
    if (err !== 'cancel' && err !== 'close' && err?.message) ElMessage.error(err.message)
  }
}

onMounted(load)
</script>

<template>
  <div>
    <PageHeader
      eyebrow="可信审核智能体"
      title="可信审核与幻觉防控中心"
      description="对新岗位定义和能力演化进行证据审查，支持通过、驳回、修改、版本发布和完整审计追踪。"
    >
      <button class="button secondary" type="button" @click="load"><AppIcon name="refresh" :size="16" />刷新</button>
    </PageHeader>

    <section class="metric-row compact three">
      <article class="metric-card tone-cream" v-reveal><span class="metric-label">待审核事项</span><strong class="metric-value">{{ pending.length }}</strong><p>新岗位与能力演化结果</p></article>
      <article class="metric-card" v-reveal="45"><span class="metric-label">审计记录</span><strong class="metric-value">{{ history.length }}</strong><p>全过程留痕可追踪</p></article>
      <article class="metric-card tone-mint" v-reveal="90"><span class="metric-label">审核机制</span><strong class="metric-value">人工</strong><p>正式图谱发布前强制确认</p></article>
    </section>

    <section class="surface audit-surface" v-reveal>
      <header class="surface-head audit-head">
        <div class="segmented-control">
          <button type="button" :class="{ active: tab === 'pending' }" @click="tab = 'pending'">待审核 {{ pending.length }}</button>
          <button type="button" :class="{ active: tab === 'history' }" @click="tab = 'history'">审计历史 {{ history.length }}</button>
        </div>
        <span class="status-badge good"><AppIcon name="audit" :size="14" /> 人工把关</span>
      </header>

      <div v-if="tab === 'pending' && pending.length" class="audit-list">
        <article v-for="(item, index) in pending" :key="`${item.targetType}-${item.id}`" class="audit-card" v-reveal="index * 60">
          <div class="audit-main">
            <div class="candidate-meta"><span>{{ item.targetType }}</span><span>编号 {{ item.id }}</span></div>
            <h3>{{ item.title }}</h3>
            <p>{{ item.definition || item.explanation }}</p>
            <div class="skill-cloud">
              <span v-if="item.sample_size" class="tag">{{ item.sample_size }} 条样本</span>
              <span v-if="item.source_count" class="tag">{{ item.source_count }} 个来源</span>
              <span v-if="item.evidence_count" class="tag">{{ item.evidence_count }} 条证据</span>
              <span class="tag red">幻觉风险 {{ Math.round((item.risk || 0) * 100) }}%</span>
            </div>
          </div>
          <aside class="audit-actions">
            <TrustBadge :score="item.confidence || 1 - (item.risk || 0)" />
            <button class="button primary" type="button" @click="decide(item, 'APPROVE')"><AppIcon name="check" :size="15" />通过</button>
            <button class="button danger" type="button" @click="decide(item, 'REJECT')"><AppIcon name="close" :size="15" />驳回</button>
          </aside>
        </article>
      </div>

      <div v-else-if="tab === 'history' && history.length" class="table-wrap">
        <table class="data-table">
          <thead><tr><th>ID</th><th>对象</th><th>动作</th><th>审核人</th><th>意见</th><th>风险</th><th>时间</th></tr></thead>
          <tbody>
            <tr v-for="item in history" :key="item.id">
              <td class="mono">#{{ item.id }}</td>
              <td>{{ item.target_type }} / {{ item.target_id }}</td>
              <td><span class="tag" :class="item.action === 'REJECT' ? 'red' : 'green'">{{ item.action }}</span></td>
              <td>{{ item.reviewer }}</td>
              <td>{{ item.comment || '—' }}</td>
              <td>{{ Math.round((item.risk_score || 0) * 100) }}%</td>
              <td class="muted">{{ item.created_at }}</td>
            </tr>
          </tbody>
        </table>
      </div>
      <EmptyState v-else :title="tab === 'pending' ? '当前没有待审核项' : '暂无审计记录'" description="自动发现结果必须经过人工审核，正式图谱才会更新。" />
    </section>
  </div>
</template>
