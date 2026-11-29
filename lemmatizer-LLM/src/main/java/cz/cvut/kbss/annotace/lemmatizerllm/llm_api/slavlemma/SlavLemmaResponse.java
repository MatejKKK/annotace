package cz.cvut.kbss.annotace.lemmatizerllm.llm_api.slavlemma;

public record SlavLemmaResponse(
        String lemma,
        boolean truncated
) {
}
