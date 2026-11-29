package cz.cvut.kbss.annotace.lemmatizerllm.llm_api.einfra;

import cz.cvut.kbss.annotace.lemmatizerllm.configuration.LLMLemmatizerConf;
import cz.cvut.kbss.annotace.lemmatizerllm.exception.LockedServiceException;
import cz.cvut.kbss.annotace.lemmatizerllm.exception.TruncatedResponseException;
import cz.cvut.kbss.annotace.lemmatizerllm.lemmatizer.factory.LemmaResultFactory;
import cz.cvut.kbss.annotace.lemmatizerllm.lemmatizer.promts.PromptGenerator;
import cz.cvut.kbss.annotace.lemmatizerllm.llm_api.BaseLemmatizerProcessor;
import cz.cvut.kbss.annotace.lemmatizerllm.lemmatizer.promts.PromptTexts;
import cz.cvut.kbss.annotace.lemmatizerllm.llm_api.BaseRemoteLemmatizerProcessor;
import cz.cvut.kbss.textanalysis.lemmatizer.model.SingleLemmaResult;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static cz.cvut.kbss.annotace.lemmatizerllm.text_service.TextExtractor.*;
import static cz.cvut.kbss.annotace.lemmatizerllm.text_service.TextPreprocessor.removeBorderSpacesFromText;
import static java.util.Arrays.stream;

public class EInfraLemmatizerProcessor extends BaseRemoteLemmatizerProcessor {
    private static final long GENERIC_RETRY_BACKOFF_MS = 2000;
    private final String FIRST_PASS_MODEL;

    private EInfraClient eInfraClient;

    public EInfraLemmatizerProcessor(LLMLemmatizerConf conf, LemmaResultFactory lemmaResultFactory, PromptGenerator promptGenerator) {
        super(conf, lemmaResultFactory, promptGenerator);
        this.FIRST_PASS_MODEL = switch (conf.api()) {
            case EINFRA_QWEN -> "qwen3.8-27b";
            default -> throw new IllegalArgumentException("Invalid combination.");
        };
        final String[] keys = stream(conf.apiKeys()).map(System::getenv).toArray(String[]::new);
        eInfraClient = new EInfraClient(keys, FIRST_PASS_MODEL);
    }

    public EInfraLemmatizerProcessor(LLMLemmatizerConf conf, LemmaResultFactory lemmaResultFactory, PromptGenerator promptGenerator, int index) {
        super(conf, lemmaResultFactory, promptGenerator, index);
        this.FIRST_PASS_MODEL = switch (conf.api()) {
            case EINFRA_QWEN -> "qwen3.8-27b";
            default -> throw new IllegalArgumentException("Invalid combination.");
        };
        final String[] keys = stream(conf.apiKeys()).map(System::getenv).toArray(String[]::new);
        eInfraClient = new EInfraClient(keys, FIRST_PASS_MODEL);
    }

    @Override
    public BaseLemmatizerProcessor setTextAndGet(String text, Stream<String> keys) {
        synchronized (locked) {
            if (locked.get()) throw new LockedServiceException();
            locked.set(true);
        }
        this.text = text;
        eInfraClient = new EInfraClient(keys.map(System::getenv).toArray(String[]::new), FIRST_PASS_MODEL);
        return this;
    }

    @Override
    public void setKey(String key) {
        if (locked.get()) throw new LockedServiceException();
        eInfraClient = new EInfraClient(new String[]{System.getenv(key)}, FIRST_PASS_MODEL);
    }

    @Override
    protected void process() {
        System.out.println("Starting Groq process on thread " + index);
        final String[] paragraphs = stream(mergeParagraphs(
                extractParagraphs(removeBorderSpacesFromText(text)),
                conf.maxParagraphLength()
        )).map(it -> it + PARAGRAPH_MERGE_MARK).toArray(String[]::new);

        for (final String paragraph : paragraphs) {
            promptGenerator.setPromptTexts(new PromptTexts());
            eInfraClient.setModel(FIRST_PASS_MODEL);
            lemmaResultFactory.setParagraph(paragraph);
            final List<String> paragraphResults = new ArrayList<>();

            final String[] sentences = mergeSentences(extractSentences(paragraph), conf.maxSentenceLength());

            for (int i = 0; i < sentences.length; ++i) {
                if (i > 0) {
                    try {
                        Thread.sleep(500);
                    }
                    catch (InterruptedException ignored) {}
                }
                final String prompt = promptGenerator.prompt(sentences[i]);
                String response = "";
                try {
                    response = send(prompt, getMaxTokens(sentences[i].length()), i);
                }
                catch (RuntimeException e) {
                    // Previously silently ignored, which turned every failure into a
                    // quiet gap in the output (missing lemmas for this sentence) with
                    // no trace. At minimum log it so a real failure is visible instead
                    // of looking like a correctly-processed, lemma-less sentence.
                    System.out.printf("Sentence %d in paragraph failed after retries, skipping it: %s%n", i, e.getMessage());
                }
                paragraphResults.addAll(stringParser.responseWordParser(response));
            }
            results.addAll(processParagraph(paragraphResults, paragraph));
        }

        locked.set(false);
    }

    private String send(String prompt, int maxTokens, int orderInTask) {
        if (prompt == null || prompt.isBlank()) {
            throw new IllegalArgumentException("Prompt cannot be null or empty");
        }

        int currentMaxTokens = maxTokens;
        if (orderInTask % 3 == 0) eInfraClient.resetMemory();

        for (int attempt = 0; attempt <= MAX_RETRIES; ++attempt) {
            try {
                return this.eInfraClient.send(prompt, currentMaxTokens);
            }
            catch (TruncatedResponseException e) {
                if (attempt >= MAX_RETRIES) {
                    throw new RuntimeException("Error sending request: " + e.getMessage()
                            + " (gave up after %d retries, last max_tokens=%d)"
                            .formatted(attempt, currentMaxTokens), e);
                }
                currentMaxTokens = Math.min(4096,
                        (int) Math.ceil(currentMaxTokens * RETRY_TOKEN_MULTIPLIER));
                if (attempt > MAX_RETRIES - 2) {
                    currentMaxTokens = 4096;
                }

                System.out.println("Truncated response (finish_reason=length), retrying with max_tokens="
                        + currentMaxTokens);
            }
            catch (RuntimeException e) {
                if (attempt >= MAX_RETRIES) {
                    throw new RuntimeException("Error sending request: " + e.getMessage()
                            + " (gave up after %d retries, last max_tokens=%d)"
                            .formatted(attempt, currentMaxTokens), e);
                }

                // e-infra documents no specific rate-limit error format to parse a
                // retry-after value out of (unlike Groq's "...tokens per minute..."
                // message handled in ProccesorProxyCroq), so just back off generically.
                final long backoffMs = GENERIC_RETRY_BACKOFF_MS * (attempt + 1);
                System.out.println("Request failed (" + e.getMessage() + "), retrying in "
                        + backoffMs + " ms.");
                try {
                    Thread.sleep(backoffMs);
                }
                catch (InterruptedException ignored) {}
            }
            catch (Exception e) {
                throw new RuntimeException("Error sending request: " + e.getMessage(), e);
            }
        }
        throw new RuntimeException("Error sending request after " + MAX_RETRIES + " retries.");
    }

    private List<List<SingleLemmaResult>> processParagraph(List<String> paragraphResults, String paragraph) {
        eInfraClient.setModel(FIRST_PASS_MODEL);
        final String prompt = promptGenerator.prompt(stringParser.wordResultObserver(paragraphResults), paragraph);
        final String response = eInfraClient.send(prompt, getMaxTokens(paragraph.length()));
        return responseLemmaParser(response);
    }

    private int getMaxTokens(int paragraphLength) {
        final double estimated = BASE_TOKENS + TOKENS_PER_WORD * Math.pow(paragraphLength / 5., GROWTH_EXPONENT);
        return (int) Math.min(Math.min(MAX_TOKENS, Math.max(MIN_TOKENS, Math.ceil(estimated))), 8_000);
    }
}