package com.teachingagent.generation.pipeline.ir;

import java.util.List;

public class AnimationDesignIr {

    private String animationType;
    private String title;
    private List<AnimationElementIr> elements;
    private AnimationSettingsIr settings;
    private String summary;
    private String autoplayClass;
    private String autoplayJs;

    public String getAnimationType() {
        return animationType;
    }

    public void setAnimationType(String animationType) {
        this.animationType = animationType;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public List<AnimationElementIr> getElements() {
        return elements;
    }

    public void setElements(List<AnimationElementIr> elements) {
        this.elements = elements;
    }

    public AnimationSettingsIr getSettings() {
        return settings;
    }

    public void setSettings(AnimationSettingsIr settings) {
        this.settings = settings;
    }

    public String getSummary() {
        return summary;
    }

    public void setSummary(String summary) {
        this.summary = summary;
    }

    public String getAutoplayClass() {
        return autoplayClass;
    }

    public void setAutoplayClass(String autoplayClass) {
        this.autoplayClass = autoplayClass;
    }

    public String getAutoplayJs() {
        return autoplayJs;
    }

    public void setAutoplayJs(String autoplayJs) {
        this.autoplayJs = autoplayJs;
    }
}
