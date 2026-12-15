// Only fill the visible USN field and the three date selectors on the official
// login form. Never click, submit, read a challenge, or touch the second factor.
function loginForm(doc) {
  const usn = doc.querySelector('input[placeholder="USN" i]');
  if (!usn || !usn.form || usn.disabled || usn.readOnly || !usn.getClientRects().length) return null;
  const target = new URL(usn.form.action || location.href);
  if (target.origin!=='https://parents.msrit.edu' || usn.form.method.toLowerCase()!=='post') return null;
  const selects = [...usn.form.querySelectorAll('select')].filter(s=>!s.disabled);
  if(selects.length!==3) return null;
  const day = selects.find(s=>s.options.length>=28 && s.options.length<=32);
  const month = selects.find(s=>s.options.length>=12 && s.options.length<=13);
  const year = selects.find(s=>[...s.options].some(o=>/^(19|20)\d\d$/.test(o.text.trim())));
  if (!day || !month || !year || new Set([day,month,year]).size!==3) return null;
  return {usn,day,month,year,selects};
}

function fillLogin(form,login) {
  const [y,m,d]=login.dob.split('-').map(Number);
  const months='jan feb mar apr may jun jul aug sep oct nov dec'.split(' ');
  function choice(field) {
    const n=field===form.year ? y : field===form.month ? m : d;
    const candidates=[...field.options].filter(o=>!o.disabled && o.value!=='' &&
      (+o.text.trim()===n || (field===form.month && o.text.trim().slice(0,3).toLowerCase()===months[m-1])));
    return candidates.length===1 ? candidates[0] : null;
  }
  function notify(field) {
    for (const type of ['input','change']) field.dispatchEvent(new Event(type,{bubbles:true}));
  }
  if (!form.selects.every(choice)) return false;
  // Give the username handler a chance to initialize the selectors first.
  form.usn.value=login.usn;
  notify(form.usn);
  // Resolve each choice again: earlier selections can rebuild subsequent lists.
  for (const field of form.selects) {
    const option=choice(field);
    if (!option || field.disabled || field.isConnected===false) return false;
    field.selectedIndex=[...field.options].indexOf(option);
    notify(field);
  }
  return form.usn.value===login.usn && form.selects.every(field=>{
    const expected=choice(field);
    return expected && field.isConnected!==false && field.options[field.selectedIndex]===expected;
  });
}

async function linkFirefox() {
  const match = location.hash.match(/^#msritian-sync=([a-f0-9-]{36})$/);
  if (!match || location.pathname!=='/newparents/') return;
  const form=loginForm(document);
  const box = document.createElement('div');
  box.style.cssText='position:fixed;right:12px;bottom:16px;z-index:2147483647;max-width:82vw';
  const root=box.attachShadow({mode:'closed'});
  const card=document.createElement('section');
  card.style.cssText='font:15px/1.4 system-ui;color:#231f1d;background:white;padding:15px;border-radius:18px;box-shadow:0 5px 30px #0003';
  root.append(card);
  document.body.append(box);
  const status=document.createElement('div');
  status.textContent='MSRITian · Connecting…';
  const close=document.createElement('button');
  close.textContent='Dismiss';
  close.onclick=()=>box.remove();
  card.append(status,close);
  async function claim(setup) {
    const result=await browser.runtime.sendMessage({action:'claim',id:match[1],login:!!form,setup});
    if(result?.linked) {
      history.replaceState(history.state,'',location.pathname+location.search);
      const current=loginForm(document);
      const filled=current && result.login && fillLogin(current,result.login);
      status.textContent=filled ? 'MSRITian · Check your details and finish signing in.' :
        'MSRITian connected. Complete sign-in privately.';
      setTimeout(()=>box.remove(),5000);
      return;
    }
    status.textContent=result?.pair ? 'MSRITian · Enter the 8-digit app pairing code.' :
      'MSRITian could not connect. Check the app and Firefox permissions.';
    if(!result?.pair) return;
    const input=document.createElement('input');
    input.type='password';
    input.inputMode='numeric';
    input.autocomplete='off';
    input.maxLength=8;
    input.style.cssText='font-size:20px;width:10em;margin:10px 0';
    const confirm=document.createElement('button');
    confirm.textContent='Pair';
    confirm.style.cssText='color:white;background:#b82c1e;border:none;border-radius:18px;padding:10px 16px';
    confirm.onclick=async e=>{
      if(!e.isTrusted || !/^\d{8}$/.test(input.value))return;
      const code=input.value;
      input.value='';
      input.remove();
      confirm.remove();
      await claim(code);
    };
    card.append(input,confirm);
  }
  await claim('');
}
