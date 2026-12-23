package com.stockflow.reservation;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

@Component
public class ReservationRequestHasher {

    public String hash(CreateReservationRequest request) {
        String normalizedWarehouse = request.warehouseCode().trim();
        String normalizedItems = request.items()
                .stream()
                .sorted(Comparator.comparing(ReservationItemRequest::sku))
                .map(item -> item.sku() + ":" + item.quantity())
                .collect(Collectors.joining(";"));
        String canonicalPayload = normalizedWarehouse + "|" + normalizedItems;

        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashBytes = digest.digest(canonicalPayload.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashBytes);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", ex);
        }
    }
}
