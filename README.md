<p align="center"><img src="docs/banner.svg" alt="FraudStrike: check before you act" width="100%"></p>

<p align="center">
  <img src="https://img.shields.io/badge/Android-Kotlin%20%2B%20Compose-3DDC84?logo=android&logoColor=white" alt="Android: Kotlin and Compose">
  <img src="https://img.shields.io/badge/Backend-Python%20%2B%20FastAPI-009688?logo=fastapi&logoColor=white" alt="Backend: Python and FastAPI">
  <img src="https://img.shields.io/badge/Extension-Manifest%20V3-4285F4?logo=googlechrome&logoColor=white" alt="Extension: Manifest V3">
  <img src="https://img.shields.io/badge/Privacy-messages%20never%20stored-1E3A8A" alt="Privacy: messages never stored">
  <img src="https://img.shields.io/badge/Status-research%20prototype-A16207" alt="Status: research prototype">
</p>

<p align="center">
  <b>A scam is rarely one bad link. It is a message, then a link, then a payment.</b><br>
  FraudStrike checks each step <i>before</i> you act, connects them, and tells you in plain words why it is worried.
</p>

<p align="center">
  <img src="docs/app-home.png" width="23%" alt="Home screen">
  <img src="docs/app-block.png" width="23%" alt="A fake bank message is blocked">
  <img src="docs/app-safe.png" width="23%" alt="An official bank website is verified">
  <img src="docs/app-dark.png" width="23%" alt="Dark theme">
</p>

<p align="center">
  <a href="https://github.com/gaganrasineni08/FraudStrike/raw/main/download/FraudStrike.apk"><b>⬇ Download the Android app (APK)</b></a><br>
  Version 0.3.0 · 24 MB · Android 8.0 or newer · needs the server from the <a href="#quick-start">quick start</a>
</p>

<p align="center">
  <a href="#the-idea-catch-the-chain">The idea</a> ·
  <a href="#what-it-does">Features</a> ·
  <a href="#quick-start">Quick start</a> ·
  <a href="#how-it-works">How it works</a> ·
  <a href="#api">API</a> ·
  <a href="#privacy">Privacy</a> ·
  <a href="#limits-and-roadmap">Roadmap</a>
</p>

---

## The idea: catch the chain

Most tools judge one item at a time, and a careful scammer makes each item look ordinary. FraudStrike remembers the last 30 minutes, so an innocent-looking payment is no longer innocent when it follows a fake bank SMS.

The same three events, scored by this code with chain detection off and on:

| Step | What arrives | Checked alone | With chain detection |
|:--:|---|:--:|:--:|
| 1 | SMS from a mobile number: *"SBI alert: your account is suspended. Verify immediately…"* | 🔴 Block · 76 | 🔴 Block · 76 |
| 2 | The link inside it, with no bank name in the address | 🟡 Caution · 15 | 🔴 **Block · 71** |
| 3 | A ₹4,999 UPI request to an unknown trader | 🟢 Allow · 0 | 🟠 **Verify · 45** |

Step 3 is where the money leaves. On its own, nothing about it looks wrong.

> This is one worked example, not a benchmark. Measuring accuracy on labelled datasets is on the [roadmap](#limits-and-roadmap).

## What it does

| | |
|---|---|
| 💬 **Messages** | Compares the sender with the organisation it claims to be, and spots OTP/PIN requests, KYC threats, fake rewards and false urgency |
| 🔗 **Links** | Finds lookalike domains (`hdfcbnak.com`), brand names on unofficial sites, hidden redirects, new domains and certificate mismatches |
| 📷 **QR codes** | Reads the code on the phone, from the camera or a screenshot, and checks it before anything opens |
| 💸 **UPI payments** | Shows who really gets the money, and catches "enter your PIN to receive" tricks and personal IDs posing as banks |
| 📞 **Live context** | Warns if you are on a call or sharing your screen while paying, a common sign that someone is guiding you |
| 🧠 **Memory** | Recognises a domain, number or UPI ID that was part of an earlier scam |

### Every answer explains itself

No mystery score. Each result answers five questions: **who** it claims to be, **where** it really comes from, **what** it wants, **why** it is suspicious, and whether you **should** continue.

| Decision | Meaning |
|---|---|
| 🟢 **Allow** | No problems found |
| 🟡 **Caution** | Continue only if you were expecting this |
| 🟠 **Verify** | Stop and confirm through the official app or number first |
| 🔴 **Block** | Strong signs of a scam. One tap to call the 1930 cybercrime helpline |

If a check cannot finish, the result is Caution. It is never silently allowed.

### Three ways to use it

- **Android app.** Tap *Paste & check*, scan a QR, share from any app, or select text and choose *Check with FraudStrike*. UPI links can open here first, then pass to your payment app.
- **Browser extension.** Checks pages as they open in Chrome, Brave and Edge, and warns before you type a password on an unverified site.
- **API.** Three simple endpoints for your own project.

<p align="center"><img src="docs/extension-warning.png" width="62%" alt="The browser extension blocks a lookalike bank site"></p>

## Quick start

### 1. Start the server

Needs Python 3.

```bash
git clone https://github.com/gaganrasineni08/FraudStrike.git
cd FraudStrike/backend
python3 -m venv .venv && .venv/bin/pip install -r requirements.txt
.venv/bin/uvicorn app.main:app --port 8077
```

Open <http://127.0.0.1:8077/docs> for interactive API docs, or try a scam message:

```bash
curl -s localhost:8077/check/sms -H 'content-type: application/json' \
  -d '{"sender":"+919876543210","body":"Dear SBI customer, your account will be blocked today. Update KYC now: sbi-kyc-update.in/verify"}'
```

### 2. Add the browser extension

Open `chrome://extensions` (or `brave://extensions`), turn on **Developer mode**, click **Load unpacked** and choose the `extension/` folder.

### 3. Install the Android app

[Download FraudStrike.apk](https://github.com/gaganrasineni08/FraudStrike/raw/main/download/FraudStrike.apk), open it on your phone and allow installs from your browser when Android asks. Then connect it to your server:

- **Emulator:** works straight away. It finds the server on your computer.
- **Real phone:** start the server with `--host 0.0.0.0`, join the same Wi-Fi, and enter `<computer IP>:8077` in the app's Settings.

<details>
<summary>Build it yourself instead</summary>

Needs JDK 17 and the Android SDK (platform 35). Point `android/local.properties` at your SDK with `sdk.dir=/path/to/sdk`, then:

```bash
cd android
./gradlew assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

Release builds are signed with your local debug key, which is fine for installing on your own phone but not for an app store. If the downloaded version is already installed, uninstall it first, because the two are signed with different keys.

</details>

## How it works

```mermaid
flowchart TB
    A["📱 Android app"] --> API
    B["🌐 Browser extension"] --> API
    API["FastAPI"] --> S["SMS analyzer"]
    API --> U["URL analyzer<br/>+ live network checks"]
    API --> P["UPI analyzer"]
    S & U & P --> I["Identity check<br/>claimed vs. real"]
    I --> C["Chain tracker<br/>last 30 minutes"]
    C --> G[("Threat graph<br/>past scams")]
    G --> R["Risk engine<br/>+ device context"]
    R --> V["Decision<br/>+ explanation"]
```

| Part | Where | Job |
|---|---|---|
| Analyzers | [`backend/app/analyzers`](backend/app/analyzers) | Pull warning signs from messages, links and UPI payloads |
| Network inspector | [`network.py`](backend/app/analyzers/network.py) | Follows redirects, checks domain age and certificates, finds password and card forms. Refuses private addresses |
| Identity engine | [`provenance.py`](backend/app/engine/provenance.py) | Tests each piece of evidence against the organisation's official records |
| Chain tracker | [`chain.py`](backend/app/engine/chain.py) | Links message → link → payment |
| Threat graph | [`graph.py`](backend/app/engine/graph.py) | Remembers indicators from blocked scams (SQLite) |
| Risk engine | [`risk.py`](backend/app/engine/risk.py) | Scores the signals, decides and writes the explanation |
| Android app | [`android`](android) | Kotlin, Jetpack Compose, CameraX, ML Kit. Light and dark themes |
| Browser extension | [`extension`](extension) | Manifest V3, plain JavaScript, no build step |

A basic check runs locally on the server without touching the network. A **deep check** also visits the link safely from the server, never from your phone, and takes a few seconds.

## API

| Endpoint | Checks |
|---|---|
| `POST /check/sms` | `sender`, `body` |
| `POST /check/url` | `url` |
| `POST /check/upi` | `uri` (`upi://pay?…`), or payee details and collect requests |
| `GET /graph/stats` | Size of the threat graph |

Add `"deep": true` to a message or link for network checks, and the same `session_id` to related calls to turn on chain detection. A shortened reply to the message above:

```json
{
  "decision": "block",
  "score": 84,
  "passport": { "claimed_entity": "State Bank of India", "level": "mismatch" },
  "explanation": {
    "who": "Claims to be State Bank of India",
    "why": ["It claims to be State Bank of India but was sent from an ordinary mobile number. …"],
    "should": "Do not continue. This shows strong signs of a scam. …"
  }
}
```

| Setting | Purpose |
|---|---|
| `FRAUDSTRIKE_DB` | Where the threat graph is stored |
| `FRAUDSTRIKE_GRAPH_SALT` | Secret used to hash phone numbers and UPI IDs. **Set your own outside development** |

## Privacy

- **Message text is never stored,** on the server or the phone. It is analysed in memory and dropped.
- **Phone numbers from messages and UPI IDs are salted and hashed** before they enter the threat graph.
- **QR pictures stay on the phone.**
- **Call and screen-recording status** is sent only as yes or no.
- **You run the server.** Nothing goes to a FraudStrike cloud, because there isn't one. Deep checks do contact the link being checked and public domain records.

## Tests

```bash
cd backend && .venv/bin/python -m pytest -q
cd extension && node --test tests/logic.test.mjs
cd android && ./gradlew testDebugUnitTest
```

## Limits and roadmap

FraudStrike is a research prototype. It gives advice, not a guarantee.

- The official-records list covers a sample of 9 Indian organisations and must be verified before serious use.
- The app uses plain HTTP to reach a server on your own network. Use HTTPS for anything real.
- DNS rebinding is not fully blocked in the network inspector yet.

**Next**

- [ ] Accuracy evaluation on labelled datasets, with chain detection on and off
- [ ] Machine-learning classifiers alongside the rules
- [ ] Visual matching of fake login pages
- [ ] A larger, verified list of organisations

---

<p align="center">
  <b>Lost money to a scam in India?</b> Call <b>1930</b> right away or report it at <a href="https://cybercrime.gov.in">cybercrime.gov.in</a>.<br><br>
  Built by <a href="https://github.com/gaganrasineni08">Gagan Chowdary Rasineni</a>
</p>
