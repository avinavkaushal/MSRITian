(() => {
  if (window.top !== window || typeof browser === "undefined") return;

  const inIncognitoContext = browser.extension?.inIncognitoContext === true;
  const payload = { inIncognitoContext, isTopWindow: true };
  if (inIncognitoContext) {
    const cells = Array.from(document.querySelectorAll("td"), cell => cell.textContent.trim());
    // JSON turns NaN and Infinity into null. Only an empty cell means pending.
    const valid = raw => raw === "" || (/^\d+(?:\.\d+)?$/.test(raw) && Number.isFinite(Number(raw)));
    if (cells.length === 3 && cells.every(valid)) {
      payload.marks = JSON.stringify(cells.map(raw => raw === "" ? null : Number(raw)));
    }
  }

  // Missing marks triggers immediate native rejection without forwarding invalid text.
  browser.runtime.sendNativeMessage("privatebridge", payload).catch(() => {});
})();
