package cz.cvut.kbss.annotace.lemmatizerllm.llm_api;

import cz.cvut.kbss.annotace.lemmatizerllm.configuration.LLMLemmatizerConf;
import cz.cvut.kbss.annotace.lemmatizerllm.exception.LockedServiceException;
import cz.cvut.kbss.annotace.lemmatizerllm.lemmatizer.factory.LemmaResultFactory;
import cz.cvut.kbss.annotace.lemmatizerllm.lemmatizer.promts.PromptGenerator;

import java.util.stream.Stream;

abstract public class BaseLocalLemmatizerProcessor extends BaseLemmatizerProcessor {
    public static final int MAX_RETRIES = 3;
    protected static final int MAX_TOKENS = 16384;
    protected static final long RETRY_BACKOFF_MS = 1_000;

    protected BaseLocalLemmatizerProcessor(LLMLemmatizerConf conf, LemmaResultFactory lemmaResultFactory, PromptGenerator promptGenerator) {
        super(conf, lemmaResultFactory, promptGenerator);
    }

    protected BaseLocalLemmatizerProcessor(LLMLemmatizerConf conf, LemmaResultFactory lemmaResultFactory, PromptGenerator promptGenerator, int index) {
        super(conf, lemmaResultFactory, promptGenerator, index);
    }

    /** {@code keys} are ignored, the local model needs no API key. */
    @Override
    public BaseLemmatizerProcessor setTextAndGet(String text, Stream<String> keys) {
        synchronized (locked) {
            if (locked.get()) throw new LockedServiceException();
            locked.set(true);
        }
        this.text = text;
        return this;
    }

    @Override
    public void setKey(String key) {
        // no API key for a local model
    }
}