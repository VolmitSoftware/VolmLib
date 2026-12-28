# Editor relay

Connects the web editors of Gloss, Animus and Iris and the web dashboard of React with Minecraft servers that open no port. The server connects out to the relay. The page connects to the same relay and asks for one server by the fingerprint in its pairing link. The relay passes the page's requests to that server and the answers back.

One service serves all four:

| | Servers | Pages |
| --- | --- | --- |
| Gloss, Animus, Iris | `/agent` | `/app` |
| React | `/react/agent` | `/react/app` |

`GET /healthz` returns connection counts, `GET /revision` the name of the deployed revision.

All routes are kept in memory, so there is only ever one instance. After a restart, servers and pages connect again by themselves.

## What the relay can see

TLS ends at the relay. It can read every message it forwards, including tokens and documents, and so can whoever runs it. It stores nothing, and its log holds only counts and reasons.

It cannot pose as a server that is not connected to it: before a page sends a token or a pairing secret, the server signs a random challenge of the page with the key whose fingerprint is in the link. Tokens are checked by the server, page origins by the relay.

## Protocols

Every WebSocket message is one JSON object. A server proves its key when it connects:

- Gloss, Animus and Iris sign `gloss-relay/1 `, `animus-relay/1 ` or `iris-relay/1 ` followed by the nonce. `lib/src/relay_frame.dart` defines the frames, `test/fixtures/relay` holds a golden for each.
- React signs the raw bytes of the nonce. Its frames are in `lib/src/react/react_frame.dart`.

A page has 30 seconds after it subscribes to show that the server accepts its token: with an open `GET /v1/events`, or on React with an answered request to `identity`, `metrics` or `whoami`. Pairing fits into that time.

When the relay stops, it closes connections with 1001, React's with 4012. A connection that breaks a rule is closed with 4008.

## Handover to a new revision

Cloud Run can leave open connections on the old revision for up to 60 minutes after a deploy, where pages that connect to the new one do not find them. So a relay with connections asks `PUBLIC_URL/revision` every 15 seconds. When another revision has answered three times in a row, it closes its connections within 5 seconds and answers new ones with 503. Servers and pages connect again and reach the new revision. An error, a timeout or an answer that is no revision name starts the count again, so a relay that cannot reach itself keeps working.

## Run

```sh
cd editor-relay
dart pub get
PORT=9801 BIND_ADDRESS=127.0.0.1 TRUSTED_PROXY_HOPS=0 \
  ALLOWED_APP_ORIGINS=http://127.0.0.1:8800 dart run bin/relay.dart
```

Then set `relayUrl` on the server to `ws://127.0.0.1:9801`, or `ws://127.0.0.1:9801/react` for React. Addresses other than loopback need `wss://`.

With Docker:

```sh
docker build -t editor-relay .
docker run --rm -p 8080:8080 -e TRUSTED_PROXY_HOPS=0 editor-relay
```

Tests:

```sh
dart analyze
dart test                 # opens no port
dart test --run-skipped   # also the tests that listen on a loopback port
```

## Settings

Environment variables. The relay ends with exit code 64 when a value is out of range.

| Variable | Default | |
| --- | ---: | --- |
| `PORT` | `8080` | Port; Cloud Run sets it |
| `BIND_ADDRESS` | `0.0.0.0` | Address to listen on |
| `PUBLIC_URL` | none | `https://` address of the relay. Without it there is no handover |
| `K_REVISION` | none | Name of the revision; Cloud Run sets it |
| `TRUSTED_PROXY_HOPS` | `1` | Proxies in front that append to `X-Forwarded-For`. Use 0 when clients connect directly, or they can choose their own address |
| `ALLOWED_APP_ORIGINS` | the 12 in `lib/src/relay_origins.dart` | Page origins, separated by commas. Replaces the whole list |
| `MAX_FRAME_BYTES` | `1048576` | Largest message. Keep it equal to `relayFrameBytes` of the servers |
| `MAX_QUEUED_BYTES` | `16777216` | Bytes waiting to be sent on one connection |
| `MAX_QUEUED_BYTES_TOTAL` | `134217728` | The same on all connections together. Past it, the one with the most is closed. At least twice `MAX_QUEUED_BYTES` |
| `MAX_PENDING_PER_APP` | `64` | Unanswered requests per page |
| `MAX_STREAMS_PER_APP` | `4` | Event streams per page, without React |
| `MAX_PENDING_GLOBAL` | `4096` | Unanswered requests, counted for React on its own |
| `MAX_SERVER_CONNECTIONS_PER_ADDRESS` | `128` | Server connections per address, all products together |
| `MAX_SERVERS` | `1000` | Registered servers, counted for React on its own |
| `MAX_APPS` | `4096` | Page connections, counted for React on its own |
| `HANDSHAKE_TIMEOUT_SECONDS` | `10` | For a server to register |
| `SUBSCRIPTION_TIMEOUT_SECONDS` | `10` | For a page to subscribe |
| `SIGN_IN_TIMEOUT_SECONDS` | `30` | For a page to sign in after that |
| `REQUEST_TIMEOUT_SECONDS` | `10` | For a server to answer |
| `PING_INTERVAL_SECONDS` | `30` | A connection that misses a ping is closed |

React has its own values for these seven, with `REACT_` in front of the name. Its page opens one connection for every server of a network, all of them to the proxy:

| Variable | Default | React | |
| --- | ---: | ---: | --- |
| `MAX_APP_MESSAGES_PER_SECOND` | `120` | `240` | Messages from one page |
| `MAX_AGENT_MESSAGES_PER_SECOND` | `2000` | `5000` | Messages from one server |
| `MAX_APP_CONNECTIONS_PER_ADDRESS` | `64` | `256` | Page connections per address |
| `MAX_APPS_PER_SERVER` | `64` | `1024` | Pages per server |
| `MAX_APPS_PER_ADDRESS_PER_SERVER` | `8` | `256` | Pages per server from one address |
| `MAX_APPS_SIGNING_IN_PER_SERVER` | `16` | `64` | Pages per server that have not signed in |
| `MAX_APPS_SIGNING_IN_PER_ADDRESS_PER_SERVER` | `2` | `32` | The same from one address |

An IPv6 address counts by its /64.

## Deploy

The service is `gloss-relay` in the Google Cloud project `gloss-editor`. Released plugins hold its address, so the name stays:

| | `relayUrl` |
| --- | --- |
| Gloss, Animus, Iris | `wss://gloss-relay-437930007071.us-central1.run.app` |
| React | `wss://gloss-relay-437930007071.us-central1.run.app/react` |

Write down the current revision and its variables:

```sh
gcloud run revisions list --service gloss-relay --project gloss-editor --region us-central1
gcloud run services describe gloss-relay --project gloss-editor --region us-central1 \
  --format='yaml(spec.template.spec.containers[0].image,spec.template.spec.containers[0].env,spec.traffic)'
```

Build and deploy, with the next free number for `TAG`:

```sh
cd editor-relay
TAG=1
gcloud builds submit --project gloss-editor --region us-central1 \
  --tag us-central1-docker.pkg.dev/gloss-editor/gloss/editor-relay:$TAG \
  --service-account=projects/gloss-editor/serviceAccounts/437930007071-compute@developer.gserviceaccount.com \
  --default-buckets-behavior=REGIONAL_USER_OWNED_BUCKET .
gcloud run deploy gloss-relay --project gloss-editor --region us-central1 \
  --image us-central1-docker.pkg.dev/gloss-editor/gloss/editor-relay:$TAG \
  --allow-unauthenticated --max-instances 1 --no-cpu-throttling --cpu-boost \
  --timeout 3600 --concurrency 1000 --cpu 1 --memory 512Mi \
  --set-env-vars PUBLIC_URL=https://gloss-relay-437930007071.us-central1.run.app
```

- `--set-env-vars` removes all variables of the revision before, also an old `ALLOWED_APP_ORIGINS` that would lock out the other products. To keep one, add it: `PUBLIC_URL=...,NAME=VALUE`.
- Cloud Run gives one instance at most 1,000 connections, servers and pages together.
- Cloud Run ends every connection after 60 minutes. Servers and pages connect again.
- Never split traffic between revisions: each would know only half of the servers.
- The images named `gloss-relay` hand nothing over. After the first deploy over one of them, pages can miss servers for up to 60 minutes.
- For a service of your own, replace the project, its number, the repository `gloss`, the service name and `PUBLIC_URL`. Create the repository first with `gcloud artifacts repositories create NAME --repository-format=docker --location=us-central1`.

## Check

```sh
relay=https://gloss-relay-437930007071.us-central1.run.app
while read -r route page; do
  curl --http1.1 -s -o /dev/null -m 5 -w "%{http_code} $page\n" \
    -H 'Connection: Upgrade' -H 'Upgrade: websocket' -H 'Sec-WebSocket-Version: 13' \
    -H 'Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==' -H "Origin: $page" "$relay$route"
done <<'PAGES'
/app https://gloss.volmitsoftware.com
/app https://animus.volmitsoftware.com
/app https://iris.volmitsoftware.com
/react/app https://react.volmitsoftware.com
PAGES
curl -s "$relay/revision"
```

101 is right, 403 means that the origin is missing, 404 that an older image runs. The last line names the revision that answers. `/healthz` cannot be reached at a `run.app` address, because Google answers paths ending in `z` itself.

The first line of the log ends in `handover on`. About a minute after a deploy, the old revision writes `editor-relay replaced, closing 12 connections`. Once a minute, when something changed, the log shows a line such as `servers=12 pages=3 react-servers=4 react-pages=1 refused-origin=2`:

```sh
gcloud run services logs read gloss-relay --project gloss-editor --region us-central1 --limit 50
```

Cloud Run keeps a request log of its own, which holds addresses.

## Roll back

```sh
gcloud run services update-traffic gloss-relay --project gloss-editor --region us-central1 \
  --to-revisions OLD_REVISION=100
```

From then on, new deploys get no traffic until it is sent to the latest revision again:

```sh
gcloud run services update-traffic gloss-relay --project gloss-editor --region us-central1 --to-latest
```

The relay hands over to an older revision in the same way, but not to the images named `gloss-relay`. Those serve Gloss alone.
