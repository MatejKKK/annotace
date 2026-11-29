package cz.cvut.kbss.annotace.lemmatizerllm.lemmatizer.promts;

import cz.cvut.kbss.annotace.lemmatizerllm.model.Language;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.Setter;

@Setter
@AllArgsConstructor
public class PromptGenerator {

    private BasePromptTexts promptTexts;

    @Getter
    private Language language;

    public String prompt(String paragraph) {
        return switch(this.language) {
            case CS -> promptTexts.CZECH();
            case EN -> promptTexts.ENGLISH();
            case DE -> promptTexts.GERMAN();
            case SK -> promptTexts.SLOVAK();
        } + paragraph;
    }

    public String prompt(String paragraph, String originalParagraph) {
        return switch(this.language) {
            case CS -> promptTexts.CZECH(originalParagraph);
            case EN -> promptTexts.ENGLISH(originalParagraph);
            case DE -> promptTexts.GERMAN(originalParagraph);
            case SK -> promptTexts.SLOVAK(originalParagraph);
        } + paragraph;
    }
}