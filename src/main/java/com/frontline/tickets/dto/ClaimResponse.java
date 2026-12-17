package com.frontline.tickets.dto;

import com.frontline.tickets.model.ClaimStatus;

import java.math.BigDecimal;
import java.time.Instant;

public record ClaimResponse(
        Long id,
        Long eventId,
        String eventName,
        Long ticketTypeId,
        String ticketTypeName,
        BigDecimal unitPrice,
        int quantity,
        BigDecimal totalPrice,
        String buyerName,
        ClaimStatus status,
        Instant claimedAt,
        Instant cancelledAt) {
}
