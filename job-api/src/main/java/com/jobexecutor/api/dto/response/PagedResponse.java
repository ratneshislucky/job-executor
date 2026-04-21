package com.jobexecutor.api.dto.response;

import java.util.List;

public record PagedResponse<T>(
        List<T> items,
        int limit,
        boolean hasMore,
        String nextCursor
) {}
