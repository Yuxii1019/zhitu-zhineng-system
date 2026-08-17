package com.zhitu.service;

import com.zhitu.repository.RawDatabaseClient;
import com.zhitu.repository.Store;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 既有岗位能力动态演化。
 *
 * V5：使用百万治理 JD 的最近两个有效年份做岗位-技能频率与要求类型对比，
 * 再把自动检测事件写入 H2 evolution_event，继续复用原人工审核流程。
 */
@Service
public class EvolutionService {

    private final Store store;
    private final RawDatabaseClient raw;
    private final RawJobGovernanceService governance;

    public EvolutionService(Store store, RawDatabaseClient raw, RawJobGovernanceService governance) {
        this.store = store;
        this.raw = raw;
        this.governance = governance;
    }

    public Map<String, Object> analyze() {
        governance.assertReadyForAnalysis();
        governance.ensureSchema();

        String jobs = "`" + RawJobGovernanceService.GOVERNED_TABLE + "`";
        String skills = "`" + RawJobGovernanceService.SKILL_TABLE + "`";

        List<Map<String, Object>> years = raw.list(
                "SELECT published_year AS y,COUNT(*) AS cnt FROM " + jobs +
                        " WHERE valid_for_analysis=1 AND published_year BETWEEN 2000 AND 2100 " +
                        "GROUP BY published_year ORDER BY published_year DESC LIMIT 2"
        );
        if (years.size() < 2) {
            throw new IllegalStateException("至少需要两个已治理年份才能进行岗位能力演化分析");
        }
        int currentYear = number(years.get(0).get("y")).intValue();
        int previousYear = number(years.get(1).get("y")).intValue();

        List<Map<String, Object>> topRoleRows = raw.list(
                "SELECT title_standard AS role_name,COUNT(DISTINCT COALESCE(duplicate_group,CONCAT('U-',raw_job_id))) AS role_count " +
                        "FROM " + jobs + " WHERE valid_for_analysis=1 AND published_year=? " +
                        "AND title_standard IS NOT NULL AND TRIM(title_standard)<>'' " +
                        "GROUP BY title_standard ORDER BY role_count DESC LIMIT 100",
                currentYear
        );
        List<String> roles = topRoleRows.stream()
                .map(row -> text(row.get("role_name")))
                .filter(value -> !value.isBlank())
                .toList();
        if (roles.isEmpty()) {
            throw new IllegalStateException(currentYear + " 年没有可用于演化分析的标准岗位");
        }

        String placeholders = String.join(",", roles.stream().map(v -> "?").toList());
        List<Object> args = new ArrayList<>();
        args.add(previousYear);
        args.add(currentYear);
        args.addAll(roles);

        List<Map<String, Object>> roleCountRows = raw.list(
                "SELECT published_year AS y,title_standard AS role_name," +
                        "COUNT(DISTINCT COALESCE(duplicate_group,CONCAT('U-',raw_job_id))) AS role_count " +
                        "FROM " + jobs + " WHERE valid_for_analysis=1 AND published_year IN (?,?) " +
                        "AND title_standard IN (" + placeholders + ") GROUP BY published_year,title_standard",
                args.toArray()
        );
        Map<String, Long> roleCounts = new LinkedHashMap<>();
        for (Map<String, Object> row : roleCountRows) {
            roleCounts.put(
                    key(number(row.get("y")).intValue(), text(row.get("role_name"))),
                    number(row.get("role_count")).longValue()
            );
        }

        List<Map<String, Object>> skillRows = raw.list(
                "SELECT g.published_year AS y,g.title_standard AS role_name,s.skill_name," +
                        "COUNT(DISTINCT COALESCE(g.duplicate_group,CONCAT('U-',g.raw_job_id))) AS evidence_count," +
                        "SUM(g.duplicate_weight*s.confidence) AS support_weight," +
                        "SUM(CASE WHEN s.requirement_type='REQUIRED' THEN g.duplicate_weight*s.confidence ELSE 0 END) AS required_weight," +
                        "SUM(CASE WHEN s.requirement_type='BONUS' THEN g.duplicate_weight*s.confidence ELSE 0 END) AS bonus_weight " +
                        "FROM " + skills + " s JOIN " + jobs + " g ON g.raw_job_id=s.raw_job_id " +
                        "WHERE g.valid_for_analysis=1 AND g.published_year IN (?,?) " +
                        "AND g.title_standard IN (" + placeholders + ") " +
                        "GROUP BY g.published_year,g.title_standard,s.skill_name",
                args.toArray()
        );

        Map<String, SkillStat> previous = new LinkedHashMap<>();
        Map<String, SkillStat> current = new LinkedHashMap<>();
        for (Map<String, Object> row : skillRows) {
            int year = number(row.get("y")).intValue();
            String roleName = text(row.get("role_name"));
            String skillName = text(row.get("skill_name"));
            long denominator = roleCounts.getOrDefault(key(year, roleName), 0L);
            SkillStat stat = new SkillStat(
                    roleName,
                    skillName,
                    number(row.get("evidence_count")).longValue(),
                    number(row.get("support_weight")).doubleValue(),
                    number(row.get("required_weight")).doubleValue(),
                    number(row.get("bonus_weight")).doubleValue(),
                    denominator == 0 ? 0D : number(row.get("support_weight")).doubleValue() / denominator
            );
            (year == currentYear ? current : previous).put(roleName + "\u0000" + skillName, stat);
        }

        store.update("DELETE FROM evolution_event WHERE status='AUTO_DETECTED'", Map.of());
        List<DetectedEvent> detected = new ArrayList<>();
        Set<String> all = new LinkedHashSet<>();
        all.addAll(previous.keySet());
        all.addAll(current.keySet());

        for (String pair : all) {
            SkillStat before = previous.get(pair);
            SkillStat after = current.get(pair);
            String roleName = after != null ? after.roleName : before.roleName;
            String skillName = after != null ? after.skillName : before.skillName;
            double oldRate = before == null ? 0D : before.rate;
            double newRate = after == null ? 0D : after.rate;
            long evidence = after == null ? 0L : after.evidenceCount;

            String oldType = before == null ? "未纳入" : before.dominantType();
            String newType = after == null ? "待降级/删除" : after.dominantType();
            String changeType = null;
            String explanation = null;

            if (before == null && after != null && after.evidenceCount >= 3 && newRate >= 0.08) {
                changeType = "ADDED";
                explanation = currentYear + " 年该技能在“" + roleName + "”中形成新的稳定需求信号，" +
                        "相对上年从未纳入提升到覆盖约 " + pct(newRate) + " 的有效岗位证据。";
            } else if (before != null && after != null && !oldType.equals(newType)
                    && before.evidenceCount >= 3 && after.evidenceCount >= 3) {
                changeType = "MODIFIED";
                explanation = "该技能的岗位要求类型从“" + oldType + "”变化为“" + newType + "”，" +
                        "且最近两年均有多条治理后 JD 支持，建议审核能力层级调整。";
            } else if (before != null && oldRate >= 0.08 && (after == null || newRate <= oldRate * 0.45)) {
                changeType = "WEAKENED";
                explanation = "该技能在“" + roleName + "”中的证据覆盖由 " + pct(oldRate) +
                        " 降至 " + pct(newRate) + "，可能反映需求弱化、岗位分工变化或旧模板退出。";
            } else if (before != null && after != null && newRate >= Math.max(0.12, oldRate * 1.8)
                    && after.evidenceCount >= 5) {
                changeType = "ADDED";
                explanation = "该技能并非首次出现，但治理后证据覆盖由 " + pct(oldRate) +
                        " 快速上升到 " + pct(newRate) + "，已达到新增核心能力的候选阈值。";
            }

            if (changeType == null) continue;
            double confidence = clamp01(
                    0.48 +
                            Math.min(0.22, Math.log1p(Math.max(evidence, before == null ? 0 : before.evidenceCount)) / 18D) +
                            Math.min(0.20, Math.abs(newRate - oldRate)) +
                            ("MODIFIED".equals(changeType) ? 0.06 : 0D)
            );
            detected.add(new DetectedEvent(
                    roleName,
                    skillName,
                    changeType,
                    oldType,
                    newType,
                    explanation,
                    (int) Math.min(Integer.MAX_VALUE, Math.max(evidence, before == null ? 0 : before.evidenceCount)),
                    confidence
            ));
        }

        detected.sort(Comparator.comparingDouble(DetectedEvent::confidence).reversed());
        if (detected.size() > 500) detected = new ArrayList<>(detected.subList(0, 500));

        for (DetectedEvent event : detected) {
            store.insert(
                    "INSERT INTO evolution_event(" +
                            "role_id,role_name,skill_name,change_type,old_value,new_value,explanation," +
                            "evidence_count,confidence,status,period_from,period_to" +
                            ") VALUES(:roleId,:roleName,:skillName,:changeType,:oldValue,:newValue,:explanation," +
                            ":evidenceCount,:confidence,'AUTO_DETECTED',:periodFrom,:periodTo)",
                    params(
                            "roleId", 0,
                            "roleName", event.roleName,
                            "skillName", event.skillName,
                            "changeType", event.changeType,
                            "oldValue", event.oldValue,
                            "newValue", event.newValue,
                            "explanation", event.explanation,
                            "evidenceCount", event.evidenceCount,
                            "confidence", round6(event.confidence),
                            "periodFrom", LocalDate.of(previousYear, 1, 1),
                            "periodTo", LocalDate.of(currentYear, 12, 31)
                    )
            );
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("source", "zhitu_governed_job + zhitu_governed_job_skill");
        result.put("previousYear", previousYear);
        result.put("currentYear", currentYear);
        result.put("rolesAnalyzed", roles.size());
        result.put("events", detected.size());
        result.put("snapshot", governance.analysisSnapshot());
        result.put("note", "当前演化结果基于本次点击分析时已经治理完成的 JD 快照；后续每新增约 100 条治理数据可重新执行分析更新结果。");
        return result;
    }

    public List<Map<String, Object>> events() {
        return store.list(
                "SELECT * FROM evolution_event ORDER BY confidence DESC,created_at DESC LIMIT 500",
                Map.of()
        );
    }

    private String key(int year, String roleName) {
        return year + "\u0000" + roleName;
    }

    private String pct(double value) {
        return Math.round(value * 1000D) / 10D + "%";
    }

    private Map<String, Object> params(Object... values) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (int i = 0; i < values.length; i += 2) result.put(String.valueOf(values[i]), values[i + 1]);
        return result;
    }

    private Number number(Object value) {
        return value instanceof Number n ? n : 0;
    }

    private String text(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private static double clamp01(double value) {
        return Math.max(0D, Math.min(1D, value));
    }

    private static double round6(double value) {
        return Math.round(value * 1_000_000D) / 1_000_000D;
    }

    private record SkillStat(
            String roleName,
            String skillName,
            long evidenceCount,
            double supportWeight,
            double requiredWeight,
            double bonusWeight,
            double rate
    ) {
        private String dominantType() {
            return requiredWeight >= bonusWeight ? "必备技能" : "加分技能";
        }
    }

    private record DetectedEvent(
            String roleName,
            String skillName,
            String changeType,
            String oldValue,
            String newValue,
            String explanation,
            int evidenceCount,
            double confidence
    ) {
    }
}
