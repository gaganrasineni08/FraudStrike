# PreGuard

Pre-action fraud protection: checks links, SMS and UPI payments **before** the user acts, and explains the decision (Allow / Caution / Verify / Block) by answering WHO, WHERE, WHAT, WHY and SHOULD.

## Status

Phase 1 backend core and browser extension done:

| Part | File | What it does |
|---|---|---|
| Trusted Entity Registry | `backend/app/data/trusted_entities.json`, `registry.py` | Official domains, SMS sender headers, UPI IDs (sample — verify before evaluation) |
| URL analyzer | `backend/app/analyzers/url.py` | Official-domain check, lookalike/homoglyph domains, brand in unofficial domain, IP host, shorteners, risky TLDs, lure words |
| SMS analyzer | `backend/app/analyzers/sms.py` | Sender ID vs claimed brand, OTP/PIN requests (negation-aware), urgency/KYC/reward/authority cues, link extraction, OTP masking |
| UPI analyzer | `backend/app/analyzers/upi.py` | `upi://` parsing, collect-request "receive money" scam, brand → personal VPA, QR merchant-name mismatch, fee lures |
| Chain correlation | `backend/app/engine/chain.py` | Links SMS → link → payment within a 30-min window per session (RQ1); can be switched off for ablation |
| Risk engine | `backend/app/engine/risk.py` | Scores signals, adds device context (call, screen sharing), decides, builds the explanation |
| Network inspector | `backend/app/analyzers/network.py`, `deep_url.py` | Follows the real redirect chain (HTTP, meta-refresh, JS), domain age + registrar via RDAP, TLS certificate, password/card/OTP forms on the final page; refuses private addresses; failures → "incomplete" (Caution, never silent Allow) |
| Identity & Provenance Engine | `backend/app/engine/provenance.py` | Checks every piece of evidence (sender ID, link domains, website domain, certificate organisation, UPI ID) against the claimed organisation; each check is listed in the Trust Passport as match / mismatch / unknown. Catches a correct-looking sender ID with an unbranded bad link |
| Threat graph | `backend/app/engine/graph.py` | Persistent SQLite memory across sessions: domains, sender IDs, phone numbers and UPI IDs from blocked scams, linked when seen together. Flags reuse of a known-bad indicator, or one connected to it. Phone numbers and UPI IDs are stored only as salted hashes; official and shortener domains are never marked bad |
| Browser extension | `extension/` | Chrome/Brave/Edge (Manifest V3). Checks every page as it opens (quick offline check, then deep check); Block/Verify → full warning page with the five-question report, Caution → banner; warns when typing into password/card/OTP fields on unverified sites; popup shows the site's result and checks pasted messages; right-click → check a link or selected text |
| Android app | `android/` | Kotlin + Jetpack Compose (Material 3, light/dark). One-tap "Paste & check", or check a message, link, UPI payment or QR code (camera or a screenshot); result screen with risk dial, reasons, identity check, five-question report "Call 1930" and a ready-made warning to share. History with filters. Works from other apps: share to PreGuard, "Check with PreGuard" in the text-selection menu, and `upi://` links/QRs open in PreGuard first, then hand over to your UPI app. Sends on-call / screen-recording (Android 15+) as yes/no flags. History on the phone keeps only a short label, never message text |
| API | `backend/app/main.py` | `POST /check/url`, `/check/sms`, `/check/upi` (add `"deep": true` for network checks), `GET /graph/stats` |

The graph is stored in `backend/var/graph.sqlite3` (override with `PREGUARD_DB`; set `PREGUARD_GRAPH_SALT` to a secret value outside development). `Pipeline(correlation=False)` turns off both the chain tracker and the graph for the RQ1 ablation.

Not yet built: page rendering and visual brand matching, ML classifiers, evaluation scripts.

Known limits of the network checks: a deep check takes about 3–5 s live (the 300 ms target applies to the offline check, which apps should show first); DNS rebinding is not fully blocked yet (see `network.py`). Live test: `PREGUARD_LIVE=1 .venv/bin/python -m pytest -q`.

## Run

```bash
cd backend
python3 -m venv .venv && .venv/bin/pip install -r requirements.txt
.venv/bin/python -m pytest -q
.venv/bin/uvicorn app.main:app --port 8077 --reload
```

PreGuard uses port **8077** (8000 is often taken by other projects). Open http://127.0.0.1:8077/docs to try the endpoints.

Example:

```bash
curl -s localhost:8077/check/sms -H 'content-type: application/json' \
  -d '{"sender":"+919876543210","body":"Dear SBI customer, your account will be blocked today. Update KYC now: sbi-kyc-update.in/verify"}'
```

## Browser extension

1. Start the backend (above).
2. Open `brave://extensions` (or `chrome://extensions`), turn on **Developer mode**, click **Load unpacked** and pick the `extension/` folder.
3. Visit any site. The PreGuard toolbar badge shows ✓ (verified), • (caution), ? (verify) or ! (blocked).

Extension tests: `cd extension && node --test tests/logic.test.mjs`. The extension only sends page URLs (or text you paste) to the server address in its settings, which defaults to this computer.

![Warning page](docs/screenshot-warning.png)

## Android app

<img src="docs/android-home.png" width="260"> <img src="docs/android-blocked-sms.png" width="260">

Needs JDK 17 and the Android SDK (`brew install openjdk@17 android-commandlinetools`, then
`sdkmanager "platform-tools" "platforms;android-35" "build-tools;35.0.0"`; add
`"emulator" "system-images;android-35;google_apis;arm64-v8a"` for the emulator).

```bash
cd android
echo "sdk.dir=/opt/homebrew/share/android-commandlinetools" > local.properties
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew assembleDebug testDebugUnitTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

For a small, optimised APK to copy to a phone, run `./gradlew assembleRelease`
(`app/build/outputs/apk/release/app-release.apk`). It is signed with the local debug key, which is fine for
sideloading but not for a store.

- **Emulator:** the app's default server is `http://10.0.2.2:8077`, which is this computer, so just start the backend.
- **Real phone on the same Wi-Fi:** the app starts with no server set. Start the backend with `--host 0.0.0.0` and enter `<computer IP>:8077` in the app's Settings.
- Plain HTTP is allowed only because the server is local in this prototype. Use HTTPS for anything real.

## Privacy rules (enforced in code)

- Message text and OTPs are analysed in memory and never stored; the chain tracker keeps only domains, claimed entity and score.
- OTP codes are masked (`mask_otp`) before anything is displayed or logged.
