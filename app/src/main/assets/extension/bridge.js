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
  const LIVE_INTER_COURSE_DELAY_MS = 400;

  class ReadFailure {
    constructor(code, stage, detail = null) {
      this.detail = detail;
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

  function secondaryForm() {
    if (!isOfficialLivePage || document.forms?.length !== 1) return null;
    const form = document.forms[0];
    if (form.method.toLowerCase() !== "post") return null;
    let action;
    try { action = new URL(form.action, location.href); } catch { return null; }
    if (action.origin !== LIVE_ORIGIN || !action.pathname.startsWith(LIVE_PREFIX + "/")) return null;
    const visible = el => !el.disabled && el.getClientRects().length > 0;
    const controls = [...form.elements].filter(visible);
    const menus = controls.filter(el => el.tagName === "SELECT");
    const fields = controls.filter(el => el.tagName === "INPUT" && !["submit", "button"].includes(el.type));
    const submits = controls.filter(el => el.type === "submit");
    if (menus.length !== 1 || submits.length !== 1) return null;
    const [menu] = menus, [submit] = submits;
    const split = fields.length === 4 && menu.id === "id-type-select" && submit.id === "btn-submit" &&
      fields.every(field => field.classList?.contains("digit-input"));
    if (fields.length !== 1 && !split) return null;
    if (fields.some(input => input.readOnly || !["text", "tel", "number", "password"].includes(input.type) ||
        input.autocomplete === "one-time-code") || submit.hasAttribute("formaction") ||
        submit.hasAttribute("formmethod") || !/^submit$/i.test((submit.textContent || submit.value || "").trim())) return null;
    const options = {};
    for (const option of menu.options) {
      if (option.disabled || !option.value) continue;
      const label = option.text.toLowerCase().replace(/[^a-z0-9]/g, "");
      const kind = /father.*mobile/.test(label) ? "father" : /mother.*mobile/.test(label) ? "mother" :
        label.includes("abcid") ? "abc" : null;
      if (!kind) continue;
      if (options[kind]) return null;
      options[kind] = option.value;
    }
    if (new Set(Object.values(options)).size !== 3) return null;
    return { menu, fields, submit, options };
  }

  if (!recognizedLoginForm && secondaryForm()) {
    setupLoginAutofillPort();
    return;
  }

  if (topBlock !== null && recognizedLoginForm === null) {
    // Login or secondary verification screen without recognized form: remain passive.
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
    let loginFillHandled = false;
    let secondaryHandled = false;
    let securityCodeProbed = false;
    let securityCodeSubmitted = false;
    const MAX_ENCODED_IMAGE_CHARS = 349_528;
    const SECURITY_CODE_BOX = '#cs_cap_box, input[name="cs_cap"]';
    const SECURITY_CODE_IMG = "#cs_cap_box img";
    const SECURITY_CODE_INPUT = '#cs_cap, input[name="cs_cap"]';
    const FALLBACK_CAPTCHA_INPUT =
      'input[name*=captcha i], input[id*=captcha i], input[placeholder*=captcha i], input[placeholder*="security code" i]';
    const RECAPTCHA_RESPONSE_SELECTOR =
      '#captcha-response, #g-recaptcha-response, textarea[name="g-recaptcha-response"]';

    const loginPort = browser.runtime.connectNative(NATIVE_APP);
    function postLoginMsg(message) {
      if (!loginActive) return;
      try {
        loginPort.postMessage(message);
      } catch {
        loginActive = false;
      }
    }
    function delayMs(ms) {
      return new Promise(resolve => setTimeout(resolve, ms));
    }
    function isControlVisible(el) {
      if (!el || el.disabled) return false;
      if (typeof el.closest === "function" && el.closest("[hidden],[aria-hidden='true']")) return false;
      return typeof el.getClientRects !== "function" || el.getClientRects().length > 0;
    }
    function findSecurityCodeControls(form) {
      const root = form?.usn?.form ?? document;
      const input = root.querySelector?.(SECURITY_CODE_INPUT) ?? document.querySelector?.(SECURITY_CODE_INPUT);
      if (!input || !isControlVisible(input) || input.readOnly) return null;
      if (typeof input.type === "string" && input.type.toLowerCase() === "hidden") return null;
      const img = root.querySelector?.(SECURITY_CODE_IMG) ?? document.querySelector?.(SECURITY_CODE_IMG);
      if (!img || !isControlVisible(img)) return null;
      return { input, img };
    }
    function parseDataUrl(raw) {
      const match = /^data:(image\/(?:png|jpe?g));base64,([a-z0-9+/=\s]+)$/i.exec(String(raw ?? ""));
      if (!match) return null;
      const image = match[2].replace(/\s+/g, "");
      if (!image || image.length > MAX_ENCODED_IMAGE_CHARS) return null;
      const rawMime = match[1].toLowerCase();
      return { image, mime: rawMime === "image/jpg" ? "image/jpeg" : rawMime };
    }
    async function waitForSecurityCodeControls(form, maxWaitMs = 3000) {
      const deadline = Date.now() + maxWaitMs;
      while (loginActive) {
        const found = findSecurityCodeControls(form);
        if (found) {
          const data = parseDataUrl(found.img.currentSrc || found.img.src || found.img.getAttribute?.("src"));
          if (data) return { ...found, data };
          if (found.img.complete === true && found.img.naturalWidth > 0 && found.img.naturalHeight > 0) {
            return { ...found, data: null };
          }
        }
        const hasBox = Boolean(document.querySelector?.(SECURITY_CODE_BOX));
        const hasSubmit = Boolean(findLoginSubmitButton(form?.usn?.form));
        if (!hasBox && hasSubmit) return null;
        if (Date.now() >= deadline) return null;
        await delayMs(50);
      }
      return null;
    }
    function extractSecurityCodeImage(found) {
      if (found.data) return found.data;
      const img = found.img;
      try {
        const src = img.currentSrc || img.src || img.getAttribute?.("src") || "";
        if (src) {
          const parsed = new URL(src, location.href);
          if (parsed.protocol !== "blob:" && parsed.origin !== location.origin) return null;
        }
        const w = img.naturalWidth;
        const h = img.naturalHeight;
        if (!Number.isInteger(w) || !Number.isInteger(h) || w <= 0 || h <= 0) return null;
        if (w > 4096 || h > 4096 || w * h > 1_000_000) return null;
        const canvas = document.createElement?.("canvas");
        const ctx = canvas?.getContext?.("2d");
        if (!canvas || !ctx) return null;
        canvas.width = w;
        canvas.height = h;
        ctx.fillStyle = "#ffffff";
        ctx.fillRect(0, 0, w, h);
        ctx.drawImage(img, 0, 0);
        return parseDataUrl(canvas.toDataURL("image/png"));
      } catch {
        return null;
      }
    }
    function findLoginSubmitButton(formEl) {
      if (!formEl) return null;
      const candidates =
        typeof formEl.querySelectorAll === "function"
          ? [...formEl.querySelectorAll('button, input[type="submit"]')]
          : Array.isArray(formEl.elements)
            ? formEl.elements.filter(el => el.tagName === "BUTTON" || el.type === "submit")
            : [];
      const enabledVisible = candidates.filter(
        el =>
          isControlVisible(el) &&
          !el.hasAttribute?.("formaction") &&
          !el.hasAttribute?.("formmethod") &&
          (el.tagName !== "BUTTON" || !el.type || el.type.toLowerCase() === "submit"),
      );
      const loginNamed = enabledVisible.filter(el =>
        /^\s*(?:login|sign\s*in)\s*$/i.test(String(el.textContent || el.value || "")),
      );
      if (loginNamed.length === 1) return loginNamed[0];
      return enabledVisible.length === 1 ? enabledVisible[0] : null;
    }
    function dispatchKey(el, type, ch) {
      if (typeof KeyboardEvent === "function") {
        el.dispatchEvent?.(new KeyboardEvent(type, { key: ch, bubbles: true }));
      } else {
        el.dispatchEvent?.(new Event(type, { bubbles: true }));
      }
    }
    async function enterCodeAndSubmit(code) {
      const block = inspectBlockState(document);
      const form =
        block !== "ACCESS_DENIED" && block !== "RATE_LIMITED" && isOfficialLivePage
          ? CourseParser.loginForm(document, location.href)
          : null;
      if (!form) return;
      const found = findSecurityCodeControls(form);
      if (!found || found.input.value) return;
      const input = found.input;
      input.focus?.();
      input.click?.();
      for (const ch of code) {
        if (!loginActive || !isOfficialLivePage || input.disabled || input.readOnly) return;
        dispatchKey(input, "keydown", ch);
        dispatchKey(input, "keypress", ch);
        input.value = `${input.value || ""}${ch}`;
        input.dispatchEvent?.(new Event("input", { bubbles: true }));
        dispatchKey(input, "keyup", ch);
        await delayMs(55);
      }
      if (!loginActive || !isOfficialLivePage || input.value !== code) return;
      input.dispatchEvent?.(new Event("change", { bubbles: true }));

      const tokenField = document.querySelector?.(RECAPTCHA_RESPONSE_SELECTOR);
      if (tokenField) {
        if (typeof tokenField.value === "string" && tokenField.value.length > 0) {
          await delayMs(350);
        } else {
          const deadline = Date.now() + 2500;
          while (loginActive && Date.now() < deadline) {
            if (typeof tokenField.value === "string" && tokenField.value.length > 0) {
              await delayMs(200);
              break;
            }
            await delayMs(100);
          }
        }
      } else {
        await delayMs(1200);
      }
      if (!loginActive || !isOfficialLivePage) return;
      const currentBlock = inspectBlockState(document);
      const currentForm =
        currentBlock !== "ACCESS_DENIED" && currentBlock !== "RATE_LIMITED"
          ? CourseParser.loginForm(document, location.href)
          : null;
      const currentFound = currentForm ? findSecurityCodeControls(currentForm) : null;
      if (!currentFound || currentFound.input.value !== code) return;
      const submitBtn = findLoginSubmitButton(currentForm.usn.form);
      if (!submitBtn) return;
      submitBtn.click();
    }
    function scrollToSecurityCode() {
      const target =
        document.querySelector?.(SECURITY_CODE_INPUT) ??
        document.querySelector?.(FALLBACK_CAPTCHA_INPUT) ??
        document.querySelector?.(SECURITY_CODE_BOX);
      if (target && target.getBoundingClientRect?.().bottom > window.innerHeight * 0.55) {
        target.scrollIntoView?.({ block: "center", behavior: "instant" });
      }
    }

    loginPort.onMessage.addListener(msg => {
      if (!loginActive || !msg || typeof msg !== "object") return;
      if (msg.type === "autofillProbe" || msg.type === "secondaryProbe") {
        if (loginFillHandled || secondaryHandled) return;
        const block = inspectBlockState(document);
        if (block === "ACCESS_DENIED" || block === "RATE_LIMITED") return;
        if (secondaryForm()) {
          postLoginMsg({ type: "secondaryReady", inIncognitoContext: true, isTopWindow: true });
          return;
        }
        if (msg.type === "secondaryProbe") return;
        const form = isOfficialLivePage ? CourseParser.loginForm(document, location.href) : null;
        if (!form) return;
        postLoginMsg({
          type: "loginFormReady",
          inIncognitoContext: true,
          isTopWindow: true,
        });
        return;
      }
      if (msg.type === "verifyOnce") {
        if (secondaryHandled) return;
        secondaryHandled = true;
        const block = inspectBlockState(document);
        if (block === "ACCESS_DENIED" || block === "RATE_LIMITED" ||
            !["father", "mother", "abc"].includes(msg.method) || !/^[0-9]{4}$/.test(msg.digits)) return;
        const target = secondaryForm();
        if (!target || target.fields.some(field => field.value)) return;
        const value = target.options[msg.method];
        target.menu.value = value;
        target.menu.dispatchEvent(new Event("change", { bubbles: true }));
        const current = secondaryForm();
        if (!current || current.menu.value !== value || current.fields.length !== target.fields.length ||
            current.fields.some(field => field.value)) return;
        const values = current.fields.length === 1 ? [msg.digits] : [...msg.digits];
        for (const [index, field] of current.fields.entries()) {
          if (field.value) return;
          field.value = values[index];
          field.dispatchEvent(new Event("input", { bubbles: true }));
          field.dispatchEvent(new Event("change", { bubbles: true }));
        }
        const ready = secondaryForm();
        if (ready && ready.menu.value === value && ready.fields.length === values.length &&
            ready.fields.every((field, index) => field.value === values[index])) ready.submit.click();
        return;
      }
      if (msg.type === "fillLogin") {
        if (loginFillHandled || secondaryHandled) return;
        loginFillHandled = true;
        const block = inspectBlockState(document);
        const form =
          block !== "ACCESS_DENIED" && block !== "RATE_LIMITED" && isOfficialLivePage
            ? CourseParser.loginForm(document, location.href)
            : null;
        const filled = form !== null && CourseParser.fillLogin(form, { usn: msg.usn, dob: msg.dob });
        if (filled) {
          // Signal only the transition. Never inspect or forward the student's security code.
          form.usn.form.addEventListener?.("submit", event => {
            if (!event.defaultPrevented) {
              postLoginMsg({ type: "loginSubmitted", inIncognitoContext: true, isTopWindow: true });
            }
          });
        }
        postLoginMsg({
          type: "loginFilled",
          inIncognitoContext: true,
          isTopWindow: true,
          filled: Boolean(filled),
        });
        return;
      }
      if (msg.type === "securityCodeProbe") {
        if (securityCodeProbed || secondaryHandled) return;
        securityCodeProbed = true;
        const block = inspectBlockState(document);
        const form =
          block !== "ACCESS_DENIED" && block !== "RATE_LIMITED" && isOfficialLivePage
            ? CourseParser.loginForm(document, location.href)
            : null;
        if (!form) {
          postLoginMsg({ type: "securityCodeUnavailable", inIncognitoContext: true, isTopWindow: true });
          return;
        }
        void (async () => {
          const found = await waitForSecurityCodeControls(form);
          if (!loginActive || !isOfficialLivePage) return;
          const payload = found ? extractSecurityCodeImage(found) : null;
          if (!payload) {
            postLoginMsg({ type: "securityCodeUnavailable", inIncognitoContext: true, isTopWindow: true });
            return;
          }
          postLoginMsg({
            type: "securityCodeReady",
            inIncognitoContext: true,
            isTopWindow: true,
            image: payload.image,
            mime: payload.mime,
          });
        })();
        return;
      }
      if (msg.type === "securityCodeAbstained") {
        if (securityCodeSubmitted || secondaryHandled) return;
        scrollToSecurityCode();
        return;
      }
      if (msg.type === "submitSecurityCode") {
        if (securityCodeSubmitted || secondaryHandled) return;
        if (typeof msg.code !== "string" || !/^[A-Za-z0-9]{5}$/.test(msg.code)) return;
        securityCodeSubmitted = true;
        void enterCodeAndSubmit(msg.code);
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

  function retryDelay(response) {
    const raw = response.headers?.get?.("retry-after")?.trim();
    if (!raw) return 0;
    const seconds = /^\d+$/.test(raw) ? Number(raw) :
      (/GMT$/i.test(raw) ? Math.ceil((Date.parse(raw) - Date.now()) / 1000) : 0);
    return Number.isFinite(seconds) ? Math.min(2147483647, Math.max(0, seconds)) : 0;
  }

  async function fetchDetailDoc(url, stage, run) {
    if (run.inFlight >= (run.paired ? 2 : 1)) {
      throw new ReadFailure("INCOMPLETE_DATA", stage);
    }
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

    run.inFlight++;
    run.peak = Math.max(run.peak, run.inFlight);
    const started = performance.now();
    const sample = run.trace ? { stage, start: Math.round(started - run.started), phase: "fetch" } : null;
    if (sample) run.trace.push(sample);
    try {
      const response = await fetch(url.href, {
        method: "GET",
        credentials: "same-origin",
        redirect: "manual",
        cache: "no-store",
        signal: fetchController.signal,
      });
      if (sample) {
        sample.http = response.status;
        sample.phase = response.ok ? "body" : "http";
      }
      if (!response.ok && (response.status === 429 || response.status === 403 || response.status >= 500)) {
        run.retryAfter = Math.max(run.retryAfter || 0, retryDelay(response));
      }
      // Keep timeout and cancellation active until the full response body arrives.
      const value = await readDetailDoc(response, url, stage, run, sample);
      if (sample) sample.phase = "done";
      return value;
    } catch (err) {
      if (sample) {
        // Fetch exceptions do not expose a reliable DNS/TLS/blocking distinction.
        sample.cause = err instanceof ReadFailure ? (err.detail ?? err.code)
          : run.cancelled || fetchController.signal.aborted ? "ABORTED"
          : err instanceof TypeError || err?.name === "TypeError" ? "TYPE_ERROR" : "EXCEPTION";
      }
      if (err instanceof ReadFailure) throw err;
      if (run.cancelled) {
        throw new ReadFailure("CANCELLED", stage);
      }
      if (run.timedOut || fetchTimedOut || err?.name === "AbortError" || err?.name === "TimeoutError") {
        throw new ReadFailure("TIMEOUT", stage);
      }
      throw new ReadFailure("REDIRECT_OR_NETWORK", stage, "NETWORK");
    } finally {
      if (sample) {
        sample.ms = Math.round(performance.now() - started);
        if (fetchTimedOut) sample.phase = "timeout";
        else if (fetchController.signal.aborted && sample.phase !== "done") sample.phase = "cancelled";
      }
      run.inFlight--;
      clearTimeout(timer);
      run.controller.signal.removeEventListener("abort", onRunAbort);
    }
  }

  async function fetchParsedDetail(url, stage, run, parse) {
    const detailTables = tables(await fetchDetailDoc(url, stage, run));
    try {
      return parse(detailTables);
    } catch (error) {
      const reason = error?.message;
      // Recover only recognized detail layouts. Transport, auth, redirects,
      // unexpected pages and size limits still abort the entire read.
      if (run.mode === "semester" && stage === "Attendance" &&
          /^ATT_(COLUMNS|INDEX|STATUS|DATE|COUNTS|DUPLICATE|EMPTY)$/.test(reason)) {
        return { slots: [], attendanceIssue: reason };
      }
      if (run.mode === "semester" && stage === "CIE" && reason === "layout" &&
          detailTables.some(t => Array.from(t.rows[0]?.cells ?? []).some((c, i, cells) =>
            /\bcie\b/i.test(c.textContent.trim()) && /att/i.test(cells[i + 1]?.textContent ?? "")))) {
        return { marks: [], final: [null, null], marksStale: true };
      }
      const known = stage === "Attendance" &&
        /^ATT_(COLUMNS|INDEX|STATUS|DATE|TIME|TIME_ORDER|COUNTS|DUPLICATE|HEADER|NO_TABLE|EMPTY|LIMIT)$/.test(reason);
      throw new ReadFailure(known ? reason : "INCOMPLETE_DATA", stage);
    }
  }

  async function readDetailDoc(response, url, stage, run, sample) {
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
      throw new ReadFailure("REDIRECT_OR_NETWORK", stage, "REDIRECT");
    }
    if (!response.ok) {
      if (response.status === 401 || response.status === 403) {
        throw new ReadFailure("ACCESS_DENIED", stage, "HTTP_" + response.status);
      }
      if (response.status === 429) {
        throw new ReadFailure("RATE_LIMITED", stage);
      }
      const failure = new ReadFailure("HTTP_ERROR", stage);
      failure.http = response.status;
      throw failure;
    }
    const contentType = response.headers?.get?.("content-type") ?? "";
    if (!contentType.toLowerCase().includes("text/html")) {
      throw new ReadFailure(stage === "Attendance" ? "ATT_CONTENT_TYPE" : "INCOMPLETE_DATA", stage);
    }
    const html = await response.text();
    if (sample) sample.phase = "parse";
    if (run.cancelled) {
      throw new ReadFailure("CANCELLED", stage);
    }
    if (run.timedOut) {
      throw new ReadFailure("TIMEOUT", stage);
    }
    if (html.length > MAX_HTML_BYTES) {
      throw new ReadFailure(stage === "Attendance" ? "ATT_SIZE" : "INCOMPLETE_DATA", stage);
    }
    const doc = new DOMParser().parseFromString(html, "text/html");
    if (doc.querySelector("meta[http-equiv='refresh' i]")) {
      throw new ReadFailure("REDIRECT_OR_NETWORK", stage, "REDIRECT");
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
    const examByHref = new Map();
    const anchors = typeof document.querySelectorAll === "function"
      ? [...(document.querySelectorAll("a[href]") ?? [])]
      : [];
    for (const anchor of anchors) {
      if (courseLinks.has(anchor)) continue;
      // The portal collapses its navigation on narrow screens. Accept only
      // exact menu names without layout boxes, never explicitly hidden anchors.
      const label = linkLabel(anchor);
      const menuLabel = /^(?:time\s*table|events|calendar of events|exam\s*history)$/i.test(label);
      if (!CourseParser.isVisibleLink(anchor, true)) {
        if (!menuLabel || anchor.hidden || anchor.hasAttribute?.("hidden") ||
            anchor.getAttribute?.("aria-hidden") === "true" ||
            anchor.closest?.("template, [inert]")) continue;
      }
      const hint = typeof anchor.getAttribute === "function"
        ? String(anchor.getAttribute("data-msritian-source") ?? "").trim().toLowerCase()
        : "";
      const isEvt =
        hint === "events" ||
        /^(?:view\s+)?(?:events?|coe|calendar\s+of\s+events|academic\s+calendar|dated\s+events|events?(?:\s*&\s*|\s+and\s+)holidays?|exam\s+schedule|calendar\s+events|upcoming\s+events)$/i.test(
          label,
        ) ||
        /\b(?:calendar\s+of\s+events|academic\s+calendar)\b/i.test(label);
      const isTt =
        !isEvt &&
        (hint === "timetable" ||
          /^(?:view\s+)?(?:class\s+|student\s+|weekly\s+)?(?:time\s*[-]?\s*table|class\s+schedule)$/i.test(label) ||
          /\btime\s*[-]?\s*table\b/i.test(label));
      const isExam = /^exam\s*history$/i.test(label);
      if (!isTt && !isEvt && !isExam) continue;
      const url = isAllowedOptionalScheduleLink(anchor);
      if (!url) continue;
      url.hash = "";
      if (isExam) examByHref.set(url.href, url);
      if (isTt) ttByHref.set(url.href, url);
      if (isEvt) evtByHref.set(url.href, url);
    }
    return {
      examUrls: [...examByHref.values()],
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

  async function fetchScheduleDocSafely(url, stageName, run, alreadyPaced = false) {
    if (run.offline) return { ok: false, doc: null };
    if (!alreadyPaced) await paceScheduleFetch(stageName, run);
    try {
      const doc = await fetchDetailDoc(url, stageName, run);
      if (!active || run.cancelled || currentRun !== run) {
        throw new ReadFailure("CANCELLED", stageName);
      }
      // Only an explicit section-specific absence can be cached. Blank or unfamiliar HTML is not evidence.
      const text = (doc.body?.innerText || doc.body?.textContent || "").trim();
      const absence = {
        Timetable: /^no (?:time ?table|classes) (?:available|published|scheduled)[.!]?$/i,
        Events: /^no events (?:available|published|scheduled)[.!]?$/i,
        "Exam History": /^no (?:exam history|exam results) (?:available|published)[.!]?$/i,
      }[stageName];
      if (absence?.test(text)) run.absent.push(stageName);
      return { ok: true, doc };
    } catch (err) {
      if (!(err instanceof ReadFailure) || run.cancelled || run.timedOut) throw err;
      const transport = err.detail === "NETWORK" || err.code === "TIMEOUT";
      if (transport || err.code === "HTTP_ERROR" || err.code === "INCOMPLETE_DATA") {
        if (transport || [502, 503, 504].includes(err.http) || run.retryAfter > 0) {
          run.degraded = true;
          // End optional traffic, including a pending peer. Keep completed reads.
          run.offline = true;
          run.controller.abort();
        }
        run.warning ??= { stage: stageName, code: err.detail ?? err.code };
        return { ok: false, doc: null };
      }
      throw err;
    }
  }

  function needsTimetableLanding(inlineResult) {
    return !inlineResult.conflict && (inlineResult.status === "UNAVAILABLE" || !inlineResult.entries.length);
  }

  function needsEventsLanding(inlineResult) {
    return !inlineResult.conflict && inlineResult.events.length === 0;
  }

  async function awaitReadPair(run, first, second) {
    const pair = [first, second];
    try {
      return await Promise.all(pair);
    } catch (failure) {
      // Stop the peer immediately and keep the original failure.
      run.controller.abort();
      await Promise.allSettled(pair);
      throw failure;
    }
  }

  async function readTimetableSection(inlineResult, candidateUrls, run, includeScheduleProgress, preloaded = null) {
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

    if (needsTimetableLanding(firstParsed)) {
      if (candidateUrls.length === 0) return inlineResult;
      if (candidateUrls.length > 1) {
        return { ...unavailable, status: "PARTIAL" };
      }
      const targetUrl = candidateUrls[0];
      visited.add(targetUrl.origin + targetUrl.pathname + targetUrl.search);
      const firstFetch = preloaded ?? await fetchScheduleDocSafely(targetUrl, "Timetable", run);
      if (!firstFetch.ok) {
        return unavailable;
      }
      rootDoc = firstFetch.doc;
      rootUrl = targetUrl;
      firstParsed = CourseParser.timetable(rootDoc, uniqueCourseCodes);
      if (run.decisions && firstParsed.status === "UNAVAILABLE") {
        run.decisions.timetablePage = firstParsed.conflict ? "conflict"
          : (rootDoc.body?.textContent || rootDoc.body?.innerText || "").trim() ? "no-dated-rows" : "blank";
      }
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

    // Bounded depth-1 navigation: at most two distinct links from the landing timetable page.
    const weekUrls = [];
    if (run.decisions) {
      for (const [key, link] of [["previous", weekLinks.previousUrl], ["next", weekLinks.nextUrl]]) {
        run.decisions[key] = !link ? "no-link" : run.cache[key] !== true ? "eligible"
          : run.needsTiming ? "timing-required" : "reuse";
      }
    }
    for (const weekUrl of [weekLinks.nextUrl, weekLinks.previousUrl]) {
      if (!weekUrl) continue;
      if (!run.needsTiming && ((weekUrl === weekLinks.previousUrl && run.cache.previous === true) ||
          (weekUrl === weekLinks.nextUrl && run.cache.next === true))) continue;
      const key = weekUrl.origin + weekUrl.pathname + weekUrl.search;
      if (visited.has(key)) continue;
      visited.add(key);
      weekUrls.push(weekUrl);
    }

    const weekStage = url => url === weekLinks.nextUrl ? "Timetable next week" : "Timetable previous week";
    let pairedWeeks = null;
    if (!run.offline && run.pairTimetableWeeks && !weekLinks.ambiguous && weekUrls.length === 2) {
      await paceScheduleFetch("Timetable", run);
      pairedWeeks = await awaitReadPair(
        run,
        fetchScheduleDocSafely(weekUrls[0], weekStage(weekUrls[0]), run, true),
        fetchScheduleDocSafely(weekUrls[1], weekStage(weekUrls[1]), run, true),
      );
    }

    // Parse in the original order and merge through the same validation path.
    for (const [index, weekUrl] of weekUrls.entries()) {
      const weekFetch = pairedWeeks === null ? await fetchScheduleDocSafely(weekUrl, weekStage(weekUrl), run) : pairedWeeks[index];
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

  async function readEventsSection(inlineResult, candidateUrls, run, includeScheduleProgress, preloaded = null) {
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

    if (!needsEventsLanding(inlineResult)) {
      return inlineResult;
    }
    if (candidateUrls.length === 0) {
      return inlineResult;
    }
    if (candidateUrls.length > 1) {
      return { ...unavailable, status: "PARTIAL" };
    }
    const targetUrl = candidateUrls[0];
    const fetched = preloaded ?? await fetchScheduleDocSafely(targetUrl, "Events", run);
    if (!fetched.ok) {
      return unavailable;
    }
    const parsed = CourseParser.events(fetched.doc, uniqueCourseCodes);
    return parsed.status === "UNAVAILABLE" && !parsed.conflict ? unavailable : parsed;
  }

  function pendingCodesForProgress(run) {
    return run.totalCourses ?? 1;
  }

  async function runCourseRead(mode, requestedCodes, readId, includeSchedule = false, pairCourseReads = false, pairScheduleReads = false, pairTimetableWeeks = false, diagnostics = false) {
    if (!active || currentRun || stoppedFatally) return;
    const run = {
      readId: readId ?? null,
      mode,
      cache: {},
      absent: [],
      trace: diagnostics ? [] : null,
      started: performance.now(),
      peak: 0,
      paired: mode === "semester" && pairCourseReads,
      pairScheduleReads: mode === "semester" && pairCourseReads && pairScheduleReads,
      pairTimetableWeeks: mode === "semester" && pairCourseReads && pairScheduleReads && pairTimetableWeeks,
      controller: new AbortController(),
      cancelled: false,
      timedOut: false,
      inFlight: 0,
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

        const progress = nextStage => {
          stage = nextStage;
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
        };

        progress("Attendance");
        const attendance = fetchParsedDetail(attUrl, "Attendance", run, CourseParser.attendanceDetail);
        let attendanceResult;
        let parsedMarks;
        if (run.paired) {
          // The next course and the optional schedule reads wait for both
          // detail reads for the current course to complete.
          const attendanceWithProgress = attendance.then(result => {
            if (active && !run.cancelled && currentRun === run && !run.controller.signal.aborted) {
              progress("CIE");
            }
            return result;
          });
          const marks = fetchParsedDetail(marksUrl, "CIE", run, CourseParser.marks);
          [attendanceResult, parsedMarks] = await awaitReadPair(run, attendanceWithProgress, marks);
        } else {
          attendanceResult = await attendance;
          if (!active || run.cancelled || currentRun !== run) return;
          progress("CIE");
          parsedMarks = await fetchParsedDetail(marksUrl, "CIE", run, CourseParser.marks);
        }
        if (!active || run.cancelled || currentRun !== run) return;

        records.push({
          code: course.code,
          name: course.name,
          percent: course.percent,
          ...attendanceResult,
          ...parsedMarks,
        });
      }

      if (!active || run.cancelled || currentRun !== run) return;
      if (run.timedOut) throw new ReadFailure("TIMEOUT", stage);
      if (records.length !== resolvedCourses.length) {
        throw new ReadFailure("INCOMPLETE_DATA", "Dashboard");
      }

      let examHistory = null;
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
        const cache = run.cache;
        const links = discoverScheduleLinks();
        // Timing repairs may need fresh timetable evidence.
        run.needsTiming = records.some(r => r.unresolved?.length);
        const timetableUrls = cache.timetable === true && !run.needsTiming
          ? [] : links.timetableUrls;
        const eventsUrls = cache.events === true ? [] : links.eventsUrls;
        const examUrls = cache.history === true ? [] : links.examUrls;

        if (run.trace) {
          const decision = (urls, cached, needed, bypass = false) =>
            !needed ? "inline" : cached && !bypass ? "reuse" : !urls.length ? "no-link"
              : urls.length > 1 ? "ambiguous" : cached && bypass ? "timing-required" : "eligible";
          run.decisions = {
            hints: run.hintsReceived ? "received" : "none",
            timetable: decision(links.timetableUrls, cache.timetable === true,
              needsTimetableLanding(inlineTimetable), run.needsTiming),
            events: decision(links.eventsUrls, cache.events === true, needsEventsLanding(inlineEvents)),
            history: decision(links.examUrls, cache.history === true, true),
          };
        }

        // Pair only two unambiguous landing pages that the ordinary reader
        // would actually fetch. The linked timetable weeks still wait.
        const pairLandings = run.pairScheduleReads &&
          needsTimetableLanding(inlineTimetable) && timetableUrls.length === 1 &&
          needsEventsLanding(inlineEvents) && eventsUrls.length === 1 &&
          timetableUrls[0].href !== eventsUrls[0].href;
        let timetableLanding = null;
        let eventsLanding = null;
        stage = "Timetable";
        if (pairLandings) {
          emitScheduleProgress("Timetable", run, includeSchedule);
          await paceScheduleFetch("Timetable", run);
          [timetableLanding, eventsLanding] = await awaitReadPair(
            run,
            fetchScheduleDocSafely(timetableUrls[0], "Timetable", run, true),
            fetchScheduleDocSafely(eventsUrls[0], "Events", run, true),
          );
          if (!active || run.cancelled || currentRun !== run) return;
        }

        timetable = await readTimetableSection(
          inlineTimetable,
          timetableUrls,
          run,
          includeSchedule && !pairLandings,
          timetableLanding,
        );
        if (!active || run.cancelled || currentRun !== run) return;

        stage = "Events";
        events = await readEventsSection(
          inlineEvents,
          eventsUrls,
          run,
          includeSchedule,
          eventsLanding,
        );
        if (!active || run.cancelled || currentRun !== run) return;

        if (examUrls.length === 1) {
          const history = await fetchScheduleDocSafely(examUrls[0], "Exam History", run);
          if (history.ok) {
            examHistory = CourseParser.examHistory(history.doc);
          }
          if (!active || run.cancelled || currentRun !== run) return;
        }
        const conflictMessages = [];
        if (dashMeta.conflict && dashMeta.conflictMessage) conflictMessages.push(dashMeta.conflictMessage);
        if (timetable.conflict && timetable.conflictMessage) conflictMessages.push(timetable.conflictMessage);
        // An internally inconsistent optional calendar cannot supply a term or
        // replace cached events. Keep independent dashboard/timetable checks.
        if (events.conflict && (timetable.semester || suggestedSemester(semesterText))) {
          events = {
            status: "UNAVAILABLE", semester: null, startDate: null, endDate: null,
            events: [], conflict: false, conflictMessage: null,
          };
        } else if (events.conflict && events.conflictMessage) {
          conflictMessages.push(events.conflictMessage);
        }

        const explicitSemesters = [
          ...dashboardSemesterLabels(semesterText),
          inlineTimetable.semester ?? null,
          timetable.semester >= 1 && timetable.semester <= 12 ? timetable.semester : null,
          events.semester >= 1 && events.semester <= 12 ? events.semester : null,
        ].filter(v => v !== null);
        const uniqueSemesters = [...new Set(explicitSemesters)];
        // Cache provenance is only a consistency check. Never insert it into the portal payload.
        if (cache.rosterSemester && uniqueSemesters.some(term => term !== cache.rosterSemester)) {
          conflictMessages.push("Portal semester conflicts with the saved course roster.");
        }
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

      for (const record of records) {
        CourseParser.resolveTimes(record, semesterConflict ? [] : timetable.entries ?? []);
        if (!record.counts) delete record.counts;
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
              ...(run.warning ? { warning: run.warning } : {}),
              ...(conflictMessage ? { conflictMessage } : {}),
              timetable,
              events,
              ...(examHistory ? { examHistory } : {}),
            }
          : {}),
      };
      const encodedPayload = JSON.stringify(payload);
      postToApp({
        type: mode === "semester" ? "semesterPayload" : "coursePayload",
        ...(run.readId != null ? { readId: run.readId } : {}),
        inIncognitoContext: true,
        isTopWindow: true,
        // GeckoView cannot marshal mixed-type slot and mark arrays directly.
        ...(run.absent.length ? { absent: run.absent } : {}),
        ...(run.degraded ? { degraded: true } : {}),
        ...(run.trace ? { trace: run.trace, peak: run.peak } : {}),
        ...(run.decisions ? { decisions: run.decisions } : {}),
        ...(run.retryAfter ? { retryAfter: run.retryAfter } : {}),
        payload: encodedPayload,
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
        ...(err?.http ? { http: err.http } : {}),
        ...(run.trace ? { trace: run.trace, peak: run.peak } : {}),
        ...(run.decisions ? { decisions: run.decisions } : {}),
        ...(run.retryAfter ? { retryAfter: run.retryAfter } : {}),
        ...(err?.detail ? { detail: err.detail } : {}),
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
    if (msg.type === "sectionCache") {
      if (readId !== null && currentRun?.mode === "semester" && currentRun.readId === readId) {
        if (currentRun.trace) {
          currentRun.hintsReceived = true;
          if (currentRun.decisions) currentRun.decisions.hints = "late";
        }
        currentRun.cache = msg.cache ?? {};
      }
      return;
    }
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
      void runCourseRead(
        "semester", msg.codes, readId,
        msg.includeSchedule === true,
        msg.pairCourseReads === true,
        msg.pairScheduleReads === true,
        msg.pairTimetableWeeks === true,
        msg.diagnostics === true,
      );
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
    ...(semester === 0 && dashboardSemesterLabels(semesterText).size === 0
      ? { missingSemesterLabel: true } : {}),
    ...(studentName ? { studentName } : {}),
    courses: courses.map(c => ({ code: c.code, name: c.name, percent: c.percent })),
  });
})();
