package com.zhitu.service;
import com.zhitu.repository.Store;
import jakarta.annotation.PostConstruct;
import org.springframework.stereotype.Service;
import java.util.*;
@Service
public class SkillOntologyService {
 public record Def(String name,String stack,String category,List<String> aliases,List<String> prerequisites){}
 private final Store store; private final Map<String,Def> defs=new LinkedHashMap<>(); private final Map<String,String> aliasToCanonical=new HashMap<>();
 public SkillOntologyService(Store store){this.store=store; seedDefs();}
 private void add(String name,String stack,String cat,List<String> aliases,String...pre){Def d=new Def(name,stack,cat,aliases,List.of(pre));defs.put(name,d);aliasToCanonical.put(norm(name),name);for(String a:aliases)aliasToCanonical.put(norm(a),name);}
 private void seedDefs(){
  add("Java","后端开发","编程语言",List.of("java开发","jdk")); add("Spring Boot","后端开发","框架",List.of("springboot","spring boot"),"Java"); add("Spring Cloud","后端开发","微服务",List.of("springcloud"),"Spring Boot"); add("MySQL","数据基础","数据库",List.of("mysql数据库","关系型数据库")); add("Redis","数据基础","缓存",List.of("redis缓存")); add("Kafka","大数据","消息队列",List.of("apache kafka","消息队列"));
  add("Python","人工智能","编程语言",List.of("python编程","py")); add("机器学习","人工智能","算法",List.of("machine learning","ml"),"Python"); add("深度学习","人工智能","算法",List.of("deep learning","dl"),"机器学习"); add("PyTorch","人工智能","框架",List.of("torch"),"Python","深度学习"); add("TensorFlow","人工智能","框架",List.of("tf"),"Python","深度学习");
  add("大模型API调用","大模型应用","模型接入",List.of("llm api","模型api","openai api"),"Python"); add("Prompt Engineering","大模型应用","提示工程",List.of("prompt engineering","提示工程","prompt设计"),"大模型API调用"); add("RAG","大模型应用","检索增强",List.of("检索增强生成","retrieval augmented generation"),"大模型API调用","向量数据库"); add("LangChain","大模型应用","Agent框架",List.of("langchain框架"),"Python","大模型API调用"); add("LangGraph","大模型应用","Agent框架",List.of("langgraph框架"),"LangChain"); add("AI Agent","大模型应用","智能体",List.of("智能体开发","agent开发","ai智能体"),"Prompt Engineering","大模型API调用"); add("MCP","大模型应用","协议",List.of("model context protocol","模型上下文协议"),"AI Agent"); add("向量数据库","大模型应用","数据库",List.of("milvus","faiss","chroma","pinecone")); add("知识图谱","人工智能","知识工程",List.of("knowledge graph","neo4j"));
  add("Hadoop","大数据","离线计算",List.of("hdfs","mapreduce")); add("Spark","大数据","计算引擎",List.of("apache spark"),"Hadoop"); add("Flink","大数据","实时计算",List.of("apache flink"),"Kafka"); add("数据仓库","大数据","数仓",List.of("数仓","data warehouse")); add("数据治理","大数据","治理",List.of("data governance"),"数据仓库"); add("ETL","大数据","数据集成",List.of("数据清洗","数据集成"));
  add("Docker","云原生","容器",List.of("容器化","docker部署")); add("Kubernetes","云原生","编排",List.of("k8s","容器编排"),"Docker"); add("Linux","云原生","操作系统",List.of("linux运维")); add("Git","工程基础","版本控制",List.of("github","gitlab")); add("CI/CD","云原生","工程效能",List.of("持续集成","持续部署"),"Git","Docker");
  add("物联网协议","物联网","通信协议",List.of("mqtt","modbus","coap")); add("嵌入式C","物联网","编程语言",List.of("c语言","embedded c")); add("边缘计算","物联网","计算架构",List.of("edge computing"),"物联网协议"); add("数字孪生","智能系统","仿真",List.of("digital twin"),"边缘计算"); add("计算机视觉","智能系统","感知",List.of("cv","图像识别"),"深度学习"); add("ROS","智能系统","机器人",List.of("robot operating system"));
  add("RESTful API","后端开发","接口",List.of("rest api","接口开发")); add("微服务","后端开发","架构",List.of("microservice"),"Spring Boot"); add("分布式系统","后端开发","架构",List.of("分布式架构"),"微服务"); add("单元测试","工程基础","质量",List.of("junit","pytest")); add("SQL","数据基础","查询语言",List.of("sql查询"));
 }
 private String norm(String s){return s==null?"":s.toLowerCase(Locale.ROOT).replaceAll("[\\s_-]+","");}
 @PostConstruct public void init(){
  for(Def d:defs.values()){
   Map<String,Object> p=Map.of("n",d.name(),"a",String.join(",",d.aliases()),"s",d.stack(),"c",d.category(),"d",d.category()+"技能点");
   if(store.maybe("SELECT id FROM skill WHERE canonical_name=:n",Map.of("n",d.name())).isPresent())
    store.update("UPDATE skill SET aliases=:a,tech_stack=:s,category=:c,description=:d WHERE canonical_name=:n",p);
   else store.insert("INSERT INTO skill(canonical_name,aliases,tech_stack,category,description) VALUES(:n,:a,:s,:c,:d)",p);
  }
 }
 public String canonicalize(String raw){if(raw==null)return null;String n=norm(raw);if(aliasToCanonical.containsKey(n))return aliasToCanonical.get(n);for(var e:aliasToCanonical.entrySet())if(n.contains(e.getKey())||e.getKey().contains(n))return e.getValue();return raw.trim();}
 public Set<String> extract(String text){String n=norm(text);Set<String>out=new LinkedHashSet<>();for(var e:aliasToCanonical.entrySet())if(e.getKey().length()>1&&n.contains(e.getKey()))out.add(e.getValue());return out;}
 public Def def(String name){return defs.get(canonicalize(name));}
 public List<String> prerequisites(String name){Def d=def(name);return d==null?List.of():d.prerequisites();}
 public String stackOf(String name){Def d=def(name);return d==null?"其他":d.stack();}
 public Collection<Def> all(){return defs.values();}
}
