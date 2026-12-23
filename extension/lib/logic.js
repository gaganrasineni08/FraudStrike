// Pure helpers (no chrome.* APIs) so they can be unit-tested with `node --test`.

export const DEFAULT_SETTINGS = { apiBase: "http://127.0.0.1:8077", deep: true, enabled: true };

/** What the extension does with a verdict while a page is opening. */
export function actionFor(decision) {
  if (decision === "block" || decision === "verify") return "interstitial";
  if (decision === "caution") return "banner";
  return "none";
}

/** Toolbar badge for a verdict (or for the server being unreachable). */
export function badgeFor(verdict) {
  if (!verdict) return { text: "", color: "#888888" };
  if (verdict.error) return { text: "off", color: "#888888" };
  switch (verdict.decision) {
    case "block": return { text: "!", color: "#c62828" };
    case "verify": return { text: "?", color: "#ef6c00" };
    case "caution": return { text: "•", color: "#f9a825" };
    default:
      return verdict.passport?.level === "verified"
        ? { text: "✓", color: "#2e7d32" }
        : { text: "", color: "#888888" };
  }
}

export function hostOf(url) {
  try { return new URL(url).hostname.toLowerCase(); } catch { return null; }
}

/** Pages the extension must never check: non-web pages and FraudStrike's own server. */
export function shouldSkip(url, apiBase) {
  if (!/^https?:\/\//i.test(url || "")) return true;
  const host = hostOf(url);
  if (!host) return true;
  const api = hostOf(apiBase);
  try {
    if (api && new URL(url).origin === new URL(apiBase).origin) return true;
  } catch { /* ignore */ }
  return host === "localhost" && api === "localhost";
}

/** Higher number = more serious; used so a later, weaker result never hides an earlier warning. */
export function rank(decision) {
  return { allow: 0, caution: 1, verify: 2, block: 3 }[decision] ?? -1;
}

/** Keep the more serious of two verdicts; a deep (network) result replaces a quick one of equal rank. */
export function merge(previous, next) {
  if (!previous || previous.error) return next;
  if (next.error) return previous;
  return rank(next.decision) >= rank(previous.decision) ? next : previous;
}

export const TITLES = {
  block: "Dangerous site blocked",
  verify: "Check before you continue",
  caution: "Be careful on this site",
  allow: "No problems found",
};

/** Pasted messages are not sites, so they need their own wording. */
export const MESSAGE_TITLES = { ...TITLES, block: "Stop: likely a scam", caution: "Be careful with this message" };
