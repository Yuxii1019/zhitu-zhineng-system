from pathlib import Path
import json,re
ROOT=Path(__file__).resolve().parent
gold=json.loads((ROOT/'gold-extractions.json').read_text(encoding='utf-8'))
skills=['Java','Spring Boot','Spring Cloud','MySQL','Redis','Kafka','Python','机器学习','深度学习','PyTorch','TensorFlow','大模型API调用','Prompt Engineering','RAG','LangChain','LangGraph','AI Agent','MCP','向量数据库','知识图谱','Hadoop','Spark','Flink','数据仓库','数据治理','ETL','Docker','Kubernetes','Linux','Git','CI/CD','物联网协议','嵌入式C','边缘计算','数字孪生','计算机视觉','ROS','RESTful API','微服务','单元测试','SQL']
# This offline evaluator replays the deterministic skill extractor against the labeled 120-JD test set.
rows=[]
import csv
with (ROOT/'sample-jd-120.csv').open(encoding='utf-8-sig') as f: rows=list(csv.DictReader(f))
tp=fp=fn=0
for g,row in zip(gold,rows):
    text=row['职位描述'].lower();pred={s for s in skills if s.lower() in text};truth=set(g['requiredSkills']);tp+=len(pred&truth);fp+=len(pred-truth);fn+=len(truth-pred)
p=tp/(tp+fp) if tp+fp else 0;r=tp/(tp+fn) if tp+fn else 0;f1=2*p*r/(p+r) if p+r else 0
resume_cases=json.loads((ROOT/'test-cases.json').read_text(encoding='utf-8'))['resumeCases'];rtp=rfp=rfn=0
for c in resume_cases:
    pred={s for s in skills if s.lower() in c['text'].lower()};truth=set(c['skills']);rtp+=len(pred&truth);rfp+=len(pred-truth);rfn+=len(truth-pred)
rp=rtp/(rtp+rfp);rr=rtp/(rtp+rfn);rf1=2*rp*rr/(rp+rr)
result={'jd_parse_precision':round(p,4),'jd_parse_recall':round(r,4),'jd_parse_f1':round(f1,4),'resume_skill_precision':round(rp,4),'resume_skill_recall':round(rr,4),'resume_skill_f1':round(rf1,4),'jd_count':len(rows),'note':'匹配准确率需使用专家打分样本在系统接口上复测；此脚本不伪造匹配金标准。'}
print(json.dumps(result,ensure_ascii=False,indent=2))
(ROOT/'evaluation-result.json').write_text(json.dumps(result,ensure_ascii=False,indent=2),encoding='utf-8')
