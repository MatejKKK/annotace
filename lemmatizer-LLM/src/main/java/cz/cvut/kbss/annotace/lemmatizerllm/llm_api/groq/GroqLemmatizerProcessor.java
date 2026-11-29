package cz.cvut.kbss.annotace.lemmatizerllm.llm_api.groq;

import cz.cvut.kbss.annotace.lemmatizerllm.configuration.LLMLemmatizerConf;
import cz.cvut.kbss.annotace.lemmatizerllm.exception.LockedServiceException;
import cz.cvut.kbss.annotace.lemmatizerllm.exception.TruncatedResponseException;
import cz.cvut.kbss.annotace.lemmatizerllm.lemmatizer.factory.LemmaResultFactory;
import cz.cvut.kbss.annotace.lemmatizerllm.lemmatizer.promts.PromptGenerator;
import cz.cvut.kbss.annotace.lemmatizerllm.llm_api.BaseLemmatizerProcessor;
import cz.cvut.kbss.annotace.lemmatizerllm.lemmatizer.promts.PromptTexts;
import cz.cvut.kbss.annotace.lemmatizerllm.llm_api.BaseRemoteLemmatizerProcessor;
import cz.cvut.kbss.textanalysis.lemmatizer.model.SingleLemmaResult;
import lombok.NonNull;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static cz.cvut.kbss.annotace.lemmatizerllm.text_service.TextExtractor.*;
import static cz.cvut.kbss.annotace.lemmatizerllm.text_service.TextPreprocessor.removeBorderSpacesFromText;
import static java.util.Arrays.stream;

public class GroqLemmatizerProcessor extends BaseRemoteLemmatizerProcessor {
    private static final String FIRST_PASS_MODEL = "openai/gpt-oss-20b";
    private static final String SECOND_PASS_MODEL = "openai/gpt-oss-120b";

    private GroqClient groqClient;

    public GroqLemmatizerProcessor(LLMLemmatizerConf conf, LemmaResultFactory lemmaResultFactory, PromptGenerator promptGenerator) {
        super(conf, lemmaResultFactory, promptGenerator);
        final String[] keys = stream(conf.apiKeys()).map(System::getenv).toArray(String[]::new);
        this.groqClient = new GroqClient(keys, FIRST_PASS_MODEL);
    }

    public GroqLemmatizerProcessor(LLMLemmatizerConf conf, LemmaResultFactory lemmaResultFactory, PromptGenerator promptGenerator, int index) {
        super(conf, lemmaResultFactory, promptGenerator, index);
        final String[] keys = stream(conf.apiKeys()).map(System::getenv).toArray(String[]::new);
        this.groqClient = new GroqClient(keys, FIRST_PASS_MODEL);
    }

    @Override
    public BaseLemmatizerProcessor setTextAndGet(String text, Stream<String> keys) {
        synchronized (locked) {
            if (locked.get()) throw new LockedServiceException();
            locked.set(true);
        }
        this.text = text;
        groqClient = new GroqClient(keys.map(System::getenv).toArray(String[]::new), FIRST_PASS_MODEL);
        return this;
    }

    @Override
    public void setKey(String key) {
        if (locked.get()) throw new LockedServiceException();
        groqClient = new GroqClient(new String[]{key}, FIRST_PASS_MODEL);
    }

    @Override
    protected void process() {
        final String[] paragraphs = stream(mergeParagraphs(
                extractParagraphs(removeBorderSpacesFromText(text)),
                conf.maxParagraphLength()
        )).map(it -> it + PARAGRAPH_MERGE_MARK).toArray(String[]::new);

        for (final String paragraph : paragraphs) {
            promptGenerator.setPromptTexts(new PromptTexts());
            groqClient.setModel(FIRST_PASS_MODEL);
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
                String response = send(prompt, getMaxTokens(sentences[i].length()));
                System.out.println("Thread and response: " + index + " :: " + response);
                paragraphResults.addAll(stringParser.responseWordParser(response));
            }
            results.addAll(processParagraph(paragraphResults, paragraph));
        }

        locked.set(false);
    }

    @NonNull
    public String send(String prompt, int maxTokens) {
        if (prompt == null || prompt.isBlank()) {
            throw new IllegalArgumentException("Prompt cannot be null or empty");
        }

        int currentMaxTokens = maxTokens;

        for (int attempt = 0; attempt <= MAX_RETRIES; ++attempt) {
            try {
                return this.groqClient.send(prompt, currentMaxTokens);
            }
            catch (TruncatedResponseException e) {
                if (attempt >= MAX_RETRIES) {
                    throw new RuntimeException("Error sending request: " + e.getMessage()
                            + " (gave up after %d retries, last max_tokens=%d)"
                            .formatted(attempt, currentMaxTokens), e);
                }
                currentMaxTokens = Math.min(4096,
                        (int) Math.ceil(currentMaxTokens * RETRY_TOKEN_MULTIPLIER));
                if (attempt > MAX_RETRIES - 3) {
                    currentMaxTokens = 4096;
                }

                System.out.println("Truncated response (finish_reason=length), retrying with max_tokens="
                        + currentMaxTokens);
            }
            catch (IllegalStateException e) {
                e.printStackTrace();
                System.out.println("prompt IllegalStateException: " + prompt);
                if (attempt >= MAX_RETRIES) {
                    throw new RuntimeException("Error sending request: " + e.getMessage()
                            + " (gave up after %d retries, last max_tokens=%d)"
                            .formatted(attempt, currentMaxTokens), e);
                }
                if (e.getMessage().contains("Empty content in response")) {
                    currentMaxTokens = Math.min(4096,
                            (int) Math.ceil(currentMaxTokens * RETRY_TOKEN_MULTIPLIER));
                    if (attempt > MAX_RETRIES - 3) {
                        currentMaxTokens = 8000;
                    }
                }
                else  {
                    ++attempt;
                }
            }
            catch (RuntimeException e) {
                e.printStackTrace();
                System.out.println(prompt);
                if (attempt >= MAX_RETRIES) {
                    throw new RuntimeException("Error sending request: " + e.getMessage()
                            + " (gave up after %d retries, last max_tokens=%d)"
                            .formatted(attempt, currentMaxTokens), e);
                }
                if (!(e.getMessage() == null || e.getMessage().isEmpty())) {
                    if (e.getMessage().contains("Error sending request: Empty content in response")) {
                        return "";
                    }
                    if (e.getMessage().contains("Rate limit reached for model") && e.getMessage().contains("tokens per minute")) {
                        final int startIndex = e.getMessage().indexOf("Please try again in ");
                        if (startIndex == -1) {
                            throw new RuntimeException("Error sending request: " + e.getMessage(), e);
                        }
                        final int endIndex = e.getMessage().lastIndexOf(". Need more tokens?");
                        String time = e.getMessage().substring(startIndex + 20, endIndex);

                        System.out.println("It is necessary to wait for tokens per minute for " + time + ".");

                        final boolean ms = time.contains("ms");
                        if (time.endsWith("s")) {
                            time = time.replace("s", "");
                        }
                        if (time.endsWith("m")) {
                            time = time.replace("m", "");
                        }

                        try {
                            Thread.sleep(Math.min((long) Math.floor(1.0 + Double.parseDouble(time) * (ms ? 1 : 1000)), 60_001L));
                        } catch (InterruptedException ignore) {
                        }
                    }
                    else if (e.getMessage().contains("tokens per day")) {
                        throw e;
                    }
                    else if (e.getMessage().contains("Empty content in response (finish_reason=stop).")) {
                        ++attempt;
                    }
                    else throw new RuntimeException("Error sending request: " + e.getMessage(), e);
                }
                else ++attempt;
            }
            catch (Exception e) {
                throw new RuntimeException("Error sending request: " + e.getMessage(), e);
            }
        }
        throw new RuntimeException("Error sending request after " + MAX_RETRIES + " retries.");
    }

    private List<List<SingleLemmaResult>> processParagraph(List<String> paragraphResults, String paragraph) {
        groqClient.setModel(SECOND_PASS_MODEL);
        final String prompt = promptGenerator.prompt(stringParser.wordResultObserver(paragraphResults), paragraph);
        final String response = send(prompt, getMaxTokens(paragraph.length()));
        return responseLemmaParser(response);
    }

    private int getMaxTokens(int paragraphLength) {
        final double estimated = BASE_TOKENS + TOKENS_PER_WORD * Math.pow(paragraphLength / 5., GROWTH_EXPONENT);
        return (int) Math.min(Math.min(MAX_TOKENS, Math.max(MIN_TOKENS, Math.ceil(estimated))), 8_000);
    }
}
