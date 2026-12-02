package cz.cvut.kbss.annotace.lemmatizerllm.termextractor.prompts;

public abstract sealed class AbstractPromptTexts permits LongPromptTexts {
    public abstract String CZECH(String terms);
    public abstract String ENGLISH(String terms);
    public abstract String GERMAN(String terms);
    public abstract String SLOVAK(String terms);

    protected AbstractPromptTexts() {}
}
