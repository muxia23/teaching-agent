package com.teachingagent.moodle.client;

public interface MoodleClient {

    boolean configured();

    MoodleCourse ensureCourse(String idNumber, String fullName);

    int uploadDraft(String fileName, byte[] content);

    /**
     * Puts a file in a course section. {@code key} identifies the lesson in the course: publishing again
     * with the same key replaces the earlier file. An empty {@code sectionName} keeps the section's name.
     */
    MoodleResource publishFile(long courseId, int section, String sectionName, String name, String key, int draftItemId);

    /**
     * Names course sections by number (plugin 1.2), creating any that are missing. A section the teacher
     * has already named in Moodle keeps its name.
     */
    void nameSections(long courseId, java.util.SortedMap<Integer, String> names);
}
