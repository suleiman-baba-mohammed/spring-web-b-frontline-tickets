package com.frontline.tickets.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ClaimRequest(
        @NotNull Long ticketTypeId,
        // Integer, not int: a missing quantity is then reported as missing, not as less than 1.
        @NotNull @Min(1) Integer quantity,
        @NotBlank @Size(max = 100) String buyerName) {
}
