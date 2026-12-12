package com.teachingagent.fragment.dto;

import java.util.List;

public record FragmentAnchorVO(
        String anchorType,
        String locationLabel,
        Integer pageNumber,
        Integer slideNumber,
        List<String> headingPath,
        Integer paragraphIndex,
        Integer blockIndex,
        Long timestampStartMs,
        Long timestampEndMs
) {
}
