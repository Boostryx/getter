# Supporters list and feedback form: setup

Getter's **Support Getter** pop-up can show the 5 most recent supporters, and the Settings card can show a
**Feedback** button. Both are off until you add their links to `keystore.properties`. This guide sets up
everything once, with free accounts.

```
Gumroad sale ──(Ping)──▶ Cloudflare Worker ──▶ supporters.json ──▶ Getter's Support pop-up
                         (this folder)                         └─▶ README (GitHub Action, daily)
```

The Worker stores, per supporter, only: a random id, the name they chose to show (or none), and the day.
It never stores emails, amounts or anything else from the sale. The app only downloads the public list when
someone opens the pop-up, at most every 15 minutes, and sends nothing about the user.

---

## 1. Gumroad: let buyers choose to show their name

On the Getter product, open **Edit product → Checkout** (custom fields), and add:

| Type | Label (copy exactly) | Required |
| --- | --- | --- |
| Checkbox | `Show my name in Getter's supporters list` | No |
| Text | `Name to show` | No |

The box is unticked by default, so nobody is listed by name unless they choose to be.
If you change a label, change `SHOW_FIELD` / `NAME_FIELD` in `wrangler.toml` to match.

Then get an API token: **Settings → Advanced → Applications → Create application** (any name, redirect
URI `http://127.0.0.1`), then **Generate access token**. Keep it secret: it goes only into Cloudflare.

## 2. Cloudflare: deploy the Worker

You need a free Cloudflare account. In this folder (`tools/supporters-worker`):

```powershell
npx wrangler login
```

```powershell
npx wrangler kv namespace create SUPPORTERS
```

Paste the `id` it prints into `wrangler.toml` (`PASTE_YOUR_KV_NAMESPACE_ID_HERE`), and set `PRODUCT_IDS`
to your product's permalink and its short code. Gumroad reports a product by its original short code (like
`vwlohy`), even when you gave it a custom link like `/l/getter`. If you're not sure, send a test ping (step 3)
and read the log: it prints the product ids Gumroad sent.

Add the three secrets. Each command asks you to paste the value:

```powershell
npx wrangler secret put GUMROAD_ACCESS_TOKEN
```

```powershell
npx wrangler secret put PING_KEY
```

```powershell
npx wrangler secret put ADMIN_KEY
```

For `PING_KEY` and `ADMIN_KEY`, use two different long random strings, for example from:

```powershell
-join ((48..57)+(97..122) | Get-Random -Count 40 | ForEach-Object {[char]$_})
```

Deploy:

```powershell
npx wrangler deploy
```

It prints your address, like `https://getter-supporters.<you>.workers.dev`. Open
`https://getter-supporters.<you>.workers.dev/supporters.json` in a browser: you should see
`{"updated":null,"recent":[],"wall":[]}`.

## 3. Gumroad: send sales to the Worker

**Settings → Advanced → Ping endpoint**:

```
https://getter-supporters.<you>.workers.dev/ping?key=<your PING_KEY>
```

Then (optional) fill in `SELLER_ID` in `wrangler.toml` with the `seller_id` value shown in Gumroad's
**Send test ping** result, and deploy again.

**Test it:** set `ALLOW_TEST = "true"`, deploy, make a test purchase of Getter with the box ticked and a
name, and check `supporters.json`. Then set it back to `"false"` and deploy.

How fake requests are stopped: the Ping URL needs your key, and even with the key, the Worker re-reads
the sale from Gumroad's API with your token. A sale that doesn't exist, belongs to another product,
is a test purchase, or was refunded is never listed. Once a day the Worker re-checks recent sales and
removes refunded ones.

**If nothing appears**, watch the Worker's log while you click **Send test ping**:

```powershell
npx wrangler tail getter-supporters
```

Every skipped sale logs the reason, plus the product ids and checkout field labels Gumroad sent (never
buyer details). Common fixes: add the product id it shows to `PRODUCT_IDS`, or copy the field labels it
shows into `SHOW_FIELD` / `NAME_FIELD`, then `npx wrangler deploy` again. Gumroad always reports
"HTTP 200" for a skipped sale, so the log is the only place to see why.

The log shows the full Ping URL, including your `PING_KEY`. Don't share screenshots of it; if you did,
set a new key with `npx wrangler secret put PING_KEY` and update the Ping URL in Gumroad.

## 4. Getter: turn the list and the button on

Add to `keystore.properties` (next to `gumroadUrl`):

```
supportersUrl=https://getter-supporters.<you>.workers.dev/supporters.json
feedbackUrl=https://tally.so/r/<your form id>
```

Rebuild. With either line empty, that feature stays hidden.

## 5. Tally: the feedback form

Create a free form at tally.so, for example:

1. **Multiple choice** "What is it about?": Bug · Idea · Something else (required)
2. **Long answer** "Tell me more" (required, minimum 20 characters)
3. **File upload** "Screenshot (optional)"
4. **Email** "Your email, only if you want a reply" (optional)
5. **Hidden fields** (type `/hidden`): `app_version`, `android`, `device`.
   Getter fills these in from the link, so people don't have to type them. Mention it on the form,
   for example: "Your Getter version, Android version and phone model are included automatically."
6. **reCAPTCHA** (type `/recaptcha`), just before the Submit button. Free on Tally; it only challenges
   visitors who look suspicious.

Publish, and copy the `https://tally.so/r/...` link into `feedbackUrl`.

Against spam: the reCAPTCHA block plus required fields and a minimum length stop nearly all bots.
If a flood still gets through, you can close the form or limit submissions in the form's settings, and
re-open it later. The form link is public by nature, so don't put anything secret in it. Getter only
opens the link; nobody can reach Getter itself through the form.

## 6. README: keep the Supporters section current

In the **getter** repository:

1. The workflow is already in `.github/workflows/update-supporters.yml`; nothing to copy.
2. **Settings → Secrets and variables → Actions → Variables → New repository variable**:
   `SUPPORTERS_FEED_URL` = `https://getter-supporters.<you>.workers.dev/supporters.json`
3. **Settings → Actions → General → Workflow permissions**: Read and write.
4. **Actions → Update supporters → Run workflow** once to check it.

It runs daily and rewrites only the lines between `<!-- SUPPORTERS:START -->` and
`<!-- SUPPORTERS:END -->`, with everyone who chose to show their name. Names are shown as plain text:
links, emails, HTML and formatting are removed.

## Removing a name

Find the entry's `id` in `supporters.json`, then:

```powershell
Invoke-RestMethod -Method Post -Uri "https://getter-supporters.<you>.workers.dev/admin/remove?id=<id>" -Headers @{ Authorization = "Bearer <your ADMIN_KEY>" }
```

It disappears from the app within about 20 minutes and from the README on the next daily run.

## Name filter

Names are cut to 30 characters; links, emails, invisible and direction-changing characters are removed;
names with common slurs or spam words show as "Anonymous supporter" instead. Add more words with
`BLOCKED_WORDS` in `wrangler.toml` (comma separated, whole words).

## Tests

```powershell
node --test
```
