package cz.cvut.kbss.annotace.lemmatizerllm.lemmatizer.factory;

import cz.cvut.kbss.annotace.lemmatizerllm.model.Language;
import cz.cvut.kbss.textanalysis.lemmatizer.model.SingleLemmaResult;

import java.util.List;

import static cz.cvut.kbss.annotace.lemmatizerllm.text_service.StringParser.removeBorderSpaces;

public abstract class LemmaResultFactory {

    protected String delimiter;
    protected final static List<String> SYMBOLS = List.of(",", ".", "\"", "-", "–", ":", "'", "“", ";");

    protected LemmaResultFactory(String delimiter) {
        this.delimiter = "\\".concat(delimiter);
    }

    /**
     * @param line output from LLM that should represent single {@link SingleLemmaResult}
     * @return {@link java.util.ArrayList} of {@link SingleLemmaResult} from single line. Often produces one {@link SingleLemmaResult}.
     */
    public abstract List<SingleLemmaResult> createSingleLemmaResult(String line);
    public abstract void setLanguage(Language language);
    public abstract void setParagraph(String paragraph);

    protected final SingleLemmaResult parseSingleLemmaResult(String line) {
        while (line.endsWith(" ")) {
            line = line.substring(0, line.length() - 1);
        }
        String[] words = line.split(delimiter);
        String token, lemma;

        if (words.length == 2) {
            token = words[0];
            lemma = words[1];
        }
        else if (words.length == 4) {
            token = words[0].concat(words[1]);
            lemma = words[2].concat(words[3]);
        }
        else if (words.length > 0) {
            token = words[0];
            lemma = words[0];
        }
        else {
            token = "";
            lemma = "";
        }
        return new SingleLemmaResult(removeBorderSpaces(token), removeBorderSpaces(lemma), false);
    }

    private static String getLeadingSpaces(int index, String originalParagraph) {
        if (index == 0) return "";

        originalParagraph = originalParagraph.substring(0, index);
        char[] reversedParagraph = new StringBuilder(originalParagraph).reverse().toString().toCharArray();
        StringBuilder spaces = new StringBuilder();

        for (final char c : reversedParagraph) {
            if (c == ' ') spaces.append(' ');
            else return spaces.toString();
        }
        return spaces.toString();
    }

    private static String getTrailingSpaces(int index, String originalParagraph) {
        if (index > originalParagraph.length() - 1) return "";

        originalParagraph = originalParagraph.substring(index);
        StringBuilder spaces = new StringBuilder();

        for (final char c : originalParagraph.toCharArray()) {
            if (c == ' ') spaces.append(' ');
            else return spaces.toString();
        }
        return spaces.toString();
    }

    public static List<SingleLemmaResult> addSpacesToLemmas(List<SingleLemmaResult> paragraph, String originalParagraph) {
        int lastIndex = 0;

        for (final SingleLemmaResult lemma : paragraph) {
            final String token = lemma.getToken();
            int currentIndex = originalParagraph.indexOf(token, lastIndex);

            if (currentIndex == -1) {
                currentIndex = originalParagraph.indexOf(token.toLowerCase(), lastIndex);

                if (currentIndex == -1) {
                    currentIndex = originalParagraph.indexOf(token);

                    if (currentIndex == -1) {
                        currentIndex = originalParagraph.indexOf(token.toLowerCase());
                    }
                    else System.out.println("Token " + token + " not found.");
                }
            }

            if (currentIndex > -1) {
                lemma.setTrailingSpaces(getTrailingSpaces(currentIndex + token.length(), originalParagraph));

                if (lastIndex < currentIndex && lastIndex + lemma.getToken().length() + 1 > currentIndex) {
                    lastIndex = Math.min(currentIndex + lemma.getToken().length() - 1, originalParagraph.length() - 1);
                }
            }
            else System.out.println("Token " + token + " not found. Lemma is " + lemma.getLemma());
        }

        return paragraph;
    }

    public List<SingleLemmaResult> addSpacesToLemmas(List<SingleLemmaResult> paragraph) {
        for (int i = 0; i < paragraph.size() - 1; ++i) {
            if (!paragraph.get(i).getTrailingSpaces().isEmpty()) continue;

            final String nextToken = paragraph.get(i + 1).getToken();
            if (SYMBOLS.stream().anyMatch(it -> it.equals(nextToken))) continue;

            final SingleLemmaResult lemmaResult = paragraph.get(i);
            paragraph.set(i, lemmaResult);
        }

        return paragraph;
    }
}
