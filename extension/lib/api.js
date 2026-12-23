// Talks to the FraudStrike backend. Only the URL (or the pasted message) is sent,
// and by default only to the local server on this computer.

import { DEFAULT_SETTINGS } from "./logic.js";

export async function getSettings() {
  const stored = await chrome.storage.local.get("settings");
  return { ...DEFAULT_SETTINGS, ...(stored.settings || {}) };
}

export async function saveSettings(patch) {
  const settings = { ...(await getSettings()), ...patch };
  await chrome.storage.local.set({ settings });
  return settings;
}

export async function sessionId() {
  const { sessionId } = await chrome.storage.local.get("sessionId");
  if (sessionId) return sessionId;
  const id = crypto.randomUUID();
  await chrome.storage.local.set({ sessionId: id });
  return id;
}

async function post(path, body, timeoutMs) {
  const { apiBase } = await getSettings();
  const ctrl = new AbortController();
  const timer = setTimeout(() => ctrl.abort(), timeoutMs);
  try {
    const res = await fetch(apiBase.replace(/\/$/, "") + path, {
      method: "POST",
      headers: { "content-type": "application/json" },
      body: JSON.stringify({ ...body, session_id: await sessionId() }),
      signal: ctrl.signal,
    });
    if (!res.ok) return { error: `server returned ${res.status}` };
    return await res.json();
  } catch (e) {
    return { error: e.name === "AbortError" ? "timed out" : "FraudStrike server is not reachable" };
  } finally {
    clearTimeout(timer);
  }
}

export function checkUrl(url, { deep = false } = {}) {
  return post("/check/url", { url, deep }, deep ? 15000 : 3000);
}

export function checkSms(sender, body, { deep = false } = {}) {
  return post("/check/sms", { sender, body, deep }, deep ? 20000 : 3000);
}

export async function serverOnline() {
  const { apiBase } = await getSettings();
  try {
    const r = await fetch(apiBase.replace(/\/$/, "") + "/health");
    return r.ok;
  } catch {
    return false;
  }
}
