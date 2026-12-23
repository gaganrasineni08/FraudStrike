import { renderVerdict } from "./lib/render.js";

const id = new URLSearchParams(location.search).get("id");
const key = `report:${id}`;
const report = (await chrome.storage.session.get(key))[key];
const tab = await chrome.tabs.getCurrent();

if (!report) {
  renderVerdict({ error: "This warning has expired" });
} else {
  renderVerdict(report.verdict, { target: report.text ? "Pasted message" : report.url, message: !!report.text });
  document.title = `FraudStrike – ${document.getElementById("title").textContent}`;

  const isWarning = report.mode === "warning";
  const proceedBox = document.getElementById("proceed-box");
  const leave = document.getElementById("leave");

  if (report.url && (isWarning || report.verdict.decision !== "allow")) {
    proceedBox.hidden = false;
  }
  if (!isWarning) {
    leave.textContent = "Close";
    if (report.url && report.verdict.decision === "allow") {
      const open = Object.assign(document.createElement("button"), { textContent: "Open link" });
      open.addEventListener("click", () => chrome.tabs.update(tab.id, { url: report.url }));
      leave.after(open);
    }
  }

  const understand = document.getElementById("understand");
  const proceed = document.getElementById("proceed");
  understand.addEventListener("change", () => { proceed.disabled = !understand.checked; });
  proceed.addEventListener("click", () => chrome.runtime.sendMessage({ type: "proceed", id, tabId: tab.id }));

  leave.addEventListener("click", () => {
    if (isWarning) chrome.runtime.sendMessage({ type: "leave", tabId: tab.id });
    else chrome.tabs.remove(tab.id);
  });
}
