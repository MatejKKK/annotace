package cz.cvut.kbss.annotace.lemmatizerllm.llm_api.claude;

import java.util.List;

public record ClaudeResponse(List<ContentBlock> content, String stop_reason) {
    public record ContentBlock(String type, String text) {}
}