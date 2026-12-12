package com.teachingagent.generation.service;

import com.teachingagent.fragment.entity.FragmentEntity;
import com.teachingagent.material.entity.MaterialEntity;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What a lesson may cite from its course library, following the report's chapter-filtered retrieval
 * ({@code ai-service/scripts/retrieve.py}):
 * <ul>
 *   <li><b>Pinned versions.</b> Materials that are versions of the same source (same title once version
 *       marks such as "v2", "(1)", "final" or a year are removed) keep only the newest upload; older
 *       versions are out of scope before anything is ranked.</li>
 *   <li><b>Chapter paths.</b> Every passage gets the path material title &gt; chapter &gt; section, from
 *       heading passages and from lines such as "Chapter 5", "5.2 Collisions" or "第五章".</li>
 *   <li><b>Bound chapters.</b> The lesson is bound to the path entries that name its topic (at least two
 *       topic terms, or the only one). Only passages under a bound entry may be cited. When no heading
 *       names the topic the whole pinned library stays in scope and a gap is reported.</li>
 *   <li><b>Evidence units.</b> Consecutive passages of one section that continue each other (a sentence
 *       cut between passages, a table, list or caption after its lead-in) form one unit, which is cited
 *       whole or not at all.</li>
 * </ul>
 */
final class CourseEvidenceScope {

    private static final int UNIT_MAX_PASSAGES = 4;
    private static final int UNIT_MAX_TOKENS = 900;
    private static final Pattern VERSION_MARKS = Pattern.compile(
            "(?i)\\b(v|ver|version|rev)\\s*\\d+(\\.\\d+)*\\b|\\(\\d+\\)|\\b(final|draft|copy|updated|new|old)\\b|\\b(19|20)\\d{2}\\b|[-_]+");
    private static final Pattern NAMED_HEADING = Pattern.compile(
            "(?i)^(chapter|ch\\.|part|unit|module|week|lecture|lesson|section|topic)\\s*\\d+\\b.*");
    private static final Pattern NUMBERED_HEADING = Pattern.compile("^(\\d+(?:\\.\\d+){0,3})\\.?\\s+\\p{L}.*");
    private static final Pattern CHINESE_HEADING = Pattern.compile("^第[一二三四五六七八九十百零〇\\d]+([章讲周部篇]|节).*");
    private static final Set<String> CONTINUATION_TYPES = Set.of("TABLE", "LIST", "SLIDE_NOTE");

    private final Map<String, List<String>> paths = new HashMap<>();
    private final Map<String, String> unitOf = new HashMap<>();
    private final Map<String, List<FragmentEntity>> units = new LinkedHashMap<>();
    private final Set<String> bound = new LinkedHashSet<>();
    private final List<String> gaps = new ArrayList<>();

    private CourseEvidenceScope() {
    }

    /** The scope of {@code library} (all materials and passages of a course library) for {@code topicTerms}. */
    static CourseEvidenceScope of(List<MaterialEntity> materials, List<FragmentEntity> library, List<String> topicTerms) {
        CourseEvidenceScope scope = new CourseEvidenceScope();
        Map<String, MaterialEntity> pinned = scope.pin(materials);
        Map<String, List<FragmentEntity>> byMaterial = new LinkedHashMap<>();
        for (FragmentEntity fragment : library) {
            if (pinned.containsKey(fragment.getMaterialId())) {
                byMaterial.computeIfAbsent(fragment.getMaterialId(), id -> new ArrayList<>()).add(fragment);
            }
        }
        byMaterial.forEach((materialId, passages) -> {
            passages.sort(Comparator.comparing(f -> f.getSequenceNo() == null ? 0 : f.getSequenceNo()));
            scope.index(sourceTitle(pinned.get(materialId)), passages);
        });
        scope.bind(topicTerms);
        return scope;
    }

    /** Whether the passage is in a pinned version and under a bound chapter. */
    boolean allows(FragmentEntity fragment) {
        List<String> path = paths.get(fragment.getId());
        return path != null && (bound.isEmpty() || path.stream().anyMatch(bound::contains));
    }

    /** The evidence unit of a passage, in document order; just the passage when it was not indexed. */
    List<FragmentEntity> unit(FragmentEntity fragment) {
        String key = unitOf.get(fragment.getId());
        return key == null ? List.of(fragment) : units.get(key);
    }

    /** The chapter path of a passage (material title first), or empty when it is out of scope. */
    List<String> path(FragmentEntity fragment) {
        return paths.getOrDefault(fragment.getId(), List.of());
    }

    Set<String> boundChapters() {
        return bound;
    }

    List<String> gaps() {
        return gaps;
    }

    /** Newest upload of every source; older versions are dropped with a gap note. */
    private Map<String, MaterialEntity> pin(List<MaterialEntity> materials) {
        Map<String, MaterialEntity> newest = new LinkedHashMap<>();
        for (MaterialEntity material : materials) {
            if (material.isDeleted()) {
                continue;
            }
            String source = sourceKey(material);
            MaterialEntity kept = newest.get(source);
            if (kept == null || created(material).isAfter(created(kept))) {
                if (kept != null) {
                    gaps.add("Skipped an older version of \"" + sourceTitle(kept) + "\".");
                }
                newest.put(source, material);
            } else {
                gaps.add("Skipped an older version of \"" + sourceTitle(material) + "\".");
            }
        }
        Map<String, MaterialEntity> byId = new LinkedHashMap<>();
        newest.values().forEach(material -> byId.put(material.getId(), material));
        return byId;
    }

    /** Chapter paths and evidence units of one material's passages, in document order. */
    private void index(String materialTitle, List<FragmentEntity> passages) {
        List<String[]> headings = new ArrayList<>(); // {level, title}
        int section = 0;
        String unitKey = null;
        FragmentEntity previous = null;
        int unitTokens = 0;
        for (FragmentEntity fragment : passages) {
            String text = text(fragment);
            Heading heading = heading(fragment, text);
            if (heading != null) {
                while (!headings.isEmpty() && Integer.parseInt(headings.get(headings.size() - 1)[0]) >= heading.level()) {
                    headings.remove(headings.size() - 1);
                }
                headings.add(new String[]{String.valueOf(heading.level()), heading.title()});
                section++;
            }
            List<String> path = new ArrayList<>();
            path.add(materialTitle);
            headings.forEach(entry -> path.add(entry[1]));
            paths.put(fragment.getId(), List.copyOf(path));

            int tokens = CourseLibrarySearch.estimateTokens(text);
            boolean joins = heading == null && unitKey != null && previous != null
                    && unitKey.startsWith(fragment.getMaterialId() + "#" + section + "#")
                    && units.get(unitKey).size() < UNIT_MAX_PASSAGES
                    && unitTokens + tokens <= UNIT_MAX_TOKENS
                    && continues(previous, fragment, text);
            if (!joins) {
                unitKey = fragment.getMaterialId() + "#" + section + "#" + fragment.getId();
                units.put(unitKey, new ArrayList<>());
                unitTokens = 0;
            }
            units.get(unitKey).add(fragment);
            unitOf.put(fragment.getId(), unitKey);
            unitTokens += tokens;
            previous = fragment;
        }
    }

    /** Binds the lesson to path entries naming its topic; without any, the whole pinned library stays open. */
    private void bind(List<String> topicTerms) {
        if (topicTerms.isEmpty()) {
            return;
        }
        int required = Math.min(2, topicTerms.size());
        Set<String> entries = new LinkedHashSet<>();
        paths.values().forEach(entries::addAll);
        for (String entry : entries) {
            String lower = entry.toLowerCase(Locale.ROOT);
            if (topicTerms.stream().filter(lower::contains).count() >= required) {
                bound.add(entry);
            }
        }
        if (bound.isEmpty() && !paths.isEmpty()) {
            gaps.add("No chapter heading names this topic; searched the whole course library.");
        }
    }

    private record Heading(int level, String title) {}

    /** A heading passage, or a passage whose first line is a chapter or section heading. */
    private static Heading heading(FragmentEntity fragment, String text) {
        String first = text.strip().lines().findFirst().orElse("").strip();
        if (first.isEmpty() || first.length() > 100) {
            return null;
        }
        boolean typed = "HEADING".equals(fragment.getFragmentType()) || "TITLE".equals(fragment.getFragmentType());
        if (fragment.getHeadingLevel() != null) {
            return new Heading(Math.max(1, fragment.getHeadingLevel()), first);
        }
        if (typed) {
            return new Heading(2, first);
        }
        if (first.endsWith(".") && first.length() > 40) {
            return null; // a sentence, not a heading
        }
        if (NAMED_HEADING.matcher(first).matches()) {
            return new Heading(first.toLowerCase(Locale.ROOT).startsWith("section") ? 2 : 1, first);
        }
        Matcher numbered = NUMBERED_HEADING.matcher(first);
        if (numbered.matches() && first.length() <= 80 && !first.contains(", ")) {
            return new Heading(numbered.group(1).split("\\.").length, first);
        }
        Matcher chinese = CHINESE_HEADING.matcher(first);
        if (chinese.matches()) {
            return new Heading("节".equals(chinese.group(1)) ? 2 : 1, first);
        }
        return null;
    }

    /** Whether {@code next} carries on from {@code previous}: a cut sentence, or a table/list after its lead-in. */
    private static boolean continues(FragmentEntity previous, FragmentEntity next, String nextText) {
        if (CONTINUATION_TYPES.contains(Objects.toString(next.getFragmentType(), ""))) {
            return true;
        }
        String before = text(previous).strip();
        if (before.endsWith(":") || before.endsWith("：")) {
            return true;
        }
        boolean cut = !before.isEmpty() && ".!?。！？)”\"".indexOf(before.charAt(before.length() - 1)) < 0;
        String after = nextText.strip();
        return cut || (!after.isEmpty() && Character.isLowerCase(after.charAt(0)));
    }

    private static String text(FragmentEntity fragment) {
        String snippet = Objects.toString(fragment.getSnippet(), "");
        String content = Objects.toString(fragment.getContentText(), "");
        return content.startsWith(snippet) ? content : (snippet + "\n" + content).trim();
    }

    private static String sourceTitle(MaterialEntity material) {
        String title = Objects.toString(material.getTitle(), "").isBlank()
                ? Objects.toString(material.getOriginalFileName(), "") : material.getTitle();
        return title.replaceFirst("\\.[A-Za-z0-9]{2,5}$", "").strip();
    }

    private static String sourceKey(MaterialEntity material) {
        return VERSION_MARKS.matcher(sourceTitle(material).toLowerCase(Locale.ROOT)).replaceAll(" ")
                .replaceAll("\\s+", " ").strip();
    }

    private static OffsetDateTime created(MaterialEntity material) {
        return material.getCreatedAt() == null ? OffsetDateTime.MIN : material.getCreatedAt();
    }
}
