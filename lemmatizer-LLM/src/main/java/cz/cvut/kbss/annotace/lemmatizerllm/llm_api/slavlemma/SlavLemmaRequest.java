package cz.cvut.kbss.annotace.lemmatizerllm.llm_api.slavlemma;

import com.fasterxml.jackson.annotation.JsonProperty;

public record SlavLemmaRequest(
        String lang,
        String phrase,
        @JsonProperty("max_new_tokens") int maxNewTokens
) {
}