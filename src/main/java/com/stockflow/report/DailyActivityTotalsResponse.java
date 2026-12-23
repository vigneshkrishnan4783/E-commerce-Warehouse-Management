package com.stockflow.report;

public record DailyActivityTotalsResponse(
        long received,
        long reserved,
        long released,
        long shipped
) {
}
