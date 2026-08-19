package com.zhitu.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhitu.ai.AiClient;
import com.zhitu.dto.AgentAnswer;
import com.zhitu.repository.RawDatabaseClient;
import com.zhitu.repository.Store;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AgentQuestionAnswerServiceTest {

    @Mock Store store;
    @Mock RawDatabaseClient raw;
    @Mock RawJobGovernanceService governance;
    @Mock AiClient ai;

    private AgentQuestionAnswerService service;

    @BeforeEach
    void setUp() {
        service = new AgentQuestionAnswerService(
                store,
                raw,
                governance,
                ai,
                new ObjectMapper(),
                20000,
                18000
        );
        when(store.insert(anyString(), any())).thenReturn(1L);
        when(store.list(argThat(sql -> sql != null && sql.contains("agent_chat_message")), any())).thenReturn(List.of());
    }

    @Test
    void modelReceivesGovernedRawDataAsGroundingEvidence() {
        when(governance.analysisSnapshot()).thenReturn(Map.of(
                "readyForAnalysis", true,
                "snapshotVersion", 1200,
                "validRows", 1180
        ));
        when(raw.list(argThat(sql -> sql != null && sql.contains("FROM (SELECT raw_job_id")), any(Object[].class)))
                .thenReturn(List.of(new LinkedHashMap<>(Map.of(
                        "raw_job_id", 42L,
                        "title_standard", "Java开发工程师",
                        "company", "示例科技",
                        "description_clean", "负责Spring Boot服务开发"
                ))));
        when(raw.list(argThat(sql -> sql != null && sql.contains("GROUP_CONCAT")), any(Object[].class)))
                .thenReturn(List.of(Map.of("raw_job_id", 42L, "skills", "Java、Spring Boot、MySQL")));
        when(store.list(argThat(sql -> sql != null && sql.contains("FROM role_skill")), any()))
                .thenReturn(List.of(Map.of(
                        "role_name", "Java开发工程师",
                        "skill_name", "Spring Boot",
                        "evidence_count", 12
                )));
        when(ai.modelName()).thenReturn("qwen-plus");
        when(ai.complete(anyString(), anyString())).thenReturn(Optional.of(
                "Java岗位主要要求Spring Boot与MySQL。[证据2]"
        ));

        AgentAnswer result = service.answer("Java岗位需要哪些技能？", "session-1");

        assertEquals("Java岗位主要要求Spring Boot与MySQL。[证据2]", result.answer());
        assertTrue(result.evidence().stream().anyMatch(row -> "governed_job".equals(row.get("evidenceType"))));
        assertTrue(result.agents().stream().anyMatch(name -> name.contains("qwen-plus")));
        verify(ai).complete(
                argThat(prompt -> prompt.contains("唯一事实来源") || prompt.contains("系统提供的检索证据")),
                argThat(prompt -> prompt.contains("Java开发工程师") && prompt.contains("Spring Boot"))
        );
    }

    @Test
    void disabledModelIsClearlyReportedAsRetrievalMode() {
        when(governance.analysisSnapshot()).thenThrow(new IllegalStateException("MySQL unavailable"));
        when(store.list(argThat(sql -> sql != null && sql.contains("FROM emerging_candidate")), any()))
                .thenReturn(List.of(Map.of("candidate_name", "大模型应用工程师", "confidence", 0.88)));
        when(ai.enabled()).thenReturn(false);
        when(ai.modelName()).thenReturn("qwen-plus");
        when(ai.complete(anyString(), anyString())).thenReturn(Optional.empty());

        AgentAnswer result = service.answer("当前有哪些新岗位？", "session-2");

        assertTrue(result.answer().startsWith("当前未启用大模型"));
        assertFalse(result.evidence().isEmpty());
        assertTrue(result.suggestedActions().stream().anyMatch(action -> action.contains("AI_API_KEY")));
    }
}
