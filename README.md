# PreGuard

Pre-action fraud protection: checks links, SMS and UPI payments **before** the user acts, and explains the decision (Allow / Caution / Verify / Block) by answering WHO, WHERE, WHAT, WHY and SHOULD.

Proposal: https://claude.ai/artifact/GZCE865awfH5hsChqS31y9

## Status

Phase 1, step 1–5 (offline core) done:

| Part | File | What it does |
|---|---|---|
| Trusted Entity Registry | `backend/app/data/trusted_entities.json`, `registry.py` | Official domains, SMS sender headers, UPI IDs (sample — verify before evaluation) |
| URL analyzer | `backend/app/analyzers/url.py` | Official-domain check, lookalike/homoglyph domains, brand in unofficial domain, IP host, shorteners, risky TLDs, lure words |
| SMS analyzer | `backend/app/analyzers/sms.py` | Sender ID vs claimed brand, OTP/PIN requests (negation-aware), urgency/KYC/reward/authority cues, link extraction, OTP masking |
| UPI analyzer | `backend/app/analyzers/upi.py` | `upi://` parsing, collect-request "receive money" scam, brand → personal VPA, QR merchant-name mismatch, fee lures |
| Chain correlation | `backend/app/engine/chain.py` | Links SMS → link → payment within a 30-min window per session (RQ1); can be switched off for ablation |
| Risk engine | `backend/app/engine/risk.py` | Scores signals, adds device context (call, screen sharing), decides, builds the explanation |
| Network inspector | `backend/app/analyzers/network.py`, `deep_url.py` | Follows the real redirect chain (HTTP, meta-refresh, JS), domain age + registrar via RDAP, TLS certificate, password/card/OTP forms on the final page; refuses private addresses; failures → "incomplete" (Caution, never silent Allow) |
| API | `backend/app/main.py` | `POST /check/url`, `/check/sms`, `/check/upi` (add `"deep": true` for network checks) |

Not yet built: page rendering and visual brand matching, ML classifiers, threat graph storage, browser extension, Android app, evaluation scripts.

Known limits of the network checks: a deep check takes about 3–5 s live (the 300 ms target applies to the offline check, which apps should show first); DNS rebinding is not fully blocked yet (see `network.py`). Live test: `PREGUARD_LIVE=1 .venv/bin/python -m pytest -q`.

## Run

```bash
cd backend
python3 -m venv .venv && .venv/bin/pip install -r requirements.txt
.venv/bin/python -m pytest -q
.venv/bin/uvicorn app.main:app --reload
```

Then open http://127.0.0.1:8000/docs to try the endpoints.

Example:

```bash
curl -s localhost:8000/check/sms -H 'content-type: application/json' \
  -d '{"sender":"+919876543210","body":"Dear SBI customer, your account will be blocked today. Update KYC now: sbi-kyc-update.in/verify"}'
```

## Privacy rules (enforced in code)

- Message text and OTPs are analysed in memory and never stored; the chain tracker keeps only domains, claimed entity and score.
- OTP codes are masked (`mask_otp`) before anything is displayed or logged.
