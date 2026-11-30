package cz.cvut.kbss.annotace.lemmatizerllm.llm_api.slavlemma;


import com.fasterxml.jackson.core.JsonProcessingException;
import cz.cvut.kbss.annotace.lemmatizerllm.exception.TruncatedResponseException;
import cz.cvut.kbss.annotace.lemmatizerllm.llm_api.BaseLLMClient;

import java.net.URI;
import java.time.Duration;

/**
 * Client for amu-cai/slavlemma-large served locally by slavlemma server.py.
 * The model takes no instructions: the prompt must be ONLY the phrase to lemmatize.
 */
public final class SlavLemmaClient extends BaseLLMClient<SlavLemmaRequest> {
    private static final String ENDPOINT_URL = "http://127.0.0.1:8000/lemmatize";

    private final String lang;

    /** @param lang only "cs" is supported */
    public SlavLemmaClient(String lang) {
        this.lang = lang;
    }

    @Override
    protected URI endpoint() {
        return URI.create(ENDPOINT_URL);
    }

    @Override
    protected SlavLemmaRequest buildBody(String prompt, int maxTokens) {
        return new SlavLemmaRequest(lang, prompt, maxTokens);
    }

    @Override
    protected Duration requestTimeout() {
        return Duration.ofMinutes(5);
    }

    @Override
    protected String extractAnswer(String jsonResponse) throws JsonProcessingException {
        final SlavLemmaResponse response = objectMapper.readValue(jsonResponse, SlavLemmaResponse.class);

        if (response.truncated()) {
            throw new TruncatedResponseException("Lemma cut off, raise maxTokens.");
        }
        if (response.lemma() == null || response.lemma().isBlank()) {
            throw new IllegalStateException("Empty lemma in response");
        }
        return response.lemma();
    }
}