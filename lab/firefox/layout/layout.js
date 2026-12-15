// Offline structural check. No network, form values, URLs, storage, or logging.
(() => {
  if (location.origin !== 'https://parents.msrit.edu' || window !== window.top) return;
  function blocked() {
    return !!document.querySelector('input[type=password],input[autocomplete=one-time-code],input[name*=captcha i]') ||
      /access denied|403 forbidden|too many requests|third.party app|session expired|security code|verification code|date of birth|captcha/i
        .test(document.body.innerText.slice(0,3000));
  }
  if (blocked()) return;
  const host = document.createElement('div');
  host.style.cssText = 'position:fixed;bottom:14px;right:12px;z-index:2147483647';
  const root = host.attachShadow({mode:'closed'});
  const control = document.createElement('button');
  control.style.cssText = 'background:#b82d19;color:white;border:none;border-radius:18px;padding:13px;font:600 14px system-ui';
  control.textContent = 'Check layout';
  const output = document.createElement('div');
  output.style.cssText = 'background:white;color:#241818;font:15px/1.5 monospace;max-width:82vw;max-height:55vh;overflow:auto;white-space:pre-wrap;padding:12px;border-radius:12px';
  output.hidden = true;
  root.append(output, control);
  document.body.append(host);

  // Only fixed tokens can reach the panel, including for unknown headers.
  const tags = [
    [/^(sl|s[.]?no|#)/,'index'], [/course code|subject code|^code$/,'code'],
    [/course|subject/,'course'], [/attend/,'att'], [/cie|internal/,'cie'],
    [/present/,'present'], [/absent/,'absent'], [/conduct|held|total class/,'held'],
    [/test|quiz|assignment|assessment/,'test'], [/marks|score/,'mark'],
    [/max/,'max'], [/average|avg/,'avg'], [/date/,'date'], [/time/,'time'],
    [/^\d+(\.\d+)?\s*%$/,'pct'], [/^\d+(\.\d+)?\s*\/\s*\d+(\.\d+)?$/,'ratio'],
    [/^\d+(\.\d+)?$/,'num'], [/^[a-z0-9.-]*\d[a-z0-9.-]*$/,'id'], [/^$/,'blank']
  ];
  function shape(cell) {
    const text = cell.textContent.trim().toLowerCase();
    const tag = tags.find(([pattern]) => pattern.test(text))?.[1] || 'text';
    const a = cell.querySelector('a');
    return tag + (a?.getAttribute('href') && !/^(#|javascript:)/i.test(a.getAttribute('href').trim())
      ? '+' : a || cell.querySelector('button,[onclick]') || cell.hasAttribute('onclick') ? '*' : '');
  }
  control.onclick = event => {
    if (!event.isTrusted) return;
    if (!output.hidden || blocked()) { host.remove(); return; }
    const lines = [];
    for (const t of document.querySelectorAll('table')) {
      if (t.querySelector('table, input, select') || !t.rows.length) continue;
      const shapes = [...t.rows].slice(0,6).map(r=>[...r.cells].slice(0,14).map(shape).join(' '));
      if (shapes.some(s=>/att|cie|course|pct|mark|test|present|absent|ratio/.test(s)))
        lines.push([...new Set(shapes)].slice(0,3).join('\n'));
    }
    output.textContent = 'Layout only · + link · * control\n' +
      (lines.slice(0,5).join('\n—\n') || 'No matching table');
    output.hidden = false;
    control.textContent = 'Close check';
  };
})();
