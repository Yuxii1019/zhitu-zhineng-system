<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import AppIcon from '@/components/AppIcon.vue'
import FloatingAgent from '@/components/FloatingAgent.vue'

const route = useRoute()
const mobileOpen = ref(false)
const pageTitle = computed(() => String(route.meta.title || '职途智配'))

const navigation = [
  { to: '/', label: '总览', icon: 'home' },
  { to: '/parsing', label: '数据解析', icon: 'scan' },
  { to: '/emerging', label: '探新验证', icon: 'spark' },
  { to: '/evolution', label: '演化', icon: 'pulse' },
  { to: '/graph', label: '图谱', icon: 'network' },
  { to: '/matching', label: '匹配规划', icon: 'match' },
  { to: '/audit', label: '审核', icon: 'audit' },
  { to: '/chat', label: '问答', icon: 'chat' }
]

watch(() => route.fullPath, () => {
  mobileOpen.value = false
})
</script>

<template>
  <div class="app-shell">
    <div class="ambient ambient-a" />
    <div class="ambient ambient-b" />

    <header class="app-header">
      <div class="header-inner">
        <RouterLink to="/" class="brand" aria-label="返回系统总览">
          <span class="brand-mark">职</span>
          <span class="brand-copy">
            <b>职途智配</b>
            <small>可信岗位能力系统</small>
          </span>
        </RouterLink>

        <nav class="desktop-nav" aria-label="主导航">
          <RouterLink
            v-for="item in navigation"
            :key="item.to"
            :to="item.to"
            class="nav-tab"
          >
            <AppIcon :name="item.icon" :size="16" />
            <span>{{ item.label }}</span>
          </RouterLink>
        </nav>

        <div class="header-actions">
          <span class="agent-status"><i /> 六智能体在线</span>
          <RouterLink to="/chat" class="header-action">
            <AppIcon name="chat" :size="16" />
            协同问答
          </RouterLink>
          <button class="mobile-menu" type="button" aria-label="打开导航" @click="mobileOpen = !mobileOpen">
            <AppIcon :name="mobileOpen ? 'close' : 'menu'" :size="20" />
          </button>
        </div>
      </div>

      <Transition name="mobile-nav">
        <nav v-if="mobileOpen" class="mobile-nav" aria-label="移动端导航">
          <RouterLink v-for="item in navigation" :key="item.to" :to="item.to">
            <AppIcon :name="item.icon" :size="17" />
            {{ item.label }}
          </RouterLink>
        </nav>
      </Transition>
    </header>

    <main id="main-content" class="page-main">
      <div class="page-context">
        <span>职途智配</span>
        <i>/</i>
        <b>{{ pageTitle }}</b>
        <span class="context-line" />
        <small>数据与证据驱动</small>
      </div>

      <RouterView v-slot="{ Component }">
        <Transition name="page" mode="out-in">
          <component :is="Component" />
        </Transition>
      </RouterView>
    </main>

    <footer class="app-footer">
      <span>职途智配 · 多源异构数据驱动岗位能力图谱系统</span>
      <a
        href="https://beian.miit.gov.cn/"
        target="_blank"
        rel="noopener noreferrer"
      >鄂ICP备2026045194号</a>
      <span>可信证据 · 人工审核 · 动态演化</span>
    </footer>

    <FloatingAgent />
  </div>
</template>
