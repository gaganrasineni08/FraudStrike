import assert from "node:assert/strict";
import { test } from "node:test";

import { actionFor, badgeFor, merge, shouldSkip } from "../lib/logic.js";

const API = "http://127.0.0.1:8077";

test("block and verify open the warning page, caution shows a banner", () => {
  assert.equal(actionFor("block"), "interstitial");
  assert.equal(actionFor("verify"), "interstitial");
  assert.equal(actionFor("caution"), "banner");
  assert.equal(actionFor("allow"), "none");
});

test("never checks non-web pages or the FraudStrike server itself", () => {
  assert.ok(shouldSkip("chrome://newtab/", API));
  assert.ok(shouldSkip("chrome-extension://abc/warning.html", API));
  assert.ok(shouldSkip("http://127.0.0.1:8077/docs", API));
  assert.ok(!shouldSkip("https://example.com/", API));
  assert.ok(!shouldSkip("http://127.0.0.1:9999/", API));
});

test("a later weaker result never hides an earlier warning", () => {
  const quick = { decision: "verify", score: 50 };
  const deepAllow = { decision: "allow", score: 0 };
  const deepBlock = { decision: "block", score: 90 };
  assert.equal(merge(quick, deepAllow), quick);
  assert.equal(merge(quick, deepBlock), deepBlock);
  assert.equal(merge(null, quick), quick);
  assert.equal(merge(quick, { error: "timed out" }), quick);
});

test("badge reflects verdict", () => {
  assert.equal(badgeFor({ decision: "block" }).text, "!");
  assert.equal(badgeFor({ decision: "allow", passport: { level: "verified" } }).text, "✓");
  assert.equal(badgeFor({ decision: "allow", passport: { level: "unverified" } }).text, "");
  assert.equal(badgeFor({ error: "x" }).text, "off");
});
