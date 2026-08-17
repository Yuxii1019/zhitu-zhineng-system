<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { api } from '@/api'
import PageHeader from '@/components/PageHeader.vue'
import EmptyState from '@/components/EmptyState.vue'
import TrustBadge from '@/components/TrustBadge.vue'
import {
  Sparkles,
  RefreshCw,
  ShieldCheck
} from 'lucide-vue-next'
import { ElMessage } from 'element-plus'

const list = ref<any[]>([])
const loading = ref(false)

/**
 * 将后端返回的技能数据统一转成字符串数组。
 * 支持：
 * 1. 已经是数组的数据
 * 2. JSON 数组字符串
 * 3. 逗号、中文逗号、分号分隔的普通字符串
 */
function parseSkills(raw: unknown): string[] {
  if (Array.isArray(raw)) {
    return raw
      .map(item => String(item).trim())
      .filter(Boolean)
  }

  const text = String(raw ?? '').trim()

  if (!text) {
    return []
  }

  try {
    const parsed = JSON.parse(text)

    if (Array.isArray(parsed)) {
      return parsed
        .map(item => String(item).trim())
        .filter(Boolean)
    }
  } catch {
    // 不是标准 JSON 时，继续按照普通字符串处理
  }

  return text
    .replace(/[\[\]"]/g, '')
    .split(/[,，;；]/)
    .map(item => item.trim())
    .filter(Boolean)
}

async function load() {
  try {
    list.value = await api.candidates()
  } catch (error: any) {
    ElMessage.error(error?.message || '候选岗位加载失败')
  }
}

async function discover() {
  loading.value = true

  try {
    await api.discover()
    await load()
    ElMessage.success('新岗位发现完成')
  } catch (error: any) {
    ElMessage.error(error?.message || '新岗位发现失败')
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>

<template>
  <div>
    <PageHeader
      eyebrow="Emerging role radar"
      title="新岗位发现与定义"
      description="结合岗位名称新颖度、技能组合新颖度、近期增长、跨来源支持和样本规模识别尚未标准化的萌芽岗位。"
    >
      <button
        class="btn"
        @click="load"
      >
        <RefreshCw :size="14" />
        刷新
      </button>

      <button
        class="btn primary"
        :disabled="loading"
        @click="discover"
      >
        <Sparkles :size="14" />
        {{ loading ? '扫描中' : '重新扫描市场' }}
      </button>
    </PageHeader>

    <div class="grid-sidebar">
      <div class="panel">
        <div class="panel-head">
          <h3>高潜候选岗位</h3>
          <small>待可信审核后发布</small>
        </div>

        <div v-if="list.length">
          <article
            v-for="candidate in list"
            :key="candidate.id"
            class="candidate-card"
          >
            <div>
              <div class="eyebrow">
                {{ candidate.cluster_key }} · {{ candidate.status }}
              </div>

              <h3>{{ candidate.candidate_name }}</h3>

              <p>{{ candidate.definition }}</p>

              <div class="skill-cloud">
                <span
                  v-for="skill in parseSkills(candidate.required_skills)"
                  :key="skill"
                  class="tag"
                >
                  {{ skill }}
                </span>
              </div>
            </div>

            <div class="score-box">
              <TrustBadge :score="candidate.confidence || 0" />

              <div class="score-row">
                <span>新颖度</span>
                <b>
                  {{ Math.round((candidate.novelty_score || 0) * 100) }}%
                </b>
              </div>

              <div class="score-bar">
                <i
                  :style="{
                    width: `${(candidate.novelty_score || 0) * 100}%`
                  }"
                />
              </div>

              <div class="score-row">
                <span>增长强度</span>
                <b>
                  {{ Math.round((candidate.growth_rate || 0) * 100) }}%
                </b>
              </div>

              <div class="score-bar">
                <i
                  :style="{
                    width: `${(candidate.growth_rate || 0) * 100}%`
                  }"
                />
              </div>

              <div class="score-row">
                <span>{{ candidate.sample_size }} 条样本</span>
                <span>{{ candidate.source_count }} 个来源</span>
              </div>
            </div>
          </article>
        </div>

        <EmptyState
          v-else
          title="暂无新岗位候选"
          description="运行市场扫描，系统将从已解析 JD 中聚类发现萌芽岗位。"
        />
      </div>

      <aside class="panel">
        <div class="panel-head">
          <h3>发现判定规则</h3>
          <ShieldCheck :size="16" />
        </div>

        <div class="panel-body">
          <div class="timeline">
            <div class="timeline-item">
              <h4>名称与技能组合新颖</h4>
              <p>区别于现有标准岗位，并出现新的技能共现模式。</p>
            </div>

            <div class="timeline-item">
              <h4>多源交叉支持</h4>
              <p>至少 2 个独立来源、3 条有效样本，降低模板抄袭误判。</p>
            </div>

            <div class="timeline-item">
              <h4>增长与新鲜度</h4>
              <p>近期样本占比和技能增长达到阈值，缓解 JD 时滞。</p>
            </div>

            <div class="timeline-item">
              <h4>可信审核发布</h4>
              <p>自动候选不直接进入正式图谱，需人工确认或修改。</p>
            </div>
          </div>
        </div>
      </aside>
    </div>
  </div>
</template>