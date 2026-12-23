// Renders a verdict into the five-question report. Uses textContent only:
// every string may come from a scam page or message.

import { MESSAGE_TITLES, TITLES } from "./logic.js";

const $ = (id) => document.getElementById(id);

function setText(id, text) {
  const el = $(id);
  if (el) el.textContent = text ?? "";
}

function fillList(id, items, build) {
  const ul = $(id);
  if (!ul) return;
  ul.replaceChildren(...items.map(build));
}

export function renderVerdict(verdict, { target = "", heroId = "hero", message = false } = {}) {
  const hero = $(heroId);
  if (!verdict || verdict.error) {
    hero.className = "card hero tone-error";
    setText("title", "Could not check");
    setText("should", verdict?.error ? `${verdict.error}. Start the FraudStrike server and try again.` : "");
    setText("score", "");
    setText("target", target);
    const qa = $("qa");
    if (qa) qa.hidden = true;
    return;
  }
  hero.className = `card hero tone-${verdict.decision}`;
  setText("title", (message ? MESSAGE_TITLES : TITLES)[verdict.decision] || verdict.decision);
  setText("target", target);
  setText("score", `Risk ${verdict.score}/100`);
  const e = verdict.explanation;
  setText("should", e.should);
  setText("who", e.who);
  setText("where", e.where);
  setText("what", e.what);
  fillList("why", e.why, (w) => Object.assign(document.createElement("li"), { textContent: w }));

  const ev = verdict.passport?.evidence || [];
  const box = $("evidence-box");
  if (box) box.hidden = ev.length === 0;
  fillList("evidence", ev, (item) => {
    const li = document.createElement("li");
    const dot = document.createElement("span");
    dot.className = `dot ${item.status}`;
    dot.title = item.status;
    li.append(dot, document.createTextNode(item.detail));
    return li;
  });
  const qa = $("qa");
  if (qa) qa.hidden = false;
}
