package com.teachingagent.generation.service;

import com.teachingagent.fragment.entity.FragmentEntity;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CourseLibrarySearchTest {

    @Test
    void splitsATopicIntoSearchTermsWithoutCommonWords() {
        assertThat(CourseLibrarySearch.terms("Graphs: BFS and DFS — Week 9 review"))
                .containsExactly("graph", "bfs", "dfs");
        assertThat(CourseLibrarySearch.terms("Hash tables, C++ and Big-O"))
                .containsExactly("hash", "table", "c++", "big");
        assertThat(CourseLibrarySearch.terms("Algorithm analysis")).containsExactly("algorithm", "analysis");
    }

    @Test
    void splitsLongChineseRunsIntoPairs() {
        assertThat(CourseLibrarySearch.terms("图的遍历 广度优先搜索")).containsExactly("图的遍历", "广度", "优先", "搜索");
    }

    @Test
    void keepsPassagesWithTwoTopicTermsAndRanksByTopicThenOutline() {
        List<FragmentEntity> ranked = CourseLibrarySearch.rank(List.of(
                passage("tree-traversal", "In-order traversal of a binary tree visits keys in sorted order."),
                passage("bfs-graph", "BFS explores a graph level by level."),
                passage("all", "Compare BFS and DFS traversal on the same graph."),
                passage("bfs-queue", "BFS on a graph keeps a queue of the frontier.")),
                List.of("graph", "traversal", "bfs", "dfs"), List.of("queue"));

        assertThat(ranked).extracting(FragmentEntity::getId).containsExactly("all", "bfs-queue", "bfs-graph");
    }

    @Test
    void aOneWordTopicNeedsOnlyThatWord() {
        List<FragmentEntity> ranked = CourseLibrarySearch.rank(List.of(
                passage("hit", "Recursion calls the same method on a smaller input."),
                passage("miss", "A loop repeats a block.")), List.of("recursion"), List.of());

        assertThat(ranked).extracting(FragmentEntity::getId).containsExactly("hit");
    }

    @Test
    void mmrPrefersNewEvidenceOverANearDuplicate() {
        float[] q = {1, 0, 0};
        List<float[]> passages = List.of(
                unit(1, 0.10f, 0),     // most relevant
                unit(1, 0.12f, 0),     // almost the same passage again
                unit(0.8f, 0, 0.6f));  // a little less relevant, but new
        List<Integer> picked = CourseLibrarySearch.mmr(q, passages, new int[]{10, 10, 10}, 0.5, 30, 2, 3500);

        assertThat(picked).containsExactly(0, 2);
    }

    @Test
    void mmrSkipsPassagesOverTheEvidenceBudgetButAlwaysKeepsTheFirst() {
        float[] q = {1, 0};
        List<float[]> passages = List.of(unit(1, 0), unit(0.9f, 0.44f), unit(0.6f, 0.8f));
        List<Integer> picked = CourseLibrarySearch.mmr(q, passages, new int[]{4000, 3000, 100}, 0.5, 30, 8, 3500);

        assertThat(picked).containsExactly(0);
        assertThat(CourseLibrarySearch.mmr(q, passages, new int[]{1000, 3000, 100}, 0.5, 30, 8, 3500))
                .containsExactly(0, 2);
    }

    private static float[] unit(float... values) {
        double norm = 0;
        for (float value : values) {
            norm += value * value;
        }
        float[] vector = new float[values.length];
        for (int i = 0; i < values.length; i++) {
            vector[i] = (float) (values[i] / Math.sqrt(norm));
        }
        return vector;
    }

    private static FragmentEntity passage(String id, String text) {
        FragmentEntity fragment = new FragmentEntity();
        fragment.setId(id);
        fragment.setContentText(text);
        return fragment;
    }
}
