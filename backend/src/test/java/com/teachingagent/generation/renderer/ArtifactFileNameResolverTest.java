package com.teachingagent.generation.renderer;

import com.teachingagent.generation.entity.GenerationJobEntity;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ArtifactFileNameResolverTest {

    @Test
    void shouldResolveCoursewareArtifactNameUsingPresentationSuffix() {
        assertThat(ArtifactFileNameResolver.resolveArtifactFileName(
                job("COURSEWARE", "红黑树课件生成任务", "{\"lessonTitle\":\"红黑树课件\"}"),
                "Red-Black Tree.pptx",
                ".pptx"
        )).isEqualTo("红黑树_slides.pptx");
    }

    @Test
    void shouldResolveGameAndAnimationArtifactNames() {
        assertThat(ArtifactFileNameResolver.resolveArtifactFileName(
                job("GAME", "红黑树游戏生成任务", "{\"lessonTitle\":\"红黑树\"}"),
                "game.html",
                ".html"
        )).isEqualTo("红黑树_game.html");

        assertThat(ArtifactFileNameResolver.resolveArtifactFileName(
                job("ANIMATION", "红黑树动画生成任务", "{\"lessonTitle\":\"红黑树\"}"),
                "animation.html",
                ".html"
        )).isEqualTo("红黑树_animation.html");
    }

    @Test
    void shouldFallbackToNormalizedJobTitleWhenLessonTitleIsMissing() {
        assertThat(ArtifactFileNameResolver.resolveArtifactFileName(
                job("COURSEWARE", "二叉树课件生成任务", null),
                "courseware.pptx",
                ".pptx"
        )).isEqualTo("二叉树_slides.pptx");
    }

    private GenerationJobEntity job(String outputType, String title, String contentProfile) {
        GenerationJobEntity job = new GenerationJobEntity();
        job.setOutputType(outputType);
        job.setTitle(title);
        job.setContentProfile(contentProfile);
        return job;
    }
}
