// FraudStrike content script (classic script: content scripts cannot be modules).
// 1. Shows a banner when the page's verdict is Caution (or the user chose to continue past a warning).
// 2. Warns when the user starts typing into a password / card / OTP field on a site
//    that FraudStrike has not verified.
(() => {
  if (window.top !== window) return;

  let verdict = null;
  let pending = true;
  let proceeded = false;
  let guardShown = false;

  const SENSITIVE = 'input[type=password], input[autocomplete^="cc-"], input[name*="card" i], ' +
                    'input[name*="cvv" i], input[name*="otp" i], input[name*="pin" i], input[id*="cvv" i]';

  function box(cls, title, text) {
    const el = document.createElement("div");
    el.className = `fraudstrike-box ${cls}`;
    el.setAttribute("role", "alert");
    const strong = document.createElement("strong");
    strong.textContent = title;
    const span = document.createElement("span");
    span.textContent = text;
    const close = document.createElement("button");
    close.textContent = "×";
    close.setAttribute("aria-label", "Dismiss");
    close.addEventListener("click", () => el.remove());
    el.append(strong, span, close);
    document.documentElement.append(el);
    return el;
  }

  function showBanner() {
    if (!verdict || document.querySelector(".fraudstrike-banner")) return;
    if (verdict.decision === "caution" || proceeded) {
      const reason = verdict.explanation?.why?.[0] || "";
      box("fraudstrike-banner", proceeded ? "FraudStrike: you chose to continue to a risky site." :
          "FraudStrike: be careful on this site.", " " + reason);
    }
  }

  function verified() {
    return verdict && !verdict.error && verdict.decision === "allow" &&
      verdict.passport?.level === "verified";
  }

  document.addEventListener("focusin", (event) => {
    const t = event.target;
    if (guardShown || !(t instanceof HTMLInputElement) || !t.matches(SENSITIVE)) return;
    if (verified()) return;
    if (verdict?.decision === "allow" && !pending) return; // checked, nothing found
    guardShown = true;
    const text = pending
      ? " FraudStrike is still checking this site. Wait a moment before typing passwords, card details or codes."
      : " This site is not a verified bank or payment site. Only enter passwords, card details or codes if you opened it yourself from a trusted source.";
    box("fraudstrike-guard", "FraudStrike:", text);
  }, true);

  chrome.runtime.onMessage.addListener((msg) => {
    if (msg.type !== "verdict") return;
    verdict = msg.verdict;
    pending = msg.pending;
    proceeded = msg.proceeded;
    showBanner();
  });

  chrome.runtime.sendMessage({ type: "getVerdict" }, (state) => {
    if (chrome.runtime.lastError || !state) return;
    verdict = state.verdict;
    pending = state.pending;
    proceeded = verdict && ["block", "verify"].includes(verdict.decision);
    showBanner();
  });
})();
