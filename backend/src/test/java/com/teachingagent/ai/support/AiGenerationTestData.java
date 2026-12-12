package com.teachingagent.ai.support;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.teachingagent.fragment.entity.FragmentEntity;
import com.teachingagent.generation.dto.GenerationInputContext;
import com.teachingagent.generation.dto.GenerationSelectionSummary;
import com.teachingagent.generation.entity.GenerationJobEntity;
import com.teachingagent.material.entity.MaterialEntity;
import com.teachingagent.project.entity.ProjectEntity;

import java.util.List;

public final class AiGenerationTestData {

    private AiGenerationTestData() {
    }

    public static GenerationInputContext coursewareContext(ObjectMapper objectMapper) throws Exception {
        return new GenerationInputContext(
                project(),
                job("SLIDE_DECK", "COURSEWARE", "古诗课件"),
                List.of(material()),
                List.of(fragment()),
                List.of(),
                objectMapper.readTree("{\"language\":\"zh-CN\",\"tone\":\"teaching\"}"),
                objectMapper.readTree("{\"slideCountHint\":\"6\"}"),
                new GenerationSelectionSummary(
                        List.of("mat_1"), List.of("frag_1"), List.of(), List.of(),
                        false, true, false, null, 1, 1, 0, 2, List.of(), "EXPLICIT_SELECTION", "ELASTICSEARCH"
                )
        );
    }

    public static GenerationInputContext gameContext(ObjectMapper objectMapper) throws Exception {
        return new GenerationInputContext(
                project(),
                job("GAME", "GAME", "古诗小游戏"),
                List.of(material()),
                List.of(fragment()),
                List.of(),
                objectMapper.readTree("{\"language\":\"zh-CN\",\"tone\":\"engaging\"}"),
                objectMapper.readTree("{\"extraInstructions\":\"生成适合课堂互动的选择题\"}"),
                new GenerationSelectionSummary(
                        List.of("mat_1"), List.of("frag_1"), List.of(), List.of(),
                        false, true, false, null, 1, 1, 0, 2, List.of(), "AI_AUTO", "ELASTICSEARCH"
                )
        );
    }

    public static GenerationInputContext animationContext(ObjectMapper objectMapper) throws Exception {
        return new GenerationInputContext(
                project(),
                job("ANIMATION", "ANIMATION", "古诗动画"),
                List.of(material()),
                List.of(fragment()),
                List.of(),
                objectMapper.readTree("{\"language\":\"zh-CN\",\"tone\":\"visual\"}"),
                objectMapper.readTree("{\"extraInstructions\":\"突出重点内容的入场动画\"}"),
                new GenerationSelectionSummary(
                        List.of("mat_1"), List.of("frag_1"), List.of(), List.of(),
                        false, true, false, null, 1, 1, 0, 2, List.of(), "AI_AUTO", "ELASTICSEARCH"
                )
        );
    }

    private static ProjectEntity project() {
        ProjectEntity project = new ProjectEntity();
        project.setId("proj_1");
        project.setName("古诗词导学");
        project.setSubject("语文");
        project.setGradeLevel("七年级");
        project.setSemester("上学期");
        project.setChapterTitle("古诗三首");
        project.setDescription("项目描述");
        project.setTags("[\"语文\",\"古诗\"]");
        return project;
    }

    private static GenerationJobEntity job(String jobType, String outputType, String title) {
        GenerationJobEntity job = new GenerationJobEntity();
        job.setId("gj_1");
        job.setJobType(jobType);
        job.setOutputType(outputType);
        job.setTitle(title);
        job.setStatus("PENDING");
        job.setCreatedBy("usr_1");
        return job;
    }

    private static MaterialEntity material() {
        MaterialEntity material = new MaterialEntity();
        material.setId("mat_1");
        material.setMaterialType("DOCUMENT");
        material.setTitle("教材节选");
        material.setFileName("lesson.pdf");
        material.setFileType("pdf");
        material.setMimeType("application/pdf");
        material.setLanguage("zh");
        material.setParseStatus("PARSED");
        material.setDescription("资料描述");
        material.setTags("教材,重点");
        material.setPageCount(12);
        return material;
    }

    private static FragmentEntity fragment() {
        FragmentEntity fragment = new FragmentEntity();
        fragment.setId("frag_1");
        fragment.setMaterialId("mat_1");
        fragment.setMaterialTitle("教材节选");
        fragment.setSourceType("DOCUMENT");
        fragment.setFragmentType("PARAGRAPH");
        fragment.setSequenceNo(1);
        fragment.setSnippet("通过意象赏析引导学生理解诗人的情感。");
        fragment.setContentSummary("意象赏析");
        fragment.setContentText("通过意象赏析引导学生理解诗人的情感。");
        fragment.setAnchorJson("{\"page\":2}");
        fragment.setLocationLabel("第2页");
        fragment.setPageNumber(2);
        fragment.setScore(0.95);
        return fragment;
    }
}
