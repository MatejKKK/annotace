package cz.cvut.kbss.annotace.lemmatizerllm.llm_api.groq;

import java.util.List;

/**
 * @link <a href="https://console.groq.com/docs/api-reference">documentation (API Reference)</a>
 * @param max_completion_tokens The maximum number of tokens that can be generated in the chat completion.
 *                              The total length of input tokens and generated tokens is limited by the model's context length.
 * @param reasoning_effort <ul>
 *                         <li>{@code qwen3} models support none to disable reasoning and default or null to use the model default.</li>
 *                         <li>{@code qwen/qwen3.8-27b} additionally supports low, medium, and high. Its default is none; high selects the model's native xhigh mode.</li>
 *                         <li>{@code openai/gpt-oss-20b} and {@code openai/gpt-oss-120b} support 'low', 'medium', or 'high'. 'medium' is the default value.</li>
 *                         <li>Values outside a model's supported set are rejected with a 400.</li>
 * </ul>
 */
public record GroqRequest(
        String model,
        List<Message> messages,
        int max_completion_tokens,
        double temperature,
        String reasoning_effort
) {
    record Message(String role, String content) {}
}