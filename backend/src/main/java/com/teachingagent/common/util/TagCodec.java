package com.teachingagent.common.util;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

public final class TagCodec {

    private TagCodec() {
    }

    public static String encode(List<String> tags) {
        if (tags == null || tags.isEmpty()) {
            return "";
        }
        return tags.stream().map(String::trim).filter(s -> !s.isBlank()).collect(Collectors.joining(","));
    }

    public static List<String> decode(String tags) {
        if (tags == null || tags.isBlank()) {
            return List.of();
        }
        return Arrays.stream(tags.split(",")).map(String::trim).filter(s -> !s.isBlank()).toList();
    }
}
