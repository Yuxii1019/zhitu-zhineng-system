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
    private final AgentQuestionAnswerService questionAnswer;

    public AgentOrchestratorService(
            Store store,
            RawJobGovernanceService rawGovernance,
            TemporalDatasetService temporalDataset,
            EmergingRoleService emerging,
            EvolutionService evolution,
            GraphService graph,
            AgentQuestionAnswerService questionAnswer
    ) {
        this.store = store;
        this.rawGovernance = rawGovernance;
        this.temporalDataset = temporalDataset;
        this.emerging = emerging;
        this.evolution = evolution;
        this.graph = graph;
        this.questionAnswer = questionAnswer;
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
        return chat(message, "default");
    }

    public AgentAnswer chat(String message, String sessionId) {
        return questionAnswer.answer(message, sessionId);
    }

    public Map<String, Object> chatStatus() {
        return questionAnswer.status();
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
