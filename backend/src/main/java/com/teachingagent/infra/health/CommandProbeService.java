package com.teachingagent.infra.health;

import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

@Service
public class CommandProbeService {

    public CommandCapabilityVO detectCommand(String commandText) {
        String command = firstToken(commandText);
        if (command == null || command.isBlank()) {
            return new CommandCapabilityVO(false, commandText, null);
        }
        Path resolved = resolveExecutable(command);
        return new CommandCapabilityVO(resolved != null, commandText, resolved == null ? null : resolved.toString());
    }

    private Path resolveExecutable(String command) {
        if (command == null || command.isBlank()) {
            return null;
        }
        String normalized = command.trim();
        if (normalized.contains("/") || normalized.contains("\\")) {
            Path path = Path.of(normalized);
            return Files.isRegularFile(path) && Files.isExecutable(path) ? path.toAbsolutePath() : null;
        }
        String pathValue = System.getenv("PATH");
        if (pathValue == null || pathValue.isBlank()) {
            return null;
        }
        for (String entry : pathValue.split(java.io.File.pathSeparator)) {
            if (entry == null || entry.isBlank()) {
                continue;
            }
            Path candidate = Path.of(entry, executableName(normalized));
            if (Files.isRegularFile(candidate) && Files.isExecutable(candidate)) {
                return candidate.toAbsolutePath();
            }
        }
        return null;
    }

    private String executableName(String command) {
        boolean windows = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
        if (windows && !command.endsWith(".exe") && !command.endsWith(".cmd") && !command.endsWith(".bat")) {
            return command + ".cmd";
        }
        return command;
    }

    private String firstToken(String text) {
        if (text == null) {
            return null;
        }
        String trimmed = text.trim();
        if (trimmed.isBlank()) {
            return trimmed;
        }
        int separator = trimmed.indexOf(' ');
        return separator < 0 ? trimmed : trimmed.substring(0, separator);
    }
}
