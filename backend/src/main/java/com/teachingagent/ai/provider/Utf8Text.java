package com.teachingagent.ai.provider;

import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.StringHttpMessageConverter;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.Consumer;

/**
 * Text bodies default to UTF-8. Spring's default for a text response with no charset (for example a
 * gateway's "text/event-stream") is ISO-8859-1, which turns "·" into "Â·" in generated slides.
 */
final class Utf8Text {

    private Utf8Text() {
    }

    static Consumer<List<HttpMessageConverter<?>>> converters() {
        return converters -> converters.replaceAll(converter -> converter instanceof StringHttpMessageConverter
                ? new StringHttpMessageConverter(StandardCharsets.UTF_8)
                : converter);
    }
}
