(() => {
  if (window.top !== window || typeof browser === "undefined") return;

  const inIncognitoContext = browser.extension?.inIncognitoContext === true;
  if (!inIncognitoContext) {
    browser.runtime.sendNativeMessage("geckocourse", {
      type: "contextError",
      inIncognitoContext: false,
      isTopWindow: true,
    }).catch(() => {});
    return;
  }

  const NATIVE_APP = "geckocourse";
  const LIVE_ORIGIN = "https://parents.msrit.edu";
  const LIVE_PREFIX = "/newparents";
  const MAX_COURSES = 24;
  const MAX_HTML_BYTES = 2_000_000;
  const FETCH_TIMEOUT_MS = 15_000;
  const SINGLE_TOTAL_TIMEOUT_MS = 25_000;
  const SEMESTER_BASE_TIMEOUT_MS = 15_000;
  const SEMESTER_PER_COURSE_TIMEOUT_MS = 12_000;
  const MAX_SEMESTER_TOTAL_TIMEOUT_MS = 180_000;
  const LIVE_INTER_COURSE_DELAY_MS = 500;

  class ReadFailure {
    constructor(code, stage) {
      this.code = code;
      this.stage = stage;
    }
  }

  function inspectBlockState(doc) {
    const bodyText = doc.body?.textContent ?? "";
    if (/too many requests/i.test(bodyText)) {
      return "RATE_LIMITED";
    }
    if (/access denied|403 forbidden|third.party app/i.test(bodyText)) {
      return "ACCESS_DENIED";
    }
    if (
      doc.querySelector("input[type=password],input[name*=captcha i],input[autocomplete=one-time-code]") ||
      /session expired|security code|verification code|date of birth|captcha/i.test(bodyText)
    ) {
      return "VERIFICATION_OR_EXPIRED";
    }
    return null;
  }

  const tables = doc => [...doc.querySelectorAll("table")].filter(t => !t.querySelector("table"));

  const currentLocation = (() => {
    try {
      return new URL(location.href);
    } catch {
      return null;
    }
  })();
  const isOfficialLivePage =
    currentLocation !== null &&
    currentLocation.protocol === "https:" &&
    currentLocation.origin === LIVE_ORIGIN &&
    (currentLocation.pathname === LIVE_PREFIX || currentLocation.pathname.startsWith(LIVE_PREFIX + "/"));

  const topBlock = inspectBlockState(document);
  if (topBlock === "ACCESS_DENIED" || topBlock === "RATE_LIMITED") {
    browser.runtime.sendNativeMessage(NATIVE_APP, {
      type: "pageNotice",
      inIncognitoContext: true,
      isTopWindow: true,
      code: topBlock,
    }).catch(() => {});
    return;
  }

  const recognizedLoginForm = isOfficialLivePage
    ? CourseParser.loginForm(document, location.href)
    : null;

  if (topBlock !== null && recognizedLoginForm === null) {
    // Login, captcha, or secondary verification screen without recognized form: remain passive.
    return;
  }

  const allTables = tables(document);
  const nonCourseTables = [];
  let incomplete = false;
  const courses = allTables.flatMap(table => {
    const parsed = CourseParser.dashboard(table, () => {
      incomplete = true;
    });
    if (!parsed.length) nonCourseTables.push(table);
    return parsed;
  });
  const courseLinks = new Set(courses.flatMap(c => c.links));

  if (recognizedLoginForm !== null) {
    if (courses.length === 0) {
      setupLoginAutofillPort();
    }
    return;
  }
  if (!courses.length) return;

  function setupLoginAutofillPort() {
    let loginActive = true;
    let autofillHandled = false;
    const loginPort = browser.runtime.connectNative(NATIVE_APP);
    function postLoginMsg(message) {
      if (!loginActive) return;
      try {
        loginPort.postMessage(message);
      } catch {
        loginActive = false;
      }
    }
    loginPort.onMessage.addListener(msg => {
      if (!loginActive || autofillHandled || !msg || typeof msg !== "object") return;
      if (msg.type === "autofillProbe") {
        const block = inspectBlockState(document);
        if (block === "ACCESS_DENIED" || block === "RATE_LIMITED") return;
        const form = isOfficialLivePage ? CourseParser.loginForm(document, location.href) : null;
        if (!form) return;
        postLoginMsg({
          type: "loginFormReady",
          inIncognitoContext: true,
          isTopWindow: true,
        });
        return;
      }
      if (msg.type === "fillLogin") {
        autofillHandled = true;
        const block = inspectBlockState(document);
        const form =
          block !== "ACCESS_DENIED" && block !== "RATE_LIMITED" && isOfficialLivePage
            ? CourseParser.loginForm(document, location.href)
            : null;
        const filled = form !== null && CourseParser.fillLogin(form, { usn: msg.usn, dob: msg.dob });
        postLoginMsg({
          type: "loginFilled",
          inIncognitoContext: true,
          isTopWindow: true,
          filled: Boolean(filled),
        });
      }
    });
    loginPort.onDisconnect?.addListener?.(() => {
      loginActive = false;
    });
    if (typeof window.addEventListener === "function") {
      window.addEventListener("pagehide", () => {
        loginActive = false;
        try {
          loginPort.disconnect?.();
        } catch {}
      });
    }
  }

  const uniqueCourseCodes = new Set(courses.map(c => c.code));
  if (courses.length > MAX_COURSES || uniqueCourseCodes.size !== courses.length) {
    browser.runtime.sendNativeMessage(NATIVE_APP, {
      type: "readError",
      inIncognitoContext: true,
      isTopWindow: true,
      stage: "Dashboard",
      code: "INCOMPLETE_DATA",
    }).catch(() => {});
    return;
  }

  const canReadAll = !incomplete && courses.length >= 1 && courses.length <= MAX_COURSES;
  const semesterText = document.body?.innerText ?? document.body?.textContent ?? "";
  const semester = suggestedSemester(semesterText);
  const dashMeta = CourseParser.dashboardMetadata(document, nonCourseTables);
  const studentName = CourseParser.studentName(document, nonCourseTables);

  let active = true;
  let currentRun = null;
  let stoppedFatally = false;

  function makeAbortError() {
    const err = new Error("Aborted");
    err.name = "AbortError";
    return err;
  }

  function sleepWithSignal(ms, signal) {
    if (ms <= 0) return Promise.resolve();
    if (signal.aborted) return Promise.reject(makeAbortError());
    return new Promise((resolve, reject) => {
      const timer = setTimeout(() => {
        signal.removeEventListener("abort", onAbort);
        resolve();
      }, ms);
      function onAbort() {
        clearTimeout(timer);
        reject(makeAbortError());
      }
      signal.addEventListener("abort", onAbort, { once: true });
    });
  }

  function totalTimeoutFor(mode, count) {
    if (mode !== "semester") return SINGLE_TOTAL_TIMEOUT_MS;
    const raw = SEMESTER_BASE_TIMEOUT_MS + count * SEMESTER_PER_COURSE_TIMEOUT_MS;
    return Math.min(MAX_SEMESTER_TOTAL_TIMEOUT_MS, Math.max(SINGLE_TOTAL_TIMEOUT_MS, raw));
  }

  function validateDetailUrl(link, stage) {
    let url;
    let current;
    try {
      const raw = link.getAttribute ? link.getAttribute("href") : link.href;
      current = new URL(location.href);
      url = new URL(link.href || raw, current);
    } catch {
      throw new ReadFailure("REDIRECT_OR_NETWORK", stage);
    }
    if (
      url.origin !== current.origin ||
      url.username ||
      url.password ||
      url.origin + url.pathname + url.search ===
        current.origin + current.pathname + current.search
    ) {
      throw new ReadFailure("REDIRECT_OR_NETWORK", stage);
    }
    if (current.protocol === "https:") {
      if (
        current.origin !== LIVE_ORIGIN ||
        (url.pathname !== LIVE_PREFIX && !url.pathname.startsWith(LIVE_PREFIX + "/"))
      ) {
        throw new ReadFailure("REDIRECT_OR_NETWORK", stage);
      }
    } else if (current.protocol === "http:") {
      if (current.hostname !== "127.0.0.1" || url.hostname !== "127.0.0.1" || url.port !== current.port) {
        throw new ReadFailure("REDIRECT_OR_NETWORK", stage);
      }
    } else {
      throw new ReadFailure("REDIRECT_OR_NETWORK", stage);
    }
    if (/logout|signout|delete|submit|update|remove/i.test(url.pathname + url.search)) {
      throw new ReadFailure("REDIRECT_OR_NETWORK", stage);
    }
    return url;
  }

  async function fetchDetailDoc(url, stage, run) {
    const fetchController = new AbortController();
    const onRunAbort = () => fetchController.abort();
    if (run.controller.signal.aborted) {
      fetchController.abort();
    } else {
      run.controller.signal.addEventListener("abort", onRunAbort, { once: true });
    }
    let fetchTimedOut = false;
    const timer = setTimeout(() => {
      fetchTimedOut = true;
      fetchController.abort();
    }, FETCH_TIMEOUT_MS);

    try {
      const response = await fetch(url.href, {
        method: "GET",
        credentials: "same-origin",
        redirect: "error",
        cache: "no-store",
        signal: fetchController.signal,
      });
      // Keep timeout and cancellation active until the full response body arrives.
      return await readDetailDoc(response, url, stage, run);
    } catch (err) {
      if (err instanceof ReadFailure) throw err;
      if (run.cancelled) {
        throw new ReadFailure("CANCELLED", stage);
      }
      if (run.timedOut || fetchTimedOut || err?.name === "AbortError" || err?.name === "TimeoutError") {
        throw new ReadFailure("TIMEOUT", stage);
      }
      throw new ReadFailure("REDIRECT_OR_NETWORK", stage);
    } finally {
      clearTimeout(timer);
      run.controller.signal.removeEventListener("abort", onRunAbort);
    }
  }

  async function fetchDetailTables(url, stage, run) {
    return tables(await fetchDetailDoc(url, stage, run));
  }

  async function readDetailDoc(response, url, stage, run) {
    if (run.cancelled) {
      throw new ReadFailure("CANCELLED", stage);
    }
    if (run.timedOut) {
      throw new ReadFailure("TIMEOUT", stage);
    }
    if (
      response.type === "opaqueredirect" ||
      response.redirected === true ||
      (response.url && (() => {
        try {
          const respUrl = new URL(response.url);
          return (
            respUrl.origin + respUrl.pathname + respUrl.search !==
            url.origin + url.pathname + url.search
          );
        } catch {
          return true;
        }
      })())
    ) {
      throw new ReadFailure("REDIRECT_OR_NETWORK", stage);
    }
    if (!response.ok) {
      if (response.status === 401 || response.status === 403) {
        throw new ReadFailure("ACCESS_DENIED", stage);
      }
      if (response.status === 429) {
        throw new ReadFailure("RATE_LIMITED", stage);
      }
      throw new ReadFailure("HTTP_ERROR", stage);
    }
    const contentType = response.headers?.get?.("content-type") ?? "";
    if (!contentType.toLowerCase().includes("text/html")) {
      throw new ReadFailure("INCOMPLETE_DATA", stage);
    }
    const html = await response.text();
    if (run.cancelled) {
      throw new ReadFailure("CANCELLED", stage);
    }
    if (run.timedOut) {
      throw new ReadFailure("TIMEOUT", stage);
    }
    if (html.length > MAX_HTML_BYTES) {
      throw new ReadFailure("INCOMPLETE_DATA", stage);
    }
    const doc = new DOMParser().parseFromString(html, "text/html");
    if (doc.querySelector("meta[http-equiv='refresh' i]")) {
      throw new ReadFailure("REDIRECT_OR_NETWORK", stage);
    }
    const blockedState = inspectBlockState(doc);
    if (blockedState !== null) {
      throw new ReadFailure(blockedState, stage);
    }
    return doc;
  }

  const port = browser.runtime.connectNative(NATIVE_APP);
  function postToApp(message) {
    if (!active) return;
    try {
      port.postMessage(message);
    } catch {
      active = false;
    }
  }

  function cancelCurrentRun(readId) {
    if (!currentRun) return;
    if (readId != null && currentRun.readId != null && currentRun.readId !== readId) return;
    const run = currentRun;
    currentRun = null;
    run.cancelled = true;
    run.controller.abort();
  }

  function isAllowedOptionalScheduleLink(link, baseUrl = currentLocation) {
    let url;
    let current;
    let compareBase;
    try {
      const raw = link.getAttribute ? link.getAttribute("href") : link.href;
      if (!raw || /^(?:#|javascript:|mailto:|tel:)/i.test(String(raw).trim())) return null;
      current = new URL(location.href);
      compareBase = baseUrl ? new URL(baseUrl.href ?? baseUrl, current) : current;
      url = new URL(link.href || raw, compareBase);
    } catch {
      return null;
    }
    if (
      url.origin !== current.origin ||
      url.username ||
      url.password ||
      url.origin + url.pathname + url.search === compareBase.origin + compareBase.pathname + compareBase.search ||
      url.origin + url.pathname + url.search === current.origin + current.pathname + current.search
    ) {
      return null;
    }
    if (current.protocol === "https:") {
      if (
        current.origin !== LIVE_ORIGIN ||
        (url.pathname !== LIVE_PREFIX && !url.pathname.startsWith(LIVE_PREFIX + "/"))
      ) {
        return null;
      }
    } else if (current.protocol === "http:") {
      if (current.hostname !== "127.0.0.1" || url.hostname !== "127.0.0.1" || url.port !== current.port) {
        return null;
      }
    } else {
      return null;
    }
    if (/logout|signout|delete|submit|update|remove|\.pdf(?:$|\?)/i.test(url.pathname + url.search)) {
      return null;
    }
    return url;
  }

  function linkLabel(anchor) {
    const raw = [
      anchor.textContent,
      anchor.getAttribute?.("aria-label"),
      anchor.getAttribute?.("title"),
    ].find(v => typeof v === "string" && v.trim());
    return String(raw ?? "").trim().replace(/\s+/g, " ");
  }

  function discoverScheduleLinks() {
    const ttByHref = new Map();
    const evtByHref = new Map();
    const anchors = typeof document.querySelectorAll === "function"
      ? [...(document.querySelectorAll("a[href]") ?? [])]
      : [];
    for (const anchor of anchors) {
      if (courseLinks.has(anchor)) continue;
      if (!CourseParser.isVisibleLink(anchor, true)) continue;
      const hint = typeof anchor.getAttribute === "function"
        ? String(anchor.getAttribute("data-msritian-source") ?? "").trim().toLowerCase()
        : "";
      const label = linkLabel(anchor);
      const isEvt =
        hint === "events" ||
        /^(?:view\s+)?(?:coe|calendar\s+of\s+events|academic\s+calendar|dated\s+events|events?(?:\s*&\s*|\s+and\s+)holidays?|exam\s+schedule|calendar\s+events|upcoming\s+events)$/i.test(
          label,
        ) ||
        /\b(?:calendar\s+of\s+events|academic\s+calendar)\b/i.test(label);
      const isTt =
        !isEvt &&
        (hint === "timetable" ||
          /^(?:view\s+)?(?:class\s+|student\s+|weekly\s+)?(?:time\s*[-]?\s*table|class\s+schedule)$/i.test(label) ||
          /\btime\s*[-]?\s*table\b/i.test(label));
      if (!isTt && !isEvt) continue;
      const url = isAllowedOptionalScheduleLink(anchor);
      if (!url) continue;
      if (isTt) ttByHref.set(url.href, url);
      if (isEvt) evtByHref.set(url.href, url);
    }
    return {
      timetableUrls: [...ttByHref.values()],
      eventsUrls: [...evtByHref.values()],
    };
  }

  function discoverTimetableWeekLinks(doc, baseUrl, visitedKeys) {
    const prevUrls = new Map();
    const nextUrls = new Map();
    const anchors = typeof doc?.querySelectorAll === "function" ? [...(doc.querySelectorAll("a[href]") ?? [])] : [];
    for (const anchor of anchors) {
      if (!CourseParser.isVisibleLink(anchor, doc === document)) continue;
      const label = linkLabel(anchor);
      const isPrev = /^(?:[‹«<]\s*)?(?:previous|prev)\s*week$/i.test(label);
      const isNext = /^next\s*week(?:\s*[›»>])?$/i.test(label);
      if (!isPrev && !isNext) continue;
      const url = isAllowedOptionalScheduleLink(anchor, baseUrl);
      if (!url) continue;
      const key = url.origin + url.pathname + url.search;
      if (visitedKeys.has(key)) continue;
      if (isPrev) prevUrls.set(key, url);
      if (isNext) nextUrls.set(key, url);
    }
    const prevList = [...prevUrls.values()];
    const nextList = [...nextUrls.values()];
    return {
      previousUrl: prevList.length === 1 ? prevList[0] : null,
      nextUrl: nextList.length === 1 ? nextList[0] : null,
      ambiguous: prevList.length > 1 || nextList.length > 1,
    };
  }

  async function paceScheduleFetch(stageName, run) {
    if (location.protocol === "https:") {
      try {
        await sleepWithSignal(LIVE_INTER_COURSE_DELAY_MS, run.controller.signal);
      } catch {
        if (run.cancelled) throw new ReadFailure("CANCELLED", stageName);
        throw new ReadFailure("TIMEOUT", stageName);
      }
      if (!active || run.cancelled || currentRun !== run) {
        throw new ReadFailure("CANCELLED", stageName);
      }
      if (run.timedOut) throw new ReadFailure("TIMEOUT", stageName);
    }
  }

  function emitScheduleProgress(stageName, run, includeScheduleProgress) {
    if (!includeScheduleProgress) return;
    postToApp({
      type: "readProgress",
      ...(run.readId != null ? { readId: run.readId } : {}),
      inIncognitoContext: true,
      isTopWindow: true,
      current: pendingCodesForProgress(run),
      total: pendingCodesForProgress(run),
      code: "",
      stage: stageName,
    });
  }

  async function fetchScheduleDocSafely(url, stageName, run) {
    await paceScheduleFetch(stageName, run);
    try {
      const doc = await fetchDetailDoc(url, stageName, run);
      if (!active || run.cancelled || currentRun !== run) {
        throw new ReadFailure("CANCELLED", stageName);
      }
      return { ok: true, doc };
    } catch (err) {
      if (
        err instanceof ReadFailure &&
        (err.code === "HTTP_ERROR" || err.code === "INCOMPLETE_DATA" || err.code === "REDIRECT_OR_NETWORK")
      ) {
        return { ok: false, doc: null };
      }
      throw err;
    }
  }

  async function readTimetableSection(inlineResult, candidateUrls, run, includeScheduleProgress) {
    emitScheduleProgress("Timetable", run, includeScheduleProgress);
    const unavailable = {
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

    if (inlineResult.conflict) return inlineResult;

    const visited = new Set();
    if (currentLocation) {
      visited.add(currentLocation.origin + currentLocation.pathname + currentLocation.search);
    }

    let rootDoc = document;
    let rootUrl = currentLocation;
    let firstParsed = inlineResult;

    if (firstParsed.status === "UNAVAILABLE") {
      if (candidateUrls.length === 0) return unavailable;
      if (candidateUrls.length > 1) {
        return { ...unavailable, status: "PARTIAL" };
      }
      const targetUrl = candidateUrls[0];
      visited.add(targetUrl.origin + targetUrl.pathname + targetUrl.search);
      const firstFetch = await fetchScheduleDocSafely(targetUrl, "Timetable", run);
      if (!firstFetch.ok) {
        return unavailable;
      }
      rootDoc = firstFetch.doc;
      rootUrl = targetUrl;
      firstParsed = CourseParser.timetable(rootDoc, uniqueCourseCodes);
      if (firstParsed.conflict || firstParsed.status === "UNAVAILABLE") {
        return firstParsed;
      }
    }

    const pageResults = [firstParsed];
    let hadPartialFailure = firstParsed.status === "PARTIAL";

    const weekLinks = discoverTimetableWeekLinks(rootDoc, rootUrl, visited);
    if (weekLinks.ambiguous) {
      hadPartialFailure = true;
    }

    // Bounded depth-1 navigation: at most Next Week + Previous Week from the landing timetable page.
    for (const weekUrl of [weekLinks.nextUrl, weekLinks.previousUrl]) {
      if (!weekUrl) continue;
      const key = weekUrl.origin + weekUrl.pathname + weekUrl.search;
      if (visited.has(key)) continue;
      visited.add(key);

      const weekFetch = await fetchScheduleDocSafely(weekUrl, "Timetable", run);
      if (!weekFetch.ok) {
        hadPartialFailure = true;
        continue;
      }
      const weekParsed = CourseParser.timetable(weekFetch.doc, uniqueCourseCodes);
      if (weekParsed.conflict) {
        return weekParsed;
      }
      if (weekParsed.status === "UNAVAILABLE") {
        hadPartialFailure = true;
        continue;
      }
      pageResults.push(weekParsed);
    }

    return CourseParser.mergeTimetableResults(pageResults, hadPartialFailure);
  }

  async function readEventsSection(inlineResult, candidateUrls, run, includeScheduleProgress) {
    emitScheduleProgress("Events", run, includeScheduleProgress);
    const unavailable = {
      status: "UNAVAILABLE",
      semester: null,
      startDate: null,
      endDate: null,
      events: [],
      conflict: false,
      conflictMessage: null,
    };

    if (inlineResult.conflict || inlineResult.status !== "UNAVAILABLE") {
      return inlineResult;
    }
    if (candidateUrls.length === 0) {
      return unavailable;
    }
    if (candidateUrls.length > 1) {
      return { ...unavailable, status: "PARTIAL" };
    }
    const targetUrl = candidateUrls[0];
    const fetched = await fetchScheduleDocSafely(targetUrl, "Events", run);
    if (!fetched.ok) {
      return unavailable;
    }
    const parsed = CourseParser.events(fetched.doc, uniqueCourseCodes);
    return parsed.status === "UNAVAILABLE" && !parsed.conflict ? unavailable : parsed;
  }

  function pendingCodesForProgress(run) {
    return run.totalCourses ?? 1;
  }

  async function runCourseRead(mode, requestedCodes, readId, includeSchedule = false) {
    if (!active || currentRun || stoppedFatally) return;
    const run = {
      readId: readId ?? null,
      mode,
      controller: new AbortController(),
      cancelled: false,
      timedOut: false,
    };
    currentRun = run;

    let stage = "Dashboard";
    let totalTimer = null;
    try {
      if (inspectBlockState(document) !== null) {
        throw new ReadFailure("VERIFICATION_OR_EXPIRED", stage);
      }

      let targetCourses;
      if (mode === "semester") {
        if (
          !canReadAll ||
          !Array.isArray(requestedCodes) ||
          requestedCodes.length !== courses.length ||
          !requestedCodes.every((code, idx) => typeof code === "string" && code === courses[idx].code)
        ) {
          throw new ReadFailure("INCOMPLETE_DATA", stage);
        }
        targetCourses = courses;
      } else {
        if (!Array.isArray(requestedCodes) || requestedCodes.length !== 1 || typeof requestedCodes[0] !== "string") {
          throw new ReadFailure("INCOMPLETE_DATA", stage);
        }
        const match = courses.find(c => c.code === requestedCodes[0]);
        if (!match) {
          throw new ReadFailure("INCOMPLETE_DATA", stage);
        }
        targetCourses = [match];
      }

      // Pre-validate every linked URL before dispatching any GET request.
      const resolvedCourses = targetCourses.map(course => {
        const attUrl = validateDetailUrl(course.links[0], "Attendance");
        const marksUrl = validateDetailUrl(course.links[1], "CIE");
        if (attUrl.href === marksUrl.href) {
          throw new ReadFailure("REDIRECT_OR_NETWORK", "Dashboard");
        }
        return { course, attUrl, marksUrl };
      });

      const totalBudgetMs = totalTimeoutFor(mode, resolvedCourses.length);
      run.totalCourses = resolvedCourses.length;
      totalTimer = setTimeout(() => {
        run.timedOut = true;
        run.controller.abort();
      }, totalBudgetMs);

      const records = [];
      for (let i = 0; i < resolvedCourses.length; i++) {
        if (!active || run.cancelled || currentRun !== run) return;
        if (run.timedOut) throw new ReadFailure("TIMEOUT", stage);
        if (inspectBlockState(document) !== null) {
          throw new ReadFailure("VERIFICATION_OR_EXPIRED", "Dashboard");
        }

        const { course, attUrl, marksUrl } = resolvedCourses[i];
        if (mode === "semester" && i > 0 && location.protocol === "https:") {
          try {
            await sleepWithSignal(LIVE_INTER_COURSE_DELAY_MS, run.controller.signal);
          } catch {
            if (run.cancelled) return;
            throw new ReadFailure("TIMEOUT", stage);
          }
          if (!active || run.cancelled || currentRun !== run) return;
          if (run.timedOut) throw new ReadFailure("TIMEOUT", stage);
        }

        stage = "Attendance";
        if (mode === "semester") {
          postToApp({
            type: "readProgress",
            ...(run.readId != null ? { readId: run.readId } : {}),
            inIncognitoContext: true,
            isTopWindow: true,
            current: i + 1,
            total: resolvedCourses.length,
            code: course.code,
            stage,
          });
        }

        const attTables = await fetchDetailTables(attUrl, stage, run);
        let slots;
        try {
          slots = CourseParser.attendance(attTables);
        } catch {
          throw new ReadFailure("INCOMPLETE_DATA", stage);
        }
        if (!active || run.cancelled || currentRun !== run) return;

        stage = "CIE";
        if (mode === "semester") {
          postToApp({
            type: "readProgress",
            ...(run.readId != null ? { readId: run.readId } : {}),
            inIncognitoContext: true,
            isTopWindow: true,
            current: i + 1,
            total: resolvedCourses.length,
            code: course.code,
            stage,
          });
        }

        const marksTables = await fetchDetailTables(marksUrl, stage, run);
        let parsedMarks;
        try {
          parsedMarks = CourseParser.marks(marksTables);
        } catch {
          throw new ReadFailure("INCOMPLETE_DATA", stage);
        }
        if (!active || run.cancelled || currentRun !== run) return;

        records.push({
          code: course.code,
          name: course.name,
          percent: course.percent,
          slots,
          marks: parsedMarks.marks,
          final: parsedMarks.final,
        });
      }

      if (!active || run.cancelled || currentRun !== run) return;
      if (run.timedOut) throw new ReadFailure("TIMEOUT", stage);
      if (records.length !== resolvedCourses.length) {
        throw new ReadFailure("INCOMPLETE_DATA", "Dashboard");
      }

      let timetable = {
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
      let events = {
        status: "UNAVAILABLE",
        semester: null,
        startDate: null,
        endDate: null,
        events: [],
        conflict: false,
        conflictMessage: null,
      };
      let effectiveSemester = semester;
      let effectiveBranch = dashMeta.branch;
      let effectiveSection = dashMeta.section;
      let semesterConflict = Boolean(dashMeta.conflict);
      let conflictMessage = dashMeta.conflictMessage ?? null;

      if (mode === "semester") {
        const inlineTimetable = CourseParser.timetable(document, uniqueCourseCodes);
        const inlineEvents = CourseParser.events(document, uniqueCourseCodes);
        const { timetableUrls, eventsUrls } = discoverScheduleLinks();

        stage = "Timetable";
        timetable = await readTimetableSection(
          inlineTimetable,
          timetableUrls,
          run,
          includeSchedule,
        );
        if (!active || run.cancelled || currentRun !== run) return;

        stage = "Events";
        events = await readEventsSection(
          inlineEvents,
          eventsUrls,
          run,
          includeSchedule,
        );
        if (!active || run.cancelled || currentRun !== run) return;

        const conflictMessages = [];
        if (dashMeta.conflict && dashMeta.conflictMessage) conflictMessages.push(dashMeta.conflictMessage);
        if (timetable.conflict && timetable.conflictMessage) conflictMessages.push(timetable.conflictMessage);
        if (events.conflict && events.conflictMessage) conflictMessages.push(events.conflictMessage);

        const explicitSemesters = [
          semester >= 1 && semester <= 12 ? semester : null,
          timetable.semester >= 1 && timetable.semester <= 12 ? timetable.semester : null,
          events.semester >= 1 && events.semester <= 12 ? events.semester : null,
        ].filter(v => v !== null);
        const uniqueSemesters = [...new Set(explicitSemesters)];
        if (uniqueSemesters.length > 1) {
          conflictMessages.push(
            `Conflicting semester labels across portal pages (${uniqueSemesters.join(", ")}).`,
          );
        }

        const explicitBranches = [dashMeta.branch, timetable.branch].filter(Boolean);
        if (new Set(explicitBranches).size > 1) {
          conflictMessages.push(
            `Conflicting branch labels across portal pages (${[...new Set(explicitBranches)].join(", ")}).`,
          );
        }
        const explicitSections = [dashMeta.section, timetable.section].filter(Boolean);
        if (new Set(explicitSections).size > 1) {
          conflictMessages.push(
            `Conflicting section labels across portal pages (${[...new Set(explicitSections)].join(", ")}).`,
          );
        }

        if (conflictMessages.length > 0) {
          semesterConflict = true;
          conflictMessage = conflictMessages[0];
          effectiveSemester = 0;
          effectiveBranch = null;
          effectiveSection = null;
        } else {
          effectiveSemester = uniqueSemesters[0] ?? 0;
          effectiveBranch = timetable.branch ?? dashMeta.branch ?? null;
          effectiveSection = timetable.section ?? dashMeta.section ?? null;
        }
      }

      const payload = {
        courses: records,
        expected: resolvedCourses.length,
        readAt: Date.now(),
        semester: effectiveSemester,
        ...(mode === "semester"
          ? {
              branch: effectiveBranch,
              section: effectiveSection,
              semesterConflict,
              ...(conflictMessage ? { conflictMessage } : {}),
              timetable,
              events,
            }
          : {}),
      };
      postToApp({
        type: mode === "semester" ? "semesterPayload" : "coursePayload",
        ...(run.readId != null ? { readId: run.readId } : {}),
        inIncognitoContext: true,
        isTopWindow: true,
        // GeckoView cannot marshal mixed-type slot and mark arrays directly.
        payload: JSON.stringify(payload),
      });
    } catch (err) {
      if (!active || run.cancelled) return;
      if (err instanceof ReadFailure && err.code === "CANCELLED") return;
      const code = run.timedOut
        ? "TIMEOUT"
        : err instanceof ReadFailure
          ? err.code
          : "INCOMPLETE_DATA";
      const errStage = err instanceof ReadFailure ? err.stage : stage;
      stoppedFatally = true;
      postToApp({
        type: "readError",
        ...(run.readId != null ? { readId: run.readId } : {}),
        inIncognitoContext: true,
        isTopWindow: true,
        stage: errStage,
        code,
      });
    } finally {
      if (totalTimer !== null) clearTimeout(totalTimer);
      if (currentRun === run) currentRun = null;
    }
  }

  port.onMessage.addListener(msg => {
    if (!msg || typeof msg !== "object") return;
    const readId = typeof msg.readId === "number" && Number.isFinite(msg.readId) ? msg.readId : null;
    if (msg.type === "cancelRead") {
      cancelCurrentRun(readId);
      return;
    }
    if (msg.type === "verifyAccount") {
      if (!active || currentRun || stoppedFatally) return;
      if (
        typeof msg.salt !== "string" ||
        msg.salt.length < 16 ||
        msg.salt.length > 128 ||
        typeof msg.expectedDigest !== "string" ||
        !/^[0-9a-f]{64}$/i.test(msg.expectedDigest)
      ) {
        stoppedFatally = true;
        postToApp({
          type: "readError",
          ...(readId != null ? { readId } : {}),
          inIncognitoContext: true,
          isTopWindow: true,
          stage: "Dashboard",
          code: "INCOMPLETE_DATA",
        });
        return;
      }
      const expected = msg.expectedDigest.toLowerCase();
      const usns = CourseParser.detectedUsns(document, nonCourseTables);
      let status = "UNKNOWN";
      if (usns.length === 1) {
        const actual = CourseParser.sha256Hex(`${msg.salt}:${usns[0]}`);
        status = actual === expected ? "MATCH" : "MISMATCH";
      } else if (usns.length > 1) {
        const anyMatch = usns.some(u => CourseParser.sha256Hex(`${msg.salt}:${u}`) === expected);
        status = anyMatch ? "UNKNOWN" : "MISMATCH";
      }
      if (status === "MISMATCH") {
        stoppedFatally = true;
      }
      postToApp({
        type: "accountVerified",
        ...(readId != null ? { readId } : {}),
        inIncognitoContext: true,
        isTopWindow: true,
        status,
      });
      return;
    }
    if (msg.type === "readCourse" && typeof msg.code === "string") {
      void runCourseRead("single", [msg.code], readId);
      return;
    }
    if (msg.type === "readSemester" && Array.isArray(msg.codes)) {
      void runCourseRead("semester", msg.codes, readId, msg.includeSchedule === true);
    }
  });
  port.onDisconnect?.addListener?.(() => {
    active = false;
    cancelCurrentRun(null);
  });

  if (typeof window.addEventListener === "function") {
    window.addEventListener("pagehide", () => {
      active = false;
      cancelCurrentRun(null);
      try {
        port.disconnect?.();
      } catch {}
    });
  }

  postToApp({
    type: "roster",
    inIncognitoContext: true,
    isTopWindow: true,
    incomplete,
    semester,
    ...(studentName ? { studentName } : {}),
    courses: courses.map(c => ({ code: c.code, name: c.name, percent: c.percent })),
  });
})();
