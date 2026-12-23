package com.stockflow.reservation;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;

public record CreateReservationRequest(
        @NotBlank(message = "Warehouse code is required")
        String warehouseCode,

        @NotEmpty(message = "At least one reservation item is required")
        List<@Valid ReservationItemRequest> items
) {
}
