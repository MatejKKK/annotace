package cz.cvut.kbss.annotace.lemmatizerllm.llm_api.groq;

import com.fasterxml.jackson.core.JsonProcessingException;
import cz.cvut.kbss.annotace.lemmatizerllm.llm_api.BaseLLMClient;
import cz.cvut.kbss.annotace.lemmatizerllm.exception.TruncatedResponseException;
import lombok.Setter;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;

/**
 * Client for groq.com's LLM API (<a href="https://api.groq.com/openai/v1/chat/completions">endpoint</a>).
 * It is not recommended to be used with active VPN.
 * @link <a href="https://console.groq.com/docs/api-reference">documentation (API Reference)</a>
 */
public final class GroqClient extends BaseLLMClient<GroqRequest> {
    private static final String GROQ_URL = "https://api.groq.com/openai/v1/chat/completions";

    /**
     * Supported is "low" | "medium" | "high".
     * Groq's default is "medium", which eats a large chunk of max_tokens on hidden reasoning before the model writes any actual output.
     * @link <a href="https://console.groq.com/docs/reasoning">documentation (Reasoning)</a>
     */
    @Setter
    private String reasoningEffort = "low";

    // Running conversation for sendWithMemory().
    private final List<GroqRequest.Message> conversationHistory = new ArrayList<>();

    public GroqClient(String[] apiKey, String model) {
        super(apiKey);
        this.model = model != null ? model : "meta-llama/llama-prompt-guard-2-86m";
    }

    @Override
    protected URI endpoint() {
        return URI.create(GROQ_URL);
    }

    @Override
    protected GroqRequest buildBody(String prompt, int maxTokens) {
        return body(List.of(new GroqRequest.Message("user", prompt)), maxTokens);
    }

    @Override
    protected void customizeRequest(HttpRequest.Builder builder) {
        builder.header("Authorization", "Bearer %s".formatted(getApiKey()));
    }

    private GroqRequest body(List<GroqRequest.Message> messages, int maxTokens) {
        return new GroqRequest(model, messages, maxTokens, 0.0, reasoningEffort);
    }

    private HttpRequest buildRequest(List<GroqRequest.Message> messages, int maxTokens) throws JsonProcessingException {
        return toHttpRequest(body(messages, maxTokens));
    }

    /**
     * Appends {@code prompt} to the running conversation and sends the whole history
     * so far, so every call still carries the full accumulated context, incl. the rules/examples
     * from the first turn. On success the answer is appended too, so the next call
     * continues the same thread; a failed call is rolled back so a retry with the same
     * prompt doesn't duplicate it in history.
     */
    public String sendWithMemory(String prompt, int maxTokens) {
        if (prompt == null || prompt.isBlank()) {
            throw new RuntimeException("Prompt cannot be null or empty");
        }

        System.out.println(model + " (memory, turn " + (conversationHistory.size() / 2 + 1) + "): " + prompt);
        conversationHistory.add(new GroqRequest.Message("user", prompt));

        try {
            HttpRequest request = buildRequest(conversationHistory, maxTokens);
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() != 200) {
                conversationHistory.removeLast();
                throw new RuntimeException("API error: status=%d, body=%s".formatted(
                        response.statusCode(), response.body()));
            }

            String result = extractAnswer(response.body()).trim();
            conversationHistory.add(new GroqRequest.Message("assistant", result));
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
        catch (Exception e) {
            conversationHistory.removeLast();
            throw e;
        }
    }

    /** Starts a fresh conversation thread - call between paragraphs/model switches. */
    public void resetMemory() {
        conversationHistory.clear();
    }

    public boolean hasMemory() {
        return !conversationHistory.isEmpty();
    }

    @Override
    protected String extractAnswer(String jsonResponse) throws JsonProcessingException {
        final GroqResponse response = objectMapper.readValue(jsonResponse, GroqResponse.class);
        final List<GroqResponse.Choice> choices = response.choices();

        if (choices == null || choices.isEmpty()) {
            throw new IllegalStateException("No choices in response");
        }

        final GroqResponse.Choice choice = choices.getFirst();
        final String content = choice.message().content();

        if (content == null || content.isBlank()) {
            final String finishReason = choice.finish_reason();
            final String message = ("Empty content in response (finish_reason=%s). This usually means the whole "
                    + "max_tokens budget was spent on hidden reasoning before any answer label was "
                    + "written - raise max_tokens for this prompt and/or lower reasoning_effort.")
                    .formatted(finishReason);

            if ("length".equals(finishReason)) {
                throw new TruncatedResponseException(message);
            }
            throw new IllegalStateException(message);
        }

        return content;
    }
}