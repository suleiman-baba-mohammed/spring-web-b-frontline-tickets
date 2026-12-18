# Frontline Tickets: Events API

The Spring Boot API (Spring Boot 4.1, JDK 21) that Frontline Tickets' website uses to list
events and the ticket types on sale, now with **ticket claims**: a buyer claims tickets, the
API refuses clearly when a ticket type is sold out, never issues a claim twice when the same
request is retried, and keeps every claim so a disputed purchase can be reconstructed.
Data is held in memory.

| Document | What it holds |
| --- | --- |
| [DESIGN.md](DESIGN.md) | Resource model, URIs, status codes, retry behaviour, and each decision with the alternative it beat |
| [openapi.json](openapi.json) | The API contract, exported from the running application |
| [AI-USE-LOG.md](AI-USE-LOG.md) | How AI assistance was used, and the decisions I made |

The untouched starter is tagged `starter`, so it can be run beside this version:
`git checkout starter`.

## Running it

Needs JDK 21 and Maven.

```bash
mvn spring-boot:run      # starts the API on http://localhost:8080
mvn test                 # runs all 77 tests
```

The interactive API description is at `http://localhost:8080/swagger-ui.html`.

## Endpoints

The existing endpoints are unchanged:

| Method | Path | What it does |
| --- | --- | --- |
| GET | `/api/events` | List the events |
| GET | `/api/events/{id}` | Fetch one event |
| POST | `/api/events` | Add an event |
| PUT | `/api/events/{id}` | Change an event |
| DELETE | `/api/events/{id}` | Remove an event |
| GET | `/api/events/{eventId}/ticket-types` | List an event's ticket types |
| GET | `/api/events/{eventId}/ticket-types/{id}` | Fetch one ticket type |
| POST | `/api/events/{eventId}/ticket-types` | Add a ticket type |
| PUT | `/api/events/{eventId}/ticket-types/{id}` | Change a ticket type |
| DELETE | `/api/events/{eventId}/ticket-types/{id}` | Remove a ticket type |

New:

| Method | Path | What it does |
| --- | --- | --- |
| POST | `/api/events/{eventId}/claims` | Claim tickets; needs an `Idempotency-Key` header. 201 + `Location: /api/claims/{id}` |
| GET | `/api/events/{eventId}/claims` | List an event's claims, cancelled ones included |
| GET | `/api/claims` | List all claims; `?buyerName=` narrows them to one buyer |
| GET | `/api/claims/{claimId}` | Fetch one claim, even after its event is deleted |
| POST | `/api/claims/{claimId}/cancellation` | Cancel a claim, returning its tickets to sale |
| GET | `/api/events/{eventId}/ticket-types/{id}/availability` | Capacity, claimed and remaining tickets |

### Claiming, and retrying safely

```bash
curl -i -X POST http://localhost:8080/api/events/1/claims \
  -H "Content-Type: application/json" -H "Idempotency-Key: ama-claim-001" \
  -d '{"ticketTypeId":2,"quantity":2,"buyerName":"Ama Mensah"}'
```

The first call answers `201 Created`. Sending exactly the same request again with the same
key answers the same `201`, body and `Location`, plus `Idempotent-Replayed: true`, and no
second claim is made. Real clients send a fresh UUID as the key for each new claim.

| Response | When |
| --- | --- |
| 400 | Invalid body, missing or invalid `Idempotency-Key`, or more than 100 tickets; `fields` names each problem |
| 404 | Unknown event or claim |
| 409 `SOLD_OUT` | Not enough tickets left; `remaining` says how many are |
| 409 `REQUEST_IN_PROGRESS` | The same key is still being processed; retry shortly |
| 422 `TICKET_TYPE_NOT_IN_EVENT` | `ticketTypeId` is unknown or belongs to another event |
| 422 `IDEMPOTENCY_KEY_REUSED` | The key was already used for a different request |

Every error the API raises itself uses the starter's error body; 409 and 422 add a `code`
so a client can act without reading the message. [DESIGN.md](DESIGN.md#retry-behaviour) covers every retry case.

## Improvement beyond the brief: availability

`GET /api/events/{eventId}/ticket-types/{id}/availability` returns
`{"ticketTypeId":3,"capacity":5,"claimed":4,"remaining":1}`. The website can show "1 left"
or "Sold out" before a buyer tries, so fewer claims end in a 409. Organisers also see when a
capacity cut leaves more tickets claimed than available: after cutting the Conference pass
from 5 to 2 with 4 claimed, it shows `capacity` 2, `claimed` 4, `remaining` 0.

Cancellation is also beyond the brief; [DESIGN.md](DESIGN.md#cancelling-a-claim) explains
why it was added.

## Changes to the starter

No existing endpoint behaves differently, and the 12 existing tests in `EventApiTest` and
`TicketTypeApiTest` are unedited and pass (`git diff starter -- src/test` shows only new
files). Six existing source files were changed, each by adding to it:

| File | Change | Why |
| --- | --- | --- |
| `GlobalExceptionHandler` | `ApiError` gains `code` and `remaining`, written only when set; handlers for 409 and 422 | One error shape for the whole API; existing 400 and 404 bodies keep exactly the same fields |
| `TicketTypeService` | A package-private `findInEvent` that returns an `Optional` | Claims answer 422 for a ticket type named in the body; the existing endpoints still answer 404 |
| `EventService` | `find` is package-private instead of private | Claims look up the event the same way the existing endpoints do |
| `EventController`, `TicketTypeController` | OpenAPI annotations only | The spec claimed both `POST`s returned 200 and both `DELETE`s 200, and listed no errors; it now shows 201, 204, 400 and 404 |
| `application.properties` | Three new settings | Listed under Configuration in [DESIGN.md](DESIGN.md#configuration) |

## Tests

| Class | Tests | Covers |
| --- | --- | --- |
| `EventApiTest`, `TicketTypeApiTest` | 12 | The starter's tests, unchanged |
| `ClaimApiTest` | 15 | Creating and reading claims, the stored snapshot, 400, 404 and 422 |
| `ClaimCapacityTest` | 7 | The last ticket, sold out with `remaining`, all or nothing, the maximum quantity, a capacity cut |
| `ClaimRetryTest` | 11 | Replays, a reused key, key validation, keys released after a failure |
| `ClaimKeyReleaseTest` | 1 | An unexpected error while saving still releases the key |
| `ClaimInProgressTest` | 1 | A retry that arrives while the first request is saving gets 409 `REQUEST_IN_PROGRESS` |
| `ClaimCancellationTest` | 7 | Cancelling, cancelling twice, 404, history kept, replay after cancelling |
| `ClaimConcurrencyTest` | 4 | Races: buyers for the last seats, one key sent at once, cancels racing claims, one claim cancelled at once |
| `StuckKeyCleanupTest` | 5 | The scheduled clean-up, with fixed clocks instead of waiting |
| `ClaimAfterKeyTimeoutTest` | 1 | A request that hung past the timeout and wakes after its retry claimed replays that claim |
| `AvailabilityApiTest` | 8 | The numbers before and after claims, cancellation and a capacity cut; 404s |
| `OpenApiSpecTest` | 5 | The contract's status codes and error codes, and that `openapi.json` matches the code |

Expected values are worked out by hand from the sample data (the Conference pass of event 2
has 5 seats), and every test that changes data starts again from the sample data.

### Evidence that the race tests can fail

A concurrency test that passes whether or not the protection is there proves nothing, so
each protection was switched off and the matching test run three times:

| Protection switched off | Result, 3 runs out of 3 |
| --- | --- |
| The per-ticket-type lock on claiming | 20 buyers were issued 20 tickets for 5 seats (expected 5) |
| The atomic `putIfAbsent` that reserves a key | One request sent 20 times at once bought all 5 seats |
| The lock on cancelling | One claim was cancelled 20 times (expected once) |
| The key check inside the claim lock | A request that hung past the timeout made a second claim for its key |

With each protection back in place, every test passes. The cancel test slows the saving of a
cancellation by 50 ms on purpose: without that, the race was too narrow to hit and the test
passed even with the lock removed. Changing one word in `openapi.json` likewise makes
`OpenApiSpecTest` fail.

### What the tests do not cover

- **Coverage is not measured.** No coverage tool is in the build; adding one would be a new
  dependency. Every new endpoint, status code and error code has at least one test.
- **A real minute's wait.** The clean-up is tested with fixed clocks, and a hung request by
  pausing it just before the lock; no test waits a real minute. The scheduling itself is
  exercised only by the application starting with it switched on.
- **More than one running copy** of the application, and load beyond 25 threads.
- Malformed JSON keeps Spring's default response, as in the starter, and is not tested.

## Updating openapi.json

`OpenApiSpecTest` fails when the code's contract and `openapi.json` differ. After changing
an endpoint, start the application and export the spec again:

```bash
curl -s http://localhost:8080/v3/api-docs | python -m json.tool --indent 2 > openapi.json
```
