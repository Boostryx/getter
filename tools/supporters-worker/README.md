# Supporters feed

A Cloudflare Worker that turns Gumroad sales into a public list of supporters.

```
Gumroad sale ──(Ping)──▶ Worker ──▶ supporters.json ──▶ Getter (5 newest)
                                                    └─▶ SUPPORTERS.md and README.md (GitHub Action)
```

- Every ping is checked against Gumroad's API before anything is stored, so a fake ping can't add a name.
- Refunded sales are removed once a day.
- Stored for each supporter: a random id, the sale id, the day, and the name they chose to show. Emails and amounts are never stored.

## Configuration

`wrangler.toml` holds the settings: `PRODUCT_IDS`, `SELLER_ID`, the two checkout field labels, `BLOCKED_WORDS` and `ALLOW_TEST`. Three values are Worker secrets: `GUMROAD_ACCESS_TOKEN`, `PING_KEY` and `ADMIN_KEY`.

| Endpoint | Purpose |
| --- | --- |
| `GET /supporters.json` | Public feed |
| `POST /ping?key=<PING_KEY>` | Gumroad Ping endpoint |
| `POST /admin/remove?id=<id>` | Removes an entry (`Authorization: Bearer <ADMIN_KEY>`) |

The GitHub Action reads the feed's address from the repository variable `SUPPORTERS_FEED_URL`.

## Development

```
npm test
npx wrangler deploy
```
