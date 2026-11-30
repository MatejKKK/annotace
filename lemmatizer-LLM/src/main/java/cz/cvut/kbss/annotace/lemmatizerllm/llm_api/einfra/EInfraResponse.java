package cz.cvut.kbss.annotace.lemmatizerllm.llm_api.einfra;

import java.util.List;

/**
 * @link <a href="https://docs.cerit-sc.cz/en/docs/ai-as-a-service/ai-api">documentation (docs.cerit-sc.cz)</a>
 * @link <a href="https://docs.litellm.ai/docs/reasoning_content">documentation (docs.litellm.ai)</a>
 */
public record EInfraResponse(List<Choice> choices) {
    public record Choice(Message message, String finish_reason) {}
    public record Message(String content) {}
}