package cz.cvut.kbss.annotace.lemmatizerllm.llm_api.claude;

import java.util.List;

public record ClaudeRequest(
        String model,
        int max_tokens,
        List<Message> messages
) {
    public record Message(String role, String content) {}
}