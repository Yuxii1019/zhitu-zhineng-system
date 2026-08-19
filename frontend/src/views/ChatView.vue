<script setup lang="ts">
import { nextTick, onMounted, ref } from 'vue'
import { api } from '@/api'
import AppIcon from '@/components/AppIcon.vue'
import RichAnswer from '@/components/RichAnswer.vue'

const input = ref('')
const busy = ref(false)
const box = ref<HTMLElement>()
const modelStatus = ref<any>({ enabled: false, model: '', mode: 'LOADING' })
const sessionId = (() => {
  const key = 'zhitu-agent-session-id'
  const existing = sessionStorage.getItem(key)
  if (existing) return existing
  const created = typeof crypto.randomUUID === 'function'
    ? crypto.randomUUID()
    : `web-${Date.now()}-${Math.random().toString(16).slice(2)}`
  sessionStorage.setItem(key, created)
  return created
})()

const agents = [
  ['数据治理智能体', 'database'],
  ['岗位洞察智能体', 'spark'],
  ['能力图谱智能体', 'network'],
  ['用户画像与匹配智能体', 'match'],
  ['学习规划智能体', 'route'],
  ['可信审核智能体', 'audit']
]

const questions = [
  '当前发现了哪些新岗位？',
  'Java 岗位最近新增了哪些技能？',
  '如何根据技能差距生成学习路径？'
]

const messages = ref<any[]>([
  {
    role: 'assistant',
    text: '你好，我是职途智配协同智能体。你可以询问新岗位、能力演化、人岗匹配、技能差距或学习顺序。回答会同时给出参与智能体、数据证据与可信度。',
    agents: ['六智能体编排器']
  }
])

async function scrollBottom() {
  await nextTick()
  box.value?.scrollTo({ top: box.value.scrollHeight, behavior: 'smooth' })
}

async function send(text?: string) {
  const question = (text || input.value).trim()
  if (!question || busy.value) return
  messages.value.push({ role: 'user', text: question })
  input.value = ''
  busy.value = true
  await scrollBottom()
  try {
    const result: any = await api.chat(question, sessionId)
    messages.value.push({
      role: 'assistant',
      text: result.answer,
      agents: result.agents,
      evidence: result.evidence,
      actions: result.suggestedActions,
      confidence: result.confidence
    })
  } catch (err: any) {
    messages.value.push({ role: 'assistant', text: `请求失败：${err.message}`, agents: ['系统'] })
  } finally {
    busy.value = false
    await scrollBottom()
  }
}

onMounted(async () => {
  try {
    modelStatus.value = await api.agentStatus()
  } catch {
    modelStatus.value = { enabled: false, model: '', mode: 'STATUS_UNAVAILABLE' }
  }
})
</script>

<template>
  <div>
    <header class="page-head" v-reveal>
      <div class="page-head-copy">
        <div class="eyebrow">多智能体协同</div>
        <h1>智能体问答</h1>
        <p>编排器会选择所需智能体，并返回数据证据、可信度与下一步操作，避免大模型脱离系统数据自由编造。</p>
      </div>
    </header>

    <section class="chat-workspace" v-reveal>
      <aside class="chat-sidebar">
        <div class="chat-brand-card">
          <div class="inspector-icon"><AppIcon name="brain" :size="23" /></div>
          <span class="eyebrow">在线协作</span>
          <h2>六智能体编排器</h2>
          <p>根据问题自动检索岗位数据、图谱关系、审核记录和匹配结果。</p>
        </div>

        <div class="agent-stack">
          <div v-for="agent in agents" :key="agent[0]" class="agent-row compact-agent">
            <i class="agent-dot" />
            <AppIcon :name="agent[1]" :size="16" />
            <b>{{ agent[0] }}</b>
          </div>
        </div>

        <div class="suggested-questions">
          <span class="eyebrow">推荐问题</span>
          <button v-for="question in questions" :key="question" type="button" @click="send(question)">
            {{ question }} <AppIcon name="chevron" :size="14" />
          </button>
        </div>
      </aside>

      <section class="chat-main">
        <header class="chat-header">
          <div><b>岗位能力咨询</b><span>回答基于当前系统数据</span></div>
          <span class="status-badge" :class="modelStatus.enabled ? 'good' : ''">
            {{ modelStatus.enabled ? `大模型证据模式 · ${modelStatus.model}` : '检索模式 · 未配置大模型' }}
          </span>
        </header>

        <div ref="box" class="messages">
          <article v-for="(message, index) in messages" :key="index" class="message" :class="message.role">
            <div class="message-avatar"><AppIcon :name="message.role === 'user' ? 'user' : 'brain'" :size="17" /></div>
            <div class="message-body">
              <div class="message-meta">{{ message.role === 'user' ? '你' : '职途智配' }}</div>
              <div class="bubble" :class="{ 'rich-bubble': message.role === 'assistant' }">
                <RichAnswer v-if="message.role === 'assistant'" :content="message.text" />
                <span v-else>{{ message.text }}</span>
              </div>
              <div v-if="message.agents?.length" class="message-tags">
                <span v-for="agent in message.agents" :key="agent" class="tag">{{ agent }}</span>
                <span v-if="message.confidence" class="tag green">可信度 {{ Math.round(message.confidence * 100) }}%</span>
              </div>
              <details v-if="message.evidence?.length" class="evidence-details">
                <summary>查看数据证据</summary>
                <pre v-for="(evidence, evidenceIndex) in message.evidence.slice(0, 3)" :key="evidenceIndex">{{ JSON.stringify(evidence, null, 2) }}</pre>
              </details>
              <div v-if="message.actions?.length" class="message-tags">
                <span v-for="action in message.actions" :key="action" class="tag blue">{{ action }}</span>
              </div>
            </div>
          </article>

          <article v-if="busy" class="message assistant thinking">
            <div class="message-avatar"><AppIcon name="brain" :size="17" /></div>
            <div class="message-body">
              <div class="message-meta">职途智配</div>
              <div class="bubble typing-dots"><i /><i /><i /><span>正在检索图谱与证据</span></div>
            </div>
          </article>
        </div>

        <footer class="chat-composer">
          <textarea v-model="input" class="textarea" rows="2" placeholder="输入岗位、技能演化、匹配或学习路径问题" @keydown.ctrl.enter.prevent="send()" ></textarea>
          <button class="button dark" type="button" :disabled="busy || !input.trim()" @click="send()"><AppIcon name="send" :size="16" />发送</button>
          <small>Ctrl + Enter 发送</small>
        </footer>
      </section>
    </section>
  </div>
</template>
