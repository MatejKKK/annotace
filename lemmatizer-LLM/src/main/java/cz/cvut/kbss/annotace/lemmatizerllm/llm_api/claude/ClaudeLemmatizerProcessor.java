package cz.cvut.kbss.annotace.lemmatizerllm.llm_api.claude;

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

public class ClaudeLemmatizerProcessor extends BaseRemoteLemmatizerProcessor {
    private static final long GENERIC_RETRY_BACKOFF_MS = 2000;
    private static final long RATE_LIMIT_RETRY_BACKOFF_MS = 5000;

    private static final String FIRST_PASS_MODEL = "claude-sonnet-5";

    private ClaudeClient claudeClient;

    public ClaudeLemmatizerProcessor(LLMLemmatizerConf conf, LemmaResultFactory lemmaResultFactory, PromptGenerator promptGenerator) {
        super(conf, lemmaResultFactory, promptGenerator);
        final String[] keys = stream(conf.apiKeys()).map(System::getenv).toArray(String[]::new);
        claudeClient = new ClaudeClient(keys, FIRST_PASS_MODEL);
    }

    @Override
    public BaseLemmatizerProcessor setTextAndGet(String text, Stream<String> keys) {
        synchronized (locked) {
            if (locked.get()) throw new LockedServiceException();
            locked.set(true);
        }
        this.text = text;
        claudeClient = new ClaudeClient(keys.map(System::getenv).toArray(String[]::new), FIRST_PASS_MODEL);
        return this;
    }

    @Override
    public void setKey(String key) {
        if (locked.get()) throw new LockedServiceException();
        claudeClient = new ClaudeClient(new String[]{System.getenv(key)}, FIRST_PASS_MODEL);
    }

    @Override
    protected void process() {
        System.out.println("Starting Claude process on thread " + index);
        final String[] paragraphs = stream(mergeParagraphs(
                extractParagraphs(removeBorderSpacesFromText(text)),
                conf.maxParagraphLength()
        )).map(it -> it.concat(PARAGRAPH_MERGE_MARK)).toArray(String[]::new);

        for (final String paragraph : paragraphs) {
            promptGenerator.setPromptTexts(new PromptTexts());
            claudeClient.setModel(FIRST_PASS_MODEL);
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
                final String response = send(prompt, getMaxTokens(sentences[i].length()), i);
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
        if (orderInTask % 3 == 0) claudeClient.resetMemory();

        for (int attempt = 0; attempt <= MAX_RETRIES; ++attempt) {
            try {
                return this.claudeClient.send(prompt, currentMaxTokens);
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

                System.out.println("Truncated response (stop_reason=max_tokens), retrying with max_tokens="
                        + currentMaxTokens);
            }
            catch (RuntimeException e) {
                if (attempt >= MAX_RETRIES) {
                    throw new RuntimeException("Error sending request: " + e.getMessage()
                            + " (gave up after %d retries, last max_tokens=%d)"
                            .formatted(attempt, currentMaxTokens), e);
                }

                final String msg = e.getMessage() == null ? "" : e.getMessage();

                if (msg.contains("status=429")) {
                    // Anthropic communicates the wait time via a `retry-after` HTTP
                    // header, which BaseLLMClient's error message doesn't carry (unlike
                    // Groq's message body, which embeds it as label) - so this can't
                    // parse an exact wait, just backs off longer than a generic failure.
                    final long backoffMs = RATE_LIMIT_RETRY_BACKOFF_MS * (attempt + 1);
                    System.out.println("Rate limited (429), retrying in " + backoffMs + " ms.");
                    try {
                        Thread.sleep(backoffMs);
                    }
                    catch (InterruptedException ignore) {}
                }
                else if (msg.contains("Empty content in response (stop_reason=")) {
                    // model stopped normally (or otherwise non-truncated) but produced
                    // no usable label - the Claude equivalent of Groq's
                    // "finish_reason=stop" edge case. Burn an extra attempt (same as
                    // the Groq proxy does here) rather than wait, since a plain retry
                    // is less likely to help for this failure mode.
                    ++attempt;
                }
                else if (msg.contains("Your credit balance is too low to access the Anthropic API") && msg.contains("status=400")) {
                    throw new RuntimeException(e);
                }
                else {
                    final long backoffMs = GENERIC_RETRY_BACKOFF_MS * (attempt + 1);
                    System.out.println("Request failed (" + msg + "), retrying in " + backoffMs + " ms.");
                    try {
                        Thread.sleep(backoffMs);
                    }
                    catch (InterruptedException ignored) {}
                }
            }
            catch (Exception e) {
                throw new RuntimeException("Error sending request: " + e.getMessage(), e);
            }
        }
        throw new RuntimeException("Error sending request after " + MAX_RETRIES + " retries.");
    }

    private List<List<SingleLemmaResult>> processParagraph(List<String> paragraphResults, String paragraph) {
        claudeClient.setModel(FIRST_PASS_MODEL);
        final String prompt = promptGenerator.prompt(stringParser.wordResultObserver(paragraphResults), paragraph);
        final String response = send(prompt, getMaxTokens(paragraph.length()), 0);
        return responseLemmaParser(response);
    }

    private int getMaxTokens(int paragraphLength) {
        final double estimated = BASE_TOKENS + TOKENS_PER_WORD * Math.pow(paragraphLength / 5., GROWTH_EXPONENT);
        return (int) Math.min(Math.min(MAX_TOKENS, Math.max(MIN_TOKENS, Math.ceil(estimated))), 8_000);
    }
}
