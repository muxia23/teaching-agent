package com.teachingagent.moodle.client;

import com.teachingagent.common.error.ErrorCode;
import com.teachingagent.common.exception.AppException;

public class UnconfiguredMoodleClient implements MoodleClient {

    public static final String MESSAGE = "Moodle is not connected.";

    @Override
    public boolean configured() {
        return false;
    }

    @Override
    public MoodleCourse ensureCourse(String idNumber, String fullName) {
        throw notConnected();
    }

    @Override
    public int uploadDraft(String fileName, byte[] content) {
        throw notConnected();
    }

    @Override
    public MoodleResource publishFile(long courseId, int section, String sectionName, String name, String key,
                                      int draftItemId) {
        throw notConnected();
    }

    @Override
    public void nameSections(long courseId, java.util.SortedMap<Integer, String> names) {
        throw notConnected();
    }

    private AppException notConnected() {
        return new AppException(ErrorCode.SERVICE_UNAVAILABLE, MESSAGE);
    }
}
