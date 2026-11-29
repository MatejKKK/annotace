package cz.cvut.kbss.annotace.lemmatizerllm.lemmatizer;

import cz.cvut.kbss.annotace.lemmatizerllm.configuration.LLMLemmatizerConf;
import cz.cvut.kbss.annotace.lemmatizerllm.configuration.LLMLemmatizerTextConf;
import cz.cvut.kbss.annotace.lemmatizerllm.lemmatizer.factory.PostprocessedLemmaResultFactory;
import cz.cvut.kbss.annotace.lemmatizerllm.lemmatizer.factory.SimpleLemmaResultFactory;
import cz.cvut.kbss.annotace.lemmatizerllm.lemmatizer.factory.LemmaResultFactory;
import cz.cvut.kbss.annotace.lemmatizerllm.lemmatizer.promts.PromptTexts;
import cz.cvut.kbss.annotace.lemmatizerllm.lemmatizer.promts.PromptTextsWithSummary;
import cz.cvut.kbss.annotace.lemmatizerllm.lemmatizer.promts.PromptGenerator;
import cz.cvut.kbss.annotace.lemmatizerllm.llm_api.BaseLemmatizerProcessor;
import cz.cvut.kbss.annotace.lemmatizerllm.llm_api.ProcessorFactory;
import cz.cvut.kbss.annotace.lemmatizerllm.lemmatizer.promts.BasePromptTexts;
import cz.cvut.kbss.annotace.lemmatizerllm.model.Language;
import cz.cvut.kbss.annotace.lemmatizerllm.text_service.StringParser;
import cz.cvut.kbss.annotace.lemmatizerllm.text_service.TextDivider;
import cz.cvut.kbss.textanalysis.lemmatizer.LemmatizerApi;
import cz.cvut.kbss.textanalysis.lemmatizer.model.LemmatizerResult;
import cz.cvut.kbss.textanalysis.lemmatizer.model.SingleLemmaResult;
import lombok.extern.slf4j.Slf4j;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static cz.cvut.kbss.annotace.lemmatizerllm.text_service.TextExtractor.*;

/**
 *
 * @author Matěj Kovařík
 */
@Slf4j
public final class LLMLemmatizer implements LemmatizerApi {

    private LLMLemmatizerConf conf;
    private final StringParser stringParser;
    private LemmaResultFactory lemmaResultFactory;
    private PromptGenerator promptGenerator;
    private BaseLemmatizerProcessor processor;

    public LLMLemmatizer(LLMLemmatizerTextConf conf) {
        this.conf = conf.toLLMConf();
        this.stringParser = new StringParser(this.conf.delimiter());

        this.lemmaResultFactory = this.conf.usePostProcessing() ?
                new PostprocessedLemmaResultFactory(this.conf.delimiter(), this.conf.selectOneCharWords(), Language.EN) :
                new SimpleLemmaResultFactory(this.conf.delimiter());

        this.processor = ProcessorFactory.generate(this.conf, this.lemmaResultFactory, this.promptGenerator);
    }

    @Override
    public LemmatizerResult process(String text, String lang) {
        final Language language = Language.valueOf(lang.toUpperCase());
        this.promptGenerator = new PromptGenerator(new PromptTexts(), language);
        this.lemmaResultFactory.setLanguage(language);

        final List<List<SingleLemmaResult>> results;

        switch (determineThreadMode(text)) {
            case SINGLE_THREAD -> {
                final Random random = new SecureRandom();
                processor.setKey(conf.apiKeys()[random.nextInt(0, conf.apiKeys().length)]);
                results = processor.process(text);
            }
            case MANY_THREADS -> {
                try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
                    launchProcessorProxiesSingleKeyPerProcessor(text)
                            .forEach(executor::submit);
                }
                results = ResultsStore.getStore();
            }
            default -> throw new RuntimeException("Unknown api type");
        }

        final LemmatizerResult result = new LemmatizerResult();
        result.setResult(results);
        result.setLemmatizer(this.getClass().getName());
        return result;
    }

    @Override
    public LemmatizerResult process(String text, String lang, List<String> vocabulary, String contentSummary) {
        final Language language = Language.valueOf(lang.toUpperCase());
        this.promptGenerator = new PromptGenerator(contentSummary.isBlank() ? new PromptTexts() : new PromptTextsWithSummary(contentSummary), language);
        this.lemmaResultFactory.setLanguage(language);

        final List<List<SingleLemmaResult>> results = switch (determineThreadMode(text)) {
            case SINGLE_THREAD -> {
                final Random random = new SecureRandom();
                processor.setKey(conf.apiKeys()[random.nextInt(0, conf.apiKeys().length)]);
                yield processor.process(text);
            }
            case MANY_THREADS -> {
                try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
                    launchProcessorProxiesSingleKeyPerProcessor(text)
                            .forEach(executor::submit);
                }
                yield ResultsStore.getStore();
            }
        };

        final LemmatizerResult result = new LemmatizerResult();
        result.setResult(results);
        result.setLemmatizer(this.getClass().getName());
        return result;
    }

    @Override
    public List<String> getSupportedLanguages() {
        return BasePromptTexts.SUPPORTED_LANGUAGES;
    }

    @Override
    public boolean processAllTogether(String text) {
        return determineThreadMode(text).equals(ThreadMode.MANY_THREADS);
    }

    public void setConf(LLMLemmatizerConf conf) {
        this.conf = conf;
        this.stringParser.setDelimiter(conf.delimiter());

        this.lemmaResultFactory = conf.usePostProcessing() ?
                new PostprocessedLemmaResultFactory(conf.delimiter(), conf.selectOneCharWords(), this.promptGenerator.getLanguage()) :
                new SimpleLemmaResultFactory(conf.delimiter());

        this.processor = ProcessorFactory.generate(conf, this.lemmaResultFactory, this.promptGenerator);
    }

    private enum ThreadMode {
        SINGLE_THREAD, MANY_THREADS
    }

    private ThreadMode determineThreadMode(String text) {
        int countOfPar = text.split(PARAGRAPH_BREAK).length;
        return switch (conf.api()) {
            case GROQ, EINFRA_QWEN, CLAUDE_SONNET -> {
                boolean longText = countOfPar > 1 && text.length() > 1_000;
                yield conf.apiKeys().length >= 2 && longText ? ThreadMode.MANY_THREADS : ThreadMode.SINGLE_THREAD;
            }
            case LOCAL_OLLAMA_QWEN_3_5_9B, LOCAL_SLAVLEMMA -> {
                boolean longText = countOfPar > 1 && text.length() > 700;
                yield conf.apiKeys().length >= 2 && longText ? ThreadMode.MANY_THREADS : ThreadMode.SINGLE_THREAD;
            }
            default -> throw new RuntimeException("Unsupported api type yet");
        };
    }

    private List<BaseLemmatizerProcessor> launchProcessorProxiesSingleKeyPerProcessor(String text) {
        final String[] paragraphs = text.split(PARAGRAPH_BREAK);
        final String[] keys = conf.apiKeys();
        final int threadsCount = Math.min(Math.min(paragraphs.length, keys.length), 10);

        final int keysPerThread = 1;
        int keyRemainder = 0;
        int keyCurrIndex = keysPerThread;

        final Iterator<String> dividedTexts = TextDivider.merge(paragraphs, threadsCount);
        this.processor.setIndex(0);
        this.processor.setLanguage(this.lemmaResultFactory, this.promptGenerator);

        List<BaseLemmatizerProcessor> proxies = new ArrayList<>(List.of(
                this.processor.setTextAndGet(
                        dividedTexts.next(),
                        Arrays.stream(keys).limit(keyCurrIndex)
                )
        ));

        for (int i = 1; i < threadsCount; ++i) {
            final boolean keyRemainded = keyRemainder-- > 0;
            final int keyDiff = keysPerThread + (keyRemainded ? 1 : 0);

            proxies.add(ProcessorFactory.generate(this.conf, this.lemmaResultFactory, this.promptGenerator, i)
                    .setTextAndGet(
                            dividedTexts.next(),
                            Arrays.stream(keys)
                                    .skip(keyCurrIndex)
                                    .limit(keyDiff)
                    )
            );

            keyCurrIndex += keyDiff;
        }
        return proxies;
    }
}