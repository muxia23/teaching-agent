package com.teachingagent.infra.adapter;

import com.teachingagent.fragment.enums.FragmentSourceType;
import com.teachingagent.fragment.enums.FragmentType;
import com.teachingagent.material.entity.MaterialEntity;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Component
@ConditionalOnProperty(name = "app.providers.parse-engine", havingValue = "stub", matchIfMissing = true)
public class MockParseEngineAdapter implements ParseEngineAdapter {

    @Override
    public ParseExecutionResult parse(ParseExecutionRequest request) {
        List<MaterialEntity> materials = request.materials();
        boolean failByName = materials.stream().anyMatch(m -> {
            String fileName = m.getOriginalFileName();
            return fileName != null && fileName.toLowerCase().contains("fail");
        });

        if (request.mockFail() || failByName) {
            return new ParseExecutionResult(
                    false,
                    "Mock parser failed for validation",
                    0,
                    0,
                    0,
                    materials.size(),
                    "mock-failed",
                    List.of()
            );
        }

        List<ParsedFragment> fragments = new ArrayList<>();
        int totalChars = 0;
        int seq = 1;
        for (MaterialEntity material : materials) {
            String sourceType = normalizeSourceType(material.getMaterialType(), material.getFileType());
            String t1 = "[" + material.getTitle() + "] 核心知识点提炼与教学目标说明。";
            String t2 = "[" + material.getTitle() + "] 示例讲解与课堂互动问题。";
            String t3 = "[" + material.getTitle() + "] 课后练习建议与拓展阅读线索。";

            fragments.add(new ParsedFragment(material.getId(), sourceType, mapPrimaryFragmentType(sourceType), seq++, t1,
                    "核心知识点提炼", anchorFor(sourceType, 1), tokenEstimate(t1)));
            fragments.add(new ParsedFragment(material.getId(), sourceType, mapSecondaryFragmentType(sourceType), seq++, t2,
                    "课堂互动问题", anchorFor(sourceType, 2), tokenEstimate(t2)));
            fragments.add(new ParsedFragment(material.getId(), sourceType, mapSecondaryFragmentType(sourceType), seq++, t3,
                    "练习与拓展", anchorFor(sourceType, 3), tokenEstimate(t3)));
            totalChars += t1.length() + t2.length() + t3.length();
        }

        return new ParseExecutionResult(
                true,
                null,
                fragments.size(),
                totalChars,
                materials.size(),
                0,
                "mock-succeeded",
                fragments
        );
    }

    @Override
    public String provider() {
        return "mock";
    }

    private int tokenEstimate(String text) {
        return Math.max(1, text.length() / 2);
    }

    private String normalizeSourceType(String materialType, String fileType) {
        String raw = materialType == null || materialType.isBlank() ? fileType : materialType;
        if (raw == null || raw.isBlank()) {
            return FragmentSourceType.PDF.name();
        }
        try {
            return FragmentSourceType.valueOf(raw).name();
        } catch (IllegalArgumentException ex) {
            return FragmentSourceType.PDF.name();
        }
    }

    private String mapPrimaryFragmentType(String sourceType) {
        return switch (sourceType) {
            case "DOCX" -> FragmentType.HEADING.name();
            case "PPTX" -> FragmentType.SLIDE_BLOCK.name();
            case "IMAGE" -> FragmentType.OCR_BLOCK.name();
            case "AUDIO", "VIDEO" -> FragmentType.TRANSCRIPT_SEGMENT.name();
            default -> FragmentType.PARAGRAPH.name();
        };
    }

    private String mapSecondaryFragmentType(String sourceType) {
        return switch (sourceType) {
            case "DOCX" -> FragmentType.PARAGRAPH.name();
            case "PPTX" -> FragmentType.SLIDE_BLOCK.name();
            case "IMAGE" -> FragmentType.OCR_BLOCK.name();
            case "AUDIO", "VIDEO" -> FragmentType.TRANSCRIPT_SEGMENT.name();
            default -> FragmentType.PARAGRAPH.name();
        };
    }

    private String anchorFor(String sourceType, int index) {
        return switch (sourceType) {
            case "DOCX" -> "{\"headingLevel\":2,\"paragraph\":" + index + "}";
            case "PPTX" -> "{\"slide\":1,\"block\":" + index + "}";
            case "IMAGE" -> "{\"block\":" + index + "}";
            case "AUDIO", "VIDEO" -> "{\"startMs\":" + ((index - 1) * 3000) + ",\"endMs\":" + (index * 3000) + "}";
            default -> "{\"page\":1,\"paragraph\":" + index + "}";
        };
    }
}
