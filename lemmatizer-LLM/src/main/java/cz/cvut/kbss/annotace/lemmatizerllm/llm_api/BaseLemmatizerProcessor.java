package cz.cvut.kbss.annotace.lemmatizerllm.llm_api;

import cz.cvut.kbss.annotace.lemmatizerllm.configuration.LLMLemmatizerConf;
import cz.cvut.kbss.annotace.lemmatizerllm.exception.LockedServiceException;
import cz.cvut.kbss.annotace.lemmatizerllm.lemmatizer.ResultsStore;
import cz.cvut.kbss.annotace.lemmatizerllm.lemmatizer.factory.LemmaResultFactory;
import cz.cvut.kbss.annotace.lemmatizerllm.lemmatizer.prompts.PromptService;
import cz.cvut.kbss.annotace.lemmatizerllm.text_service.StringParser;
import cz.cvut.kbss.textanalysis.lemmatizer.model.SingleLemmaResult;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;

import static cz.cvut.kbss.annotace.lemmatizerllm.text_service.TextExtractor.PARAGRAPH_MERGE_MARK;

/**
 * It is a LLM lemmatizer for part of text that hold its
 * @see ResultsStore
 * @see LemmaResultFactory
 */
public abstract class BaseLemmatizerProcessor implements Runnable {

    protected static final int BASE_TOKENS = 2048;
    protected static final double TOKENS_PER_WORD = 5.5;
    protected static final double GROWTH_EXPONENT = 1.12;
    protected static final int MIN_TOKENS = 2048;
    public static final double RETRY_TOKEN_MULTIPLIER = 1.75;

    protected final LLMLemmatizerConf conf;
    protected final StringParser stringParser;
    protected PromptService promptService;
    protected LemmaResultFactory lemmaResultFactory;
    @Setter
    protected int index;
    /** partial label to be lemmatized for {@code this} */
    protected String text;
    protected final AtomicBoolean locked = new AtomicBoolean(false);
    protected List<List<SingleLemmaResult>> results = new ArrayList<>();

    protected BaseLemmatizerProcessor(LLMLemmatizerConf conf, LemmaResultFactory lemmaResultFactory, PromptService promptService) {
        this.conf = conf;
        this.stringParser = new StringParser(conf.delimiter());
        this.lemmaResultFactory = lemmaResultFactory;
        this.promptService = promptService;
    }

    protected BaseLemmatizerProcessor(LLMLemmatizerConf conf, LemmaResultFactory lemmaResultFactory, PromptService promptService, int index) {
        this.conf = conf;
        this.stringParser = new StringParser(conf.delimiter());
        this.lemmaResultFactory = lemmaResultFactory;
        this.promptService = promptService;
        this.index = index;
    }

    @Override
    final public void run() {
        System.out.println("Starting process on thread " + index);
        try {
            process();
        }
        finally {
            int diff = 0;
            do {
                try {
                    Thread.sleep(Math.min(diff == 1 ? 50L : diff * 250L, 5_000L));
                }
                catch (InterruptedException ignore) {}
                diff = ResultsStore.addResults(results, index);
            } while (diff != 0);
            results = new  ArrayList<>();
            locked.set(false);
        }
    }

    /**
     * @throws cz.cvut.kbss.annotace.lemmatizerllm.exception.LockedServiceException if {@code this} is still lemmatizing previous task
     * @param text label to be lemmatized
     * @return lemmatized text by tokens grouped into paragraphs
     */
    final public List<List<SingleLemmaResult>> process(String text) {
        synchronized (locked) {
            if (locked.get()) throw new LockedServiceException();
            locked.set(true);
        }
        this.text = text;
        try {
            process();
            List<List<SingleLemmaResult>> results = this.results;
            this.results = new ArrayList<>();
            return results;
        }
        finally {
            locked.set(false);
        }
    }

    public void setLanguage(LemmaResultFactory lemmaResultFactory, PromptService promptService) {
        if (this.locked.get()) throw new LockedServiceException();
        this.lemmaResultFactory = lemmaResultFactory;
        this.promptService = promptService;
    }

    protected List<List<SingleLemmaResult>> responseLemmaParser(String response) {
        if (response.isBlank()) return List.of();

        List<List<SingleLemmaResult>> results = new ArrayList<>();
        List<SingleLemmaResult> result = new ArrayList<>();
        final String[] lines = response.split("\n");

        for (final String line : lines) {
            if (line.contains(PARAGRAPH_MERGE_MARK)) {
                if (!result.isEmpty()) {
                    results.add(lemmaResultFactory.addSpacesToLemmas(result));
                    result = new ArrayList<>();
                }
                continue;
            }
            if (line.isBlank() || line.length() < 3 || !line.contains(conf.delimiter())) {
                continue;
            }
            result.addAll(lemmaResultFactory.createSingleLemmaResult(line));
        }
        if (!result.isEmpty()) {
            if (result.stream().map(it -> it.getLemma().length()).reduce(0, Integer::sum) > 2) {
                results.add(lemmaResultFactory.addSpacesToLemmas(result));
            }
            else if (results.isEmpty()) {
                results.add(lemmaResultFactory.addSpacesToLemmas(result));
            }
            else {
                result = lemmaResultFactory.addSpacesToLemmas(result);
                result.addAll(0, results.removeLast());
                results.add(result);
            }
        }

        return results;
    }

    /**
     * self builder
     *
     * @throws cz.cvut.kbss.annotace.lemmatizerllm.exception.LockedServiceException if {@code this} is still lemmatizing previous task
     * @param text sets label to be lemmatized
     * @param keys sets access keys for remote LLM agent (for local agent it is ignored)
     * @return {@code this}
     */
    public abstract BaseLemmatizerProcessor setTextAndGet(String text, Stream<String> keys);

    /**
     * @throws cz.cvut.kbss.annotace.lemmatizerllm.exception.LockedServiceException if {@code this} is still lemmatizing previous task
     * @param key sets access keys for remote LLM agent (for local agent it is ignored)
     */
    public abstract void setKey(String key);

    /**
     * lemmatize its part of text and store it into {@code this.results}
     */
    protected abstract void process();
}
