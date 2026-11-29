package cz.cvut.kbss.annotace.lemmatizerllm.lemmatizer.promts;

import cz.cvut.kbss.annotace.lemmatizerllm.configuration.Api;
import cz.cvut.kbss.annotace.lemmatizerllm.model.Language;
import cz.cvut.kbss.textanalysis.exception.UnsupportedLanguageException;
import lombok.AllArgsConstructor;

import java.util.Arrays;
import java.util.List;

import static cz.cvut.kbss.annotace.lemmatizerllm.model.Language.*;

/**
 * @see cz.cvut.kbss.annotace.lemmatizerllm.model.Language
 */
@AllArgsConstructor
public class SupportedLanguagesService {

    /** list of all possible languages */
    public final static List<String> SUPPORTED_LANGUAGES = Arrays.stream(values()).map(Enum::name).toList();

    private final Api api;

    public Language isSupported(String lang) {
        if (!SUPPORTED_LANGUAGES.contains(lang)) throw new UnsupportedLanguageException("Language is not in list of all possible languages.");

        final Language language = valueOf(lang.toLowerCase());

        if (!_isSupported(lang)) throw new UnsupportedLanguageException("Language is not in list of all possible languages.");

        return language;
    }

    public List<String> getSupportedLanguages() {
        return SUPPORTED_LANGUAGES.stream()
                .filter(this::_isSupported)
                .toList();
    }

    private boolean _isSupported(String lang) {
        return switch (this.api) {
            case GROQ, CLAUDE_SONNET, LOCAL_OLLAMA_QWEN_3_5_9B -> true;
            case EINFRA_QWEN -> lang.equals("cs") || lang.equals("en");
            case LOCAL_SLAVLEMMA -> lang.equals("cs");
        };
    }
}
