package com.teachingagent.common.pagination;

public record PageInfo(int page, int pageSize, long total, int totalPages, boolean hasNext) {

    public static PageInfo of(int page, int pageSize, long total) {
        int pages = (int) Math.ceil(total * 1.0 / pageSize);
        return new PageInfo(page, pageSize, total, pages, page < pages);
    }
}
