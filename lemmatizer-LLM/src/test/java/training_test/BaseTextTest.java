package training_test;

import cz.cvut.kbss.annotace.lemmatizerllm.configuration.LLMLemmatizerTextConf;
import cz.cvut.kbss.annotace.lemmatizerllm.lemmatizer.LLMLemmatizer;

abstract class BaseTextTest {

    protected BaseTextTest() {
        lemmatizer = new LLMLemmatizer(new LLMLemmatizerTextConf(
                "GROQ", "GROQ_API_KEY_2,GROQ_API_KEY", "^", "450", "true", "false"
                //"GROQ", "GROQ_API_KEY", "^", "500", "true", "false"

                //"EINFRA_QWEN", "INFRA_2", "^", "200", "true", "false"
                //"CLAUDE_SONNET", "CLAUDE_API_KEY", "^", "400", "true", "false"
        ));
    }

    protected final LLMLemmatizer lemmatizer;

    @SuppressWarnings("unused")
    protected abstract void testText(String input, String expected, String expectedParagraphsCountParam);
}
