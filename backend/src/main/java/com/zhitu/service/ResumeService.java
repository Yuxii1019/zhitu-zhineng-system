package com.zhitu.service;

import com.zhitu.common.TextUtils;
import com.zhitu.dto.ResumeExtraction;
import com.zhitu.repository.Store;
import org.apache.tika.Tika;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.text.Normalizer;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class ResumeService {

    private static final Pattern LABELLED_NAME = Pattern.compile(
            "(?im)^(?:姓名|姓\\s*名|name)\\s*[:：]?\\s*([\\p{IsHan}A-Za-z·•\\s]{2,30})$"
    );
    private static final Pattern EXPLICIT_YEARS = Pattern.compile(
            "(\\d+(?:\\.\\d+)?)\\s*年(?:以上)?(?:工作|开发|项目|相关|行业)?经验"
    );
    private static final Pattern DATE_RANGE = Pattern.compile(
            "(20\\d{2})[./年-](\\d{1,2})?\\s*(?:-|—|–|至|~|～)\\s*" +
                    "(?:(20\\d{2})[./年-](\\d{1,2})?|至今|现在)"
    );
    private static final Pattern PROJECT_HEADING = Pattern.compile(
            "(?m)^\\s*\\d+[.、）)]\\s*([^\\n|]{3,80})(?:\\s*\\|[^\\n]*)?$"
    );
    private static final Pattern PHONE = Pattern.compile("(?<!\\d)1[3-9]\\d{9}(?!\\d)");
    private static final Pattern EMAIL = Pattern.compile(
            "[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}", Pattern.CASE_INSENSITIVE
    );

    private final Store store;
    private final SkillOntologyService ontology;
    private final Tika tika = new Tika();

    public ResumeService(Store store, SkillOntologyService ontology) {
        this.store = store;
        this.ontology = ontology;
    }

    public Map<String, Object> parse(MultipartFile file) throws Exception {
        if (file == null || file.isEmpty()) throw new IllegalArgumentException("简历文件为空");
        String fileName = Optional.ofNullable(file.getOriginalFilename()).orElse("resume");
        String text = normalizeText(tika.parseToString(file.getInputStream()));
        if (text.isBlank()) throw new IllegalArgumentException("简历中没有提取到可读文本，请确认文件不是纯图片或已损坏");
        return save(fileName, analyze(text, fileName));
    }

    public Map<String, Object> parseText(String text) {
        String normalized = normalizeText(text);
        if (normalized.isBlank()) throw new IllegalArgumentException("简历文本为空");
        return save("文本简历", analyze(normalized, ""));
    }

    public ResumeExtraction extract(String text) {
        return analyze(normalizeText(text), "").extraction();
    }

    ResumeAnalysis analyze(String text, String sourceName) {
        String personName = extractPersonName(text, sourceName);
        Set<String> skills = ontology.extract(text);
        List<String> projects = extractProjects(text);
        String education = extractEducation(text);
        double experienceYears = extractExperienceYears(text);
        boolean phoneFound = PHONE.matcher(text).find();
        boolean emailFound = EMAIL.matcher(text).find();

        Map<String, Double> fieldScores = new LinkedHashMap<>();
        fieldScores.put("姓名", "候选人".equals(personName) ? 0D : 15D);
        fieldScores.put("技能", skills.isEmpty() ? 0D : Math.min(25D, 10D + skills.size() * 1.5D));
        fieldScores.put("项目", projects.isEmpty() ? 0D : Math.min(20D, 10D + projects.size() * 3.5D));
        fieldScores.put("学历", "未识别".equals(education) ? 0D : 15D);
        fieldScores.put("经验", experienceYears <= 0 ? 0D : 10D);
        fieldScores.put("联系方式", (phoneFound ? 7.5D : 0D) + (emailFound ? 7.5D : 0D));

        double parseRate = round(fieldScores.values().stream().mapToDouble(Double::doubleValue).sum(), 1);
        List<String> recognized = fieldScores.entrySet().stream()
                .filter(entry -> entry.getValue() > 0)
                .map(Map.Entry::getKey)
                .toList();
        List<String> missing = fieldScores.entrySet().stream()
                .filter(entry -> entry.getValue() == 0)
                .map(Map.Entry::getKey)
                .toList();

        ResumeExtraction extraction = new ResumeExtraction(
                personName,
                new ArrayList<>(skills),
                projects,
                education,
                experienceYears,
                round(parseRate / 100D, 3)
        );

        Map<String, Object> metrics = new LinkedHashMap<>();
        metrics.put("parseRate", parseRate);
        metrics.put("metricName", "字段解析完整率");
        metrics.put("recognizedFields", recognized);
        metrics.put("missingFields", missing);
        metrics.put("fieldScores", fieldScores);
        metrics.put("skillCount", skills.size());
        metrics.put("projectCount", projects.size());
        metrics.put("phoneRecognized", phoneFound);
        metrics.put("emailRecognized", emailFound);
        metrics.put("parserVersion", "resume-parser-v2");
        return new ResumeAnalysis(extraction, metrics);
    }

    private String extractPersonName(String text, String sourceName) {
        Matcher labelled = LABELLED_NAME.matcher(text);
        if (labelled.find()) {
            String value = normalizeNameCandidate(labelled.group(1));
            if (value != null) return value;
        }

        int inspected = 0;
        for (String line : text.split("\\R")) {
            String trimmed = line.trim();
            if (trimmed.isBlank()) continue;
            String value = normalizeNameCandidate(trimmed);
            if (value != null) return value;
            if (++inspected >= 8) break;
        }

        String baseName = sourceName == null ? "" : sourceName.replaceFirst("(?i)\\.(pdf|docx?|txt)$", "");
        String[] parts = baseName.split("[_—-]");
        for (int index = parts.length - 1; index >= 0; index--) {
            String value = normalizeNameCandidate(parts[index]
                    .replaceAll("(?i)resume|cv", "")
                    .replaceAll("简历|测试|样例|模板|工程师", ""));
            if (value != null) return value;
        }
        return "候选人";
    }

    private String normalizeNameCandidate(String raw) {
        if (raw == null) return null;
        String compact = raw.replaceAll("[\\s·•]+", "").trim();
        if (compact.matches("[\\p{IsHan}]{2,4}")
                && !Set.of("姓名", "简历", "候选人", "个人概述", "教育经历", "实习经历", "项目经历", "专业技能").contains(compact)) {
            return compact;
        }
        String latin = raw.trim().replaceAll("\\s+", " ");
        if (latin.matches("(?i)[a-z]{2,20}(?:[ .'-][a-z]{2,20}){1,3}")) return latin;
        return null;
    }

    private List<String> extractProjects(String text) {
        LinkedHashSet<String> projects = new LinkedHashSet<>();
        String projectSection = section(text, "项目经历", "专业技能", "技能清单", "证书与荣誉", "自我评价");
        Matcher headings = PROJECT_HEADING.matcher(projectSection);
        while (headings.find() && projects.size() < 8) {
            String value = headings.group(1).trim().replaceAll("[—-]+$", "");
            if (!value.isBlank()) projects.add(value);
        }

        if (projects.isEmpty()) {
            for (String part : text.split("[。；;\\n]")) {
                String value = part.trim();
                if ((value.contains("项目") || value.contains("系统")) && value.length() > 10) projects.add(value);
                if (projects.size() >= 6) break;
            }
        }
        return new ArrayList<>(projects);
    }

    private String extractEducation(String text) {
        String educationSection = section(text, "教育经历", "实习经历", "工作经历", "项目经历", "专业技能");
        String source = educationSection.isBlank() ? text : educationSection;
        if (source.contains("博士")) return "博士";
        if (source.contains("硕士") || source.contains("研究生")) return "硕士";
        if (source.contains("本科") || source.contains("学士")) return "本科";
        if (source.contains("专科") || source.contains("大专")) return "专科";
        return "未识别";
    }

    private double extractExperienceYears(String text) {
        Matcher explicit = EXPLICIT_YEARS.matcher(text);
        if (explicit.find()) return round(Double.parseDouble(explicit.group(1)), 2);

        String workSection = section(text, "工作经历", "项目经历", "教育经历", "专业技能");
        if (workSection.isBlank()) {
            workSection = section(text, "实习经历", "项目经历", "教育经历", "专业技能");
        }
        Matcher ranges = DATE_RANGE.matcher(workSection);
        int totalMonths = 0;
        Set<String> dedupe = new LinkedHashSet<>();
        while (ranges.find()) {
            String key = ranges.group();
            if (!dedupe.add(key)) continue;
            int startYear = Integer.parseInt(ranges.group(1));
            int startMonth = parseMonth(ranges.group(2), 1);
            int endYear;
            int endMonth;
            if (ranges.group(3) == null) {
                YearMonth now = YearMonth.now();
                endYear = now.getYear();
                endMonth = now.getMonthValue();
            } else {
                endYear = Integer.parseInt(ranges.group(3));
                endMonth = parseMonth(ranges.group(4), 12);
            }
            totalMonths += Math.max(1, (endYear - startYear) * 12 + endMonth - startMonth);
        }
        return totalMonths == 0 ? 0D : round(totalMonths / 12D, 2);
    }

    private static int parseMonth(String raw, int fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        return Math.max(1, Math.min(12, Integer.parseInt(raw)));
    }

    private static String section(String text, String startLabel, String... endLabels) {
        int start = text.indexOf(startLabel);
        if (start < 0) return "";
        start += startLabel.length();
        int end = text.length();
        for (String label : endLabels) {
            int candidate = text.indexOf(label, start);
            if (candidate >= 0 && candidate < end) end = candidate;
        }
        return text.substring(start, end);
    }

    private Map<String, Object> save(String fileName, ResumeAnalysis analysis) {
        ResumeExtraction extraction = analysis.extraction();
        long id = store.insert(
                "INSERT INTO resume_profile(file_name,person_name,raw_text,skills,projects,education,experience_years,parse_confidence) " +
                        "VALUES(:f,:n,:r,:s,:p,:e,:y,:c)",
                params(
                        "f", fileName,
                        "n", extraction.personName(),
                        "r", "已解析并脱敏存储",
                        "s", TextUtils.jsonArray(extraction.skills()),
                        "p", TextUtils.jsonArray(extraction.projects()),
                        "e", extraction.education(),
                        "y", extraction.experienceYears(),
                        "c", extraction.confidence()
                )
        );
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("resumeId", id);
        result.put("extraction", extraction);
        result.put("metrics", analysis.metrics());
        return result;
    }

    public List<Map<String, Object>> profiles() {
        return store.list(
                "SELECT id,file_name,person_name,skills,projects,education,experience_years,parse_confidence,created_at " +
                        "FROM resume_profile ORDER BY id DESC",
                Map.of()
        );
    }

    private static String normalizeText(String text) {
        if (text == null) return "";
        return Normalizer.normalize(text, Normalizer.Form.NFKC)
                .replace('\u00A0', ' ')
                .replaceAll("[ \\t]+", " ")
                .replaceAll(" *\\R *", "\n")
                .replaceAll("\\n{3,}", "\n\n")
                .trim();
    }

    private static double round(double value, int scale) {
        double factor = Math.pow(10, scale);
        return Math.round(value * factor) / factor;
    }

    private Map<String, Object> params(Object... values) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (int index = 0; index < values.length; index += 2) {
            result.put(String.valueOf(values[index]), values[index + 1]);
        }
        return result;
    }

    record ResumeAnalysis(ResumeExtraction extraction, Map<String, Object> metrics) {
    }
}
