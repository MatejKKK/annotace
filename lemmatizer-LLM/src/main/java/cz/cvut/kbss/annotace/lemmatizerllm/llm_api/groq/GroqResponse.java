package cz.cvut.kbss.annotace.lemmatizerllm.llm_api.groq;

import java.util.List;

public record GroqResponse(List<Choice> choices) {
    record Choice(Message message, String finish_reason) {}
    record Message(String content) {}
}