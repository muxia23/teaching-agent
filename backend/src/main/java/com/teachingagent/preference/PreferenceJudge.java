package com.teachingagent.preference;

import java.util.List;

/** Decides whether a teacher's words show a lasting design preference. It never saves anything. */
public interface PreferenceJudge {

    /** One item the teacher already has: a saved preference ("pref_…") or an open candidate ("cand_…"). */
    record Known(String id, String statement, String scope) {}

    /** The model's answer; fields may be missing or wrong and are checked by {@link PreferenceService}. */
    record Verdict(boolean isPreference, boolean lasting, String confidence, String category, String statement,
                   String relation, String relatedId) {}

    /** @return the verdict, or null when the judge model is off, unreachable or answered badly. */
    Verdict judge(String source, String text, List<Known> known);
}
