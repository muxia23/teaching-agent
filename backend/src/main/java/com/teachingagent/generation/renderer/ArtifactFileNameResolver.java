package com.teachingagent.generation.renderer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.generation.entity.GenerationJobEntity;
import com.teachingagent.generation.enums.GenerationOutputType;

import java.util.Locale;

public final class ArtifactFileNameResolver {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private ArtifactFileNameResolver() {
    }

    public static String resolve(String preferredName, String fallbackName, String defaultBaseName, String extension) {
        String baseName = firstNonBlank(preferredName, fallbackName, defaultBaseName);
        if (baseName == null) {
            baseName = defaultBaseName;
        }
        String normalized = stripExtension(baseName, extension);
        normalized = normalized.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]+", "_");
        normalized = normalized.replaceAll("\\s+", "_");
        normalized = normalized.replaceAll("_+", "_");
        normalized = normalized.replaceAll("^[._-]+|[._-]+$", "");
        if (normalized.isBlank()) {
            normalized = defaultBaseName;
        }
        return normalized.toLowerCase(Locale.ROOT).endsWith(extension.toLowerCase(Locale.ROOT))
                ? normalized
                : normalized + extension;
    }

    public static String resolveArtifactFileName(GenerationJobEntity job, String fallbackName, String extension) {
        return resolve(
                preferredArtifactBaseName(job),
                fallbackName,
                defaultBaseName(job == null ? null : job.getOutputType()),
                extension
        );
    }

    static String preferredArtifactBaseName(GenerationJobEntity job) {
        if (job == null) {
            return null;
        }
        String outputType = job.getOutputType();
        String lessonTitle = extractLessonTitle(job.getContentProfile());
        if (lessonTitle != null && !lessonTitle.isBlank()) {
            return normalizeForOutput(lessonTitle, outputType);
        }
        String title = stripTaskSuffix(job.getTitle());
        if (title != null && !title.isBlank()) {
            return normalizeForOutput(title, outputType);
        }
        return null;
    }

    private static String firstNonBlank(String... values) {
        if (values == null) {
            return null;
        }
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value.trim();
            }
        }
        return null;
    }

    private static String stripExtension(String fileName, String extension) {
        if (fileName == null || extension == null || extension.isBlank()) {
            return fileName;
        }
        return fileName.toLowerCase(Locale.ROOT).endsWith(extension.toLowerCase(Locale.ROOT))
                ? fileName.substring(0, fileName.length() - extension.length())
                : fileName;
    }

    private static String extractLessonTitle(String contentProfile) {
        if (contentProfile == null || contentProfile.isBlank()) {
            return null;
        }
        try {
            JsonNode profile = OBJECT_MAPPER.readTree(contentProfile);
            JsonNode lessonTitle = profile.path("lessonTitle");
            if (lessonTitle.isMissingNode() || lessonTitle.isNull()) {
                return null;
            }
            String value = lessonTitle.asText(null);
            return value == null ? null : value.trim();
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String normalizeForOutput(String value, String outputType) {
        String normalized = collapseWhitespace(stripTaskSuffix(value));
        if (normalized == null || normalized.isBlank()) {
            return normalized;
        }
        if (GenerationOutputType.COURSEWARE.name().equals(outputType)
                || GenerationOutputType.SLIDE_DECK.name().equals(outputType)) {
            return ensureSuffix(normalized, " slides", " slides", "演示文稿", "课件", "幻灯片", "PPTX", "PPT", "pptx", "ppt");
        }
        if (GenerationOutputType.GAME.name().equals(outputType)) {
            return ensureSuffix(normalized, " game", " game", "小游戏", "游戏");
        }
        if (GenerationOutputType.ANIMATION.name().equals(outputType)) {
            return ensureSuffix(normalized, " animation", " animation", "动画");
        }
        return normalized;
    }

    private static String ensureSuffix(String value, String desiredSuffix, String... aliases) {
        String normalized = collapseWhitespace(value);
        if (normalized == null || normalized.isBlank()) {
            return desiredSuffix;
        }
        for (String alias : aliases) {
            if (alias != null && !alias.isBlank() && normalized.endsWith(alias)) {
                String stem = normalized.substring(0, normalized.length() - alias.length()).trim();
                return stem.isBlank() ? desiredSuffix : stem + desiredSuffix;
            }
        }
        return normalized + desiredSuffix;
    }

    private static String stripTaskSuffix(String value) {
        String normalized = collapseWhitespace(value);
        if (normalized == null || normalized.isBlank()) {
            return normalized;
        }
        String result = normalized;
        String[] suffixes = {"生成任务", "生成", "任务"};
        boolean changed = true;
        while (changed) {
            changed = false;
            for (String suffix : suffixes) {
                if (result.endsWith(suffix)) {
                    result = result.substring(0, result.length() - suffix.length()).trim();
                    changed = true;
                    break;
                }
            }
        }
        return result;
    }

    private static String defaultBaseName(String outputType) {
        if (GenerationOutputType.COURSEWARE.name().equals(outputType)
                || GenerationOutputType.SLIDE_DECK.name().equals(outputType)) {
            return "courseware";
        }
        if (GenerationOutputType.GAME.name().equals(outputType)) {
            return "game";
        }
        if (GenerationOutputType.ANIMATION.name().equals(outputType)) {
            return "animation";
        }
        return "artifact";
    }

    private static String collapseWhitespace(String value) {
        if (value == null) {
            return null;
        }
        String normalized = value.trim().replaceAll("\\s+", " ");
        return normalized.isBlank() ? null : normalized;
    }
}
