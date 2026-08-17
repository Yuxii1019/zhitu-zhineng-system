import http from './http'
export const api={
 dashboard:()=>http.get('/dashboard/overview'),runPipeline:()=>http.post('/orchestrator/run-full-pipeline'),
 documents:(limit=100)=>http.get('/data/documents',{params:{limit}}),quality:()=>http.get('/data/quality'),importUrl:(url:string,sourceType='WEB')=>http.post('/data/url',{url,sourceType}),uploadData:(f:File,type='REPORT')=>{const d=new FormData();d.append('file',f);d.append('sourceType',type);return http.post('/data/upload',d)},importCsv:(f:File)=>{const d=new FormData();d.append('file',f);return http.post('/data/import/csv',d)},
 jobs:(limit=200)=>http.get('/jobs',{params:{limit}}),parseAll:()=>http.post('/jobs/parse-all'),role:(id:number)=>http.get(`/jobs/roles/${id}`),
 candidates:()=>http.get('/emerging/candidates'),discover:()=>http.post('/emerging/discover'),
 evolutions:()=>http.get('/evolution/events'),analyzeEvolution:()=>http.post('/evolution/analyze'),
 panorama:(techStack='',level='',limit=500)=>http.get('/graph/panorama',{params:{techStack:techStack||undefined,level:level||undefined,limit}}),roles:()=>http.get('/graph/roles'),
 resumes:()=>http.get('/resumes'),parseResume:(f:File)=>{const d=new FormData();d.append('file',f);return http.post('/resumes/parse',d)},parseResumeText:(text:string)=>http.post('/resumes/parse-text',{text}),
 matches:()=>http.get('/matches'),analyzeMatch:(resumeId:number,roleId:number)=>http.post('/matches/analyze',{resumeId,roleId}),match:(id:number)=>http.get(`/matches/${id}`),
 paths:()=>http.get('/learning'),generatePath:(matchId:number,weeks=12,hoursPerWeek=8)=>http.post('/learning/generate',{matchId,weeks,hoursPerWeek}),path:(id:number)=>http.get(`/learning/${id}`),
 pending:()=>http.get('/audits/pending'),auditHistory:()=>http.get('/audits/history'),decide:(type:string,id:number,action:string,comment='',patch={})=>http.post(`/audits/${type}/${id}/decision`,{action,reviewer:'竞赛管理员',comment,patch}),
 chat:(message:string,sessionId='demo')=>http.post('/agent/chat',{message,sessionId}),runs:()=>http.get('/agent/runs')
}
