package cz.cvut.kbss.annotace.lemmatizerllm.llm_api.ollama;

import com.fasterxml.jackson.core.JsonProcessingException;
import cz.cvut.kbss.annotace.lemmatizerllm.exception.TruncatedResponseException;
import cz.cvut.kbss.annotace.lemmatizerllm.llm_api.BaseLLMClient;

import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Client for a local model served by Ollama (POST /api/chat). No API key needed.
 * Not thread-safe because of the conversation history.
 * @link <a href="https://docs.ollama.com/api/chat">documentation (Generate a chat message)</a>
 */
public final class OllamaClient extends BaseLLMClient<OllamaRequest> {
    private static final String DEFAULT_MODEL = "gemma4:12b";

    /** localhost */
    private final URI endpoint;
    /** Maximum number of tokens to generate */
    private final int numCtx;
    /** boolean for most models, "low"/"medium"/"high" for gpt-oss, null = model default */
    private final Object think;

    private final List<OllamaRequest.Message> conversationHistory = new ArrayList<>();

    /**
     * @param baseUrl e.g. <a href="http://localhost:8080">localhost</a>
     * @param model   name as shown by {@code ollama list}
     * @param numCtx  context window in tokens (prompt + answer)
     * @param think   false/true, "low"/"medium"/"high" for gpt-oss, or null
     */
    public OllamaClient(String baseUrl, String model, int numCtx, Object think) {
        this.endpoint = URI.create(baseUrl + "/api/chat");
        this.model = model != null ? model : DEFAULT_MODEL;
        this.numCtx = numCtx;
        this.think = think;
    }

    @Override
    protected URI endpoint() {
        return endpoint;
    }

    //Local inference is slow, especially the first call (model loading) or on CPU
    @Override
    protected Duration requestTimeout() {
        return Duration.ofMinutes(10);
    }

    @Override
    protected OllamaRequest buildBody(String prompt, int maxTokens) {
        return body(List.of(new OllamaRequest.Message("user", prompt)), maxTokens);
    }

    private OllamaRequest body(List<OllamaRequest.Message> messages, int maxTokens) {
        return new OllamaRequest(
                model,
                List.copyOf(messages),
                false, // Ollama streams by default
                think,
                "5m", // keep the model loaded between calls
                new OllamaRequest.Options(maxTokens, numCtx, 0.0)
        );
    }

    public String sendWithMemory(String prompt, int maxTokens) {
        if (prompt == null || prompt.isBlank()) {
            throw new RuntimeException("Prompt cannot be null or empty");
        }

        conversationHistory.add(new OllamaRequest.Message("user", prompt));
        boolean answered = false;
        try {
            String result = execute(toHttpRequest(body(conversationHistory, maxTokens)));
            conversationHistory.add(new OllamaRequest.Message("assistant", result));
            answered = true;
            return result;
        }
        catch (JsonProcessingException e) {
            throw new RuntimeException(e);
        }
        finally {
            if (!answered) {
                conversationHistory.removeLast(); // so that a retry does not duplicate the turn
            }
        }
    }

    public void resetMemory() {
        conversationHistory.clear();
    }

    public boolean hasMemory() {
        return !conversationHistory.isEmpty();
    }

    @Override
    protected String extractAnswer(String jsonResponse) throws JsonProcessingException {
        final OllamaResponse response = objectMapper.readValue(jsonResponse, OllamaResponse.class);

        // Check truncation first: a cut-off answer may still contain some text.
        if ("length".equals(response.doneReason())) {
            throw new TruncatedResponseException("Truncated response (done_reason=length, eval_count=%s)."
                    .formatted(response.evalCount()));
        }

        final OllamaResponse.Message message = response.message();
        if (message == null || message.content() == null || message.content().isBlank()) {
            throw new IllegalStateException("Empty content in response (done_reason=%s)."
                    .formatted(response.doneReason()));
        }
        return message.content();
    }
}
