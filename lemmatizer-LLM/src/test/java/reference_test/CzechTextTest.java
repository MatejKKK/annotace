package reference_test;

import cz.cvut.kbss.textanalysis.lemmatizer.model.LemmatizerResult;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static cz.cvut.kbss.annotace.Tests.completeRateTest;
import static cz.cvut.kbss.annotace.TxtReader.getExpectedList;
import static cz.cvut.kbss.annotace.TxtReader.getInputText;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CzechTextTest extends AbstractTextTest {

    @ParameterizedTest
    @CsvSource({
            "src/test/resources/cs/inputs/cac/2069.txt,src/test/resources/cs/expected/cac/2069.txt", //
            "src/test/resources/cs/inputs/cac/2068.txt,src/test/resources/cs/expected/cac/2068.txt", //
            //"src/test/resources/cs/inputs/ortofon_v3/1250.txt,src/test/resources/cs/expected/ortofon_v3/1250.txt",  //
            //"src/test/resources/cs/inputs/pdtc/15.txt,src/test/resources/cs/expected/pdtc/15.txt",  //
            //"src/test/resources/cs/inputs/pud/2265.txt,src/test/resources/cs/expected/pud/2265.txt",  //
            //"src/test/resources/cs/inputs/pud/2266.txt,src/test/resources/cs/expected/pud/2266.txt",  //
    })
    @Override
    protected void testText(String input, String expected) {
        String text = getInputText(input);
        List<String> lemmas = getExpectedList(expected);
        LemmatizerResult result = lemmatizer.process(text, "cs");

        result.setResult(result.getResult().stream()
                .filter(its -> !its.isEmpty())
                .toList()
        );

        result.getResult().forEach(its -> {
            its.forEach(it -> System.out.print(it.getLemma() + " "));
            System.out.println();
            System.out.println();
            System.out.println();
            System.out.println();
        });

        assertTrue(completeRateTest(lemmas, text, result, 80, 5));
    }
}
