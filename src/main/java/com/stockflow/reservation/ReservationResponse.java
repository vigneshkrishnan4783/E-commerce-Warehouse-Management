package com.stockflow.reservation;

import java.util.Comparator;
import java.util.List;

public record ReservationResponse(
        Long id,
        String warehouseCode,
        ReservationStatus status,
        List<ReservationItemResponse> items
) {

    public static ReservationResponse from(Reservation reservation) {
        List<ReservationItemResponse> itemResponses = reservation.getItems()
                .stream()
                .sorted(Comparator.comparing(item -> item.getProduct().getSku()))
                .map(item -> new ReservationItemResponse(item.getProduct().getSku(), item.getQuantity()))
                .toList();
        return new ReservationResponse(
                reservation.getId(),
                reservation.getWarehouse().getCode(),
                reservation.getStatus(),
                itemResponses
        );
    }
}
