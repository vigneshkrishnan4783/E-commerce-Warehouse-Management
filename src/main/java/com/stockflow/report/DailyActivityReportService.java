package com.stockflow.report;

import com.stockflow.common.error.InvalidRequestException;
import com.stockflow.common.error.ResourceNotFoundException;
import com.stockflow.warehouse.Warehouse;
import com.stockflow.warehouse.WarehouseRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DailyActivityReportService {

    private static final ZoneId REPORT_ZONE = ZoneId.of("Asia/Kolkata");

    private final WarehouseRepository warehouseRepository;
    private final DailyActivityReportRepository reportRepository;

    public DailyActivityReportService(
            WarehouseRepository warehouseRepository,
            DailyActivityReportRepository reportRepository
    ) {
        this.warehouseRepository = warehouseRepository;
        this.reportRepository = reportRepository;
    }

    @Transactional(readOnly = true)
    public DailyActivityReportResponse getDailyActivity(String warehouseCode, LocalDate date) {
        if (warehouseCode == null || warehouseCode.isBlank()) {
            throw new InvalidRequestException("INVALID_WAREHOUSE_CODE", "warehouseCode must not be blank");
        }

        Warehouse warehouse = warehouseRepository.findByCode(warehouseCode)
                .orElseThrow(() -> new ResourceNotFoundException("WAREHOUSE_NOT_FOUND", "Unknown warehouse code: " + warehouseCode));

        Instant startInclusive = date.atStartOfDay(REPORT_ZONE).toInstant();
        Instant endExclusive = date.plusDays(1).atStartOfDay(REPORT_ZONE).toInstant();

        List<SkuMovementTotal> rows = reportRepository.aggregateBySkuAndType(
                warehouse.getId(),
                startInclusive,
                endExclusive
        );

        Map<String, SkuAccumulator> bySku = new TreeMap<>();
        for (SkuMovementTotal row : rows) {
            SkuAccumulator accumulator = bySku.computeIfAbsent(row.sku(), ignored -> new SkuAccumulator());
            switch (row.type()) {
                case RECEIVED -> accumulator.received += row.totalQuantity();
                case RESERVED -> accumulator.reserved += row.totalQuantity();
                case RELEASED -> accumulator.released += row.totalQuantity();
                case SHIPPED -> accumulator.shipped += row.totalQuantity();
            }
        }

        List<DailyActivityItemResponse> items = new ArrayList<>(bySku.size());
        long totalReceived = 0;
        long totalReserved = 0;
        long totalReleased = 0;
        long totalShipped = 0;

        for (Map.Entry<String, SkuAccumulator> entry : bySku.entrySet()) {
            SkuAccumulator acc = entry.getValue();
            items.add(new DailyActivityItemResponse(
                    entry.getKey(),
                    acc.received,
                    acc.reserved,
                    acc.released,
                    acc.shipped
            ));
            totalReceived += acc.received;
            totalReserved += acc.reserved;
            totalReleased += acc.released;
            totalShipped += acc.shipped;
        }

        return new DailyActivityReportResponse(
                warehouse.getCode(),
                date,
                List.copyOf(items),
                new DailyActivityTotalsResponse(totalReceived, totalReserved, totalReleased, totalShipped)
        );
    }

    private static final class SkuAccumulator {
        private long received;
        private long reserved;
        private long released;
        private long shipped;
    }
}
