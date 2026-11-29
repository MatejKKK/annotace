package cz.cvut.kbss.annotace.lemmatizerllm.configuration;

import lombok.AllArgsConstructor;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties
@ConfigurationProperties("annotace.llm-lem")
@NoArgsConstructor
@AllArgsConstructor
@Setter
public class LLMLemmatizerTextConf {
    private String api;
    private String apiKeys;
    private String delimiter;
    private String maxSentenceLength;
    private String usePostProcessing;
    private String selectOneCharWords;

    public LLMLemmatizerConf toLLMConf() {
        return new LLMLemmatizerConf(
                Api.valueOf(api),
                isRemote(Api.valueOf(api)) ? apiKeys.split(",") : new String[]{"1", "2", "3"},
                delimiter,
                Integer.parseInt(maxSentenceLength),
                (int) Math.floor(Double.parseDouble(maxSentenceLength) * Math.pow(1.1, Double.parseDouble(maxSentenceLength))),
                usePostProcessing.equals("true"),
                selectOneCharWords.equals("true")
        );
    }

    private static boolean isRemote(Api api) {
        return api.equals(Api.GROQ) || api.equals(Api.CLAUDE_SONNET);
    }
}
