package com.teachingagent.generation.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.course.SemesterCourseMapper;
import com.teachingagent.fragment.entity.FragmentEntity;
import com.teachingagent.fragment.repository.FragmentRepository;
import com.teachingagent.infra.adapter.ElasticsearchSearchAdapter;
import com.teachingagent.infra.adapter.SearchAdapter;
import com.teachingagent.material.entity.MaterialEntity;
import com.teachingagent.material.repository.MaterialRepository;
import com.teachingagent.ai.provider.EmbeddingProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Finds passages for a semester lesson in its course library (the materials shared by all 16 weeks).
 * The week topic is split into terms. A passage must contain at least two of them (or the only one),
 * so "Graph traversal: BFS and DFS" finds a passage on BFS in graphs without needing the whole topic,
 * while a tree passage that only mentions "traversal" is left out.
 *
 * <p>With an embedding model configured (Qwen3-Embedding-0.6B in the report), the matching passages are
 * then ordered by dense similarity to the lesson (topic, request and slide titles): the top
 * {@value #DENSE_TOP} by cosine, chosen with maximal marginal relevance (lambda {@value #MMR_LAMBDA}) so
 * near-duplicates give way to new evidence, within an evidence budget of {@value #EVIDENCE_TOKENS}
 * tokens. Without one, or when it fails, terms from the outline's slide titles decide the order.
 *
 * <p>Before any ranking the library is narrowed as in the report ({@link CourseEvidenceScope}): only the
 * newest version of each source, and only passages under the chapters that name the week's topic. A
 * picked passage brings its whole evidence unit (the passages that continue it), and a unit that does
 * not fit the budget or reaches outside the bound chapters is skipped rather than cut.
 */
@Component
public class CourseLibrarySearch {

    private static final Logger log = LoggerFactory.getLogger(CourseLibrarySearch.class);
    static final int MAX_PASSAGES = 8;
    static final int DENSE_TOP = 30;
    static final double MMR_LAMBDA = 0.5;
    static final int EVIDENCE_TOKENS = 3500;
    static final double MIN_SIMILARITY = 0.20;
    private static final int LIBRARY_MATERIALS = 500;
    private static final int EMBED_CHARS = 2000;
    private static final int CACHE_LIMIT = 5000;
    private static final int EMBED_BATCH = 32;
    private static final int MAX_TERMS = 12;
    private static final int CANDIDATES = 200;
    private static final Set<String> STOP_WORDS = Set.of(
            "and", "the", "for", "with", "from", "into", "onto", "that", "this", "these", "those", "are", "was",
            "were", "how", "why", "what", "when", "which", "who", "use", "using", "used", "its", "their", "your",
            "our", "about", "between", "over", "under", "via", "per", "can", "will", "not", "all", "any", "each",
            "one", "two", "part", "course", "unit", "chapter", "topic", "week", "lesson", "lecture", "introduction", "intro", "overview", "review",
            "summary", "recap", "basics", "agenda", "exercise", "exercises", "practice", "questions", "wrap", "key", "points", "learn", "learning", "students", "student", "class");

    private final SemesterCourseMapper courses;
    private final FragmentRepository fragments;
    private final SearchAdapter searchAdapter;
    private final ObjectMapper json;
    private final EmbeddingProvider embeddings;
    private final MaterialRepository materials;
    /** Passage vectors by fragment id and text hash: a passage is encoded once. */
    private final Map<String, float[]> vectors = new ConcurrentHashMap<>();

    public CourseLibrarySearch(SemesterCourseMapper courses, FragmentRepository fragments, SearchAdapter searchAdapter,
                        ObjectMapper json, EmbeddingProvider embeddings, MaterialRepository materials) {
        this.courses = courses;
        this.fragments = fragments;
        this.searchAdapter = searchAdapter;
        this.json = json;
        this.embeddings = embeddings;
        this.materials = materials;
    }

    /** The lesson's course library project, or null when the lesson is not in a course or has no library. */
    public String libraryProjectId(String lessonProjectId) {
        var library = courses.libraryForLesson(lessonProjectId);
        return library == null ? null : library.libraryProjectId();
    }

    /** Best-matching library passages for the lesson; empty when it has no course library. */
    public List<FragmentEntity> find(String lessonProjectId, String keyword) {
        var library = courses.libraryForLesson(lessonProjectId);
        if (library == null) {
            return List.of();
        }
        List<String> topicTerms = terms(library.topic() + " " + Objects.toString(keyword, ""));
        if (topicTerms.isEmpty()) {
            return List.of();
        }
        List<String> titles = outlineTitles(library.outlineJson());
        List<String> outlineTerms = terms(String.join(" ", titles)).stream()
                .filter(term -> !topicTerms.contains(term)).toList();
        String projectId = library.libraryProjectId();
        List<FragmentEntity> candidates;
        if (searchAdapter instanceof ElasticsearchSearchAdapter && searchAdapter.isHealthy()) {
            List<String> ids = searchAdapter.searchFragments(projectId, String.join(" ", topicTerms), null, null, null,
                            "DESC", CANDIDATES).stream().map(SearchAdapter.FragmentDocument::id).toList();
            Map<String, FragmentEntity> byId = fragments.findByIds(ids).stream()
                    .filter(fragment -> projectId.equals(fragment.getProjectId()))
                    .collect(Collectors.toMap(FragmentEntity::getId, Function.identity(), (left, right) -> left));
            candidates = ids.stream().map(byId::get).filter(Objects::nonNull).toList();
        } else {
            candidates = fragments.searchAnyTerm(projectId, topicTerms, CANDIDATES);
        }
        CourseEvidenceScope scope = scope(projectId, topicTerms);
        List<FragmentEntity> matching = matching(candidates, topicTerms, outlineTerms).stream()
                .filter(scope::allows).toList();
        List<String> gaps = new ArrayList<>(scope.gaps());
        List<FragmentEntity> picked = null;
        if (dense()) {
            String query = String.join("\n", library.topic(), Objects.toString(keyword, ""), String.join("; ", titles));
            try {
                picked = select(matching, query, scope, gaps);
            } catch (RuntimeException ex) {
                log.warn("Dense course search failed, using term order: {}", ex.getMessage());
            }
        }
        if (picked == null) {
            double[] order = new double[matching.size()];
            for (int i = 0; i < order.length; i++) {
                order[i] = -i;
            }
            picked = pickUnits(matching, order, null, scope, MMR_LAMBDA, MAX_PASSAGES, EVIDENCE_TOKENS, gaps);
        }
        log.info("Course search: bound chapters {}, {} passages picked; gaps: {}",
                scope.boundChapters(), picked.size(), new LinkedHashSet<>(gaps));
        return picked;
    }

    /** Pinned versions, chapter paths and evidence units of the library, for these topic terms. */
    private CourseEvidenceScope scope(String libraryProjectId, List<String> topicTerms) {
        List<MaterialEntity> library = materials.listByProject(libraryProjectId, null, null, null, "DESC", 1,
                LIBRARY_MATERIALS);
        List<FragmentEntity> passages = fragments.listByMaterialIds(library.stream().map(MaterialEntity::getId).toList());
        return CourseEvidenceScope.of(library, passages, topicTerms);
    }

    static List<FragmentEntity> rank(List<FragmentEntity> candidates, List<String> topicTerms, List<String> outlineTerms) {
        return matching(candidates, topicTerms, outlineTerms).stream().limit(MAX_PASSAGES).toList();
    }

    private boolean dense() {
        return embeddings != null && !"mock".equals(embeddings.provider()) && embeddings.configured();
    }

    /**
     * Dense ranking of the matching passages: the top {@link #DENSE_TOP} by cosine with at least
     * {@link #MIN_SIMILARITY}, then MMR over whole evidence units within the budget.
     */
    private List<FragmentEntity> select(List<FragmentEntity> matching, String query, CourseEvidenceScope scope,
                                        List<String> gaps) {
        if (matching.isEmpty()) {
            return matching;
        }
        List<String> missing = new ArrayList<>();
        List<String> keys = new ArrayList<>();
        for (FragmentEntity fragment : matching) {
            String key = fragment.getId() + ":" + text(fragment).hashCode();
            keys.add(key);
            if (!vectors.containsKey(key)) {
                missing.add(key);
            }
        }
        Map<String, FragmentEntity> byKey = new java.util.HashMap<>();
        for (int i = 0; i < matching.size(); i++) {
            byKey.put(keys.get(i), matching.get(i));
        }
        if (vectors.size() + missing.size() > CACHE_LIMIT) {
            vectors.clear();
            missing = new ArrayList<>(new LinkedHashSet<>(keys));
        }
        for (int from = 0; from < missing.size(); from += EMBED_BATCH) {
            List<String> batch = missing.subList(from, Math.min(from + EMBED_BATCH, missing.size()));
            List<List<Float>> encoded = embeddings.embed(
                    batch.stream().map(key -> truncate(text(byKey.get(key)), EMBED_CHARS)).toList());
            for (int i = 0; i < batch.size(); i++) {
                vectors.put(batch.get(i), unit(encoded.get(i)));
            }
        }
        float[] q = unit(embeddings.embed(query));
        List<float[]> passageVectors = keys.stream().map(vectors::get).toList();
        double[] relevance = new double[matching.size()];
        for (int i = 0; i < relevance.length; i++) {
            relevance[i] = dot(q, passageVectors.get(i));
        }
        List<Integer> top = new ArrayList<>();
        for (int i = 0; i < relevance.length; i++) {
            top.add(i);
        }
        top.sort(Comparator.comparingDouble((Integer i) -> -relevance[i]));
        top = top.subList(0, Math.min(DENSE_TOP, top.size())).stream()
                .filter(i -> relevance[i] >= MIN_SIMILARITY).toList();
        List<FragmentEntity> seeds = top.stream().map(matching::get).toList();
        double[] seedRelevance = top.stream().mapToDouble(i -> relevance[i]).toArray();
        List<float[]> seedVectors = top.stream().map(passageVectors::get).toList();
        log.info("Dense course search: {} matching passages, {} above similarity {}", matching.size(), seeds.size(),
                MIN_SIMILARITY);
        return pickUnits(seeds, seedRelevance, seedVectors, scope, MMR_LAMBDA, MAX_PASSAGES, EVIDENCE_TOKENS, gaps);
    }

    /**
     * Picks passages most relevant first; with {@code seedVectors}, by maximal marginal relevance
     * ({@code lambda*relevance - (1-lambda)*max similarity to the passages already picked}). Each pick
     * brings its whole evidence unit. A unit with a passage outside the scope, or one that would exceed
     * {@code budget} tokens, is skipped and noted in {@code gaps}; at most {@code maxSeeds} picks.
     */
    static List<FragmentEntity> pickUnits(List<FragmentEntity> seeds, double[] relevance, List<float[]> seedVectors,
                                          CourseEvidenceScope scope, double lambda, int maxSeeds, int budget,
                                          List<String> gaps) {
        List<Integer> pool = new ArrayList<>();
        for (int i = 0; i < seeds.size(); i++) {
            pool.add(i);
        }
        List<Integer> pickedSeeds = new ArrayList<>();
        Map<String, FragmentEntity> chosen = new java.util.LinkedHashMap<>();
        int used = 0;
        while (!pool.isEmpty() && pickedSeeds.size() < maxSeeds) {
            int best = -1;
            double bestScore = Double.NEGATIVE_INFINITY;
            for (int i : pool) {
                double score = relevance[i];
                if (seedVectors != null && !pickedSeeds.isEmpty()) {
                    double redundancy = 0;
                    for (int j : pickedSeeds) {
                        redundancy = Math.max(redundancy, dot(seedVectors.get(i), seedVectors.get(j)));
                    }
                    score = lambda * relevance[i] - (1 - lambda) * redundancy;
                }
                if (score > bestScore) {
                    bestScore = score;
                    best = i;
                }
            }
            pool.remove(Integer.valueOf(best));
            FragmentEntity seed = seeds.get(best);
            if (chosen.containsKey(seed.getId())) {
                continue;
            }
            List<FragmentEntity> unit = scope.unit(seed);
            if (!unit.stream().allMatch(scope::allows)) {
                gaps.add("Bound chapters omit part of an evidence unit.");
                continue;
            }
            int cost = unit.stream().filter(fragment -> !chosen.containsKey(fragment.getId()))
                    .mapToInt(fragment -> estimateTokens(text(fragment))).sum();
            if (used + cost > budget) {
                gaps.add("An intact evidence unit exceeds the remaining token budget.");
                continue;
            }
            unit.forEach(fragment -> chosen.putIfAbsent(fragment.getId(), fragment));
            used += cost;
            pickedSeeds.add(best);
        }
        return List.copyOf(chosen.values());
    }

    /**
     * Maximal marginal relevance over the {@code top} passages closest to {@code q}: the first pick is the
     * most relevant; each next one maximises {@code lambda*sim(q,c) - (1-lambda)*max sim(c, picked)}. A
     * passage that would exceed the token budget is skipped; the first pick is always kept.
     */
    static List<Integer> mmr(float[] q, List<float[]> passages, int[] tokens, double lambda, int top, int max,
                             int budget) {
        List<Integer> pool = new ArrayList<>();
        for (int i = 0; i < passages.size(); i++) {
            pool.add(i);
        }
        double[] relevance = new double[passages.size()];
        for (int i = 0; i < passages.size(); i++) {
            relevance[i] = dot(q, passages.get(i));
        }
        pool.sort(Comparator.comparingDouble((Integer i) -> -relevance[i]));
        pool = new ArrayList<>(pool.subList(0, Math.min(top, pool.size())));
        List<Integer> picked = new ArrayList<>();
        int used = 0;
        while (!pool.isEmpty() && picked.size() < max) {
            int best = -1;
            double bestScore = Double.NEGATIVE_INFINITY;
            for (int i : pool) {
                double redundancy = 0;
                for (int j : picked) {
                    redundancy = Math.max(redundancy, dot(passages.get(i), passages.get(j)));
                }
                double score = lambda * relevance[i] - (1 - lambda) * (picked.isEmpty() ? 0 : redundancy);
                if (score > bestScore) {
                    bestScore = score;
                    best = i;
                }
            }
            pool.remove(Integer.valueOf(best));
            if (!picked.isEmpty() && used + tokens[best] > budget) {
                continue;
            }
            picked.add(best);
            used += tokens[best];
        }
        return picked;
    }

    private static String text(FragmentEntity fragment) {
        String snippet = Objects.toString(fragment.getSnippet(), "");
        String content = Objects.toString(fragment.getContentText(), "");
        return content.startsWith(snippet) ? content : (snippet + "\n" + content).trim();
    }

    /** Rough token count: about four characters per token, one per CJK character. */
    static int estimateTokens(String text) {
        long cjk = text.codePoints().filter(cp -> Character.UnicodeScript.of(cp) == Character.UnicodeScript.HAN).count();
        return (int) (cjk + (text.length() - cjk) / 4) + 1;
    }

    private static String truncate(String text, int chars) {
        return text.length() <= chars ? text : text.substring(0, chars);
    }

    private static float[] unit(List<Float> values) {
        float[] vector = new float[values.size()];
        double norm = 0;
        for (int i = 0; i < vector.length; i++) {
            vector[i] = values.get(i);
            norm += vector[i] * vector[i];
        }
        norm = Math.sqrt(norm);
        if (norm > 0) {
            for (int i = 0; i < vector.length; i++) {
                vector[i] /= (float) norm;
            }
        }
        return vector;
    }

    private static double dot(float[] a, float[] b) {
        double sum = 0;
        for (int i = 0; i < Math.min(a.length, b.length); i++) {
            sum += a[i] * b[i];
        }
        return sum;
    }

    /** Passages with enough topic terms, by topic terms, then outline terms, then search order. */
    static List<FragmentEntity> matching(List<FragmentEntity> candidates, List<String> topicTerms, List<String> outlineTerms) {
        record Scored(FragmentEntity fragment, int topic, int outline, int order) {}
        int required = Math.min(2, topicTerms.size());
        List<Scored> scored = new ArrayList<>();
        for (int i = 0; i < candidates.size(); i++) {
            FragmentEntity fragment = candidates.get(i);
            String text = (Objects.toString(fragment.getSnippet(), "") + " "
                    + Objects.toString(fragment.getContentText(), "")).toLowerCase(Locale.ROOT);
            int topic = (int) topicTerms.stream().filter(text::contains).count();
            if (topic >= required) {
                scored.add(new Scored(fragment, topic, (int) outlineTerms.stream().filter(text::contains).count(), i));
            }
        }
        return scored.stream()
                .sorted(Comparator.comparingInt(Scored::topic).reversed()
                        .thenComparing(Comparator.comparingInt(Scored::outline).reversed())
                        .thenComparingInt(Scored::order))
                .map(Scored::fragment)
                .toList();
    }

    /**
     * Search terms of a topic: lower-case words of three or more letters that are not common words, in
     * order, without a plural "s". Chinese text has no spaces, so runs longer than four characters are
     * split into pairs.
     */
    static List<String> terms(String text) {
        Set<String> terms = new LinkedHashSet<>();
        for (String token : text.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}+#]+")) {
            if (token.isBlank()) {
                continue;
            }
            if (token.codePoints().anyMatch(cp -> Character.UnicodeScript.of(cp) == Character.UnicodeScript.HAN)) {
                if (token.codePointCount(0, token.length()) <= 4) {
                    terms.add(token);
                } else {
                    int[] points = token.codePoints().toArray();
                    for (int i = 0; i + 1 < points.length; i += 2) {
                        terms.add(new String(points, i, 2));
                    }
                }
            } else if ((token.length() >= 3 || token.matches("[a-z]\\d|c\\+\\+|c#|ai|ml|os")) && !STOP_WORDS.contains(token)) {
                // "tables" should match "hash table": drop a plural "s" so the shorter form is searched
                terms.add(token.length() > 4 && token.endsWith("s") && !token.matches(".*(ss|is|us)")
                        ? token.substring(0, token.length() - 1) : token);
            }
            if (terms.size() >= MAX_TERMS) {
                break;
            }
        }
        return List.copyOf(terms);
    }

    private List<String> outlineTitles(String outlineJson) {
        if (outlineJson == null) {
            return List.of();
        }
        try {
            JsonNode slides = json.readTree(outlineJson).path("slides");
            List<String> titles = new ArrayList<>();
            slides.forEach(slide -> titles.add(slide.path("title").asText("")));
            return titles;
        } catch (JsonProcessingException ex) {
            return List.of();
        }
    }
}
