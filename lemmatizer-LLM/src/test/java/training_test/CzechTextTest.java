package training_test;

import cz.cvut.kbss.textanalysis.lemmatizer.model.LemmatizerResult;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static cz.cvut.kbss.annotace.Tests.*;
import static cz.cvut.kbss.annotace.TxtReader.getExpectedList;
import static cz.cvut.kbss.annotace.TxtReader.getInputText;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CzechTextTest extends BaseTextTest {

    @ParameterizedTest
    @CsvSource({
            //"src/test/resources/cs/inputs/1.txt,src/test/resources/cs/expected/1.txt,1",
            //"src/test/resources/cs/inputs/2.txt,src/test/resources/cs/expected/2.txt,1",
            "src/test/resources/cs/inputs/3.txt,src/test/resources/cs/expected/3.txt,9",
            //"src/test/resources/cs/inputs/4.txt,src/test/resources/cs/expected/4.txt,8"
    })
    @Override
    protected void testText(String input, String expected, String expectedParagraphsCountParam) {
        int expectedParagraphsCount = Integer.parseInt(expectedParagraphsCountParam);
        String text = getInputText(input);
        List<String> lemmas = getExpectedList(expected);
        LemmatizerResult result = lemmatizer.process(text, "cs");

        assertTrue(completeRateTest(lemmas, text, result, 90, 10));
        assertEquals(expectedParagraphsCount, result.getResult().size(), "Paragraphs count mismatch");
    }
}