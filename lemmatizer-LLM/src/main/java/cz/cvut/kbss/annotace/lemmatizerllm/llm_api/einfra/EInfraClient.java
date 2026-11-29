package cz.cvut.kbss.annotace.lemmatizerllm.llm_api.einfra;

import com.fasterxml.jackson.core.JsonProcessingException;
import cz.cvut.kbss.annotace.lemmatizerllm.exception.TruncatedResponseException;
import cz.cvut.kbss.annotace.lemmatizerllm.llm_api.BaseLLMClient;
import lombok.Setter;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Client for e-infra.cz's shared LLM API (<a href="https://llm.ai.e-infra.cz">endpoint</a>), a LiteLLM proxy
 * in front of vLLM-hosted open models - OpenAI-compatible chat/completions, documented
 * at docs.cerit-sc.cz/en/docs/ai-as-a-service/ai-api. Free for academic/research use via
 * an e-infra.cz account; get a key at <a href="https://chat.ai.e-infra.cz">chat.ai.e-infra.cz</a> (Settings > Account >
 * API keys), not the JWT token shown on the same page.
 */
public class EInfraClient extends BaseLLMClient<EInfraRequest> {
    private static final String E_INFRA_URL = "https://llm.ai.e-infra.cz/v1/chat/completions";
    private static final Duration REQUEST_TIMEOUT = Duration.ofMinutes(25);

    @Setter
    private String reasoningEffort = null;

    private final Map<String, Integer> models = new HashMap<>();

    private final List<EInfraRequest.Message> conversationHistory = new ArrayList<>();

    public EInfraClient(String[] apiKey, String model) {
        super(apiKey);
        this.model = model != null ? model : "gpt-oss-120b";
        this.models.put(this.model, 0);
    }

    // ---- one-shot, no memory (inherited send()) ----

    @Override
    protected URI endpoint() {
        return URI.create(E_INFRA_URL);
    }

    @Override
    protected EInfraRequest buildBody(String prompt, int maxTokens) {
        System.out.println(model + ": " + prompt);
        return body(List.of(new EInfraRequest.Message("user", prompt)), maxTokens);
    }

    @Override
    protected void customizeRequest(HttpRequest.Builder builder) {
        builder.header("Authorization", "Bearer %s".formatted(getApiKey()));
    }

    @Override
    protected Duration requestTimeout() {
        return REQUEST_TIMEOUT;
    }

    private EInfraRequest body(List<EInfraRequest.Message> messages, int maxTokens) {
        return new EInfraRequest(model, messages, maxTokens, 0.0, reasoningEffort);
    }

    private HttpRequest buildRequest(List<EInfraRequest.Message> messages, int maxTokens) throws JsonProcessingException {
        return toHttpRequest(body(messages, maxTokens));
    }

    // ---- stateful call: covers both "first" and "subsequent" turns ----

    /**
     * Appends {@code prompt} to the running conversation and sends the WHOLE history so
     * far - e-infra's LiteLLM proxy keeps no per-key conversation state either, so every
     * call must still carry the full accumulated context (rules/examples from the first
     * turn included). On success the answer is appended too, so the next call continues
     * the same thread; a failed call is rolled back so a retry with the same prompt
     * doesn't duplicate it in history.
     * There is intentionally no separate "first call" method - an empty history simply
     * means this call seeds the conversation, a non-empty one means it's a follow-up.
     */
    public String sendWithMemory(String prompt, int maxTokens) {
        if (prompt == null || prompt.isBlank()) {
            throw new RuntimeException("Prompt cannot be null or empty");
        }

        System.out.println(model + " (memory, turn " + (conversationHistory.size() / 2 + 1) + "): " + prompt);
        conversationHistory.add(new EInfraRequest.Message("user", prompt));

        try {
            HttpRequest request = buildRequest(conversationHistory, maxTokens);
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() != 200) {
                conversationHistory.removeLast();
                throw new RuntimeException("API error: status=%d, body=%s".formatted(
                        response.statusCode(), response.body()));
            }

            String result = extractAnswer(response.body()).trim();
            conversationHistory.add(new EInfraRequest.Message("assistant", result));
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

    @Override
    protected String extractAnswer(String jsonResponse) throws JsonProcessingException {
        final EInfraResponse response = objectMapper.readValue(jsonResponse, EInfraResponse.class);
        final List<EInfraResponse.Choice> choices = response.choices();

        if (choices == null || choices.isEmpty()) {
            throw new IllegalStateException("No choices in response");
        }

        final EInfraResponse.Choice choice = choices.getFirst();
        final String content = choice.message().content();

        if (content == null || content.isBlank()) {
            final String finishReason = choice.finish_reason();
            final String message = ("Empty content in response (finish_reason=%s). This usually means the whole "
                    + "max_tokens budget was spent before any answer label was written - raise max_tokens "
                    + "for this prompt (reasoning_effort is not a reliable lever here - see class javadoc).")
                    .formatted(finishReason);

            if ("length".equals(finishReason)) {
                throw new TruncatedResponseException(message);
            }
            throw new IllegalStateException(message);
        }

        return content;
    }

    @Override
    protected int retryTokenCeiling() {
        // No documented per-model context/output ceiling split like Groq's; model/info
        // reports e.g. 131072 context for gpt-oss-120b, so this is a conservative,
        // output-side cap rather than the true model limit.
        return 8192 * 2;
    }

    @Override
    public void setModel(String model) {
        this.model = model;
        if (!models.containsKey(model)) {
            models.put(model, 0);
        }
    }

    // ---- per-model key rotation (same scheme as GroqClient) ----

    @Override
    protected String getApiKey() {
        int currentModelIndex = models.get(model) + 1;
        final String currentApiKey = getApiKeys()[models.get(model)];
        if (currentModelIndex > maxIndex) {
            currentModelIndex = 0;
        }
        models.put(model, currentModelIndex);
        return currentApiKey;
    }
}
