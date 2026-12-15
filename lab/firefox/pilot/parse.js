// Only fixed table structures are accepted. Never return a page, link or identity.
const CourseParser = (() => {
  function check(value) {
    if (!value) throw new Error('layout');
  }
  const text = c => c.textContent.trim().replace(/\s+/g,' ');
  const cells = r => Array.from(r.cells, text);
  function dashboard(table, skipped = () => {}) {
    const rows = [...table.rows];
    const head = cells(rows.shift() || {cells:[]});
    if (head.length !== 6 || !/code/i.test(head[0]) || !/att/i.test(head[4]) || !/cie/i.test(head[5])) return [];
    const column = /name|title/i.test(head[1]) ? 1 : 3;
    const found = rows.flatMap(row => {
      const fields = cells(row);
      if (fields.length !== 6) return [];
      const code = fields[0].toUpperCase();
      const name = fields[column];
      const pct = fields[4].replace(/\s*%$/,'');
      if (!/^[A-Z0-9][A-Z0-9./_-]{0,23}$/.test(code) || !name || name.length > 100 ||
          !/^\d+(?:\.\d+)?$/.test(pct) || +pct > 100) return [];
      const links = [4,5].map(i => row.cells[i].querySelector('a[href]'));
      return links.every(Boolean) ? [{code,name,percent:+pct,links}] : [];
    });
    if (found.length !== rows.length) skipped();
    return found;
  }
  function day(s) {
    const match = s.match(/^(\d{1,4})[-/. ]([a-z]+|\d{1,2})[-/. ](\d{1,4})$/i);
    check(match);
    const [,a,b,c] = match;
    const month = /^\d+$/.test(b) ? +b : 1+'jan feb mar apr may jun jul aug sep oct nov dec'.split(' ').indexOf(b.toLowerCase().slice(0,3));
    const [year, date] = a.length === 4 ? [+a,+c] : [+c,+a];
    check(year >= 2000 && year <= 2100 && month > 0 && month <= 12 && date >= 1 && date <= 31);
    const iso = [year,String(month).padStart(2,'0'),String(date).padStart(2,'0')].join('-');
    check(new Date(iso).toISOString().startsWith(iso));
    return iso;
  }
  function minutes(s) {
    const match = s.trim().match(/^(\d{1,2})[:.](\d\d)(?::00)?\s*([ap]m)?$/i);
    check(match);
    const [,h,m,suffix] = match;
    check(+m < 60 && (suffix ? +h >= 1 && +h <= 12 : +h < 24));
    return (suffix ? +h%12 + (/p/i.test(suffix) ? 12 : 0) : +h)*60 + +m;
  }
  function attendance(tables) {
    const slots = [];
    const seen = new Set();
    for (const table of tables) {
      const rows = Array.from(table.rows,cells);
      const head = rows.shift();
      if (head?.length !== 4 || !/date/i.test(head[1]) || !/time/i.test(head[2])) continue;
      for (const row of rows) {
        if (row.length === 1 && /no (data|record|class)/i.test(row[0])) continue;
        check(row.length === 4 && /^\d+$/.test(row[0]) && /^(present|absent)$/i.test(row[3]));
        const date = day(row[1]);
        const times = row[2].split(/\s*(?:-|–|—|to)\s*/i).map(minutes);
        check(times.length === 2 && times[0]<times[1]);
        const key = date+' '+times.join(':');
        check(!seen.has(key));
        seen.add(key);
        slots.push([date,...times,/^present$/i.test(row[3])]);
      }
    }
    check(slots.length && slots.length<=400);
    return slots;
  }
  function score(value) {
    const match = value.match(/^(\d+(?:\.\d+)?)\s*\/\s*(\d+(?:\.\d+)?)$/);
    if (match) {
      check(+match[2]>0 && +match[1]<=+match[2]);
      return ['PUBLISHED',+match[1],+match[2]];
    }
    if (/^(n\/?a|not applicable)$/i.test(value)) return ['INAPPLICABLE',null,null];
    if (/^(pending|not published|yet to be announced)$/i.test(value)) return ['PENDING',null,null];
    check(!/\d/.test(value));
    return ['UNAVAILABLE',null,null];
  }
  function marks(tables) {
    const candidates = [];
    for (const table of tables) {
      const rows = Array.from(table.rows,cells);
      const head = rows.shift();
      const index = head?.findIndex(v=>/cie/i.test(v)) ?? -1;
      if (index<1 || !/att/i.test(head[index+1])) continue;
      check(rows.length === 1 && rows[0].length === head.length);
      const row = rows[0];
      const marks = head.slice(0,index).map((label,i)=>{
        check(label && label.length<=60);
        return [label,...score(row[i])];
      });
      check(new Set(marks.map(m=>m[0].toLowerCase())).size===marks.length);
      candidates.push({marks,final:score(row[index]).slice(1)});
    }
    check(candidates.length===1);
    return candidates[0];
  }
  return {dashboard,attendance,marks};
})();

// Inspect the admission year in memory. Do not include the identifier in the transfer.
function suggestedSemester(text, today = new Date()) {
  const years = new Set(Array.from(text.matchAll(/\b1MS(\d\d)[A-Z]{2,3}\d{3}\b/gi), m=>2000+Number(m[1])));
  if (years.size !== 1) return 0;
  const month = today.getMonth()+1;
  if (month === 7 || (month === 1 && today.getDate()<15)) return 0;
  const sem = 2*(today.getFullYear()-[...years][0])+(month>=8 ? 1 : 0);
  return sem>=1 && sem<=12 ? sem : 0;
}
