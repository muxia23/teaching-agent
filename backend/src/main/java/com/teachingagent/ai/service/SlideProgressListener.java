package com.teachingagent.ai.service;

import com.fasterxml.jackson.databind.JsonNode;

/** Hears about a deck while it is written, so finished slides can be shown before the PPTX exists. */
public interface SlideProgressListener {

    SlideProgressListener NONE = new SlideProgressListener() {
        @Override
        public void planned(JsonNode outlineSlides) {
        }

        @Override
        public void finished(JsonNode slide, String svg, boolean needsFix) {
        }
    };

    /** The outline is ready; these slides will be written. */
    void planned(JsonNode outlineSlides);

    /** One slide is done; {@code svg} is its preview when pptmaster drew one. */
    void finished(JsonNode slide, String svg, boolean needsFix);
}
