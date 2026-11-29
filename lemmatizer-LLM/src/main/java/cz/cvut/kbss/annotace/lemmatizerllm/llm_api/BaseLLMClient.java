package cz.cvut.kbss.annotace.lemmatizerllm.llm_api;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import cz.cvut.kbss.annotace.lemmatizerllm.exception.TruncatedResponseException;
import lombok.Setter;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * @param <T> DTO of the request body sent to the particular provider.
 */
public abstract class BaseLLMClient<T> {
    protected final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(60))
            .build();

    protected final ObjectMapper objectMapper = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private final String[] apiKey;
    private int currentIndex = 0;
    protected final int maxIndex;

    @Setter
    protected String model;

    /** For providers that require API keys. */
    protected BaseLLMClient(String[] apiKey) {
        if (apiKey == null || apiKey.length == 0) {
            throw new IllegalArgumentException("API key is required");
        }
        this.apiKey = apiKey;
        this.maxIndex = apiKey.length - 1;
    }

    /** For providers without authentication (local models). */
    protected BaseLLMClient() {
        this.apiKey = new String[0];
        this.maxIndex = -1;
    }

    protected int retryTokenCeiling() {
        return 4096;
    }

    public String send(String prompt, int maxTokens) {
        if (prompt == null || prompt.isBlank()) {
            throw new IllegalArgumentException("Prompt cannot be null or empty");
        }

        try {
            return execute(buildRequest(prompt, maxTokens));
        }
        catch (JsonProcessingException e) {
            throw new RuntimeException(e);
        }
    }

    // ---- request building ----

    protected final HttpRequest buildRequest(String prompt, int maxTokens) throws JsonProcessingException {
        return toHttpRequest(buildBody(prompt, maxTokens));
    }

    /** Serializes the DTO and wraps it in a POST request. Usable for memory-based calls too. */
    protected final HttpRequest toHttpRequest(T body) throws JsonProcessingException {
        HttpRequest.Builder builder = HttpRequest.newBuilder(endpoint())
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)));
        Duration timeout = requestTimeout();
        if (timeout != null) {
            builder.timeout(timeout);
        }
        customizeRequest(builder);
        return builder.build();
    }

    /** Sends the request, checks the status and extracts the answer. */
    protected final String execute(HttpRequest request) {
        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() != 200) {
                throw new RuntimeException("API error: status=%d, body=%s".formatted(
                        response.statusCode(), response.body()));
            }
            return extractAnswer(response.body()).trim();
        }
        catch (IOException | InterruptedException e) {
            throw new RuntimeException(e);
        }
    }

    /** Maximum time to wait for the response, null = no limit. */
    protected Duration requestTimeout() {
        return null;
    }

    /** Hook for provider-specific headers (authentication etc.). */
    protected void customizeRequest(HttpRequest.Builder builder) {
    }

    /**
     * per-model key rotation
     */
    protected String getApiKey() {
        if (apiKey.length == 0) {
            throw new IllegalStateException("This client has no API key");
        }
        final String currentApiKey = apiKey[currentIndex];
        ++currentIndex;
        if (currentIndex > maxIndex) {
            currentIndex = 0;
        }
        return currentApiKey;
    }

    protected final String[] getApiKeys() {
        return apiKey;
    }

    /**
     * @return address of LLM API where can be HTTP request sent
     */
    protected abstract URI endpoint();

    protected abstract T buildBody(String prompt, int maxTokens);

    /**
     *
     * @param jsonResponse is raw JSON data from HTTP response
     * @return natural LLM's response
     * @throws JsonProcessingException if the response JSON structure
     * does not match structure expected for result type (or has other mismatch issues)
     * ({@link com.fasterxml.jackson.databind.ObjectMapper})
     */
    protected abstract String extractAnswer(String jsonResponse) throws JsonProcessingException;
}