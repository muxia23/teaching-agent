package com.teachingagent.infra.adapter;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

@Component
@ConditionalOnExpression(
        "'${app.providers.parse-engine:stub}' == 'ocr' " +
                "or '${app.providers.parse-engine:stub}' == 'router' " +
                "or '${app.providers.parse-engine:stub}' == 'hybrid'"
)
public class PaddleOcrAdapter implements OcrAdapter {

    private static final Logger log = LoggerFactory.getLogger(PaddleOcrAdapter.class);
    private static final String DEFAULT_SCRIPT_CLASSPATH = "scripts/paddle_ocr_runner.py";

    private final ObjectMapper objectMapper;
    private final String pythonCommand;
    private final String configuredScriptPath;
    private final String lang;
    private final boolean useAngleCls;
    private final String detModelDir;
    private final String recModelDir;
    private final String clsModelDir;
    private final String cacheHome;
    private final boolean disableModelSourceCheck;
    private final Duration timeout;

    private volatile Path extractedScriptPath;

    public PaddleOcrAdapter(
            ObjectMapper objectMapper,
            @Value("${app.ocr.paddle.python-command:python3}") String pythonCommand,
            @Value("${app.ocr.paddle.script-path:}") String configuredScriptPath,
            @Value("${app.ocr.paddle.lang:ch}") String lang,
            @Value("${app.ocr.paddle.use-angle-cls:true}") boolean useAngleCls,
            @Value("${app.ocr.paddle.det-model-dir:}") String detModelDir,
            @Value("${app.ocr.paddle.rec-model-dir:}") String recModelDir,
            @Value("${app.ocr.paddle.cls-model-dir:}") String clsModelDir,
            @Value("${app.ocr.paddle.cache-home:${PADDLE_PDX_CACHE_HOME:${java.io.tmpdir}/teaching-agent-paddle-cache}}") String cacheHome,
            @Value("${app.ocr.paddle.disable-model-source-check:${PADDLE_PDX_DISABLE_MODEL_SOURCE_CHECK:true}}") boolean disableModelSourceCheck,
            @Value("${app.ocr.paddle.timeout:60s}") Duration timeout
    ) {
        this.objectMapper = objectMapper;
        this.pythonCommand = pythonCommand;
        this.configuredScriptPath = configuredScriptPath;
        this.lang = lang;
        this.useAngleCls = useAngleCls;
        this.detModelDir = detModelDir;
        this.recModelDir = recModelDir;
        this.clsModelDir = clsModelDir;
        this.cacheHome = cacheHome;
        this.disableModelSourceCheck = disableModelSourceCheck;
        this.timeout = timeout;
    }

    @Override
    public OcrResult recognize(byte[] bytes, String fileName) {
        if (bytes == null || bytes.length == 0) {
            throw new IllegalArgumentException("PaddleOCR image bytes are empty");
        }
        if (pythonCommand == null || pythonCommand.isBlank()) {
            throw new IllegalStateException("PADDLE_OCR_PYTHON_COMMAND is blank. Configure app.ocr.paddle.python-command or environment variable PADDLE_OCR_PYTHON_COMMAND.");
        }
        Path imagePath = null;
        try {
            imagePath = Files.createTempFile("paddle-ocr-", safeExtension(fileName));
            Files.write(imagePath, bytes);

            Path scriptPath = resolveScriptPath();
            List<String> command = new ArrayList<>();
            command.add(pythonCommand);
            command.add(scriptPath.toString());
            command.add(imagePath.toString());
            command.add("--lang");
            command.add(lang);
            command.add("--use-angle-cls");
            command.add(Boolean.toString(useAngleCls));
            addOptionalArgument(command, "--det-model-dir", detModelDir);
            addOptionalArgument(command, "--rec-model-dir", recModelDir);
            addOptionalArgument(command, "--cls-model-dir", clsModelDir);

            ProcessBuilder processBuilder = new ProcessBuilder(command);
            processBuilder.environment().put("PYTHONUNBUFFERED", "1");
            configureRuntimeEnvironment(processBuilder);

            long startedAt = System.nanoTime();
            log.debug("Invoking PaddleOCR process with pythonCommand={}, scriptPath={}, cacheHome={}, disableModelSourceCheck={}, timeoutMs={}",
                    pythonCommand, scriptPath, cacheHome, disableModelSourceCheck, timeout.toMillis());

            Process process = processBuilder.start();
            boolean finished = process.waitFor(timeout.toSeconds(), TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                throw new IllegalStateException("PaddleOCR timed out after " + timeout.toSeconds() + "s");
            }

            String stdout = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
            String stderr = new String(process.getErrorStream().readAllBytes(), StandardCharsets.UTF_8).trim();
            long elapsedMs = Duration.ofNanos(System.nanoTime() - startedAt).toMillis();

            if (!stderr.isBlank()) {
                log.debug("PaddleOCR process stderr summary: {}", normalizeProcessOutput(stderr));
            }
            if (process.exitValue() != 0) {
                throw new IllegalStateException(buildProcessFailureMessage(process.exitValue(), stdout, stderr));
            }
            if (stdout.isBlank()) {
                throw new IllegalStateException("PaddleOCR returned empty stdout result");
            }

            ScriptResult scriptResult;
            try {
                scriptResult = objectMapper.readValue(stdout, ScriptResult.class);
            } catch (JsonProcessingException ex) {
                throw new IllegalStateException("PaddleOCR returned invalid JSON: " + normalizeProcessOutput(stdout), ex);
            }
            List<OcrBlock> blocks = new ArrayList<>();
            if (scriptResult.blocks() != null) {
                for (ScriptBlock block : scriptResult.blocks()) {
                    if (block == null || block.text() == null || block.text().isBlank()) {
                        continue;
                    }
                    blocks.add(new OcrBlock(
                            block.blockIndex() == null || block.blockIndex() < 1 ? blocks.size() + 1 : block.blockIndex(),
                            block.text().trim(),
                            block.bbox() == null ? null : new BoundingBox(
                                    zeroIfNull(block.bbox().x()),
                                    zeroIfNull(block.bbox().y()),
                                    zeroIfNull(block.bbox().width()),
                                    zeroIfNull(block.bbox().height())
                            ),
                            toPoints(block.coordinates()),
                            block.confidence()
                    ));
                }
            }

            log.debug("PaddleOCR process completed in {} ms with {} blocks", elapsedMs, blocks.size());

            return new OcrResult(
                    scriptResult.text() == null ? "" : scriptResult.text().trim(),
                    List.copyOf(blocks)
            );
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("PaddleOCR execution interrupted", ex);
        } catch (IOException ex) {
            throw new IllegalStateException(buildProcessStartFailureMessage(ex), ex);
        } finally {
            if (imagePath != null) {
                try {
                    Files.deleteIfExists(imagePath);
                } catch (IOException ignored) {
                }
            }
        }
    }

    private void addOptionalArgument(List<String> command, String option, String value) {
        if (value == null || value.isBlank()) {
            return;
        }
        command.add(option);
        command.add(value);
    }

    private Path resolveScriptPath() throws IOException {
        if (configuredScriptPath != null && !configuredScriptPath.isBlank()) {
            Path configured = Path.of(configuredScriptPath);
            if (!Files.exists(configured)) {
                throw new IllegalStateException("Configured PaddleOCR script does not exist: " + configured
                        + ". Check app.ocr.paddle.script-path or PADDLE_OCR_SCRIPT_PATH.");
            }
            return configured;
        }
        Path existing = extractedScriptPath;
        if (existing != null && Files.exists(existing)) {
            return existing;
        }
        synchronized (this) {
            if (extractedScriptPath != null && Files.exists(extractedScriptPath)) {
                return extractedScriptPath;
            }
            ClassPathResource resource = new ClassPathResource(DEFAULT_SCRIPT_CLASSPATH);
            if (!resource.exists()) {
                throw new IllegalStateException("Bundled PaddleOCR runner is missing from classpath");
            }
            Path scriptPath = Files.createTempFile("paddle-ocr-runner-", ".py");
            try (InputStream inputStream = resource.getInputStream()) {
                Files.write(scriptPath, inputStream.readAllBytes());
            }
            scriptPath.toFile().setReadable(true);
            extractedScriptPath = scriptPath;
            return scriptPath;
        }
    }

    private void configureRuntimeEnvironment(ProcessBuilder processBuilder) throws IOException {
        Path resolvedCacheDir = Path.of(cacheHome == null || cacheHome.isBlank()
                ? System.getProperty("java.io.tmpdir") + "/teaching-agent-paddle-cache"
                : cacheHome);
        Path hfCacheDir = resolvedCacheDir.resolve("hf");
        Files.createDirectories(resolvedCacheDir);
        Files.createDirectories(hfCacheDir);

        processBuilder.environment().put("PADDLE_PDX_CACHE_HOME", resolvedCacheDir.toString());
        processBuilder.environment().put("PADDLE_PDX_DISABLE_MODEL_SOURCE_CHECK", Boolean.toString(disableModelSourceCheck));
        processBuilder.environment().put("HF_HOME", hfCacheDir.toString());
        processBuilder.environment().put("XDG_CACHE_HOME", resolvedCacheDir.toString());
    }

    String configuredPythonCommand() {
        return pythonCommand;
    }

    String configuredScriptReference() {
        return configuredScriptPath == null || configuredScriptPath.isBlank()
                ? "classpath:" + DEFAULT_SCRIPT_CLASSPATH
                : configuredScriptPath;
    }

    private List<Point> toPoints(List<ScriptPoint> coordinates) {
        if (coordinates == null || coordinates.isEmpty()) {
            return List.of();
        }
        List<Point> points = new ArrayList<>(coordinates.size());
        for (ScriptPoint coordinate : coordinates) {
            if (coordinate == null) {
                continue;
            }
            points.add(new Point(zeroIfNull(coordinate.x()), zeroIfNull(coordinate.y())));
        }
        return List.copyOf(points);
    }

    private int zeroIfNull(Integer value) {
        return value == null ? 0 : value;
    }

    private String normalizeProcessOutput(String output) {
        if (output == null || output.isBlank()) {
            return "unknown PaddleOCR error";
        }
        String singleLine = output.replace("\r", "").replace('\n', ' ').trim();
        return singleLine.length() <= 240 ? singleLine : singleLine.substring(0, 240);
    }

    private String buildProcessStartFailureMessage(IOException ex) {
        String message = ex.getMessage() == null ? "" : ex.getMessage();
        if (message.contains("No such file") || message.contains("error=2")) {
            return "Python command not found or not executable: " + pythonCommand
                    + ". Configure app.ocr.paddle.python-command or PADDLE_OCR_PYTHON_COMMAND.";
        }
        return "Failed to start PaddleOCR process with python command '" + pythonCommand + "': "
                + normalizeProcessOutput(message);
    }

    private String buildProcessFailureMessage(int exitCode, String stdout, String stderr) {
        String summary = normalizeProcessOutput(!stderr.isBlank() ? stderr : stdout);
        String lowerCase = summary.toLowerCase();
        if (lowerCase.contains("paddleocr python package is not available") || lowerCase.contains("no module named 'paddleocr'")) {
            return "paddleocr python package is not available in the selected Python environment. " + summary;
        }
        if (lowerCase.contains("paddlepaddle python package is not available") || lowerCase.contains("no module named 'paddle'")) {
            return "paddlepaddle python package is not available in the selected Python environment. " + summary;
        }
        if (lowerCase.contains("paddleocr initialization failed")) {
            return "PaddleOCR initialization failed. " + summary;
        }
        if (lowerCase.contains("model hoster") || lowerCase.contains("model download") || lowerCase.contains("download") || lowerCase.contains("model source")) {
            return "PaddleOCR model download failed or local model files are unavailable. " + summary;
        }
        if (summary.isBlank() || "unknown PaddleOCR error".equals(summary)) {
            return "PaddleOCR script execution failed with exit code " + exitCode + " and no diagnostic output.";
        }
        return "PaddleOCR script execution failed with exit code " + exitCode + ": " + summary;
    }

    private String safeExtension(String fileName) {
        if (fileName == null || fileName.isBlank() || !fileName.contains(".")) {
            return ".img";
        }
        String extension = fileName.substring(fileName.lastIndexOf('.')).toLowerCase();
        return extension.matches("\\.[a-z0-9]{1,8}") ? extension : ".img";
    }

    private record ScriptResult(String text, List<ScriptBlock> blocks) {
    }

    private record ScriptBlock(Integer blockIndex,
                               String text,
                               ScriptBoundingBox bbox,
                               List<ScriptPoint> coordinates,
                               Double confidence) {
    }

    private record ScriptBoundingBox(Integer x, Integer y, Integer width, Integer height) {
    }

    private record ScriptPoint(Integer x, Integer y) {
    }
}
