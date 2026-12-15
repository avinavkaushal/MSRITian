(async () => {
  const site = 'https://parents.msrit.edu';
  if (location.origin !== site || window !== window.top) return;
  function blocked(doc) {
    return doc.querySelector('input[type=password],input[name*=captcha i],input[autocomplete=one-time-code]') ||
      /access denied|403 forbidden|too many requests|third.party app|session expired|security code|verification code|date of birth|captcha/i.test(doc.body.textContent);
  }
  const tables = doc => [...doc.querySelectorAll('table')].filter(t=>!t.querySelector('table'));
  if (location.hash?.startsWith('#msritian-sync=')) await linkFirefox();
  if (blocked(document)) return;
  let incomplete = false;
  const courses = tables(document).flatMap(table => CourseParser.dashboard(table,()=>{ incomplete = true; }));
  const canSyncAll = !incomplete && courses.length <= 24 &&
    new Set(courses.map(c=>c.code)).size === courses.length;
  if (!courses.length) return;

  const host = document.createElement('div');
  host.style.cssText = 'position:fixed;right:12px;bottom:14px;z-index:2147483647';
  const shadow = host.attachShadow({mode:'closed'});
  const style = document.createElement('style');
  style.textContent = 'section{background:white;color:#241818;font:15px/1.45 system-ui;padding:14px;max-width:78vw;max-height:55vh;overflow:auto;box-shadow:0 6px 40px #0003;border-radius:18px}button{background:#bb3020;color:#fff;border:0;padding:13px 17px;font:600 15px system-ui;border-radius:25px;margin:3px}select{display:block;width:100%;font-size:16px;margin:12px 0;padding:8px}button:disabled{opacity:.45}';
  function button(label,action) {
    const b = document.createElement('button');
    b.type = 'button';
    b.textContent = label;
    b.onclick = e => { if (e.isTrusted) action(); };
    return b;
  }
  const panel = document.createElement('section');
  panel.hidden = true;
  const open = button('MSRITian',()=>{ panel.hidden = false; open.hidden = true; });
  const select = document.createElement('select');
  courses.forEach(({code,name},index)=>select.add(new Option(code+' · '+name,String(index))));
  const status = document.createElement('p');
  status.textContent = canSyncAll
    ? 'Check that all your courses are listed. Keep this page open until sharing is ready.'
    : 'Some dashboard rows could not be verified. Only individual courses are available.';
  const controller = new AbortController();
  const stop = msg => { throw new Error(msg); };
  async function detail(link) {
    if (blocked(document)) stop('Session ended');
    const url = new URL(link.href);
    if (url.origin !== site || url.username || url.password || url.href===location.href ||
        /logout|signout|delete|submit|update|remove/i.test(url.pathname + url.search)) stop('Unsupported link');
    const response = await fetch(url,{method:'GET', credentials:'same-origin',redirect:'error',cache:'no-store',
      signal:AbortSignal.any([controller.signal, AbortSignal.timeout(15000)])});
    if (!response.ok) stop('Portal stopped the read');
    if (!response.headers.get('content-type')?.includes('text/html')) stop('Unexpected page');
    const html = await response.text();
    if (html.length>2000000) stop('Unexpected page');
    const doc = new DOMParser().parseFromString(html,'text/html');
    if (blocked(doc)) stop('Verification required');
    return tables(doc);
  }
  let encrypted;
  const share = button('Share with MSRITian',async()=>{
    if (!encrypted) return;
    try {
      await navigator.share({text:encrypted});
      status.textContent = 'Check MSRITian. You can share this same transfer again until you close this panel or it expires.';
    } catch { status.textContent = 'Share cancelled. Select MSRITian import only.'; }
  });
  share.hidden = true;
  async function run(selected,automatic=false) {
    if (read.disabled || controller.signal.aborted) return;
    read.disabled = all.disabled = select.disabled = true;
    const records = [];
    const readAt = Date.now();
    let stage = 'Dashboard';
    let progress = '';
    try {
      if (selected.length > 1) {
        status.textContent = 'Checking encrypted transfer…';
        await seal({sample:'x'.repeat(65536)}, part => { stage = 'Self-test · '+part; });
      }
      for (const [i,course] of selected.entries()) {
        const {code,name,percent,links} = course;
        progress = (i+1)+' of '+selected.length+' · ';
        stage = 'Attendance';
        if (links[0].href === links[1].href) stop('Unsupported links');
        if (i) await new Promise(resolve => setTimeout(resolve, 750));
        if (controller.signal.aborted) return;
        status.textContent = progress+'Reading attendance…';
        const slots = CourseParser.attendance(await detail(links[0]));
        if (controller.signal.aborted) return;
        stage = 'CIE';
        status.textContent = progress+'Reading CIE…';
        const marks = CourseParser.marks(await detail(links[1]));
        if (controller.signal.aborted) return;
        records.push({code,name,percent,slots,...marks});
      }
      stage = 'Semester estimate';
      encrypted = await seal({courses:records,expected:selected.length,readAt,
        semester:suggestedSemester(document.body.innerText)},part=>{ stage = part; });
      if (encrypted.length > 160000) stop('Too large for one share');
      if (controller.signal.aborted) return;
      if (automatic) {
        status.textContent='Sending to MSRITian…';
        const result=await browser.runtime.sendMessage({action:'save',transfer:encrypted}).catch(()=>null);
        if(result?.delivered){
          encrypted=null;
          status.textContent=result.saved ? 'Semester synced. Return to MSRITian.' : 'Return to MSRITian to review your semester.';
          read.hidden=all.hidden=select.hidden=true;
          if (result.ticket && !controller.signal.aborted && host.isConnected) {
            await browser.runtime.sendMessage({action:'finish',ticket:result.ticket}).catch(()=>{});
          }
          return;
        }
      }
      status.textContent = records.length+' ready. Choose MSRITian import in the share sheet and review before saving.';
      share.hidden = false;
      setTimeout(() => {
        encrypted = null;
        share.hidden = true;
        status.textContent = 'Preview expired. Refresh the dashboard.';
      },Math.max(0, readAt+900000-Date.now()));
      read.hidden = all.hidden = select.hidden = true;
    } catch (error) {
      encrypted = null;
      const allowed = ['Too large for one share','Session ended','Unsupported link','Unsupported links','Unexpected page','Portal stopped the read','Verification required'];
      const reason = allowed.includes(error.message) ? error.message :
        error.message==='layout' ? 'Unrecognized layout' :
          ['RangeError','TypeError','OperationError','InvalidAccessError','DataError','SecurityError'].includes(error.name)
          ? error.name : 'Could not complete read';
      status.textContent = progress+stage+' · '+reason+'. Nothing shared.';
    }
  }
  const read = button('Read course',()=>run([courses[select.selectedIndex]]));
  const all = button('Sync all ('+courses.length+')',()=>{ if (canSyncAll) run(courses); });
  all.hidden = !canSyncAll;
  panel.append('MSRITian · Semester sync',status,all,select,read,share,button('Close',()=>{
    controller.abort();
    encrypted = null;
    host.remove();
  }));
  shadow.append(style,open,panel);
  document.body.append(host);
  if (canSyncAll && typeof browser !== 'undefined') {
    const session=await browser.runtime.sendMessage({action:'start'}).catch(()=>null);
    if (session?.start) {
      panel.hidden=false;
      open.hidden=true;
      await run(courses,true);
    }
  }
})();
