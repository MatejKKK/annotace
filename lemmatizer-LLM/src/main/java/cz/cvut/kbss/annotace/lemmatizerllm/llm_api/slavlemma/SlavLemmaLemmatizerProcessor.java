package cz.cvut.kbss.annotace.lemmatizerllm.llm_api.slavlemma;

import cz.cvut.kbss.annotace.lemmatizerllm.configuration.LLMLemmatizerConf;
import cz.cvut.kbss.annotace.lemmatizerllm.exception.TruncatedResponseException;
import cz.cvut.kbss.annotace.lemmatizerllm.lemmatizer.factory.LemmaResultFactory;
import cz.cvut.kbss.annotace.lemmatizerllm.lemmatizer.promts.PromptGenerator;
import cz.cvut.kbss.annotace.lemmatizerllm.llm_api.BaseLocalLemmatizerProcessor;
import cz.cvut.kbss.annotace.lemmatizerllm.model.Language;

import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static cz.cvut.kbss.annotace.lemmatizerllm.text_service.TextExtractor.*;
import static cz.cvut.kbss.annotace.lemmatizerllm.text_service.TextPreprocessor.removeBorderSpacesFromText;
import static java.util.Arrays.stream;

/**
 * Lemmatizes the text word by word with SlavLemma. The model takes no prompt and
 * needs only one pass. Numbers and punctuation are kept unchanged.
 */
public class SlavLemmaLemmatizerProcessor extends BaseLocalLemmatizerProcessor {
    private static final int WORD_MAX_TOKENS = 64;
    private static final int WORD_TOKEN_CEILING = 512;

    /** Group 1: paragraph mark, group 2: word, group 3: number, otherwise a single other character. */
    private static final Pattern TOKEN = Pattern.compile(
            "(" + Pattern.quote(PARAGRAPH_MERGE_MARK) + ")"
                    + "|(\\p{L}[\\p{L}\\p{M}]*(?:[-'’]\\p{L}[\\p{L}\\p{M}]*)*)"
                    + "|(\\p{N}+(?:[.,]\\p{N}+)*)"
                    + "|\\S");

    private SlavLemmaClient slavLemmaClient;

    public SlavLemmaLemmatizerProcessor(LLMLemmatizerConf conf, LemmaResultFactory lemmaResultFactory, PromptGenerator promptGenerator) {
        super(conf, lemmaResultFactory, promptGenerator);
        this.slavLemmaClient = createClient(promptGenerator.getLanguage());
    }

    public SlavLemmaLemmatizerProcessor(LLMLemmatizerConf conf, LemmaResultFactory lemmaResultFactory, PromptGenerator promptGenerator, int index) {
        super(conf, lemmaResultFactory, promptGenerator, index);
        this.slavLemmaClient = createClient(promptGenerator.getLanguage());
    }

    @Override
    public void setLanguage(LemmaResultFactory lemmaResultFactory, PromptGenerator promptGenerator) {
        super.setLanguage(lemmaResultFactory, promptGenerator);
        this.slavLemmaClient = createClient(promptGenerator.getLanguage());
    }

    @Override
    protected void process() {
        System.out.println("Starting SlavLemma process on thread " + index);
        final String[] paragraphs = stream(mergeParagraphs(
                extractParagraphs(removeBorderSpacesFromText(text)),
                conf.maxParagraphLength()
        )).map(it -> it.concat(PARAGRAPH_MERGE_MARK)).toArray(String[]::new);

        final Map<String, String> cache = new HashMap<>(); // repeated words are sent only once

        for (final String paragraph : paragraphs) {
            lemmaResultFactory.setParagraph(paragraph);
            results.addAll(responseLemmaParser(lemmatizeParagraph(paragraph, cache)));
        }
    }

    /** Builds the same line format that responseLemmaParser expects from the other models. */
    private String lemmatizeParagraph(String paragraph, Map<String, String> cache) {
        final StringBuilder lines = new StringBuilder();
        final Matcher matcher = TOKEN.matcher(paragraph);

        while (matcher.find()) {
            final String token = matcher.group();
            if (matcher.group(1) != null) {
                lines.append(token).append('\n');
            }
            else if (!token.contains(conf.delimiter())) {
                final String lemma = matcher.group(2) != null
                        ? cache.computeIfAbsent(token, this::send)
                        : token;
                lines.append(toLine(token, lemma)).append('\n');
            }
        }
        return lines.toString();
    }

    /** Assumed order: word, delimiter, lemma. */
    private String toLine(String word, String lemma) {
        return word + conf.delimiter() + lemma;
    }

    private String send(String word) {
        int maxTokens = WORD_MAX_TOKENS;

        for (int attempt = 0; ; ++attempt) {
            try {
                return slavLemmaClient.send(word, maxTokens);
            }
            catch (TruncatedResponseException e) {
                if (attempt >= MAX_RETRIES || maxTokens >= WORD_TOKEN_CEILING) {
                    throw new RuntimeException("Cannot lemmatize '%s': %s".formatted(word, e.getMessage()), e);
                }
                maxTokens = Math.min(WORD_TOKEN_CEILING, maxTokens * 2);
            }
            catch (RuntimeException e) {
                final String msg = String.valueOf(e.getMessage());
                if (attempt >= MAX_RETRIES || msg.contains("status=400") || msg.contains("status=404")) {
                    throw new RuntimeException("Cannot lemmatize '%s': %s".formatted(word, msg), e);
                }
                try {
                    Thread.sleep(RETRY_BACKOFF_MS * (attempt + 1));
                }
                catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new RuntimeException("Interrupted while waiting for retry", interrupted);
                }
            }
        }
    }

    private static SlavLemmaClient createClient(Language language) {
        return new SlavLemmaClient(language.name().toLowerCase());
    }
}
