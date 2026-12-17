package com.frontline.tickets.dto;

/**
 * @param claimed   tickets held by confirmed claims; above capacity if capacity was cut after they were claimed
 * @param remaining tickets still on sale; never below zero
 */
public record AvailabilityResponse(Long ticketTypeId, int capacity, int claimed, int remaining) {
}
