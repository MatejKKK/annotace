package cz.cvut.kbss.annotace.lemmatizerllm.llm_api.ollama;

import cz.cvut.kbss.annotace.lemmatizerllm.configuration.LLMLemmatizerConf;
import cz.cvut.kbss.annotace.lemmatizerllm.exception.TruncatedResponseException;
import cz.cvut.kbss.annotace.lemmatizerllm.lemmatizer.factory.LemmaResultFactory;
import cz.cvut.kbss.annotace.lemmatizerllm.lemmatizer.prompts.PromptTexts;
import cz.cvut.kbss.annotace.lemmatizerllm.lemmatizer.prompts.PromptService;
import cz.cvut.kbss.annotace.lemmatizerllm.llm_api.BaseLocalLemmatizerProcessor;
import cz.cvut.kbss.textanalysis.lemmatizer.model.SingleLemmaResult;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.ArrayList;
import java.util.List;

import static cz.cvut.kbss.annotace.lemmatizerllm.text_service.TextExtractor.*;
import static cz.cvut.kbss.annotace.lemmatizerllm.text_service.TextPreprocessor.removeBorderSpacesFromText;
import static java.util.Arrays.stream;

/**
 * Client for a local model served by Ollama (POST /api/chat). No API key needed.
 */
public class OllamaLemmatizerProcessor extends BaseLocalLemmatizerProcessor {
    private static final String OLLAMA_URL = "http://localhost:11434";
    private final String PASS_MODEL;
    /** Must hold both the prompt and up to MAX_TOKENS of the answer. */
    private static final int CONTEXT_SIZE = 16_384;
    private static final int PARALLEL_REQUESTS = 3;

    private final OllamaClient ollamaClient;

    public OllamaLemmatizerProcessor(LLMLemmatizerConf conf, LemmaResultFactory lemmaResultFactory, PromptService promptService) {
        super(conf, lemmaResultFactory, promptService);
        this.PASS_MODEL = switch (conf.api()) {
            case LOCAL_OLLAMA_QWEN_3_5_9B -> "qwen3.5:9b";
            default -> throw new IllegalArgumentException("Not supported yet");
        };
        this.ollamaClient = new OllamaClient(OLLAMA_URL, PASS_MODEL, CONTEXT_SIZE, false);
    }

    public OllamaLemmatizerProcessor(LLMLemmatizerConf conf, LemmaResultFactory lemmaResultFactory, PromptService promptService, int index) {
        super(conf, lemmaResultFactory, promptService, index);
        this.PASS_MODEL = switch (conf.api()) {
            case LOCAL_OLLAMA_QWEN_3_5_9B -> "qwen3.5:9b";
            default -> throw new IllegalArgumentException("Not supported yet");
        };
        this.ollamaClient = new OllamaClient(OLLAMA_URL, PASS_MODEL, CONTEXT_SIZE, false);
    }

    @Override
    protected void process() {
        System.out.println("Starting Ollama process on thread " + index);
        final String[] paragraphs = stream(mergeParagraphs(
                extractParagraphs(removeBorderSpacesFromText(text)),
                conf.maxParagraphLength()
        )).map(it -> it + PARAGRAPH_MERGE_MARK).toArray(String[]::new);

        for (final String paragraph : paragraphs) {
            promptService.setPromptTexts(new PromptTexts());
            ollamaClient.setModel(PASS_MODEL);
            lemmaResultFactory.setParagraph(paragraph);
            final List<String> paragraphResults = new ArrayList<>();

            try (final ExecutorService executor = Executors.newFixedThreadPool(PARALLEL_REQUESTS)) {
                final List<CompletableFuture<String>> responses = new ArrayList<>();
                for (final String sentence : mergeSentences(extractSentences(paragraph), conf.maxSentenceLength())) {
                    final String prompt = promptService.prompt(sentence);
                    final int maxTokens = getMaxTokens(sentence.length());
                    responses.add(CompletableFuture.supplyAsync(() -> send(prompt, maxTokens), executor));
                }
                for (final CompletableFuture<String> response : responses) {
                    paragraphResults.addAll(stringParser.responseWordParser(response.join()));
                }
            }
            results.addAll(processParagraph(paragraphResults, paragraph));
        }
    }

    private String send(String prompt, int maxTokens) {
        int currentMaxTokens = maxTokens;

        for (int attempt = 0; ; ++attempt) {
            try {
                return ollamaClient.send(prompt, currentMaxTokens);
            }
            catch (TruncatedResponseException e) {
                // with temperature 0 a retry helps only if the limit can still grow
                if (attempt >= MAX_RETRIES || currentMaxTokens >= MAX_TOKENS) {
                    throw new RuntimeException("Error sending request: " + e.getMessage()
                            + " (gave up after %d retries, last max_tokens=%d)"
                            .formatted(attempt, currentMaxTokens), e);
                }
                currentMaxTokens = Math.min(MAX_TOKENS,
                        (int) Math.ceil(currentMaxTokens * RETRY_TOKEN_MULTIPLIER));
                System.out.println("Truncated response, retrying with max_tokens=" + currentMaxTokens);
            }
            catch (RuntimeException e) {
                final String msg = String.valueOf(e.getMessage());
                // 400 = invalid request, 404 = model not pulled; retrying cannot help
                if (attempt >= MAX_RETRIES || msg.contains("status=400") || msg.contains("status=404")) {
                    throw new RuntimeException("Error sending request: " + msg
                            + " (gave up after %d retries)".formatted(attempt), e);
                }
                final long backoffMs = RETRY_BACKOFF_MS * (long) Math.log(attempt + 1);
                System.out.println("Request failed (" + msg + "), retrying in " + backoffMs + " ms.");
                try {
                    Thread.sleep(backoffMs);
                }
                catch (InterruptedException interruptedException) {
                    Thread.currentThread().interrupt();
                    throw new RuntimeException("Interrupted while waiting for retry", interruptedException);
                }
            }
        }
    }

    private List<List<SingleLemmaResult>> processParagraph(List<String> paragraphResults, String paragraph) {
        final String prompt = promptService.prompt(stringParser.wordResultObserver(paragraphResults), paragraph);
        final String response = send(prompt, getMaxTokens(paragraph.length()));
        return responseLemmaParser(response);
    }

    private int getMaxTokens(int textLength) {
        final double estimated = BASE_TOKENS + TOKENS_PER_WORD * Math.pow(textLength / 5., GROWTH_EXPONENT);
        return (int) Math.min(MAX_TOKENS, Math.max(MIN_TOKENS, Math.ceil(estimated)));
    }
}
