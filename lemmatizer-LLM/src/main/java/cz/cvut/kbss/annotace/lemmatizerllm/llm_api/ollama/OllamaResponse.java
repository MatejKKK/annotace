package cz.cvut.kbss.annotace.lemmatizerllm.llm_api.ollama;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Non-streaming response of POST /api/chat (only the fields we need).
 * @link <a href="https://docs.ollama.com/api/chat">documentation (Generate a chat message)</a>
 * @param done Indicates whether the chat response has finished
 * @param evalCount Number of tokens generated in the response
 * @param promptEvalCount Number of tokens in the prompt
 */
public record OllamaResponse(
        String model,
        Message message,
        boolean done,
        @JsonProperty("done_reason") String doneReason,
        @JsonProperty("prompt_eval_count") Integer promptEvalCount,
        @JsonProperty("eval_count") Integer evalCount
) {
    /**
     * @param role Always assistant for model responses
     * @param content LLM agent's response
     * @param thinking Optional deliberate thinking trace when think is enabled
     */
    public record Message(String role, String content, String thinking) { }
}