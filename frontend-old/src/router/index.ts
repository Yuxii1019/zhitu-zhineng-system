import {createRouter,createWebHistory} from 'vue-router'
import AppShell from '@/layout/AppShell.vue'
const routes=[{path:'/',component:AppShell,children:[
 {path:'',name:'dashboard',component:()=>import('@/views/DashboardView.vue'),meta:{title:'系统总览'}},
 {path:'governance',component:()=>import('@/views/GovernanceView.vue'),meta:{title:'数据治理智能体'}},
 {path:'parsing',component:()=>import('@/views/JobParsingView.vue'),meta:{title:'JD 解析'}},
 {path:'emerging',component:()=>import('@/views/EmergingView.vue'),meta:{title:'新岗位发现'}},
 {path:'evolution',component:()=>import('@/views/EvolutionView.vue'),meta:{title:'岗位能力演化'}},
 {path:'graph',component:()=>import('@/views/GraphView.vue'),meta:{title:'能力全景图谱'}},
 {path:'matching',component:()=>import('@/views/MatchingView.vue'),meta:{title:'人岗匹配诊断'}},
 {path:'learning',component:()=>import('@/views/LearningView.vue'),meta:{title:'学习路径规划'}},
 {path:'audit',component:()=>import('@/views/AuditView.vue'),meta:{title:'可信审核中心'}},
 {path:'chat',component:()=>import('@/views/ChatView.vue'),meta:{title:'智能体协同问答'}}]}]
export default createRouter({history:createWebHistory(),routes,scrollBehavior:()=>({top:0})})
