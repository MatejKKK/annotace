package cz.cvut.kbss.annotace.lemmatizerllm.llm_api.ollama;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/** Body of POST /api/chat. Null fields are omitted. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record OllamaRequest(
        String model,
        List<Message> messages,
        boolean stream,
        /* Boolean for most models, "low"/"medium"/"high" for gpt-oss, null = model default. */
        Object think,
        @JsonProperty("keep_alive") String keepAlive,
        Options options
) {
    public record Message(String role, String content) {
    }

    public record Options(
            @JsonProperty("num_predict") int numPredict,
            @JsonProperty("num_ctx") int numCtx,
            double temperature
    ) {
    }
}