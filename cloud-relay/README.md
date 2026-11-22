# TwinAI Cloud Relay

This is a deployable Cloudflare Worker + Durable Object relay for connecting two TwinAI phones across unrelated networks. The Warehouse phone makes an outbound TLS WebSocket connection, so it does not need a public IP, port forwarding, or inbound firewall access. The Client sends normal HTTPS requests to the Worker; the Durable Object forwards them over the live tunnel and returns the Warehouse response.

## Deploy once

Requirements: a Cloudflare account with Workers and Durable Objects enabled, and Node.js/npm on a computer.

```bash
cd cloud-relay
npm install
npx wrangler login
npm run deploy
```

### Optional one-click deployment from GitHub

1. In the Cloudflare dashboard, create an API token allowed to deploy Workers and Durable Objects.
2. In GitHub, open Settings → Secrets and variables → Actions → New repository secret.
3. Add `CLOUDFLARE_API_TOKEN` and `CLOUDFLARE_ACCOUNT_ID`.
4. Open Actions → **Deploy TwinAI Cloud Relay** → Run workflow.
5. Open the successful run logs and copy the deployed `workers.dev` URL.

After deploy, Cloudflare prints a URL such as `https://twinai-relay.<account>.workers.dev`. This is the relay address used in both TwinAI apps. Keep the URL private enough for your own deployment; each Warehouse tunnel also has a random 128-bit ID and a random relay key.

## Pair two phones

1. On the Warehouse phone, open TwinAI → Master/Warehouse.
2. Paste the Worker URL in **Cloud relay URL** and tap **Enable cloud connection**. Keep the Warehouse foreground service running. The app displays a Client address like `https://...workers.dev/api/<random-id>`.
3. On the Client phone, open TwinAI → Client, paste that full Client address into the server address field, and enter the six-digit one-time pairing code displayed on the Warehouse.
4. Tap Pair. Once paired, the Client can use the Warehouse over mobile data, Wi-Fi, hotspot, or VPN. Both phones need only an internet connection.

## Security and limits

- All public transport is HTTPS/WSS. The relay key is random and stored in the Warehouse app's private preferences. The existing six-digit pairing code and per-device bearer token are still validated by the Warehouse itself.
- This is encryption in transit, not end-to-end encryption: the Cloudflare Worker can access request/response contents and bearer tokens while forwarding them. Payloads are not intentionally persisted by this Worker. Use a relay you control and do not send highly sensitive data through an infrastructure provider you do not trust.
- The relay does not store chat messages, model files, memory, or request payloads. Requests are forwarded live and held only in memory while in flight.
- The Warehouse phone must stay powered, online, and allowed to run its foreground service. Android battery restrictions can interrupt it.
- Cloudflare Worker/Durable Object usage limits and account billing apply. Long-running model tasks may hit platform request-duration limits; test with your account and model before relying on very long jobs.
- This relay is a personal self-hosted service, not an OpenAI-hosted service. OpenAI/ChatGPT does not host it for you.
- Never share the relay key. If you reset app data, the relay identity is regenerated; configure the Client with the new address and pair again.
