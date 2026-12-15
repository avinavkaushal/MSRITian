import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import test from "node:test";
import { runInNewContext } from "node:vm";

const script = readFileSync(new URL("../../main/assets/probe/read.js", import.meta.url), "utf8");

function probe(values, { incognito = true, frame = false } = {}) {
  const window = {};
  window.top = frame ? {} : window;
  const messages = [];
  runInNewContext(script, {
    window,
    document: {
      querySelectorAll(selector) {
        assert.ok(incognito && !frame, "unexpected DOM access");
        assert.equal(selector, "td");
        return values.map(textContent => ({ textContent }));
      }
    },
    browser: {
      extension: { inIncognitoContext: incognito },
      runtime: {
        sendNativeMessage(name, payload) {
          assert.equal(name, "privatebridge");
          messages.push({ ...payload });
          return Promise.resolve();
        }
      }
    }
  });
  return messages;
}

const context = { inIncognitoContext: true, isTopWindow: true };

test("preserves zero, pending and fractional marks from the DOM", () => {
  assert.deepEqual(probe(["0", "  ", "28.5"]), [{ ...context, marks: "[0,null,28.5]" }]);
  assert.equal(probe(["0", "0", "29"])[0].marks, "[0,0,29]");
});

test("rejects invalid cells and unexpected counts without sending raw values", () => {
  for (const value of ["invalid", "NaN", "Infinity", "0x0", "1e3", "9".repeat(400)]) {
    assert.deepEqual(probe(["0", value, "28.5"]), [context]);
  }
  assert.deepEqual(probe(["0", ""]), [context]);
  assert.deepEqual(probe(["0", "", "28.5", ""]), [context]);
});

test("never reads marks outside a private top-level document", () => {
  assert.deepEqual(probe([], { incognito: false }), [{ ...context, inIncognitoContext: false }]);
  assert.deepEqual(probe([], { frame: true }), []);
});
