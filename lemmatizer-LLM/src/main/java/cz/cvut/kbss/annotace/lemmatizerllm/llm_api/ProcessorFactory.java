package cz.cvut.kbss.annotace.lemmatizerllm.llm_api;

import cz.cvut.kbss.annotace.lemmatizerllm.configuration.LLMLemmatizerConf;
import cz.cvut.kbss.annotace.lemmatizerllm.lemmatizer.factory.LemmaResultFactory;
import cz.cvut.kbss.annotace.lemmatizerllm.lemmatizer.prompts.PromptService;
import cz.cvut.kbss.annotace.lemmatizerllm.llm_api.claude.ClaudeLemmatizerProcessor;
import cz.cvut.kbss.annotace.lemmatizerllm.llm_api.einfra.EInfraLemmatizerProcessor;
import cz.cvut.kbss.annotace.lemmatizerllm.llm_api.groq.GroqLemmatizerProcessor;
import cz.cvut.kbss.annotace.lemmatizerllm.llm_api.ollama.OllamaLemmatizerProcessor;
import cz.cvut.kbss.annotace.lemmatizerllm.llm_api.slavlemma.SlavLemmaLemmatizerProcessor;

public class ProcessorFactory {
    private ProcessorFactory() {}

    public static BaseLemmatizerProcessor generate(LLMLemmatizerConf conf, LemmaResultFactory lemmaResultFactory, PromptService promptService, int index) {
        return switch (conf.api()) {
            case GROQ -> new GroqLemmatizerProcessor(conf, lemmaResultFactory, promptService, index);
            case EINFRA_QWEN -> new EInfraLemmatizerProcessor(conf, lemmaResultFactory, promptService, index);
            case CLAUDE_SONNET -> new ClaudeLemmatizerProcessor(conf, lemmaResultFactory, promptService);
            case LOCAL_OLLAMA_QWEN_3_5_9B -> new OllamaLemmatizerProcessor(conf, lemmaResultFactory, promptService, index);
            case LOCAL_SLAVLEMMA -> new SlavLemmaLemmatizerProcessor(conf, lemmaResultFactory, promptService, index);
        };
    }

    public static BaseLemmatizerProcessor generate(LLMLemmatizerConf conf, LemmaResultFactory lemmaResultFactory, PromptService promptService) {
        return switch (conf.api()) {
            case GROQ -> new GroqLemmatizerProcessor(conf, lemmaResultFactory, promptService);
            case EINFRA_QWEN -> new EInfraLemmatizerProcessor(conf, lemmaResultFactory, promptService);
            case CLAUDE_SONNET -> new ClaudeLemmatizerProcessor(conf, lemmaResultFactory, promptService);
            case LOCAL_OLLAMA_QWEN_3_5_9B -> new OllamaLemmatizerProcessor(conf, lemmaResultFactory, promptService);
            case LOCAL_SLAVLEMMA -> new SlavLemmaLemmatizerProcessor(conf, lemmaResultFactory, promptService);
        };
    }
}
