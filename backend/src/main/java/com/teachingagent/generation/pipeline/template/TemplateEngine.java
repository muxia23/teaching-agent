package com.teachingagent.generation.pipeline.template;

public interface TemplateEngine {

    String render(String templateName, Object context);
}
