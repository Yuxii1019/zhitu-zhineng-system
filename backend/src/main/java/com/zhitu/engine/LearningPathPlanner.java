package com.zhitu.engine;
import com.zhitu.service.SkillOntologyService;
import org.springframework.stereotype.Component;
import java.util.*;
@Component public class LearningPathPlanner {
 private final SkillOntologyService ontology; public LearningPathPlanner(SkillOntologyService ontology){this.ontology=ontology;}
 public List<Map<String,Object>> plan(List<String> missing,int weeks,int hours){
  LinkedHashSet<String>ordered=new LinkedHashSet<>();for(String s:missing){for(String p:ontology.prerequisites(s))ordered.add(p);ordered.add(s);} if(ordered.isEmpty())ordered.add("综合项目实践");
  List<String> skills=new ArrayList<>(ordered);List<Map<String,Object>>out=new ArrayList<>();int per=Math.max(1,weeks/skills.size());int start=1;
  for(int i=0;i<skills.size();i++){String s=skills.get(i);int end=i==skills.size()-1?weeks:Math.min(weeks,start+per-1);out.add(new LinkedHashMap<>(Map.of("phase",i+1,"skill",s,"weekRange","第"+start+"-"+end+"周","hours",Math.max(4,hours*per),"goal","掌握"+s+"核心概念并完成可验证产出","deliverable",s+"专项练习 + 项目证据","assessment","知识测验、代码/作品评审、岗位场景复盘")));start=end+1;if(start>weeks)break;}
  return out;
 }
}
