package com.teachingagent.generation.pipeline.ir;

import java.util.List;

public class GameDesignIr {

    private String gameType;
    private String title;
    private List<GameItemIr> items;
    private GameSettingsIr settings;
    private String specJson;

    public String getGameType() {
        return gameType;
    }

    public void setGameType(String gameType) {
        this.gameType = gameType;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public List<GameItemIr> getItems() {
        return items;
    }

    public void setItems(List<GameItemIr> items) {
        this.items = items;
    }

    public GameSettingsIr getSettings() {
        return settings;
    }

    public void setSettings(GameSettingsIr settings) {
        this.settings = settings;
    }

    public String getSpecJson() {
        return specJson;
    }

    public void setSpecJson(String specJson) {
        this.specJson = specJson;
    }
}
