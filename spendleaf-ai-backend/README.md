# SpendLeaf AI backend

A tiny server (about 300 lines, **no npm packages**) that sits between the SpendLeaf app and the Gemini API.
The Gemini key lives only here, never inside the app.

```
phone --HTTPS--> this server (Render) --HTTPS--> Gemini API
```

If this server or Gemini is down, busy or asleep, the app automatically shows an **offline estimate** instead, so users never see an error screen.

## 1. Get a Gemini API key (free)

1. Go to <https://aistudio.google.com> and sign in with one Google account.
2. Click **Get API key** and create a key. Copy it somewhere safe. Never put it in the app, in git, or in a chat.
3. Open <https://ai.google.dev/gemini-api/docs/rate-limits> and check which models are on the **Free tier** today. Model names change.
   Use one for `GEMINI_MODEL` and a different one for `GEMINI_FALLBACK_MODEL`
   (Google limits each model separately, which is why a second model helps when the first is busy).

## 2. Deploy on Render (free)

1. Put this `spendleaf-ai-backend` folder in a GitHub repository (private is fine).
   The `.gitignore` already keeps `.env` out.
   If this folder lives inside a bigger repo (app + backend together), open the Render service **Settings** and set
   **Root Directory** to `spendleaf-ai-backend`.
2. On <https://render.com>: **New > Web Service**, pick the repository.
   - Runtime: **Node**
   - Build command: leave empty (or `echo ok`)
   - Start command: `node server.js`
   - Instance type: **Free**
   - Health check path: `/health`
   (Or use **New > Blueprint**: the included `render.yaml` fills this in.)
3. Open the **Environment** tab and add:

   | Name | Value |
   |---|---|
   | `GEMINI_API_KEY` | your key (required) |
   | `GEMINI_MODEL` | main model, e.g. `gemini-3.5-flash-lite` |
   | `GEMINI_FALLBACK_MODEL` | a different free model, e.g. `gemini-2.5-flash-lite` |
   | `APP_TOKEN` | optional: any random string; also put it in the app's `gradle.properties` |

4. After the deploy finishes, open `https://YOUR-SERVICE.onrender.com/health`. You should see `{"ok":true}`.
5. In the Android project open `gradle.properties` and set:
   ```
   SPENDLEAF_AI_URL=https://YOUR-SERVICE.onrender.com
   SPENDLEAF_AI_TOKEN=            # same as APP_TOKEN if you set one
   ```
   then **Build > Rebuild Project**.

### Free-tier behaviour to expect
Render's free web service goes to sleep after 15 minutes without traffic and needs about a minute to wake.
The app sends a quick wake-up call when the Advisor screen opens and waits up to 75 seconds, so the first
answer can be slow but later ones are fast. A paid Render instance never sleeps.

## 3. Try it from your computer

```bash
cd spendleaf-ai-backend
GEMINI_API_KEY=your-key node server.js          # starts on http://localhost:3000

curl -s http://localhost:3000/health

curl -s -X POST http://localhost:3000/v1/advice -H "Content-Type: application/json" -d '{
  "installId":"test-install-0001","currency":"₹","month":"December 2026",
  "limit":20000,"spent":8500,"remaining":11500,"daysLeft":14,"daysInMonth":31,
  "safePerDay":821.43,"projectedTotal":14638.89,
  "categories":[{"name":"Food","amount":3000},{"name":"Travel","amount":5500}],
  "history":[],"question":"How should I spend the rest of this month?"}'
```

Run the automated tests (no key needed, they use a fake Gemini): `npm test`

## What protects your free quota

| Protection | Default | Setting |
|---|---|---|
| Questions per install per minute | 4 | `RATE_PER_MINUTE` |
| Questions per install per day | 20 | `RATE_PER_DAY` |
| Requests per IP per minute / per day | 15 / 120 | `IP_PER_MINUTE`, `IP_PER_DAY` |
| Total questions per day, all users | 600 | `GLOBAL_PER_DAY` |
| Max request size | 8 KB | built in |

Counters live in memory, so they reset when the free server restarts. That is fine for a small app.
If you see `daily_cap` in the logs often, the app is popular: time to use a paid Gemini quota.

## Privacy

- Request bodies, questions, answers and the API key are **never logged**. Logs only show event names, model names and status codes.
- Your Google API key is sent only to Google, in a header, over HTTPS.
- The app's anonymous install ID is used for rate limiting and is **not** forwarded to Google.

## Important Google terms to check before publishing

Google's Gemini API terms (versions from 2025; read the current ones at <https://ai.google.dev/gemini-api/terms>) say, for the unpaid free quota:

- Submitted prompts and replies may be used to improve Google products, and human reviewers may read them.
- Free quota may not be used for apps made available to users in the **EEA, Switzerland or the UK**.
- Apps must not be directed at, or likely to be used by, people **under 18**.
- Turning on Cloud Billing makes all use a "paid service" for data-use purposes, even for free quota.

So in Google Play Console either exclude those regions and set the audience to 18+, or move to a paid/billing-enabled project.
The app's consent text and Privacy Policy already describe the free-tier data use.
