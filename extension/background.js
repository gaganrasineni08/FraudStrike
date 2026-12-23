// FraudStrike background service worker.
// Checks every top-level page as it starts loading: a fast offline check first,
// then the deep (network) check. Block/Verify -> full warning page; Caution -> banner.
// State lives in chrome.storage.session because service workers are short-lived.

import { checkSms, checkUrl, getSettings } from "./lib/api.js";
import { actionFor, badgeFor, hostOf, merge, shouldSkip } from "./lib/logic.js";

const WARNING_PAGE = chrome.runtime.getURL("warning.html");

const sget = async (key, fallback) => (await chrome.storage.session.get(key))[key] ?? fallback;
const sset = (key, value) => chrome.storage.session.set({ [key]: value });

async function setBadge(tabId, verdict) {
  const { text, color } = badgeFor(verdict);
  try {
    await chrome.action.setBadgeText({ tabId, text });
    await chrome.action.setBadgeBackgroundColor({ tabId, color });
  } catch { /* tab may be gone */ }
}

async function openReport(report, { tabId, newTab = false }) {
  const id = crypto.randomUUID();
  await sset(`report:${id}`, report);
  const url = `${WARNING_PAGE}?id=${id}`;
  if (newTab) await chrome.tabs.create({ url });
  else await chrome.tabs.update(tabId, { url });
}

async function proceededHosts() {
  return new Set(await sget("proceeded", []));
}

/** Apply a verdict to a tab. Returns false when the navigation is stale or was stopped. */
async function apply(tabId, url, nav, verdict, final) {
  const state = await sget(`tab:${tabId}`);
  if (!state || state.nav !== nav) return false; // the user has already moved on
  const merged = merge(state.verdict, verdict);
  await sset(`tab:${tabId}`, { ...state, verdict: merged, pending: !final && !verdict.error });
  await setBadge(tabId, merged);
  if (merged.error) return true;

  const action = actionFor(merged.decision);
  const host = hostOf(url);
  if (action === "interstitial" && !(await proceededHosts()).has(host)) {
    await openReport({ url, verdict: merged, mode: "warning", tabId }, { tabId });
    return false;
  }
  chrome.tabs.sendMessage(tabId, { type: "verdict", verdict: merged, pending: !final,
                                   proceeded: action === "interstitial" }).catch(() => {});
  return true;
}

chrome.webNavigation.onBeforeNavigate.addListener(async (details) => {
  if (details.frameId !== 0) return;
  const settings = await getSettings();
  if (!settings.enabled || shouldSkip(details.url, settings.apiBase)) return;

  const nav = crypto.randomUUID();
  await sset(`tab:${details.tabId}`, { url: details.url, nav, verdict: null, pending: true });
  await setBadge(details.tabId, null);

  const quick = await checkUrl(details.url);
  const goOn = await apply(details.tabId, details.url, nav, quick, !settings.deep);
  if (!goOn || quick.error || !settings.deep) return;

  const deep = await checkUrl(details.url, { deep: true });
  await apply(details.tabId, details.url, nav, deep, true);
});

chrome.tabs.onRemoved.addListener((tabId) => chrome.storage.session.remove(`tab:${tabId}`));

// ---------- messages from the content script, popup and warning page ----------

chrome.runtime.onMessage.addListener((msg, sender, reply) => {
  (async () => {
    const tabId = msg.tabId ?? sender.tab?.id;
    switch (msg.type) {
      case "getVerdict": {
        const state = await sget(`tab:${tabId}`);
        reply(state && hostOf(state.url) === hostOf(sender.tab?.url || state.url) ? state : null);
        break;
      }
      case "proceed": {
        const report = await sget(`report:${msg.id}`);
        if (!report) return reply(false);
        const hosts = await proceededHosts();
        hosts.add(hostOf(report.url));
        await sset("proceeded", [...hosts]);
        await chrome.tabs.update(tabId, { url: report.url });
        reply(true);
        break;
      }
      case "leave":
        await chrome.tabs.update(tabId, { url: "chrome://newtab/" });
        reply(true);
        break;
      default:
        reply(null);
    }
  })();
  return true; // async reply
});

// ---------- right-click menu ----------

chrome.runtime.onInstalled.addListener(() => {
  chrome.contextMenus.create({ id: "pg-link", title: "Check this link with FraudStrike", contexts: ["link"] });
  chrome.contextMenus.create({ id: "pg-text", title: "Check this message with FraudStrike", contexts: ["selection"] });
});

chrome.contextMenus.onClicked.addListener(async (info) => {
  if (info.menuItemId === "pg-link") {
    const verdict = await checkUrl(info.linkUrl, { deep: true });
    await openReport({ url: info.linkUrl, verdict, mode: "report" }, { newTab: true });
  } else if (info.menuItemId === "pg-text") {
    const verdict = await checkSms("", info.selectionText || "", { deep: true });
    await openReport({ text: true, verdict, mode: "report" }, { newTab: true });
  }
});
