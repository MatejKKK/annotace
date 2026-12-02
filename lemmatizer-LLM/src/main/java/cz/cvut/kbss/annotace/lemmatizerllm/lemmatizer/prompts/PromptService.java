package cz.cvut.kbss.annotace.lemmatizerllm.lemmatizer.prompts;

import cz.cvut.kbss.annotace.lemmatizerllm.model.Language;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.Setter;

@Setter
@Getter
@AllArgsConstructor
public class PromptService {

    private BasePromptTexts promptTexts;

    private Language language;

    public String prompt(String processedText) {
        return switch(this.language) {
            case CS -> promptTexts.CZECH();
            case EN -> promptTexts.ENGLISH();
            case DE -> promptTexts.GERMAN();
            case SK -> promptTexts.SLOVAK();
        } + processedText;
    }

    public String prompt(String processedText, String originalText) {
        return switch(this.language) {
            case CS -> promptTexts.CZECH(originalText);
            case EN -> promptTexts.ENGLISH(originalText);
            case DE -> promptTexts.GERMAN(originalText);
            case SK -> promptTexts.SLOVAK(originalText);
        } + processedText;
    }
}