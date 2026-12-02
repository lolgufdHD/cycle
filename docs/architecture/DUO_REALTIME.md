# Duo realtime updates

How a change on the tracker's phone reaches the partner, and the server
endpoint the fast path still needs.

## What the app does

**Tracker.** Every local change that the projection depends on publishes it
straight away with `PUT /v1/duo/payload`: a pill marked taken (in the app or
from the reminder notification), a saved entry, a cycle added, moved, deleted
or excluded, and a sharing toggle. Publishes run one at a time, so an older
projection never lands after a newer one.

**Partner, app open.** `DuoLiveUpdates` runs while the app is in the
foreground:

1. It opens `GET /v1/duo/events` (below). Each event triggers one
   `GET /v1/duo/view`, which is applied like a Duo tab refresh: widget cache,
   shared journal, pill alerts, and the open Duo screen.
2. If the server answers 404, 405 or 501, or not with `text/event-stream`, the
   app polls `GET /v1/duo/view` every 15 seconds and tries the stream again
   after 10 minutes. A dropped stream is retried within about 20 seconds,
   with polling in between.

**Partner, app closed.** A periodic worker fetches the view every 15 minutes,
the shortest interval Android's WorkManager allows. Pill-taken alerts
therefore arrive within about 15 minutes in the background. Faster background
delivery would need a push service; Firebase is ruled out (no Play Services).

## Server endpoint to add (folicular)

The vendored contract does not have this endpoint yet. It belongs upstream in
folicular's `openapi.yaml`; refresh `contract/` afterwards.

```
GET /v1/duo/events
Authorization: Bearer <device token>
Accept: text/event-stream
```

- **200**, `Content-Type: text/event-stream`, kept open.
- Send an event to every open stream of the **partner** of a link whenever, for
  that link:
  - the tracker publishes a payload (`PUT /v1/duo/payload`),
  - grants change (`PATCH /v1/duo/links/{linkID}/grants`),
  - the link is revoked (`DELETE /v1/duo/links/{linkID}`).
- Event format:

  ```
  event: projection
  data: {}

  ```

  The app ignores the data and re-fetches `/v1/duo/view`, so the stream
  carries no health data and needs no encryption of its own.
- Send a comment line (`: keepalive`) at least every 30 seconds. The app
  treats 90 seconds of silence as a dead connection.
- **401** for a bad token. Answer **404** only when the endpoint does not
  exist; a caller without a link may get 200 and simply no events.
- Proxies: disable response buffering for this route (for nginx,
  `X-Accel-Buffering: no`).

A single-process server can keep the open streams in memory, keyed by
partner account. With several instances, fan out through a shared channel
such as Postgres `LISTEN/NOTIFY` or Redis pub/sub.
