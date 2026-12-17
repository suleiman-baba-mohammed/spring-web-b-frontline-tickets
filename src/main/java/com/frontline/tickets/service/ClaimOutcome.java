package com.frontline.tickets.service;

import com.frontline.tickets.dto.ClaimResponse;

/**
 * The result of a claim request: the claim, and whether it is a replay of an earlier
 * response rather than a claim made just now.
 */
public record ClaimOutcome(ClaimResponse claim, boolean replayed) {
}
