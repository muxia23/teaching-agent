package com.teachingagent.generation.pipeline.template;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.common.error.ErrorCode;
import com.teachingagent.common.exception.AppException;
import com.github.mustachejava.DefaultMustacheFactory;
import com.github.mustachejava.Mustache;
import com.github.mustachejava.MustacheFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;

@Component
public class MustacheTemplateEngine implements TemplateEngine {

    private final MustacheFactory mustacheFactory;
    private final ObjectMapper objectMapper;

    public MustacheTemplateEngine(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        this.mustacheFactory = new DefaultMustacheFactory();
    }

    @Override
    public String render(String templateName, Object context) {
        String templateContent = loadTemplate(templateName);
        Mustache mustache = mustacheFactory.compile(new StringReader(templateContent), templateName);
        StringWriter writer = new StringWriter();
        Object scope = objectMapper.convertValue(context, Object.class);
        mustache.execute(writer, scope);
        return writer.toString();
    }

    private String loadTemplate(String templateName) {
        String path = "templates/generation/" + templateName + ".mustache";
        ClassPathResource resource = new ClassPathResource(path);
        if (!resource.exists()) {
            throw new AppException(ErrorCode.INTERNAL_ERROR, "Template not found: " + path);
        }
        try {
            return resource.getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new AppException(ErrorCode.INTERNAL_ERROR, "Failed to read template: " + path + ": " + ex.getMessage());
        }
    }
}
