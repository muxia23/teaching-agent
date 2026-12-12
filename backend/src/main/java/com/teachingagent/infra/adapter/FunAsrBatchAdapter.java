package com.teachingagent.infra.adapter;

import com.alibaba.dashscope.audio.asr.transcription.Transcription;
import com.alibaba.dashscope.audio.asr.transcription.TranscriptionParam;
import com.alibaba.dashscope.audio.asr.transcription.TranscriptionQueryParam;
import com.alibaba.dashscope.audio.asr.transcription.TranscriptionResult;
import com.alibaba.dashscope.audio.asr.transcription.TranscriptionTaskResult;
import com.alibaba.dashscope.utils.Constants;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.common.error.ErrorCode;
import com.teachingagent.common.exception.AppException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

@Component
@ConditionalOnProperty(name = "app.asr.provider", havingValue = "funasr")
public class FunAsrBatchAdapter implements FunAsrAdapter {

    private static final Logger log = LoggerFactory.getLogger(FunAsrBatchAdapter.class);
    private static final int SIGNED_URL_EXPIRE_SECONDS = 6 * 60 * 60;
    private static final Duration RESULT_FETCH_TIMEOUT = Duration.ofSeconds(30);

    private final ObjectStorageAdapter objectStorageAdapter;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final String apiKey;
    private final String appId;
    private final String model;
    private final String baseHttpUrl;

    public FunAsrBatchAdapter(ObjectStorageAdapter objectStorageAdapter,
                              ObjectMapper objectMapper,
                              @Value("${app.asr.api-key:}") String apiKey,
                              @Value("${app.asr.app-id:}") String appId,
                              @Value("${app.asr.model:fun-asr}") String model,
                              @Value("${app.asr.base-http-url:https://dashscope.aliyuncs.com/api/v1}") String baseHttpUrl) {
        this.objectStorageAdapter = objectStorageAdapter;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        this.apiKey = apiKey;
        this.appId = appId;
        this.model = model;
        this.baseHttpUrl = baseHttpUrl;
    }

    @Override
    public List<AsrSegment> transcribeWithSegments(byte[] audioBytes, AsrOptions options) {
        return transcribeWithSegments(audioBytes, null, options);
    }

    @Override
    public List<AsrSegment> transcribeWithSegments(byte[] audioBytes, String sourceReference, AsrOptions options) {
        ensureApiKeyConfigured();
        byte[] normalizedBytes = audioBytes == null ? new byte[0] : audioBytes.clone();
        if (normalizedBytes.length == 0) {
            throw new AppException(ErrorCode.VALIDATION_ERROR, "Fun-ASR 音频内容为空，无法发起离线转写");
        }

        AudioDescriptor descriptor = detectAudioDescriptor(sourceReference, normalizedBytes);
        String publicAudioUrl = resolvePublicAudioUrl(sourceReference, normalizedBytes, descriptor);
        AsrOptions normalizedOptions = options == null ? AsrOptions.defaults() : options;

        try {
            if (hasText(baseHttpUrl)) {
                Constants.baseHttpApiUrl = baseHttpUrl;
            }
            var builder = TranscriptionParam.builder()
                    .apiKey(apiKey)
                    .model(model)
                    .fileUrls(List.of(publicAudioUrl));

            String language = normalizeLanguage(normalizedOptions.language());
            if (language != null) {
                builder.parameter("language_hints", new String[]{language});
            }

            TranscriptionParam param = builder.build();
            Transcription transcription = new Transcription();
            TranscriptionResult submitted = transcription.asyncCall(param);
            TranscriptionResult completed = transcription.wait(
                    TranscriptionQueryParam.FromTranscriptionParam(param, submitted.getTaskId()));

            String taskStatus = String.valueOf(completed.getTaskStatus());
            if (!"SUCCEEDED".equalsIgnoreCase(taskStatus)) {
                throw new AppException(ErrorCode.SERVICE_UNAVAILABLE,
                        "Fun-ASR 任务执行失败: taskStatus=" + taskStatus + summarizeTaskFailure(completed));
            }

            List<TranscriptionTaskResult> results = completed.getResults();
            if (results == null || results.isEmpty()) {
                throw new AppException(ErrorCode.SERVICE_UNAVAILABLE, "Fun-ASR 未返回任何子任务结果");
            }

            TranscriptionTaskResult firstResult = results.get(0);
            String subtaskStatus = String.valueOf(firstResult.getSubTaskStatus());
            if (!"SUCCEEDED".equalsIgnoreCase(subtaskStatus)) {
                String detail = firstResult.getMessage();
                throw new AppException(ErrorCode.SERVICE_UNAVAILABLE,
                        "Fun-ASR 子任务失败: subtaskStatus=" + subtaskStatus
                                + (detail == null || detail.isBlank() ? "" : ", message=" + detail));
            }

            String transcriptionUrl = firstResult.getTranscriptionUrl();
            if (transcriptionUrl == null || transcriptionUrl.isBlank()) {
                throw new AppException(ErrorCode.SERVICE_UNAVAILABLE, "Fun-ASR 未返回识别结果下载地址");
            }

            JsonNode resultDocument = fetchResultDocument(transcriptionUrl);
            List<AsrSegment> segments = parseSegmentsFromDocument(resultDocument, normalizedOptions);
            log.info("Fun-ASR batch transcription succeeded: provider={}, model={}, appIdConfigured={}, audioBytes={}, segments={}",
                    provider(), model, hasText(appId), normalizedBytes.length, segments.size());
            return segments;
        } catch (AppException ex) {
            log.warn("Fun-ASR batch transcription failed: provider={}, model={}, reason={}",
                    provider(), model, ex.getMessage());
            throw ex;
        } catch (Exception ex) {
            log.warn("Fun-ASR batch transcription failed: provider={}, model={}, reason={}",
                    provider(), model, summarizeException(ex));
            throw new AppException(ErrorCode.SERVICE_UNAVAILABLE,
                    "Fun-ASR 远端调用失败: " + summarizeException(ex));
        }
    }

    @Override
    public String provider() {
        return "funasr";
    }

    static List<AsrSegment> parseSegmentsFromDocument(JsonNode document, AsrOptions options) {
        if (document == null || document.isMissingNode() || document.isNull()) {
            throw new AppException(ErrorCode.INTERNAL_ERROR, "Fun-ASR 响应解析失败: 识别结果为空");
        }

        AsrOptions normalizedOptions = options == null ? AsrOptions.defaults() : options;
        List<AsrSegment> segments = new ArrayList<>();
        JsonNode transcripts = document.path("transcripts");
        if (!transcripts.isArray()) {
            throw new AppException(ErrorCode.INTERNAL_ERROR, "Fun-ASR 响应解析失败: transcripts 字段缺失");
        }

        long fallbackStart = 0L;
        for (JsonNode transcript : transcripts) {
            JsonNode sentences = transcript.path("sentences");
            if (sentences.isArray() && !sentences.isEmpty()) {
                for (JsonNode sentence : sentences) {
                    String text = extractSentenceText(sentence, normalizedOptions.enablePunctuation());
                    if (!hasText(text)) {
                        continue;
                    }
                    long startMs = normalizedOptions.enableTimestamp() ? readLong(sentence, "begin_time", fallbackStart) : 0L;
                    long endMs = normalizedOptions.enableTimestamp()
                            ? readLong(sentence, "end_time", Math.max(startMs, fallbackStart))
                            : 0L;
                    if (endMs < startMs) {
                        endMs = startMs;
                    }
                    segments.add(new AsrSegment(text, startMs, endMs, extractConfidence(sentence), true));
                    fallbackStart = endMs;
                }
                continue;
            }

            String transcriptText = transcript.path("text").asText("");
            if (!hasText(transcriptText)) {
                continue;
            }
            long endMs = normalizedOptions.enableTimestamp()
                    ? readLong(transcript, "content_duration_in_milliseconds", fallbackStart)
                    : 0L;
            if (endMs < fallbackStart) {
                endMs = fallbackStart;
            }
            segments.add(new AsrSegment(transcriptText.trim(), normalizedOptions.enableTimestamp() ? fallbackStart : 0L,
                    normalizedOptions.enableTimestamp() ? endMs : 0L, extractConfidence(transcript), true));
            fallbackStart = endMs;
        }

        return segments;
    }

    private void ensureApiKeyConfigured() {
        if (!hasText(apiKey)) {
            throw new AppException(ErrorCode.SERVICE_UNAVAILABLE, "Fun-ASR API Key 缺失，请配置 ASR_API_KEY");
        }
    }

    private String resolvePublicAudioUrl(String sourceReference, byte[] audioBytes, AudioDescriptor descriptor) {
        if (hasText(sourceReference) && (sourceReference.startsWith("http://") || sourceReference.startsWith("https://"))) {
            return sourceReference;
        }

        if ("mock".equalsIgnoreCase(objectStorageAdapter.provider()) || "stub".equalsIgnoreCase(objectStorageAdapter.provider())) {
            throw new AppException(ErrorCode.SERVICE_UNAVAILABLE,
                    "Fun-ASR 真实模式需要可公网访问的音频 URL；当前对象存储 provider=" + objectStorageAdapter.provider());
        }

        if (hasText(sourceReference) && sourceReference.contains("://")) {
            ObjectStorageAdapter.SignedAccessLink signedAccessLink = objectStorageAdapter.signGetLink(
                    sourceReference, SIGNED_URL_EXPIRE_SECONDS);
            if (signedAccessLink != null && hasText(signedAccessLink.url())
                    && (signedAccessLink.url().startsWith("http://") || signedAccessLink.url().startsWith("https://"))) {
                return signedAccessLink.url();
            }
        }

        String fileName = preferredFileName(sourceReference, descriptor);
        ObjectStorageAdapter.StoredObject uploaded = objectStorageAdapter.upload(
                "transcription/funasr-input/" + UUID.randomUUID().toString().replace("-", "") + "/" + fileName,
                audioBytes,
                descriptor.mimeType()
        );
        ObjectStorageAdapter.SignedAccessLink signedAccessLink = objectStorageAdapter.signGetLink(
                uploaded.storagePath(), SIGNED_URL_EXPIRE_SECONDS);
        if (signedAccessLink == null || !hasText(signedAccessLink.url())) {
            throw new AppException(ErrorCode.SERVICE_UNAVAILABLE, "Fun-ASR 无法为音频生成公网访问地址");
        }
        return signedAccessLink.url();
    }

    private JsonNode fetchResultDocument(String transcriptionUrl) {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .GET()
                    .uri(new URI(transcriptionUrl))
                    .timeout(RESULT_FETCH_TIMEOUT)
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new AppException(ErrorCode.SERVICE_UNAVAILABLE,
                        "Fun-ASR 结果下载失败: HTTP " + response.statusCode());
            }
            return objectMapper.readTree(response.body());
        } catch (AppException ex) {
            throw ex;
        } catch (IOException | InterruptedException ex) {
            if (ex instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            throw new AppException(ErrorCode.SERVICE_UNAVAILABLE,
                    "Fun-ASR 结果下载失败: " + summarizeException(ex));
        } catch (URISyntaxException ex) {
            throw new AppException(ErrorCode.INTERNAL_ERROR,
                    "Fun-ASR 响应解析失败: transcriptionUrl 非法");
        }
    }

    private String summarizeTaskFailure(TranscriptionResult completed) {
        List<TranscriptionTaskResult> results = completed == null ? null : completed.getResults();
        if (results == null || results.isEmpty()) {
            return "";
        }
        TranscriptionTaskResult result = results.get(0);
        String message = result == null ? null : result.getMessage();
        return hasText(message) ? ", message=" + message : "";
    }

    private static String extractSentenceText(JsonNode sentence, boolean enablePunctuation) {
        if (sentence == null || sentence.isMissingNode() || sentence.isNull()) {
            return "";
        }

        JsonNode words = sentence.path("words");
        if (words.isArray() && !words.isEmpty()) {
            StringBuilder builder = new StringBuilder();
            for (JsonNode word : words) {
                builder.append(word.path("text").asText(""));
                if (enablePunctuation) {
                    builder.append(word.path("punctuation").asText(""));
                }
            }
            String fromWords = builder.toString().trim();
            if (hasText(fromWords)) {
                return fromWords;
            }
        }

        String text = sentence.path("text").asText("").trim();
        return enablePunctuation ? text : text;
    }

    private static double extractConfidence(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return Double.NaN;
        }
        JsonNode confidence = firstPresent(node, "confidence", "avg_confidence", "sentence_confidence");
        if (confidence != null && confidence.isNumber()) {
            return confidence.asDouble();
        }
        JsonNode words = node.path("words");
        if (words.isArray()) {
            double total = 0D;
            int count = 0;
            for (JsonNode word : words) {
                JsonNode wordConfidence = firstPresent(word, "confidence", "avg_confidence");
                if (wordConfidence != null && wordConfidence.isNumber()) {
                    total += wordConfidence.asDouble();
                    count++;
                }
            }
            if (count > 0) {
                return total / count;
            }
        }
        return Double.NaN;
    }

    private static JsonNode firstPresent(JsonNode node, String... fieldNames) {
        for (String fieldName : fieldNames) {
            JsonNode child = node.path(fieldName);
            if (!child.isMissingNode() && !child.isNull()) {
                return child;
            }
        }
        return null;
    }

    private static long readLong(JsonNode node, String fieldName, long fallback) {
        JsonNode child = node.path(fieldName);
        return child.isNumber() ? child.asLong() : fallback;
    }

    private AudioDescriptor detectAudioDescriptor(String sourceReference, byte[] audioBytes) {
        AudioDescriptor descriptorFromName = descriptorFromFileName(sourceReference);
        if (descriptorFromName != null) {
            return descriptorFromName;
        }
        if (startsWith(audioBytes, "RIFF") && indexOf(audioBytes, "WAVE") >= 0) {
            return new AudioDescriptor("wav", "audio/wav");
        }
        if (startsWith(audioBytes, "ID3")) {
            return new AudioDescriptor("mp3", "audio/mpeg");
        }
        if (startsWith(audioBytes, "fLaC")) {
            return new AudioDescriptor("flac", "audio/flac");
        }
        if (startsWith(audioBytes, "OggS")) {
            return new AudioDescriptor("ogg", "audio/ogg");
        }
        if (startsWith(audioBytes, "#!AMR")) {
            return new AudioDescriptor("amr", "audio/amr");
        }
        if (audioBytes.length > 7
                && audioBytes[4] == 'f' && audioBytes[5] == 't' && audioBytes[6] == 'y' && audioBytes[7] == 'p') {
            return new AudioDescriptor("m4a", "audio/mp4");
        }
        throw new AppException(ErrorCode.VALIDATION_ERROR, "Fun-ASR 暂无法识别该音频格式，请提供 WAV/MP3/FLAC/OGG/M4A/AMR 文件");
    }

    private AudioDescriptor descriptorFromFileName(String sourceReference) {
        if (!hasText(sourceReference)) {
            return null;
        }
        String normalized = sourceReference;
        try {
            if (sourceReference.startsWith("http://") || sourceReference.startsWith("https://")) {
                normalized = URI.create(sourceReference).getPath();
            }
        } catch (IllegalArgumentException ignored) {
            normalized = sourceReference;
        }
        int slashIndex = normalized.lastIndexOf('/');
        String fileName = slashIndex >= 0 ? normalized.substring(slashIndex + 1) : normalized;
        int dotIndex = fileName.lastIndexOf('.');
        if (dotIndex < 0 || dotIndex == fileName.length() - 1) {
            return null;
        }
        String extension = fileName.substring(dotIndex + 1).toLowerCase(Locale.ROOT);
        return switch (extension) {
            case "wav" -> new AudioDescriptor("wav", "audio/wav");
            case "mp3" -> new AudioDescriptor("mp3", "audio/mpeg");
            case "flac" -> new AudioDescriptor("flac", "audio/flac");
            case "ogg", "opus" -> new AudioDescriptor(extension, "audio/ogg");
            case "m4a", "mp4" -> new AudioDescriptor(extension, "audio/mp4");
            case "amr" -> new AudioDescriptor("amr", "audio/amr");
            case "aac" -> new AudioDescriptor("aac", "audio/aac");
            case "webm" -> new AudioDescriptor("webm", "audio/webm");
            default -> null;
        };
    }

    private String preferredFileName(String sourceReference, AudioDescriptor descriptor) {
        String sanitized = "audio-" + UUID.randomUUID().toString().replace("-", "");
        if (hasText(sourceReference)) {
            String candidate = sourceReference;
            int queryIndex = candidate.indexOf('?');
            if (queryIndex >= 0) {
                candidate = candidate.substring(0, queryIndex);
            }
            int slashIndex = candidate.lastIndexOf('/');
            candidate = slashIndex >= 0 ? candidate.substring(slashIndex + 1) : candidate;
            if (hasText(candidate)) {
                sanitized = candidate.replaceAll("[^A-Za-z0-9._-]", "-");
            }
        }
        if (!sanitized.contains(".")) {
            sanitized = sanitized + "." + descriptor.extension();
        }
        return sanitized;
    }

    private String normalizeLanguage(String language) {
        if (!hasText(language)) {
            return null;
        }
        String normalized = language.trim().toLowerCase(Locale.ROOT);
        return switch (normalized) {
            case "zh", "zh-cn", "zh_hans" -> "zh";
            case "en", "en-us", "en-gb" -> "en";
            case "ja", "jp", "ja-jp" -> "ja";
            default -> normalized;
        };
    }

    private static boolean startsWith(byte[] bytes, String prefix) {
        if (bytes == null || prefix == null || bytes.length < prefix.length()) {
            return false;
        }
        for (int i = 0; i < prefix.length(); i++) {
            if (bytes[i] != (byte) prefix.charAt(i)) {
                return false;
            }
        }
        return true;
    }

    private static int indexOf(byte[] bytes, String pattern) {
        if (bytes == null || pattern == null || bytes.length < pattern.length()) {
            return -1;
        }
        outer:
        for (int i = 0; i <= bytes.length - pattern.length(); i++) {
            for (int j = 0; j < pattern.length(); j++) {
                if (bytes[i + j] != (byte) pattern.charAt(j)) {
                    continue outer;
                }
            }
            return i;
        }
        return -1;
    }

    private static boolean hasText(String text) {
        return text != null && !text.isBlank();
    }

    private static String summarizeException(Exception ex) {
        String message = ex == null ? null : ex.getMessage();
        return hasText(message) ? message : Objects.toString(ex, "unknown");
    }

    record AudioDescriptor(String extension, String mimeType) {
    }
}
