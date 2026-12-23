package com.wanxiang.engine.service.read;

import com.wanxiang.engine.service.state.SaveStateData;

import java.time.Instant;

/** 存档只读视图：固定字段与独立 data 快照，不暴露 JPA SaveState 实体。 */
public final class SaveStateView {

    private final String slot;
    private final int day;
    private final int hour;
    private final int minute;
    private final String locationId;
    private final String playerId;
    private final String chapter;
    private final Instant updatedAt;
    private final SaveStateData data;

    SaveStateView(String slot, int day, int hour, int minute, String locationId, String playerId,
                  String chapter, Instant updatedAt, SaveStateData data) {
        this.slot = slot;
        this.day = day;
        this.hour = hour;
        this.minute = minute;
        this.locationId = locationId;
        this.playerId = playerId;
        this.chapter = chapter;
        this.updatedAt = updatedAt;
        this.data = data;
    }

    public String slot() {
        return slot;
    }

    public int day() {
        return day;
    }

    public int hour() {
        return hour;
    }

    public int minute() {
        return minute;
    }

    public String locationId() {
        return locationId;
    }

    public String playerId() {
        return playerId;
    }

    public String chapter() {
        return chapter;
    }

    public Instant updatedAt() {
        return updatedAt;
    }

    public SaveStateData data() {
        return data;
    }

    public int turnNo() {
        return data.turnNo();
    }

    public int nodeOrd() {
        return data.nodeOrd();
    }

    public String activeArc() {
        return data.activeArc();
    }

    public String ending() {
        return data.ending();
    }
}
