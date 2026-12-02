package cz.cvut.kbss.annotace.lemmatizerllm.lemmatizer;

import cz.cvut.kbss.textanalysis.lemmatizer.model.SingleLemmaResult;

import java.util.ArrayList;
import java.util.List;

public final class ResultsStore {

    private static final List<List<SingleLemmaResult>> store = new ArrayList<>();

    private static int currentIndex = 0;

    private ResultsStore() {}

    /**
     * It stores {@code threadResults} from processor if processor is one's turn.
     *
     * @param threadResults are result from processor to be stored
     * @param index is index from processor
     * @return count of processors before processor with {@code index}
     */
    public static int addResults(List<List<SingleLemmaResult>> threadResults, int index) {
        synchronized (store) {
            if (index > currentIndex) {
                return index - currentIndex;
            }
            ++currentIndex;
            store.addAll(threadResults);
        }
        return 0;
    }

    /**
     * Should be called after all {@link cz.cvut.kbss.annotace.lemmatizerllm.llm_api.BaseLemmatizerProcessor} finish their work.
     * @return result from all processors
     */
    static List<List<SingleLemmaResult>> getStore() {
        final List<List<SingleLemmaResult>> results;
        synchronized (store) {
            results = new ArrayList<>(store);
            currentIndex = 0;
            store.clear();
        }
        return results;
    }
}
