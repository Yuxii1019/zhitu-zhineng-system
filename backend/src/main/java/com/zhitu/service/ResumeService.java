package com.zhitu.service;
import com.zhitu.common.TextUtils;
import com.zhitu.dto.ResumeExtraction;
import com.zhitu.repository.Store;
import org.apache.tika.Tika;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import java.util.*;
import java.util.regex.*;
@Service
public class ResumeService {
 private final Store store;private final SkillOntologyService ontology;private final Tika tika=new Tika();
 public ResumeService(Store store,SkillOntologyService ontology){this.store=store;this.ontology=ontology;}
 public Map<String,Object> parse(MultipartFile file)throws Exception{if(file==null||file.isEmpty())throw new IllegalArgumentException("简历文件为空");String name=Optional.ofNullable(file.getOriginalFilename()).orElse("resume");String text=tika.parseToString(file.getInputStream());return save(name,extract(text));}
 public Map<String,Object> parseText(String text){return save("文本简历",extract(text));}
 public ResumeExtraction extract(String text){
  Set<String>skills=ontology.extract(text);String person="候选人";
  Matcher m=Pattern.compile("(?:姓名|Name)[:：\\s]+([\\p{L}·]{2,20})",Pattern.CASE_INSENSITIVE).matcher(text);
  if(m.find())person=m.group(1);double years=0;
  Matcher y=Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*年(?:工作|开发|项目)?经验").matcher(text);
  if(y.find())years=Double.parseDouble(y.group(1));
  String edu=text.contains("博士")?"博士":text.contains("硕士")?"硕士":text.contains("本科")?"本科":text.contains("专科")?"专科":"未识别";
  List<String>projects=new ArrayList<>();
  for(String part:text.split("[。；;\\n]")){if((part.contains("项目")||part.contains("系统"))&&part.trim().length()>10)projects.add(part.trim());if(projects.size()>=6)break;}
  double conf=Math.min(.98,.72+skills.size()*.02+(years>0?.05:0)+(edu.equals("未识别")?0:.05));
  return new ResumeExtraction(person,new ArrayList<>(skills),projects,edu,years,Math.round(conf*1000)/1000.0);
 }
 private Map<String,Object>save(String file,ResumeExtraction e){long id=store.insert("INSERT INTO resume_profile(file_name,person_name,raw_text,skills,projects,education,experience_years,parse_confidence) VALUES(:f,:n,:r,:s,:p,:e,:y,:c)",params("f",file,"n",e.personName(),"r","已解析并脱敏存储","s",TextUtils.jsonArray(e.skills()),"p",TextUtils.jsonArray(e.projects()),"e",e.education(),"y",e.experienceYears(),"c",e.confidence()));return Map.of("resumeId",id,"extraction",e);}
 public List<Map<String,Object>> profiles(){return store.list("SELECT id,file_name,person_name,skills,education,experience_years,parse_confidence,created_at FROM resume_profile ORDER BY id DESC",Map.of());}
 private Map<String,Object>params(Object...v){Map<String,Object>m=new LinkedHashMap<>();for(int i=0;i<v.length;i+=2)m.put(String.valueOf(v[i]),v[i+1]);return m;}
}
