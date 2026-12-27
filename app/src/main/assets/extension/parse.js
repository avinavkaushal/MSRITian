// Reuses MSRITian Firefox pilot parsing rules with fail-closed validation.
// Never returns raw HTML, credentials, cookies, headers, or student identifiers.
const CourseParser = (() => {
  function check(value) {
    if (!value) throw new Error("layout");
  }
  const text = c => c.textContent.trim().replace(/\s+/g, " ");
  const cells = r => Array.from(r.cells, text);
  const hasControl = s => /[\u0000-\u001F\u007F-\u009F]/.test(s);

  function dashboard(table, skipped = () => {}) {
    const rows = [...table.rows];
    const head = cells(rows.shift() || { cells: [] });
    if (
      head.length !== 6 ||
      !/code/i.test(head[0]) ||
      !/att/i.test(head[4]) ||
      !/cie/i.test(head[5])
    ) {
      return [];
    }
    const column = /name|title/i.test(head[1]) ? 1 : 3;
    const found = rows.flatMap(row => {
      const fields = cells(row);
      if (fields.length !== 6) return [];
      const code = fields[0].toUpperCase();
      const name = fields[column];
      const pct = fields[4].replace(/\s*%$/, "");
      if (
        !/^[A-Z0-9][A-Z0-9./_-]{0,23}$/.test(code) ||
        !name ||
        name.length > 100 ||
        hasControl(name) ||
        !/^\d+(?:\.\d+)?$/.test(pct) ||
        !Number.isFinite(+pct) ||
        +pct > 100
      ) {
        return [];
      }
      const links = [4, 5].map(i => row.cells[i].querySelector("a[href]"));
      return links.every(Boolean) ? [{ code, name, percent: +pct, links }] : [];
    });
    if (found.length !== rows.length) skipped();
    return found;
  }

  function day(s) {
    const match = s.match(/^(\d{1,4})[-/. ]([a-z]+|\d{1,2})[-/. ](\d{1,4})$/i);
    check(match);
    const [, a, b, c] = match;
    const month = /^\d+$/.test(b)
      ? +b
      : 1 + "jan feb mar apr may jun jul aug sep oct nov dec"
          .split(" ")
          .indexOf(b.toLowerCase().slice(0, 3));
    const [year, date] = a.length === 4 ? [+a, +c] : [+c, +a];
    check(year >= 2000 && year <= 2100 && month > 0 && month <= 12 && date >= 1 && date <= 31);
    const iso = [year, String(month).padStart(2, "0"), String(date).padStart(2, "0")].join("-");
    check(new Date(iso).toISOString().startsWith(iso));
    return iso;
  }

  function tryDay(s) {
    try {
      return day(String(s ?? ""));
    } catch {
      return null;
    }
  }

  function minutes(s, allow2400 = false) {
    const match = s.trim().match(/^(\d{1,2})[:.](\d\d)(?::00)?\s*([ap]m)?$/i);
    check(match);
    const [, h, m, suffix] = match;
    if (allow2400 && !suffix && +h === 24 && +m === 0) return 1440;
    check(+m < 60 && (suffix ? +h >= 1 && +h <= 12 : +h < 24));
    return (suffix ? (+h % 12) + (/p/i.test(suffix) ? 12 : 0) : +h) * 60 + +m;
  }

  function tryMinutes(s, allow2400 = false) {
    try {
      return minutes(String(s ?? ""), allow2400);
    } catch {
      return null;
    }
  }

  // Portal-specific inferences from recurring periods. Explicit AM/PM always wins.
  function portalInterval(raw) {
    const parts = raw.split(/\s*(?:-|–|—|to)\s*/i);
    if (parts.length !== 2) return null;
    const start = tryMinutes(parts[0]);
    const end = tryMinutes(parts[1], true);
    if (start === null || end === null) return null;
    if (!/[ap]m/i.test(raw)) {
      if (start === 595 && end === 590) return [595, 650]; // 09:55–09:50
      if (start === 215 && end === 270) return [935, 990]; // 03:35–04:30
      if (start >= 13 * 60 && end >= 60 && end < 12 * 60) {
        const afternoonEnd = end + 12 * 60;
        const duration = afternoonEnd - start;
        if (duration === 55 || duration === 110) return [start, afternoonEnd];
      }
    }
    return [start, end];
  }

  function tryTimeRange(s) {
    const times = portalInterval(String(s ?? "").trim());
    return times && times[0] < times[1] ? times : null;
  }

  function weekday(s) {
    const cleaned = String(s ?? "").trim().toLowerCase().replace(/\.$/, "");
    const map = {
      mon: 1, monday: 1, "1": 1,
      tue: 2, tues: 2, tuesday: 2, "2": 2,
      wed: 3, wednesday: 3, "3": 3,
      thu: 4, thur: 4, thurs: 4, thursday: 4, "4": 4,
      fri: 5, friday: 5, "5": 5,
      sat: 6, saturday: 6, "6": 6,
      sun: 7, sunday: 7, "7": 7,
    };
    return map[cleaned] ?? null;
  }

  function normalizeOptionalLabel(raw, maxLen) {
    const cleaned = String(raw ?? "").trim().replace(/\s+/g, " ");
    if (!cleaned || /^(?:-|—|–|n\/?a|none|nil)$/i.test(cleaned)) return { ok: true, value: null };
    if (cleaned.length > maxLen || hasControl(cleaned)) return { ok: false, value: null };
    return { ok: true, value: cleaned };
  }

  function toCodeSet(courseCodes) {
    const set = new Set();
    if (!courseCodes) return set;
    for (const code of courseCodes) {
      if (typeof code === "string") {
        const norm = code.trim().toUpperCase();
        if (norm) set.add(norm);
      }
    }
    return set;
  }

  function isBlankOrBreakCell(raw) {
    const cleaned = String(raw ?? "").trim().replace(/\s+/g, " ");
    return (
      !cleaned ||
      /^(?:-|—|–|free|break|tea\s*break|lunch(?:\s*break)?|recess|none|empty|no\s+class(?:es)?|n\/?a|na|holiday)$/i.test(
        cleaned,
      )
    );
  }

  function resolveKnownCourseCode(raw, knownCodes) {
    const cleaned = String(raw ?? "").trim().replace(/\s+/g, " ");
    if (!cleaned) return null;
    const upper = cleaned.toUpperCase();
    if (knownCodes.has(upper)) return upper;
    const matches = new Set();
    for (const token of upper.matchAll(/[A-Z0-9][A-Z0-9./_-]{0,23}/g)) {
      const tok = token[0];
      if (knownCodes.has(tok)) {
        matches.add(tok);
      } else if (tok.includes("/")) {
        for (const segment of tok.split("/")) {
          if (segment && knownCodes.has(segment)) matches.add(segment);
        }
      }
    }
    return matches.size === 1 ? [...matches][0] : null;
  }

  function isAttendanceHeader(head) {
    return (
      head.length === 4 &&
      (/date/i.test(head[1]) && /time/i.test(head[2]) && (/status/i.test(head[3]) || /^(?:sl|s\.?no|#)/i.test(head[0])))
    );
  }

  function isMarksHeader(head) {
    return head.some((v, i) => /\bcie\b/i.test(v) && !/\bcie[\s.-]*\d/i.test(v) && /att/i.test(head[i + 1] ?? ""));
  }

  function isElementHidden(node) {
    let cur = node;
    for (let depth = 0; cur && depth < 12; depth++) {
      if (cur.nodeType !== 3) {
        if (cur.hidden === true) return true;
        if (typeof cur.getAttribute === "function") {
          if (cur.hasAttribute?.("hidden")) return true;
          if (String(cur.getAttribute("aria-hidden") ?? "").toLowerCase() === "true") return true;
          const styleAttr = String(cur.getAttribute("style") ?? "").toLowerCase();
          if (/(?:^|;)\s*display\s*:\s*none\b/.test(styleAttr) || /(?:^|;)\s*visibility\s*:\s*hidden\b/.test(styleAttr)) {
            return true;
          }
        }
        const st = cur.style;
        if (st && (st.display === "none" || st.visibility === "hidden")) return true;
      }
      cur = cur.parentElement;
    }
    return false;
  }

  function isVisibleLink(el, checkLiveLayout = true) {
    if (!el || isElementHidden(el)) return false;
    if (checkLiveLayout) {
      if (typeof el.getClientRects === "function" && el.getClientRects().length === 0) {
        return false;
      }
      if (typeof window !== "undefined" && typeof window.getComputedStyle === "function" && el.nodeType === 1) {
        try {
          const style = window.getComputedStyle(el);
          if (style && (style.display === "none" || style.visibility === "hidden")) return false;
        } catch {}
      }
    }
    return true;
  }

  function domLinesRespectingVisibility(node, skippedTables) {
    if (!node) return "";
    if (node.nodeType === 3) return node.textContent ?? "";
    const tag = String(node.tagName ?? "").toUpperCase();
    if (tag === "IMG" || tag === "SVG" || tag === "SCRIPT" || tag === "STYLE" || tag === "NOSCRIPT") {
      return "";
    }
    if (node.nodeType === 1) {
      if (skippedTables && tag === "TABLE" && skippedTables.has(node)) return "\n";
      if (node.hidden === true) return "";
      if (typeof node.getAttribute === "function") {
        if (node.hasAttribute?.("hidden") || String(node.getAttribute("aria-hidden") ?? "").toLowerCase() === "true") {
          return "";
        }
        const styleAttr = String(node.getAttribute("style") ?? "").toLowerCase();
        if (/(?:^|;)\s*display\s*:\s*none\b/.test(styleAttr) || /(?:^|;)\s*visibility\s*:\s*hidden\b/.test(styleAttr)) {
          return "";
        }
      }
      const st = node.style;
      if (st && (st.display === "none" || st.visibility === "hidden")) return "";
    }
    if (tag === "BR") return "\n";
    const children = node.childNodes?.length
      ? Array.from(node.childNodes)
      : node.children?.length
        ? Array.from(node.children)
        : null;
    if (!children) return node.textContent ?? "";
    const block = /^(?:DIV|P|LI|UL|OL|H[1-6]|TR|TD|TH|TABLE|SECTION|HEADER|FOOTER|ASIDE|ARTICLE|DL|DT|DD)$/.test(tag);
    let out = block ? "\n" : "";
    for (const child of children) {
      const part = domLinesRespectingVisibility(child, skippedTables);
      // Adjacent badges often have no whitespace text node between them.
      if (child.tagName === "SPAN" && /\S$/.test(out) && /^\S/.test(part)) out += " ";
      out += part;
    }
    if (block) out += "\n";
    return out;
  }

  function extractPageLines(doc) {
    if (!doc) return [];
    const body = doc.body ?? doc;
    const allTables = typeof doc.querySelectorAll === "function" ? [...(doc.querySelectorAll("table") ?? [])] : [];
    const skippedTables = new Set();
    for (const table of allTables) {
      const firstRow = table.rows?.[0];
      if (!firstRow) continue;
      const head = cells(firstRow);
      if (isCourseHeaderRow(head) || isAttendanceHeader(head) || isMarksHeader(head)) {
        skippedTables.add(table);
      }
    }
    if (body && (body.childNodes?.length || body.children?.length)) {
      const walked = domLinesRespectingVisibility(body, skippedTables);
      if (walked.trim()) return splitTextLines(walked);
    }
    const raw = typeof body?.innerText === "string" && body.innerText.trim()
      ? body.innerText
      : body?.textContent ?? "";
    return splitTextLines(raw);
  }

  function weekdayMatchesIso(isoDate, targetWeekday) {
    const parsed = new Date(`${isoDate}T00:00:00Z`);
    if (Number.isNaN(parsed.getTime())) return false;
    const jsDay = parsed.getUTCDay();
    const isoDay = jsDay === 0 ? 7 : jsDay;
    return isoDay === targetWeekday;
  }

  function normalizeBranchSectionToken(raw, maxLen) {
    const clean = String(raw ?? "")
      .trim()
      .replace(/^[,;:|/\-–·.\s]+|[,;:|/\-–·.\s]+$/g, "")
      .replace(/\s+/g, " ")
      .toUpperCase();
    if (!clean || clean.length > maxLen || hasControl(clean)) return null;
    return clean;
  }

  function stripDegreeAndTimetablePrefix(rawBranch) {
    let value = String(rawBranch ?? "").trim();
    value = value.replace(/^(?:time\s*[-]?\s*table|class\s+schedule)\s*[:\-–|·\s]*/i, "");
    value = value.replace(/^(?:B\.?\s*E\.?|B\.?\s*TECH\.?|M\.?\s*TECH\.?|B\.?\s*ARCH\.?|M\.?C\.?A\.?|M\.?B\.?A\.?|B\.?\s*C\.?A\.?)\b\.?\s*/i, "");
    value = value.replace(/^(?:branch|dept|department|program)\s*[:\-–.]?\s*/i, "");
    return normalizeBranchSectionToken(value, 24);
  }

  function parseTimetableHeaderMeta(lines) {
    const foundSemesters = new Set();
    const foundBranches = new Set();
    const foundSections = new Set();
    const headerRegex = /^(?:(?:time\s*[-]?\s*table|class\s+schedule)\s*[:\-–|·\s]*)?(.+?)\bSEM(?:ESTER)?\s*[:\-–.]?\s*0*(\d{1,2})\b(?:\s*[,;|/\-–·\s]+\s*SEC(?:TION)?\s*[:\-–.]?\s*([A-Za-z0-9]{1,8})\b)?(?:\s*[,;|/\-–·.\s]*)?$/i;
    const ordinalHeaderRegex = /^(?:(?:time\s*[-]?\s*table|class\s+schedule)\s*[:\-–|·\s]*)?(.+?)\b0*(\d{1,2})(?:st|nd|rd|th)\s+SEM(?:ESTER)?\b(?:\s*[,;|/\-–·\s]+\s*SEC(?:TION)?\s*[:\-–.]?\s*([A-Za-z0-9]{1,8})\b)?(?:\s*[,;|/\-–·.\s]*)?$/i;
    const semSecOnlyRegex = /\b(?:SEM(?:ESTER)?\s*[:\-–.]?\s*0*(\d{1,2})|0*(\d{1,2})(?:st|nd|rd|th)\s+SEM(?:ESTER)?)\b\s*[,;|/\-–·\s]+\s*SEC(?:TION)?\s*[:\-–.]?\s*([A-Za-z0-9]{1,8})\b/i;
    const standaloneDegreeBranchRegex = /^(?:B\.?\s*E\.?|B\.?\s*TECH\.?|M\.?\s*TECH\.?|B\.?\s*ARCH\.?|M\.?C\.?A\.?|M\.?B\.?A\.?|B\.?\s*C\.?A\.?)\b\.?\s+([A-Za-z0-9& ]{2,24})$/i;
    const standaloneSemRegex = /^(?:sem(?:ester)?\s*[:\-–.]?\s*0*(\d{1,2})|0*(\d{1,2})(?:st|nd|rd|th)\s+sem(?:ester)?)$/i;

    for (const line of lines) {
      if (tryTimeRange(line)) continue;
      if (/^(?:timetable|time\s*table)\s+(?:for\s+)?(?:mon|tue|wed|thu|fri|sat|sun)/i.test(line)) continue;

      const fullMatch = line.match(headerRegex) ?? line.match(ordinalHeaderRegex);
      if (fullMatch) {
        const prefix = fullMatch[1] ?? "";
        const hasDegreeOrSeparatorOrSec =
          /(?:B\.?\s*E\.?|B\.?\s*TECH\.?|M\.?\s*TECH\.?|B\.?\s*ARCH\.?|M\.?C\.?A\.?|M\.?B\.?A\.?|B\.?\s*C\.?A\.?)\b/i.test(prefix) ||
          /[,;|/·\-–]/.test(prefix) ||
          Boolean(fullMatch[3]);
        if (hasDegreeOrSeparatorOrSec) {
          const sem = Number(fullMatch[2]);
          if (sem >= 1 && sem <= 12) foundSemesters.add(sem);
          const branch = stripDegreeAndTimetablePrefix(prefix);
          if (branch) foundBranches.add(branch);
          const sec = normalizeBranchSectionToken(fullMatch[3], 16);
          if (sec) foundSections.add(sec);
          continue;
        }
      }

      const semSecMatch = line.match(semSecOnlyRegex);
      if (semSecMatch) {
        const sem = Number(semSecMatch[1] ?? semSecMatch[2]);
        if (sem >= 1 && sem <= 12) foundSemesters.add(sem);
        const sec = normalizeBranchSectionToken(semSecMatch[3], 16);
        if (sec) foundSections.add(sec);
        continue;
      }

      const standaloneDeg = line.match(standaloneDegreeBranchRegex);
      if (standaloneDeg) {
        const branch = stripDegreeAndTimetablePrefix(line);
        if (branch) foundBranches.add(branch);
        continue;
      }

      const standaloneSem = line.match(standaloneSemRegex);
      if (standaloneSem) {
        const sem = Number(standaloneSem[1] ?? standaloneSem[2]);
        if (sem >= 1 && sem <= 12) foundSemesters.add(sem);
        continue;
      }

      const explicitBranch = line.match(/^branch\s*[:\-–]\s*(.+)$/i);
      if (explicitBranch) {
        const branch = stripDegreeAndTimetablePrefix(explicitBranch[1]);
        if (branch) foundBranches.add(branch);
      }
      const explicitSection = line.match(/^sec(?:tion)?\s*(?:[:\-–.]\s*|\s+)([A-Za-z0-9 ]{1,16})$/i);
      if (explicitSection) {
        const sec = normalizeBranchSectionToken(explicitSection[1], 16);
        if (sec) foundSections.add(sec);
      }
    }

    if (foundSemesters.size > 1 || foundBranches.size > 1 || foundSections.size > 1) {
      return {
        conflict: true,
        conflictMessage: "Conflicting semester, branch, or section header on timetable.",
        semester: null,
        branch: null,
        section: null,
      };
    }

    return {
      conflict: false,
      conflictMessage: null,
      semester: foundSemesters.size === 1 ? [...foundSemesters][0] : null,
      branch: foundBranches.size === 1 ? [...foundBranches][0] : null,
      section: foundSections.size === 1 ? [...foundSections][0] : null,
    };
  }

  function dashboardMetadata(doc, nonCourseTables = []) {
    if (!doc) return { branch: null, section: null, conflict: false, conflictMessage: null };
    const lines = [];
    for (const table of nonCourseTables) {
      for (const row of table.rows ?? []) {
        const pair = tableCellPairs(cells(row));
        for (const [k, v] of pair) {
          lines.push(`${cleanLabelText(k)}: ${v}`);
        }
      }
    }
    const bodyText = doc.body?.innerText ?? doc.body?.textContent ?? "";
    lines.push(...splitTextLines(bodyText));

    const branches = new Set();
    const sections = new Set();
    for (const line of lines) {
      const mBranch = line.match(/^branch\s*[:\-–]\s*(.+)$/i);
      if (mBranch) {
        const b = stripDegreeAndTimetablePrefix(mBranch[1]);
        if (b) branches.add(b);
      }
      const mSection = line.match(/^sec(?:tion)?\s*[:\-–]\s*([A-Za-z0-9 ]{1,16})$/i);
      if (mSection) {
        const s = normalizeBranchSectionToken(mSection[1], 16);
        if (s) sections.add(s);
      }
    }
    if (branches.size > 1 || sections.size > 1) {
      return {
        branch: null,
        section: null,
        conflict: true,
        conflictMessage: "Conflicting branch or section label on dashboard.",
      };
    }
    return {
      branch: branches.size === 1 ? [...branches][0] : null,
      section: sections.size === 1 ? [...sections][0] : null,
      conflict: false,
      conflictMessage: null,
    };
  }

  function looksLikeAlternateCourseCode(token) {
    const clean = String(token ?? "").trim().toUpperCase();
    return /^(?=[A-Z0-9./_-]*\d)(?=[A-Z0-9./_-]*[A-Z])[A-Z0-9][A-Z0-9./_-]{2,23}$/.test(clean);
  }

  function classifyCardExtraLines(extraLines) {
    let batch = null;
    let room = null;
    const roomHintRegex = /\b(?:room|venue|hall|lab|laboratory|auditorium|workshop|studio|block|esb|lhc|des|apex|cr|lh|sem)\b/i;
    const facultyPrefixRegex = /^(?:dr|prof|mr|mrs|ms|miss|shri|smt|er|faculty|staff|instructor|lecturer|teacher)\b\.?/i;

    const parts = [];
    for (const rawLine of extraLines) {
      for (const seg of String(rawLine ?? "").split(/\s*[,|·]\s*/)) {
        const trimmed = seg.trim().replace(/\s+/g, " ");
        if (trimmed) parts.push(trimmed);
      }
    }

    for (let i = 0; i < parts.length; i++) {
      const line = parts[i];
      if (!line || /^(?:-|—|–|n\/?a|na|none|tba|tbd)$/i.test(line)) continue;

      const batchParen = line.match(/^(.+?)\s*\(\s*(batch\s*[:\-–]?\s*[A-Za-z0-9]{1,8}|[A-Za-z]\d+\s+batch)\s*\)\s*$/i);
      if (batchParen) {
        if (!batch) {
          const checkBatch = normalizeOptionalLabel(batchParen[2].replace(/\s*[:\-–]\s*/, " ").toUpperCase(), 24);
          if (checkBatch.ok) batch = checkBatch.value;
        }
        parts.splice(i + 1, 0, batchParen[1].trim());
        continue;
      }

      const batchMatch = line.match(/^(?:batch\s*[:\-–]?\s*([A-Za-z0-9]{1,8})|([A-Za-z]\d+)\s+batch)$/i);
      if (batchMatch) {
        if (!batch) {
          const bVal = batchMatch[1] ? `BATCH ${batchMatch[1].toUpperCase()}` : `${batchMatch[2].toUpperCase()} BATCH`;
          const checkBatch = normalizeOptionalLabel(bVal, 24);
          if (checkBatch.ok) batch = checkBatch.value;
        }
        continue;
      }

      const explicitRoom = line.match(/^(?:room|venue|hall|classroom|lab\s*(?:no\.?)?)\s*[:\-–]\s*(.+)$/i);
      if (explicitRoom && !facultyPrefixRegex.test(line)) {
        const rCheck = normalizeOptionalLabel(explicitRoom[1], 40);
        if (rCheck.ok && rCheck.value && !room) room = rCheck.value;
        continue;
      }

      if (facultyPrefixRegex.test(line)) {
        continue;
      }

      // First non-batch, non-explicit-room line after the course line is the faculty line,
      // unless it clearly looks like a numbered/known room code (e.g. "ESB 204" or "LHC 101").
      const looksRoomLike = /\d/.test(line) || roomHintRegex.test(line);
      if (looksRoomLike) {
        const rCheck = normalizeOptionalLabel(line, 40);
        if (rCheck.ok && rCheck.value && !room) room = rCheck.value;
      }
    }
    return { batch, room };
  }

  function parseTimetableDayHeading(line) {
    const clean = String(line ?? "").trim().replace(/\s+/g, " ");
    const m = clean.match(
      /^(?:(?:time\s*[-]?\s*table(?:\s+for)?)\s*[:\-–|]?\s*)?(monday|mon|tuesday|tues?|wednesday|wed|thursday|thur?s?|friday|fri|saturday|sat|sunday|sun)\b\s*[,:\-–|(\s]*(\d{1,4}[-/. ](?:[a-z]{3,9}|\d{1,2})[-/. ]\d{1,4})\)?$/i,
    );
    if (!m) return null;
    const dayOfWeek = weekday(m[1]);
    const isoDate = tryDay(m[2]);
    if (!dayOfWeek || !isoDate) return null;
    return { dayOfWeek, date: isoDate, validWeekday: weekdayMatchesIso(isoDate, dayOfWeek) };
  }

  function tryLeadingTimeRange(line) {
    const direct = tryTimeRange(line);
    if (direct) return { range: direct, rest: "" };
    const clean = String(line ?? "").trim().replace(/^timings?\s*[:\-–]\s*/i, "");
    const directStripped = tryTimeRange(clean);
    if (directStripped) return { range: directStripped, rest: "" };
    const m = clean.match(
      /^(\d{1,2}[:.]\d\d(?::00)?(?:\s*[ap]m)?\s*(?:-|–|—|to)\s*\d{1,2}[:.]\d\d(?::00)?(?:\s*[ap]m)?)\s+(?:[-–|]\s*)?(.+)$/i,
    );
    if (!m) return null;
    const range = tryTimeRange(m[1]);
    return range ? { range, rest: m[2].trim() } : null;
  }

  // Parses MSRIT timetable page:
  // Header: 'B.E. CS, SEM 03, SEC B' (variable punctuation/spaces)
  // Per-day headings: 'Timetable MONDAY 07-09-2026'
  // Cards: '09:00 - 10:50' / '24CS31 - SAMPLE COURSE' / faculty line / optional BATCH 1 or room
  function timetable(docOrInput, courseCodes) {
    const emptyUnavailable = {
      status: "UNAVAILABLE",
      semester: null,
      branch: null,
      section: null,
      scopeStart: null,
      scopeEnd: null,
      weekRanges: [],
      entries: [],
      conflict: false,
      conflictMessage: null,
    };
    const knownCodes = toCodeSet(courseCodes);
    const lines = Array.isArray(docOrInput)
      ? docOrInput.flatMap(t => [...(t?.rows ?? [])].flatMap(r => elementLines(r)))
      : docOrInput?.lines
        ? docOrInput.lines
        : extractPageLines(docOrInput);
    if (!lines.length) return emptyUnavailable;

    const headerCandidateLines = [];
    const dayDates = [];
    const cards = [];
    let currentDay = null;
    let currentCard = null;
    let matchedDayHeadings = 0;
    let badDayHeadings = 0;

    function flushCard() {
      if (currentCard) {
        cards.push(currentCard);
        currentCard = null;
      }
    }

    for (let i = 0; i < lines.length; i++) {
      const line = lines[i];
      if (/^(?:[‹«<]\s*)?(?:previous|prev)\s*week$/i.test(line) || /^next\s*week(?:\s*[›»>])?$/i.test(line)) {
        flushCard();
        continue;
      }
      let dayHeading = parseTimetableDayHeading(line);
      if (!dayHeading && i + 1 < lines.length && /^\d{1,4}[-/. ]/.test(lines[i + 1])) {
        dayHeading = parseTimetableDayHeading(line + " " + lines[i + 1]);
        if (dayHeading) i++;
      }
      if (dayHeading) {
        flushCard();
        matchedDayHeadings++;
        if (!dayHeading.validWeekday) {
          badDayHeadings++;
          currentDay = null;
          continue;
        }
        currentDay = dayHeading;
        dayDates.push(dayHeading.date);
        continue;
      }
      if (!currentDay) {
        headerCandidateLines.push(line);
        continue;
      }

      const timeHit = tryLeadingTimeRange(line);
      if (timeHit) {
        flushCard();
        currentCard = {
          date: currentDay.date,
          dayOfWeek: currentDay.dayOfWeek,
          startMinute: timeHit.range[0],
          endMinute: timeHit.range[1],
          bodyLines: timeHit.rest ? [timeHit.rest] : [],
        };
        continue;
      }
      if (currentCard) {
        currentCard.bodyLines.push(line);
      } else {
        headerCandidateLines.push(line);
      }
    }
    flushCard();

    const headerMeta = parseTimetableHeaderMeta(headerCandidateLines);
    if (headerMeta.conflict) {
      return { ...emptyUnavailable, conflict: true, conflictMessage: headerMeta.conflictMessage };
    }

    if (matchedDayHeadings === 0) {
      // A published term can be present even when the week is blank. Never
      // interpret missing rows as permission to replace the cached timetable.
      if (headerMeta.semester && (headerMeta.section || headerMeta.branch ||
          lines.some(line => /^(?:time\s*table|class schedule)$/i.test(line)))) {
        return { ...emptyUnavailable, ...headerMeta };
      }
      return emptyUnavailable;
    }

    const entries = [];
    const exactSeen = new Set();
    const slotRooms = new Map();
    let skipped = badDayHeadings;
    let conflictingRoom = false;

    for (const card of cards) {
      const body = card.bodyLines.filter(l => !isBlankOrBreakCell(l));
      if (!body.length) continue;

      let courseLineIndex = -1;
      let matchedEnrolledCode = null;
      let sawAlternateSchemeCode = false;

      for (let i = 0; i < body.length; i++) {
        const line = body[i];
        const codeMatch = line.match(/^([A-Za-z0-9][A-Za-z0-9./_-]{1,23})(?:\s*[-–—:|]\s*.+|\s+.+)?$/);
        if (!codeMatch) continue;
        const directToken = codeMatch[1].toUpperCase();
        if (knownCodes.has(directToken)) {
          courseLineIndex = i;
          matchedEnrolledCode = directToken;
          break;
        }
        const resolved = resolveKnownCourseCode(line, knownCodes);
        if (resolved) {
          courseLineIndex = i;
          matchedEnrolledCode = resolved;
          break;
        }
        if (looksLikeAlternateCourseCode(directToken) && (i === 0 || /^[^A-Za-z0-9]*$/.test(body[0]) === false)) {
          sawAlternateSchemeCode = true;
        }
      }

      if (!matchedEnrolledCode) {
        if (sawAlternateSchemeCode) {
          // Slot repeated for another scheme/elective code not in student's enrolled roster: ignore cleanly.
          continue;
        }
        skipped++;
        continue;
      }

      const extraLines = body.slice(courseLineIndex + 1);
      const { batch, room } = classifyCardExtraLines(extraLines);
      const batchKey = batch ?? "";
      const slotKey = `${matchedEnrolledCode}|${card.date}|${card.startMinute}|${card.endMinute}|${batchKey}`;
      const existingRoom = slotRooms.get(slotKey);
      if (existingRoom !== undefined) {
        if (existingRoom !== null && room !== null && existingRoom !== room) {
          conflictingRoom = true;
          break;
        }
        if (existingRoom === null && room !== null) {
          slotRooms.set(slotKey, room);
          const idx = entries.findIndex(
            e =>
              e.courseCode === matchedEnrolledCode &&
              e.date === card.date &&
              e.startMinute === card.startMinute &&
              e.endMinute === card.endMinute &&
              (e.batch ?? "") === batchKey,
          );
          if (idx >= 0) entries[idx].room = room;
        }
        continue;
      }

      const dedupKey = `${slotKey}|${room ?? ""}`;
      if (exactSeen.has(dedupKey)) continue;
      exactSeen.add(dedupKey);
      slotRooms.set(slotKey, room ?? null);
      entries.push({
        courseCode: matchedEnrolledCode,
        date: card.date,
        dayOfWeek: card.dayOfWeek,
        startMinute: card.startMinute,
        endMinute: card.endMinute,
        room: room ?? null,
        batch: batch ?? null,
      });
    }

    if (conflictingRoom) {
      return {
        ...emptyUnavailable,
        semester: headerMeta.semester,
        branch: headerMeta.branch,
        section: headerMeta.section,
        conflict: true,
        conflictMessage: "Conflicting room details found for the same timetable slot.",
      };
    }

    const sortedDates = [...new Set(dayDates)].sort();
    const scopeStart = sortedDates[0] ?? null;
    const scopeEnd = sortedDates[sortedDates.length - 1] ?? null;
    const weekRanges = scopeStart && scopeEnd ? [[scopeStart, scopeEnd]] : [];
    const capped = entries.length > 250;
    const boundedEntries = capped ? entries.slice(0, 250) : entries;
    const status = skipped > 0 || capped || !entries.length ? "PARTIAL" : "AVAILABLE";

    return {
      status,
      semester: headerMeta.semester,
      branch: headerMeta.branch,
      section: headerMeta.section,
      scopeStart,
      scopeEnd,
      weekRanges,
      entries: boundedEntries,
      conflict: false,
      conflictMessage: null,
    };
  }

  function mergeTimetableResults(pageResults, hadPartialFailure = false) {
    const emptyUnavailable = {
      status: "UNAVAILABLE",
      semester: null,
      branch: null,
      section: null,
      scopeStart: null,
      scopeEnd: null,
      weekRanges: [],
      entries: [],
      conflict: false,
      conflictMessage: null,
    };
    const valid = (pageResults ?? []).filter(r => r && (r.conflict || r.status !== "UNAVAILABLE"));
    if (!valid.length) return emptyUnavailable;

    for (const r of valid) {
      if (r.conflict) return { ...emptyUnavailable, conflict: true, conflictMessage: r.conflictMessage };
    }

    const sems = new Set(valid.map(r => r.semester).filter(v => v !== null && v !== undefined));
    const branches = new Set(valid.map(r => r.branch).filter(Boolean));
    const sections = new Set(valid.map(r => r.section).filter(Boolean));
    if (sems.size > 1 || branches.size > 1 || sections.size > 1) {
      return {
        ...emptyUnavailable,
        conflict: true,
        conflictMessage: "Conflicting semester, branch, or section across timetable weeks.",
      };
    }

    const mergedEntries = [];
    const slotMap = new Map();
    for (const res of valid) {
      for (const e of res.entries ?? []) {
        const key = `${e.courseCode}|${e.date}|${e.startMinute}|${e.endMinute}|${e.batch ?? ""}`;
        const prev = slotMap.get(key);
        if (prev) {
          if (prev.room !== null && e.room !== null && prev.room !== e.room) {
            return {
              ...emptyUnavailable,
              conflict: true,
              conflictMessage: `Conflicting room entries for ${e.courseCode} on ${e.date}.`,
            };
          }
          if (prev.room === null && e.room !== null) prev.room = e.room;
          continue;
        }
        const clone = { ...e };
        slotMap.set(key, clone);
        mergedEntries.push(clone);
      }
    }

    const allRanges = valid.flatMap(r => r.weekRanges ?? []);
    const allBounds = allRanges.flat().filter(Boolean).sort();
    const anyPartial = hadPartialFailure || valid.some(r => r.status === "PARTIAL");

    return {
      status: anyPartial ? "PARTIAL" : "AVAILABLE",
      semester: sems.size === 1 ? [...sems][0] : null,
      branch: branches.size === 1 ? [...branches][0] : null,
      section: sections.size === 1 ? [...sections][0] : null,
      scopeStart: allBounds[0] ?? null,
      scopeEnd: allBounds[allBounds.length - 1] ?? null,
      weekRanges: allRanges,
      entries: mergedEntries.slice(0, 500),
      conflict: false,
      conflictMessage: null,
    };
  }

  function mapEventKind(title) {
    const raw = String(title ?? "");
    if (/\b(?:minor[\s-]*exam|exam(?:ination)?|cie|see|quiz|viva|practical|lab\s*exam|mid[\s-]*term|test)\b/i.test(raw)) {
      return "EXAM";
    }
    if (/\b(?:holiday|vacation|break|closed|jayanti|festival|pooja|puja|diwali|ugadi|eid|christmas|republic\s*day|independence\s*day)\b/i.test(raw)) {
      return "HOLIDAY";
    }
    if (/\b(?:deadline|due|submission|submit|last\s*date)\b/i.test(raw)) {
      return "DEADLINE";
    }
    return "REMINDER";
  }

  const MONTH_MAP = {
    jan: 1, january: 1,
    feb: 2, february: 2,
    mar: 3, march: 3,
    apr: 4, april: 4,
    may: 5,
    jun: 6, june: 6,
    jul: 7, july: 7,
    aug: 8, august: 8,
    sep: 9, sept: 9, september: 9,
    oct: 10, october: 10,
    nov: 11, november: 11,
    dec: 12, december: 12,
  };

  function makeValidIsoDate(year, month, dayNum) {
    if (!Number.isInteger(year) || !Number.isInteger(month) || !Number.isInteger(dayNum)) return null;
    if (year < 2000 || year > 2100 || month < 1 || month > 12 || dayNum < 1 || dayNum > 31) return null;
    const iso = `${year}-${String(month).padStart(2, "0")}-${String(dayNum).padStart(2, "0")}`;
    const parsed = new Date(`${iso}T00:00:00Z`);
    return !Number.isNaN(parsed.getTime()) && parsed.toISOString().startsWith(iso) ? iso : null;
  }

  function resolveYearForMonth(monthNum, sectionMonth, startDate, endDate) {
    if (sectionMonth && sectionMonth.month === monthNum) {
      return sectionMonth.year;
    }
    if (startDate && endDate) {
      const sy = Number(startDate.slice(0, 4));
      const ey = Number(endDate.slice(0, 4));
      const candidates = [];
      for (let y = sy; y <= ey; y++) {
        const probe = makeValidIsoDate(y, monthNum, 1);
        const startMonth = startDate.slice(0, 7);
        const endMonth = endDate.slice(0, 7);
        const ym = probe?.slice(0, 7);
        if (ym && ym >= startMonth && ym <= endMonth) candidates.push(y);
      }
      if (candidates.length === 1) return candidates[0];
    }
    return sectionMonth ? sectionMonth.year : null;
  }

  // Parses MSRIT Calendar of Events (COE) page:
  // 'COE For ... 3rd SEMESTER 2026-2027'
  // 'Start Date : YYYY-MM-DD', 'End Date : YYYY-MM-DD'
  // Ignores legend ('Holiday'/'Minor-Exam'/'Marks / Attendance Display'/'Feedback') & calendar grid colors/numbers.
  // Parses monthly headings ('SEPTEMBER-2026') -> 'Events' -> explicit dated items ('Sep 7th-Orientation').
  function events(docOrInput, _courseCodes) {
    const emptyUnavailable = {
      status: "UNAVAILABLE",
      semester: null,
      startDate: null,
      endDate: null,
      events: [],
      conflict: false,
      conflictMessage: null,
    };
    const lines = Array.isArray(docOrInput)
      ? docOrInput.flatMap(t => [...(t?.rows ?? [])].flatMap(r => elementLines(r)))
      : docOrInput?.lines
        ? docOrInput.lines
        : extractPageLines(docOrInput);
    if (!lines.length) return emptyUnavailable;

    const foundSemesters = new Set();
    let startDate = null;
    let endDate = null;
    let badBounds = false;
    let sawCoeBanner = false;
    let primaryHeader = true;
    let hasExplicitCoeHeader = false;
    let sawCoeStructure = false;
    let currentSectionMonth = null;
    let inEventsList = false;
    let skipped = 0;

    const items = [];
    const exactSeen = new Set();
    const keyCounts = new Map();

    const monthHeadingRegex = /^(january|february|march|april|may|june|july|august|september|october|november|december|jan|feb|mar|apr|jun|jul|aug|sep|sept|oct|nov|dec)\s*[-–—/\s,]+\s*((?:19|20)\d\d)$/i;
    const fullDateLineRegex = /^(\d{4}[-/.]\d{1,2}[-/.]\d{1,2}|\d{1,2}[-/.]\d{1,2}[-/.]\d{4})\s*[-–—:]\s*(.+)$/;
    const eventItemRegex = /^(?:(january|february|march|april|may|june|july|august|september|october|november|december|jan|feb|mar|apr|jun|jul|aug|sep|sept|oct|nov|dec)\s+)?0*(\d{1,2})(?:st|nd|rd|th)?(?:\s*(?:-|–|to)\s*(?:(january|february|march|april|may|june|july|august|september|october|november|december|jan|feb|mar|apr|jun|jul|aug|sep|sept|oct|nov|dec)\s+)?0*(\d{1,2})(?:st|nd|rd|th)?(?!\s*[-–]\s*(?:year|sem(?:ester)?|phase|batch)\b))?\s*[-–—:]\s*(.+)$/i;

    for (const line of lines) {
      // Associated calendars and event titles can name unrelated semesters.
      if (/^other\s+coe(?:['’]?s)?\b/i.test(line) || monthHeadingRegex.test(line) ||
          /^events\s*:?$/i.test(line) && sawCoeStructure) primaryHeader = false;
      if (primaryHeader) {
        const banner = /\b(?:coe|calendar\s+of\s+events|academic\s+calendar)\b/i.test(line);
        if (banner) sawCoeBanner = true;
        if (sawCoeBanner && /\bsem(?:ester)?\b/i.test(line)) {
          if (banner) hasExplicitCoeHeader = true;
          for (const m of line.matchAll(/\b0*(\d{1,2})(?:st|nd|rd|th)?\s+sem(?:ester)?\b|\bsem(?:ester)?\s*[:\-–.]?\s*0*(\d{1,2})\b/gi)) {
            const sem = Number(m[1] ?? m[2]);
            if (sem >= 1 && sem <= 12) foundSemesters.add(sem);
          }
          continue;
        }
      }

      const startMatch = line.match(/^start\s*date\s*[:\-–]\s*(.+)$/i);
      if (startMatch) {
        sawCoeStructure = true;
        const d = tryDay(startMatch[1]);
        if (d) startDate = d;
        else badBounds = true;
        continue;
      }

      const endMatch = line.match(/^end\s*date\s*[:\-–]\s*(.+)$/i);
      if (endMatch) {
        sawCoeStructure = true;
        const d = tryDay(endMatch[1]);
        if (d) endDate = d;
        else badBounds = true;
        continue;
      }

      const mh = line.match(monthHeadingRegex);
      if (mh) {
        sawCoeStructure = true;
        const mNum = MONTH_MAP[mh[1].toLowerCase()];
        const yearNum = Number(mh[2]);
        currentSectionMonth = mNum && yearNum >= 2000 && yearNum <= 2100 ? { month: mNum, year: yearNum } : null;
        inEventsList = false;
        continue;
      }

      if (/^events?\s*:?$/i.test(line)) {
        if (currentSectionMonth || sawCoeBanner || sawCoeStructure) {
          sawCoeStructure = true;
          inEventsList = true;
        }
        continue;
      }

      if (!inEventsList) continue;

      if (/^(?:legend|note|notes|holiday|minor[\s-]*exam|marks\s*\/\s*attendance\s*display|feedback|sun|mon|tue|wed|thu|fri|sat)\s*:?$/i.test(line) || /^legend\b/i.test(line) || /^notes?\s*:/i.test(line)) {
        if (/^legend\b/i.test(line) || /^notes?\s*(?::|$)/i.test(line)) inEventsList = false;
        continue;
      }
      if (/^no\s+events?\b/i.test(line)) continue;

      // Full numeric date line inside Events
      const fullDateMatch = line.match(fullDateLineRegex);
      if (fullDateMatch) {
        const iso = tryDay(fullDateMatch[1]);
        const titleCheck = normalizeOptionalLabel(fullDateMatch[2], 100);
        if (!iso || !titleCheck.ok || !titleCheck.value) {
          skipped++;
          continue;
        }
        const title = titleCheck.value;
        const kind = mapEventKind(title);
        const base = `${kind}|${iso}|${title.toLowerCase()}`;
        const dedup = `${base}|exact`;
        if (!exactSeen.has(dedup)) {
          exactSeen.add(dedup);
          const occ = (keyCounts.get(base) ?? 0) + 1;
          keyCounts.set(base, occ);
          items.push({
            sourceKey: occ === 1 ? base : `${base}#${occ}`,
            kind,
            title,
            date: iso,
            minute: null,
            endMinute: null,
            location: null,
          });
        }
        continue;
      }

      const evMatch = line.match(eventItemRegex);
      if (!evMatch) continue;

      const [, rawM1, rawD1, rawM2, rawD2, rawTitle] = evMatch;
      // Require either explicit month name (e.g. "Sep 7th-Orientation") or an active monthly heading with day >= 1
      const m1 = rawM1 ? MONTH_MAP[rawM1.toLowerCase()] : currentSectionMonth?.month ?? null;
      const d1 = Number(rawD1);
      const y1 = m1 ? resolveYearForMonth(m1, currentSectionMonth, startDate, endDate) : null;
      const titleCheck = normalizeOptionalLabel(rawTitle, 100);
      if (!m1 || !y1 || !titleCheck.ok || !titleCheck.value) {
        skipped++;
        continue;
      }
      const title = titleCheck.value;
      const kind = mapEventKind(title);

      if (rawD2 !== undefined) {
        const m2 = rawM2 ? MONTH_MAP[rawM2.toLowerCase()] : m1;
        const d2 = Number(rawD2);
        const y2 = m2 ? resolveYearForMonth(m2, currentSectionMonth, startDate, endDate) : null;
        if (!m2 || !y2 || m2 !== m1 || d2 < d1 || d2 - d1 > 14) {
          skipped++;
          continue;
        }
        for (let dayNum = d1; dayNum <= d2; dayNum++) {
          const iso = makeValidIsoDate(y1, m1, dayNum);
          if (!iso) {
            skipped++;
            continue;
          }
          const base = `${kind}|${iso}|${title.toLowerCase()}`;
          const dedup = `${base}|exact`;
          if (exactSeen.has(dedup)) continue;
          exactSeen.add(dedup);
          const occ = (keyCounts.get(base) ?? 0) + 1;
          keyCounts.set(base, occ);
          items.push({
            sourceKey: occ === 1 ? base : `${base}#${occ}`,
            kind,
            title,
            date: iso,
            minute: null,
            endMinute: null,
            location: null,
          });
        }
      } else {
        const iso = makeValidIsoDate(y1, m1, d1);
        if (!iso) {
          skipped++;
          continue;
        }
        const base = `${kind}|${iso}|${title.toLowerCase()}`;
        const dedup = `${base}|exact`;
        if (exactSeen.has(dedup)) continue;
        exactSeen.add(dedup);
        const occ = (keyCounts.get(base) ?? 0) + 1;
        keyCounts.set(base, occ);
        items.push({
          sourceKey: occ === 1 ? base : `${base}#${occ}`,
          kind,
          title,
          date: iso,
          minute: null,
          endMinute: null,
          location: null,
        });
      }
    }

    if (!sawCoeStructure && !hasExplicitCoeHeader) {
      return emptyUnavailable;
    }
    if (foundSemesters.size > 1) {
      return {
        ...emptyUnavailable,
        conflict: true,
        conflictMessage: "Conflicting semester labels on Calendar of Events page.",
      };
    }
    if (startDate && endDate && endDate < startDate) {
      return {
        ...emptyUnavailable,
        conflict: true,
        conflictMessage: "Calendar of Events end date precedes start date.",
      };
    }

    const capped = items.length > 300;
    const boundedItems = capped ? items.slice(0, 300) : items;
    const status = skipped > 0 || badBounds || capped || !items.length ? "PARTIAL" : "AVAILABLE";

    return {
      status,
      semester: foundSemesters.size === 1 ? [...foundSemesters][0] : null,
      startDate,
      endDate,
      events: boundedItems,
      conflict: false,
      conflictMessage: null,
    };
  }

  // Only use a count explicitly attached to the table, never page-wide numbers.
  function attendanceBadge(table) {
    let node = table;
    for (let depth = 0; node && depth < 3; depth++, node = node.parentElement) {
      const heading = node.previousElementSibling;
      if (!heading) continue;
      if (heading.tagName === "TABLE" || heading.querySelector?.("table")) break;
      const hit = text(heading).match(/^(present|absent)(?:\s*list)?\s*classes\s*:?\s*(\d{1,5})$/i);
      if (hit) return [hit[1].toLowerCase(), +hit[2]];
      break;
    }
    return null;
  }

  function attendanceDetail(tables) {
    function requireAttendance(valid, reason) {
      if (!valid) throw new Error("ATT_" + reason);
    }
    const slots = [], unresolved = [], badges = new Map(), sections = new Set();
    for (const table of tables) {
      const rows = Array.from(table.rows, cells);
      const head = rows.shift();
      if (!head) continue;
      const dateIndex = head.findIndex(v => /\bdate\b/i.test(v));
      const timeIndex = head.findIndex(v => /\btime\b/i.test(v));
      if (dateIndex < 0 || timeIndex < 0) continue;
      const statusIndex = head.findIndex((v, i) => i !== dateIndex && i !== timeIndex &&
        /status|^attendance$|present\s*\/\s*absent/i.test(v));
      const serial = head.findIndex(v => /^(sl|sr|s\.?\s*no|serial|#)/i.test(v));
      const indices = [serial < 0 ? 0 : serial, dateIndex, timeIndex, statusIndex < 0 ? 3 : statusIndex];
      requireAttendance(new Set(indices).size === 4 && head.length >= 4, "HEADER");
      const badge = attendanceBadge(table);
      const signature = tables.length > 1 ? JSON.stringify([badge, rows]) : "single";
      // A responsive copy with its own identical badge cannot represent more units.
      if (badge && sections.has(signature)) continue;
      requireAttendance(!sections.has(signature), "DUPLICATE");
      sections.add(signature);
      if (badge) {
        requireAttendance(!badges.has(badge[0]), "DUPLICATE");
        badges.set(...badge);
      }
      for (const fields of rows) {
        if (fields.length === 1 && /no (data|record|class)/i.test(fields[0])) continue;
        if (fields.length === head.length && fields.every((v, i) => v === head[i])) continue;
        requireAttendance(fields.length === head.length, "COLUMNS");
        const [index, rawDate, rawTime, status] = indices.map(i => fields[i]);
        requireAttendance(/^\d+$/.test(index), "INDEX");
        requireAttendance(/^(present|absent)$/i.test(status), "STATUS");
        const present = /^present$/i.test(status);
        requireAttendance(!badge || (badge[0] === "present") === present, "COUNTS");
        const date = tryDay(rawDate);
        requireAttendance(date, "DATE");
        const times = portalInterval(rawTime);
        if (!times || times[0] >= times[1]) {
          unresolved.push([slots.length, times?.[0] ?? null, /[ap]m/i.test(rawTime)]);
          slots.push([date, -1, -1, present]);
        } else {
          slots.push([date, ...times, present]);
        }
        requireAttendance(slots.length <= 400, "LIMIT");
      }
    }
    requireAttendance(sections.size, tables.length ? "HEADER" : "NO_TABLE");
    const present = slots.reduce((n, slot) => n + Number(slot[3]), 0);
    for (const [kind, total] of badges) {
      requireAttendance(total === (kind === "present" ? present : slots.length - present), "COUNTS");
    }
    const counts = badges.size === 2 ? [present, slots.length - present] : null;
    requireAttendance(slots.length || counts, "EMPTY");
    return { slots, counts, unresolved };
  }

  // Use independent weeks, not the number of repeated rows, as evidence.
  function resolveTimes(record, entries) {
    const { slots, unresolved } = record;
    delete record.unresolved;
    if (!unresolved?.length) return;
    const weekdayOf = date => new Date(date).getUTCDay() || 7;
    const patterns = new Map();
    for (const [date, start, end] of slots) {
      if (start < 0) continue;
      const key = weekdayOf(date) + ":" + start;
      if (!patterns.has(key)) patterns.set(key, { ends: new Set(), dates: new Set() });
      patterns.get(key).ends.add(end);
      patterns.get(key).dates.add(date);
    }
    const inferred = [];
    for (const [index, start, explicit] of unresolved) {
      if (explicit || start == null) continue;
      const date = slots[index][0], day = weekdayOf(date);
      const pattern = patterns.get(day + ":" + start);
      if (!pattern || pattern.ends.size !== 1 || pattern.dates.has(date)) continue;
      const [end] = pattern.ends;
      if (![50, 55, 110].includes(end - start)) continue;
      const matching = entries.filter(e => e.courseCode === record.code && e.dayOfWeek === day && e.startMinute === start);
      if (matching.some(e => e.endMinute !== end) || pattern.dates.size < (matching.length ? 2 : 3)) continue;
      slots[index][1] = start;
      slots[index][2] = end;
      inferred.push(index);
    }
    if (inferred.length) record.inferred = inferred;
  }

  function attendance(tables) {
    const detail = attendanceDetail(tables);
    resolveTimes(detail, []);
    return detail.slots;
  }

  function score(value) {
    const match = value.match(/^(\d+(?:\.\d+)?)\s*\/\s*(\d+(?:\.\d+)?)$/);
    if (match) {
      const obtained = Number(match[1]);
      const maximum = Number(match[2]);
      check(Number.isFinite(obtained) && Number.isFinite(maximum) && maximum > 0 && obtained <= maximum);
      return ["PUBLISHED", obtained, maximum];
    }
    if (/^(n\/?a|not applicable)$/i.test(value)) return ["INAPPLICABLE", null, null];
    if (/^(pending|not published|yet to be announced)$/i.test(value)) return ["PENDING", null, null];
    check(!/^(?:nan|infinity|-infinity|null|undefined|invalid|error)$/i.test(value));
    check(!/\d/.test(value));
    return ["UNAVAILABLE", null, null];
  }

  // History is a cumulative card followed by labeled badges, not a course marks table.
  function examHistory(doc) {
    // DOMParser documents are detached. Adjacent cards can have no text separators.
    const body = doc.body;
    const fragments = [];
    if (body && doc.createTreeWalker) {
      const walker = doc.createTreeWalker(body, 4); // SHOW_TEXT
      for (let node = walker.nextNode(); node; node = walker.nextNode()) {
        if (!node.parentElement?.closest("script,style,template,[hidden]")) fragments.push(node.nodeValue);
      }
    }
    const raw = (fragments.join(" ") || body?.innerText || body?.textContent || "").replace(/\s+/g, " ");
    const start = raw.search(/\bcumulative\s+history\b/i);
    if (start < 0) return null;
    const text = raw.slice(start);
    const periods = [...text.matchAll(/\b(odd|even)\s+(Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)[a-z]*\s+(20\d\d)\b/gi)];
    const score = (fragment, pattern) => {
      const token = fragment.match(pattern)?.[1];
      if (!token || !/^\d{1,2}(?:\.\d+)?$/.test(token)) return null;
      return Number(token) <= 10 ? Number(token) : null;
    };
    const cgpaPattern = /\bCGPA\s*:?\s*(?:CGPA\s*:\s*)?([\d.]+)/i;
    const overall = score(text.slice(0, periods[0]?.index ?? text.length), cgpaPattern);
    const terms = [];
    for (const [index, match] of periods.entries()) {
      const header = text.slice(match.index, periods[index + 1]?.index ?? text.length)
        .split(/course\s*code/i)[0].slice(0, 350);
      const sgpa = score(header, /\bSGPA\s*:?\s*([\d.]+)/i);
      const cgpa = score(header, cgpaPattern);
      if (sgpa === null && cgpa === null) continue;
      const earned = header.match(/\b(?:credits?\s+earned|earned\s+credits?)\s*:?\s*(\d+(?:\.\d+)?)\b/i);
      const credits = earned && Number(earned[1]) <= 100 ? { earnedCredits: Number(earned[1]) } : {};
      terms.push({ ...credits, period: match[1] + " " + match[2] + " " + match[3], sgpa, cgpa });
    }
    if (terms.length > 36 || new Set(terms.map(t => t.period.toLowerCase())).size !== terms.length) return null;
    return overall !== null || terms.length ? { overall, terms } : null;
  }

  function marks(tables) {
    const candidates = [];
    for (const table of tables) {
      const rows = Array.from(table.rows, cells);
      const head = rows.shift();
      const index = head?.findIndex((v, i) =>
        /\bcie\b/i.test(v) && !/\bcie[\s.-]*\d/i.test(v) && /att/i.test(head[i + 1] ?? ""),
      ) ?? -1;
      if (index < 1) continue;
      check(index <= 30 && rows.length === 1 && rows[0].length === head.length);
      const row = rows[0];
      const parsedMarks = head.slice(0, index).map((label, i) => {
        check(label && label.length <= 60 && !hasControl(label));
        return [label, ...score(row[i])];
      });
      check(new Set(parsedMarks.map(m => m[0].toLowerCase())).size === parsedMarks.length);
      const finalScore = score(row[index]);
      candidates.push({ marks: parsedMarks, final: finalScore.slice(1) });
    }
    check(candidates.length === 1);
    return candidates[0];
  }

  const LIVE_ORIGIN = "https://parents.msrit.edu";
  const LIVE_PREFIX = "/newparents";
  const USN_TOKEN_SOURCE = "1MS\\d{2}[A-Z]{2,4}\\d{2,3}";
  const STRICT_NAME_LABEL = /^(?:student(?:['’]s)?\s*name|name\s+of\s+(?:the\s+)?student)$/i;
  const BARE_NAME_LABEL = /^name$/i;
  const USN_LABEL = /^(?:usn|university\s+seat\s+number|student\s+usn)$/i;
  const USN_LINE = new RegExp(
    `^(?:(?:usn|university\\s+seat\\s+number|student\\s+usn|student\\s+id)\\s*[:\\-–]?\\s*)?${USN_TOKEN_SOURCE}$`,
    "i",
  );
  const NAME_CONTEXT_DISQUALIFIER =
    /\b(?:father|mother|parent|guardian|proctor|mentor|faculty|instructor|teacher|course|subject)\b/i;
  const IDENTITY_WORD = /(?:usn|student\s*id)/i;
  const NON_NAME_WORDS =
    /\b(?:student|students|parent|parents|guardian|guardians|father|mother|proctor|mentor|faculty|instructor|teacher|professor|mr|mrs|ms|miss|dr|prof|portal|dashboard|semester|welcome|login|logout|signin|signout|profile|photo|image|avatar|picture|details|information|info|account|attendance|cie|marks|course|courses|subject|subjects|usn|university|seat|number|dob|date|birth|branch|section|program|department|college|institute|name|names|result|results|report|reports|home|page|menu|settings|password|captcha|verification|code|academic|year|previous|current|scheme|syllabus|computer|science|engineering|technology|electronics|mechanical|civil)\b/i;
  const USN_TOKEN_REGEX = new RegExp(`\\b${USN_TOKEN_SOURCE}\\b`, "gi");

  function isCourseHeaderRow(head) {
    return (
      head.length === 6 &&
      /code/i.test(head[0]) &&
      /att/i.test(head[4]) &&
      /cie/i.test(head[5])
    );
  }

  function isOfficialPortalUrl(url) {
    return (
      url.protocol === "https:" &&
      url.origin === LIVE_ORIGIN &&
      (url.pathname === LIVE_PREFIX || url.pathname.startsWith(LIVE_PREFIX + "/")) &&
      !url.username &&
      !url.password
    );
  }

  function loginForm(doc, currentHref) {
    if (!doc) return null;
    let current;
    try {
      const href = currentHref || (typeof location !== "undefined" ? location.href : "");
      current = new URL(href);
    } catch {
      return null;
    }
    if (!isOfficialPortalUrl(current)) return null;
// USN input validation
    const usn = doc.querySelector?.('input[placeholder="USN" i]');
    if (!usn || !usn.form || usn.disabled || usn.readOnly) return null;
    if (typeof usn.type === "string" && usn.type.toLowerCase() === "hidden") return null;
    if (typeof usn.getClientRects !== "function" || !usn.getClientRects().length) return null;
// form sybmission target & method check
    let target;
    try {
      target = new URL(usn.form.action || current.href, current.href);
    } catch {
      return null;
    }
    if (!isOfficialPortalUrl(target) || String(usn.form.method || "").toLowerCase() !== "post") {
      return null;
    }

    const selects = [...(usn.form.querySelectorAll?.("select") ?? [])].filter(s => !s.disabled);
    if (selects.length !== 3) return null;
// DOB count & visibility check
    const isVisible = el =>
      (!el.closest || !el.closest("[hidden],[aria-hidden='true']")) &&
      (typeof el.getClientRects !== "function" || el.getClientRects().length > 0);
    if (!isVisible(usn) || !selects.every(isVisible)) return null;
// Identify day, month and year dropdowns
    const day = selects.find(s => s.options.length >= 28 && s.options.length <= 32);
    const month = selects.find(s => s.options.length >= 12 && s.options.length <= 13);
    const year = selects.find(s => [...s.options].some(o => /^(19|20)\d\d$/.test(o.text.trim())));
    if (!day || !month || !year || new Set([day, month, year]).size !== 3) return null;
    return { usn, day, month, year, selects };
  }

  // Validates USN and ISO DOB, populates the login fields with input/change events, and verifies the resulting state.
  function fillLogin(form, login) {
    if (!form || !login || typeof login.usn !== "string" || typeof login.dob !== "string") {
      return false;
    }
    const usnValue = login.usn.trim();
    const dobMatch = login.dob.match(/^(\d{4})-(\d{2})-(\d{2})$/);
    if (!usnValue || !dobMatch) return false;
    const y = Number(dobMatch[1]);
    const m = Number(dobMatch[2]);
    const d = Number(dobMatch[3]);
    if (y < 1900 || y > 2100 || m < 1 || m > 12 || d < 1 || d > 31) return false;
    const iso = `${dobMatch[1]}-${dobMatch[2]}-${dobMatch[3]}`;
    const parsed = new Date(`${iso}T00:00:00Z`);
    if (Number.isNaN(parsed.getTime()) || !parsed.toISOString().startsWith(iso)) return false;

    const months = "jan feb mar apr may jun jul aug sep oct nov dec".split(" ");
    function choice(field) {
      const n = field === form.year ? y : field === form.month ? m : d;
      const candidates = [...field.options].filter(
        o =>
          !o.disabled &&
          o.value !== "" &&
          (+o.text.trim() === n ||
            (field === form.month && o.text.trim().slice(0, 3).toLowerCase() === months[m - 1])),
      );
      return candidates.length === 1 ? candidates[0] : null;
    }
    function notify(field) {
      for (const type of ["input", "change"]) {
        field.dispatchEvent(new Event(type, { bubbles: true }));
      }
    }

    if (!form.selects.every(choice)) return false;
    // Give the username handler a chance to initialize the selectors first.
    form.usn.value = usnValue;
    notify(form.usn);
    // Resolve each choice again: earlier selections can rebuild subsequent lists.
    for (const field of form.selects) {
      const option = choice(field);
      if (!option || field.disabled || field.isConnected === false) return false;
      field.selectedIndex = [...field.options].indexOf(option);
      notify(field);
    }
    return (
      form.usn.value === usnValue &&
      form.selects.every(field => {
        const expected = choice(field);
        return (
          expected &&
          field.isConnected !== false &&
          field.options[field.selectedIndex] === expected
        );
      })
    );
  }

  function normalizeStudentName(raw) {
    if (typeof raw !== "string") return null;
    const cleaned = raw.trim().replace(/\s+/g, " ");
    if (cleaned.length < 2 || cleaned.length > 60 || hasControl(cleaned)) return null;
    if (/\d/.test(cleaned)) return null;
    if (/\b1MS\d{2}[A-Z]{2,4}\d{2,3}\b/i.test(cleaned)) return null;
    if (!/^\p{L}[\p{L} .'-]*[\p{L}.]$/u.test(cleaned)) return null;
    if (
      /^(?:student|parent|guardian|father|mother|proctor|mentor|faculty|instructor|teacher|msrit|rit|portal|dashboard|welcome|semester|unknown|null|undefined|none|n\/?a|unavailable|pending|name|usn|dob|course|attendance|cie|dr\.?|prof\.?)$/i.test(
        cleaned,
      ) ||
      /^(?:dr|prof)\.?\s+/i.test(cleaned)
    ) {
      return null;
    }
    return cleaned;
  }

  function cleanLabelText(raw) {
    return String(raw ?? "")
      .trim()
      .replace(/\s+/g, " ")
      .replace(/[:\-–\s]+$/, "");
  }

  function tableCellPairs(rowCells) {
    if (rowCells.length === 3 && /^[:\-–]$/.test(rowCells[1])) {
      return [[rowCells[0], rowCells[2]]];
    }
    const pairs = [];
    if (rowCells.length >= 2 && rowCells.length % 2 === 0) {
      for (let i = 0; i < rowCells.length; i += 2) {
        pairs.push([rowCells[i], rowCells[i + 1]]);
      }
    } else {
      for (let i = 0; i + 1 < rowCells.length; i++) {
        pairs.push([rowCells[i], rowCells[i + 1]]);
      }
    }
    return pairs;
  }

  function addNameCandidate(candidates, raw) {
    const valid = normalizeStudentName(raw);
    if (!valid) return;
    const key = valid.toLowerCase();
    const existing = candidates.get(key);
    if (!existing) {
      candidates.set(key, valid);
    } else if (existing === existing.toUpperCase() && valid !== valid.toUpperCase()) {
      candidates.set(key, valid);
    }
  }

  function splitTextLines(raw) {
    return String(raw ?? "")
      .split(/\r?\n|\t+|\s*\|\s*/)
      .map(l => l.trim().replace(/\s+/g, " "))
      .filter(Boolean);
  }

  function hasUsnToken(text) {
    return new RegExp(USN_TOKEN_REGEX.source, "i").test(text);
  }

  function isUsnLine(line) {
    return USN_LINE.test(line.trim());
  }

  function unlabeledProfileName(raw) {
    const valid = normalizeStudentName(raw);
    if (!valid || NON_NAME_WORDS.test(valid) || valid.split(/\s+/).length > 6) return null;
    return valid;
  }

  function stripNameLabel(raw) {
    return raw.replace(
      /^(?:student(?:['’]s)?\s*name|name\s+of\s+(?:the\s+)?student|name)\s*[:\-–—]\s*/i,
      "",
    );
  }

  function domTextWithBreaks(node) {
    if (!node) return "";
    if (typeof node === "string") return node;
    if (node.nodeType === 3) return node.textContent ?? "";
    const tag = String(node.tagName ?? "").toUpperCase();
    // Never inspect image attributes or alternative text.
    if (tag === "IMG" || tag === "SVG" || tag === "SCRIPT" || tag === "STYLE" || tag === "NOSCRIPT") {
      return "";
    }
    if (tag === "BR") return "\n";
    const children = node.childNodes?.length
      ? Array.from(node.childNodes)
      : node.children?.length
        ? Array.from(node.children)
        : null;
    if (!children) return node.textContent ?? "";
    const block = /^(?:DIV|P|LI|UL|OL|H[1-6]|TR|TD|TH|TABLE|SECTION|HEADER|FOOTER|ASIDE|ARTICLE|DL|DT|DD)$/.test(tag);
    let out = block ? "\n" : "";
    for (const child of children) out += domTextWithBreaks(child);
    if (block) out += "\n";
    return out;
  }

  function elementLines(el) {
    if (!el) return [];
    if (typeof el.innerText === "string" && el.innerText.trim()) return splitTextLines(el.innerText);
    const walked = domTextWithBreaks(el);
    if (walked.trim()) return splitTextLines(walked);
    return typeof el.textContent === "string" ? splitTextLines(el.textContent) : [];
  }

  function compactProfileContainers(doc) {
    const body = doc.body;
    const found = new Set();
    // Walk outwards from photos, never treating the whole page as a profile.
    for (const image of body?.querySelectorAll?.("img") ?? []) {
      let node = image.parentElement;
      for (let depth = 0; node && node !== body && depth < 6; depth++) {
        if (node.querySelector?.("table")) break;
        found.add(node);
        node = node.parentElement;
      }
    }
    return found;
  }

  function studentName(doc, nonCourseTables = []) {
    if (!doc) return null;
    const candidates = new Map();

    for (const table of nonCourseTables) {
      const rows = Array.from(table.rows ?? [], cells);
      if (!rows.length || isCourseHeaderRow(rows[0])) continue;
      const tableText = rows.map(r => r.join(" ")).join(" ");
      const hasUsnContext = /\bUSN\b/i.test(tableText) || hasUsnToken(tableText);
      const allowBareName = hasUsnContext && !NAME_CONTEXT_DISQUALIFIER.test(tableText);
      for (const rowCells of rows) {
        for (const [rawLabel, rawValue] of tableCellPairs(rowCells)) {
          const label = cleanLabelText(rawLabel);
          if (STRICT_NAME_LABEL.test(label) || (allowBareName && BARE_NAME_LABEL.test(label))) {
            addNameCandidate(candidates, rawValue);
          }
        }
      }
    }

    const dls = doc.body?.querySelectorAll?.("dl") ?? [];
    for (const dl of dls) {
      if (dl.closest?.("table")) continue;
      const dlText = dl.textContent ?? "";
      const hasUsnContext = /\bUSN\b/i.test(dlText) || hasUsnToken(dlText);
      const allowBareName = hasUsnContext && !NAME_CONTEXT_DISQUALIFIER.test(dlText);
      const children = [...(dl.children ?? [])];
      for (let i = 0; i + 1 < children.length; i++) {
        if (children[i].tagName !== "DT" || children[i + 1].tagName !== "DD") continue;
        const label = cleanLabelText(children[i].textContent);
        if (STRICT_NAME_LABEL.test(label) || (allowBareName && BARE_NAME_LABEL.test(label))) {
          addNameCandidate(candidates, children[i + 1].textContent);
        }
      }
    }

    // A compact profile block with a photo may show only the uppercase name
    // directly above the USN, without a label. Only check for the image node;
    // never read its attributes or data.
    for (const container of compactProfileContainers(doc)) {
      const rows = elementLines(container);
      if (rows.length < 2 || rows.length > 8 || rows.join(" ").length > 300) continue;
      for (let i = 1; i < rows.length; i++) {
        if (!isUsnLine(rows[i])) continue;
        if (NAME_CONTEXT_DISQUALIFIER.test(rows.slice(Math.max(0, i - 3), i).join(" "))) continue;
        const valid = unlabeledProfileName(rows[i - 1]);
        if (valid) addNameCandidate(candidates, valid);
      }
    }

    const bodyText = doc.body?.innerText ?? doc.body?.textContent ?? "";
    const lines = splitTextLines(bodyText);
    for (let i = 0; i < lines.length; i++) {
      // A dashboard may place the student's name and identifier in one heading.
      // Unlabelled stacked text is only accepted from a compact profile block
      // with an image, never from an arbitrary line above the USN.
      const line = lines[i];
      const paired = line.match(
        new RegExp(
          `^(?:welcome[,\\s]+)?(.+?)\\s*\\(\\s*(?:USN\\s*:?\\s*)?${USN_TOKEN_SOURCE}\\s*\\)$`,
          "i",
        ),
      ) ?? line.match(new RegExp(`^${USN_TOKEN_SOURCE}\\s*[-–—:]\\s*(.+)$`, "i"))
        ?? line.match(
          new RegExp(
            `^(?:welcome[,\\s]+)?(.+?)\\s*[-–—:]\\s*(?:USN\\s*:?\\s*)?${USN_TOKEN_SOURCE}$`,
            "i",
          ),
        );
      if (paired) {
        const candidate = stripNameLabel(paired[1]);
        if (
          !NAME_CONTEXT_DISQUALIFIER.test(line) &&
          !NON_NAME_WORDS.test(candidate) &&
          !IDENTITY_WORD.test(candidate)
        ) {
          addNameCandidate(candidates, candidate);
          continue;
        }
      }
      const strictInline = line.match(
        /^(?:student(?:['’]s)?\s*name|name\s+of\s+(?:the\s+)?student)\s*[:\-–—]\s*(.+)$/i,
      );
      if (strictInline) {
        addNameCandidate(candidates, strictInline[1].split(/\s+(?:USN|semester|branch|section)\s*[:\-–]/i)[0]);
        continue;
      }
      const bareInline = line.match(/^name\s*[:\-–]\s*(.+)$/i);
      const label = cleanLabelText(line);
      const next = lines[i + 1] === ":" ? i + 2 : i + 1;
      const value = lines[next]?.replace(/^[:–-]\s*/, "");
      if (STRICT_NAME_LABEL.test(label)) {
        addNameCandidate(candidates, value);
      } else if (bareInline || BARE_NAME_LABEL.test(label)) {
        const end = bareInline ? i : next;
        const nearby = lines.slice(Math.max(0, i - 2), end + 3).join(" ");
        const hasUsn = /\bUSN\b/i.test(nearby) || new RegExp(USN_TOKEN_REGEX.source, "i").test(nearby);
        if (hasUsn && !NAME_CONTEXT_DISQUALIFIER.test(nearby)) {
          addNameCandidate(candidates, bareInline ? bareInline[1] : value);
        }
      }
    }

    return candidates.size === 1 ? [...candidates.values()][0] : null;
  }

  function detectedUsns(doc, nonCourseTables = []) {
    if (!doc) return [];
    const found = new Set();
    const recordUsn = (raw, requireDigit = true) => {
      if (typeof raw !== "string") return;
      const trimmed = raw.trim().toUpperCase();
      if (!/^[A-Z0-9]{5,20}$/.test(trimmed)) return;
      if (requireDigit && !/\d/.test(trimmed)) return;
      if (/^(?:UNAVAILABLE|PENDING|UNKNOWN|NONE|NUMBER|STUDENT|PORTAL)$/.test(trimmed)) return;
      found.add(trimmed);
    };

    const bodyText = doc.body?.innerText ?? doc.body?.textContent ?? "";
    for (const m of bodyText.matchAll(new RegExp(USN_TOKEN_REGEX.source, "gi"))) {
      recordUsn(m[0], true);
    }
    for (const line of bodyText.split(/\r?\n|\t+|\s*\|\s*/)) {
      const m = line
        .trim()
        .match(/^(?:usn|university\s+seat\s+number|student\s+usn)\s*[:\-–]\s*([A-Z0-9]{5,20})\b/i);
      if (m) recordUsn(m[1], false);
    }
    for (const table of nonCourseTables) {
      const rows = Array.from(table.rows ?? [], cells);
      if (!rows.length || isCourseHeaderRow(rows[0])) continue;
      for (const rowCells of rows) {
        for (const [rawLabel, rawValue] of tableCellPairs(rowCells)) {
          if (USN_LABEL.test(cleanLabelText(rawLabel))) {
            recordUsn(rawValue, false);
          }
        }
      }
    }
    return [...found].sort();
  }

  function utf8Bytes(str) {
    if (typeof TextEncoder !== "undefined") {
      return new TextEncoder().encode(str);
    }
    const bytes = [];
    for (let i = 0; i < str.length; i++) {
      let code = str.charCodeAt(i);
      if (code < 0x80) {
        bytes.push(code);
      } else if (code < 0x800) {
        bytes.push(0xc0 | (code >> 6), 0x80 | (code & 0x3f));
      } else if (code >= 0xd800 && code <= 0xdbff && i + 1 < str.length) {
        const next = str.charCodeAt(++i);
        const cp = ((code - 0xd800) << 10) + (next - 0xdc00) + 0x10000;
        bytes.push(
          0xf0 | (cp >> 18),
          0x80 | ((cp >> 12) & 0x3f),
          0x80 | ((cp >> 6) & 0x3f),
          0x80 | (cp & 0x3f),
        );
      } else {
        bytes.push(0xe0 | (code >> 12), 0x80 | ((code >> 6) & 0x3f), 0x80 | (code & 0x3f));
      }
    }
    return new Uint8Array(bytes);
  }

  function sha256Hex(str) {
    const K = [
      0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5,
      0xd807aa98, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174,
      0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
      0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7, 0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967,
      0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85,
      0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3, 0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070,
      0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
      0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208, 0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2,
    ];
    const H = [
      0x6a09e667, 0xbb67ae85, 0x3c6ef372, 0xa54ff53a,
      0x510e527f, 0x9b05688c, 0x1f83d9ab, 0x5be0cd19,
    ];
    const msg = utf8Bytes(String(str));
    const bitLen = msg.length * 8;
    const paddedLen = Math.ceil((msg.length + 9) / 64) * 64;
    const padded = new Uint8Array(paddedLen);
    padded.set(msg);
    padded[msg.length] = 0x80;
    const view = new DataView(padded.buffer);
    view.setUint32(paddedLen - 8, Math.floor(bitLen / 0x100000000), false);
    view.setUint32(paddedLen - 4, bitLen >>> 0, false);

    const w = new Uint32Array(64);
    const rotr = (x, n) => (x >>> n) | (x << (32 - n));
    for (let offset = 0; offset < paddedLen; offset += 64) {
      for (let i = 0; i < 16; i++) w[i] = view.getUint32(offset + i * 4, false);
      for (let i = 16; i < 64; i++) {
        const s0 = rotr(w[i - 15], 7) ^ rotr(w[i - 15], 18) ^ (w[i - 15] >>> 3);
        const s1 = rotr(w[i - 2], 17) ^ rotr(w[i - 2], 19) ^ (w[i - 2] >>> 10);
        w[i] = (w[i - 16] + s0 + w[i - 7] + s1) >>> 0;
      }
      let [a, b, c, d, e, f, g, h] = H;
      for (let i = 0; i < 64; i++) {
        const S1 = rotr(e, 6) ^ rotr(e, 11) ^ rotr(e, 25);
        const ch = (e & f) ^ (~e & g);
        const temp1 = (h + S1 + ch + K[i] + w[i]) >>> 0;
        const S0 = rotr(a, 2) ^ rotr(a, 13) ^ rotr(a, 22);
        const maj = (a & b) ^ (a & c) ^ (b & c);
        const temp2 = (S0 + maj) >>> 0;
        h = g;
        g = f;
        f = e;
        e = (d + temp1) >>> 0;
        d = c;
        c = b;
        b = a;
        a = (temp1 + temp2) >>> 0;
      }
      H[0] = (H[0] + a) >>> 0;
      H[1] = (H[1] + b) >>> 0;
      H[2] = (H[2] + c) >>> 0;
      H[3] = (H[3] + d) >>> 0;
      H[4] = (H[4] + e) >>> 0;
      H[5] = (H[5] + f) >>> 0;
      H[6] = (H[6] + g) >>> 0;
      H[7] = (H[7] + h) >>> 0;
    }
    return H.map(x => x.toString(16).padStart(8, "0")).join("");
  }

  return {
    dashboard,
    attendance,
    attendanceDetail,
    resolveTimes,
    marks,
    examHistory,
    timetable,
    mergeTimetableResults,
    events,
    dashboardMetadata,
    isVisibleLink,
    loginForm,
    fillLogin,
    studentName,
    detectedUsns,
    sha256Hex,
  };
})();

// Read only an explicit published semester label; never estimate from admission year or calendar month.
function dashboardSemesterLabels(text) {
  const labels = String(text ?? "").matchAll(/^[ \t]*(?:current[ \t]+)?sem(?:ester)?\.?[ \t]*(?:[:–-][ \t]*)?(?:\r?\n[ \t]*)?(\d{1,2})[ \t]*$/gim);
  return new Set(Array.from(labels, match => Number(match[1])));
}

function suggestedSemester(text) {
  const terms = dashboardSemesterLabels(text);
  const [term] = terms;
  return terms.size === 1 && term >= 1 && term <= 12 ? term : 0;
}
