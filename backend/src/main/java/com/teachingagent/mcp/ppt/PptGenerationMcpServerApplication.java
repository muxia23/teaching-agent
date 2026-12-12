package com.teachingagent.mcp.ppt;

import org.springframework.boot.Banner;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;

public final class PptGenerationMcpServerApplication {

    private PptGenerationMcpServerApplication() {
    }

    public static void main(String[] args) {
        new SpringApplicationBuilder(PptGenerationMcpServerConfiguration.class)
                .profiles("mcp")
                .web(WebApplicationType.NONE)
                .bannerMode(Banner.Mode.OFF)
                .properties(
                        "spring.main.log-startup-info=false",
                        "logging.config=classpath:logback-mcp.xml"
                )
                .run(args);
    }
}
