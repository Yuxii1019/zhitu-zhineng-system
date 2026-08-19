package com.zhitu.service;

import com.zhitu.dto.ResumeExtraction;
import com.zhitu.repository.Store;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayOutputStream;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ResumeServiceTest {

    @Mock Store store;
    @Mock SkillOntologyService ontology;

    private ResumeService service;

    @BeforeEach
    void setUp() {
        service = new ResumeService(store, ontology);
        when(ontology.extract(anyString())).thenReturn(new LinkedHashSet<>(Set.of(
                "Java", "Spring Boot", "MySQL", "Redis", "Python",
                "FastAPI", "LangChain", "LangGraph", "Milvus", "Docker"
        )));
    }

    @Test
    void parsesUnlabelledSpacedChineseNameAndStructuredResumeSections() {
        when(store.insert(anyString(), any())).thenReturn(88L);
        String resume = """
                张  晨
                智能体工程师 | 大模型应用开发工程师
                13800138000 | zhangchen@example.com | 武汉

                教育经历
                湖北大学 计算机科学与技术 本科 2022.09–2026.06

                实习经历
                示例科技有限公司 大模型应用开发实习生 2025.06–2025.12

                项目经历
                1. 企业知识库智能问答系统 | LangChain、Milvus
                负责 RAG 检索、重排与评测。
                2. 多智能体工作流平台 | LangGraph、FastAPI
                完成智能体状态编排与工具调用。
                3. 岗位能力分析系统 | Java、Spring Boot、MySQL
                完成数据服务和接口开发。

                专业技能
                Java、Spring Boot、MySQL、Redis、Python、FastAPI、LangChain、LangGraph、Milvus、Docker
                """;

        Map<String, Object> result = service.parseText(resume);
        ResumeExtraction extraction = (ResumeExtraction) result.get("extraction");
        Map<?, ?> metrics = (Map<?, ?>) result.get("metrics");

        assertEquals(88L, result.get("resumeId"));
        assertEquals("张晨", extraction.personName());
        assertEquals("本科", extraction.education());
        assertEquals(3, extraction.projects().size());
        assertTrue(extraction.experienceYears() >= 0.4);
        assertTrue(((Number) metrics.get("parseRate")).doubleValue() >= 90D);
        assertEquals(true, metrics.get("phoneRecognized"));
        assertEquals(true, metrics.get("emailRecognized"));
    }

    @Test
    void fallsBackToChineseNameInFileNameWhenBodyHasNoName() {
        ResumeService.ResumeAnalysis analysis = service.analyze(
                "智能体工程师\n专业技能\nJava、Python、Docker",
                "智能体工程师测试简历_张晨.docx"
        );

        assertEquals("张晨", analysis.extraction().personName());
    }

    @Test
    void parsesARealDocxStreamThroughTika() throws Exception {
        when(store.insert(anyString(), any())).thenReturn(89L);
        byte[] docx;
        try (XWPFDocument document = new XWPFDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            for (String line : new String[]{
                    "张  晨",
                    "智能体工程师 | 大模型应用开发工程师",
                    "13800138000 | zhangchen@example.com",
                    "教育经历",
                    "湖北大学 计算机科学与技术 本科 2022.09–2026.06",
                    "实习经历",
                    "示例科技 大模型应用开发实习生 2025.06–2025.12",
                    "项目经历",
                    "1. 企业知识库智能问答系统 | LangChain、Milvus",
                    "2. 多智能体工作流平台 | LangGraph、FastAPI",
                    "3. 岗位能力分析系统 | Java、Spring Boot、MySQL",
                    "专业技能",
                    "Java、Spring Boot、MySQL、Redis、Python、FastAPI、LangChain、LangGraph、Milvus、Docker"
            }) document.createParagraph().createRun().setText(line);
            document.write(output);
            docx = output.toByteArray();
        }

        Map<String, Object> result = service.parse(new MockMultipartFile(
                "file",
                "智能体工程师测试简历_张晨.docx",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                docx
        ));
        ResumeExtraction extraction = (ResumeExtraction) result.get("extraction");
        Map<?, ?> metrics = (Map<?, ?>) result.get("metrics");

        assertEquals("张晨", extraction.personName());
        assertEquals(3, extraction.projects().size());
        assertTrue(((Number) metrics.get("parseRate")).doubleValue() >= 90D);
    }
}
