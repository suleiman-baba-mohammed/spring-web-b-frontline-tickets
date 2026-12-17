package com.frontline.tickets.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ClaimRequest(
        @NotNull Long ticketTypeId,
        @Min(1) int quantity,
        @NotBlank @Size(max = 100) String buyerName) {
}
