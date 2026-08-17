package com.zhitu.service;
import com.zhitu.common.*;
import com.zhitu.engine.LearningPathPlanner;
import com.zhitu.repository.Store;
import org.springframework.stereotype.Service;
import java.util.*;
@Service
public class LearningPlanningService {
 private final Store store;private final LearningPathPlanner planner;private final Jsons jsons;
 public LearningPlanningService(Store store,LearningPathPlanner planner,Jsons jsons){this.store=store;this.planner=planner;this.jsons=jsons;}
 public Map<String,Object> generate(long matchId,int weeks,int hours){Map<String,Object>m=store.one("SELECT m.*,r.role_name FROM match_report m JOIN job_role r ON r.id=m.role_id WHERE m.id=:id",Map.of("id",matchId));List<String>missing=TextUtils.jsonList(String.valueOf(m.get("missing_skills")));List<Map<String,Object>>steps=planner.plan(missing,weeks,hours);String title="面向“"+m.get("role_name")+"”的"+weeks+"周进阶路径";String objective="补齐"+String.join("、",missing.stream().limit(5).toList())+"等关键能力，并形成岗位可验证作品集。";long id=store.insert("INSERT INTO learning_path(match_id,title,weeks,objective,steps_json) VALUES(:m,:t,:w,:o,:s)",Map.of("m",matchId,"t",title,"w",weeks,"o",objective,"s",jsons.write(steps)));return detail(id);}
 public Map<String,Object> detail(long id){Map<String,Object>p=store.one("SELECT * FROM learning_path WHERE id=:id",Map.of("id",id));p.put("steps",jsons.listOfMaps(String.valueOf(p.get("steps_json"))));return p;}
 public List<Map<String,Object>> paths(){return store.list("SELECT l.id,l.title,l.weeks,l.objective,l.created_at,m.overall_score FROM learning_path l JOIN match_report m ON m.id=l.match_id ORDER BY l.id DESC",Map.of());}
}
