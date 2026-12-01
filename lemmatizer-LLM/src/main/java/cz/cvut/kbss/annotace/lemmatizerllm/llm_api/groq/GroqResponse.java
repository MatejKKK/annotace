package cz.cvut.kbss.annotace.lemmatizerllm.llm_api.groq;

import java.util.List;

/**
 * @link <a href="https://console.groq.com/docs/api-reference">documentation (API Reference)</a>
 * @link <a href="https://console.groq.com/docs/reasoning">documentation (Reasoning)</a>
 */
public record GroqResponse(List<Choice> choices) {
    /**
     * @param finish_reason The reason the model stopped generating tokens.
     *                      This will be stop if the model hit a natural stop point or a provided stop sequence,
     *                      length if the maximum number of tokens specified in the request was reached,
     *                      tool_calls if the model called a tool.
     */
    record Choice(Message message, String finish_reason) {}
    record Message(String content) {}
}