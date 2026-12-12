package com.teachingagent.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.ai.dto.AiCoursewareGenerateRequest;
import com.teachingagent.ai.dto.AiProjectSummary;
import com.teachingagent.ai.dto.AiSlideContentRequest;
import com.teachingagent.ai.dto.AiSlideContentResponse;
import com.teachingagent.ai.provider.AiProviderRouter;
import com.teachingagent.ai.service.SlideDeckGenerationService;
import com.teachingagent.ai.service.SlideDeckGenerationServiceAccess;
import com.teachingagent.ai.service.SlideProgressListener;
import com.teachingagent.ai.support.TestAiHttpServer;
import com.teachingagent.generation.pipeline.quality.GenerationMetrics;
import com.teachingagent.generation.renderer.pptmaster.PptMasterClient;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;

class SlideDeckGenerationServiceTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private final GenerationMetrics metrics = new GenerationMetrics(new SimpleMeterRegistry());

    private static final String PASS = "{\"passed\":true,\"issues\":[],\"svg\":\"<svg/>\"}";
    private static final String FAIL = "{\"passed\":false,\"issues\":[{\"severity\":\"error\",\"slot\":\"body\","
            + "\"message\":\"text overflows the body slot by 18%\"}],\"svg\":\"<svg/>\"}";

    private JsonNode outline() throws Exception {
        return mapper.readTree("""
                {"deckTitle":"Trees","slides":[
                  {"layout":"cover","title":"Trees","points":["Week 7"]},
                  {"layout":"content","title":"Rules","points":["a","b"]}]}
                """);
    }

    private AiCoursewareGenerateRequest request() {
        return new AiCoursewareGenerateRequest(null, null, null, null, List.of(), List.of(), List.of(), null);
    }

    private AiProviderRouter router(List<AiSlideContentRequest> calls) {
        AiProviderRouter router = Mockito.mock(AiProviderRouter.class);
        Mockito.when(router.generateSlideContent(any())).thenAnswer(inv -> {
            AiSlideContentRequest req = inv.getArgument(0);
            synchronized (calls) {
                calls.add(req);
            }
            var slide = mapper.createObjectNode();
            slide.put("layout", req.outlineSlide().path("layout").asText());
            slide.put("title", req.outlineSlide().path("title").asText());
            slide.putObject("slots").put("body", req.previousIssues() == null ? "long text" : "short");
            return new AiSlideContentResponse(true, slide, List.of(), null, null);
        });
        return router;
    }

    private PptMasterClient client(TestAiHttpServer server) {
        return new PptMasterClient(server.baseUrl(), "t", 1000, 2000, 10, 1000, "pptmaster", mapper);
    }

    @Test
    void refinesFailingSlideWithIssuesAndBuildsDeck() throws Exception {
        try (TestAiHttpServer server = new TestAiHttpServer()) {
            AtomicInteger checks = new AtomicInteger();
            server.stub("/v1/check", exchange -> {
                String body = TestAiHttpServer.body(exchange);
                checks.incrementAndGet();
                boolean failing = body.contains("\"layout\":\"content\"") && body.contains("long text");
                TestAiHttpServer.write(exchange, 200, failing ? FAIL : PASS);
            });
            List<AiSlideContentRequest> calls = new ArrayList<>();
            var service = new SlideDeckGenerationService(router(calls), client(server), metrics, mapper, 2, 2);
            List<String> warnings = new ArrayList<>();

            var deck = service.buildDeck(request(), outline(), warnings);

            assertThat(deck.path("template").asText()).isEqualTo("maynooth-light@1");
            assertThat(deck.path("slides")).hasSize(2);
            assertThat(deck.path("slides").get(1).path("index").asInt()).isEqualTo(2);
            assertThat(deck.path("slides").get(1).path("slots").path("body").asText()).isEqualTo("short");
            assertThat(checks.get()).isEqualTo(3);
            AiSlideContentRequest retry = calls.stream().filter(c -> c.previousIssues() != null).findFirst().orElseThrow();
            assertThat(retry.previousIssues().toString()).contains("overflows");
            assertThat(retry.previousSlide().path("slots").path("body").asText()).isEqualTo("long text");
            assertThat(warnings).anyMatch(w -> w.contains("slide 2: refined 1"));
        }
    }

    @Test
    void keepsASlideThatStillFailsAndMarksItInsteadOfFailingTheDeck() throws Exception {
        try (TestAiHttpServer server = new TestAiHttpServer()) {
            server.stub("/v1/check", exchange -> {
                String body = TestAiHttpServer.body(exchange);
                TestAiHttpServer.write(exchange, 200, body.contains("\"layout\":\"content\"") ? FAIL : PASS);
            });
            var service = new SlideDeckGenerationService(router(new ArrayList<>()), client(server), metrics, mapper, 2, 1);
            List<String> finished = Collections.synchronizedList(new ArrayList<>());
            List<String> warnings = new ArrayList<>();

            var deck = service.buildDeck(request(), outline(), warnings, listener(finished));

            assertThat(deck.path("slides")).hasSize(2);
            assertThat(deck.path("slides").get(0).has("needsFix")).isFalse();
            assertThat(deck.path("slides").get(1).path("needsFix").asBoolean()).isTrue();
            assertThat(deck.path("slides").get(1).path("slots").path("body").asText()).isEqualTo("short");
            assertThat(warnings).anyMatch(w -> w.contains("slide 2: needs fixing") && w.contains("overflows"));
            assertThat(finished).containsExactlyInAnyOrder("1:false:<svg/>", "2:true:<svg/>");
        }
    }

    @Test
    void usesAPlaceholderWhenTheModelGivesNothingUsable() throws Exception {
        var stubClient = new PptMasterClient("http://127.0.0.1:1", "", 200, 200, 10, 100, "stub", mapper);
        AiProviderRouter router = Mockito.mock(AiProviderRouter.class);
        Mockito.when(router.generateSlideContent(any())).thenAnswer(inv -> {
            AiSlideContentRequest req = inv.getArgument(0);
            if (req.outlineSlide().path("index").asInt() == 2) {
                return new AiSlideContentResponse(false, null, List.of(), "AI_OPENAI_COMPAT_INVALID_RESPONSE", "bad json");
            }
            var slide = mapper.createObjectNode().put("layout", "cover").put("title", "Trees");
            return new AiSlideContentResponse(true, slide, List.of(), null, null);
        });
        var service = new SlideDeckGenerationService(router, stubClient, metrics, mapper, 2, 2);

        var deck = service.buildDeck(request(), outline(), new ArrayList<>());

        JsonNode placeholder = deck.path("slides").get(1);
        assertThat(placeholder.path("needsFix").asBoolean()).isTrue();
        assertThat(placeholder.path("title").asText()).isEqualTo("Rules");
        assertThat(placeholder.toString()).contains("This slide needs rewriting");
    }

    @Test
    void writesTheSlidesOfAKeyPointInOrderWithTheEarlierOnes() throws Exception {
        var stubClient = new PptMasterClient("http://127.0.0.1:1", "", 200, 200, 10, 100, "stub", mapper);
        List<AiSlideContentRequest> calls = new ArrayList<>();
        var service = new SlideDeckGenerationService(router(calls), stubClient, metrics, mapper, 4, 2);
        JsonNode outline = mapper.readTree("""
                {"deckTitle":"DFA","slides":[
                  {"keyPoint":1,"layout":"cover","title":"DFA","points":["W5"]},
                  {"keyPoint":2,"layout":"content","title":"Example","points":["Step 1"]},
                  {"keyPoint":2,"layout":"content","title":"Example (cont.)","points":["Step 2"]},
                  {"keyPoint":2,"layout":"content","title":"Example (cont.)","points":["Step 3"]},
                  {"keyPoint":3,"layout":"closing","title":"Questions?","points":["Next"]}]}
                """);

        var deck = service.buildDeck(request(), outline, new ArrayList<>());

        assertThat(deck.path("slides")).hasSize(5);
        List<Integer> example = calls.stream().map(call -> call.outlineSlide().path("index").asInt())
                .filter(index -> index >= 2 && index <= 4).toList();
        assertThat(example).containsExactly(2, 3, 4);
        AiSlideContentRequest third = calls.stream()
                .filter(call -> call.outlineSlide().path("index").asInt() == 4).findFirst().orElseThrow();
        assertThat(third.earlierSlides()).hasSize(2);
        assertThat(third.earlierSlides().get(0).path("index").asInt()).isEqualTo(2);
        assertThat(calls.stream().filter(call -> call.outlineSlide().path("index").asInt() == 2)
                .findFirst().orElseThrow().earlierSlides()).isNull();
        assertThat(SlideDeckGenerationServiceAccess.groupSizes(outline.path("slides"))).containsExactly(1, 3, 1);
    }

    private static SlideProgressListener listener(List<String> finished) {
        return new SlideProgressListener() {
            @Override
            public void planned(JsonNode outlineSlides) {
            }

            @Override
            public void finished(JsonNode slide, String svg, boolean needsFix) {
                finished.add(slide.path("index").asInt() + ":" + needsFix + ":" + svg);
            }
        };
    }

    @Test
    void skipsRemoteCheckWhenPptmasterIsNotConfigured() throws Exception {
        var stubClient = new PptMasterClient("http://127.0.0.1:1", "", 200, 200, 10, 100, "stub", mapper);
        var service = new SlideDeckGenerationService(router(new ArrayList<>()), stubClient, metrics, mapper, 2, 2);

        var deck = service.buildDeck(request(), outline(), new ArrayList<>());

        assertThat(deck.path("slides")).hasSize(2);
    }

    @Test
    void retriesSlideOnceWhenModelCallFails() throws Exception {
        var stubClient = new PptMasterClient("http://127.0.0.1:1", "", 200, 200, 10, 100, "stub", mapper);
        AiProviderRouter router = Mockito.mock(AiProviderRouter.class);
        AtomicInteger calls = new AtomicInteger();
        Mockito.when(router.generateSlideContent(any())).thenAnswer(inv -> {
            AiSlideContentRequest req = inv.getArgument(0);
            if (req.outlineSlide().path("index").asInt() == 2 && calls.getAndIncrement() == 0) {
                return new AiSlideContentResponse(false, null, List.of(), "AI_OPENAI_COMPAT_INVALID_RESPONSE", "gateway glitch");
            }
            var slide = mapper.createObjectNode();
            slide.put("layout", req.outlineSlide().path("layout").asText());
            slide.put("title", req.outlineSlide().path("title").asText());
            return new AiSlideContentResponse(true, slide, List.of(), null, null);
        });
        var service = new SlideDeckGenerationService(router, stubClient, metrics, mapper, 2, 2);
        List<String> warnings = new ArrayList<>();

        var deck = service.buildDeck(request(), outline(), warnings);

        assertThat(deck.path("slides")).hasSize(2);
        assertThat(calls.get()).isEqualTo(2);
        assertThat(warnings).anyMatch(w -> w.contains("slide 2: model call retried"));
    }

    @Test
    void footerSkipsChineseProjectNamesBecauseTheTemplateIsEnglish() throws Exception {
        var stubClient = new PptMasterClient("http://127.0.0.1:1", "", 200, 200, 10, 100, "stub", mapper);
        var service = new SlideDeckGenerationService(router(new ArrayList<>()), stubClient, metrics, mapper, 2, 2);

        var chinese = new AiProjectSummary("p1", "数据结构备课", "计算机", null, null, null, null, List.of());
        var english = new AiProjectSummary("p2", "CS353FZ Data Structures", "Computer Science", null, null, null, null, List.of());
        var mixed = new AiProjectSummary("p3", "数据结构备课", "Computer Science", null, null, null, null, List.of());

        assertThat(service.buildDeck(requestFor(chinese), outline(), new ArrayList<>()).path("footer").asText())
                .isEqualTo("Trees");
        assertThat(service.buildDeck(requestFor(english), outline(), new ArrayList<>()).path("footer").asText())
                .isEqualTo("CS353FZ Data Structures");
        assertThat(service.buildDeck(requestFor(mixed), outline(), new ArrayList<>()).path("footer").asText())
                .isEqualTo("Computer Science");
    }

    private AiCoursewareGenerateRequest requestFor(AiProjectSummary project) {
        return new AiCoursewareGenerateRequest(project, null, null, null, List.of(), List.of(), List.of(), null);
    }
}
