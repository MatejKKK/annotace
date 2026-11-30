package cz.cvut.kbss.annotace.lemmatizerllm.llm_api.ollama;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * Body of POST /api/chat. Null fields are omitted.
 * @link <a href="https://docs.ollama.com/api/chat">documentation (Generate a chat message)</a>
 * @param think boolean for most models, "low"/"medium"/"high" for gpt-oss, null = model default
 * */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record OllamaRequest(
        String model,
        List<Message> messages,
        boolean stream,
        Object think,
        @JsonProperty("keep_alive") String keepAlive,
        Options options
) {
    public record Message(String role, String content) {}

    /**
     * @param numPredict Maximum number of tokens to generate
     * @param numCtx Context length size (number of tokens)
     */
    public record Options(
            @JsonProperty("num_predict") int numPredict,
            @JsonProperty("num_ctx") int numCtx,
            double temperature
    ) {}
}