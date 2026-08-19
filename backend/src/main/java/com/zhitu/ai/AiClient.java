package com.zhitu.ai;

import java.util.Optional;

/**
 * Minimal abstraction for an OpenAI-compatible chat model.
 *
 * Keeping the provider behind this interface makes the question-answering
 * pipeline testable and allows DashScope, OpenAI, local vLLM and compatible
 * gateways to share the same implementation.
 */
public interface AiClient {

    Optional<String> complete(String system, String user);

    boolean enabled();

    default String modelName() {
        return "disabled";
    }

    default Optional<String> lastError() {
        return Optional.empty();
    }
}
