import axios from 'axios'
import type { ApiResponse } from '@/types'
const http=axios.create({baseURL:'/api',timeout:30000})
http.interceptors.response.use(r=>{const body=r.data as ApiResponse<any>;if(body&&body.success===false) return Promise.reject(new Error(body.message));return body?.data??r.data},e=>Promise.reject(new Error(e.response?.data?.message||e.message||'网络请求失败')))
export default http
