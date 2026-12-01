# Ghost Panel Demo

Android Compose prototype with External AP key validation, game-selection screens, a floating panel, and temporary demo JSON creation/deletion.


## Build with GitHub Actions
1. Upload this project to a GitHub repository.
2. Push to `main` or `master`, or open **Actions → Android Build → Run workflow**.
3. Download the `GhostPanelDemo-debug` artifact.

## Notes
- The JSON file flow writes demo visual settings and automatically deletes them after 20 seconds. Android 11+ may still restrict direct access to Android/data even when all-files access is granted; use a supported Shizuku-mediated file operation or Android folder picker for that location.
- Shizuku API/provider integration is configured. Start the Shizuku service in the Shizuku app, return here, and grant this app permission when prompted. ADB/Shizuku authorization is separate from Android all-files access.
- The game selection is a UI selection; game-specific modification routines are not included.
