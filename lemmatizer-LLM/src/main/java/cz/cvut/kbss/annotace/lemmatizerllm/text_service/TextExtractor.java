package cz.cvut.kbss.annotace.lemmatizerllm.text_service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedList;
import java.util.List;
import java.util.function.IntToDoubleFunction;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Cuts a label into chunks for the lemmatizer: {@link #mergeParagraphs} groups whole paragraphs, then
 * {@link #mergeSentences} groups the sentences of every such chunk. Both create as few chunks as
 * possible, as evenly long as possible. A paragraph resp. sentence is never split by merging; one
 * longer than the limit forms a chunk of its own.
 */
public class TextExtractor {

    public static final String PARAGRAPH_BREAK = "\n\n\n\n";

    /** Word marking where two paragraphs were merged into one chunk. */
    public static final String PARAGRAPH_MERGE_MARK = "9348435854367645";

    /** The mark twice, separated by '^'. */
    public static final String PARAGRAPH_MERGE_MARK_LINE = PARAGRAPH_MERGE_MARK + "^" + PARAGRAPH_MERGE_MARK;

    /** What is put between merged paragraphs. The spaces keep the mark a separate word. */
    public static final String PARAGRAPH_MERGE_SEPARATOR = " " + PARAGRAPH_MERGE_MARK + " ";

    /** A chunk of n &ge; 2 paragraphs may be only {@code maxParagraphLength * PARAGRAPH_MERGE_DECAY^n} long. */
    public static final double PARAGRAPH_MERGE_DECAY = 0.9;

    /** A shorter piece (e.g. the rest of an abbreviation) is no sentence; it is glued to its neighbours. */
    private static final int MIN_SENTENCE_LENGTH = 5;

    /** Two neighbouring sentences shorter than this together are always kept as one. */
    private static final int MIN_SENTENCE_PAIR_LENGTH = 56;

    private static final Pattern SENTENCE_END = Pattern.compile("[.!?][ \n]");

    /** An innermost pair of brackets including its content. */
    private static final Pattern BRACKET_PAIR = Pattern.compile("\\([^()]*\\)");

    /** Best partition of the first n units: fewer groups win, then the lower sum of squared lengths (= variance). */
    private record Partition(int groups, long squares, int lastGroupStart) {
        private Partition append(int groupStart, int groupLength) {
            return new Partition(groups + 1, squares + (long) groupLength * groupLength, groupStart);
        }

        private boolean isBetterThan(Partition other) {
            return groups < other.groups || (groups == other.groups && squares < other.squares);
        }
    }

    public static List<String> extractParagraphs(String text) {
        return List.of(text.split(PARAGRAPH_BREAK));
    }

    /** Merges whole paragraphs, joined by {@link #PARAGRAPH_MERGE_SEPARATOR}. */
    public static String[] mergeParagraphs(List<String> paragraphs, int maxParagraphLength) {
        return mergeEvenly(paragraphs, PARAGRAPH_MERGE_SEPARATOR,
                count -> maxParagraphLength * Math.pow(PARAGRAPH_MERGE_DECAY, count));
    }

    /** Merges whole sentences. */
    public static String[] mergeSentences(List<String> sentences, int maxSentenceLength) {
        return mergeEvenly(sentences, "", count -> maxSentenceLength);
    }

    /**
     * Splits a paragraph or a chunk of merged paragraphs into sentences. A sentence never spans a
     * {@link #PARAGRAPH_BREAK}. A merge mark is an ordinary word of the sentence it ends up in.
     */
    public static List<String> extractSentences(String text) {
        return extractParagraphs(text).stream()
                .flatMap(paragraph -> extractSentencesFromParagraph(paragraph).stream())
                .collect(Collectors.toList());
    }

    /** Rebuilds every paragraph from its sentence chunks; paragraphs stay separated by {@link #PARAGRAPH_BREAK}. */
    public static String splitText(String text, int maxSentenceLength) {
        return extractParagraphs(text).stream()
                .map(paragraph -> String.join("", mergeSentences(extractSentences(paragraph), maxSentenceLength)))
                .collect(Collectors.joining(PARAGRAPH_BREAK));
    }

    private static List<String> extractSentencesFromParagraph(String paragraph) {
        final List<String> sentences = new ArrayList<>();
        boolean followsFragment = false;

        for (final String piece : SENTENCE_END.split(removeBracketContent(paragraph))) {
            if (piece.isBlank()) {
                continue;
            }
            final String sentence = piece.replace('\n', ' ').replace('\t', ' ') + ". ";
            if (sentences.isEmpty()) {
                sentences.add(sentence);
                continue;
            }
            final boolean isFragment = sentence.length() < MIN_SENTENCE_LENGTH;
            final boolean isShortPair = sentences.getLast().length() + sentence.length() < MIN_SENTENCE_PAIR_LENGTH;

            if (isFragment || followsFragment || isShortPair) {
                sentences.set(sentences.size() - 1, sentences.getLast() + sentence);
            } else {
                sentences.add(sentence);
            }
            followsFragment = isFragment;
        }
        return sentences;
    }

    /** Brackets are matched only between two merge marks, so no mark is removed. Unmatched brackets are kept. */
    private static String removeBracketContent(String text) {
        return Arrays.stream(text.split(PARAGRAPH_MERGE_MARK, -1))
                .map(TextExtractor::removeBracketPairs)
                .collect(Collectors.joining(PARAGRAPH_MERGE_MARK));
    }

    private static String removeBracketPairs(String text) {
        final String result = BRACKET_PAIR.matcher(text).replaceAll("");
        return result.equals(text) ? result : removeBracketPairs(result); // repeat for nested brackets
    }

    /**
     * Joins neighbouring units into as few and as even groups as possible (dynamic programming).
     *
     * @param maxLength length limit of a group of the given number (at least 2) of units, including the
     *                  separators; it must not grow with the number. A single unit is always allowed.
     */
    private static String[] mergeEvenly(List<String> units, String separator, IntToDoubleFunction maxLength) {
        final Partition[] best = new Partition[units.size() + 1];
        best[0] = new Partition(0, 0, 0);

        for (int end = 1; end <= units.size(); end++) {
            int length = 0;
            // the last group is units[start .. end), extended to the left
            for (int start = end - 1; start >= 0; start--) {
                final int count = end - start;
                length += units.get(start).length() + (count > 1 ? separator.length() : 0);
                if (count > 1 && length > maxLength.applyAsDouble(count)) {
                    break;
                }
                final Partition candidate = best[start].append(start, length);
                if (best[end] == null || candidate.isBetterThan(best[end])) {
                    best[end] = candidate;
                }
            }
        }

        final LinkedList<String> groups = new LinkedList<>();
        for (int end = units.size(); end > 0; end = best[end].lastGroupStart()) {
            groups.addFirst(String.join(separator, units.subList(best[end].lastGroupStart(), end)));
        }
        return groups.toArray(String[]::new);
    }
}