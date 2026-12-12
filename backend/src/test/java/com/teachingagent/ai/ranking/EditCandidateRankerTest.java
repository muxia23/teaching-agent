package com.teachingagent.ai.ranking;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class EditCandidateRankerTest {

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void readsTheScoreFromTheFirstJsonObject() {
        assertThat(EditCandidateRanker.parse(json, "Here: {\"score\": 82}")).isEqualTo(82);
        assertThat(EditCandidateRanker.parse(json, "{\"score\": 140}")).isEqualTo(100);
    }

    @Test
    void noScoreWhenTheReplyHasNone() {
        assertThat(EditCandidateRanker.parse(json, "I cannot score this.")).isNull();
        assertThat(EditCandidateRanker.parse(json, "{\"score\": \"high\"}")).isNull();
        assertThat(EditCandidateRanker.parse(json, null)).isNull();
    }
}
