package cz.cvut.kbss.annotace.lemmatizerllm.lemmatizer.prompts;

/**
 * lives per request
 */
public sealed interface BasePromptTexts permits PromptTexts, PromptTextsWithSummary {
    String CZECH();
    String ENGLISH();
    String GERMAN();
    String SLOVAK();

    String CZECH(String original);
    String ENGLISH(String original);
    String GERMAN(String original);
    String SLOVAK(String original);
}