<script setup lang="ts">
import {
  computed,
  onMounted,
  ref,
  watch
} from 'vue'
import { ElMessage } from 'element-plus'
import PageHeader from '@/components/PageHeader.vue'
import AppIcon from '@/components/AppIcon.vue'
import EChart from '@/components/EChart.vue'
import {
  graphApi,
  type GraphLink,
  type GraphNode,
  type GraphOptions,
  type GraphPayload,
  type GraphSizeValue
} from '@/api/graph'

const chartRef = ref<any>(null)
const loading = ref(false)
const error = ref('')

const graph = ref<GraphPayload>({
  nodes: [],
  links: [],
  summary: {
    roleCount: 0,
    skillCount: 0,
    nodeCount: 0,
    linkCount: 0,
    requiredCount: 0,
    bonusCount: 0,
    mentionedCount: 0
  },
  stacks: [],
  filters: {
    techStack: '',
    level: '',
    limit: 650,
    minEvidence: 1
  },
  palette: [],
  source: ''
})

const meta = ref<GraphOptions>({
  techStacks: [],
  levels: [],
  sizes: [
    {
      value: 'small',
      label: '小图谱',
      limit: 240,
      description: '适合快速查看和答辩演示'
    },
    {
      value: 'medium',
      label: '中图谱',
      limit: 650,
      description: '推荐日常分析'
    },
    {
      value: 'large',
      label: '大图谱',
      limit: 1200,
      description: '适合全景能力探索'
    }
  ],
  evidenceOptions: [1, 2, 3, 5, 10, 20, 50],
  palette: [
    '#BFD7D2',
    '#51999F',
    '#4198AC',
    '#79C0CD',
    '#D9CB92',
    '#ECBC66',
    '#E49E58',
    '#ED805A'
  ],
  source: ''
})

const sizePreset = ref<GraphSizeValue>('medium')
const techStack = ref('')
const level = ref('')
const minEvidence = ref(3)

type CenterType = 'ALL' | 'ROLE' | 'SKILL'

const centerType = ref<CenterType>('ALL')
const centerId = ref('')
const depth = ref(1)
const selectedNodeId = ref('')
const selectedEdge = ref<GraphLink | null>(null)

const fallbackPalette = [
  '#BFD7D2',
  '#51999F',
  '#4198AC',
  '#79C0CD',
  '#D9CB92',
  '#ECBC66',
  '#E49E58',
  '#ED805A'
]

const palette = computed(() => {
  const serverPalette = graph.value.palette?.length
    ? graph.value.palette
    : meta.value.palette

  return serverPalette?.length
    ? serverPalette
    : fallbackPalette
})

function hashText(text = '') {
  let hash = 0

  for (let index = 0; index < text.length; index += 1) {
    hash = (hash * 31 + text.charCodeAt(index)) >>> 0
  }

  return hash
}

function stackColor(value = '') {
  const colors = palette.value

  if (!colors.length) {
    return '#51999F'
  }

  return colors[hashText(value) % colors.length]
}

const selectedSize = computed(() =>
  meta.value.sizes.find(item => item.value === sizePreset.value)
)

const graphLimit = computed(() => selectedSize.value?.limit ?? 650)

/**
 * 舒展布局：图谱规模越大，画布越高。
 * 这样力导向布局有足够空间把岗位簇和技能簇真正摊开。
 */
const chartHeight = computed(() => {
  const nodeCount = visibleGraph.value.nodes.length

  if (sizePreset.value === 'small') {
    return nodeCount > 120 ? '860px' : '800px'
  }

  if (sizePreset.value === 'large') {
    return nodeCount > 360 ? '1220px' : '1120px'
  }

  return nodeCount > 220 ? '1020px' : '940px'
})

async function loadOptions(refresh = false) {
  try {
    meta.value = await graphApi.options(refresh)
  } catch (err) {
    console.warn('图谱筛选项加载失败，将使用本地默认配置：', err)
  }
}

async function loadGraph(refresh = false) {
  loading.value = true
  error.value = ''

  try {
    const response = await graphApi.panorama(
      techStack.value,
      level.value,
      graphLimit.value,
      minEvidence.value,
      refresh
    )

    graph.value = response

    if (response.warning) {
      ElMessage.warning(response.warning)
    }

    selectedNodeId.value = ''
    selectedEdge.value = null
    normalizeCenter()

    ElMessage.success(
      `图谱构建完成：${response.summary?.nodeCount || 0} 个节点，${response.summary?.linkCount || 0} 条关系`
    )
  } catch (err: any) {
    error.value = err?.message || '能力图谱构建失败'
    ElMessage.error(error.value)
  } finally {
    loading.value = false
  }
}

const centerCandidates = computed<GraphNode[]>(() => {
  if (centerType.value === 'ALL') {
    return []
  }

  return [...(graph.value.nodes || [])]
    .filter(node => node.type === centerType.value)
    .sort((a, b) => {
      if (centerType.value === 'ROLE') {
        return Number(b.sampleCount || 0) - Number(a.sampleCount || 0)
      }

      return Number(b.evidenceCount || 0) - Number(a.evidenceCount || 0)
    })
})

function normalizeCenter() {
  if (centerType.value === 'ALL') {
    centerId.value = ''
    return
  }

  const exists = centerCandidates.value.some(node => node.id === centerId.value)

  if (!exists) {
    centerId.value = centerCandidates.value[0]?.id || ''
  }
}

watch(centerType, () => {
  centerId.value = ''
  selectedNodeId.value = ''
  selectedEdge.value = null
  normalizeCenter()
})

watch(
  () => graph.value.nodes,
  () => normalizeCenter()
)

const visibleGraph = computed(() => {
  const allNodes = graph.value.nodes || []
  const allLinks = graph.value.links || []

  if (centerType.value === 'ALL' || !centerId.value) {
    return {
      nodes: allNodes,
      links: allLinks
    }
  }

  const adjacency = new Map<string, Set<string>>()

  function connect(source: string, target: string) {
    if (!adjacency.has(source)) {
      adjacency.set(source, new Set<string>())
    }

    adjacency.get(source)!.add(target)
  }

  for (const link of allLinks) {
    connect(link.source, link.target)
    connect(link.target, link.source)
  }

  const visited = new Set<string>([centerId.value])
  let frontier = new Set<string>([centerId.value])
  const maxDepth = Math.max(1, Math.min(depth.value, 3))

  for (let hop = 0; hop < maxDepth; hop += 1) {
    const next = new Set<string>()

    for (const current of frontier) {
      const neighbors = adjacency.get(current)

      if (!neighbors) {
        continue
      }

      for (const neighbor of neighbors) {
        if (!visited.has(neighbor)) {
          visited.add(neighbor)
          next.add(neighbor)
        }
      }
    }

    frontier = next

    if (!frontier.size) {
      break
    }
  }

  return {
    nodes: allNodes.filter(node => visited.has(node.id)),
    links: allLinks.filter(
      link => visited.has(link.source) && visited.has(link.target)
    )
  }
})

const visibleSummary = computed(() => {
  const nodes = visibleGraph.value.nodes
  const links = visibleGraph.value.links

  return {
    roles: nodes.filter(node => node.type === 'ROLE').length,
    skills: nodes.filter(node => node.type === 'SKILL').length,
    nodes: nodes.length,
    links: links.length
  }
})

const selectedNode = computed<GraphNode | null>(() => {
  if (!selectedNodeId.value) {
    return null
  }

  return graph.value.nodes.find(node => node.id === selectedNodeId.value) || null
})

const nodeMap = computed(() => {
  const map = new Map<string, GraphNode>()

  for (const node of graph.value.nodes) {
    map.set(node.id, node)
  }

  return map
})

const selectedNeighborhood = computed(() => {
  const set = new Set<string>()

  if (!selectedNodeId.value) {
    return set
  }

  set.add(selectedNodeId.value)

  for (const link of visibleGraph.value.links) {
    if (link.source === selectedNodeId.value) {
      set.add(link.target)
    }

    if (link.target === selectedNodeId.value) {
      set.add(link.source)
    }
  }

  return set
})

interface NeighborInfo {
  node: GraphNode
  link: GraphLink
}

const selectedNeighbors = computed<NeighborInfo[]>(() => {
  const id = selectedNodeId.value

  if (!id) {
    return []
  }

  const result: NeighborInfo[] = []

  for (const link of graph.value.links) {
    let otherId = ''

    if (link.source === id) {
      otherId = link.target
    } else if (link.target === id) {
      otherId = link.source
    }

    if (!otherId) {
      continue
    }

    const node = nodeMap.value.get(otherId)

    if (!node) {
      continue
    }

    result.push({ node, link })
  }

  return result
    .sort(
      (a, b) =>
        Number(b.link.evidenceCount || 0) -
        Number(a.link.evidenceCount || 0)
    )
    .slice(0, 16)
})

function nodeSymbolSize(node: GraphNode) {
  if (node.type === 'ROLE') {
    const samples = Number(node.sampleCount || 1)

    // 岗位节点适当缩小，避免岗位块互相覆盖。
    return Math.max(30, Math.min(56, 30 + Math.log1p(samples) * 3.2))
  }

  const evidence = Number(node.evidenceCount || 1)

  // 技能节点缩小后可显著增加节点间留白。
  return Math.max(13, Math.min(29, 13 + Math.log1p(evidence) * 1.9))
}

function linkColor(link: GraphLink) {
  if (link.type === 'REQUIRED') {
    return '#51999F'
  }

  if (link.type === 'BONUS') {
    return '#ECBC66'
  }

  return '#BFD7D2'
}

function linkLabel(type: string) {
  if (type === 'REQUIRED') {
    return '必备技能'
  }

  if (type === 'BONUS') {
    return '加分技能'
  }

  return '相关技能'
}

/**
 * 岗位标签过多是“拥挤感”的主要来源之一。
 * 默认只常驻显示证据最强的一部分岗位；其余节点仍完整保留，
 * 鼠标悬停、点击或成为邻居时会自动显示标签。
 */
const persistentRoleLabelIds = computed(() => {
  const limit = sizePreset.value === 'small'
    ? 14
    : sizePreset.value === 'large'
      ? 28
      : 20

  return new Set(
    [...visibleGraph.value.nodes]
      .filter(node => node.type === 'ROLE')
      .sort(
        (a, b) =>
          Number(b.sampleCount || 0) - Number(a.sampleCount || 0)
      )
      .slice(0, limit)
      .map(node => node.id)
  )
})

const chartOption = computed(() => {
  const hasSelected = Boolean(selectedNodeId.value)
  const neighborhood = selectedNeighborhood.value
  const visibleNodes = visibleGraph.value.nodes
  const visibleLinks = visibleGraph.value.links
  const large = sizePreset.value === 'large'
  const small = sizePreset.value === 'small'
  const nodeCount = visibleNodes.length

  /*
   * 关键：把斥力与边长整体调高，同时降低向中心收缩的 gravity。
   * 节点越多，布局参数会自动增加留白，而不是全部挤在画布中心。
   */
  const densityBoost = Math.min(1.55, 1 + nodeCount / 700)

  const forceRepulsion = small
    ? Math.round(560 * densityBoost)
    : large
      ? Math.round(390 * densityBoost)
      : Math.round(470 * densityBoost)

  const forceEdgeLength = large
    ? [125, 215]
    : small
      ? [175, 285]
      : [150, 245]

  const initialZoom = large
    ? 0.54
    : small
      ? 0.78
      : 0.64

  return {
    animationDuration: 850,
    animationDurationUpdate: 360,
    animationEasingUpdate: 'cubicOut',
    backgroundColor: 'transparent',
    tooltip: {
      confine: true,
      backgroundColor: 'rgba(31, 51, 47, .96)',
      borderWidth: 0,
      padding: [10, 12],
      textStyle: {
        color: '#FFFFFF',
        fontSize: 12
      },
      formatter: (params: any) => {
        if (params.dataType === 'edge') {
          const edge = params.data as GraphLink
          const source = nodeMap.value.get(edge.source)
          const target = nodeMap.value.get(edge.target)

          return [
            `<b>${source?.name || ''} → ${target?.name || ''}</b>`,
            `关系：${linkLabel(edge.type)}`,
            `证据：${fmt(edge.evidenceCount)} 条`,
            `置信度：${pct(edge.confidence)}`,
            `证据强度：${Number(edge.supportWeight || 0).toFixed(2)}`
          ].join('<br/>')
        }

        const node = params.data as GraphNode

        if (node.type === 'ROLE') {
          return [
            `<b>${node.name}</b>`,
            '类型：岗位',
            `技术栈：${node.stack || '未分类'}`,
            `级别：${node.meta || '未标注'}`,
            `JD 证据：${fmt(node.sampleCount)} 条`,
            `可信度：${pct(node.confidence)}`
          ].join('<br/>')
        }

        return [
          `<b>${node.name}</b>`,
          '类型：技能点',
          `技术栈：${node.stack || '未分类'}`,
          `类别：${node.meta || '未分类'}`,
          `关联岗位：${fmt(node.roleCount)}`,
          `证据：${fmt(node.evidenceCount)} 条`,
          `可信度：${pct(node.confidence)}`
        ].join('<br/>')
      }
    },
    series: [
      {
        id: 'capability-network',
        name: '岗位能力图谱',
        type: 'graph',
        layout: 'force',
        roam: true,
        draggable: true,
        zoom: initialZoom,
        center: ['50%', '50%'],
        scaleLimit: {
          min: 0.25,
          max: 4.5
        },
        focusNodeAdjacency: true,
        cursor: 'pointer',
        data: visibleNodes.map(node => {
          const isRole = node.type === 'ROLE'
          const selected = selectedNodeId.value === node.id
          const dimmed = hasSelected && !neighborhood.has(node.id)
          const color = stackColor(node.stack || node.meta || node.name)
          const showSkillLabel =
            small ||
            selected ||
            (hasSelected && neighborhood.has(node.id)) ||
            (centerType.value === 'SKILL' && node.id === centerId.value)

          const showRoleLabel =
            persistentRoleLabelIds.value.has(node.id) ||
            selected ||
            (hasSelected && neighborhood.has(node.id)) ||
            (centerType.value === 'ROLE' && node.id === centerId.value)

          return {
            ...node,
            value:
              node.type === 'ROLE'
                ? Number(node.sampleCount || 0)
                : Number(node.evidenceCount || 0),
            category: isRole ? 0 : 1,
            symbol: isRole ? 'roundRect' : 'circle',
            symbolSize: nodeSymbolSize(node),
            itemStyle: {
              color,
              opacity: dimmed ? 0.13 : isRole ? 0.96 : 0.84,
              borderColor: selected
                ? '#173F3A'
                : isRole
                  ? '#FFFFFF'
                  : 'rgba(255,255,255,.92)',
              borderWidth: selected ? 4 : isRole ? 2.2 : 1.5,
              shadowBlur: dimmed ? 0 : selected ? 20 : 8,
              shadowColor: 'rgba(52, 92, 84, .18)'
            },
            label: {
              show: isRole ? showRoleLabel : showSkillLabel,
              position: isRole ? 'right' : 'bottom',
              distance: isRole ? 7 : 4,
              formatter: node.name,
              color: dimmed
                ? 'rgba(52,74,69,.22)'
                : '#314A45',
              fontSize: isRole ? 11 : 9,
              fontWeight: isRole ? 700 : 600
            },
            emphasis: {
              focus: 'adjacency',
              scale: true,
              itemStyle: {
                borderColor: '#244C46',
                borderWidth: 4,
                shadowBlur: 22,
                shadowColor: 'rgba(65,152,172,.26)'
              },
              label: {
                show: true,
                color: '#203D37',
                fontWeight: 800
              }
            }
          }
        }),
        links: visibleLinks.map(link => {
          const active =
            !hasSelected ||
            link.source === selectedNodeId.value ||
            link.target === selectedNodeId.value

          return {
            ...link,
            lineStyle: {
              color: linkColor(link),
              width: active
                ? Math.max(
                    1,
                    Math.min(5, 1 + Number(link.weight || 0) * 3)
                  )
                : 0.7,
              opacity: active
                ? 0.26 + Number(link.confidence || 0) * 0.48
                : 0.035,
              curveness: 0.06
            },
            label: {
              show: false
            },
            emphasis: {
              lineStyle: {
                width: 4,
                opacity: 0.96
              },
              label: {
                show: true,
                formatter: linkLabel(link.type),
                color: '#35524C',
                backgroundColor: 'rgba(255,255,255,.92)',
                borderRadius: 5,
                padding: [3, 6],
                fontSize: 9
              }
            }
          }
        }),
        categories: [
          { name: '岗位' },
          { name: '技能点' }
        ],
        force: {
          initLayout: 'circular',
          repulsion: forceRepulsion,
          gravity: large ? 0.008 : small ? 0.014 : 0.010,
          edgeLength: forceEdgeLength,
          friction: 0.48,
          layoutAnimation: true
        },
        labelLayout: {
          hideOverlap: true
        },
        emphasis: {
          focus: 'adjacency'
        }
      }
    ]
  }
})

function handleChartClick(params: any) {
  if (params.dataType === 'node') {
    const node = params.data as GraphNode
    selectedNodeId.value = node.id
    selectedEdge.value = null
    return
  }

  if (params.dataType === 'edge') {
    selectedEdge.value = params.data as GraphLink
    selectedNodeId.value = ''
  }
}

function clearSelection() {
  selectedNodeId.value = ''
  selectedEdge.value = null
}

function selectNeighbor(node: GraphNode) {
  selectedNodeId.value = node.id
  selectedEdge.value = null
}

function useSelectedAsCenter() {
  const node = selectedNode.value

  if (!node) {
    return
  }

  centerType.value = node.type
  centerId.value = node.id
  depth.value = 1
}

function resetView() {
  centerType.value = 'ALL'
  centerId.value = ''
  depth.value = 1
  selectedNodeId.value = ''
  selectedEdge.value = null
  chartRef.value?.restoreView?.()
}

/**
 * 重新运行当前舒展参数下的力导向布局。
 * 当用户拖拽较多节点后，可以一键重新平铺。
 */
function spreadGraph() {
  selectedNodeId.value = ''
  selectedEdge.value = null
  chartRef.value?.restoreView?.()
  ElMessage.success('已重新执行舒展布局')
}

function safeFileName(name: string) {
  return name.replace(/[\\/:*?"<>|]/g, '-')
}

const exportBaseName = computed(() => {
  const stackName = techStack.value || '全部技术栈'
  const currentLevel = level.value || '全部级别'

  return safeFileName(
    `职途智配-岗位能力图谱-${stackName}-${currentLevel}`
  )
})

async function exportPng() {
  try {
    await chartRef.value?.exportPng?.(
      `${exportBaseName.value}.png`,
      2
    )
    ElMessage.success('PNG 图谱已导出')
  } catch (err: any) {
    ElMessage.error(err?.message || 'PNG 导出失败')
  }
}

function exportSvg() {
  try {
    chartRef.value?.exportSvg?.(`${exportBaseName.value}.svg`)
    ElMessage.success('SVG 图谱已导出')
  } catch (err: any) {
    ElMessage.error(err?.message || 'SVG 导出失败')
  }
}

function fmt(value: unknown) {
  return new Intl.NumberFormat('zh-CN').format(Number(value || 0))
}

function pct(value: unknown) {
  return `${Math.round(Number(value || 0) * 100)}%`
}

function roleSkillLabel(node: GraphNode) {
  return node.type === 'ROLE' ? '岗位节点' : '技能节点'
}

function relationClass(type: string) {
  if (type === 'REQUIRED') {
    return 'required'
  }

  if (type === 'BONUS') {
    return 'bonus'
  }

  return 'mentioned'
}

function sourceName(edge: GraphLink) {
  return nodeMap.value.get(edge.source)?.name || edge.source
}

function targetName(edge: GraphLink) {
  return nodeMap.value.get(edge.target)?.name || edge.target
}

onMounted(async () => {
  await loadOptions()
  await loadGraph()
})
</script>

<template>
  <div class="graph-page">
    <PageHeader
      eyebrow="能力图谱智能体 · KNOWLEDGE GRAPH"
      title="新一代信息技术岗位能力全景图谱"
      description="从百万治理 JD 中构建岗位—技能点关系网络。支持技术栈、岗位级别、图谱规模和证据阈值切换，并可围绕岗位或技能进行多跳探索。"
    >
      <button
        class="button secondary"
        type="button"
        :disabled="loading"
        @click="resetView"
      >
        重置视图
      </button>

      <button
        class="button secondary"
        type="button"
        :disabled="!visibleSummary.nodes"
        @click="exportSvg"
      >
        ↓ SVG
      </button>

      <button
        class="button secondary"
        type="button"
        :disabled="!visibleSummary.nodes"
        @click="exportPng"
      >
        ↓ PNG
      </button>

      <button
        class="button primary"
        type="button"
        :disabled="loading"
        @click="loadGraph(true)"
      >
        <AppIcon name="refresh" :size="16" />
        {{ loading ? '构建中' : '构建 / 更新图谱' }}
      </button>
    </PageHeader>

    <section class="surface graph-control-panel">
      <header class="surface-head graph-control-head">
        <div>
          <span class="eyebrow">01 · 图谱构建参数</span>
          <h2>选择需要构建的能力图谱</h2>
          <p>
            “图谱规模”控制最大关系数，“最低证据”用于过滤仅被极少量 JD 支持的弱关系。
          </p>
        </div>

        <div class="palette-strip">
          <span
            v-for="color in palette"
            :key="color"
            :style="{ background: color }"
          />
        </div>
      </header>

      <div class="graph-filter-grid">
        <label class="graph-field">
          <span>图谱规模</span>
          <select v-model="sizePreset" class="select">
            <option
              v-for="item in meta.sizes"
              :key="item.value"
              :value="item.value"
            >
              {{ item.label }}
            </option>
          </select>
          <small>{{ selectedSize?.description || '控制图谱展示范围' }}</small>
        </label>

        <label class="graph-field">
          <span>技术栈</span>
          <select v-model="techStack" class="select">
            <option value="">全部技术栈</option>
            <option
              v-for="item in meta.techStacks"
              :key="item"
              :value="item"
            >
              {{ item }}
            </option>
          </select>
          <small>人工智能 / 大数据 / 物联网等</small>
        </label>

        <label class="graph-field">
          <span>岗位级别</span>
          <select v-model="level" class="select">
            <option value="">全部级别</option>
            <option
              v-for="item in meta.levels"
              :key="item"
              :value="item"
            >
              {{ item }}
            </option>
          </select>
          <small>初级 / 中级 / 高级等</small>
        </label>

        <label class="graph-field">
          <span>最低证据数量</span>
          <select v-model.number="minEvidence" class="select">
            <option
              v-for="item in meta.evidenceOptions"
              :key="item"
              :value="item"
            >
              ≥ {{ item }} 条 JD
            </option>
          </select>
          <small>越高越可信，关系数量越少</small>
        </label>
      </div>
    </section>

    <section class="graph-metrics">
      <article class="graph-metric-card">
        <span>当前岗位</span>
        <strong>{{ fmt(visibleSummary.roles) }}</strong>
        <small>ROLE NODES</small>
      </article>

      <article class="graph-metric-card">
        <span>当前技能点</span>
        <strong>{{ fmt(visibleSummary.skills) }}</strong>
        <small>SKILL NODES</small>
      </article>

      <article class="graph-metric-card">
        <span>当前关系</span>
        <strong>{{ fmt(visibleSummary.links) }}</strong>
        <small>RELATIONS</small>
      </article>

      <article class="graph-metric-card accent">
        <span>证据门槛</span>
        <strong>{{ minEvidence }}+</strong>
        <small>DISTINCT JD</small>
      </article>
    </section>

    <section class="surface center-console">
      <div class="center-console-title">
        <div>
          <span class="eyebrow">02 · 中心探索</span>
          <h2>按岗位 / 技能切换中心视图</h2>
        </div>

        <div class="center-mode-tabs">
          <button
            type="button"
            :class="{ active: centerType === 'ALL' }"
            @click="centerType = 'ALL'"
          >
            全景
          </button>
          <button
            type="button"
            :class="{ active: centerType === 'ROLE' }"
            @click="centerType = 'ROLE'"
          >
            岗位中心
          </button>
          <button
            type="button"
            :class="{ active: centerType === 'SKILL' }"
            @click="centerType = 'SKILL'"
          >
            技能中心
          </button>
        </div>
      </div>

      <div
        v-if="centerType !== 'ALL'"
        class="center-selector-row"
      >
        <label class="graph-field center-node-field">
          <span>
            {{ centerType === 'ROLE' ? '选择中心岗位' : '选择中心技能' }}
          </span>
          <select v-model="centerId" class="select">
            <option
              v-for="node in centerCandidates"
              :key="node.id"
              :value="node.id"
            >
              {{ node.name }}
            </option>
          </select>
        </label>

        <label class="graph-field depth-field">
          <span>展开层级</span>
          <select v-model.number="depth" class="select">
            <option :value="1">1 跳 · 直接关系</option>
            <option :value="2">2 跳 · 扩展关联</option>
            <option :value="3">3 跳 · 深度探索</option>
          </select>
        </label>

        <div class="center-tip">
          <b>当前子图</b>
          <span>
            {{ visibleSummary.nodes }} 个节点 · {{ visibleSummary.links }} 条关系
          </span>
        </div>
      </div>
    </section>

    <div v-if="error" class="graph-error">
      {{ error }}
    </div>

    <section class="graph-workspace">
      <article class="surface graph-canvas-panel">
        <header class="graph-canvas-head">
          <div>
            <span class="eyebrow">03 · 图谱交互</span>
            <h2>岗位—技能点关系网络</h2>
            <p>
              滚轮缩放 · 拖拽空白区域平移 · 拖拽节点调整布局 · 点击节点锁定邻居。
            </p>
          </div>

          <div class="canvas-tools">
            <button
              type="button"
              class="mini-button spread-button"
              @click="spreadGraph"
            >
              重新平铺
            </button>

            <button
              v-if="selectedNodeId || selectedEdge"
              type="button"
              class="mini-button"
              @click="clearSelection"
            >
              清除高亮
            </button>
            <span class="graph-source-badge">MYSQL GOVERNED</span>
          </div>
        </header>

        <div class="graph-legend">
          <span class="legend-title">关系</span>
          <span class="legend-item">
            <i class="legend-line required" />
            必备技能
          </span>
          <span class="legend-item">
            <i class="legend-line bonus" />
            加分技能
          </span>
          <span class="legend-item">
            <i class="legend-line mentioned" />
            相关技能
          </span>
          <span class="legend-divider" />
          <span class="legend-title">节点</span>
          <span class="legend-item">
            <i class="legend-role" />
            岗位
          </span>
          <span class="legend-item">
            <i class="legend-skill" />
            技能点
          </span>
        </div>

        <div
          v-if="visibleGraph.nodes.length"
          class="chart-box"
        >
          <EChart
            ref="chartRef"
            :option="chartOption"
            :loading="loading"
            renderer="svg"
            :height="chartHeight"
            @click="handleChartClick"
          />
        </div>

        <div v-else class="graph-empty">
          <div class="graph-empty-icon">
            <AppIcon name="network" :size="34" />
          </div>
          <h3>当前条件下暂无图谱关系</h3>
          <p>
            可以降低“最低证据数量”，或切换技术栈和岗位级别后重新构建。
          </p>
        </div>
      </article>

      <aside class="surface graph-detail-panel">
        <header class="detail-head">
          <span class="eyebrow">04 · 节点与证据</span>
          <h2>图谱详情</h2>
          <p>点击节点或关系查看当前知识图谱的证据与关联对象。</p>
        </header>

        <template v-if="selectedNode">
          <div class="selected-node-heading">
            <span
              class="selected-color"
              :style="{ background: stackColor(selectedNode.stack) }"
            />
            <div>
              <small>{{ roleSkillLabel(selectedNode) }}</small>
              <h3>{{ selectedNode.name }}</h3>
            </div>
          </div>

          <template v-if="selectedNode.type === 'ROLE'">
            <div class="detail-stat-grid">
              <div>
                <span>JD 证据</span>
                <strong>{{ fmt(selectedNode.sampleCount) }}</strong>
              </div>
              <div>
                <span>可信度</span>
                <strong>{{ pct(selectedNode.confidence) }}</strong>
              </div>
            </div>

            <div class="detail-property">
              <span>技术栈</span>
              <b>{{ selectedNode.stack || '未分类' }}</b>
            </div>
            <div class="detail-property">
              <span>岗位级别</span>
              <b>{{ selectedNode.meta || '未标注' }}</b>
            </div>
            <div class="detail-property">
              <span>直接关联技能</span>
              <b>{{ selectedNeighbors.length }} 项</b>
            </div>
          </template>

          <template v-else>
            <div class="detail-stat-grid">
              <div>
                <span>JD 证据</span>
                <strong>{{ fmt(selectedNode.evidenceCount) }}</strong>
              </div>
              <div>
                <span>关联岗位</span>
                <strong>{{ fmt(selectedNode.roleCount) }}</strong>
              </div>
              <div>
                <span>可信度</span>
                <strong>{{ pct(selectedNode.confidence) }}</strong>
              </div>
              <div>
                <span>证据强度</span>
                <strong>
                  {{ Number(selectedNode.supportWeight || 0).toFixed(1) }}
                </strong>
              </div>
            </div>

            <div class="detail-property">
              <span>技能技术栈</span>
              <b>{{ selectedNode.stack || '未分类' }}</b>
            </div>
            <div class="detail-property">
              <span>技能类别</span>
              <b>{{ selectedNode.meta || '技能点' }}</b>
            </div>
          </template>

          <button
            class="button primary full-width graph-center-button"
            type="button"
            @click="useSelectedAsCenter"
          >
            以此节点为中心展开
          </button>

          <div class="neighbor-section">
            <div class="neighbor-title">
              <span>直接关联</span>
              <small>TOP {{ selectedNeighbors.length }}</small>
            </div>

            <div
              v-if="selectedNeighbors.length"
              class="neighbor-list"
            >
              <button
                v-for="item in selectedNeighbors"
                :key="`${item.node.id}-${item.link.type}`"
                type="button"
                class="neighbor-row"
                @click="selectNeighbor(item.node)"
              >
                <span
                  class="neighbor-dot"
                  :style="{ background: stackColor(item.node.stack) }"
                />
                <div>
                  <b>{{ item.node.name }}</b>
                  <small>
                    {{ linkLabel(item.link.type) }} ·
                    {{ fmt(item.link.evidenceCount) }} 条证据
                  </small>
                </div>
                <span class="neighbor-arrow">›</span>
              </button>
            </div>

            <p v-else class="detail-muted">
              当前节点暂无直接关系。
            </p>
          </div>
        </template>

        <template v-else-if="selectedEdge">
          <div class="edge-detail">
            <span
              class="relation-badge"
              :class="relationClass(selectedEdge.type)"
            >
              {{ linkLabel(selectedEdge.type) }}
            </span>
            <h3>{{ sourceName(selectedEdge) }}</h3>
            <div class="edge-arrow">↓</div>
            <h3>{{ targetName(selectedEdge) }}</h3>
          </div>

          <div class="detail-stat-grid">
            <div>
              <span>JD 证据</span>
              <strong>{{ fmt(selectedEdge.evidenceCount) }}</strong>
            </div>
            <div>
              <span>可信度</span>
              <strong>{{ pct(selectedEdge.confidence) }}</strong>
            </div>
            <div>
              <span>证据强度</span>
              <strong>
                {{ Number(selectedEdge.supportWeight || 0).toFixed(2) }}
              </strong>
            </div>
            <div>
              <span>必备比例</span>
              <strong>{{ pct(selectedEdge.requiredRatio) }}</strong>
            </div>
          </div>

          <div class="evidence-meter">
            <div class="meter-head">
              <span>必备 / 加分证据结构</span>
              <b>
                {{ pct(selectedEdge.requiredRatio) }} /
                {{ pct(selectedEdge.bonusRatio) }}
              </b>
            </div>
            <div class="meter-track">
              <span
                class="required-part"
                :style="{
                  width: `${Math.round(Number(selectedEdge.requiredRatio || 0) * 100)}%`
                }"
              />
              <span
                class="bonus-part"
                :style="{
                  width: `${Math.round(Number(selectedEdge.bonusRatio || 0) * 100)}%`
                }"
              />
            </div>
          </div>

          <div class="detail-property">
            <span>技术栈</span>
            <b>{{ selectedEdge.techStack || '未分类' }}</b>
          </div>
          <div class="detail-property">
            <span>岗位级别</span>
            <b>{{ selectedEdge.level || '未标注' }}</b>
          </div>
        </template>

        <template v-else>
          <div class="detail-placeholder">
            <div class="placeholder-network">
              <span />
              <span />
              <span />
              <span />
              <i />
              <i />
              <i />
            </div>
            <h3>点击图谱开始探索</h3>
            <p>
              选择岗位可以查看它关联的技能点；选择技能可以反向查看市场中哪些岗位共同需要该技能。
            </p>
          </div>

          <div class="interaction-guide">
            <div>
              <span>01</span>
              <p><b>点击节点</b> 高亮一跳邻居并打开详情。</p>
            </div>
            <div>
              <span>02</span>
              <p><b>拖拽节点</b> 手动调整知识图谱布局。</p>
            </div>
            <div>
              <span>03</span>
              <p><b>滚轮缩放</b> 查看大型图谱中的局部结构。</p>
            </div>
            <div>
              <span>04</span>
              <p><b>中心模式</b> 可围绕岗位或技能展开 1—3 跳关系。</p>
            </div>
          </div>
        </template>
      </aside>
    </section>

    <section class="surface palette-panel">
      <header class="surface-head">
        <div>
          <span class="eyebrow">05 · 图谱配色</span>
          <h2>海洋清风 · 岗位技术栈映射</h2>
          <p>
            使用青绿、湖蓝、米黄和暖橙建立技术栈区分，同时保持与职途智配主系统的浅色蓝绿色界面一致。
          </p>
        </div>
      </header>

      <div class="palette-list">
        <div
          v-for="(color, index) in palette"
          :key="color"
          class="palette-item"
        >
          <span :style="{ background: color }" />
          <b>{{ color }}</b>
          <small>COLOR {{ String(index + 1).padStart(2, '0') }}</small>
        </div>
      </div>
    </section>
  </div>
</template>

<style scoped>
.graph-page {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.graph-page .surface {
  border: 1px solid rgba(188, 208, 201, 0.72);
  border-radius: 18px;
  background: rgba(252, 253, 250, 0.94);
  box-shadow: 0 16px 40px rgba(63, 94, 86, 0.055);
}

.graph-control-panel {
  padding: 22px;
}

.graph-control-head {
  align-items: center;
}

.palette-strip {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 8px 10px;
  border: 1px solid rgba(192, 210, 204, 0.72);
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.76);
}

.palette-strip span {
  width: 18px;
  height: 18px;
  border-radius: 50%;
  box-shadow: inset 0 0 0 1px rgba(31, 60, 54, 0.06);
}

.graph-filter-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 14px;
  margin-top: 18px;
}

.graph-field {
  display: grid;
  gap: 7px;
}

.graph-field > span {
  color: #41615b;
  font-size: 11px;
  font-weight: 800;
  letter-spacing: 0.05em;
}

.graph-field small {
  color: #8a9d98;
  font-size: 9px;
  line-height: 1.55;
}

.graph-metrics {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 14px;
}

.graph-metric-card {
  min-height: 118px;
  display: flex;
  flex-direction: column;
  justify-content: center;
  padding: 19px 21px;
  border: 1px solid rgba(190, 210, 203, 0.7);
  border-radius: 16px;
  background: linear-gradient(
    145deg,
    rgba(255, 255, 255, 0.97),
    rgba(241, 248, 245, 0.92)
  );
}

.graph-metric-card.accent {
  background: linear-gradient(
    145deg,
    rgba(191, 215, 210, 0.48),
    rgba(252, 249, 237, 0.92)
  );
}

.graph-metric-card span {
  color: #6c817c;
  font-size: 10px;
  font-weight: 700;
}

.graph-metric-card strong {
  margin-top: 7px;
  color: #203e38;
  font-size: 32px;
  letter-spacing: -0.04em;
}

.graph-metric-card small {
  margin-top: 7px;
  color: #94a59f;
  font-size: 8px;
  letter-spacing: 0.12em;
}

.center-console {
  padding: 20px 22px;
}

.center-console-title {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 20px;
}

.center-console-title h2 {
  margin: 5px 0 0;
}

.center-mode-tabs {
  display: flex;
  align-items: center;
  gap: 4px;
  padding: 4px;
  border: 1px solid #d2e1dc;
  border-radius: 10px;
  background: #f4f8f6;
}

.center-mode-tabs button {
  min-width: 86px;
  padding: 8px 12px;
  border: 0;
  border-radius: 7px;
  color: #69817a;
  background: transparent;
  cursor: pointer;
  font-size: 10px;
  font-weight: 700;
  transition: 0.2s ease;
}

.center-mode-tabs button:hover {
  color: #2b514a;
}

.center-mode-tabs button.active {
  color: #ffffff;
  background: linear-gradient(135deg, #51999f, #4198ac);
  box-shadow: 0 5px 12px rgba(65, 152, 172, 0.18);
}

.center-selector-row {
  display: grid;
  grid-template-columns: minmax(260px, 1fr) 210px 190px;
  gap: 14px;
  align-items: end;
  margin-top: 18px;
  padding-top: 17px;
  border-top: 1px solid #e4ece8;
}

.center-tip {
  min-height: 61px;
  display: flex;
  flex-direction: column;
  justify-content: center;
  padding: 9px 13px;
  border: 1px solid #d3e2dd;
  border-radius: 9px;
  background: rgba(191, 215, 210, 0.18);
}

.center-tip b {
  color: #365a53;
  font-size: 10px;
}

.center-tip span {
  margin-top: 3px;
  color: #718882;
  font-size: 9px;
}

.graph-workspace {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 292px;
  gap: 16px;
  align-items: stretch;
}

.graph-canvas-panel {
  min-width: 0;
  overflow: hidden;
}

.graph-canvas-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 20px;
  padding: 20px 22px 14px;
}

.graph-canvas-head h2 {
  margin: 5px 0 5px;
}

.graph-canvas-head p {
  margin: 0;
  color: #82938f;
  font-size: 10px;
  line-height: 1.65;
}

.canvas-tools {
  display: flex;
  align-items: center;
  gap: 8px;
}

.mini-button {
  padding: 7px 10px;
  border: 1px solid #c9ddd6;
  border-radius: 7px;
  color: #476d65;
  background: #ffffff;
  cursor: pointer;
  font-size: 9px;
  font-weight: 700;
}

.spread-button {
  border-color: rgba(81, 153, 159, 0.38);
  color: #356c69;
  background: rgba(191, 215, 210, 0.22);
}

.spread-button:hover {
  border-color: rgba(65, 152, 172, 0.58);
  background: rgba(191, 215, 210, 0.36);
}

.graph-source-badge {
  padding: 7px 9px;
  border-radius: 6px;
  color: #397166;
  background: #e5f1ec;
  font-size: 8px;
  font-weight: 800;
  letter-spacing: 0.07em;
}

.graph-legend {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 13px;
  padding: 10px 22px;
  border-top: 1px solid #eef3f0;
  border-bottom: 1px solid #e9f0ec;
  background: rgba(246, 250, 247, 0.72);
}

.legend-title {
  color: #8c9e98;
  font-size: 8px;
  font-weight: 800;
  letter-spacing: 0.08em;
}

.legend-item {
  display: flex;
  align-items: center;
  gap: 6px;
  color: #60756f;
  font-size: 9px;
}

.legend-line {
  width: 23px;
  height: 3px;
  border-radius: 5px;
}

.legend-line.required {
  background: #51999f;
}

.legend-line.bonus {
  background: #ecbc66;
}

.legend-line.mentioned {
  background: #bfd7d2;
}

.legend-divider {
  width: 1px;
  height: 15px;
  background: #dde8e3;
}

.legend-role {
  width: 18px;
  height: 12px;
  border-radius: 4px;
  background: #4198ac;
}

.legend-skill {
  width: 12px;
  height: 12px;
  border-radius: 50%;
  background: #d9cb92;
}

.chart-box {
  min-height: 800px;
  overflow: hidden;
  background:
    radial-gradient(
      circle at 50% 42%,
      rgba(191, 215, 210, 0.16),
      transparent 44%
    ),
    linear-gradient(
      180deg,
      rgba(251, 253, 250, 0.88),
      rgba(247, 250, 247, 0.96)
    );
}

.graph-empty {
  min-height: 650px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  color: #71877f;
  text-align: center;
}

.graph-empty-icon {
  width: 72px;
  height: 72px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  color: #51999f;
  background: rgba(191, 215, 210, 0.36);
}

.graph-empty h3 {
  margin: 14px 0 5px;
  color: #385b54;
}

.graph-empty p {
  max-width: 380px;
  margin: 0;
  font-size: 10px;
  line-height: 1.8;
}

.graph-detail-panel {
  min-width: 0;
  padding: 20px;
}

.detail-head {
  padding-bottom: 16px;
  border-bottom: 1px solid #e5ece9;
}

.detail-head h2 {
  margin: 5px 0 4px;
}

.detail-head p {
  margin: 0;
  color: #8a9b96;
  font-size: 9px;
  line-height: 1.6;
}

.selected-node-heading {
  display: flex;
  align-items: center;
  gap: 11px;
  margin-top: 17px;
  padding: 13px;
  border: 1px solid #dce8e4;
  border-radius: 10px;
  background: #f7faf8;
}

.selected-color {
  width: 37px;
  height: 37px;
  flex: 0 0 auto;
  border: 3px solid #ffffff;
  border-radius: 10px;
  box-shadow: 0 4px 10px rgba(39, 77, 69, 0.13);
}

.selected-node-heading small {
  color: #889a95;
  font-size: 8px;
}

.selected-node-heading h3 {
  margin: 2px 0 0;
  color: #2a4a43;
  font-size: 14px;
}

.detail-stat-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px;
  margin-top: 13px;
}

.detail-stat-grid > div {
  padding: 11px;
  border: 1px solid #e0eae6;
  border-radius: 9px;
  background: #fafcfa;
}

.detail-stat-grid span {
  display: block;
  color: #8c9b97;
  font-size: 8px;
}

.detail-stat-grid strong {
  display: block;
  margin-top: 4px;
  color: #355a52;
  font-size: 16px;
}

.detail-property {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 11px 2px;
  border-bottom: 1px solid #edf2ef;
}

.detail-property span {
  color: #879894;
  font-size: 9px;
}

.detail-property b {
  max-width: 180px;
  color: #3b5d56;
  font-size: 10px;
  text-align: right;
}

.graph-center-button {
  margin-top: 14px;
}

.full-width {
  width: 100%;
  justify-content: center;
}

.neighbor-section {
  margin-top: 18px;
  padding-top: 15px;
  border-top: 1px solid #e3ece8;
}

.neighbor-title {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 8px;
}

.neighbor-title span {
  color: #45675f;
  font-size: 10px;
  font-weight: 800;
}

.neighbor-title small {
  color: #95a49f;
  font-size: 8px;
}

.neighbor-list {
  display: grid;
  gap: 5px;
  max-height: 310px;
  overflow-y: auto;
  padding-right: 2px;
}

.neighbor-row {
  width: 100%;
  display: grid;
  grid-template-columns: 10px minmax(0, 1fr) 12px;
  gap: 8px;
  align-items: center;
  padding: 9px 8px;
  border: 1px solid transparent;
  border-radius: 8px;
  color: inherit;
  background: transparent;
  cursor: pointer;
  text-align: left;
  transition: 0.18s ease;
}

.neighbor-row:hover {
  border-color: #d7e6e0;
  background: #f5f9f7;
}

.neighbor-dot {
  width: 9px;
  height: 9px;
  border-radius: 50%;
}

.neighbor-row b {
  display: block;
  overflow: hidden;
  color: #3e6058;
  font-size: 9px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.neighbor-row small {
  display: block;
  margin-top: 2px;
  color: #92a19d;
  font-size: 8px;
}

.neighbor-arrow {
  color: #9baca7;
  font-size: 15px;
}

.detail-muted {
  color: #8b9b97;
  font-size: 9px;
}

.edge-detail {
  margin-top: 18px;
  padding: 17px 12px;
  border: 1px solid #dee9e5;
  border-radius: 10px;
  background: #f8faf8;
  text-align: center;
}

.edge-detail h3 {
  margin: 8px 0;
  color: #34574f;
  font-size: 12px;
}

.edge-arrow {
  color: #89a29a;
  font-size: 17px;
}

.relation-badge {
  display: inline-flex;
  padding: 5px 8px;
  border-radius: 999px;
  font-size: 8px;
  font-weight: 800;
}

.relation-badge.required {
  color: #326d6f;
  background: rgba(81, 153, 159, 0.17);
}

.relation-badge.bonus {
  color: #95691f;
  background: rgba(236, 188, 102, 0.23);
}

.relation-badge.mentioned {
  color: #66827b;
  background: rgba(191, 215, 210, 0.35);
}

.evidence-meter {
  margin-top: 14px;
  padding: 12px;
  border: 1px solid #e1eae7;
  border-radius: 9px;
}

.meter-head {
  display: flex;
  justify-content: space-between;
  gap: 8px;
}

.meter-head span {
  color: #81938e;
  font-size: 8px;
}

.meter-head b {
  color: #41635b;
  font-size: 8px;
}

.meter-track {
  height: 8px;
  display: flex;
  overflow: hidden;
  margin-top: 9px;
  border-radius: 999px;
  background: #eff3f1;
}

.required-part {
  background: #51999f;
}

.bonus-part {
  background: #ecbc66;
}

.detail-placeholder {
  padding: 42px 8px 26px;
  text-align: center;
}

.detail-placeholder h3 {
  margin: 16px 0 7px;
  color: #45665f;
}

.detail-placeholder p {
  margin: 0;
  color: #879893;
  font-size: 9px;
  line-height: 1.8;
}

.placeholder-network {
  position: relative;
  width: 105px;
  height: 78px;
  margin: 0 auto;
}

.placeholder-network span {
  position: absolute;
  z-index: 2;
  width: 24px;
  height: 24px;
  border: 4px solid #ffffff;
  border-radius: 50%;
  box-shadow: 0 4px 12px rgba(61, 103, 94, 0.12);
}

.placeholder-network span:nth-child(1) {
  left: 41px;
  top: 25px;
  background: #51999f;
}

.placeholder-network span:nth-child(2) {
  left: 2px;
  top: 3px;
  background: #bfd7d2;
}

.placeholder-network span:nth-child(3) {
  right: 1px;
  top: 1px;
  background: #ecbc66;
}

.placeholder-network span:nth-child(4) {
  right: 7px;
  bottom: 0;
  background: #ed805a;
}

.placeholder-network i {
  position: absolute;
  z-index: 1;
  height: 1px;
  background: #bcd0ca;
  transform-origin: left center;
}

.placeholder-network i:nth-of-type(1) {
  width: 50px;
  left: 21px;
  top: 25px;
  transform: rotate(19deg);
}

.placeholder-network i:nth-of-type(2) {
  width: 49px;
  left: 56px;
  top: 37px;
  transform: rotate(-30deg);
}

.placeholder-network i:nth-of-type(3) {
  width: 45px;
  left: 57px;
  top: 43px;
  transform: rotate(29deg);
}

.interaction-guide {
  display: grid;
  gap: 8px;
  padding-top: 15px;
  border-top: 1px solid #e5ece9;
}

.interaction-guide > div {
  display: grid;
  grid-template-columns: 27px 1fr;
  gap: 8px;
  align-items: start;
}

.interaction-guide > div > span {
  width: 25px;
  height: 25px;
  display: grid;
  place-items: center;
  border-radius: 7px;
  color: #4f8075;
  background: #e6f0ec;
  font-size: 8px;
  font-weight: 800;
}

.interaction-guide p {
  margin: 3px 0 0;
  color: #83948f;
  font-size: 8.5px;
  line-height: 1.6;
}

.interaction-guide b {
  color: #4a6a63;
}

.palette-panel {
  padding: 20px 22px;
}

.palette-list {
  display: grid;
  grid-template-columns: repeat(8, minmax(0, 1fr));
  gap: 9px;
  margin-top: 15px;
}

.palette-item {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 5px;
}

.palette-item > span {
  width: 100%;
  height: 42px;
  border-radius: 10px;
  box-shadow: inset 0 0 0 1px rgba(31, 56, 51, 0.06);
}

.palette-item b {
  color: #4a655f;
  font-size: 9px;
}

.palette-item small {
  color: #9aa7a3;
  font-size: 7px;
  letter-spacing: 0.08em;
}

.graph-error {
  padding: 12px 15px;
  border: 1px solid #f0c8bd;
  border-radius: 9px;
  color: #9e5544;
  background: #fff5f1;
  font-size: 10px;
}

@media (max-width: 1180px) {
  .graph-filter-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .graph-workspace {
    grid-template-columns: 1fr;
  }

  .graph-detail-panel {
    min-height: 300px;
  }

  .palette-list {
    grid-template-columns: repeat(4, minmax(0, 1fr));
  }
}

@media (max-width: 820px) {
  .graph-metrics {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .center-console-title {
    align-items: stretch;
    flex-direction: column;
  }

  .center-mode-tabs {
    width: 100%;
  }

  .center-mode-tabs button {
    flex: 1;
  }

  .center-selector-row {
    grid-template-columns: 1fr;
  }

  .graph-canvas-head {
    flex-direction: column;
  }
}

@media (max-width: 560px) {
  .graph-filter-grid,
  .graph-metrics {
    grid-template-columns: 1fr;
  }

  .palette-strip {
    display: none;
  }

  .palette-list {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .graph-legend {
    gap: 8px;
  }
}
</style>
