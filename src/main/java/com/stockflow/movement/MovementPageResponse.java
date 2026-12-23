package com.stockflow.movement;

import java.util.List;

public record MovementPageResponse(
        List<MovementItemResponse> items,
        Long nextCursor
) {
}
