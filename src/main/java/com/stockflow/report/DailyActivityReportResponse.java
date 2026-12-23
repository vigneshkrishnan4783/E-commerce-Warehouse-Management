package com.stockflow.report;

import java.time.LocalDate;
import java.util.List;

public record DailyActivityReportResponse(
        String warehouseCode,
        LocalDate date,
        List<DailyActivityItemResponse> items,
        DailyActivityTotalsResponse totals
) {
}
