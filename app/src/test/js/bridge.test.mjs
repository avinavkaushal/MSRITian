import assert from "node:assert/strict";
import { createHash } from "node:crypto";
import { readFileSync } from "node:fs";
import test from "node:test";
import { runInNewContext } from "node:vm";

const parseSrc = readFileSync(
  new URL("../../main/assets/extension/parse.js", import.meta.url),
  "utf8",
);
const bridgeSrc = readFileSync(
  new URL("../../main/assets/extension/bridge.js", import.meta.url),
  "utf8",
);

function makeTable(rowsSpec) {
  const rows = rowsSpec.map(row => ({
    cells: row.map(cell => {
      if (typeof cell === "string") {
        return { textContent: cell, querySelector: () => null };
      }
      return {
        textContent: cell.text,
        querySelector(sel) {
          if (sel === "a[href]" && cell.href != null) {
            return {
              href: cell.href,
              getAttribute: attr => (attr === "href" ? cell.href : null),
            };
          }
          return null;
        },
      };
    }),
  }));
  return { rows, querySelector: () => null };
}

// Minimal synthetic DOM used to exercise parser structure without a browser.
// Image attributes are deliberately absent from text traversal.
function domElement(tag, ...parts) {
  const node = {
    nodeType: 1,
    tagName: tag.toUpperCase(),
    childNodes: [],
    children: [],
    parentElement: null,
    querySelector(selector) {
      return this.querySelectorAll(selector)[0] ?? null;
    },
    querySelectorAll(selector) {
      const wanted = selector.split(",").map(value => value.trim().toUpperCase());
      const found = [];
      const walk = element => {
        for (const child of element.children) {
          if (wanted.includes(child.tagName)) found.push(child);
          walk(child);
        }
      };
      walk(this);
      return found;
    },
  };
  for (const part of parts) {
    const child = typeof part === "string" ? { nodeType: 3, textContent: part } : part;
    if (child.nodeType === 1) {
      child.parentElement = node;
      node.children.push(child);
    }
    node.childNodes.push(child);
  }
  Object.defineProperty(node, "textContent", {
    get() {
      return this.childNodes.map(child => child.textContent).join("");
    },
  });
  return node;
}

function makeCourseDoc(attSlots, marksSpec, extraSelectors = {}) {
  return {
    attDoc: {
      body: { textContent: "Attendance" },
      querySelector: sel => extraSelectors[sel] ?? null,
      querySelectorAll: () => [makeTable([["Sl", "Date", "Time", "Status"], ...attSlots])],
    },
    marksDoc: {
      body: { textContent: "CIE" },
      querySelector: sel => extraSelectors[sel] ?? null,
      querySelectorAll: () => [makeTable(marksSpec)],
    },
  };
}

function runBridge({
  origin = "https://parents.msrit.edu",
  pathname = "/newparents/index.php",
  incognito = true,
  frame = false,
  bodyText = "Student Ref: 1MS24ZZ000",
  selectors = {},
  forms = [],
  tables = [],
  links = [],
  fetchImpl,
  domParserDocs = new Map(),
  immediateTimeoutMatchMs = null,
  createElementImpl,
} = {}) {
  const href = origin + pathname;
  const messages = [];
  const portMessages = [];
  const listeners = {};
  const scheduledTimeouts = [];
  let portListener = null;
  let connected = false;
  let disconnected = false;
  const windowObj = {
    innerHeight: 800,
    addEventListener(type, fn) {
      listeners[type] = fn;
    },
  };
  windowObj.top = frame ? {} : windowObj;

  const documentObj = {
    forms,
    body: { textContent: bodyText, innerText: bodyText },
    createElement: createElementImpl,
    querySelector(sel) {
      return selectors[sel] ?? null;
    },
    querySelectorAll(sel) {
      assert.ok(incognito && !frame, "must not query DOM outside private top-level window");
      if (sel === "a[href]") return links;
      assert.equal(sel, "table");
      return tables;
    },
  };

  class FakeDOMParser {
    parseFromString(html, mime) {
      assert.equal(mime, "text/html");
      return domParserDocs.get(html) ?? {
        body: { textContent: "" },
        querySelector: () => null,
        querySelectorAll: () => [],
      };
    }
  }

  function trackedSetTimeout(fn, ms = 0, ...args) {
    scheduledTimeouts.push(ms);
    if (immediateTimeoutMatchMs !== null && ms === immediateTimeoutMatchMs) {
      return setTimeout(fn, 0, ...args);
    }
    return setTimeout(fn, ms, ...args);
  }

  runInNewContext(`${parseSrc}\n${bridgeSrc}`, {
    window: windowObj,
    document: documentObj,
    location: {
      origin,
      href,
      protocol: new URL(href).protocol,
      hostname: new URL(href).hostname,
      port: new URL(href).port,
      pathname: new URL(href).pathname,
    },
    Event: globalThis.Event ?? class Event {
      constructor(type, init = {}) {
        this.type = type;
        this.bubbles = Boolean(init.bubbles);
      }
    },
    URL,
    AbortController,
    performance,
    DOMParser: FakeDOMParser,
    setTimeout: trackedSetTimeout,
    clearTimeout,
    fetch: fetchImpl ?? (() => {
      throw new Error("unexpected fetch");
    }),
    browser: {
      extension: { inIncognitoContext: incognito },
      runtime: {
        connectNative(name) {
          assert.equal(name, "geckocourse");
          connected = true;
          return {
            onMessage: {
              addListener(fn) {
                portListener = fn;
              },
            },
            onDisconnect: { addListener() {} },
            postMessage(payload) {
              assert.ok(!disconnected, "must not postMessage after disconnect");
              const clone = structuredClone(payload);
              portMessages.push(clone);
              messages.push(clone);
            },
            disconnect() {
              disconnected = true;
            },
          };
        },
        sendNativeMessage(name, payload) {
          assert.equal(name, "geckocourse");
          messages.push(structuredClone(payload));
          return Promise.resolve();
        },
      },
    },
  });

  return {
    messages,
    portMessages,
    scheduledTimeouts,
    isConnected: () => connected,
    isDisconnected: () => disconnected,
    firePageHide: () => listeners.pagehide?.(),
    triggerRead: async (code, readId) => {
      assert.ok(portListener, "port listener must be registered");
      portListener(readId == null ? { type: "readCourse", code } : { type: "readCourse", code, readId });
      await new Promise(resolve => setTimeout(resolve, 15));
    },
    triggerReadSemester: async (codes, readId = 1, waitMs = 20, pairCourseReads = false) => {
      assert.ok(portListener, "port listener must be registered");
      portListener({ type: "readSemester", codes, readId, pairCourseReads });
      await new Promise(resolve => setTimeout(resolve, waitMs));
    },
    triggerCancel: (readId = 1) => {
      assert.ok(portListener, "port listener must be registered");
      portListener({ type: "cancelRead", readId });
    },
    sendPortMessage: async (msg, waitMs = 10) => {
      assert.ok(portListener, "port listener must be registered");
      portListener(msg);
      await new Promise(resolve => setTimeout(resolve, waitMs));
    },
  };
}

function threeCourseFixtures(origin = "https://parents.msrit.edu", prefix = "/newparents/index.php") {
  const dashboardTable = makeTable([
    ["Course Code", "Course Name", "Type", "Instructor", "Attendance", "CIE"],
    [
      "CS301",
      "Fictional Systems",
      "Theory",
      "Dr. A",
      { text: "89.5%", href: `${origin}${prefix}?att=cs301` },
      { text: "28.5/40", href: `${origin}${prefix}?cie=cs301` },
    ],
    [
      "CSL302",
      "Fictional Systems Lab",
      "Lab",
      "Dr. B",
      { text: "82.5%", href: `${origin}${prefix}?att=csl302` },
      { text: "41/50", href: `${origin}${prefix}?cie=csl302` },
    ],
    [
      "HS303",
      "Fictional Seminar",
      "Seminar",
      "Dr. C",
      { text: "100%", href: `${origin}${prefix}?att=hs303` },
      { text: "0/20", href: `${origin}${prefix}?cie=hs303` },
    ],
  ]);

  const cs301 = makeCourseDoc(
    [
      ["1", "04-May-2026", "09:00 AM - 09:55 AM", "Present"],
      ["2", "05/05/2026", "13:00 to 14:50", "Absent"],
    ],
    [
      ["Quiz", "Lab", "Project", "CIE", "Attendance", "Eligible"],
      ["0/10", "28.5/30", "Pending", "28.5/40", "89.5%", "Yes"],
    ],
  );
  const csl302 = makeCourseDoc(
    [
      ["1", "06-May-2026", "02:00 PM - 03:50 PM", "Present"],
      ["2", "08-May-2026", "09:00 AM - 10:50 AM", "Absent"],
    ],
    [
      ["Record", "Lab Test", "Viva", "CIE", "Attendance", "Eligible"],
      ["10/10", "31/40", "-", "41/50", "82.5%", "No"],
    ],
  );
  const hs303 = makeCourseDoc(
    [["1", "07-May-2026", "11:00 AM - 11:55 AM", "Present"]],
    [
      ["Report", "Presentation", "CIE", "Attendance", "Eligible"],
      ["0/20", "Not Published", "0/20", "100%", "Yes"],
    ],
  );

  const docs = new Map([
    ["ATT_CS301", cs301.attDoc],
    ["CIE_CS301", cs301.marksDoc],
    ["ATT_CSL302", csl302.attDoc],
    ["CIE_CSL302", csl302.marksDoc],
    ["ATT_HS303", hs303.attDoc],
    ["CIE_HS303", hs303.marksDoc],
  ]);

  const htmlByQuery = new Map([
    ["att=cs301", "ATT_CS301"],
    ["cie=cs301", "CIE_CS301"],
    ["att=csl302", "ATT_CSL302"],
    ["cie=csl302", "CIE_CSL302"],
    ["att=hs303", "ATT_HS303"],
    ["cie=hs303", "CIE_HS303"],
  ]);

  return { dashboardTable, docs, htmlByQuery };
}

test("mixed attendance clocks preserve repeated units and isolate unresolved times", () => {
  const parser = runInNewContext(`${parseSrc}; CourseParser`);
  const read = (...ranges) => parser.attendance([makeTable([
    ["Sl", "Date", "Time", "Status"],
    ...ranges.map((range, i) => [String(i + 1), "04-May-2026", range, "Absent"]),
  ])]);
  assert.deepEqual(structuredClone(read("13:45 TO 03:35", "15:35 TO 04:30")), [
    ["2026-05-04", 825, 935, false],
    ["2026-05-04", 935, 990, false],
  ]);
  assert.equal(read("14:40 TO 03:35", "14:40 TO 15:35").length, 2);
  for (const range of ["14:40 TO 03:35 AM", "2:40 PM TO 03:35", "14:40 TO 03:36",
                       "11:40 TO 12:35 AM", "14:40 TO 14:40", "14:40 TO 13:45"]) {
    assert.deepEqual(structuredClone(read(range)[0].slice(1, 3)), [-1, -1]);
  }
});

test("attendance diagnostics distinguish invalid records without echoing cells", () => {
  const parser = runInNewContext(`${parseSrc}; CourseParser`);
  const header = ["Sl", "Date", "Time", "Status"];
  const row = ["1", "04-May-2026", "09:00 - 10:00", "Present"];
  for (const [reason, rows] of [
    ["HEADER", [["Other"]]], ["EMPTY", [header, ["No records"]]],
    ["COLUMNS", [header, row.slice(1)]], ["INDEX", [header, row.with(0, "-")]],
    ["DATE", [header, row.with(1, "31-Feb-2026")]],
    ["STATUS", [header, row.with(3, "Pending")]],
    ["STATUS", [header, row.with(3, "P")]],
    ["STATUS", [header, row.with(3, "A")]],
  ]) {
    assert.throws(() => parser.attendance([makeTable(rows)]), { message: "ATT_" + reason });
  }
  assert.throws(() => parser.attendance([]), { message: "ATT_NO_TABLE" });
});

test("CourseParser preserves zero, pending, inapplicable, fractional marks, slots, and rejects malformed cells", () => {
  const parser = runInNewContext(`${parseSrc}; ({...CourseParser, suggestedSemester})`);

  const att1 = makeTable([
    ["Sl", "Date", "Time", "Status"],
    ["1", "04-May-2026", "09:00 AM - 09:55 AM", "Present"],
  ]);
  const att2 = makeTable([
    ["Sl", "Date", "Time", "Status"],
    ["2", "05/05/2026", "13:00 to 14:50", "Absent"],
  ]);
  assert.deepEqual(structuredClone(parser.attendance([att1, att2])), [
    ["2026-05-04", 540, 595, true],
    ["2026-05-05", 780, 890, false],
  ]);
  assert.throws(() => parser.attendance([att1, att1]), /ATT_DUPLICATE/);
  assert.throws(() => parser.attendance([makeTable([
    ["Sl", "Date", "Time", "Status"],
    ["1", "30-Feb-2026", "09:00 AM - 09:55 AM", "Present"],
  ])]));

  const marksTable = makeTable([
    ["Quiz", "Lab", "Project", "Extra", "Note", "CIE", "Attendance", "Eligible"],
    ["0 / 10", "28.5 / 30", "Pending", "NA", "-", "28.5 / 40", "89.5%", "Yes"],
  ]);
  const parsed = structuredClone(parser.marks([marksTable]));
  assert.deepEqual(parsed, {
    marks: [
      ["Quiz", "PUBLISHED", 0, 10],
      ["Lab", "PUBLISHED", 28.5, 30],
      ["Project", "PENDING", null, null],
      ["Extra", "INAPPLICABLE", null, null],
      ["Note", "UNAVAILABLE", null, null],
    ],
    final: [28.5, 40],
  });

  for (const bad of ["invalid", "NaN", "Infinity", "20/10", "0/0", "25"]) {
    assert.throws(() => parser.marks([makeTable([
      ["Quiz", "CIE", "Attendance"],
      [bad, "20/40", "85%"],
    ])]));
  }
  assert.equal(parser.suggestedSemester("Ref 1MS24ZZ000", new Date(2026, 11, 14)), 0);
  assert.equal(parser.suggestedSemester("Current semester: 03", new Date(2026, 11, 14)), 3);
});

test("bridge never accesses DOM outside private top-level window", () => {
  const nonIncognito = runBridge({ incognito: false });
  assert.deepEqual(nonIncognito.messages, [
    { type: "contextError", inIncognitoContext: false, isTopWindow: true },
  ]);
  assert.equal(nonIncognito.isConnected(), false);

  const iframe = runBridge({ frame: true });
  assert.deepEqual(iframe.messages, []);
  assert.equal(iframe.isConnected(), false);
});

test("bridge stays passive on login/captcha pages and emits notice on 403/429 pages", () => {
  const login = runBridge({
    selectors: { "input[type=password],input[name*=captcha i],input[autocomplete=one-time-code]": {} },
    bodyText: "Enter USN and Date of Birth and Security Code",
  });
  assert.deepEqual(login.messages, []);
  assert.equal(login.isConnected(), false);

  const denied = runBridge({ bodyText: "403 Forbidden: Access Denied" });
  assert.deepEqual(denied.messages, [
    { type: "pageNotice", inIncognitoContext: true, isTopWindow: true, code: "ACCESS_DENIED" },
  ]);

  const throttled = runBridge({ bodyText: "Too Many Requests" });
  assert.deepEqual(throttled.messages, [
    { type: "pageNotice", inIncognitoContext: true, isTopWindow: true, code: "RATE_LIMITED" },
  ]);
});

test("selecting one course fetches only that course sequentially without credentials/cookies", async () => {
  const origin = "https://parents.msrit.edu";
  const { dashboardTable, docs, htmlByQuery } = threeCourseFixtures(origin);

  const fetched = [];
  const session = runBridge({
    origin,
    pathname: "/newparents/index.php",
    tables: [dashboardTable],
    domParserDocs: docs,
    fetchImpl: async (url, opts) => {
      fetched.push({ url, opts });
      for (const [query, html] of htmlByQuery.entries()) {
        if (url.includes(query)) {
          return { ok: true, status: 200, type: "basic", headers: { get: () => "text/html" }, text: async () => html };
        }
      }
      throw new Error("unexpected course URL: " + url);
    },
  });

  assert.equal(session.messages.length, 1);
  assert.equal(session.portMessages.length, 1);
  assert.equal(session.portMessages[0].type, "roster");
  assert.equal(session.portMessages[0].incomplete, false);
  assert.deepEqual(
    session.portMessages[0].courses.map(c => c.code),
    ["CS301", "CSL302", "HS303"],
  );
  assert.equal(fetched.length, 0, "must not fetch any detail page before user action");

  await session.triggerRead("CS301");

  assert.equal(fetched.length, 2);
  assert.equal(fetched[0].url, `${origin}/newparents/index.php?att=cs301`);
  assert.equal(fetched[1].url, `${origin}/newparents/index.php?cie=cs301`);
  assert.equal(fetched[0].opts.credentials, "same-origin");
  assert.equal(fetched[0].opts.redirect, "manual");
  assert.equal(fetched[0].opts.cache, "no-store");

  assert.equal(session.portMessages.length, 2);
  const msg = session.portMessages[1];
  assert.equal(msg.type, "coursePayload");
  assert.equal(typeof msg.payload, "string");
  msg.payload = JSON.parse(msg.payload);
  assert.equal(msg.payload.expected, 1);
  assert.equal(msg.payload.courses.length, 1);
  assert.equal(msg.payload.courses[0].code, "CS301");
  assert.equal(msg.payload.courses[0].marks[0][2], 0);
  assert.equal(msg.payload.courses[0].marks[1][2], 28.5);
  assert.equal(msg.payload.courses[0].marks[2][1], "PENDING");
  assert.deepEqual(msg.payload.courses[0].final, [28.5, 40]);
  const serialized = JSON.stringify(msg);
  assert.ok(!serialized.includes("1MS24ZZ000"), "must never transmit student identifier");

  // pagehide disconnects port and prevents subsequent fetches
  session.firePageHide();
  assert.equal(session.isDisconnected(), true);
  await session.triggerRead("CS301");
  assert.equal(fetched.length, 2);
});

test("stops immediately without retries on 403, 429, out-of-scope link, redirect error, or malformed HTML", async () => {
  const origin = "https://parents.msrit.edu";

  // 1) HTTP 403 on attendance stops before fetching CIE
  const attDeniedPaths = [];
  const s403 = runBridge({
    origin,
    tables: [
      makeTable([
        ["Course Code", "Course Name", "Type", "Instructor", "Attendance", "CIE"],
        [
          "CS301",
          "Systems",
          "Theory",
          "Dr. A",
          { text: "89%", href: `${origin}/newparents/att` },
          { text: "30/40", href: `${origin}/newparents/cie` },
        ],
      ]),
    ],
    fetchImpl: async url => {
      attDeniedPaths.push(url);
      return { ok: false, status: 403 };
    },
  });
  await s403.triggerRead("CS301");
  assert.deepEqual(attDeniedPaths, [`${origin}/newparents/att`]);
  assert.equal(s403.messages.at(-1).type, "readError");
  assert.equal(s403.messages.at(-1).code, "ACCESS_DENIED");
  // Subsequent trigger after fatal denial is ignored (no retry)
  await s403.triggerRead("CS301");
  assert.equal(attDeniedPaths.length, 1);

  // 2) HTTP 429 rate limit
  const s429 = runBridge({
    origin,
    tables: [
      makeTable([
        ["Course Code", "Course Name", "Type", "Instructor", "Attendance", "CIE"],
        [
          "CS301",
          "Systems",
          "Theory",
          "Dr. A",
          { text: "89%", href: `${origin}/newparents/att` },
          { text: "30/40", href: `${origin}/newparents/cie` },
        ],
      ]),
    ],
    fetchImpl: async () => ({ ok: false, status: 429 }),
  });
  await s429.triggerRead("CS301");
  assert.equal(s429.messages.at(-1).code, "RATE_LIMITED");

  // 3) Out-of-scope link (/other instead of /newparents/)
  const outScopeFetches = [];
  const sScope = runBridge({
    origin,
    tables: [
      makeTable([
        ["Course Code", "Course Name", "Type", "Instructor", "Attendance", "CIE"],
        [
          "CS301",
          "Systems",
          "Theory",
          "Dr. A",
          { text: "89%", href: `${origin}/outside/att` },
          { text: "30/40", href: `${origin}/newparents/cie` },
        ],
      ]),
    ],
    fetchImpl: async url => {
      outScopeFetches.push(url);
      return { ok: true, status: 200 };
    },
  });
  await sScope.triggerRead("CS301");
  assert.equal(outScopeFetches.length, 0);
  assert.equal(sScope.messages.at(-1).code, "REDIRECT_OR_NETWORK");

  // 4) Redirect/network error from fetch
  const sRedirect = runBridge({
    origin,
    tables: [
      makeTable([
        ["Course Code", "Course Name", "Type", "Instructor", "Attendance", "CIE"],
        [
          "CS301",
          "Systems",
          "Theory",
          "Dr. A",
          { text: "89%", href: `${origin}/newparents/att` },
          { text: "30/40", href: `${origin}/newparents/cie` },
        ],
      ]),
    ],
    fetchImpl: async () => {
      throw new TypeError("redirect error");
    },
  });
  await sRedirect.triggerRead("CS301");
  assert.equal(sRedirect.messages.at(-1).code, "REDIRECT_OR_NETWORK");

  // 5) Same-page #fragment link rejected before fetching
  const fragFetches = [];
  const sFrag = runBridge({
    origin,
    pathname: "/newparents/index.php",
    tables: [
      makeTable([
        ["Course Code", "Course Name", "Type", "Instructor", "Attendance", "CIE"],
        [
          "CS301",
          "Systems",
          "Theory",
          "Dr. A",
          { text: "89%", href: `${origin}/newparents/index.php#same` },
          { text: "30/40", href: `${origin}/newparents/cie` },
        ],
      ]),
    ],
    fetchImpl: async url => {
      fragFetches.push(url);
      return { ok: true, status: 200 };
    },
  });
  await sFrag.triggerRead("CS301");
  assert.equal(fragFetches.length, 0);
  assert.equal(sFrag.messages.at(-1).code, "REDIRECT_OR_NETWORK");
});

test("semester read fetches sequentially, emits progress and single semesterPayload, and expands timeout beyond 25s", async () => {
  const origin = "https://parents.msrit.edu";
  const { dashboardTable, docs, htmlByQuery } = threeCourseFixtures(origin);

  const fetched = [];
  const session = runBridge({
    origin,
    pathname: "/newparents/index.php",
    tables: [dashboardTable],
    domParserDocs: docs,
    fetchImpl: async (url, opts) => {
      fetched.push({ url, opts });
      for (const [query, html] of htmlByQuery.entries()) {
        if (url.includes(query)) {
          return {
            ok: true,
            status: 200,
            type: "basic",
            redirected: false,
            url,
            headers: { get: () => "text/html; charset=utf-8" },
            text: async () => html,
          };
        }
      }
      throw new Error("unexpected URL: " + url);
    },
  });

  // Allow for two 400 ms transitions and test overhead.
  await session.triggerReadSemester(["CS301", "CSL302", "HS303"], 7, 1200);

  assert.deepEqual(
    fetched.map(f => new URL(f.url).search),
    ["?att=cs301", "?cie=cs301", "?att=csl302", "?cie=csl302", "?att=hs303", "?cie=hs303"],
  );
  for (const item of fetched) {
    assert.equal(item.opts.method, "GET");
    assert.equal(item.opts.credentials, "same-origin");
    assert.equal(item.opts.redirect, "manual");
    assert.equal(item.opts.cache, "no-store");
  }

  // Total timeout for 3 courses = 15_000 + 3*12_000 = 51_000 (> 25s single-course limit)
  assert.ok(session.scheduledTimeouts.includes(51_000), "semester total timeout must exceed 25s");

  const progressMsgs = session.portMessages.filter(m => m.type === "readProgress");
  assert.equal(progressMsgs.length, 6);
  assert.deepEqual(
    progressMsgs.map(m => [m.readId, m.current, m.total, m.code, m.stage]),
    [
      [7, 1, 3, "CS301", "Attendance"],
      [7, 1, 3, "CS301", "CIE"],
      [7, 2, 3, "CSL302", "Attendance"],
      [7, 2, 3, "CSL302", "CIE"],
      [7, 3, 3, "HS303", "Attendance"],
      [7, 3, 3, "HS303", "CIE"],
    ],
  );

  const payloads = session.portMessages.filter(m => m.type === "semesterPayload");
  assert.equal(payloads.length, 1);
  assert.equal(payloads[0].readId, 7);
  assert.equal(typeof payloads[0].payload, "string");
  const parsed = JSON.parse(payloads[0].payload);
  assert.equal(parsed.expected, 3);
  assert.equal(parsed.courses.length, 3);
  assert.deepEqual(parsed.courses.map(c => c.code), ["CS301", "CSL302", "HS303"]);
  assert.deepEqual(parsed.courses[2].final, [0, 20]);
  assert.equal(parsed.courses[2].marks[0][2], 0);
  assert.equal(parsed.courses[1].marks[2][1], "UNAVAILABLE");
  assert.ok(!JSON.stringify(session.messages).includes("1MS24ZZ000"), "must never leak USN");
});

test("paired course reads overlap at most two fetches in one course and preserve pacing and payload", async () => {
  const origin = "https://parents.msrit.edu";
  const { dashboardTable, docs, htmlByQuery } = threeCourseFixtures(origin);
  const codes = ["CS301", "CSL302", "HS303"];

  async function sample(pairCourseReads) {
    const starts = [];
    const finishes = [];
    let inFlight = 0;
    let peak = 0;
    const session = runBridge({
      origin,
      pathname: "/newparents/index.php",
      tables: [dashboardTable],
      domParserDocs: docs,
      fetchImpl: async (url, opts) => {
        const query = new URL(url).search;
        const html = [...htmlByQuery.entries()].find(([key]) => url.includes(key))?.[1];
        assert.ok(html);
        assert.equal(opts.cache, "no-store");
        assert.equal(opts.redirect, "manual");
        starts.push([query, performance.now()]);
        peak = Math.max(peak, ++inFlight);
        return {
          ok: true, status: 200, url, headers: { get: () => "text/html" },
          text: async () => {
            await new Promise(resolve => setTimeout(resolve, query.startsWith("?att") ? 100 : 150));
            inFlight--;
            finishes.push([query, performance.now()]);
            return html;
          },
        };
      },
    });
    await session.triggerReadSemester(codes, 11, 2200, pairCourseReads);
    assert.equal(session.scheduledTimeouts.filter(ms => ms === 400).length, codes.length - 1);
    const payload = session.portMessages.find(m => m.type === "semesterPayload");
    assert.ok(payload, "complete semester payload");
    assert.equal(inFlight, 0);
    assert.deepEqual(starts.map(([q]) => q), [
      "?att=cs301", "?cie=cs301", "?att=csl302", "?cie=csl302", "?att=hs303", "?cie=hs303",
    ]);
    for (let i = 2; i < starts.length; i += 2) {
      const priorFinished = Math.max(finishes[i - 2][1], finishes[i - 1][1]);
      assert.ok(starts[i][1] - priorFinished >= 390, "full pacing after both prior course reads");
    }
    const decoded = JSON.parse(payload.payload);
    delete decoded.readAt;
    return { peak, decoded };
  }

  const sequential = await sample(false);
  const paired = await sample(true);
  assert.equal(sequential.peak, 1);
  assert.equal(paired.peak, 2);
  assert.deepEqual(paired.decoded, sequential.decoded);
});

test("paired read preserves first failure and aborts its sibling with no retry or later course", async () => {
  const origin = "http://127.0.0.1:43210";
  const { dashboardTable, docs } = threeCourseFixtures(origin, "/dashboard");
  const codes = ["CS301", "CSL302", "HS303"];
  const cases = [
    ["ACCESS_DENIED", () => ({ ok: false, status: 403 })],
    ["RATE_LIMITED", () => ({ ok: false, status: 429 })],
    ["REDIRECT_OR_NETWORK", () => { throw new Error("refused"); }],
    ["ATT_CONTENT_TYPE", () => ({ ok: true, status: 200, headers: { get: () => "text/plain" } })],
    ["TIMEOUT", null],
  ];
  for (const [expected, response] of cases) {
    const started = [];
    let siblingAborted = false;
    const session = runBridge({
      origin,
      pathname: "/dashboard",
      tables: [dashboardTable],
      domParserDocs: docs,
      immediateTimeoutMatchMs: response ? null : 15_000,
      fetchImpl: async (url, opts) => {
        const query = new URL(url).search;
        started.push(query);
        if (query.startsWith("?att") && response) {
          await new Promise(resolve => setTimeout(resolve, 10));
          return response();
        }
        return await new Promise((resolve, reject) => {
          opts.signal.addEventListener("abort", () => {
            if (query.startsWith("?cie")) siblingAborted = true;
            reject(Object.assign(new Error("aborted"), { name: "AbortError" }));
          }, { once: true });
        });
      },
    });
    await session.triggerReadSemester(codes, 12, 100, true);
    assert.deepEqual(started, ["?att=cs301", "?cie=cs301"], expected);
    assert.ok(siblingAborted, expected);
    const errors = session.portMessages.filter(m => m.type === "readError");
    assert.equal(errors.length, 1, expected);
    assert.equal(errors[0].code, expected, expected);
    assert.equal(errors[0].timing, undefined);
    assert.ok(!session.portMessages.some(m => m.type === "semesterPayload"), expected);
    await session.triggerReadSemester(codes, 13, 20, true);
    assert.equal(started.length, 2, expected);
  }
});

test("sequential sync stops on an optional-page network error without requesting further sections", async () => {
  const origin = "http://127.0.0.1:43210";
  const { dashboardTable, docs, htmlByQuery } = threeCourseFixtures(origin, "/dashboard");
  const requested = [];
  const session = runBridge({
    origin,
    pathname: "/dashboard",
    tables: [dashboardTable],
    links: [
      { href: origin + "/timetable", textContent: "Time Table" },
      { href: origin + "/events", textContent: "Calendar of Events" },
      { href: origin + "/exams", textContent: "Exam History" },
    ],
    domParserDocs: docs,
    fetchImpl: async url => {
      requested.push(url);
      if (url.endsWith("/timetable")) throw new Error("connection refused");
      const html = [...htmlByQuery.entries()].find(([key]) => url.includes(key))?.[1];
      assert.ok(html, "only course reads before timetable");
      return { ok: true, status: 200, url, headers: { get: () => "text/html" }, text: async () => html };
    },
  });
  await session.sendPortMessage({
    type: "readSemester", readId: 15,
    includeSchedule: true, codes: ["CS301", "CSL302", "HS303"],
  });
  assert.equal(requested.length, 7);
  assert.ok(requested.at(-1).endsWith("/timetable"));
  const data = JSON.parse(session.portMessages.find(m => m.type === "semesterPayload").payload);
  assert.equal(data.courses.length, 3);
  assert.deepEqual(data.warning, {stage: "Timetable", code: "NETWORK"});
});

function schedulePairFixtures(origin) {
  const prefix = origin + "/newparents";
  const url = path => prefix + path;
  const link = (textContent, path) => ({ textContent, href: url(path) });
  const dashboardTable = makeTable([
    ["Code", "Subject", "Section", "Hours", "Att", "CIE"],
    ["24CS31", "Sample Course", "B", "30",
      { text: "90%", href: url("/att?c=24CS31") },
      { text: "18/20", href: url("/cie?c=24CS31") }],
  ]);
  const course = makeCourseDoc(
    [["1", "01-Sep-2026", "09:00 AM - 09:55 AM", "Present"]],
    [["Quiz", "CIE", "Att"], ["18 / 20", "18 / 20", "90%"]],
  );
  const timetableDoc = (date, links = []) => ({
    body: { innerText: "B.E. CS, SEM 03, SEC B\nTimetable MONDAY " + date + "\n09:00 - 10:50\n24CS31 - Sample Course\nDr. Sample\nESB 204" },
    querySelector: () => null,
    querySelectorAll: selector => selector === "a[href]" ? links : [],
  });
  const docs = new Map([
    ["ATT", course.attDoc], ["CIE", course.marksDoc],
    ["TT_W1", timetableDoc("07-09-2026", [link("Next Week", "/timetable?w=2"), link("Previous Week", "/timetable?w=0")])],
    ["TT_W2", timetableDoc("14-09-2026", [link("Next Week", "/timetable?w=3")])],
    ["TT_W0", timetableDoc("31-08-2026")],
    ["COE", {
      body: { innerText: "COE For B.E. CS 3rd SEMESTER 2026-2027\nStart Date : 2026-09-01\nEnd Date : 2026-12-31\nSEPTEMBER-2026\nEvents\nSep 7th-Orientation" },
      querySelector: () => null, querySelectorAll: () => [],
    }],
    ["HISTORY", {
      body: { textContent: "Cumulative History CGPA 8.04 Odd Feb 2024 Credits earned: 18 SGPA: 0 CGPA: COURSE CODE Even May 2024 SGPA: 8.4 CGPA: CGPA : 7.52" },
      querySelector: () => null, querySelectorAll: () => [],
    }],
  ]);
  const htmlByUrl = new Map([
    [url("/att?c=24CS31"), "ATT"], [url("/cie?c=24CS31"), "CIE"],
    [url("/timetable"), "TT_W1"], [url("/events"), "COE"],
    [url("/timetable?w=2"), "TT_W2"], [url("/timetable?w=0"), "TT_W0"],
    [url("/exams"), "HISTORY"],
  ]);
  return {
    dashboardTable, docs, htmlByUrl, url,
    links: [link("Time Table", "/timetable"), link("Calendar of Events", "/events"), link("Exam History", "/exams")],
  };
}

test("schedule and week pairing preserve the full payload and pacing between request groups", async () => {
  const origin = "https://parents.msrit.edu";
  const { dashboardTable, docs, htmlByUrl, url, links } = schedulePairFixtures(origin);
  async function sample(pairScheduleReads, pairTimetableWeeks = false) {
    const started = new Map();
    const finished = new Map();
    const active = new Set();
    let peak = 0;
    let landingOverlap = false;
    let weekOverlap = false;
    const session = runBridge({
      origin, pathname: "/newparents/index.php", tables: [dashboardTable], links, domParserDocs: docs,
      fetchImpl: async (target, opts) => {
        assert.ok(htmlByUrl.has(target), "only fixture-linked pages may be read");
        assert.equal(opts.redirect, "manual");
        if (target === url("/events")) landingOverlap = active.has(url("/timetable"));
        if (target === url("/timetable?w=0")) weekOverlap = active.has(url("/timetable?w=2"));
        started.set(target, performance.now());
        active.add(target);
        peak = Math.max(peak, active.size);
        return {
          ok: true, status: 200, url: target, headers: { get: () => "text/html" },
          text: async () => {
            await new Promise(resolve => setTimeout(resolve, target === url("/events") ? 160 : 100));
            active.delete(target);
            finished.set(target, performance.now());
            return htmlByUrl.get(target);
          },
        };
      },
    });
    await session.sendPortMessage({
      type: "readSemester", readId: 16, pairCourseReads: true, pairScheduleReads, pairTimetableWeeks,
      includeSchedule: true, codes: ["24CS31"],
    }, 4200);
    const payload = session.portMessages.find(m => m.type === "semesterPayload");
    assert.ok(payload);
    assert.equal(peak, 2);
    assert.equal(active.size, 0);
    assert.equal(landingOverlap, pairScheduleReads);
    assert.equal(weekOverlap, pairTimetableWeeks);
    assert.equal(started.size, 7);
    if (pairScheduleReads) {
      const lastLanding = Math.max(finished.get(url("/timetable")), finished.get(url("/events")));
      assert.ok(started.get(url("/timetable?w=2")) - lastLanding >= 390);
      if (pairTimetableWeeks) {
        assert.ok(started.get(url("/timetable?w=0")) - lastLanding >= 390);
      } else {
        assert.ok(started.get(url("/timetable?w=0")) - finished.get(url("/timetable?w=2")) >= 390);
      }
      const lastWeek = Math.max(finished.get(url("/timetable?w=2")), finished.get(url("/timetable?w=0")));
      assert.ok(started.get(url("/exams")) - lastWeek >= 390);
    }
    const progress = session.portMessages.filter(m => m.type === "readProgress").map(m => m.stage);
    assert.deepEqual(progress, ["Attendance", "CIE", "Timetable", "Events"]);
    const decoded = JSON.parse(payload.payload);
    assert.equal(decoded.timetable.entries.length, 3);
    assert.equal(decoded.events.events.length, 1);
    assert.ok(decoded.examHistory);
    delete decoded.readAt;
    const paceCount = 5 - Number(pairScheduleReads) - Number(pairTimetableWeeks);
    assert.equal(session.scheduledTimeouts.filter(ms => ms === 400).length, paceCount);
    return decoded;
  }
  const previous = await sample(false);
  const paired = await sample(true);
  const weeksPaired = await sample(true, true);
  assert.deepEqual(paired, previous);
  assert.deepEqual(weeksPaired, paired);
});

test("schedule pairing reuses inline events without sending their linked request", async () => {
  const origin = "http://127.0.0.1:43210";
  const { dashboardTable, docs, htmlByUrl, url, links } = schedulePairFixtures(origin);
  const requested = [];
  const session = runBridge({
    origin, pathname: "/newparents/index.php", tables: [dashboardTable], links, domParserDocs: docs,
    bodyText: docs.get("COE").body.innerText,
    fetchImpl: async target => {
      requested.push(target);
      assert.ok(htmlByUrl.has(target));
      return { ok: true, status: 200, url: target, headers: { get: () => "text/html" }, text: async () => htmlByUrl.get(target) };
    },
  });
  await session.sendPortMessage({
    type: "readSemester", readId: 18, includeSchedule: true,
    pairCourseReads: true, pairScheduleReads: true, codes: ["24CS31"],
  }, 50);
  const payload = session.portMessages.find(m => m.type === "semesterPayload");
  assert.ok(payload);
  assert.ok(!requested.includes(url("/events")));
  assert.equal(JSON.parse(payload.payload).events.events.length, 1);
  assert.equal(requested.length, 6);
});

test("schedule and week pairing abort a peer on terminal failure and prevent further fetching", async () => {
  const origin = "http://127.0.0.1:43210";
  const { dashboardTable, docs, htmlByUrl, url, links } = schedulePairFixtures(origin);
  for (const [failedPath, waitingPath, error, weekPairs] of [
    ["/timetable", "/events", "RATE_LIMITED", 0], ["/events", "/timetable", "REDIRECT_OR_NETWORK", 0],
    ["/timetable?w=2", "/timetable?w=0", "RATE_LIMITED", 1],
    ["/timetable?w=0", "/timetable?w=2", "REDIRECT_OR_NETWORK", 1],
  ]) {
    const requested = [];
    let aborted = false;
    const session = runBridge({
      origin, pathname: "/newparents/index.php", tables: [dashboardTable], links, domParserDocs: docs,
      fetchImpl: async (target, opts) => {
        requested.push(target);
        if (target === url(waitingPath)) {
          return await new Promise((resolve, reject) => {
            opts.signal.addEventListener("abort", () => {
              aborted = true;
              reject(Object.assign(new Error("aborted"), { name: "AbortError" }));
            }, { once: true });
          });
        }
        if (target === url(failedPath)) {
          await new Promise(resolve => setTimeout(resolve, 10));
          if (error === "RATE_LIMITED") return { ok: false, status: 429 };
          throw new Error("connection refused");
        }
        return { ok: true, status: 200, url: target, headers: { get: () => "text/html" }, text: async () => htmlByUrl.get(target) };
      },
    });
    await session.sendPortMessage({
      type: "readSemester", readId: 17, includeSchedule: true,
      pairCourseReads: true, pairScheduleReads: true, pairTimetableWeeks: true, codes: ["24CS31"],
    }, 100);
    const expected = [url("/att?c=24CS31"), url("/cie?c=24CS31"), url("/timetable"), url("/events")];
    if (weekPairs) expected.push(url("/timetable?w=2"), url("/timetable?w=0"));
    assert.deepEqual(requested, expected);
    assert.ok(aborted);
    const outcome = session.portMessages.filter(m => m.type === "readError");
    if (error === "REDIRECT_OR_NETWORK") {
      const data = JSON.parse(session.portMessages.find(m => m.type === "semesterPayload").payload);
      assert.equal(data.warning.code, "NETWORK");
      assert.equal(data.warning.stage, weekPairs ? "Timetable previous week" : "Events");
      assert.equal(outcome.length, 0);
      continue;
    }
    assert.equal(outcome.length, 1);
    assert.equal(outcome[0].code, error);
    assert.ok(!session.portMessages.some(m => m.type === "semesterPayload"));
  }
});

test("week pairing does not fetch duplicate or ambiguous week links", async () => {
  const origin = "http://127.0.0.1:43210";
  const { dashboardTable, docs, htmlByUrl, url, links } = schedulePairFixtures(origin);
  for (const [weekLinks, expectedWeek, partial] of [
    [[["Next Week", "/timetable?w=2"], ["Previous Week", "/timetable?w=2"]], "/timetable?w=2", false],
    [[["Next Week", "/timetable?w=2"], ["Next Week", "/timetable?w=3"], ["Previous Week", "/timetable?w=0"]], "/timetable?w=0", true],
  ]) {
    const fixtureDocs = new Map(docs);
    fixtureDocs.set("TT_W1", {
      ...docs.get("TT_W1"),
      querySelectorAll: selector => selector === "a[href]"
        ? weekLinks.map(([textContent, path]) => ({ textContent, href: url(path) }))
        : [],
    });
    const requested = [];
    const session = runBridge({
      origin, pathname: "/newparents/index.php", tables: [dashboardTable], links, domParserDocs: fixtureDocs,
      fetchImpl: async target => {
        requested.push(target);
        assert.ok(htmlByUrl.has(target));
        return { ok: true, status: 200, url: target, headers: { get: () => "text/html" }, text: async () => htmlByUrl.get(target) };
      },
    });
    await session.sendPortMessage({
      type: "readSemester", readId: 19, includeSchedule: true,
      pairCourseReads: true, pairScheduleReads: true, pairTimetableWeeks: true, codes: ["24CS31"],
    }, 50);
    const payload = session.portMessages.find(m => m.type === "semesterPayload");
    assert.ok(payload);
    assert.equal(requested.length, 6);
    assert.deepEqual(requested.filter(target => target.includes("timetable?w=")), [url(expectedWeek)]);
    assert.equal(JSON.parse(payload.payload).timetable.status, partial ? "PARTIAL" : "AVAILABLE");
  }
});

test("cancelling a paired read aborts both active reads and suppresses partial payload", async () => {
  const origin = "http://127.0.0.1:43210";
  const { dashboardTable, docs } = threeCourseFixtures(origin, "/dashboard");
  const started = [];
  const aborted = [];
  const session = runBridge({
    origin,
    pathname: "/dashboard",
    tables: [dashboardTable],
    domParserDocs: docs,
    fetchImpl: async (url, opts) => {
      started.push(url);
      return await new Promise((resolve, reject) => {
        opts.signal.addEventListener("abort", () => {
          aborted.push(url);
          reject(Object.assign(new Error("aborted"), { name: "AbortError" }));
        }, { once: true });
      });
    },
  });
  await session.triggerReadSemester(["CS301", "CSL302", "HS303"], 14, 10, true);
  assert.equal(started.length, 2);
  session.triggerCancel(14);
  await new Promise(resolve => setTimeout(resolve, 20));
  assert.deepEqual(aborted, started);
  assert.ok(!session.portMessages.some(m => m.type === "semesterPayload"));
});


test("production semester sync pairs requested documents without profiling", async () => {
  const origin = "http://127.0.0.1:43210";
  const { dashboardTable, docs, htmlByUrl, url, links } = schedulePairFixtures(origin);
  const active = new Set();
  const requested = [];
  let peak = 0;
  let courseOverlap = false;
  let landingOverlap = false;
  let weekOverlap = false;
  const session = runBridge({
    origin, pathname: "/newparents/index.php", tables: [dashboardTable], links, domParserDocs: docs,
    fetchImpl: async target => {
      assert.ok(htmlByUrl.has(target));
      if (target === url("/cie?c=24CS31")) courseOverlap = active.has(url("/att?c=24CS31"));
      if (target === url("/events")) landingOverlap = active.has(url("/timetable"));
      if (target === url("/timetable?w=0")) weekOverlap = active.has(url("/timetable?w=2"));
      requested.push(target);
      active.add(target);
      peak = Math.max(peak, active.size);
      return { ok: true, status: 200, url: target, headers: { get: () => "text/html" }, text: async () => {
        await new Promise(resolve => setTimeout(resolve, 10));
        active.delete(target);
        return htmlByUrl.get(target);
      }};
    },
  });
  await session.sendPortMessage({
    type: "readSemester", readId: 30, includeSchedule: true, profile: true,
    pairCourseReads: true, pairScheduleReads: true, pairTimetableWeeks: true, codes: ["24CS31"],
  }, 200);
  const payload = session.portMessages.find(m => m.type === "semesterPayload");
  assert.ok(payload);
  assert.equal(payload.timing, undefined);
  assert.equal(payload.peakFetches, undefined);
  assert.equal(requested.length, 7);
  assert.equal(peak, 2);
  assert.equal(courseOverlap, true);
  assert.equal(landingOverlap, true);
  assert.equal(weekOverlap, true);
  const decoded = JSON.parse(payload.payload);
  assert.equal(decoded.timetable.entries.length, 3);
  assert.equal(decoded.events.events.length, 1);
  assert.ok(decoded.examHistory);
});

test("semester read on localhost loopback uses zero inter-course delay and preserves bounded total timeout", async () => {
  const origin = "http://127.0.0.1:43210";
  const { dashboardTable, docs, htmlByQuery } = threeCourseFixtures(origin, "/dashboard");
  const fetched = [];
  const session = runBridge({
    origin,
    pathname: "/dashboard",
    tables: [dashboardTable],
    domParserDocs: docs,
    fetchImpl: async url => {
      fetched.push(url);
      for (const [query, html] of htmlByQuery.entries()) {
        if (url.includes(query)) {
          return {
            ok: true,
            status: 200,
            type: "basic",
            headers: { get: () => "text/html" },
            text: async () => html,
          };
        }
      }
      throw new Error("unexpected URL: " + url);
    },
  });

  await session.triggerReadSemester(["CS301", "CSL302", "HS303"], 2, 30);
  assert.equal(fetched.length, 6);
  const payloads = session.portMessages.filter(m => m.type === "semesterPayload");
  assert.equal(payloads.length, 1);
  assert.ok(!session.scheduledTimeouts.includes(400));
});

test("incomplete dashboard suppresses readSemester while keeping single-course readCourse intact", async () => {
  const origin = "https://parents.msrit.edu";
  const incompleteTable = makeTable([
    ["Course Code", "Course Name", "Type", "Instructor", "Attendance", "CIE"],
    [
      "CS301",
      "Fictional Systems",
      "Theory",
      "Dr. A",
      { text: "89.5%", href: `${origin}/newparents/index.php?att=cs301` },
      { text: "28.5/40", href: `${origin}/newparents/index.php?cie=cs301` },
    ],
    [
      "HS303",
      "Skipped Row",
      "Seminar",
      "Dr. C",
      { text: "100%", href: `${origin}/newparents/index.php?att=hs303` },
      "0/20", // missing link -> skipped row -> incomplete=true
    ],
  ]);
  const { docs, htmlByQuery } = threeCourseFixtures(origin);

  const fetchedA = [];
  const blockedSem = runBridge({
    origin,
    tables: [incompleteTable],
    domParserDocs: docs,
    fetchImpl: async url => {
      fetchedA.push(url);
      return { ok: true, status: 200, headers: { get: () => "text/html" }, text: async () => "" };
    },
  });
  assert.equal(blockedSem.portMessages[0].type, "roster");
  assert.equal(blockedSem.portMessages[0].incomplete, true);
  assert.deepEqual(blockedSem.portMessages[0].courses.map(c => c.code), ["CS301"]);

  await blockedSem.triggerReadSemester(["CS301"], 1, 20);
  assert.equal(fetchedA.length, 0);
  assert.equal(blockedSem.messages.at(-1).type, "readError");
  assert.equal(blockedSem.messages.at(-1).code, "INCOMPLETE_DATA");

  const fetchedB = [];
  const singleAllowed = runBridge({
    origin,
    tables: [incompleteTable],
    domParserDocs: docs,
    fetchImpl: async url => {
      fetchedB.push(url);
      for (const [query, html] of htmlByQuery.entries()) {
        if (url.includes(query)) {
          return { ok: true, status: 200, headers: { get: () => "text/html" }, text: async () => html };
        }
      }
      throw new Error("unexpected URL");
    },
  });
  await singleAllowed.triggerRead("CS301", 3);
  assert.equal(fetchedB.length, 2);
  assert.equal(singleAllowed.portMessages.at(-1).type, "coursePayload");
});

test("duplicate or >24 course rosters emit readError without connecting port, and code mismatches reject readSemester", async () => {
  const origin = "https://parents.msrit.edu";

  const duplicateTable = makeTable([
    ["Course Code", "Course Name", "Type", "Instructor", "Attendance", "CIE"],
    [
      "CS301",
      "Course A",
      "Theory",
      "Dr. A",
      { text: "90%", href: `${origin}/newparents/a1` },
      { text: "30/40", href: `${origin}/newparents/m1` },
    ],
    [
      "CS301",
      "Course B",
      "Theory",
      "Dr. B",
      { text: "85%", href: `${origin}/newparents/a2` },
      { text: "25/40", href: `${origin}/newparents/m2` },
    ],
  ]);
  const dupSession = runBridge({ origin, tables: [duplicateTable] });
  assert.equal(dupSession.isConnected(), false);
  assert.deepEqual(dupSession.messages.map(m => [m.type, m.code]), [["readError", "INCOMPLETE_DATA"]]);

  const rows25 = Array.from({ length: 25 }, (_, i) => [
    `CS${300 + i}`,
    `Course ${i}`,
    "Theory",
    "Dr. X",
    { text: "90%", href: `${origin}/newparents/a${i}` },
    { text: "30/40", href: `${origin}/newparents/m${i}` },
  ]);
  const bigTable = makeTable([
    ["Course Code", "Course Name", "Type", "Instructor", "Attendance", "CIE"],
    ...rows25,
  ]);
  const bigSession = runBridge({ origin, tables: [bigTable] });
  assert.equal(bigSession.isConnected(), false);
  assert.deepEqual(bigSession.messages.map(m => [m.type, m.code]), [["readError", "INCOMPLETE_DATA"]]);

  const { dashboardTable } = threeCourseFixtures(origin);
  const mismatchFetches = [];
  const mismatchSession = runBridge({
    origin,
    tables: [dashboardTable],
    fetchImpl: async url => {
      mismatchFetches.push(url);
      return { ok: true, status: 200 };
    },
  });
  await mismatchSession.triggerReadSemester(["CS301", "CSL302", "CS999"], 1, 20);
  assert.equal(mismatchFetches.length, 0);
  assert.equal(mismatchSession.messages.at(-1).code, "INCOMPLETE_DATA");
});

test("late failure during semester read (403, 429, expired HTML, redirect, malformed HTML, timeout) stops immediately", async () => {
  const origin = "https://parents.msrit.edu";
  const { dashboardTable, docs, htmlByQuery } = threeCourseFixtures(origin);

  const cases = [
    {
      name: "late 403 on course 2 CIE",
      expectedCode: "ACCESS_DENIED",
      expectedFetches: 4,
      respond: async url => {
        if (url.includes("cie=csl302")) return { ok: false, status: 403 };
        for (const [q, html] of htmlByQuery.entries()) {
          if (url.includes(q)) return { ok: true, status: 200, headers: { get: () => "text/html" }, text: async () => html };
        }
        throw new Error("unexpected " + url);
      },
    },
    {
      name: "late 429 on course 2 attendance",
      expectedCode: "RATE_LIMITED",
      expectedFetches: 3,
      respond: async url => {
        if (url.includes("att=csl302")) return { ok: false, status: 429 };
        for (const [q, html] of htmlByQuery.entries()) {
          if (url.includes(q)) return { ok: true, status: 200, headers: { get: () => "text/html" }, text: async () => html };
        }
        throw new Error("unexpected " + url);
      },
    },
    {
      name: "late session expiry page on course 2 CIE",
      expectedCode: "VERIFICATION_OR_EXPIRED",
      expectedFetches: 4,
      extraDocs: new Map([
        ["EXPIRED_HTML", { body: { textContent: "Session expired, enter verification code" }, querySelector: () => null, querySelectorAll: () => [] }],
      ]),
      respond: async url => {
        if (url.includes("cie=csl302")) {
          return { ok: true, status: 200, headers: { get: () => "text/html" }, text: async () => "EXPIRED_HTML" };
        }
        for (const [q, html] of htmlByQuery.entries()) {
          if (url.includes(q)) return { ok: true, status: 200, headers: { get: () => "text/html" }, text: async () => html };
        }
        throw new Error("unexpected " + url);
      },
    },
    {
      name: "late changed response.url on course 2 attendance stops as redirect",
      expectedCode: "REDIRECT_OR_NETWORK",
      expectedFetches: 3,
      respond: async url => {
        if (url.includes("att=csl302")) {
          return { ok: true, status: 200, redirected: false, url: `${origin}/newparents/login`, headers: { get: () => "text/html" }, text: async () => "" };
        }
        for (const [q, html] of htmlByQuery.entries()) {
          if (url.includes(q)) return { ok: true, status: 200, headers: { get: () => "text/html" }, text: async () => html };
        }
        throw new Error("unexpected " + url);
      },
    },
    {
      name: "late redirect flag on course 2 attendance",
      expectedCode: "REDIRECT_OR_NETWORK",
      expectedFetches: 3,
      respond: async url => {
        if (url.includes("att=csl302")) {
          return { ok: true, status: 200, redirected: true, url: `${origin}/newparents/login`, headers: { get: () => "text/html" }, text: async () => "" };
        }
        for (const [q, html] of htmlByQuery.entries()) {
          if (url.includes(q)) return { ok: true, status: 200, headers: { get: () => "text/html" }, text: async () => html };
        }
        throw new Error("unexpected " + url);
      },
    },
    {
      name: "late meta-refresh redirect on course 2 attendance",
      expectedCode: "REDIRECT_OR_NETWORK",
      expectedFetches: 3,
      extraDocs: new Map([
        ["META_REFRESH", { body: { textContent: "" }, querySelector: sel => (sel.includes("refresh") ? {} : null), querySelectorAll: () => [] }],
      ]),
      respond: async url => {
        if (url.includes("att=csl302")) {
          return { ok: true, status: 200, headers: { get: () => "text/html" }, text: async () => "META_REFRESH" };
        }
        for (const [q, html] of htmlByQuery.entries()) {
          if (url.includes(q)) return { ok: true, status: 200, headers: { get: () => "text/html" }, text: async () => html };
        }
        throw new Error("unexpected " + url);
      },
    },
    {
      name: "late malformed marks on course 2 CIE",
      partialMarks: true,
      expectedFetches: 6,
      extraDocs: new Map([
        ["BAD_CIE", { body: { textContent: "CIE" }, querySelector: () => null, querySelectorAll: () => [makeTable([["Test", "CIE", "Attendance"], ["invalid", "20/40", "85%"]])] }],
      ]),
      respond: async url => {
        if (url.includes("cie=csl302")) {
          return { ok: true, status: 200, headers: { get: () => "text/html" }, text: async () => "BAD_CIE" };
        }
        for (const [q, html] of htmlByQuery.entries()) {
          if (url.includes(q)) return { ok: true, status: 200, headers: { get: () => "text/html" }, text: async () => html };
        }
        throw new Error("unexpected " + url);
      },
    },
    {
      name: "timeout on course 2 attendance stops without fetching remaining courses",
      expectedCode: "TIMEOUT",
      expectedFetches: 3,
      immediateTimeoutMatchMs: 15_000,
      respond: async (url, opts) => {
        if (url.includes("att=csl302")) {
          return await new Promise((resolve, reject) => {
            opts.signal.addEventListener("abort", () => {
              const e = new Error("Aborted");
              e.name = "AbortError";
              reject(e);
            });
          });
        }
        for (const [q, html] of htmlByQuery.entries()) {
          if (url.includes(q)) return { ok: true, status: 200, headers: { get: () => "text/html" }, text: async () => html };
        }
        throw new Error("unexpected " + url);
      },
    },
    {
      name: "response body stalls after headers",
      expectedCode: "TIMEOUT",
      expectedFetches: 1,
      immediateTimeoutMatchMs: 15_000,
      respond: async (_, opts) => ({
        ok: true, status: 200, headers: { get: () => "text/html" },
        text: () => new Promise((_, reject) => {
          opts.signal.addEventListener("abort", () => reject(new Error("Aborted")));
        }),
      }),
    },
    {
      name: "total semester timeout aborts bounded read cleanly",
      expectedCode: "TIMEOUT",
      expectedFetches: 1,
      immediateTimeoutMatchMs: 51_000,
      respond: async (url, opts) => {
        if (url.includes("att=cs301")) {
          return await new Promise((resolve, reject) => {
            opts.signal.addEventListener("abort", () => {
              const e = new Error("Aborted");
              e.name = "AbortError";
              reject(e);
            });
          });
        }
        throw new Error("unexpected " + url);
      },
    },
  ];

  for (const tc of cases) {
    const mergedDocs = new Map([...docs, ...(tc.extraDocs ?? [])]);
    const fetches = [];
    const session = runBridge({
      origin,
      pathname: "/newparents/index.php",
      tables: [dashboardTable],
      domParserDocs: mergedDocs,
      immediateTimeoutMatchMs: tc.immediateTimeoutMatchMs ?? null,
      fetchImpl: async (url, opts) => {
        fetches.push(url);
        return await tc.respond(url, opts);
      },
    });
    await session.triggerReadSemester(["CS301", "CSL302", "HS303"], 1, tc.partialMarks ? 1200 : 700);
    assert.equal(fetches.length, tc.expectedFetches, `${tc.name}: fetch count`);
    if (tc.partialMarks) {
      const courses = JSON.parse(session.portMessages.find(m => m.type === "semesterPayload").payload).courses;
      assert.equal(courses[1].marksStale, true);
      assert.ok(courses[1].slots.length && courses[2].marks.length);
      continue;
    }
    assert.ok(fetches.every(u => !u.includes("hs303")), `${tc.name}: must not fetch HS303`);
    assert.equal(session.portMessages.filter(m => m.type === "semesterPayload").length, 0, `${tc.name}: no payload`);
    assert.equal(session.messages.at(-1).type, "readError", `${tc.name}: readError`);
    assert.equal(session.messages.at(-1).code, tc.expectedCode, `${tc.name}: error code`);
    // Subsequent trigger must be ignored (no retries)
    await session.triggerReadSemester(["CS301", "CSL302", "HS303"], 2, 30);
    assert.equal(fetches.length, tc.expectedFetches, `${tc.name}: no retry allowed`);
  }
});

test("cancelRead aborts mid-semester read without readError/payload and allows a subsequent read", async () => {
  const origin = "http://127.0.0.1:43210";
  const { dashboardTable, docs, htmlByQuery } = threeCourseFixtures(origin, "/dashboard");

  const fetched = [];
  let csl302Aborted = false;
  let blockCsl302 = true;

  const session = runBridge({
    origin,
    pathname: "/dashboard",
    tables: [dashboardTable],
    domParserDocs: docs,
    fetchImpl: async (url, opts) => {
      fetched.push(url);
      if (blockCsl302 && url.includes("att=csl302")) {
        return await new Promise((_, reject) => {
          opts.signal.addEventListener("abort", () => {
            csl302Aborted = true;
            const err = new Error("Aborted");
            err.name = "AbortError";
            reject(err);
          });
        });
      }
      for (const [q, html] of htmlByQuery.entries()) {
        if (url.includes(q)) {
          return { ok: true, status: 200, headers: { get: () => "text/html" }, text: async () => html };
        }
      }
      throw new Error("unexpected URL " + url);
    },
  });

  // Start read 1 and cancel while CSL302 attendance is in flight
  const readPromise = session.triggerReadSemester(["CS301", "CSL302", "HS303"], 10, 40);
  await new Promise(resolve => setTimeout(resolve, 10));
  session.triggerCancel(10);
  await readPromise;

  assert.equal(csl302Aborted, true, "in-flight fetch must be aborted immediately");
  assert.equal(fetched.length, 3, "must stop before CSL302 CIE and HS303");
  assert.equal(session.portMessages.filter(m => m.type === "readError").length, 0);
  assert.equal(session.portMessages.filter(m => m.type === "semesterPayload").length, 0);

  // Subsequent semester read on same session succeeds cleanly
  blockCsl302 = false;
  fetched.length = 0;
  await session.triggerReadSemester(["CS301", "CSL302", "HS303"], 11, 40);
  assert.equal(fetched.length, 6);
  const payloads = session.portMessages.filter(m => m.type === "semesterPayload");
  assert.equal(payloads.length, 1);
  assert.equal(payloads[0].readId, 11);
});

function makeLoginFormFixture({
  action = "https://parents.msrit.edu/newparents/index.php",
  method = "post",
  visible = true,
  selectsVisible = true,
  submitCalls = [],
} = {}) {
  const selects = [31, 12, 60].map((count, i) => ({
    disabled: false,
    isConnected: true,
    selectedIndex: -1,
    options: Array.from({ length: count }, (_, j) => ({
      text: String(j + (i === 2 ? 1970 : 1)),
      value: String(j),
      disabled: false,
    })),
    get value() {
      return this.options[this.selectedIndex]?.value;
    },
    getClientRects: () => (selectsVisible ? [1] : []),
    dispatchEvent() {},
  }));
  const form = {
    action,
    method,
    querySelectorAll: sel => (sel === "select" ? selects : []),
    submit() {
      submitCalls.push("submit");
    },
  };
  const usn = {
    form,
    type: "text",
    disabled: false,
    readOnly: false,
    value: "",
    getClientRects: () => (visible ? [1] : []),
    dispatchEvent() {},
  };
  const captcha = {
    value: "",
    click() {
      submitCalls.push("captcha-click");
    },
  };
  return {
    usn,
    form,
    selects,
    captcha,
    selectors: {
      'input[placeholder="USN" i]': usn,
      "input[type=password],input[name*=captcha i],input[autocomplete=one-time-code]": captcha,
    },
  };
}

test("CourseParser.sha256Hex matches Node crypto SHA-256 across ASCII and UTF-8", () => {
  const parser = runInNewContext(`${parseSrc}; ({...CourseParser, suggestedSemester})`);
  for (const input of ["", "salt123:1MS24ZZ000", "abcdef0123456789:1MS23ZZ042", "salt:Asha \u2022 Rao"]) {
    assert.equal(
      parser.sha256Hex(input),
      createHash("sha256").update(input, "utf8").digest("hex"),
    );
  }
});

test("CourseParser.loginForm and fillLogin enforce official HTTPS visibility and event ordering", () => {
  const parser = runInNewContext(`${parseSrc}; ({...CourseParser, suggestedSemester})`, {
    URL,
    Event: globalThis.Event ?? class Event {
      constructor(type, init = {}) {
        this.type = type;
        this.bubbles = Boolean(init.bubbles);
      }
    },
  });

  const submitCalls = [];
  const f = makeLoginFormFixture({ submitCalls });
  const events = [];
  f.usn.dispatchEvent = ({ type }) => {
    events.push(`usn:${type}`);
    if (type === "change") f.selects[0].selectedIndex = -1;
  };
  f.selects.forEach((s, idx) => {
    s.dispatchEvent = ({ type }) => {
      events.push(`s${idx}:${type}`);
      if (idx === 1 && type === "input") f.selects[2].options.reverse();
    };
  });

  const doc = { querySelector: sel => f.selectors[sel] ?? null };
  const parsed = parser.loginForm(doc, "https://parents.msrit.edu/newparents/");
  assert.ok(parsed);
  assert.equal(parser.fillLogin(parsed, { usn: "1MS24ZZ000", dob: "2001-01-12" }), true);
  assert.equal(f.usn.value, "1MS24ZZ000");
  assert.equal(parsed.day.value, "11");
  assert.equal(parsed.month.value, "0");
  assert.equal(parsed.year.value, "31");
  assert.deepEqual(events, [
    "usn:input",
    "usn:change",
    "s0:input",
    "s0:change",
    "s1:input",
    "s1:change",
    "s2:input",
    "s2:change",
  ]);
  assert.deepEqual(submitCalls, []);

  // Rejects synthetic HTTP page, off-origin action, GET method, hidden input, hidden select
  assert.equal(parser.loginForm(doc, "http://127.0.0.1:43210/dashboard"), null);
  assert.equal(parser.loginForm(doc, "https://parents.msrit.edu/other/"), null);
  const offOrigin = makeLoginFormFixture({ action: "https://example.invalid/newparents/" });
  assert.equal(parser.loginForm({ querySelector: sel => offOrigin.selectors[sel] ?? null }, "https://parents.msrit.edu/newparents/"), null);
  const getForm = makeLoginFormFixture({ method: "get" });
  assert.equal(parser.loginForm({ querySelector: sel => getForm.selectors[sel] ?? null }, "https://parents.msrit.edu/newparents/"), null);
  const hiddenUsn = makeLoginFormFixture({ visible: false });
  assert.equal(parser.loginForm({ querySelector: sel => hiddenUsn.selectors[sel] ?? null }, "https://parents.msrit.edu/newparents/"), null);
  const hiddenSel = makeLoginFormFixture({ selectsVisible: false });
  assert.equal(parser.loginForm({ querySelector: sel => hiddenSel.selectors[sel] ?? null }, "https://parents.msrit.edu/newparents/"), null);
});

test("bridge autofill handshake fills only on official HTTPS login form once without submit, and never on synthetic hosts", async () => {
  const submitCalls = [];
  const liveForm = makeLoginFormFixture({ submitCalls });
  let scrolls = 0;
  let notifySubmit;
  liveForm.form.addEventListener = (name, callback) => {
    if (name === "submit") notifySubmit = callback;
  };
  liveForm.form.querySelector = () => liveForm.captcha;
  liveForm.captcha.getBoundingClientRect = () => ({ bottom: 900 });
  liveForm.captcha.scrollIntoView = () => {
    scrolls++;
  };
  const liveSession = runBridge({
    origin: "https://parents.msrit.edu",
    pathname: "/newparents/",
    bodyText: "Enter USN, Date of Birth and Security Code",
    selectors: liveForm.selectors,
    tables: [],
  });
  // Passive until host explicitly probes (keeps shared lab GeckoCourseActivity compatible).
  assert.equal(liveSession.isConnected(), true);
  assert.deepEqual(liveSession.messages, []);

  await liveSession.sendPortMessage({ type: "autofillProbe" });
  assert.deepEqual(liveSession.portMessages, [
    { type: "loginFormReady", inIncognitoContext: true, isTopWindow: true },
  ]);

  await liveSession.sendPortMessage({
    type: "fillLogin",
    usn: "1MS24ZZ000",
    dob: "2002-05-14",
  });
  assert.equal(liveForm.usn.value, "1MS24ZZ000");
  assert.equal(liveForm.selects[0].value, "13");
  assert.equal(liveForm.selects[1].value, "4");
  assert.equal(liveForm.selects[2].value, "32");
  assert.deepEqual(submitCalls, []);
  assert.equal(liveForm.captcha.value, "");
  assert.equal(scrolls, 0);
  assert.deepEqual(liveSession.portMessages.at(-1), {
    type: "loginFilled",
    inIncognitoContext: true,
    isTopWindow: true,
    filled: true,
  });
  const serialized = JSON.stringify(liveSession.messages);
  assert.ok(!serialized.includes("1MS24ZZ000"));
  assert.ok(!serialized.includes("2002-05-14"));

  // Second probe/fill on same page load is ignored.
  await liveSession.sendPortMessage({ type: "autofillProbe" });
  await liveSession.sendPortMessage({ type: "fillLogin", usn: "1MS24OTHER", dob: "2000-01-01" });
  assert.equal(liveForm.usn.value, "1MS24ZZ000");
  assert.equal(liveSession.portMessages.length, 2);

  notifySubmit({ defaultPrevented: true });
  assert.equal(liveSession.portMessages.length, 2);
  notifySubmit({ defaultPrevented: false });
  assert.deepEqual(liveSession.portMessages.at(-1), {
    type: "loginSubmitted", inIncognitoContext: true, isTopWindow: true,
  });
  assert.deepEqual(submitCalls, []);

  // Synthetic host with a fake login form must NEVER connect for autofill.
  const synthForm = makeLoginFormFixture({ action: "http://127.0.0.1:43210/login" });
  const synthSession = runBridge({
    origin: "http://127.0.0.1:43210",
    pathname: "/dashboard",
    bodyText: "Enter USN, Date of Birth and Security Code",
    selectors: synthForm.selectors,
    tables: [],
  });
  assert.equal(synthSession.isConnected(), false);
  assert.deepEqual(synthSession.messages, []);
  assert.equal(synthForm.usn.value, "");
});

test("CourseParser.studentName extracts only unambiguous labelled student names and rejects noise", () => {
  const parser = runInNewContext(`${parseSrc}; ({...CourseParser, suggestedSemester})`);
  const { dashboardTable } = threeCourseFixtures();

  // Synthetic dashboard with only Student Ref and course table yields null.
  assert.equal(
    parser.studentName(
      { body: { innerText: "Fictional Portal\nStudent Ref: 1MS24ZZ000" } },
      [dashboardTable],
    ),
    null,
  );

  // Explicit Student Name table row succeeds even alongside Father Name and tab-separated innerText.
  const infoTable = makeTable([
    ["Student Name", "Asha Rao", "USN", "1MS24ZZ000"],
    ["Father Name", "Suresh Rao", "Program", "Computer Science"],
  ]);
  assert.equal(
    parser.studentName(
      { body: { innerText: "Student Name\tAsha Rao\tProgram\tComputer Science" } },
      [dashboardTable, infoTable],
    ),
    "Asha Rao",
  );

  // Bare Name in USN table succeeds when no disqualifying labels exist.
  const bareUsnTable = makeTable([
    ["Name", ":", "Asha Rao"],
    ["USN", ":", "1MS24ZZ000"],
  ]);
  assert.equal(
    parser.studentName({ body: { innerText: "" } }, [bareUsnTable]),
    "Asha Rao",
  );

  // Bare Name alongside Father/Parent/Course label is rejected.
  const parentTable = makeTable([
    ["Name", "Suresh Rao"],
    ["Parent USN", "1MS24ZZ000"],
  ]);
  assert.equal(parser.studentName({ body: { innerText: "" } }, [parentTable]), null);

  // Inline text label works and rejects conflicting duplicates, digits, USNs, and titles.
  assert.equal(
    parser.studentName({ body: { innerText: "Welcome\nStudent Name: Asha R. Nair\nUSN: 1MS24ZZ000" } }, []),
    "Asha R. Nair",
  );
  assert.equal(
    parser.studentName({ body: { innerText: "USN: 1MS24ZZ000\nName: Asha Rao" } }, []),
    "Asha Rao",
  );
  assert.equal(
    parser.studentName({ body: { innerText: "Student Name: Asha Rao\nStudent Name: Priya Nair" } }, []),
    null,
  );
  assert.equal(
    parser.studentName({ body: { innerText: "Student Name: 1MS24ZZ000" } }, []),
    null,
  );
  assert.equal(
    parser.studentName({ body: { innerText: "Student Name: Dr. A. Rao" } }, []),
    null,
  );
});

test("bridge verifyAccount verifies salted USN digest without transmitting raw USN and stops on mismatch", async () => {
  const origin = "https://parents.msrit.edu";
  const { dashboardTable } = threeCourseFixtures(origin);

  const matchSession = runBridge({
    origin,
    bodyText: "Student Name: Asha Rao\nStudent Ref: 1MS24ZZ000",
    tables: [dashboardTable],
  });
  assert.equal(matchSession.portMessages[0].type, "roster");
  assert.equal(matchSession.portMessages[0].studentName, "Asha Rao");

  const salt = "0123456789abcdef0123456789abcdef";
  const matchingDigest = createHash("sha256").update(`${salt}:1MS24ZZ000`).digest("hex");
  await matchSession.sendPortMessage({
    type: "verifyAccount",
    readId: 9,
    salt,
    expectedDigest: matchingDigest,
  });
  assert.deepEqual(matchSession.portMessages.at(-1), {
    type: "accountVerified",
    readId: 9,
    inIncognitoContext: true,
    isTopWindow: true,
    status: "MATCH",
  });
  assert.ok(!JSON.stringify(matchSession.messages).includes("1MS24ZZ000"));

  const fetchedOnMismatch = [];
  const mismatchSession = runBridge({
    origin,
    bodyText: "Student Ref: 1MS24ZZ000",
    tables: [dashboardTable],
    fetchImpl: async url => {
      fetchedOnMismatch.push(url);
      return { ok: true, status: 200 };
    },
  });
  assert.equal("studentName" in mismatchSession.portMessages[0], false);
  const wrongDigest = createHash("sha256").update(`${salt}:1MS24ZZ999`).digest("hex");
  await mismatchSession.sendPortMessage({
    type: "verifyAccount",
    readId: 4,
    salt,
    expectedDigest: wrongDigest,
  });
  assert.deepEqual(mismatchSession.portMessages.at(-1), {
    type: "accountVerified",
    readId: 4,
    inIncognitoContext: true,
    isTopWindow: true,
    status: "MISMATCH",
  });
  // Mismatched session is locked against any subsequent reads.
  await mismatchSession.triggerReadSemester(["CS301", "CSL302", "HS303"], 5, 20);
  assert.equal(fetchedOnMismatch.length, 0);
  assert.ok(!JSON.stringify(mismatchSession.messages).includes("1MS24ZZ000"));

  const unknownSession = runBridge({
    origin,
    bodyText: "Authenticated dashboard without identifier",
    tables: [dashboardTable],
  });
  await unknownSession.sendPortMessage({
    type: "verifyAccount",
    readId: 2,
    salt,
    expectedDigest: wrongDigest,
  });
  assert.equal(unknownSession.portMessages.at(-1).status, "UNKNOWN");

  // Explicit labelled alphanumeric USN (5-20 chars per PortalAccountStore) matches without raw leak.
  const labelledSession = runBridge({
    origin,
    bodyText: "USN: SYNTHETIC",
    tables: [dashboardTable],
  });
  await labelledSession.sendPortMessage({
    type: "verifyAccount",
    readId: 3,
    salt,
    expectedDigest: createHash("sha256").update(`${salt}:SYNTHETIC`).digest("hex"),
  });
  assert.equal(labelledSession.portMessages.at(-1).status, "MATCH");
  assert.ok(!JSON.stringify(labelledSession.messages).includes("SYNTHETIC"));
});

test("student header formats keep the name tied to student identity", () => {
  const parser = runInNewContext(parseSrc + "; CourseParser");
  const name = innerText => parser.studentName({ body: { innerText } });
  for (const header of [
    "Welcome, Mira Example (1MS24ZZ000)",
    "1MS24ZZ000 - Mira Example",
    "Name\n:\nMira Example\nUSN: 1MS24ZZ000",
    "Student Name\n:\nMira Example",
    "Student Name: Mira Example USN: 1MS24ZZ000",
  ]) assert.equal(name(header), "Mira Example");
  assert.equal(name("Welcome, Mira Example"), null);
  assert.equal(name("Guardian\nName\nSomeone Else\nUSN: 1MS24ZZ000"), null);
  assert.equal(name("Mira Example (1MS24ZZ000)\nStudent Name: Someone Else"), null);
});

test("studentName reads only a compact photo profile name stacked above the student ID", () => {
  const parser = runInNewContext(parseSrc + "; CourseParser");
  const profile = (nameLine, idLine) => {
    const body = domElement(
      "body",
      domElement(
        "div",
        domElement("img"),
        domElement(
          "div",
          domElement("span", nameLine),
          domElement("br"),
          domElement("span", idLine),
        ),
      ),
    );
    body.innerText = `${nameLine}\n${idLine}`;
    return body;
  };
  const nameIn = (nameLine, idLine) => parser.studentName({ body: profile(nameLine, idLine) }, []);

  assert.equal(nameIn("MIRA EXAMPLE", "1MS24ZZ000"), "MIRA EXAMPLE");
  assert.equal(nameIn("MIRA EXAMPLE", "USN: 1MS24ZZ000"), "MIRA EXAMPLE");
  assert.equal(nameIn("MIRA EXAMPLE", "Student ID: 1MS24ZZ000"), "MIRA EXAMPLE");
  assert.equal(nameIn("Mira Example", "Student ID - 1MS24ZZ000"), "Mira Example");

  // Split headings in the same compact photo block still describe one student.
  const headingProfile = domElement(
    "body",
    domElement(
      "header",
      domElement("img"),
      domElement("h1", "MIRA EXAMPLE"),
      domElement("h2", "Student ID: 1MS24ZZ000"),
    ),
  );
  headingProfile.innerText = "MIRA EXAMPLE\nStudent ID: 1MS24ZZ000";
  assert.equal(parser.studentName({ body: headingProfile }, []), "MIRA EXAMPLE");

  // A bare or labelled ID in arbitrary page text does not make the line above it a name.
  assert.equal(
    parser.studentName({ body: { innerText: "Computer Science\nUSN: 1MS24ZZ000" } }, []),
    null,
  );
  assert.equal(
    parser.studentName({ body: { innerText: "Previous Year\nStudent ID: 1MS24ZZ000" } }, []),
    null,
  );

  // The photo block is not a licence to accept metadata or a relative's name.
  assert.equal(nameIn("COMPUTER SCIENCE", "USN: 1MS24ZZ000"), null);
  assert.equal(nameIn("PREVIOUS YEAR", "USN: 1MS24ZZ000"), null);
  const parentProfile = domElement(
    "body",
    domElement(
      "div",
      domElement("img"),
      domElement(
        "div",
        domElement("span", "PARENT NAME"),
        domElement("br"),
        domElement("span", "SURESH RAO"),
        domElement("br"),
        domElement("span", "USN: 1MS24ZZ000"),
      ),
    ),
  );
  assert.equal(parser.studentName({ body: parentProfile }, []), null);

  // Image alternative text and other attributes are never read as a name.
  const image = domElement("img");
  image.alt = "PRIYA NAIR";
  const imageOnly = domElement(
    "body",
    domElement("div", image, domElement("span", "1MS24ZZ000")),
  );
  assert.equal(parser.studentName({ body: imageOnly }, []), null);

  // A second, conflicting labelled name makes the identity ambiguous.
  const conflict = profile("MIRA EXAMPLE", "USN: 1MS24ZZ000");
  conflict.innerText = "MIRA EXAMPLE\nUSN: 1MS24ZZ000\nStudent Name: PRIYA NAIR";
  assert.equal(parser.studentName({ body: conflict }, []), null);
});

test("numbered CIE components do not replace a published final", () => {
  const parser = runInNewContext(parseSrc + "; CourseParser");
  const result = parser.marks([makeTable([
    ["CIE 1", "CIE 2", "CIE 3", "CIE 4", "Final CIE", "Attendance"],
    ["0/30", "Pending", "NA", "-", "12/50", "90%"],
  ])]);
  assert.deepEqual(structuredClone(result.final), [12, 50]);
  assert.equal(result.marks.length, 4);
  assert.equal(result.marks[0][2], 0);
  assert.throws(() => parser.marks([makeTable([
    ["CIE 1", "CIE 2", "Attendance"], ["20/30", "28/30", "90%"],
  ])]));
});

test("CourseParser.timetable extracts header metadata, dated cards, batches, skips alternate schemes and faculty lines", () => {
  const parser = runInNewContext(parseSrc + "; CourseParser");
  const ttBody = domElement(
    "body",
    domElement("h2", "B.E. CS , SEM-03 , SEC - B"),
    domElement("div", "Previous Week", "Next Week"),
    domElement("h3", "Timetable MONDAY 07-09-2026"),
    domElement(
      "div",
      domElement("div", "09:00 - 10:50"),
      domElement("div", "24CS31 - SAMPLE COURSE"),
      domElement("div", "Dr. Sample Faculty"),
      domElement("div", "ESB 204"),
    ),
    domElement(
      "div",
      domElement("div", "09:00 - 10:50"),
      domElement("div", "21CS31 - OLD SCHEME COURSE"),
      domElement("div", "Prof. Alt Scheme"),
      domElement("div", "ESB 205"),
    ),
    domElement("h3", "Timetable TUESDAY 08-09-2026"),
    domElement(
      "div",
      domElement("div", "14:00 - 16:45"),
      domElement("div", "24CSL36 - SAMPLE LAB ONE"),
      domElement("div", "Sample Instructor"),
      domElement("div", "BATCH 1"),
      domElement("div", "LAB 101"),
    ),
    domElement(
      "div",
      domElement("div", "14:00 - 16:45"),
      domElement("div", "24CSL37 - SAMPLE LAB TWO"),
      domElement("div", "Prof. Lab Two"),
      domElement("div", "BATCH 2"),
    ),
  );
  const parsed = structuredClone(
    parser.timetable({ body: ttBody, querySelectorAll: () => [] }, ["24CS31", "24CSL36", "24CSL37"]),
  );
  assert.equal(parsed.status, "AVAILABLE");
  assert.equal(parsed.semester, 3);
  assert.equal(parsed.branch, "CS");
  assert.equal(parsed.section, "B");
  assert.equal(parsed.conflict, false);
  assert.equal(parsed.scopeStart, "2026-09-07");
  assert.equal(parsed.scopeEnd, "2026-09-08");
  assert.deepEqual(parsed.weekRanges, [["2026-09-07", "2026-09-08"]]);
  assert.deepEqual(parsed.entries, [
    {
      courseCode: "24CS31",
      date: "2026-09-07",
      dayOfWeek: 1,
      startMinute: 540,
      endMinute: 650,
      room: "ESB 204",
      batch: null,
    },
    {
      courseCode: "24CSL36",
      date: "2026-09-08",
      dayOfWeek: 2,
      startMinute: 840,
      endMinute: 1005,
      room: "LAB 101",
      batch: "BATCH 1",
    },
    {
      courseCode: "24CSL37",
      date: "2026-09-08",
      dayOfWeek: 2,
      startMinute: 840,
      endMinute: 1005,
      room: null,
      batch: "BATCH 2",
    },
  ]);

  const conflictDoc = {
    body: { innerText: "B.E. CS, SEM 03, SEC B\nB.E. CS, SEM 04, SEC B\nTimetable MONDAY 07-09-2026" },
    querySelectorAll: () => [],
  };
  const conflictParsed = structuredClone(parser.timetable(conflictDoc, ["24CS31"]));
  assert.equal(conflictParsed.conflict, true);
});

test("CourseParser.events parses COE monthly event text without inventing events from colored grids or legend", () => {
  const parser = runInNewContext(parseSrc + "; CourseParser");
  const coloredGridCell = domElement("td", "15");
  coloredGridCell.getAttribute = name => (name === "style" ? "background-color: #f99" : null);
  const eventsBody = domElement(
    "body",
    domElement("h2", "COE For B.E. CS 3rd SEMESTER 2026-2027"),
    domElement("p", "Start Date : 2026-09-01"),
    domElement("p", "End Date : 2026-12-31"),
    domElement("div", "Legend", "Holiday", "Minor-Exam", "Marks / Attendance Display", "Feedback"),
    domElement("h3", "SEPTEMBER-2026"),
    domElement("table", domElement("tr", domElement("th", "Sun"), domElement("th", "Mon")), domElement("tr", coloredGridCell, domElement("td", "16"))),
    domElement("h4", "Events"),
    domElement("ul", domElement("li", "Sep 7th-Orientation"), domElement("li", "Sep 21st-Sample holiday")),
    domElement("h3", "OCTOBER-2026"),
    domElement("table", domElement("tr", domElement("td", "12"), domElement("td", "14"))),
    domElement("h4", "Events"),
    domElement("ul", domElement("li", "Oct 14th - Minor-Exam I")),
  );
  const parsed = structuredClone(parser.events({ body: eventsBody, querySelectorAll: () => [] }, []));
  assert.equal(parsed.status, "AVAILABLE");
  assert.equal(parsed.semester, 3);
  assert.equal(parsed.startDate, "2026-09-01");
  assert.equal(parsed.endDate, "2026-12-31");
  assert.equal(parsed.conflict, false);
  assert.deepEqual(
    parsed.events.map(e => [e.date, e.kind, e.title]),
    [
      ["2026-09-07", "REMINDER", "Orientation"],
      ["2026-09-21", "HOLIDAY", "Sample holiday"],
      ["2026-10-14", "EXAM", "Minor-Exam I"],
    ],
  );
});

test("bridge discovers same-origin schedule links in open and collapsed menus, follows bounded week navigation, and reports explicit conflicts", async () => {
  const origin = "http://127.0.0.1:43211";
  const dashboardTable = makeTable([
    ["Code", "Subject", "Section", "Hours", "Att", "CIE"],
    [
      "24CS31",
      "Sample Course",
      "B",
      "30",
      { text: "90%", href: "/att?c=24CS31" },
      { text: "40", href: "/cie?c=24CS31" },
    ],
  ]);

  function fakeAnchor(label, href, { hidden = false, rects = [{}], ariaHidden = null } = {}) {
    return {
      nodeType: 1,
      href: href.startsWith("http") || href.startsWith("javascript:") ? href : origin + href,
      textContent: label,
      hidden,
      getAttribute: attr => {
        if (attr === "href") return href;
        if (attr === "aria-hidden") return ariaHidden;
        return null;
      },
      getClientRects: () => (hidden ? [] : rects),
    };
  }

  const docs = new Map([
    [
      "ATT",
      {
        body: { textContent: "Att" },
        querySelector: () => null,
        querySelectorAll: () => [
          makeTable([["Sl", "Date", "Time", "Status"], ["1", "01-Sep-2026", "09:00 AM - 09:55 AM", "Present"]]),
        ],
      },
    ],
    [
      "CIE",
      {
        body: { textContent: "CIE" },
        querySelector: () => null,
        querySelectorAll: () => [makeTable([["Quiz", "CIE", "Att"], ["18 / 20", "18 / 20", "90%"]])],
      },
    ],
    [
      "TT_W1",
      {
        body: {
          innerText:
            "B.E. CS, SEM 03, SEC B\nTimetable MONDAY 07-09-2026\n09:00 - 10:50\n24CS31 - Sample Course\nDr. Sample\nESB 204",
        },
        querySelector: () => null,
        querySelectorAll: sel =>
          sel === "a[href]"
            ? [fakeAnchor("Next Week", "/timetable?w=2"), fakeAnchor("Previous Week", "/timetable?w=0")]
            : [],
      },
    ],
    [
      "TT_W2",
      {
        body: {
          innerText:
            "B.E. CS, SEM 03, SEC B\nTimetable MONDAY 14-09-2026\n09:00 - 10:50\n24CS31 - Sample Course\nDr. Sample\nLHC 102",
        },
        querySelector: () => null,
        // Week 2 links onward to Week 3, which must be ignored due to bounded depth-1 pagination.
        querySelectorAll: sel => (sel === "a[href]" ? [fakeAnchor("Next Week", "/timetable?w=3")] : []),
      },
    ],
    [
      "COE",
      {
        body: {
          innerText:
            "COE For B.E. CS 3rd SEMESTER 2026-2027\nStart Date : 2026-09-01\nEnd Date : 2026-12-31\nSEPTEMBER-2026\nEvents\nSep 7th-Orientation",
        },
        querySelector: () => null,
        querySelectorAll: () => [],
      },
    ],
  ]);

  const htmlByPath = new Map([
    [`${origin}/att?c=24CS31`, "ATT"],
    [`${origin}/cie?c=24CS31`, "CIE"],
    [`${origin}/timetable`, "TT_W1"],
    [`${origin}/timetable?w=2`, "TT_W2"],
    [`${origin}/events`, "COE"],
  ]);

  const fetchedUrls = [];
  const session = runBridge({
    origin,
    pathname: "/dashboard",
    bodyText: "Ref: 1MS24ZZ000", // No semester label on dashboard!
    tables: [dashboardTable],
    links: [
      fakeAnchor("Time Table", "/timetable"),
      fakeAnchor("Hidden Timetable", "/bad-tt", { hidden: true }),
      fakeAnchor("Aria Hidden Timetable", "/bad-tt-2", { ariaHidden: "true" }),
      fakeAnchor("External Timetable", "https://evil.example/tt"),
      fakeAnchor("Calendar of Events", "/events"),
      fakeAnchor("PDF Download", "/events.pdf"),
    ],
    domParserDocs: docs,
    fetchImpl: async url => {
      fetchedUrls.push(url);
      if (url === `${origin}/timetable?w=0`) {
        return {
          ok: false,
          status: 500,
          type: "basic",
          redirected: false,
          url,
          headers: { get: () => "text/html" },
          text: async () => "",
        };
      }
      return {
        ok: true,
        status: 200,
        type: "basic",
        redirected: false,
        url,
        headers: { get: () => "text/html" },
        text: async () => htmlByPath.get(url) ?? "",
      };
    },
  });

  await session.sendPortMessage({
    type: "readSemester",
    readId: 9,
    includeSchedule: true,
    codes: ["24CS31"],
  });

  assert.ok(!fetchedUrls.some(u => u.includes("bad-tt") || u.includes("evil.example") || u.includes(".pdf") || u.includes("w=3")));
  const progressStages = session.portMessages.filter(m => m.type === "readProgress").map(m => m.stage);
  assert.deepEqual(progressStages, ["Attendance", "CIE", "Timetable", "Events"]);

  const payloadMsg = session.portMessages.find(m => m.type === "semesterPayload");
  assert.ok(payloadMsg);
  const parsed = JSON.parse(payloadMsg.payload);
  assert.equal(parsed.semester, 3);
  assert.equal(parsed.branch, "CS");
  assert.equal(parsed.section, "B");
  assert.equal(parsed.semesterConflict, false);
  // Week 0 returned HTTP 500 while Week 1 & Week 2 succeeded -> PARTIAL preserving Week 1 + Week 2 entries
  assert.equal(parsed.timetable.status, "PARTIAL");
  assert.equal(parsed.timetable.entries.length, 2);
  assert.equal(parsed.events.status, "AVAILABLE");
  assert.equal(parsed.events.events.length, 1);

  // A mobile sidebar can have no rendered rectangles until expanded.
  docs.set("HISTORY", {
    body: { textContent: "Cumulative History CGPA 8.04 Odd Feb 2024 Credits earned: 18 SGPA: 0 CGPA: COURSE CODE Even May 2024 SGPA: 8.4 CGPA: CGPA : 7.52" },
    querySelector: () => null, querySelectorAll: () => [],
  });
  htmlByPath.set(origin + "/exams", "HISTORY");
  const menu = runBridge({
    origin, pathname: "/dashboard", bodyText: "B.E. CS, SEM 03, SEC B\nCalendar of Events\nEVENTS\nTIME TABLE", tables: [dashboardTable],
    links: [
      fakeAnchor("TIME\n TABLE ", "/timetable", { rects: [] }),
      fakeAnchor("EVENTS", "/events", { rects: [] }),
      fakeAnchor("Exam History", "/exams", { rects: [] }),
      fakeAnchor("Events", "https://evil.example/path", { rects: [] }),
    ],
    domParserDocs: docs,
    fetchImpl: async url => ({
      ok: true, status: 200, type: "basic", redirected: false, url,
      headers: { get: () => "text/html" }, text: async () => htmlByPath.get(url) ?? "",
    }),
  });
  await menu.sendPortMessage({ type: "readSemester", readId: 12, includeSchedule: true, codes: ["24CS31"] });
  const mobile = JSON.parse(menu.portMessages.find(m => m.type === "semesterPayload").payload);
  assert.equal(mobile.timetable.entries.length, 2);
  assert.equal(mobile.events.events.length, 1);
  assert.deepEqual(mobile.examHistory, { overall: 8.04, terms: [
    { period: "Odd Feb 2024", sgpa: 0, cgpa: null, earnedCredits: 18 },
    { period: "Even May 2024", sgpa: 8.4, cgpa: 7.52 },
  ] });

  const calendar = docs.get("COE").body;
  const original = calendar.innerText;
  calendar.innerText = "COE For 4th SEMESTER\n" + original;
  await menu.sendPortMessage({ type: "readSemester", readId: 13, includeSchedule: true, codes: ["24CS31"] });
  const isolated = JSON.parse(menu.portMessages.filter(m => m.type === "semesterPayload").at(-1).payload);
  assert.equal(isolated.semesterConflict, false);
  assert.equal(isolated.semester, 3);
  assert.equal(isolated.events.status, "UNAVAILABLE");
  assert.equal(isolated.timetable.entries.length, 2);
  calendar.innerText = original;

  // Conflicting semester between dashboard ("Current semester: 4") and timetable ("SEM 03") sets semesterConflict = true
  const conflictSession = runBridge({
    origin,
    pathname: "/dashboard",
    bodyText: "Current semester: 4\nRef: 1MS24ZZ000",
    tables: [dashboardTable],
    links: [fakeAnchor("Time Table", "/timetable"), fakeAnchor("Calendar of Events", "/events")],
    domParserDocs: docs,
    fetchImpl: async url => ({
      ok: true,
      status: 200,
      type: "basic",
      redirected: false,
      url,
      headers: { get: () => "text/html" },
      text: async () => htmlByPath.get(url) ?? "",
    }),
  });
  await conflictSession.sendPortMessage({
    type: "readSemester",
    readId: 10,
    includeSchedule: true,
    codes: ["24CS31"],
  });
  const conflictPayload = JSON.parse(conflictSession.portMessages.find(m => m.type === "semesterPayload").payload);
  assert.equal(conflictPayload.semesterConflict, true);
  assert.equal(conflictPayload.semester, 0);
});

test("CourseParser.timetable handles split table headers, slash/alternate scheme codes, room labels, faculty names, and conflicts", () => {
  const parser = runInNewContext(parseSrc + "; CourseParser");

  const splitHeaderDoc = domElement(
    "body",
    domElement(
      "table",
      domElement("tr", domElement("td", "B.E. CS"), domElement("td", "SEM 03"), domElement("td", "SEC B")),
    ),
    domElement("h3", "Timetable for MONDAY 07-09-2026"),
    domElement(
      "div",
      domElement("div", "09:00 - 10:50"),
      domElement("div", "21CS31/24CS31 - Sample Course"),
      domElement("div", "Ananya K"),
      domElement("div", "Room: ESB 204"),
    ),
    domElement(
      "div",
      domElement("div", "11:05 - 12:00"),
      domElement("div", "24CS31A - Alternate Suffix"),
      domElement("div", "Prof. Someone"),
      domElement("div", "Room 204"),
    ),
    domElement(
      "div",
      domElement("div", "14:00 - 16:45"),
      domElement("div", "24CSL36 - Sample Lab"),
      domElement("div", "Dr. Lab"),
      domElement("div", "LAB 101 (Batch 1)"),
    ),
  );
  const parsedSplit = structuredClone(
    parser.timetable({ body: splitHeaderDoc, querySelectorAll: () => [] }, ["24CS31", "24CSL36"]),
  );
  assert.equal(parsedSplit.status, "AVAILABLE");
  assert.equal(parsedSplit.semester, 3);
  assert.equal(parsedSplit.branch, "CS");
  assert.equal(parsedSplit.section, "B");
  assert.deepEqual(parsedSplit.entries, [
    {
      courseCode: "24CS31",
      date: "2026-09-07",
      dayOfWeek: 1,
      startMinute: 540,
      endMinute: 650,
      room: "ESB 204",
      batch: null,
    },
    {
      courseCode: "24CSL36",
      date: "2026-09-07",
      dayOfWeek: 1,
      startMinute: 840,
      endMinute: 1005,
      room: "LAB 101",
      batch: "BATCH 1",
    },
  ]);

  const ordinalHeaderDoc = {
    body: {
      innerText:
        "B.E. CS, 3rd SEM, SEC B\nTimetable TUESDAY 08-09-2026\n09:00 - 10:00\n24CS31 - Sample Course\nAnanya K\nRoom 204",
    },
    querySelectorAll: () => [],
  };
  const parsedOrdinal = structuredClone(parser.timetable(ordinalHeaderDoc, ["24CS31"]));
  assert.equal(parsedOrdinal.status, "AVAILABLE");
  assert.equal(parsedOrdinal.semester, 3);
  assert.equal(parsedOrdinal.branch, "CS");
  assert.equal(parsedOrdinal.section, "B");
  assert.equal(parsedOrdinal.entries.single?.room ?? parsedOrdinal.entries[0].room, "Room 204");

  // Room conflict on identical course/date/time/batch fails closed
  const roomConflictDoc = {
    body: {
      innerText:
        "B.E. CS, SEM 03, SEC B\nTimetable MONDAY 07-09-2026\n09:00 - 10:00\n24CS31 - Sample\nESB 204\n09:00 - 10:00\n24CS31 - Sample\nLHC 101",
    },
    querySelectorAll: () => [],
  };
  assert.equal(parser.timetable(roomConflictDoc, ["24CS31"]).conflict, true);

  // Mismatched weekday/date heading marks status PARTIAL while preserving valid days
  const badHeadingDoc = {
    body: {
      innerText:
        "B.E. CS, SEM 03, SEC B\nTimetable TUESDAY 07-09-2026\n09:00 - 10:00\n24CS31 - Ignored Bad Date\nTimetable TUESDAY 08-09-2026\n10:00 - 11:00\n24CS31 - Valid Day",
    },
    querySelectorAll: () => [],
  };
  const partialDay = structuredClone(parser.timetable(badHeadingDoc, ["24CS31"]));
  assert.equal(partialDay.status, "PARTIAL");
  assert.equal(partialDay.entries.length, 1);
  assert.equal(partialDay.entries[0].date, "2026-09-08");
});

test("CourseParser.events handles split COE banners, ordinal titles, date ranges, year rollover, and partial lines", () => {
  const parser = runInNewContext(parseSrc + "; CourseParser");
  const coeDoc = {
    body: {
      innerText: [
        "Calendar of Events",
        "B.E. CS 3rd SEMESTER 2026-2027",
        "Start Date : 2026-09-01",
        "End Date : 2027-01-31",
        "SEPTEMBER-2026",
        "1 2 3",
        "Events",
        "Sep 7th - 1st-Year Orientation",
        "Sep 1st - 3rd-Semester Briefing",
        "Sep 15th - 17th - Minor-Exam I",
        "DECEMBER-2026",
        "Events",
        "Jan 5th - Reopening",
        "Note: 10 - Bring ID",
        "JANUARY-2027",
        "Events",
        "No Events",
      ].join("\n"),
    },
    querySelectorAll: () => [],
  };
  const parsed = structuredClone(parser.events(coeDoc, []));
  assert.equal(parsed.status, "AVAILABLE");
  assert.equal(parsed.semester, 3);
  assert.equal(parsed.startDate, "2026-09-01");
  assert.equal(parsed.endDate, "2027-01-31");
  assert.deepEqual(
    parsed.events.map(e => [e.date, e.kind, e.title]),
    [
      ["2026-09-07", "REMINDER", "1st-Year Orientation"],
      ["2026-09-01", "REMINDER", "3rd-Semester Briefing"],
      ["2026-09-15", "EXAM", "Minor-Exam I"],
      ["2026-09-16", "EXAM", "Minor-Exam I"],
      ["2026-09-17", "EXAM", "Minor-Exam I"],
      ["2027-01-05", "REMINDER", "Reopening"],
    ],
  );

  // Skipped malformed event line marks PARTIAL while still returning valid parsed events
  const partialCoe = {
    body: {
      innerText: [
        "COE For B.E. CS 3rd SEMESTER 2026-2027",
        "SEPTEMBER-2026",
        "Events",
        "Sep 31st - Invalid Calendar Date",
        "Sep 7th-Orientation",
      ].join("\n"),
    },
    querySelectorAll: () => [],
  };
  const parsedPartial = structuredClone(parser.events(partialCoe, []));
  assert.equal(parsedPartial.status, "PARTIAL");
  assert.equal(parsedPartial.events.length, 1);
  assert.equal(parsedPartial.events[0].title, "Orientation");

  // Dashboard text containing a "Calendar of Events" link label must NOT mark inline events as AVAILABLE
  const dashboardLinkDoc = {
    body: {
      innerText: "Student Name: Mira Example\nCurrent semester: 3\nTime Table\nCalendar of Events",
    },
    querySelectorAll: () => [],
  };
  assert.equal(parser.events(dashboardLinkDoc, []).status, "UNAVAILABLE");
});

test("semester survives a timetable header without readable week rows", () => {
  const parser = runInNewContext(`${parseSrc}; ({...CourseParser, suggestedSemester})`);
  const header = parser.timetable({ lines: ["Time Table", "B.E. CS, SEM 05, SEC A", "Previous Week", "Next Week"] }, ["CS501"]);
  assert.equal(header.semester, 5);
  assert.equal(header.status, "UNAVAILABLE");
  assert.equal(header.entries.length, 0);
  assert.equal(parser.suggestedSemester("Current Sem. : 05"), 5);
  assert.equal(parser.suggestedSemester("Semester\n05"), 5);
  assert.equal(parser.suggestedSemester("Semester: 4\nCurrent Sem: 5"), 0);
  assert.equal(parser.suggestedSemester("Previous semester: 4"), 0);
});

test("separate weekday and date badges and adjacent inline spans retain timetable rows", () => {
  const parser = runInNewContext(parseSrc + "; CourseParser");
  for (const tag of ["div", "span"]) {
    const body = domElement("body",
      domElement("h3", "Timetable", domElement(tag, "MONDAY"), domElement(tag, "07-09-2026")),
      domElement("div", "09:00 - 10:50"), domElement("div", "24CS31 - Sample Course"));
    assert.equal(parser.timetable({body}, ["24CS31"]).entries.length, 1, tag);
  }
});

test("desktop timetable columns and dated exam lists preserve room, batch and days", () => {
  const parser = runInNewContext(parseSrc + "; CourseParser");
  const row = (tag, ...cells) => domElement("tr", ...cells.map(value => domElement(tag, value)));
  const body = domElement("body",
    domElement("h3", "Timetable ", domElement("span", "MONDAY"), domElement("span", "07-09-2026")),
    domElement("table",
      row("th", "TIME", "COURSE CODE AND COURSE NAME", "FACULTY", "ROOM NO", "BATCH"),
      row("td", "09:00 - 10:50", "24CS31 - Sample Course", "Sample Teacher", "North Lab", "BATCH 2")));
  const result = parser.timetable({body}, ["24CS31"]);
  assert.equal(result.entries[0]?.room, "North Lab");
  assert.equal(result.entries[0]?.batch, "BATCH 2");
  const coe = parser.events({body: {innerText: "SEPTEMBER-2026\nMON TUE WED\n7 8 9\nEvents\nSep 7th to Sep 9th - Minor Exam 1"}}, []);
  assert.deepEqual(Array.from(coe.events, e => e.date), ["2026-09-07","2026-09-08","2026-09-09"]);
});

test("only the primary calendar header identifies the semester", () => {
  const parser = runInNewContext(parseSrc + "; CourseParser");
  const read = section => parser.events({lines: [
    "COE For COE FOR B.E. 3rd SEMESTER 2026-2027",
    "B.E-CS, SEM " + section + ", SEC B",
    "Other CoE's Associated To", "COE For 1st SEMESTER",
    "SEPTEMBER-2026", "Events", "Sep 7th-Orientation",
    "Sep 8th-Calendar of Events for 2nd semester"
  ]}, []);
  assert.equal(read("03").conflict, false);
  assert.equal(read("03").semester, 3);
  assert.equal(read("03").events.length, 2);
  assert.equal(read("04").conflict, true);
});

test("secondary verification is opt-in, one-shot and limited to the matching form", async () => {
  const element = { getClientRects: () => [1], dispatchEvent() {}, hasAttribute: () => false };
  const menu = { ...element, tagName: "SELECT", options: [
    { text: "Father’s mobile last 4 digits", value: "f" },
    { text: "Mother’s mobile last 4 digits", value: "m" },
    { text: "ABC ID last 4 digits", value: "a" },
  ] };
  const field = { ...element, tagName: "INPUT", type: "password", value: "" };
  let submitted = 0;
  const button = { ...element, type: "submit", textContent: "SUBMIT", click() { submitted++; } };
  const form = { method: "post", action: "/newparents/check", elements: [menu, field, button] };
  const digits = String(7).padStart(4, "0");
  for (const [method, value] of [["father","f"], ["mother","m"], ["abc","a"]]) {
    field.value = "";
    const session = runBridge({ forms: [form] });
    const before = submitted;
    await session.sendPortMessage({ type: "autofillProbe" });
    assert.equal(session.portMessages[0].type, "secondaryReady");
    assert.equal(submitted, before);
    const message = { type: "verifyOnce", method, digits };
    await session.sendPortMessage(message);
    assert.equal(menu.value, value);
    assert.equal(field.value, digits);
    field.value = "";
    await session.sendPortMessage(message);
    assert.equal(submitted, before + 1);
  }
  assert.equal(runBridge({ forms: [{ ...form, action: "https://example.invalid/" }] }).isConnected(), false);
  assert.equal(runBridge({ forms: [{ ...form, elements: [...form.elements, field] }] }).isConnected(), false);
});

test("secondary verification supports four separate boxes and late opt-in without overwriting input", async () => {
  const control = { getClientRects: () => [1], dispatchEvent() {}, hasAttribute: () => false };
  const menu = { ...control, id: "id-type-select", tagName: "SELECT", options: [
    { text: "Father Mobile", value: "f" }, { text: "Mother Mobile", value: "m" },
    { text: "ABC ID", value: "a" },
  ] };
  const boxes = Array.from({ length: 4 }, () => ({ ...control, tagName: "INPUT", type: "tel",
    classList: { contains: name => name === "digit-input" }, value: "" }));
  let clicks = 0;
  const button = { ...control, id: "btn-submit", type: "submit", textContent: "Submit", click() { clicks++; } };
  const form = { method: "post", action: "/newparents/check", elements: [menu, ...boxes, button] };
  const session = runBridge({ forms: [form] });
  const message = { type: "verifyOnce", method: "mother", digits: String(7).padStart(4, "0") };
  await session.sendPortMessage({ type: "autofillProbe" });
  await session.sendPortMessage({ type: "secondaryProbe" });
  assert.deepEqual(session.portMessages.map(m => m.type), ["secondaryReady", "secondaryReady"]);
  await session.sendPortMessage(message);
  await session.sendPortMessage(message);
  assert.equal(menu.value, "m");
  assert.equal(boxes.map(b => b.value).join(""), message.digits);
  assert.equal(clicks, 1);
  boxes.slice(1).forEach(b => b.value = "");
  await runBridge({ forms: [form] }).sendPortMessage(message);
  assert.equal(boxes[1].value, "");
  assert.equal(clicks, 1);
  boxes[0].autocomplete = "one-time-code";
  assert.equal(runBridge({ forms: [form] }).isConnected(), false);
});

test("securityCodeProbe extracts data URL or canvas PNG and submitSecurityCode types human-like and submits once", async () => {
  const samplePngBase64 = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR4nGP4z8DwHwAFAAH/iZk9HQAAAABJRU5ErkJggg==";
  function makeCaptchaLoginSetup({ imgSrc = `data:image/jpeg;base64,${samplePngBase64}`, withRecaptcha = true, initialCode = "" } = {}) {
    const events = [];
    const clicks = [];
    const scrolls = [];
    const form = {
      method: "post",
      action: "/newparents/index.php",
      elements: [],
      addEventListener() {},
    };
    const usn = {
      tagName: "INPUT",
      type: "text",
      value: "",
      disabled: false,
      readOnly: false,
      form,
      getClientRects: () => [1],
      dispatchEvent() {},
    };
    const selects = [31, 12, 50].map((count, idx) => ({
      tagName: "SELECT",
      disabled: false,
      selectedIndex: 0,
      value: "",
      options: [
        { value: "", text: "--", disabled: false },
        ...Array.from({ length: count }, (_, i) => ({
          value: String(i),
          text: idx === 2 ? String(1970 + i) : String(i + 1).padStart(2, "0"),
          disabled: false,
        })),
      ],
      getClientRects: () => [1],
      dispatchEvent() {},
    }));
    const codeInput = {
      id: "cs_cap",
      name: "cs_cap",
      tagName: "INPUT",
      type: "text",
      value: initialCode,
      disabled: false,
      readOnly: false,
      getClientRects: () => [1],
      getBoundingClientRect: () => ({ bottom: 720 }),
      scrollIntoView: opts => scrolls.push(opts),
      focus: () => events.push("focus"),
      click: () => events.push("click"),
      dispatchEvent: evt => events.push(`${evt.type}:${codeInput.value}`),
    };
    const codeImg = {
      tagName: "IMG",
      src: imgSrc,
      currentSrc: imgSrc,
      complete: true,
      naturalWidth: 160,
      naturalHeight: 56,
      getAttribute: attr => (attr === "src" ? imgSrc : null),
      getClientRects: () => [1],
    };
    const submitBtn = {
      tagName: "BUTTON",
      type: "submit",
      textContent: "Login",
      disabled: false,
      hasAttribute: () => false,
      getClientRects: () => [1],
      click: () => clicks.push("login"),
    };
    const tokenField = withRecaptcha ? { value: "filled-recaptcha-token" } : null;
    form.querySelector = sel => {
      if (sel.includes("#cs_cap_box img")) return codeImg;
      if (sel.includes("#cs_cap")) return codeInput;
      return null;
    };
    form.querySelectorAll = sel => {
      if (sel === "select") return selects;
      if (sel.includes("button")) return [submitBtn];
      return [];
    };
    form.elements = [usn, ...selects, codeInput, submitBtn];
    const selectors = {
      'input[placeholder="USN" i]': usn,
      '#cs_cap_box, input[name="cs_cap"]': codeInput,
      '#cs_cap, input[name="cs_cap"]': codeInput,
      "#cs_cap_box img": codeImg,
      '#captcha-response, #g-recaptcha-response, textarea[name="g-recaptcha-response"]': tokenField,
    };
    return { form, usn, selects, codeInput, codeImg, submitBtn, events, clicks, scrolls, selectors };
  }

  // 1. Direct data URL extraction -> submitSecurityCode -> single login click
  const f1 = makeCaptchaLoginSetup();
  const s1 = runBridge({
    origin: "https://parents.msrit.edu",
    pathname: "/newparents/index.php",
    selectors: f1.selectors,
    tables: [],
  });
  await s1.sendPortMessage({ type: "autofillProbe" });
  await s1.sendPortMessage({ type: "fillLogin", usn: "1MS24ZZ000", dob: "2000-01-01" });
  await s1.sendPortMessage({ type: "securityCodeProbe" }, 40);
  const readyMsg = s1.portMessages.find(m => m.type === "securityCodeReady");
  assert.deepEqual(readyMsg, {
    type: "securityCodeReady",
    inIncognitoContext: true,
    isTopWindow: true,
    image: samplePngBase64,
    mime: "image/jpeg",
  });
  await s1.sendPortMessage({ type: "submitSecurityCode", code: "AB12C" }, 750);
  // Duplicate submitSecurityCode is ignored
  await s1.sendPortMessage({ type: "submitSecurityCode", code: "ZZZZZ" }, 20);
  assert.equal(f1.codeInput.value, "AB12C");
  assert.deepEqual(f1.clicks, ["login"]);
  assert.ok(f1.events.includes("focus"));
  assert.ok(f1.events.includes("click"));
  assert.ok(f1.events.includes("input:A"));
  assert.ok(f1.events.includes("input:AB12C"));
  assert.ok(f1.events.includes("change:AB12C"));

  // 2. securityCodeAbstained scrolls input into view without filling or submitting
  const f2 = makeCaptchaLoginSetup();
  const s2 = runBridge({
    origin: "https://parents.msrit.edu",
    pathname: "/newparents/index.php",
    selectors: f2.selectors,
    tables: [],
  });
  await s2.sendPortMessage({ type: "autofillProbe" });
  await s2.sendPortMessage({ type: "fillLogin", usn: "1MS24ZZ000", dob: "2000-01-01" });
  await s2.sendPortMessage({ type: "securityCodeAbstained" });
  assert.equal(f2.scrolls.length, 1);
  assert.equal(f2.codeInput.value, "");
  assert.deepEqual(f2.clicks, []);

  // 3. Refuses to overwrite non-empty manual input or accept malformed code
  const f3 = makeCaptchaLoginSetup({ initialCode: "9" });
  const s3 = runBridge({
    origin: "https://parents.msrit.edu",
    pathname: "/newparents/index.php",
    selectors: f3.selectors,
    tables: [],
  });
  await s3.sendPortMessage({ type: "autofillProbe" });
  await s3.sendPortMessage({ type: "fillLogin", usn: "1MS24ZZ000", dob: "2000-01-01" });
  await s3.sendPortMessage({ type: "submitSecurityCode", code: "AB12C" }, 400);
  assert.equal(f3.codeInput.value, "9");
  assert.deepEqual(f3.clicks, []);

  // 4. Emits securityCodeUnavailable when #cs_cap_box img is missing
  const f4 = makeCaptchaLoginSetup();
  delete f4.selectors["#cs_cap_box img"];
  f4.form.querySelector = sel => (sel.includes("#cs_cap") && !sel.includes("img") ? f4.codeInput : null);
  const s4 = runBridge({
    origin: "https://parents.msrit.edu",
    pathname: "/newparents/index.php",
    selectors: f4.selectors,
    tables: [],
  });
  await s4.sendPortMessage({ type: "autofillProbe" });
  await s4.sendPortMessage({ type: "fillLogin", usn: "1MS24ZZ000", dob: "2000-01-01" });
  await s4.sendPortMessage({ type: "securityCodeProbe" }, 3150);
  assert.equal(s4.portMessages.at(-1).type, "securityCodeUnavailable");

  // 5. Same-origin non-data-URL image extracts PNG via offscreen canvas; cross-origin refuses
  const f5 = makeCaptchaLoginSetup({ imgSrc: "https://parents.msrit.edu/newparents/captcha.php" });
  const s5 = runBridge({
    origin: "https://parents.msrit.edu",
    pathname: "/newparents/index.php",
    selectors: f5.selectors,
    tables: [],
    createElementImpl: tag => {
      if (tag !== "canvas") return null;
      return {
        width: 0,
        height: 0,
        getContext: kind => (kind === "2d" ? { fillStyle: "", fillRect() {}, drawImage() {} } : null),
        toDataURL: mime => {
          assert.equal(mime, "image/png");
          return `data:image/png;base64,${samplePngBase64}`;
        },
      };
    },
  });
  await s5.sendPortMessage({ type: "autofillProbe" });
  await s5.sendPortMessage({ type: "fillLogin", usn: "1MS24ZZ000", dob: "2000-01-01" });
  await s5.sendPortMessage({ type: "securityCodeProbe" }, 40);
  assert.deepEqual(s5.portMessages.at(-1), {
    type: "securityCodeReady",
    inIncognitoContext: true,
    isTopWindow: true,
    image: samplePngBase64,
    mime: "image/png",
  });

  const f6 = makeCaptchaLoginSetup({ imgSrc: "https://evil.example/captcha.png" });
  const s6 = runBridge({
    origin: "https://parents.msrit.edu",
    pathname: "/newparents/index.php",
    selectors: f6.selectors,
    tables: [],
    createElementImpl: () => {
      throw new Error("cross-origin image must never reach canvas");
    },
  });
  await s6.sendPortMessage({ type: "autofillProbe" });
  await s6.sendPortMessage({ type: "fillLogin", usn: "1MS24ZZ000", dob: "2000-01-01" });
  await s6.sendPortMessage({ type: "securityCodeProbe" }, 40);
  assert.equal(s6.portMessages.at(-1).type, "securityCodeUnavailable");

  // 7. data:image/jpg normalizes to image/jpeg
  const f7 = makeCaptchaLoginSetup({ imgSrc: `data:image/jpg;base64,${samplePngBase64}` });
  const s7 = runBridge({
    origin: "https://parents.msrit.edu",
    pathname: "/newparents/index.php",
    selectors: f7.selectors,
    tables: [],
  });
  await s7.sendPortMessage({ type: "autofillProbe" });
  await s7.sendPortMessage({ type: "fillLogin", usn: "1MS24ZZ000", dob: "2000-01-01" });
  await s7.sendPortMessage({ type: "securityCodeProbe" }, 40);
  assert.equal(s7.portMessages.at(-1).type, "securityCodeReady");
  assert.equal(s7.portMessages.at(-1).mime, "image/jpeg");
});

test("attendance and timetable resolve the same recurring portal intervals", () => {
  const parser = runInNewContext(parseSrc + "; CourseParser");
  for (const [range, start, end] of [
    ["09:55 - 09:50", 595, 650], ["03:35 - 04:30", 935, 990],
    ["15:35 - 04:30", 935, 990], ["09:00 - 09:50", 540, 590],
    ["03:35 AM - 04:30 AM", 215, 270],
  ]) {
    const body = domElement("body", domElement("h3", "Timetable", domElement("div", "MONDAY"),
      domElement("div", "07-09-2026")), domElement("div", range), domElement("div", "24CS31 - Sample Course"));
    const [entry] = parser.timetable({body}, ["24CS31"]).entries;
    assert.deepEqual([entry.startMinute, entry.endMinute], [start, end]);
    const [slot] = parser.attendance([makeTable([["Sl","Date","Time","Status"],
      ["1","07-Sep-2026",range.replace(" - ", " TO "),"Absent"]])]);
    assert.deepEqual([...slot], ["2026-09-07", start, end, false]);
  }
});

test("separate badges verify repeated units, mixed status, zeroes and reordered columns", () => {
  const parser = runInNewContext(`${parseSrc}; CourseParser`);
  const section = (kind, n) => {
    const header = ["SL NO", "Attendance Date", "Status", "Time", "Note"];
    const row = ["1", "2026-03-02", kind, "11:05 TO 12:55", "-"];
    const table = makeTable([header, header, ...Array(n).fill(row)]);
    table.previousElementSibling = { textContent: kind + " List CLASSES " + n };
    return table;
  };
  const present = section("Present", 3), absent = section("Absent", 2);
  const read = () => parser.attendanceDetail([present, absent]);
  assert.deepEqual(structuredClone(read().counts), [3, 2]);
  assert.equal(read().slots.length, 5);
  assert.equal(parser.attendance([present, absent, section("Present", 3)]).length, 5);
  absent.previousElementSibling.textContent = "Absent List CLASSES 3";
  assert.throws(read, /ATT_COUNTS/);
  assert.equal(parser.attendance([section("Present", 0), section("Absent", 0)]).length, 0);
});

test("time recovery needs distinct weeks, agrees with timetable and respects explicit clocks", () => {
  const parser = runInNewContext(`${parseSrc}; CourseParser`);
  const resolve = (days, raw, entries = []) => {
    const detail = parser.attendanceDetail([makeTable([["SL", "Date", "Time", "Status"],
      ...days.map(day => ["1", day + "-03-2026", "09:55 - 10:50", "Present"]),
      ["2", "23-03-2026", raw, "Absent"]])]);
    parser.resolveTimes({ ...detail, code: "LAB" }, entries);
    return detail.slots.at(-1)[2];
  };
  const timetable = [{ courseCode: "LAB", dayOfWeek: 1, startMinute: 595, endMinute: 650 }];
  const bad = "09:55 - 09:00";
  assert.equal(resolve([2, 9, 16], bad), 650);
  assert.equal(resolve([2, 9], bad, timetable), 650);
  assert.equal(resolve([2, 2, 2], bad), -1);
  assert.equal(resolve([2, 9, 16], "09:55 AM - 09:00 AM"), -1);
  assert.equal(resolve([2, 9, 16], ""), -1);
  timetable[0].endMinute = 645;
  assert.equal(resolve([2, 9, 16], bad, timetable), -1);
});

test("unknown status isolates only attendance and preserves paired course fetch count", async () => {
  const origin = "http://127.0.0.1:43210";
  const { dashboardTable, docs, htmlByQuery } = threeCourseFixtures(origin, "/dashboard");
  docs.set("ATT_CSL302", { body: { textContent: "" }, querySelector: () => null,
    querySelectorAll: () => [makeTable([["Sl", "Date", "Time", "Status"], ["1", "02-03-2026", "09:00 - 09:55", "Pending"]])] });
  let requests = 0;
  const session = runBridge({
    origin, pathname: "/dashboard", tables: [dashboardTable], domParserDocs: docs,
    fetchImpl: async url => {
      requests++;
      return { ok: true, status: 200, headers: { get: () => "text/html" },
        text: async () => htmlByQuery.get(new URL(url).search.slice(1)) };
    },
  });
  await session.triggerReadSemester(["CS301", "CSL302", "HS303"], 11, 100, true);
  assert.equal(requests, 6);
  const payload = session.portMessages.find(m => m.type === "semesterPayload");
  const courses = JSON.parse(payload.payload).courses;
  assert.equal(courses[1].attendanceIssue, "ATT_STATUS");
  assert.deepEqual(courses[1].slots, []);
  assert.ok(courses[1].marks.length && courses[2].slots.length);
  assert.ok(!payload.payload.includes("Pending"));
});

test("fresh section flags skip only linked optional requests and redirects remain fatal", async () => {
  const origin = "http://127.0.0.1:43210";
  const { dashboardTable, docs, htmlByUrl, url, links } = schedulePairFixtures(origin);
  for (const history of [true, false]) {
    const requests = [];
    const session = runBridge({
      origin, pathname: "/newparents/index.php", tables: [dashboardTable], links, domParserDocs: docs,
      fetchImpl: async (target, opts) => {
        requests.push(target);
        assert.equal(opts.redirect, "manual");
        if (target === url("/exams")) return { type: "opaqueredirect", status: 0, ok: false };
        return { ok: true, status: 200, url: target, headers: { get: () => "text/html" }, text: async () => htmlByUrl.get(target) };
      },
    });
    const reading = session.sendPortMessage({
      type: "readSemester", readId: 18, includeSchedule: true, pairCourseReads: true,
      pairScheduleReads: true, pairTimetableWeeks: true, codes: ["24CS31"],
    }, 100);
    await Promise.all([reading,
      session.sendPortMessage({ type: "sectionCache", readId: 18, cache: { timetable: true, events: true, history } }),
      session.sendPortMessage({ type: "sectionCache", readId: 17, cache: {} }),
    ]);
    assert.deepEqual(requests, [url("/att?c=24CS31"), url("/cie?c=24CS31"), ...(history ? [] : [url("/exams")])]);
    assert.equal(session.portMessages.some(m => m.type === "semesterPayload"), history);
    if (!history) {
      const error = session.portMessages.find(m => m.type === "readError");
      assert.equal(error.stage, "Exam History");
      assert.equal(error.detail, "REDIRECT");
    }
  }
});

test("paired reads honour overload, retry timing, explicit absence and week reuse", async () => {
  const origin = "http://127.0.0.1:43210";
  const { dashboardTable, docs, htmlByUrl, url, links } = schedulePairFixtures(origin);
  for (const mode of [429, 503, "blank", "absent", "reuse", "body"]) {
    const requests = [];
    docs.set("EMPTY", { body: { textContent: mode === "absent" ? "No timetable available" : "" },
      querySelector: () => null, querySelectorAll: () => [] });
    const session = runBridge({
      origin, pathname: "/newparents/index.php", tables: [dashboardTable], links, domParserDocs: docs,
      fetchImpl: async target => {
        requests.push(target);
        const tt = target === url("/timetable");
        if (tt && typeof mode === "number") return { ok:false, status:mode,
          headers: { get: key => key === "retry-after" ? "8100" : null } };
        return { ok:true, status:200, url:target, headers:{get:()=>"text/html"}, text:async () => {
          if (tt && mode === "body") throw new TypeError("synthetic");
          return tt && mode !== "reuse" ? "EMPTY" : htmlByUrl.get(target);
        }};
      },
    });
    const read = session.sendPortMessage({ type:"readSemester", readId:14, includeSchedule:true,
      pairCourseReads:true, pairScheduleReads:true, pairTimetableWeeks:true, codes:["24CS31"] }, 60);
    if (mode === "reuse") await session.sendPortMessage({type:"sectionCache",readId:14,
      cache:{previous:true, next:true}});
    await read;
    const result = session.portMessages.find(m => ["semesterPayload","readError"].includes(m.type));
    assert.equal(requests.length, [429,503,"body"].includes(mode) ? 4 : 5);
    assert.equal(result.type, mode === 429 ? "readError" : "semesterPayload");
    if (typeof mode === "number") assert.equal(result.retryAfter, 8100);
    assert.equal(result.degraded === true, mode === 503 || mode === "body");
    assert.equal(result.absent?.[0], mode === "absent" ? "Timetable" : undefined);
    if (mode !== 429) assert.equal(JSON.parse(result.payload).courses.length, 1);
  }
});

test("diagnostics are opt-in and distinguish response-body interruption without page data", async () => {
  const origin = "http://127.0.0.1:43210";
  const { dashboardTable, docs, htmlByUrl, url, links } = schedulePairFixtures(origin);
  for (const mode of ["off", "body", "fetch", "date"]) {
    const session = runBridge({
      origin, pathname: "/newparents/index.php", tables: [dashboardTable], links, domParserDocs: docs,
      fetchImpl: async target => {
        const tt = target === url("/timetable");
        if (tt && mode === "fetch") throw new Error("DO_NOT_EXPORT");
        if (tt && mode === "date") return { ok: false, status: 429,
          headers: { get: () => new Date(Date.now() + 7200000).toUTCString() } };
        return { ok: true, status: 200, url: target, headers: { get: () => "text/html" },
          text: async () => {
            if (tt) throw new Error("DO_NOT_EXPORT");
            return htmlByUrl.get(target);
          } };
      },
    });
    await session.sendPortMessage({ type: "readSemester", readId: 15, includeSchedule: true,
      pairCourseReads: true, pairScheduleReads: true, pairTimetableWeeks: true,
      diagnostics: mode !== "off", codes: ["24CS31"] }, 100);
    const result = session.portMessages.find(m => ["semesterPayload", "readError"].includes(m.type));
    if (mode === "off") {
      assert.equal(result.trace, undefined);
      continue;
    }
    assert.equal(result.peak, 2);
    assert.equal(result.trace.length, 4);
    const sample = result.trace.find(row => row.stage === "Timetable");
    assert.equal(sample.phase, mode === "date" ? "http" : mode);
    if (mode === "date") assert.ok(result.retryAfter >= 7198 && result.retryAfter <= 7200);
    assert.doesNotMatch(JSON.stringify(result.trace), /24CS31|DO_NOT_EXPORT|127\.0\.0\.1/);
  }
});

test("diagnostic decisions preserve requests, pacing and payloads with early or late hints", async () => {
  async function sample(mode, diagnostics) {
    const origin = "https://parents.msrit.edu";
    const { dashboardTable, docs, htmlByUrl, url, links } = schedulePairFixtures(origin);
    if (mode === "repair") docs.set("ATT", makeCourseDoc(
      [["1", "01-Sep-2026", "09:55 - 09:00", "Present"]], []).attDoc);
    const requests = [];
    const hint = { type: "sectionCache", readId: 8,
      cache: { timetable: true, events: true, history: true, previous: true, next: true } };
    const session = runBridge({
      origin, tables: [dashboardTable], links, domParserDocs: docs, immediateTimeoutMatchMs: 400,
      fetchImpl: async target => {
        requests.push(target);
        if (mode === "late" && target === url("/timetable")) await session.sendPortMessage(hint);
        if (mode === "failure" && target === url("/exams")) throw new TypeError("DO_NOT_EXPORT");
        return { ok: true, status: 200, url: target, headers: { get: () => "text/html" },
          text: async () => htmlByUrl.get(target) };
      },
    });
    const read = session.sendPortMessage({ type: "readSemester", readId: 8, includeSchedule: true,
      pairCourseReads: true, pairScheduleReads: true, pairTimetableWeeks: true,
      diagnostics, codes: ["24CS31"] }, 120);
    if (mode === "cached" || mode === "repair") await session.sendPortMessage(hint);
    await read;
    const result = session.portMessages.find(m => m.type === "semesterPayload");
    const payload = JSON.parse(result.payload);
    delete payload.readAt;
    if (!diagnostics) {
      assert.equal(result.decisions, undefined);
      assert.equal(result.trace, undefined);
    } else {
      const d = result.decisions;
      assert.equal(d.hints, mode === "late" ? "late" : ["cached","repair"].includes(mode) ? "received" : "none");
      if (mode === "repair") assert.equal(d.timetable, "timing-required");
      if (mode === "cached") assert.equal(d.history, "reuse");
      if (mode === "late") assert.equal(d.next, "reuse");
      if (mode === "failure") assert.equal(result.trace.at(-1).cause, "TYPE_ERROR");
      assert.doesNotMatch(JSON.stringify([d, result.trace]), /24CS31|DO_NOT_EXPORT|https/);
    }
    return { payload, requests, pauses: session.scheduledTimeouts.filter(n => n === 400) };
  }
  for (const mode of ["cached", "repair", "late", "failure", "normal"]) {
    assert.deepEqual(await sample(mode, true), await sample(mode, false));
  }
});

test("only a missing dashboard term permits roster-based cache lookup", () => {
  const origin = "http://127.0.0.1:43210";
  const { dashboardTable } = schedulePairFixtures(origin);
  for (const [bodyText, semester, missing] of [
    ["Course dashboard", 0, true], ["Semester: 4", 4, false],
    ["Semester: 3\nSemester: 4", 0, false], ["Semester: 13", 0, false],
  ]) {
    const session = runBridge({ origin, tables: [dashboardTable], bodyText });
    const roster = session.portMessages.find(m => m.type === "roster");
    assert.equal(roster.semester, semester);
    assert.equal(roster.missingSemesterLabel === true, missing);
  }
});

test("holiday landings preserve uncertainty and cached semester never becomes published evidence", async () => {
  const origin = "http://127.0.0.1:43210";
  for (const [text, term, conflict] of [
    ["", 0, false], ["Time Table\nNext Week", 0, false],
    ["Time Table\nB.E. CS, SEM 03, SEC B", 3, false],
    ["Time Table\nB.E. CS, SEM 04, SEC B", 0, true],
  ]) {
    const { dashboardTable, docs, htmlByUrl, links, url } = schedulePairFixtures(origin);
    const requests = [];
    docs.get("TT_W1").body = { textContent: text, innerText: text };
    const session = runBridge({
      origin, tables: [dashboardTable], links, domParserDocs: docs,
      fetchImpl: async target => {
        requests.push(target);
        return { ok: true, status: 200, url: target, headers: { get: () => "text/html" },
          text: async () => htmlByUrl.get(target) };
      },
    });
    const reading = session.sendPortMessage({ type: "readSemester", readId: 9, includeSchedule: true,
      pairCourseReads: true, pairScheduleReads: true, pairTimetableWeeks: true,
      diagnostics: true, codes: ["24CS31"] }, 100);
    await session.sendPortMessage({ type: "sectionCache", readId: 9,
      cache: { rosterSemester: 3, history: true, events: true } });
    await reading;
    assert.deepEqual(requests, [url("/att?c=24CS31"), url("/cie?c=24CS31"), url("/timetable")]);
    const result = session.portMessages.find(m => m.type === "semesterPayload");
    assert.equal(result.decisions.timetablePage, text ? "no-dated-rows" : "blank");
    assert.equal(result.decisions.history, "reuse");
    assert.equal(result.decisions.events, "reuse");
    assert.equal(result.absent, undefined);
    const data = JSON.parse(result.payload);
    assert.equal(data.timetable.status, "UNAVAILABLE");
    assert.equal(data.semester, term);
    assert.equal(data.semesterConflict, conflict);
    assert.equal(data.warning, undefined);
  }
});
