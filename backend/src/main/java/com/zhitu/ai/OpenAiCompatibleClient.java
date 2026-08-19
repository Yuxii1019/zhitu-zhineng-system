package com.zhitu.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;
import java.util.Optional;

@Component
public class OpenAiCompatibleClient implements AiClient {

    private static final Logger log = LoggerFactory.getLogger(OpenAiCompatibleClient.class);

    private final RestClient client;
    private final ObjectMapper mapper;
    private final boolean enabled;
    private final String apiKey;
    private final String model;
    private final int maxTokens;
    private volatile String lastError;

    public OpenAiCompatibleClient(
            RestClient.Builder builder,
            ObjectMapper mapper,
            @Value("${app.ai.base-url}") String baseUrl,
            @Value("${app.ai.api-key:}") String apiKey,
            @Value("${app.ai.model:qwen-plus}") String model,
            @Value("${app.ai.enabled:true}") boolean configuredEnabled,
            @Value("${app.ai.connect-timeout-ms:5000}") int connectTimeoutMs,
            @Value("${app.ai.read-timeout-ms:60000}") int readTimeoutMs,
            @Value("${app.ai.max-tokens:1200}") int maxTokens
    ) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Math.max(1000, connectTimeoutMs));
        requestFactory.setReadTimeout(Math.max(5000, readTimeoutMs));
        this.client = builder
                .baseUrl(stripTrailingSlash(baseUrl))
                .requestFactory(requestFactory)
                .build();
        this.mapper = mapper;
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.model = model == null || model.isBlank() ? "qwen-plus" : model.trim();
        this.maxTokens = Math.max(256, Math.min(maxTokens, 8192));
        this.enabled = configuredEnabled && !this.apiKey.isBlank();

        if (configuredEnabled && this.apiKey.isBlank()) {
            log.info("大模型问答未启用：未配置 app.ai.api-key / AI_API_KEY");
        }
    }

    @Override
    public boolean enabled() {
        return enabled;
    }

    @Override
    public String modelName() {
        return model;
    }

    @Override
    public Optional<String> lastError() {
        return Optional.ofNullable(lastError);
    }

    @Override
    public Optional<String> complete(String system, String user) {
        if (!enabled) {
            return Optional.empty();
        }

        try {
            Map<String, Object> body = Map.of(
                    "model", model,
                    "temperature", 0.1,
                    "max_tokens", maxTokens,
                    "messages", List.of(
                            Map.of("role", "system", "content", system),
                            Map.of("role", "user", "content", user)
                    )
            );
            String responseBody = client.post()
                    .uri("/chat/completions")
                    .header("Authorization", "Bearer " + apiKey)
                    .body(body)
                    .retrieve()
                    .body(String.class);

            JsonNode root = mapper.readTree(responseBody);
            JsonNode content = root.path("choices").path(0).path("message").path("content");
            String answer = content.isTextual() ? content.asText().trim() : "";
            if (answer.isBlank()) {
                throw new IllegalStateException("模型响应中没有 choices[0].message.content");
            }
            lastError = null;
            return Optional.of(answer);
        } catch (Exception ex) {
            lastError = rootMessage(ex);
            log.warn("大模型调用失败（model={}）：{}", model, lastError);
            return Optional.empty();
        }
    }

    private static String stripTrailingSlash(String value) {
        String result = value == null ? "" : value.trim();
        while (result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        if (result.isBlank()) {
            throw new IllegalArgumentException("app.ai.base-url 不能为空");
        }
        return result;
    }

    private static String rootMessage(Throwable throwable) {
        Throwable cursor = throwable;
        while (cursor.getCause() != null && cursor.getCause() != cursor) {
            cursor = cursor.getCause();
        }
        String message = cursor.getMessage();
        return message == null || message.isBlank()
                ? cursor.getClass().getSimpleName()
                : message;
    }
}
