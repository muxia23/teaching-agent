package com.teachingagent.artifact.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DeckCandidateDistinctTest {

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void versionsThatDifferOnlyInCaseSpacingOrPunctuationAreTheSame() throws Exception {
        JsonNode a = slide("Uniform hashing", "Check question: where do 12 and 22 land?");
        JsonNode b = slide("Uniform  Hashing", "check question - where do 12 and 22 land");
        assertThat(DeckRevisionService.nearlySame(a, b, false)).isTrue();
    }

    @Test
    void aDifferentQuestionIsADifferentVersion() throws Exception {
        JsonNode a = slide("Uniform hashing", "Check question: where do 12 and 22 land with h(k) = k mod 10?");
        JsonNode b = slide("Uniform hashing", "Check question: why does a prime table size spread keys better?");
        assertThat(DeckRevisionService.nearlySame(a, b, false)).isFalse();
    }

    @Test
    void speakerNotesAloneDoNotMakeVersionsDifferent() throws Exception {
        JsonNode a = slide("Title", "Same body text on the slide");
        JsonNode b = ((com.fasterxml.jackson.databind.node.ObjectNode) slide("Title", "Same body text on the slide"))
                .put("notes", "completely different notes");
        assertThat(DeckRevisionService.nearlySame(a, b, false)).isTrue();
        assertThat(DeckRevisionService.nearlySame(a, b, true)).isFalse();
    }

    private JsonNode slide(String title, String text) throws Exception {
        return json.readTree("""
                {"title": %s, "slots": {"body": {"blocks": [{"type": "paragraph", "text": %s}]}}}
                """.formatted(json.writeValueAsString(title), json.writeValueAsString(text)));
    }
}
