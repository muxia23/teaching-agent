package com.teachingagent.infra.adapter;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.common.error.ErrorCode;
import com.teachingagent.common.exception.AppException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@ExtendWith(MockitoExtension.class)
class FunAsrBatchAdapterTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Mock
    private ObjectStorageAdapter objectStorageAdapter;

    @Test
    void shouldFailClearlyWhenApiKeyMissing() {
        FunAsrBatchAdapter adapter = new FunAsrBatchAdapter(
                objectStorageAdapter,
                objectMapper,
                "",
                "",
                "fun-asr",
                "https://dashscope.aliyuncs.com/api/v1"
        );

        assertThatThrownBy(() -> adapter.transcribeWithSegments("audio".getBytes(), FunAsrAdapter.AsrOptions.defaults()))
                .isInstanceOf(AppException.class)
                .extracting(ex -> ((AppException) ex).getErrorCode(), Throwable::getMessage)
                .containsExactly(ErrorCode.SERVICE_UNAVAILABLE, "Fun-ASR API Key 缺失，请配置 ASR_API_KEY");
    }

    @Test
    void shouldParseSentenceSegmentsFromFunAsrResultDocument() throws Exception {
        JsonNode document = objectMapper.readTree("""
                {
                  "transcripts": [
                    {
                      "channel_id": 0,
                      "content_duration_in_milliseconds": 1800,
                      "text": "第一句，第二句。",
                      "sentences": [
                        {
                          "begin_time": 100,
                          "end_time": 800,
                          "text": "第一句，",
                          "confidence": 0.91,
                          "words": [
                            {"begin_time": 100, "end_time": 300, "text": "第一句", "punctuation": "，"}
                          ]
                        },
                        {
                          "begin_time": 900,
                          "end_time": 1600,
                          "text": "第二句。",
                          "words": [
                            {"begin_time": 900, "end_time": 1200, "text": "第二句", "punctuation": "。"}
                          ]
                        }
                      ]
                    }
                  ]
                }
                """);

        List<FunAsrAdapter.AsrSegment> segments = FunAsrBatchAdapter.parseSegmentsFromDocument(
                document, new FunAsrAdapter.AsrOptions("zh", true, false));

        assertThat(segments).hasSize(2);
        assertThat(segments.get(0).text()).isEqualTo("第一句");
        assertThat(segments.get(0).startMs()).isEqualTo(100);
        assertThat(segments.get(0).endMs()).isEqualTo(800);
        assertThat(segments.get(0).confidence()).isEqualTo(0.91);
        assertThat(segments.get(0).isFinal()).isTrue();
        assertThat(segments.get(1).text()).isEqualTo("第二句");
        assertThat(Double.isNaN(segments.get(1).confidence())).isTrue();
    }
}
