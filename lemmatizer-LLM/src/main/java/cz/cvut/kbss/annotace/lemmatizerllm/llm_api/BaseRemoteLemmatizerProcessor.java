package cz.cvut.kbss.annotace.lemmatizerllm.llm_api;

import cz.cvut.kbss.annotace.lemmatizerllm.configuration.LLMLemmatizerConf;
import cz.cvut.kbss.annotace.lemmatizerllm.lemmatizer.factory.LemmaResultFactory;
import cz.cvut.kbss.annotace.lemmatizerllm.lemmatizer.prompts.PromptService;

abstract public class BaseRemoteLemmatizerProcessor extends BaseLemmatizerProcessor {
    public static final int MAX_RETRIES = 6;
    protected static final int MAX_TOKENS = 8_192;

    protected BaseRemoteLemmatizerProcessor(LLMLemmatizerConf conf, LemmaResultFactory lemmaResultFactory, PromptService promptService) {
        super(conf, lemmaResultFactory, promptService);
    }

    protected BaseRemoteLemmatizerProcessor(LLMLemmatizerConf conf, LemmaResultFactory lemmaResultFactory, PromptService promptService, int index) {
        super(conf, lemmaResultFactory, promptService, index);
    }
}
