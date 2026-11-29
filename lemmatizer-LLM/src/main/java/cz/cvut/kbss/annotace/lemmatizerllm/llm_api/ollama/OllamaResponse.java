package cz.cvut.kbss.annotace.lemmatizerllm.llm_api.ollama;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Non-streaming response of POST /api/chat (only the fields we need). */
public record OllamaResponse(
        String model,
        Message message,
        boolean done,
        @JsonProperty("done_reason") String doneReason,
        @JsonProperty("prompt_eval_count") Integer promptEvalCount,
        @JsonProperty("eval_count") Integer evalCount
) {
    public record Message(String role, String content, String thinking) {
    }
}