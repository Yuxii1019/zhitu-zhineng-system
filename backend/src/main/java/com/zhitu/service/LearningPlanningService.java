package com.zhitu.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhitu.ai.AiClient;
import com.zhitu.common.Jsons;
import com.zhitu.common.TextUtils;
import com.zhitu.engine.LearningPathPlanner;
import com.zhitu.repository.Store;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

@Service
public class LearningPlanningService {

    private static final String SYSTEM_PROMPT = """
            你是职业能力发展规划专家。请根据真实的人岗匹配报告生成详细、循序渐进、可验证的学习路径。
            必须遵守：
            1. 只围绕输入中的岗位、已掌握技能、技能缺口、项目经历和时间预算规划，不得虚构候选人经历；
            2. 先修能力在前，岗位核心缺口居中，最后必须有一个端到端岗位项目；
            3. 每阶段必须包含目标、规划理由、知识主题、每周任务、交付物、考核方式、成功标准、学习资源类型和总小时数；
            4. 任务必须具体到可执行动作，交付物必须能够放入作品集或用于面试证明；
            5. 周数必须覆盖用户给定周期，不要输出 Markdown，不要输出 JSON 之外的说明。

            仅输出以下 JSON 结构：
            {"title":"...","objective":"...","strategy":["..."],"steps":[{"phase":1,"weekRange":"第1-2周","hours":16,"skill":"...","theme":"...","goal":"...","rationale":"...","topics":["..."],"weeklyTasks":["..."],"deliverables":["..."],"assessment":["..."],"successCriteria":["..."],"resources":["..."],"dependency":"..."}]}
            """;

    private final Store store;
    private final LearningPathPlanner planner;
    private final Jsons jsons;
    private final AiClient ai;
    private final ObjectMapper mapper;

    public LearningPlanningService(
            Store store,
            LearningPathPlanner planner,
            Jsons jsons,
            AiClient ai,
            ObjectMapper mapper
    ) {
        this.store = store;
        this.planner = planner;
        this.jsons = jsons;
        this.ai = ai;
        this.mapper = mapper;
    }

    public Map<String, Object> generate(long matchId, int requestedWeeks, int requestedHours) {
        int weeks = Math.max(1, Math.min(52, requestedWeeks));
        int hours = Math.max(1, Math.min(40, requestedHours));
        Map<String, Object> match = store.one(
                "SELECT m.*,r.role_name,r.tech_stack,r.level_name,p.person_name,p.skills AS resume_skills," +
                        "p.projects AS resume_projects,p.education,p.experience_years " +
                        "FROM match_report m JOIN job_role r ON r.id=m.role_id " +
                        "JOIN resume_profile p ON p.id=m.resume_id WHERE m.id=:id",
                Map.of("id", matchId)
        );
        List<String> missing = TextUtils.jsonList(String.valueOf(match.get("missing_skills")));
        List<Map<String, Object>> fallback = planner.plan(missing, weeks, hours);
        PlanDraft draft = generateWithModel(match, missing, weeks, hours, fallback)
                .orElseGet(() -> fallbackDraft(match, missing, weeks, fallback));

        List<Map<String, Object>> steps = new ArrayList<>(draft.steps());
        if (!steps.isEmpty()) {
            steps.get(0).put("plannerMode", draft.mode());
            steps.get(0).put("modelName", draft.modelName());
            steps.get(0).put("planStrategy", draft.strategy());
        }

        long id = store.insert(
                "INSERT INTO learning_path(match_id,title,weeks,objective,steps_json) VALUES(:m,:t,:w,:o,:s)",
                Map.of(
                        "m", matchId,
                        "t", draft.title(),
                        "w", weeks,
                        "o", draft.objective(),
                        "s", jsons.write(steps)
                )
        );
        return detail(id);
    }

    private Optional<PlanDraft> generateWithModel(
            Map<String, Object> match,
            List<String> missing,
            int weeks,
            int hours,
            List<Map<String, Object>> fallback
    ) {
        if (!ai.enabled()) return Optional.empty();
        Map<String, Object> input = new LinkedHashMap<>();
        input.put("candidate", match.get("person_name"));
        input.put("targetRole", match.get("role_name"));
        input.put("targetStack", match.get("tech_stack"));
        input.put("targetLevel", match.get("level_name"));
        input.put("overallScore", match.get("overall_score"));
        input.put("matchedSkills", TextUtils.jsonList(String.valueOf(match.get("matched_skills"))));
        input.put("missingSkills", missing);
        input.put("suggestions", TextUtils.jsonList(String.valueOf(match.get("suggestions"))));
        input.put("resumeSkills", TextUtils.jsonList(String.valueOf(match.get("resume_skills"))));
        input.put("resumeProjects", TextUtils.jsonList(String.valueOf(match.get("resume_projects"))));
        input.put("education", match.get("education"));
        input.put("experienceYears", match.get("experience_years"));
        input.put("weeks", weeks);
        input.put("hoursPerWeek", hours);
        input.put("deterministicPrerequisitePlan", fallback);

        Optional<String> response = ai.complete(SYSTEM_PROMPT, jsons.write(input));
        if (response.isEmpty()) return Optional.empty();
        try {
            JsonNode root = mapper.readTree(stripCodeFence(response.get()));
            JsonNode stepNodes = root.path("steps");
            if (!stepNodes.isArray() || stepNodes.isEmpty()) return Optional.empty();
            List<Map<String, Object>> steps = mapper.convertValue(stepNodes, new TypeReference<>() {});
            List<Map<String, Object>> normalized = normalizeModelSteps(steps, fallback, weeks, hours);
            if (normalized.isEmpty()) return Optional.empty();
            String title = text(root.get("title"), "面向“" + match.get("role_name") + "”的" + weeks + "周深度进阶路径");
            String objective = text(root.get("objective"), objective(match, missing));
            List<String> strategy = stringList(root.get("strategy"));
            if (strategy.isEmpty()) strategy = defaultStrategy(missing);
            return Optional.of(new PlanDraft(title, objective, strategy, normalized, "AI_DEEP_PLAN", ai.modelName()));
        } catch (Exception ignored) {
            return Optional.empty();
        }
    }

    private List<Map<String, Object>> normalizeModelSteps(
            List<Map<String, Object>> modelSteps,
            List<Map<String, Object>> fallback,
            int weeks,
            int hoursPerWeek
    ) {
        List<Map<String, Object>> result = new ArrayList<>();
        int limit = Math.min(8, modelSteps.size());
        for (int index = 0; index < limit; index++) {
            Map<String, Object> source = modelSteps.get(index);
            Map<String, Object> defaults = fallback.get(Math.min(index, fallback.size() - 1));
            Map<String, Object> step = new LinkedHashMap<>();
            step.put("phase", index + 1);
            for (String key : List.of("weekRange", "skill", "theme", "goal", "rationale", "dependency")) {
                String value = text(source.get(key), String.valueOf(defaults.getOrDefault(key, "")));
                step.put(key, value);
            }
            int defaultHours = number(defaults.get("hours"), hoursPerWeek);
            step.put("hours", Math.max(1, Math.min(weeks * hoursPerWeek, number(source.get("hours"), defaultHours))));
            for (String key : List.of("topics", "weeklyTasks", "deliverables", "assessment", "successCriteria", "resources")) {
                List<String> values = stringList(source.get(key));
                if (values.isEmpty()) values = stringList(defaults.get(key));
                step.put(key, values.stream().limit(8).toList());
            }
            result.add(step);
        }
        return result;
    }

    private PlanDraft fallbackDraft(Map<String, Object> match, List<String> missing, int weeks, List<Map<String, Object>> steps) {
        return new PlanDraft(
                "面向“" + match.get("role_name") + "”的" + weeks + "周深度进阶路径",
                objective(match, missing),
                defaultStrategy(missing),
                steps,
                "RULE_BASED_DETAILED_PLAN",
                "deterministic-fallback"
        );
    }

    private String objective(Map<String, Object> match, List<String> missing) {
        String focus = missing.isEmpty() ? "岗位综合能力" : String.join("、", missing.stream().limit(5).toList());
        return "针对“" + match.get("person_name") + "”与“" + match.get("role_name") + "”的匹配结果，重点补齐" + focus +
                "，通过专项练习、阶段考核和端到端项目形成可验证的岗位作品集。";
    }

    private List<String> defaultStrategy(List<String> missing) {
        return List.of(
                "按照技能前置依赖安排学习顺序，避免直接跳到复杂框架",
                "每个阶段同时覆盖知识、编码、岗位场景和复盘",
                "围绕“" + String.join("、", missing.stream().limit(3).toList()) + "”形成专项证据",
                "最终用端到端项目验证综合岗位胜任力"
        );
    }

    public Map<String, Object> detail(long id) {
        Map<String, Object> path = store.one("SELECT * FROM learning_path WHERE id=:id", Map.of("id", id));
        List<Map<String, Object>> steps = jsons.listOfMaps(String.valueOf(path.get("steps_json")));
        path.put("steps", steps);
        if (!steps.isEmpty()) {
            Map<String, Object> first = steps.get(0);
            path.put("plannerMode", first.getOrDefault("plannerMode", "RULE_BASED_DETAILED_PLAN"));
            path.put("modelName", first.getOrDefault("modelName", "deterministic-fallback"));
            path.put("strategy", stringList(first.get("planStrategy")));
        }
        return path;
    }

    public List<Map<String, Object>> paths() {
        return store.list(
                "SELECT l.id,l.title,l.weeks,l.objective,l.created_at,m.overall_score " +
                        "FROM learning_path l JOIN match_report m ON m.id=l.match_id ORDER BY l.id DESC",
                Map.of()
        );
    }

    private static String stripCodeFence(String value) {
        String result = value == null ? "" : value.trim();
        result = result.replaceFirst("^```(?:json)?\\s*", "").replaceFirst("\\s*```$", "");
        int start = result.indexOf('{');
        int end = result.lastIndexOf('}');
        return start >= 0 && end > start ? result.substring(start, end + 1) : result;
    }

    private static String text(Object value, String fallback) {
        if (value == null) return fallback;
        String result = value instanceof JsonNode node ? node.asText("") : String.valueOf(value);
        result = result.trim();
        return result.isBlank() ? fallback : result;
    }

    private static int number(Object value, int fallback) {
        if (value instanceof Number number) return number.intValue();
        try { return Integer.parseInt(String.valueOf(value)); } catch (Exception ignored) { return fallback; }
    }

    private static List<String> stringList(Object value) {
        if (value == null) return List.of();
        if (value instanceof JsonNode node) {
            if (node.isArray()) {
                List<String> result = new ArrayList<>();
                node.forEach(item -> {
                    if (!item.asText("").isBlank()) result.add(item.asText().trim());
                });
                return result;
            }
            return node.asText("").isBlank() ? List.of() : List.of(node.asText().trim());
        }
        if (value instanceof List<?> list) {
            return list.stream().map(String::valueOf).map(String::trim).filter(item -> !item.isBlank()).toList();
        }
        String text = String.valueOf(value).trim();
        if (text.isBlank()) return List.of();
        return java.util.Arrays.stream(text.split("[；;\\n]"))
                .map(String::trim)
                .filter(item -> !item.isBlank())
                .toList();
    }

    private record PlanDraft(
            String title,
            String objective,
            List<String> strategy,
            List<Map<String, Object>> steps,
            String mode,
            String modelName
    ) {
    }
}
