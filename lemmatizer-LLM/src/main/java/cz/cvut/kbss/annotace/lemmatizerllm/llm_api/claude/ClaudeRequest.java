package cz.cvut.kbss.annotace.lemmatizerllm.llm_api.claude;

import java.util.List;

/**
 * @link <a href="https://platform.claude.com/docs/en/api/messages/create">documentation (Create a Message)</a>
 * @link <a href="https://platform.claude.com/docs/en/build-with-claude/handling-stop-reasons">documentation (Stop reasons and fallback)</a>
 * @param max_tokens The maximum number of tokens to generate before stopping.
 */
public record ClaudeRequest(
        String model,
        int max_tokens,
        List<Message> messages
) {
    public record Message(String role, String content) {}
}