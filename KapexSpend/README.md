# SpendLeaf – Android (Kotlin + Jetpack Compose)

A product of **KApex** · **KApex Tech** · Founder: Kartik Agrawal · kapex.support@gmail.com

[LinkedIn (founder)](https://www.linkedin.com/in/kartikagrawal2200/) · [Instagram @kapex_tech](https://www.instagram.com/kapex_tech/)

## Features
- **Home tab** – today's spending, this month's summary, quick actions, recent bills (tap to edit or delete), and quick month export.
- **Calendar tab** – month grid with expense dot markers, Material 3 DatePicker + manual `dd/MM/yyyy` input with validation, From/To date range filtering, tap any day to view/add/edit/delete expenses, and CSV/PDF export for the selected range or month.
- **Dashboard tab** – Today / This week / This month / Custom range selector, top KPI cards, plain-English summary, daily bar chart (tap bar for exact amount), monthly trend line chart, category donut chart, bill list table (tap row to edit/delete), bottom monthly/daily averages, and CSV/PDF export.
- **Budget (v2.0)** – set a monthly spending limit (Home card or Settings). SpendLeaf shows how much is left, a safe amount to spend per remaining day, a month-end projection, and warns at 80% and 100%. Works fully offline.
- **Advisor tab (v2.0, optional)** – chat with a Gemini-powered budget advisor about how to use the money left this month. Off until the user taps *Allow*; can be switched off in Settings. If the AI or the internet is unavailable the app shows an offline estimate instead.
- **Settings tab** – Light / Dark / System theme, currency (`₹`, `$`, `€`, `£`), delete all data, Terms of Service, Privacy Policy, About (company, parent company, founder, support email).
- **Local storage & export** – structured SQLite table storage (`spendleaf.db`) with automatic migration from legacy SharedPreferences data, Excel-compatible CSV export via `FileProvider`, and multi-page PDF report generation using `android.graphics.pdf.PdfDocument`.
- Expenses always stay on the device. The only network use is the optional AI Advisor, which sends a budget *summary* (never bill notes) through your own small server (`../spendleaf-ai-backend`) so the Gemini API key is never inside the app. See that folder's README for setup, and `gradle.properties` for `SPENDLEAF_AI_URL`.

## Build the APK
1. Install the latest **Android Studio**.
2. `File > Open` and choose the `KapexSpend` folder. Wait for Gradle sync (needs internet the first time).
3. Debug APK: `Build > Build Bundle(s) / APK(s) > Build APK(s)`
   → `app/build/outputs/apk/debug/app-debug.apk`
4. Release APK: `Build > Generate Signed Bundle / APK…` → APK → create a keystore (keep it safe!) → release.

Package name: `com.kapex.spend` (do not change if updating existing installs).
