package com.stockflow.report;

import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Repository;

@Repository
public class DailyActivityReportRepository {

    private final EntityManager entityManager;

    public DailyActivityReportRepository(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    public List<SkuMovementTotal> aggregateBySkuAndType(
            Long warehouseId,
            Instant startInclusive,
            Instant endExclusive
    ) {
        return entityManager.createQuery(
                        """
                        SELECT new com.stockflow.report.SkuMovementTotal(p.sku, m.type, SUM(m.quantity))
                        FROM InventoryMovement m
                        JOIN m.product p
                        WHERE m.warehouse.id = :warehouseId
                          AND m.occurredAt >= :startInclusive
                          AND m.occurredAt < :endExclusive
                        GROUP BY p.sku, m.type
                        ORDER BY p.sku ASC
                        """,
                        SkuMovementTotal.class
                )
                .setParameter("warehouseId", warehouseId)
                .setParameter("startInclusive", startInclusive)
                .setParameter("endExclusive", endExclusive)
                .getResultList();
    }
}
