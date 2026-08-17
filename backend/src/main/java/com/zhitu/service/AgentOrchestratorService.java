package com.zhitu.service;

import com.zhitu.dto.AgentAnswer;
import com.zhitu.repository.Store;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * 六智能体总控编排器。
 *
 * V10：完整流水线改为“当前治理快照”模式。
 * 只要已经治理至少 100 条 JD，就允许更新总览、探新、验证准备、能力演化、图谱和匹配岗位目录。
 * 每次用户点击“更新当前快照流水线”时重新读取当前已治理数据；不会等待百万治理全部完成。
 */
@Service
public class AgentOrchestratorService {

    private final Store store;
    private final RawJobGovernanceService rawGovernance;
    private final TemporalDatasetService temporalDataset;
    private final EmergingRoleService emerging;
    private final EvolutionService evolution;
    private final GraphService graph;

    public AgentOrchestratorService(
            Store store,
            RawJobGovernanceService rawGovernance,
            TemporalDatasetService temporalDataset,
            EmergingRoleService emerging,
            EvolutionService evolution,
            GraphService graph
    ) {
        this.store = store;
        this.rawGovernance = rawGovernance;
        this.temporalDataset = temporalDataset;
        this.emerging = emerging;
        this.evolution = evolution;
        this.graph = graph;
    }

    public Map<String, Object> runFull() {
        long start = System.currentTimeMillis();
        List<Map<String, Object>> steps = new ArrayList<>();

        Map<String, Object> snapshot = rawGovernance.analysisSnapshot();
        rawGovernance.assertReadyForAnalysis();

        steps.add(run("数据治理智能体", "当前治理快照检查", () -> {
            Map<String, Object> result = new LinkedHashMap<>(snapshot);
            result.put("status", "SNAPSHOT_READY");
            result.put("note", "达到最少 100 条治理记录后即可运行；每次更新都会读取最新快照。 ");
            return result;
        }));

        steps.add(run("岗位洞察智能体", "当前 JD 结构化解析结果确认", () -> {
            Map<String, Object> overview = rawGovernance.overview();
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("status", Boolean.TRUE.equals(overview.get("fullGovernanceComplete"))
                    ? "FULL_READY"
                    : "SNAPSHOT_READY");
            result.put("governedRows", overview.get("governedRows"));
            result.put("validRows", overview.get("validRows"));
            result.put("skillRelations", overview.get("skillRelations"));
            result.put("snapshotVersion", overview.get("snapshotVersion"));
            result.put("analysisScope", overview.get("analysisScope"));
            result.put("quality", overview.get("quality"));
            result.put("source", "MYSQL_GOVERNED_MILLION_JD");
            return result;
        }));

        steps.add(run("岗位洞察智能体", "基于当前快照更新新岗位发现", emerging::discover));

        steps.add(run("可信审核智能体", "年度验证数据快照准备", () -> {
            Map<String, Object> result = new LinkedHashMap<>(temporalDataset.overview());
            result.put("note", "验证页可直接使用当前已治理快照运行；缺少数据的年份窗口会跳过。全量治理完成后再运行一次作为最终结果。 ");
            return result;
        }));

        steps.add(run("岗位洞察智能体", "基于当前快照更新岗位能力演化", evolution::analyze));

        steps.add(run("能力图谱智能体", "基于当前快照更新能力图谱", () -> graph.panorama("", "", 400)));

        steps.add(run("用户画像与匹配智能体", "同步当前岗位目录供匹配使用", () -> {
            List<Map<String, Object>> roles = graph.roles();
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("roleCount", roles.size());
            result.put("snapshot", rawGovernance.analysisSnapshot());
            result.put("note", "匹配页重新选择岗位并执行诊断时，会再次从当前治理快照聚合该岗位技能要求。 ");
            return result;
        }));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("status", "COMPLETED");
        result.put("dataSource", "MYSQL_GOVERNED_MILLION_JD");
        result.put("snapshot", rawGovernance.analysisSnapshot());
        result.put("durationMs", System.currentTimeMillis() - start);
        result.put("steps", steps);
        return result;
    }

    private Map<String, Object> run(
            String agent,
            String task,
            Supplier<Map<String, Object>> action
    ) {
        long started = System.currentTimeMillis();
        try {
            Map<String, Object> output = action.get();
            long duration = System.currentTimeMillis() - started;
            record(agent, task, "SUCCESS", output, duration);

            Map<String, Object> result = new LinkedHashMap<>();
            result.put("agent", agent);
            result.put("task", task);
            result.put("status", "SUCCESS");
            result.put("output", output);
            return result;
        } catch (Exception ex) {
            long duration = System.currentTimeMillis() - started;
            Map<String, Object> failure = Map.of("error", safe(ex.getMessage()));
            record(agent, task, "FAILED", failure, duration);

            Map<String, Object> result = new LinkedHashMap<>();
            result.put("agent", agent);
            result.put("task", task);
            result.put("status", "FAILED");
            result.put("error", safe(ex.getMessage()));
            return result;
        }
    }

    private void record(
            String agent,
            String task,
            String status,
            Object output,
            long durationMs
    ) {
        store.insert(
                "INSERT INTO agent_run(agent_name,task_name,status,input_summary,output_summary,duration_ms) " +
                        "VALUES(:agent,:task,:status,'{}',:output,:duration)",
                Map.of(
                        "agent", agent,
                        "task", task,
                        "status", status,
                        "output", String.valueOf(output),
                        "duration", durationMs
                )
        );
    }

    public AgentAnswer chat(String message) {
        String query = message == null ? "" : message.toLowerCase();
        List<String> agents = new ArrayList<>();
        List<Map<String, Object>> evidence = new ArrayList<>();
        List<String> actions = new ArrayList<>();
        String answer;

        if (query.matches("(?s).*(新岗位|萌芽|agent|rag).*")) {
            agents.add("岗位洞察智能体");
            agents.add("可信审核智能体");
            List<Map<String, Object>> candidates = store.list(
                    "SELECT candidate_name,definition,responsibilities,required_skills,bonus_skills,scenarios," +
                            "novelty_score,confidence,sample_size,source_count,status " +
                            "FROM emerging_candidate ORDER BY novelty_score DESC LIMIT 3",
                    Map.of()
            );
            evidence.addAll(candidates);
            answer = candidates.isEmpty()
                    ? "当前还没有已更新的新岗位候选。可以先在“探新”页面基于当前治理快照执行一次年度探新。"
                    : "当前高潜候选包括：" + candidates.stream()
                    .map(item -> String.valueOf(item.get("candidate_name")))
                    .toList() + "。这些结果来自当前治理快照，建议结合可信审核后发布。";
            actions.add("前往探新页重新运行当前年度候选");
            actions.add("前往审核页检查高风险候选");
        } else if (query.matches("(?s).*(演化|技能变化|弱化|新增技能).*")) {
            agents.add("岗位洞察智能体");
            agents.add("可信审核智能体");
            List<Map<String, Object>> events = store.list(
                    "SELECT role_name,skill_name,change_type,explanation,evidence_count,confidence,status " +
                            "FROM evolution_event ORDER BY confidence DESC LIMIT 5",
                    Map.of()
            );
            evidence.addAll(events);
            answer = events.isEmpty()
                    ? "当前还没有能力演化事件。可以在“演化”页面基于当前治理快照重新执行一次分析。"
                    : "当前已检测到 " + events.size() + " 条高优先级能力变化，可在演化页查看证据并进入人工审核。";
            actions.add("重新运行能力演化分析");
        } else if (query.matches("(?s).*(匹配|简历|差距|缺口).*")) {
            agents.add("用户画像与匹配智能体");
            List<Map<String, Object>> reports = store.list(
                    "SELECT m.id,m.overall_score,m.skill_score,r.role_name,p.person_name,m.created_at " +
                            "FROM match_report m JOIN job_role r ON r.id=m.role_id " +
                            "JOIN resume_profile p ON p.id=m.resume_id ORDER BY m.id DESC LIMIT 3",
                    Map.of()
            );
            evidence.addAll(reports);
            answer = reports.isEmpty()
                    ? "当前还没有匹配报告。进入“匹配”页面刷新岗位列表，再基于当前治理快照执行诊断即可。"
                    : "最近已生成 " + reports.size() + " 份匹配报告。匹配页每次执行诊断时都会重新读取当前治理快照中的岗位技能要求。";
            actions.add("刷新匹配页岗位目录并重新诊断");
        } else {
            agents.add("数据治理智能体");
            agents.add("岗位洞察智能体");
            Map<String, Object> snapshot;
            try {
                snapshot = rawGovernance.analysisSnapshot();
                evidence.add(snapshot);
                answer = "当前系统采用增量快照模式：至少治理 100 条 JD 后即可使用各业务模块。当前快照版本为 " +
                        snapshot.getOrDefault("snapshotVersion", 0) + " 条；每次进入功能页前点击刷新/更新即可使用最新数据。";
            } catch (Exception ex) {
                answer = "当前百万岗位数据源暂不可用，请先检查 MySQL 连接；其他 H2 演示功能仍可继续使用。";
            }
            actions.add("在需要的页面点击刷新或重新分析");
        }

        return new AgentAnswer(
                answer,
                agents,
                evidence,
                actions,
                evidence.isEmpty() ? 0.78 : 0.91
        );
    }

    public List<Map<String, Object>> runs() {
        return store.list(
                "SELECT * FROM agent_run ORDER BY id DESC LIMIT 100",
                Map.of()
        );
    }

    private String safe(String value) {
        if (value == null || value.isBlank()) {
            return "未知错误";
        }
        return value.length() > 1000 ? value.substring(0, 1000) : value;
    }
}
