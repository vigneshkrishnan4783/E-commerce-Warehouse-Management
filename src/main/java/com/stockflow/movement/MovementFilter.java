package com.stockflow.movement;

import java.time.Instant;

public record MovementFilter(
        Long warehouseId,
        Long productId,
        MovementType type,
        Instant fromInclusive,
        Instant toExclusive,
        Long cursor,
        int limit
) {
}
