import { checkSms, checkUrl, getSettings, saveSettings, serverOnline } from "./lib/api.js";
import { MESSAGE_TITLES, shouldSkip } from "./lib/logic.js";
import { renderVerdict } from "./lib/render.js";

const $ = (id) => document.getElementById(id);
const [tab] = await chrome.tabs.query({ active: true, currentWindow: true });
const settings = await getSettings();

// ---------- server status ----------
serverOnline().then((ok) => {
  $("server").textContent = ok ? "● server online" : "● server offline";
  $("server").style.color = ok ? "var(--allow)" : "var(--block)";
});

// ---------- tabs ----------
for (const name of ["site", "msg"]) {
  $(`tab-${name}`).addEventListener("click", () => {
    for (const other of ["site", "msg"]) {
      $(`tab-${other}`).setAttribute("aria-selected", String(other === name));
      $(`panel-${other}`).hidden = other !== name;
    }
  });
}

// ---------- this site ----------
async function showSite() {
  if (!tab?.url || shouldSkip(tab.url, settings.apiBase)) {
    $("title").textContent = "Nothing to check on this page";
    $("recheck").hidden = true;
    return;
  }
  const key = `tab:${tab.id}`;
  const state = (await chrome.storage.session.get(key))[key];
  if (state?.verdict) {
    renderVerdict(state.verdict, { target: state.url });
    if (state.pending) $("should").textContent += " (deep check still running…)";
  } else {
    $("target").textContent = tab.url;
  }
}

$("recheck").addEventListener("click", async () => {
  $("recheck").disabled = true;
  $("title").textContent = "Checking…";
  const verdict = await checkUrl(tab.url, { deep: settings.deep });
  renderVerdict(verdict, { target: tab.url });
  $("recheck").disabled = false;
});

// ---------- message check ----------
$("check-msg").addEventListener("click", async () => {
  const body = $("body").value.trim();
  if (!body) return;
  $("check-msg").disabled = true;
  const out = $("msg-result");
  out.textContent = "Checking…";
  const verdict = await checkSms($("sender").value.trim(), body, { deep: settings.deep });
  out.textContent = "";
  const card = document.createElement("div");
  card.className = `card hero tone-${verdict.error ? "error" : verdict.decision}`;
  const h = Object.assign(document.createElement("h1"), {
    textContent: verdict.error ? "Could not check" : MESSAGE_TITLES[verdict.decision] });
  const p = Object.assign(document.createElement("p"), {
    textContent: verdict.error ? verdict.error : verdict.explanation.should });
  const ul = document.createElement("ul");
  for (const w of verdict.explanation?.why || []) ul.append(Object.assign(document.createElement("li"), { textContent: w }));
  card.append(h, p, ul);
  out.append(card);
  $("check-msg").disabled = false;
});

// ---------- settings ----------
$("enabled").checked = settings.enabled;
$("deep").checked = settings.deep;
$("apiBase").value = settings.apiBase;
$("save").addEventListener("click", async () => {
  await saveSettings({ enabled: $("enabled").checked, deep: $("deep").checked,
                       apiBase: $("apiBase").value.trim() || settings.apiBase });
  $("saved").textContent = "Saved";
});

showSite();
