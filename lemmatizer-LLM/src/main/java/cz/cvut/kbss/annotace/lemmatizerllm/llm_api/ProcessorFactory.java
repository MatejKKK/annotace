package cz.cvut.kbss.annotace.lemmatizerllm.llm_api;

import cz.cvut.kbss.annotace.lemmatizerllm.configuration.LLMLemmatizerConf;
import cz.cvut.kbss.annotace.lemmatizerllm.lemmatizer.factory.LemmaResultFactory;
import cz.cvut.kbss.annotace.lemmatizerllm.lemmatizer.promts.PromptGenerator;
import cz.cvut.kbss.annotace.lemmatizerllm.llm_api.claude.ClaudeLemmatizerProcessor;
import cz.cvut.kbss.annotace.lemmatizerllm.llm_api.einfra.EInfraLemmatizerProcessor;
import cz.cvut.kbss.annotace.lemmatizerllm.llm_api.groq.GroqLemmatizerProcessor;
import cz.cvut.kbss.annotace.lemmatizerllm.llm_api.ollama.OllamaLemmatizerProcessor;
import cz.cvut.kbss.annotace.lemmatizerllm.llm_api.slavlemma.SlavLemmaLemmatizerProcessor;

public class ProcessorFactory {
    private ProcessorFactory() {}

    public static BaseLemmatizerProcessor generate(LLMLemmatizerConf conf, LemmaResultFactory lemmaResultFactory, PromptGenerator promptGenerator, int index) {
        return switch (conf.api()) {
            case GROQ -> new GroqLemmatizerProcessor(conf, lemmaResultFactory, promptGenerator, index);
            case EINFRA_QWEN -> new EInfraLemmatizerProcessor(conf, lemmaResultFactory, promptGenerator, index);
            case CLAUDE_SONNET -> new ClaudeLemmatizerProcessor(conf, lemmaResultFactory, promptGenerator);
            case LOCAL_OLLAMA_QWEN_3_5_9B -> new OllamaLemmatizerProcessor(conf, lemmaResultFactory, promptGenerator, index);
            case LOCAL_SLAVLEMMA -> new SlavLemmaLemmatizerProcessor(conf, lemmaResultFactory, promptGenerator, index);
        };
    }

    public static BaseLemmatizerProcessor generate(LLMLemmatizerConf conf, LemmaResultFactory lemmaResultFactory, PromptGenerator promptGenerator) {
        return switch (conf.api()) {
            case GROQ -> new GroqLemmatizerProcessor(conf, lemmaResultFactory, promptGenerator);
            case EINFRA_QWEN -> new EInfraLemmatizerProcessor(conf, lemmaResultFactory, promptGenerator);
            case CLAUDE_SONNET -> new ClaudeLemmatizerProcessor(conf, lemmaResultFactory, promptGenerator);
            case LOCAL_OLLAMA_QWEN_3_5_9B -> new OllamaLemmatizerProcessor(conf, lemmaResultFactory, promptGenerator);
            case LOCAL_SLAVLEMMA -> new SlavLemmaLemmatizerProcessor(conf, lemmaResultFactory, promptGenerator);
        };
    }
}
