(() => {
  if (location.href !== 'http://127.0.0.1:8766/courses.html') return;
  const box = document.getElementById('handoff');
  if (!box || box.querySelector('button')) return;
  if (typeof navigator.share !== 'function') {
    box.textContent = 'Web Share unavailable';
    return;
  }

  const codes = ['CS301', 'CSL302', 'HS303'];
  const keys = [['t1', 'aq1', 't2'], ['check1', 'exam'], []];
  function check(ok) { if (!ok) throw new Error('Incomplete fixture'); }
  function number(value) {
    check(/^([0-9]{1,5}(\.[0-9]{1,3})?)?$/.test(value));
    return value || '-';
  }
  async function detail(row, kind, revised) {
    const code = row.dataset.code;
    const file = code + '-' + kind + '.xhtml';
    check(row.querySelector('a[href="' + file + '"]'));
    const path = revised && file === 'CS301-marks.xhtml' ? 'revision.xhtml' : file;
    const response = await fetch('http://127.0.0.1:8766/' + path,
      {redirect:'error', credentials:'omit', cache:'no-store', signal:AbortSignal.timeout(5000)});
    check(response.ok);
    const page = new DOMParser().parseFromString(await response.text(), 'text/html');
    check(page.body.dataset.profile === 'demo' && page.body.dataset.code === code);
    return page;
  }
  function table(page, id, count, width) {
    const rows = page.querySelector('#' + id)?.rows;
    check(rows?.length === count);
    return Array.from(rows, row => {
      check(row.cells.length === width);
      return Array.from(row.cells, cell => cell.textContent.trim());
    });
  }
  const status = document.createElement('p');
  let payload;
  async function collect(revised) {
    payload = undefined;
    original.disabled = revision.disabled = true;
    send.hidden = true;
    try {
      const rows = document.querySelectorAll('#courses tr');
      check(rows.length === codes.length);
      const parts = ['MSRITIAN-LAB/3', revised ? '2026-06-11' : '2026-06-10'];
      for (const [i, code] of codes.entries()) {
        status.textContent = 'Reading course ' + (i + 1) + ' of 3';
        const row = rows[i];
        check(row.dataset.code === code);
        const a = await detail(row,'attendance',revised);
        const m = await detail(row,'marks',revised);
        const fields = [code, number(row.cells[1].textContent),
          ...table(a,'counts',1,3)[0].map(number), ...table(m,'final',1,2)[0].map(number)];
        for (const slot of table(a,'slots',i === 0 ? 2 : 0,4)) {
          check(/^2026-06-0[89]$/.test(slot[0]) && ['Present','Absent'].includes(slot[3]));
          fields.push(slot[0],number(slot[1]),number(slot[2]),slot[3]);
        }
        table(m,'assessments',keys[i].length,6).forEach((cells,j) => {
          const key = m.querySelector('#assessments').rows[j].getAttribute('key');
          check(key === keys[i][j] && ['PUBLISHED','PENDING','INAPPLICABLE'].includes(cells[2]));
          fields.push(key,cells[2],...cells.slice(3).map(number));
        });
        parts.push(fields.join(';'));
      }
      payload = parts.join('|');
      status.textContent = '6 pages ready · ' + parts[1];
      send.hidden = false;
    } catch {
      status.textContent = 'Incomplete semester. Nothing shared.';
    } finally {
      original.disabled = revision.disabled = false;
    }
  }
  function button(label, action) {
    const b = document.createElement('button');
    b.textContent = label;
    b.onclick = action;
    return b;
  }
  const original = button('Read original', () => collect(false));
  const revision = button('Read revision', () => collect(true));
  const send = button('Share semester', async () => {
    if (!payload) return;
    try {
      await navigator.share({text:payload});
      status.textContent = 'Sent to the selected app';
    } catch { status.textContent = 'Share cancelled or unavailable'; }
  });
  send.hidden = true;
  box.replaceChildren(original, revision, status, send);
})();
