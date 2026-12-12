package com.teachingagent.material.enums;

public enum MaterialParseStatus {
    UPLOADED,
    PARSING,
    PARSED,
    FAILED,
    ARCHIVED

    ;

    public static String toContractValue(String rawStatus) {
        if (rawStatus == null || rawStatus.isBlank()) {
            return rawStatus;
        }
        return switch (rawStatus) {
            case "NOT_STARTED", "UPLOADED" -> UPLOADED.name();
            case "PENDING", "RUNNING", "PARSING" -> PARSING.name();
            case "SUCCEEDED", "PARSED" -> PARSED.name();
            case "FAILED" -> FAILED.name();
            case "ARCHIVED" -> ARCHIVED.name();
            default -> rawStatus;
        };
    }

    public static boolean isProcessing(String rawStatus) {
        return PARSING.name().equals(toContractValue(rawStatus));
    }
}
