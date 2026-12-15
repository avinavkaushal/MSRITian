// Firefox background only. No extension messages are exposed to web pages.
const origin = 'https://parents.msrit.edu';
const api = 'http://127.0.0.1:37851/sync';
async function exchange(message, peer) {
  const body = await seal({...message, peer});
  const response = await fetch(api,{
    method:'POST',headers:{'Content-Type':'application/octet-stream'},body,
    cache:'no-store',credentials:'omit',redirect:'error',signal:AbortSignal.timeout(12000)
  });
  if (!response.ok) throw new Error('pair');
  const raw = await response.text();
  if (raw.length>2048) throw new Error('reply');
  const bytes=Uint8Array.from(atob(raw),c=>c.charCodeAt(0));
  const key=await crypto.subtle.importKey('raw',Uint8Array.from(atob(peer),c=>c.charCodeAt(0)),'AES-GCM',false,['decrypt']);
  const result=await crypto.subtle.decrypt({name:'AES-GCM',iv:bytes.slice(0,12)},key,bytes.slice(12));
  const data=JSON.parse(new TextDecoder().decode(result));
  if (message.id!==data.id) throw new Error('reply');
  return data;
}

async function handle(message,sender) {
  if (!sender.tab || sender.frameId!==0 || new URL(sender.url).origin!==origin) return {};
  const tab=String(sender.tab.id);
  const session=browser.storage.session;
  const {peer}=await browser.storage.local.get('peer');
  if (message.action==='claim') {
    const url=new URL(sender.url);
    if (url.pathname!=='/newparents/' || !/^[a-f0-9-]{36}$/.test(message.id) ||
        url.hash!=='#msritian-sync='+message.id) return {};
    if (!peer && !message.setup) return {pair:true};
    const secret=message.setup || !peer ? btoa(String.fromCharCode(...crypto.getRandomValues(new Uint8Array(32)))) : peer;
    const result=await exchange({action:'claim',id:message.id,setup:message.setup || '',login:message.login},secret);
    await browser.storage.local.set({peer:secret});
    await session.set({[tab]:{id:message.id,expires:Date.now()+290000,used:false}});
    return {linked:true,login:result.login};
  }
  const state=(await session.get(tab))[tab];
  if (!peer || !state || Date.now()>state.expires) return {};
  // The original document must still be running after the app acknowledges
  // delivery. Never close by active tab or by matching a portal URL.
  if (state.closeTicket) {
    if (message.action !== 'finish' || message.ticket !== state.closeTicket) return {};
    await session.remove(tab);
    await browser.tabs.remove(sender.tab.id);
    return {closed:true};
  }
  if(message.action==='start' && !state.used) {
    await session.set({[tab]:{...state,used:true}});
    return {start:true};
  }
  if(message.action==='save' && state.used) {
    await session.remove(tab);
    const response=await exchange({action:'save',id:state.id,transfer:message.transfer},peer);
    if (typeof response.saved !== 'boolean') return {};
    const result = {delivered:true,saved:response.saved};
    if (Date.now() < state.expires && typeof browser.tabs.remove === 'function') {
      // saved=false acknowledges the native review queue. The data is already
      // on the device and no longer depends on the Firefox document.
      const ticket = crypto.randomUUID();
      try {
        await session.set({[tab]:{closeTicket:ticket,expires:Date.now()+5000}});
        result.ticket = ticket;
      } catch { /* Keep the manual return message if session storage fails. */ }
    }
    return result;
  }
  return {};
}
browser.runtime.onMessage.addListener((msg,sender)=>handle(msg,sender).catch(e=>({
  failed:true, pair:e.message==='pair'
})));
browser.tabs.onRemoved.addListener(id=>browser.storage.session.remove(String(id)));
