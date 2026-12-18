# Changelog

## 2.0.0 (versionCode 20000) - 2026-12-18
Major update.

### New
- Monthly budget limit: amount left, safe spend per day, month-end projection, warnings at 80% and 100% (works offline).
- Advisor tab: optional Gemini-powered budget chat through a small backend (`spendleaf-ai-backend`). Off until the user allows it; offline estimate when the AI is unavailable.
- About screen: LinkedIn (founder) and "Follow on Instagram" links.

### Changed
- Company details: KApex (parent company KApex Tech), support email kapex.support@gmail.com.
- Privacy Policy and Terms updated for the optional AI feature.

### Fixed
- Add/Edit Expense form was covered by the keyboard and by the Android navigation bar (Save button could not be pressed; tapping its lower edge hit the system Home/Back buttons and closed the app). The form now moves above the keyboard, stays above the navigation bar, scrolls when space is small, and the keyboard "Done" key hides the keyboard.
- Local backup writer can no longer crash the app if writing the backup file fails.
