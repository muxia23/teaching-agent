package com.teachingagent.generation.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.teachingagent.ai.service.SlideProgressListener;
import com.teachingagent.infra.time.TimeProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Saves each slide of a running deck job as it is written (see {@link SlideProgressService}). */
@Component
public class SlideProgressRecorder {

    private static final Logger log = LoggerFactory.getLogger(SlideProgressRecorder.class);
    private static final int MAX_TITLE = 255;

    private final SlideProgressMapper mapper;
    private final TimeProvider clock;

    public SlideProgressRecorder(SlideProgressMapper mapper, TimeProvider clock) {
        this.mapper = mapper;
        this.clock = clock;
    }

    /** Records progress for one job; a failed write is logged and never stops the generation. */
    public SlideProgressListener listener(String jobId) {
        return new SlideProgressListener() {
            @Override
            public void planned(JsonNode outlineSlides) {
                try {
                    mapper.clear(jobId);
                    for (JsonNode slide : outlineSlides) {
                        int keyPoint = slide.path("keyPoint").asInt(0);
                        mapper.plan(jobId, slide.path("index").asInt(), keyPoint > 0 ? keyPoint : null,
                                title(slide), clock.now());
                    }
                } catch (RuntimeException ex) {
                    log.warn("slide progress for job {} not saved: {}", jobId, ex.getMessage());
                }
            }

            @Override
            public void finished(JsonNode slide, String svg, boolean needsFix) {
                try {
                    mapper.finish(jobId, slide.path("index").asInt(), title(slide), needsFix ? "NEEDS_FIX" : "DONE",
                            svg == null || svg.isBlank() ? null : svg, clock.now());
                } catch (RuntimeException ex) {
                    log.warn("slide progress for job {} not saved: {}", jobId, ex.getMessage());
                }
            }
        };
    }

    private static String title(JsonNode slide) {
        String title = slide.path("title").asText("");
        return title.length() > MAX_TITLE ? title.substring(0, MAX_TITLE) : title;
    }
}
