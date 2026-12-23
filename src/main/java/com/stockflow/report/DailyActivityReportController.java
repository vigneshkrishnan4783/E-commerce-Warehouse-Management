package com.stockflow.report;

import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/reports")
public class DailyActivityReportController {

    private final DailyActivityReportService reportService;

    public DailyActivityReportController(DailyActivityReportService reportService) {
        this.reportService = reportService;
    }

    @GetMapping("/daily-activity")
    public DailyActivityReportResponse getDailyActivity(
            @RequestParam String warehouseCode,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date
    ) {
        return reportService.getDailyActivity(warehouseCode, date);
    }
}
