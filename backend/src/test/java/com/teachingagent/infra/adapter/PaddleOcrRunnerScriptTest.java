package com.teachingagent.infra.adapter;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class PaddleOcrRunnerScriptTest {

    static {
        System.setProperty("java.awt.headless", "true");
    }

    @TempDir
    Path tempDir;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void shouldPreferPredictForPaddleOcr34StyleRuntimeAndEmitStableJson() throws Exception {
        Path pythonPathRoot = createPredictStylePaddleOcrModule();
        ExecutionResult result = runRunner(pythonPathRoot, createSampleImage("png"));

        assertThat(result.exitCode()).isEqualTo(0);
        assertThat(result.stderr()).isBlank();

        JsonNode payload = objectMapper.readTree(result.stdout());
        assertThat(payload.path("text").asText()).contains("JAVA OCR").contains("BLOCK TWO").contains("PADDLE TEST");
        assertThat(payload.path("blocks").isArray()).isTrue();
        assertThat(payload.path("blocks").size()).isEqualTo(3);
        assertThat(payload.path("blocks").get(0).path("blockIndex").asInt()).isEqualTo(1);
        assertThat(payload.path("blocks").get(0).path("text").asText()).isEqualTo("JAVA OCR");
        assertThat(payload.path("blocks").get(0).path("confidence").asDouble()).isEqualTo(0.99d);
        assertThat(payload.path("blocks").get(0).path("coordinates").size()).isEqualTo(4);
        assertThat(result.stdout()).doesNotContain("Please use predict instead");
    }

    @Test
    void shouldFallbackToLegacyOcrWhenPredictIsUnavailable() throws Exception {
        Path pythonPathRoot = createLegacyOcrOnlyPaddleOcrModule();
        ExecutionResult result = runRunner(pythonPathRoot, createSampleImage("png"));

        assertThat(result.exitCode()).isEqualTo(0);
        assertThat(result.stderr()).isBlank();

        JsonNode payload = objectMapper.readTree(result.stdout());
        assertThat(payload.path("text").asText()).isEqualTo("LEGACY OCR");
        assertThat(payload.path("blocks").size()).isEqualTo(1);
        assertThat(payload.path("blocks").get(0).path("text").asText()).isEqualTo("LEGACY OCR");
        assertThat(payload.path("blocks").get(0).path("confidence").asDouble()).isEqualTo(0.88d);
    }

    @Test
    void shouldNormalizeArrayLikeCoordinatesWithoutTruthValueFailure() throws Exception {
        Path pythonPathRoot = createArrayLikePaddleOcrModule();
        ExecutionResult result = runRunner(pythonPathRoot, createSampleImage("png"));

        assertThat(result.exitCode()).isEqualTo(0);
        assertThat(result.stderr()).isBlank();

        JsonNode payload = objectMapper.readTree(result.stdout());
        assertThat(payload.path("text").asText()).contains("ARRAY OCR").contains("SECOND LINE");
        assertThat(payload.path("blocks").size()).isEqualTo(2);
        assertThat(payload.path("blocks").get(0).path("coordinates").size()).isEqualTo(4);
        assertThat(payload.path("blocks").get(0).path("bbox").path("width").asInt()).isEqualTo(120);
    }

    private Path createPredictStylePaddleOcrModule() throws Exception {
        Path packageDir = tempDir.resolve("predict-runtime").resolve("paddleocr");
        Files.createDirectories(packageDir);
        Files.writeString(packageDir.resolve("__init__.py"), """
                class PaddleOCR:
                    def __init__(self, lang=None, show_log=None, **kwargs):
                        self.lang = lang
                        self.show_log = show_log
                        self.kwargs = kwargs

                    def predict(self, image_path, *, use_textline_orientation=None):
                        if use_textline_orientation is None:
                            raise RuntimeError("predict() expected use_textline_orientation")
                        return [{
                            "rec_texts": ["JAVA OCR", "BLOCK TWO", "PADDLE TEST"],
                            "rec_scores": [0.99, 0.98, 0.97],
                            "rec_polys": [
                                [[10, 20], [130, 20], [130, 44], [10, 44]],
                                [[12, 60], [100, 60], [100, 82], [12, 82]],
                                [[15, 100], [145, 100], [145, 124], [15, 124]]
                            ]
                        }]

                    def ocr(self, *args, **kwargs):
                        raise RuntimeError("legacy ocr() should not be used when predict() exists")
                """, StandardCharsets.UTF_8);
        return packageDir.getParent();
    }

    private Path createLegacyOcrOnlyPaddleOcrModule() throws Exception {
        Path packageDir = tempDir.resolve("legacy-runtime").resolve("paddleocr");
        Files.createDirectories(packageDir);
        Files.writeString(packageDir.resolve("__init__.py"), """
                class PaddleOCR:
                    def __init__(self, lang=None, show_log=None, use_angle_cls=None, **kwargs):
                        self.lang = lang
                        self.show_log = show_log
                        self.use_angle_cls = use_angle_cls
                        self.kwargs = kwargs

                    def ocr(self, image_path, cls=False):
                        return [[
                            [[[1, 2], [41, 2], [41, 18], [1, 18]], ("LEGACY OCR", 0.88)]
                        ]]
                """, StandardCharsets.UTF_8);
        return packageDir.getParent();
    }

    private Path createArrayLikePaddleOcrModule() throws Exception {
        Path packageDir = tempDir.resolve("array-runtime").resolve("paddleocr");
        Files.createDirectories(packageDir);
        Files.writeString(packageDir.resolve("__init__.py"), """
                class FakeNdArray:
                    def __init__(self, items):
                        self.items = items

                    def __iter__(self):
                        return iter(self.items)

                    def __len__(self):
                        return len(self.items)

                    def __getitem__(self, index):
                        return self.items[index]

                    def __bool__(self):
                        raise ValueError("The truth value of an array with more than one element is ambiguous.")

                class PaddleOCR:
                    def __init__(self, lang=None, show_log=None, **kwargs):
                        self.lang = lang
                        self.show_log = show_log
                        self.kwargs = kwargs

                    def predict(self, image_path, *, use_textline_orientation=None):
                        return [{
                            "rec_texts": FakeNdArray(["ARRAY OCR", "SECOND LINE"]),
                            "rec_scores": FakeNdArray([0.93, 0.91]),
                            "rec_polys": FakeNdArray([
                                FakeNdArray([[10, 20], [130, 20], [130, 44], [10, 44]]),
                                FakeNdArray([[15, 60], [110, 60], [110, 82], [15, 82]])
                            ])
                        }]
                """, StandardCharsets.UTF_8);
        return packageDir.getParent();
    }

    private ExecutionResult runRunner(Path pythonPathRoot, Path imagePath) throws Exception {
        Path scriptPath = Path.of("src/main/resources/scripts/paddle_ocr_runner.py").toAbsolutePath();
        ProcessBuilder processBuilder = new ProcessBuilder(
                "python3",
                scriptPath.toString(),
                imagePath.toString(),
                "--use-angle-cls",
                "true"
        );
        String existingPythonPath = processBuilder.environment().get("PYTHONPATH");
        String mergedPythonPath = pythonPathRoot.toString();
        if (existingPythonPath != null && !existingPythonPath.isBlank()) {
            mergedPythonPath = mergedPythonPath + System.getProperty("path.separator") + existingPythonPath;
        }
        processBuilder.environment().put("PYTHONPATH", mergedPythonPath);

        Process process = processBuilder.start();
        int exitCode = process.waitFor();
        String stdout = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
        String stderr = new String(process.getErrorStream().readAllBytes(), StandardCharsets.UTF_8).trim();
        return new ExecutionResult(exitCode, stdout, stderr);
    }

    private Path createSampleImage(String format) throws Exception {
        BufferedImage image = new BufferedImage(480, 180, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(Color.WHITE);
        graphics.fillRect(0, 0, image.getWidth(), image.getHeight());
        graphics.setColor(Color.BLACK);
        graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        graphics.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 28));
        graphics.drawString("JAVA OCR", 24, 50);
        graphics.drawString("BLOCK TWO", 24, 100);
        graphics.drawString("PADDLE TEST", 24, 150);
        graphics.dispose();

        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        ImageIO.write(image, format, outputStream);
        Path imagePath = tempDir.resolve("runner-test." + format);
        Files.write(imagePath, outputStream.toByteArray());
        return imagePath;
    }

    private record ExecutionResult(int exitCode, String stdout, String stderr) {
    }
}
