package com.frontline.tickets.service;

/**
 * What makes two claim requests "the same" for retry purposes. Being a record, equality
 * compares each field in turn, so no joined string can make different requests collide.
 *
 * @param buyerName already trimmed; letter case must match
 */
public record ClaimFingerprint(Long eventId, Long ticketTypeId, int quantity, String buyerName) {
}
