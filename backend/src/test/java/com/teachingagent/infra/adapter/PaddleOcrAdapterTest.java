package com.teachingagent.infra.adapter;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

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
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PaddleOcrAdapterTest {

    static {
        System.setProperty("java.awt.headless", "true");
    }

    @TempDir
    Path tempDir;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @ParameterizedTest
    @CsvSource({
            "png,png,OCR-PNG",
            "jpg,jpg,OCR-JPG",
            "jpeg,jpg,OCR-JPEG"
    })
    void shouldRecognizeSupportedImageFormatsViaPaddleCliContract(String fileExtension,
                                                                  String imageFormat,
                                                                  String expectedText) throws Exception {
        Path scriptPath = createSuccessScript();
        PaddleOcrAdapter adapter = newAdapter("python3", scriptPath, tempDir.resolve("cache"), true);

        OcrAdapter.OcrResult result = adapter.recognize(createSampleImage(imageFormat), "lesson." + fileExtension);

        assertThat(result.text()).contains(expectedText).contains("BLOCK-2");
        assertThat(result.blocks()).hasSize(2);

        OcrAdapter.OcrBlock firstBlock = result.blocks().get(0);
        assertThat(firstBlock.blockIndex()).isEqualTo(1);
        assertThat(firstBlock.text()).isEqualTo(expectedText);
        assertThat(firstBlock.bbox()).isNotNull();
        assertThat(firstBlock.bbox().width()).isEqualTo(120);
        assertThat(firstBlock.bbox().height()).isEqualTo(24);
        assertThat(firstBlock.coordinates()).hasSize(4);
    }

    @Test
    void shouldExposeClearFailureWhenPaddleCliFails() throws Exception {
        Path scriptPath = tempDir.resolve("paddle-fail.py");
        Files.writeString(scriptPath, """
                import sys
                print("paddle runtime missing", file=sys.stderr)
                sys.exit(2)
                """, StandardCharsets.UTF_8);

        PaddleOcrAdapter adapter = newAdapter("python3", scriptPath, tempDir.resolve("cache"), true);

        assertThatThrownBy(() -> adapter.recognize(createSampleImage("png"), "lesson.png"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("PaddleOCR script execution failed")
                .hasMessageContaining("paddle runtime missing");
    }

    @Test
    void shouldExposeClearFailureWhenPythonCommandIsBlank() throws Exception {
        PaddleOcrAdapter adapter = newAdapter("   ", createSuccessScript(), tempDir.resolve("cache"), true);

        assertThatThrownBy(() -> adapter.recognize(createSampleImage("png"), "lesson.png"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("PADDLE_OCR_PYTHON_COMMAND")
                .hasMessageContaining("blank");
    }

    @Test
    void shouldExposeClearFailureWhenPythonCommandDoesNotExist() throws Exception {
        PaddleOcrAdapter adapter = newAdapter(
                "python-command-that-does-not-exist-for-paddle-ocr-test",
                createSuccessScript(),
                tempDir.resolve("cache"),
                true
        );

        assertThatThrownBy(() -> adapter.recognize(createSampleImage("png"), "lesson.png"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Python command not found or not executable")
                .hasMessageContaining("PADDLE_OCR_PYTHON_COMMAND");
    }

    @Test
    void shouldPassConfiguredEnvironmentVariablesToChildProcess() throws Exception {
        Path cacheHome = tempDir.resolve("paddle-cache");
        Path scriptPath = tempDir.resolve("paddle-env.py");
        Files.writeString(scriptPath, """
                import json
                import os

                cache_home = os.getenv("PADDLE_PDX_CACHE_HOME", "")
                disable_source_check = os.getenv("PADDLE_PDX_DISABLE_MODEL_SOURCE_CHECK", "")
                payload = {
                    "text": f"disable={disable_source_check}|cache={cache_home}",
                    "blocks": [
                        {
                            "blockIndex": 1,
                            "text": f"disable={disable_source_check}|cache={cache_home}",
                            "bbox": {"x": 1, "y": 2, "width": 3, "height": 4},
                            "coordinates": [
                                {"x": 1, "y": 2},
                                {"x": 4, "y": 2},
                                {"x": 4, "y": 6},
                                {"x": 1, "y": 6}
                            ],
                            "confidence": 1.0
                        }
                    ]
                }
                print(json.dumps(payload))
                """, StandardCharsets.UTF_8);

        PaddleOcrAdapter adapter = newAdapter("python3", scriptPath, cacheHome, false);

        OcrAdapter.OcrResult result = adapter.recognize(createSampleImage("png"), "lesson.png");

        assertThat(result.text()).contains("disable=false").contains("cache=" + cacheHome);
        assertThat(result.blocks()).hasSize(1);
        assertThat(result.blocks().get(0).text()).contains("disable=false").contains("cache=" + cacheHome);
        assertThat(Files.isDirectory(cacheHome)).isTrue();
        assertThat(Files.isDirectory(cacheHome.resolve("hf"))).isTrue();
    }

    private PaddleOcrAdapter newAdapter(String pythonCommand,
                                        Path scriptPath,
                                        Path cacheHome,
                                        boolean disableModelSourceCheck) {
        return new PaddleOcrAdapter(
                objectMapper,
                pythonCommand,
                scriptPath.toString(),
                "ch",
                true,
                "",
                "",
                "",
                cacheHome.toString(),
                disableModelSourceCheck,
                Duration.ofSeconds(5)
        );
    }

    private Path createSuccessScript() throws Exception {
        Path scriptPath = tempDir.resolve("paddle-success.py");
        Files.writeString(scriptPath, """
                import json
                import pathlib
                import sys

                suffix = pathlib.Path(sys.argv[1]).suffix.lower()
                mapping = {
                    ".png": "OCR-PNG",
                    ".jpg": "OCR-JPG",
                    ".jpeg": "OCR-JPEG",
                }
                text = mapping.get(suffix, "OCR-UNKNOWN")
                payload = {
                    "text": text + "\\nBLOCK-2",
                    "blocks": [
                        {
                            "blockIndex": 1,
                            "text": text,
                            "bbox": {"x": 10, "y": 20, "width": 120, "height": 24},
                            "coordinates": [
                                {"x": 10, "y": 20},
                                {"x": 130, "y": 20},
                                {"x": 130, "y": 44},
                                {"x": 10, "y": 44}
                            ],
                            "confidence": 0.99
                        },
                        {
                            "blockIndex": 2,
                            "text": "BLOCK-2",
                            "bbox": {"x": 12, "y": 60, "width": 88, "height": 22},
                            "coordinates": [
                                {"x": 12, "y": 60},
                                {"x": 100, "y": 60},
                                {"x": 100, "y": 82},
                                {"x": 12, "y": 82}
                            ],
                            "confidence": 0.95
                        }
                    ]
                }
                print(json.dumps(payload))
                """, StandardCharsets.UTF_8);
        return scriptPath;
    }

    private byte[] createSampleImage(String format) throws Exception {
        BufferedImage image = new BufferedImage(480, 160, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(Color.WHITE);
        graphics.fillRect(0, 0, image.getWidth(), image.getHeight());
        graphics.setColor(Color.BLACK);
        graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        graphics.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 28));
        graphics.drawString("JAVA OCR", 24, 60);
        graphics.drawString("BLOCK TWO", 24, 110);
        graphics.dispose();

        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        ImageIO.write(image, format, outputStream);
        return outputStream.toByteArray();
    }
}
