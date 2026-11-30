package cz.cvut.kbss.annotace.lemmatizerllm.llm_api.einfra;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * @link <a href="https://docs.cerit-sc.cz/en/docs/ai-as-a-service/ai-api">documentation (docs.cerit-sc.cz)</a>
 * @link <a href="https://docs.litellm.ai/docs/reasoning_content">documentation (docs.litellm.ai)</a>
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record EInfraRequest(
        String model,
        List<Message> messages,
        int max_tokens,
        double temperature,
        String reasoning_effort
) {
    public record Message(String role, String content) {}
}