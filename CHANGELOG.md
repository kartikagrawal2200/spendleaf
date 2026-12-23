# Changelog

## 2.2.0 (versionCode 20200) - 2026-12-23
Simple UI redesign & keyboard fixes. No database, data, AI backend, camera permission, or legal text changes.

### Changed
- **Simple single-page Home**: Shows app name, large monthly spent and remaining limit, a single vertical list of full-width rows (min 56 dp, icon + label + short line), and the 5 most recent expenses with bill thumbnails. Removed bottom navigation bar and floating action button.
- **New "All expenses" screen**: Full scrollable list of every expense with bill thumbnails and export button.
- **Clear Back navigation**: Every sub-screen has a clear top bar title and Back button; Android Back works everywhere.
- **Clear Settings layout**: Grouped under General, Camera, Data and backup, AI advisor, Legal, and About, with "Delete all data" last in red.
- **White default theme**: Pure white background, near-black text, green accent only on main buttons. Existing users switch to White once on this update; future theme choices are always kept. Light green, Dark, and System default remain available.
- **Readable typography**: Main content text increased to 16 sp for clarity on smaller screens (e.g. Samsung Galaxy M10) and larger font sizes.

### Fixed
- **Keyboard Done / Next**: Every text field now sets the proper keyboard type and IME action. Next moves from Amount to Note; Done clears focus and hides the soft keyboard without discarding typed values. Tapping outside a field hides the keyboard, and the Save button stays pinned above the keyboard.

## 2.1.0 (versionCode 20100) - 2026-12-23
Optional on-device bill photos.

### New
- Optional "Bill photo camera" switch in Settings (off by default). Requests camera permission only when enabled from Settings, explains why first, and offers App Settings if permanently denied.
- "Add bill photo" button on Home when enabled: capture with system camera, preview with Retake / Save, no typing required. Amount, note, and category can be added or edited later.
- Expenses without an amount show "Amount not added" and add 0 to totals.
- Bill photo thumbnails in Home, Calendar, and Dashboard lists; tap to view full photo.
- PDF export now includes a "Bill photos" section with full aspect-ratio-preserved images (2 bills per page, decoded one at a time). CSV export remains text only.

### Changed
- Database migrated from version 1 to 2 (`photo_path` column added without dropping existing data).
- Bill photos are stored only in private storage (`filesDir/bill_photos`), compressed to ~1600 px on the long side with EXIF rotation, never uploaded, never sent to the AI advisor, and excluded from Android cloud backup, device transfer, and `Documents/SpendLeaf` backup.
- Deleting a bill removes its photo; "Delete all data" removes all expenses, bill photos, and temporary camera files.
- Terms of Service and Privacy Policy updated for optional camera access and bill photos.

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
