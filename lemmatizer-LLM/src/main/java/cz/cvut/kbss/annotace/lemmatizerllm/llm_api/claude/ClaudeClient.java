package cz.cvut.kbss.annotace.lemmatizerllm.llm_api.claude;

import com.fasterxml.jackson.core.JsonProcessingException;
import cz.cvut.kbss.annotace.lemmatizerllm.exception.TruncatedResponseException;
import cz.cvut.kbss.annotace.lemmatizerllm.llm_api.BaseLLMClient;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;

/**
 * Client for Anthropic's Claude Messages API (api.anthropic.com/v1/messages).
 *
 * Differences from GroqClient/EInfraClient that shaped this implementation:
 *  - Truncation is signalled via the top-level `stop_reason` field ("max_tokens"),
 *    not a per-choice `finish_reason` like Groq/e-infra - ClaudeResponse now captures
 *    it, and extractAnswer throws TruncatedResponseException on it, so the same
 *    truncation-retry loop used elsewhere (see ClaudeLemmatizerProcessor) works unchanged.
 *  - No per-model key rotation override, unlike Groq/EInfra: this client still uses
 *    BaseLLMClient's single rotating key index shared across all models, since there
 *    was no need yet to track separate rotation state per Claude model (no observed
 *    per-model quota split the way Groq's free tier has for gpt-oss-20b vs 120b). Add
 *    a getApiKey() override here if that changes.
 *  - No reasoning_effort-equivalent is sent. Claude's "extended thinking" lives in a
 *    different request shape (a `thinking` object with a token budget, not a flat
 *    effort string) and isn't wired up here - add it to ClaudeRequest if needed.
 */
public final class ClaudeClient extends BaseLLMClient<ClaudeRequest> {
    private static final String ENDPOINT_URL = "https://api.anthropic.com/v1/messages";
    private static final String ANTHROPIC_VERSION = "2023-06-01";

    // Running conversation for sendWithMemory(). Empty => no thread started yet.
    // send(...) never touches this, so one-shot and memory-based calls on the same
    // client instance don't interfere with each other.
    private final List<ClaudeRequest.Message> conversationHistory = new ArrayList<>();

    public ClaudeClient(String[] apiKey, String model) {
        super(apiKey);
        this.model = model != null ? model : "claude-sonnet-5";
    }

    // ---- one-shot, no memory (inherited send()) ----

    @Override
    protected URI endpoint() {
        return URI.create(ENDPOINT_URL);
    }

    @Override
    protected ClaudeRequest buildBody(String prompt, int maxTokens) {
        return new ClaudeRequest(model, maxTokens, List.of(new ClaudeRequest.Message("user", prompt)));
    }

    @Override
    protected void customizeRequest(HttpRequest.Builder builder) {
        builder.header("x-api-key", getApiKey())
                .header("anthropic-version", ANTHROPIC_VERSION);
    }

    // ---- request builder for memory-based calls ----

    private HttpRequest buildRequest(List<ClaudeRequest.Message> messages, int maxTokens) throws JsonProcessingException {
        return toHttpRequest(new ClaudeRequest(model, maxTokens, messages));
    }

    // ---- stateful call: covers both "first" and "subsequent" turns ----

    /**
     * Appends {@code prompt} to the running conversation and sends the WHOLE history so
     * far - the Messages API is stateless per call, so every call must still carry the
     * full accumulated context (rules/examples from the first turn included). On success
     * the answer is appended too, so the next call continues the same thread; a failed
     * call is rolled back so a retry with the same prompt doesn't duplicate it in history.
     *
     * There is intentionally no separate "first call" method - an empty history simply
     * means this call seeds the conversation, a non-empty one means it's a follow-up.
     */
    public String sendWithMemory(String prompt, int maxTokens) {
        if (prompt == null || prompt.isBlank()) {
            throw new RuntimeException("Prompt cannot be null or empty");
        }

        conversationHistory.add(new ClaudeRequest.Message("user", prompt));

        try {
            HttpRequest request = buildRequest(conversationHistory, maxTokens);
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() != 200) {
                conversationHistory.removeLast();
                throw new RuntimeException("API error: status=%d, body=%s".formatted(
                        response.statusCode(), response.body()));
            }

            String result = extractAnswer(response.body()).trim();
            conversationHistory.add(new ClaudeRequest.Message("assistant", result));
            return result;
        }
        catch (TruncatedResponseException | IllegalStateException e) {
            // no usable answer came back - drop the dangling user turn so a retry
            // (e.g. with a bumped max_tokens) re-adds it cleanly instead of twice
            conversationHistory.removeLast();
            throw e;
        }
        catch (IOException | InterruptedException e) {
            conversationHistory.removeLast();
            throw new RuntimeException(e);
        }
    }

    /** Starts a fresh conversation thread - call between paragraphs/model switches. */
    public void resetMemory() {
        conversationHistory.clear();
    }

    public boolean hasMemory() {
        return !conversationHistory.isEmpty();
    }

    // ---- response parsing ----

    @Override
    protected String extractAnswer(String jsonResponse) throws JsonProcessingException {
        ClaudeResponse response = objectMapper.readValue(jsonResponse, ClaudeResponse.class);
        List<ClaudeResponse.ContentBlock> content = response.content();

        // Pick the first non-empty label block rather than assuming content.getFirst()
        // is label - harmless here since no tools/thinking are configured, but avoids
        // a wrong result if that ever changes and a non-label block comes first.
        String text = null;
        if (content != null) {
            for (ClaudeResponse.ContentBlock block : content) {
                if (block != null && block.text() != null && !block.text().isBlank()) {
                    text = block.text();
                    break;
                }
            }
        }

        if (text == null) {
            String stopReason = response.stop_reason();
            String message = "Empty content in response (stop_reason=%s).".formatted(stopReason);

            if ("max_tokens".equals(stopReason)) {
                throw new TruncatedResponseException(message);
            }
            throw new IllegalStateException(message);
        }

        return text;
    }
}