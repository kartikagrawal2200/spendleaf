# SpendLeaf Website (GitHub Pages)

A responsive, no-build-step website version of **SpendLeaf** (`KapexSpend`) built with plain HTML, CSS, and vanilla JavaScript.

## Files

- `index.html` — entry point
- `styles.css` — responsive desktop (sidebar + wide cards) & mobile (stacked + bottom nav) styles with all 4 SpendLeaf themes (White default, System, Light green, Dark)
- `app.js` — expenses, calendar, analytics dashboard charts, monthly budget, local bill photos, `localStorage` backup/restore, CSV & printable PDF export, and Render AI Advisor integration

## Enable GitHub Pages

1. Push the `docs/` folder to the `main` branch on GitHub.
2. Open your repository on GitHub and go to **Settings → Pages**.
3. Under **Build and deployment → Source**, choose **Deploy from a branch**.
4. Select branch **`main`** and folder **`/docs`**.
5. Click **Save**.

Your site will be live at:

**<https://kartikagrawal2200.github.io/spendleaf/>**

## Deployment Notes

- Changes to **`docs/`** only need a `git push` — GitHub Pages automatically updates the site.
- Changes to **`spendleaf-ai-backend/`** require a **Render redeploy** (automatic if auto-deploy is enabled on Render, or trigger a manual deploy in the Render dashboard).

## Backend Configuration (`docs/app.js`)

At the top of `app.js`:

```js
const RENDER_BACKEND_URL = 'https://spendleaf.onrender.com';
const AI_HEALTH_ENDPOINT = '/health';
const AI_ADVICE_ENDPOINT = '/v1/advice';
const IMAGE_UPLOAD_ENDPOINT = null; // Option A: bill photos stored on this device only
const IMAGE_UPLOAD_FIELD = 'image';
```

No API keys are stored in the frontend.

## Known Risks & Notes

1. **CORS on Render:** `spendleaf-ai-backend/server.js` now sends `Access-Control-Allow-Origin` (from `ALLOWED_ORIGIN`, defaulting to `https://kartikagrawal2200.github.io`), `Access-Control-Allow-Methods: GET, POST, OPTIONS`, and `Access-Control-Allow-Headers: Content-Type, X-App-Token`, and responds `204` to `OPTIONS` preflight requests.
2. **Sleeping free Render instance:** Free Render web services sleep after ~15 minutes of inactivity and can take 30–60 seconds to wake up. `app.js` sends a warm-up `GET /health` ping when the Advisor tab opens, waits up to 75 seconds, and displays `"The AI server is waking up. Try again in 30 seconds."` if a request fails.
3. **Bill photos (Option A):** Bill photos are compressed to max 1600 px JPEG and saved in `localStorage` on this device only. They are never uploaded. If `localStorage` runs out of space, the app catches the quota error and shows a toast.
