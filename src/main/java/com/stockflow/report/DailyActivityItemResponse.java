package com.stockflow.report;

public record DailyActivityItemResponse(
        String sku,
        long received,
        long reserved,
        long released,
        long shipped
) {
}
