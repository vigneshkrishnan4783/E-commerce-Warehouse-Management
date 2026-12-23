package com.stockflow.movement;

import com.stockflow.catalog.Product;
import com.stockflow.warehouse.Warehouse;
import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Repository;

@Repository
public class MovementQueryRepository {

    private final EntityManager entityManager;

    public MovementQueryRepository(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    public List<MovementItemResponse> findMovements(MovementFilter filter, int maxResults) {
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<MovementItemResponse> query = cb.createQuery(MovementItemResponse.class);
        Root<InventoryMovement> root = query.from(InventoryMovement.class);
        Join<InventoryMovement, Warehouse> warehouse = root.join("warehouse");
        Join<InventoryMovement, Product> product = root.join("product");

        List<Predicate> predicates = new ArrayList<>();
        predicates.add(cb.equal(warehouse.get("id"), filter.warehouseId()));

        if (filter.productId() != null) {
            predicates.add(cb.equal(product.get("id"), filter.productId()));
        }
        if (filter.type() != null) {
            predicates.add(cb.equal(root.get("type"), filter.type()));
        }
        if (filter.fromInclusive() != null) {
            predicates.add(cb.greaterThanOrEqualTo(root.get("occurredAt"), filter.fromInclusive()));
        }
        if (filter.toExclusive() != null) {
            predicates.add(cb.lessThan(root.get("occurredAt"), filter.toExclusive()));
        }
        if (filter.cursor() != null) {
            predicates.add(cb.lessThan(root.get("id"), filter.cursor()));
        }

        query.select(cb.construct(
                        MovementItemResponse.class,
                        root.get("id"),
                        warehouse.get("code"),
                        product.get("sku"),
                        root.get("type"),
                        root.get("quantity"),
                        root.get("occurredAt")
                ))
                .where(predicates.toArray(Predicate[]::new))
                .orderBy(cb.desc(root.get("id")));

        return entityManager.createQuery(query)
                .setMaxResults(maxResults)
                .getResultList();
    }
}
