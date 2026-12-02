# MyProjectManagerAndroid

Kotlin / Jetpack Compose, Android 8+ (API 26), SQLiteOpenHelper live persistence. No server, network permission, account credentials, analytics, cloud sync, or automatic Android backup. This is a private single-owner installation. Protect the device and exported financial backups with device encryption/access controls.

## Download the APK

Download the [latest Android APK](https://github.com/mathewsogada10/MyProjectManagerAndroid/releases/latest/download/project-finance-debug.apk) from GitHub Releases. Release assets include a SHA-256 checksum. Install over the existing application to retain your records; do not uninstall or clear app storage. The APK is development-signed, not a Play Store release.

Version **1.1.5** makes financial graph points tappable: a popup shows the month, matching series and exact currency amount within the current reporting period/filters. Overlapping points show their matching visible series together. Tap a month label for all visible figures; hidden series remain excluded. Graph scrolling, paging and the existing figures below the graph remain available.

Seven hosted Android UI tests and two point-hit tests passed, including individual series, overlaps/hidden series, negative profit and month-button access. APK build, Android lint and original-signature checks passed; revenue/loss popups were inspected. No physical-device run was made for this update.

Version **1.1.4** collapses the Projects archive, status, search and project-type filters by default. Tap **Show filters** to change them and **Hide filters** to regain list space. A compact summary stays visible, applied selections remain active while collapsed, and selections/expansion survive activity recreation. The app identity and database are unchanged.

Four hosted Android UI tests passed, including filter collapse, applied selections, empty results and activity recreation alongside the existing dashboard/ledger checks. APK build, Android lint and original-signature checks passed; expanded/collapsed screenshots were inspected. No physical-device run was made for this update.

Version **1.1.3** adds a custom teal-and-gold project-checklist icon with rising financial bars. Adaptive layers support launcher shapes on Android 8+, with monochrome themed-icon support on Android 13+. The installed name remains **Manage project**; the application ID and database are unchanged.

Hosted launcher-icon tests passed on Android 9 and Android 13. Circle, squircle, rounded-square and light/dark themed previews were inspected. APK build, Android lint and original-signature checks passed; no physical-device run was made for this icon-only update.

Version **1.1.2** changes the installed app name to **Manage project**. The application ID and database are unchanged, so installing the update retains your records.

The 1.1.2 APK build and Android lint passed. Packaged APK metadata confirms the exact installed name, version and unchanged application ID; its signature matches the previous release.

Version **1.1.1** shows only **Total revenue** on Revenue and **Total expenses** on Expenses, including zero totals for empty selections. The Dashboard retains its net-profit, revenue and expense cards. The summaries still use all matching records, not just the visible page.

The 1.1.1 update passed three focused hosted Android UI tests, APK builds and Android lint (zero errors). Revenue/expense screenshots were checked, and the update signing certificate matches version 1.1. No database changes or physical-device test run were made for that patch.

## Build and install

JDK 21, Android SDK platform 35/build-tools 35.0.0, Gradle 8.11.1 (wrapper included):

```powershell
.\gradlew.bat testDebugUnitTest assembleDebug
adb install -r .\app\build\outputs\apk\debug\app-debug.apk
```

Without a host Android SDK/Gradle, Docker Desktop Linux containers:

```powershell
docker build -t project-finance-android .
docker run --rm -v "${PWD}:/workspace" -v project-finance-gradle:/root/.gradle project-finance-android gradle --no-daemon testDebugUnitTest assembleDebug
New-Item -ItemType Directory -Force artifacts
Copy-Item .\app\build\outputs\apk\debug\app-debug.apk .\artifacts\project-finance-debug.apk
```

The Dockerfile downloads Google's official Android command-line tools and SDK and the official Gradle distribution. First build needs internet; the installed application does not. Wrapper bootstrapping also needs internet. The named Gradle volume retains Android's development signing key, so subsequent Docker builds can update the same installation. Keep that volume (or your host's debug keystore) when upgrading; signing identities are intentionally not committed. Debug APK is development-signed, not a Play release. Use Android Studio or `adb` on a connected Android 8+ device to install. If `adb` is unavailable on Windows, copy the APK to your device and permit installation from your chosen file manager. Never clear app storage/uninstall without exporting a backup first.

## Use

Open the **hamburger menu** at the top left to switch between Dashboard, Projects, Revenue, Expenses, Categories, Transfer and Settings. The selected destination is highlighted and the drawer closes after selection; Android Back closes the drawer or returns to Dashboard. The workspace name stays in the app bar.

1. Choose a workspace name, ISO currency and IANA timezone on first launch. Currency is locked after any financial transaction, including deleted entries. Settings allows timezone/name updates and persistent System/Light/Dark appearance.
2. Projects supports crop, transport, livestock and equipment services; operating dates, references, descriptions, archive/restore and safe deletion. Project directory defaults to unarchived. Transport selects **one** basis: gross fares or owner remittances; changing it requires confirmation and a dated explanation.
3. Configure revenue/expense categories; deactivate referenced categories rather than delete. Add actual received/paid transactions from Revenue/Expenses or Dashboard. Equipment-service revenue can calculate quantity × currency-precision rate, rounded HALF_UP once. Manual mode clears calculation fields. Confirm dates outside operating periods explicitly; future payment dates are rejected.
4. Financial views default to current month and all project/status/archive states. Tap **Change dates & filters** in the reporting-period card to choose this month/year/lifetime or custom dates. Filters combine inclusive financial dates, multiple projects, status, archive, category, type and title/notes/reference search. Totals cover all matching records, independent of the 25-row page and date/amount sort. Archived project money remains included. Dashboard has a prominent net-profit card, separate revenue/expense cards, quick entry buttons and the five most recent matching entries (tap to edit). Smaller screens and large fonts stack the summary cards. Revenue, Expenses and Net profit use independent, labelled **checkboxes** with full-row tap targets; deselecting a series never changes financial totals. The monthly graph has a labelled value axis, zero-activity months, negative profits below zero and exact selected-month amounts. Swipe horizontally for more months; long ranges use 24-month pages. Expand the monthly table for the exact figures.
5. XLSX exports the active financial selection (Summary/Revenue/Expenses), not just the visible page. PDF prints only selected chart series with monthly table and all summary metrics. Exports use the native document-creation picker; import uses the native open-document picker. Cancellation does not import/save anything. Storage/validation failures are displayed, never success-shaped fallbacks.
6. Transfer exports are **full unfiltered backups**, including archived projects and tombstones. Both canonical UTF-8 RFC4180 CSV ZIP and portable SQLite follow shared contract schema v1. They are intentionally not the app's internal database. Preview labels projected totals as using incoming conflict versions. Explicitly KEEP or INCOMING every conflict/deletion, then commit; all chosen relationships and financial rules are validated before an atomic transaction. Absence never deletes data. Incoming revisions and fields are copied exactly; reimports are no-ops. Restore tombstones only through explicit INCOMING choices.
7. Workspace IDs are ownership boundaries. A different owner can be adopted only into an empty installation (no projects or transactions, including tombstones), with explicit confirmation; starter categories are then replaced. Otherwise use another installation/device/profile. Transfers never carry credentials or theme settings.
   For the same workspace ID, destination name/timezone are preserved even when an older backup has different metadata; currency mismatches are rejected. Only explicit cross-workspace adoption imports workspace metadata.
   If assuming every incoming conflict would invalidate destination relationships, preview still offers every decision and shows an explicit projection warning instead of made-up zero totals. Commit validates the actual choices.

## Implementation and verification

- `domain`: exact `BigDecimal` rules, statuses, AND-combined report selection, bounded monthly buckets, deterministic canonical comparison, explicit staged merge choices.
- `data`: SQLite live store, optimistic revision checks, audit metadata/tombstones, transactional validation and persistence.
- `ui`: native forms/directories/settings/transfer preview and platform file pickers; `ui.navigation` owns the hamburger drawer and app bar, `ui.dashboard` owns financial cards/checkbox controls/chart/activity, and `ui.theme` owns matching System/Light/Dark palettes.
- `utilities`: strict CSV codec, bounded/safe ZIP and read-only portable SQLite importer, genuine OOXML XLSX and native Android PDF generation. Free text is always an inline string, never a spreadsheet formula. Monetary cells exceeding 15 significant digits **or losing currency precision in Excel's binary numeric representation** are explicitly labelled exact-text amounts instead. Dates are styled Excel date cells.

Focused JUnit calculation/filter/merge/CSV tests and Robolectric SQLite/persistence/transfer/XLSX tests live under `app\src\test`. Run `testDebugUnitTest`; HTML results are in `app\build\reports\tests\testDebugUnitTest\index.html`. The suite includes synthetic backend-produced fixtures and native-codec cross-format round trips. Generated interchange files are in `app\build\interop`. Android lint: `.\gradlew.bat lintDebug`. No device is required for these host-side checks.

`DashboardUiTest` adds hosted Compose/Robolectric tests for hamburger navigation, drawer dismissal, independent checkbox selection, unchanged exact totals and PDF-button gating. It also checks persisted Dark appearance and renders light/dark/dashboard/drawer/graph screenshots under `app\build\reports\ui`. These are hosted Android-rendering checks, not a physical-device acceptance test. Instrumentation tests use a disposable installation and reset its database; do not run them against your personal records.

`app\src\androidTest` contains a real Compose setup → project → cash receipt smoke test, including native PDF generation/header verification. Robolectric does **not** implement `PdfDocument`; this test deliberately runs on Android, not a fake PDF shadow. With an attached emulator/device, run `.\gradlew.bat connectedDebugAndroidTest`. Optional software-emulator Docker setup (slow without KVM):

```powershell
docker build -f Dockerfile.emulator -t project-finance-android-emulator .
docker run --rm --name project-finance-device --shm-size=1g -v "${PWD}:/workspace" -v project-finance-gradle:/root/.gradle project-finance-android-emulator
# In another terminal, wait for Android boot, then:
docker exec project-finance-device adb shell getprop sys.boot_completed
docker exec project-finance-device gradle --no-daemon connectedDebugAndroidTest
docker stop project-finance-device
```

Software emulation is not an agreed-device 50,000-entry performance benchmark. Physical-device accessibility and OS-version coverage should still be checked before release.

When a modern emulator refuses `-no-accel` without KVM, `Dockerfile.emulator` pins Google's official archived emulator 33.1.24, which supports the software-only Android 9 image used for verification. A first software boot is slow. For old Android images, `adb install --no-streaming -r <apk>` avoids streamed-install incompatibilities. Do not rebuild/overwrite an APK while ADB is reading it.

Verified artifacts are copied into `artifacts\project-finance-debug.apk` and `artifacts\project-finance-androidTest.apk`. Synthetic cross-platform transfer fixtures are in `artifacts\interchange`; `backend-via-android-*.{zip,sqlite}` are native Android re-exports of the supplied backend fixtures. `native-report.pdf` and `interchange\native-device.sqlite` are generated on the actual Android emulator; the PDF is opened and rendered with Android `PdfRenderer` in the smoke test. These are development verification artifacts, not real user financial data.

### UI update, 1 December 2026 (version 1.1)

- Replaced the horizontal tab strip with an accessible hamburger drawer, selected-destination highlighting and Android Back handling. Added financial summary cards, quick actions, a recent-activity preview, readable enum labels and full-row checkbox targets.
- The host regression suite passed. Final focused Compose/Robolectric tests passed for navigation, drawer dismissal, independent series selection, unchanged exact totals, PDF-button gating and persisted Dark appearance. Both APKs build; Android lint reports zero errors. Light/dark/dashboard/drawer/graph rendering was checked at 360dp.
- Ready-to-install update: `artifacts\project-finance-debug.apk`; screenshots: `artifacts\screenshots`. Version code is 2; package remains `com.projectfinance`, minimum Android 8 (API 26), target Android 15 (API 35). The signing certificate matches the previous APK. **Install over the existing application; do not uninstall or clear its storage.** No database schema or financial rules changed.
- The updated real-device smoke workflow builds but was not rerun on hardware or an emulator for this UI update. The older native checks below are historical, not a claim that the redesigned UI received a new physical-device run. Exact build/hash/verification summary is in `artifacts\verification.txt`.

### Earlier verification result, 30 November 2026 (version 1.0)

- Checked-in wrapper/version/checksum verified on JDK 21. `testDebugUnitTest assembleDebug lintDebug assembleDebugAndroidTest` passed: **23 host tests**, no failures/errors; lint has zero errors (non-blocking dependency/KTX suggestions remain).
- Both supplied backend formats decode and round-trip through both Android formats with identical canonical fields. Backend independently verified the Android-origin fixtures and both cross-format round trips.
- An Android 9 software-emulator core instrumentation run completed **OK (1 test), 113.741 seconds**: setup, project creation, cash receipt, native PDF generation/open/render and actual Android SQLite round trip. Actual exported SQLite has exactly the four contract tables and schema version 1.
- After adding persisted Dark/Light assertions, the extended rerun installed both APKs but was blocked by the software emulator's **`com.android.systemui` ANR / unresponsive system services**, before producing a test result. It was stopped rather than claimed as a pass. Appearance controls are implemented; rerun the expanded instrumentation test on hardware or an accelerated emulator for full appearance verification. No physical-device performance/accessibility benchmark was performed.
- Final APK signature/package/minimum/target SDK verified with `apksigner`/`aapt`. Docker's development key now persists in the named Gradle cache across build containers. The owned test-device helper was stopped; useful build caches remain. Exact APK hash and check summary: `artifacts\verification.txt`.

Interoperability contract: `..\MyProjectManagerService\docs\CONTRACT.md` (read-only shared specification); no backend is needed by Android. Portable files must contain exactly the four ZIP entries or the four documented SQLite tables. Imports reject unknown versions/fields, duplicate IDs, unsafe archive names, invalid decimals/dates/links, more than 100,000 records, compressed files over 25 MiB or expanded content over 100 MiB, and incoming SQLite views/triggers/virtual tables. Files are staged in private application cache and removed after parsing.
