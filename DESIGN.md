# Design: claiming tickets

Frontline Tickets needs a buyer to claim tickets for an event. The API must issue them,
refuse clearly when a ticket type is sold out, never issue a second claim when the same
request arrives twice, and keep every claim so a disputed purchase can be reconstructed.
This document fixes the resource model, URIs, verbs, status codes and the exact retry
behaviour before any code changes. The untouched starter is tagged `starter`.

## Decisions at a glance

| Decision | Chosen | Rejected alternative | Why |
| --- | --- | --- | --- |
| Resource name | `claims` | `purchases` | "Claim" is the business's word; no payment is taken, so "purchase" would mislead. |
| Where a claim is created and listed | Under its event: `/api/events/{eventId}/claims` | Under the ticket type (`/api/events/{eventId}/ticket-types/{id}/claims`) | That nests two levels deep and makes every claim URI long. One level matches the existing `/ticket-types`. |
| A claim's own address | `/api/claims/{claimId}` (read, cancel) | Only nested under the event | Claim ids are unique on their own, and a claim must stay readable after its event is deleted, or history is lost. |
| Changing a claim | No update and no delete; cancelling only marks the claim `CANCELLED` | `PUT` and `DELETE` on claims | Editing or deleting a claim destroys the history the brief requires. |
| Retry safety | Required `Idempotency-Key` header; the saved response is replayed | Natural key (buyer + ticket type); client-chosen id with `PUT` | A buyer may legitimately claim the same ticket type twice, so no natural key exists. A header fits a create (`POST`) without changing the URI design. |
| Missing key | 400 | Key optional | An optional key lets a retry without one issue a duplicate. |
| Key lifetime | 6 hours, removed by a scheduled job | 24 hours; removing on lookup | Real retries arrive within seconds or minutes. Removing on lookup would give a read method a side effect. |
| Concurrency | Reserve the key atomically, then lock the ticket type | One global lock; `AtomicInteger` on the count | A global lock makes claims on different ticket types wait for each other. An atomic count protects one number but not the key check, capacity check and save as one step. |
| Partial claims | All or nothing | Issue what is left | A buyer who asked for 3 and silently got 2 would dispute it. |
| Storage | In memory, like the starter | A database with `ON DELETE RESTRICT` | Restricting deletes would change the existing `DELETE` endpoint, and a database is a new dependency. |
| Error shape | The starter's `ApiError`, extended | `ProblemDetail` for new errors | One error shape for the whole API. Switching existing errors would break the existing tests. |

## Resource model

A claim keeps its own copy of everything needed to settle a dispute, because ticket types
and events can be changed (`PUT`) or deleted (`DELETE`) after the claim is made.

| Field | Meaning |
| --- | --- |
| `id` | Claim id, unique across all events |
| `eventId`, `eventName` | The event, and its name at the time of the claim |
| `ticketTypeId`, `ticketTypeName` | The ticket type, and its name at the time of the claim |
| `unitPrice`, `quantity`, `totalPrice` | Price per ticket at the time of the claim, number of tickets, and their product |
| `buyerName` | The buyer's name; no other buyer details are stored |
| `status` | `CONFIRMED` or `CANCELLED` |
| `claimedAt`, `cancelledAt` | When the claim was made, and when it was cancelled (`null` until then) |

Refused requests (400, 404, 409, 422) are not claims and are not stored.

## Endpoints

All existing endpoints stay exactly as they are. New endpoints:

| Method | Path | Success | Errors |
| --- | --- | --- | --- |
| POST | `/api/events/{eventId}/claims` | 201 + `Location: /api/claims/{id}` | 400, 404, 409, 422 |
| GET | `/api/events/{eventId}/claims` | 200, all claims for the event, cancelled included | 404 unknown event |
| GET | `/api/claims/{claimId}` | 200 | 404 unknown claim |
| POST | `/api/claims/{claimId}/cancellation` | 200, the cancelled claim | 404 unknown claim |
| GET | `/api/events/{eventId}/ticket-types/{id}/availability` | 200 | 404 unknown event or ticket type |

### Creating a claim

```http
POST /api/events/1/claims
Idempotency-Key: ama-claim-001
Content-Type: application/json

{ "ticketTypeId": 2, "quantity": 2, "buyerName": "Ama Mensah" }
```

The key here is kept short for readability; real clients send a freshly generated UUID.

| Field | Rule | When broken |
| --- | --- | --- |
| `Idempotency-Key` header | Present, not blank, at most 255 characters | 400 |
| `ticketTypeId` | Required; must belong to the event in the path | 400 if missing, 404 if not in this event |
| `quantity` | At least 1, at most `frontline.claims.max-quantity` (default 100) | 400 with field detail |
| `buyerName` | Not blank, at most 100 characters | 400 with field detail |

The maximum quantity is checked in the service, because annotation values are fixed at
compile time and cannot read configuration.

### Cancelling a claim

Cancelling sets `status` to `CANCELLED`, records `cancelledAt` and returns the tickets to
the ticket type. Cancelling an already cancelled claim changes nothing and returns the same
claim with 200, so it is safe to repeat and needs no `Idempotency-Key`. If the ticket type
was deleted meanwhile, the claim is still marked cancelled.

Cancellation is not in the brief. It is added deliberately because buyers change plans,
and without it a ticket that is no longer wanted can never be offered to someone else.

## Retry behaviour

A request is "the same" when its event id (from the path), `ticketTypeId`, `quantity` and
`buyerName` are all equal to the first request's.

| Situation | Response |
| --- | --- |
| New key | Processed normally; the response is saved under the key |
| Same key, same request, first one succeeded | The saved 201 is replayed: same body, same `Location`, no new claim |
| Same key, different request | 422; nothing is issued |
| Same key, first request still being processed | 409; the client should retry shortly |
| Same key, first request was refused with 404 or 409 | The key was released, so the request is processed as new |
| Key older than 6 hours | Already removed, so processed as new |
| Request fails validation (400) | The key is never reserved; nothing is saved |

Releasing the key after a 404 or 409 differs deliberately from the IETF idempotency draft,
which repeats the first answer. Nothing was issued, so retrying is safe, and if the
organiser raises the capacity the buyer's retry can succeed.

A replay returns the response as it was first sent. If the claim was cancelled since,
the replayed body still shows `CONFIRMED`; the `Location` header leads to its current state.

## Concurrency

A claim is several steps that must act as one: check the key, check what is left, save the
claim, save the response.

1. The key is reserved with one atomic `putIfAbsent`. Only one request can win it; any
   other request with that key gets the replay, 422 or 409 described above. The key is
   reserved before the event and ticket type are looked up, so a successful claim is still
   replayed even if its ticket type is deleted before the retry arrives.
2. The winner takes the lock for its ticket type. Inside the lock it reads the ticket
   type's current capacity, price and name, checks `claimed + quantity <= capacity`, saves
   the claim and updates the claimed count.
3. Cancellation takes the same lock, because it changes the claimed count.

Claims on different ticket types never wait for each other. Claimed counts are kept by the
claim side, so `TicketType` and its responses do not change.

## Sold out

When `claimed + quantity > capacity`, the claim is refused with 409:

```json
{
  "timestamp": "2026-12-19T18:05:12Z",
  "status": 409,
  "error": "Conflict",
  "message": "Only 1 ticket left for Early bird",
  "fields": {},
  "remaining": 1
}
```

`remaining` is a new optional field on `ApiError`, written only when it has a value, so
existing 400 and 404 bodies stay exactly as they are today. Remaining never goes below 0:
if an organiser cuts capacity below what is already claimed, existing claims are honoured
and every new claim is refused.

## Errors

New errors use the existing `ApiError` shape (`timestamp`, `status`, `error`, `message`,
`fields`).

| Status | When |
| --- | --- |
| 400 | Missing or invalid `Idempotency-Key`; invalid body, with one entry per field in `fields` |
| 404 | Unknown event, ticket type, or claim; ticket type from another event |
| 409 | Sold out (with `remaining`); same key still being processed |
| 422 | Same key reused with a different request |

No catch-all handler is added: errors the starter leaves to Spring, such as malformed
JSON, keep Spring's default response.

## Ticket tiers

A tier such as Standard or VIP has its own capacity and price, which is exactly what a
ticket type already has. Tiers become ticket types of the event, side by side. Because
claims point at a ticket type and capacity is checked per ticket type, adding tiers needs
no change to claims. If tiers ever nest inside ticket types, claims would point at
whichever level owns capacity and price; the claim logic itself stays the same.

## Improvement beyond the brief: availability

`GET /api/events/{eventId}/ticket-types/{id}/availability` returns:

```json
{ "ticketTypeId": 2, "capacity": 50, "claimed": 49, "remaining": 1 }
```

Business value: the website can show "1 left" or "Sold out" before a buyer tries, so fewer
claims end in a 409. Organisers also see when a capacity cut leaves more tickets claimed
than available (`claimed` above `capacity`, `remaining` 0).

## Configuration

| Property | Default | Meaning |
| --- | --- | --- |
| `frontline.claims.max-quantity` | `100` | Most tickets in one claim |
| `frontline.idempotency.ttl` | `6h` | How long a key is remembered |
| `frontline.idempotency.cleanup-interval` | `10m` | How often expired keys are removed |

Every property has a default, so the existing tests start the application unchanged.

## What must not change

- Every existing endpoint, DTO and response, including the `ApiError` 400 and 404 bodies.
- The existing tests, which must stay green and are not edited.
- The sample data: no events or ticket types are added, so new ids and counts stay the same.

## Limitations

- Everything is in memory: a restart forgets all claims and keys, as it already forgets
  events and ticket types.
- Locks and keys live inside one running copy of the application. Several copies behind a
  load balancer would need a shared database to enforce capacity and retry safety.
- Keys are global, so clients must generate unique values, such as UUIDs.
- A key can outlive its 6 hours by up to one cleanup interval. The only effect is a replay,
  which is safe.
- Lock objects for deleted ticket types stay in memory. They are a few bytes each and are
  never used again.
