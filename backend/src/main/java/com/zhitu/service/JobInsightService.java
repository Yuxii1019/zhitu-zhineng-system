package com.zhitu.service;
import com.zhitu.ai.AiClient;
import com.zhitu.common.*;
import com.zhitu.dto.JobExtraction;
import com.zhitu.repository.Store;
import org.springframework.stereotype.Service;
import java.time.*;
import java.util.*;
@Service
public class JobInsightService {
 private final Store store;private final SkillOntologyService ontology;private final AiClient ai;private final Jsons jsons;
 public JobInsightService(Store store,SkillOntologyService ontology,AiClient ai,Jsons jsons){this.store=store;this.ontology=ontology;this.ai=ai;this.jsons=jsons;}
 public Map<String,Object> parseAll(){List<Map<String,Object>>jobs=store.list("SELECT * FROM job_posting WHERE parsed=false ORDER BY id",Map.of());int ok=0,failed=0;for(var j:jobs)try{parse(((Number)j.get("id")).longValue());ok++;}catch(Exception e){failed++;}return Map.of("total",jobs.size(),"parsed",ok,"failed",failed);}
 public Map<String,Object> parse(long jobId){Map<String,Object>j=store.one("SELECT * FROM job_posting WHERE id=:id",Map.of("id",jobId));String text=j.get("job_title")+"\n"+j.get("description");JobExtraction e=extract(String.valueOf(j.get("job_title")),text,String.valueOf(j.get("tech_stack")),String.valueOf(j.get("level_name")));
  long roleId=upsertRole(e);upsertSkills(roleId,e,j);store.update("UPDATE job_posting SET parsed=true,parse_confidence=:c WHERE id=:id",Map.of("c",e.confidence(),"id",jobId));
  return new LinkedHashMap<>(Map.of("jobId",jobId,"roleId",roleId,"extraction",e));
 }
 public JobExtraction extract(String title,String text,String stack,String level){Set<String>skills=ontology.extract(text);List<String>required=new ArrayList<>(),bonus=new ArrayList<>();String lower=text.toLowerCase();for(String s:skills){int idx=lower.indexOf(s.toLowerCase());String window=idx<0?lower:lower.substring(Math.max(0,idx-25),Math.min(lower.length(),idx+40));if(window.matches("(?s).*(优先|加分|熟悉者优先|bonus).*"))bonus.add(s);else required.add(s);}if(required.isEmpty())required.addAll(skills);
  List<String>resp=new ArrayList<>();for(String p:text.split("[。；;\n]")){String x=p.trim();if(x.length()>8&&(x.contains("负责")||x.contains("建设")||x.contains("开发")||x.contains("设计")))resp.add(x);if(resp.size()>=5)break;}if(resp.isEmpty())resp.add("完成"+title+"相关系统设计、开发与交付");
  List<String>scenarios=new ArrayList<>();for(String k:List.of("智能客服","企业知识库","推荐系统","工业互联网","智慧城市","金融风控","教育智能化","数字孪生","实时数仓"))if(text.contains(k))scenarios.add(k);if(scenarios.isEmpty())scenarios.add(stack+"行业解决方案");double conf=Math.min(.98,.68+skills.size()*.025+(resp.size()>1?.08:0));
  return new JobExtraction(normalizeRole(title),stack,level,resp,required,bonus,scenarios,Math.round(conf*1000)/1000.0,Map.of("mode",ai.enabled()?"hybrid-rules-first":"deterministic-rules","skillEvidence",skills.size()));
 }
 private String normalizeRole(String t){String x=t.replaceAll("[（(].*?[）)]"," ").replaceAll("招聘|急聘|校招|社招"," ").trim();return x.isBlank()?"未命名岗位":x;}
 private long upsertRole(JobExtraction e){Optional<Map<String,Object>>old=store.maybe("SELECT id FROM job_role WHERE role_name=:n",Map.of("n",e.roleName()));String def=e.roleName()+"负责"+String.join("、",e.responsibilities())+"，服务于"+String.join("、",e.scenarios())+"。";if(old.isPresent()){long id=((Number)old.get().get("id")).longValue();store.update("UPDATE job_role SET tech_stack=:s,level_name=:l,definition=:d,responsibilities=:r,scenarios=:sc,confidence=GREATEST(confidence,:c),updated_at=CURRENT_TIMESTAMP WHERE id=:id",params("s",e.techStack(),"l",e.level(),"d",def,"r",TextUtils.jsonArray(e.responsibilities()),"sc",TextUtils.jsonArray(e.scenarios()),"c",e.confidence(),"id",id));return id;}return store.insert("INSERT INTO job_role(role_name,normalized_name,tech_stack,level_name,definition,responsibilities,scenarios,status,confidence) VALUES(:n,:nn,:s,:l,:d,:r,:sc,'PUBLISHED',:c)",params("n",e.roleName(),"nn",e.roleName().toLowerCase(),"s",e.techStack(),"l",e.level(),"d",def,"r",TextUtils.jsonArray(e.responsibilities()),"sc",TextUtils.jsonArray(e.scenarios()),"c",e.confidence()));}
 private void upsertSkills(long roleId,JobExtraction e,Map<String,Object>job){for(String s:e.requiredSkills())upsertRelation(roleId,s,"REQUIRED",.88,job);for(String s:e.bonusSkills())upsertRelation(roleId,s,"BONUS",.58,job);}
 private void upsertRelation(long roleId,String skillName,String type,double weight,Map<String,Object>job){
  String canonical=ontology.canonicalize(skillName);Map<String,Object>skill=store.one("SELECT id FROM skill WHERE canonical_name=:n",Map.of("n",canonical));long sid=((Number)skill.get("id")).longValue();
  Map<String,Object>doc=store.one("SELECT source_name,source_url,duplicate_group,quality_score,stale_score FROM source_document WHERE id=:d",Map.of("d",job.get("document_id")));
  String sourceName=String.valueOf(doc.get("source_name"));String channel=sourceChannel(sourceName);boolean duplicate=doc.get("duplicate_group")!=null;
  Optional<Map<String,Object>>rel=store.maybe("SELECT * FROM role_skill WHERE role_id=:r AND skill_id=:s AND requirement_type=:t",Map.of("r",roleId,"s",sid,"t",type));LocalDate posted=job.get("posted_at") instanceof java.sql.Date d?d.toLocalDate():LocalDate.now();long relId;
  if(rel.isPresent()){
   relId=((Number)rel.get().get("id")).longValue();boolean newSource=store.maybe("SELECT id FROM evidence WHERE target_type='ROLE_SKILL' AND target_id=:id AND (source_name=:channel OR source_name LIKE :prefix) LIMIT 1",params("id",relId,"channel",channel,"prefix",channel+"|%")).isEmpty();
   store.update("UPDATE role_skill SET evidence_count=evidence_count+1,source_count=source_count+:inc,last_seen=:p,confidence=LEAST(0.99,confidence+:delta),importance=GREATEST(importance,:w) WHERE id=:id",params("inc",newSource?1:0,"p",posted,"delta",duplicate?.005:.02,"w",weight,"id",relId));
  }else relId=store.insert("INSERT INTO role_skill(role_id,skill_id,requirement_type,importance,confidence,evidence_count,source_count,first_seen,last_seen,status) VALUES(:r,:s,:t,:w,:c,1,1,:p,:p,'PUBLISHED')",params("r",roleId,"s",sid,"t",type,"w",weight,"c",duplicate?.72:.84,"p",posted));
  double support=duplicate?.68:.86;store.insert("INSERT INTO evidence(target_type,target_id,document_id,excerpt,source_name,source_url,support_score,freshness_score) VALUES('ROLE_SKILL',:t,:d,:e,:n,:u,:s,:f)",params("t",relId,"d",job.get("document_id"),"e",job.get("job_title")+"："+canonical,"n",sourceName,"u",doc.get("source_url"),"s",support,"f",freshness(posted)));
 }
 private String sourceChannel(String name){int i=name.indexOf("|");return i<0?name:name.substring(0,i);}
 public List<Map<String,Object>> jobs(int limit){return store.list("SELECT j.*,r.id role_id FROM job_posting j LEFT JOIN job_role r ON r.role_name=j.job_title ORDER BY j.id DESC LIMIT :n",Map.of("n",Math.min(500,Math.max(1,limit))));}
 public Map<String,Object> role(long id){Map<String,Object>r=store.one("SELECT * FROM job_role WHERE id=:id",Map.of("id",id));List<Map<String,Object>>skills=store.list("SELECT rs.*,s.canonical_name skill_name,s.tech_stack,s.category FROM role_skill rs JOIN skill s ON s.id=rs.skill_id WHERE rs.role_id=:id ORDER BY rs.requirement_type DESC,rs.importance DESC",Map.of("id",id));for(var s:skills)s.put("evidence",store.list("SELECT * FROM evidence WHERE target_type='ROLE_SKILL' AND target_id=:id ORDER BY support_score DESC LIMIT 8",Map.of("id",s.get("id"))));r.put("skills",skills);return r;}
 private double freshness(LocalDate date){long days=Math.abs(java.time.temporal.ChronoUnit.DAYS.between(date,LocalDate.now()));return Math.max(.25,1-days/730.0);}
 private Map<String,Object> params(Object...v){Map<String,Object>m=new LinkedHashMap<>();for(int i=0;i<v.length;i+=2)m.put(String.valueOf(v[i]),v[i+1]);return m;}
}
