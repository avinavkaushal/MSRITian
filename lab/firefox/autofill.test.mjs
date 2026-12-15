import assert from 'node:assert/strict';
import test from 'node:test';
import {readFileSync} from 'node:fs';
import {runInNewContext} from 'node:vm';
const source=readFileSync(new URL('pilot/autofill.js',import.meta.url),'utf8');
const {loginForm,fillLogin}=runInNewContext(source+';({loginForm,fillLogin})',{Event,URL});
function fixture() {
  const selects=[31,12,60].map((count,i)=>({
    options:Array.from({length:count},(_,j)=>({text:String(j+(i===2 ? 1970 : 1)),value:String(j)})),
    get value(){return this.options[this.selectedIndex]?.value;},
    dispatchEvent(){}
  }));
  const form={action:'https://parents.msrit.edu/newparents/',method:'post',querySelectorAll:()=>selects};
  const usn={form,getClientRects:()=>[1],dispatchEvent(){}};
  return {querySelector:()=>usn,usn,form};
}
test('fills only visible login fields and never submits',()=>{
  const doc=fixture();
  const fields=loginForm(doc);
  assert.equal(fillLogin(fields,{usn:'SYNTHETIC',dob:'2001-01-12'}),true);
  assert.equal(doc.usn.value,'SYNTHETIC');
  assert.equal(fields.day.value,'11');
  assert.equal(fields.month.value,'0');
  assert.equal(fields.year.value,'31');
});
test('refuses off-origin forms and hidden inputs',()=>{
  const doc=fixture();
  doc.form.action='https://example.invalid/';
  assert.equal(loginForm(doc),null);
  const hidden=fixture();
  hidden.usn.getClientRects=()=>[];
  assert.equal(loginForm(hidden),null);
});

async function pairedSync(outcome) {
  const id=crypto.randomUUID();
  const origin='https://parents.msrit.edu';
  const sender={tab:{id:7},url:origin+'/newparents/#msritian-sync='+id,frameId:0};
  const storage=()=>{
    const data={};
    return {get:async key=>({[key]:data[key]}),set:async obj=>Object.assign(data,obj),remove:async key=>delete data[key]};
  };
  let handler;
  const removed=[];
  const browser={storage:{session:storage(),local:storage()},tabs:{remove:async id=>removed.push(id),onRemoved:{addListener(){}}},
    runtime:{onMessage:{addListener:fn=>{handler=fn;}}}};
  const bridge=readFileSync(new URL('pilot/bridge.js',import.meta.url),'utf8');
  const requests=[];
  async function fetch(url,options){
    assert.equal(url,'http://127.0.0.1:37851/sync');
    const msg=options.body;
    requests.push(msg.action);
    const key=await crypto.subtle.importKey('raw',Buffer.from(msg.peer,'base64'),'AES-GCM',false,['encrypt']);
    const iv=crypto.getRandomValues(new Uint8Array(12));
    if (msg.action==='save' && outcome==='error') return {ok:false};
    const reply=JSON.stringify({id,saved:msg.action==='save' ? outcome : undefined,login:{usn:'SYNTHETIC'}});
    const encrypted=await crypto.subtle.encrypt({name:'AES-GCM',iv},key,new TextEncoder().encode(reply));
    return {ok:true,text:async()=>Buffer.concat([iv,Buffer.from(encrypted)]).toString('base64')};
  }
  runInNewContext(bridge,{browser,crypto,URL,seal:async m=>m,AbortSignal,fetch,TextDecoder,btoa,atob});
  const claim={action:'claim',id,login:true};
  assert.equal((await handler(claim,sender)).pair,true);
  assert.equal((await handler({...claim,setup:'00000000'},sender)).login.usn,'SYNTHETIC');
  assert.equal((await handler({action:'start'},{...sender,frameId:3})).start,undefined);
  assert.equal((await handler({action:'start'},{...sender,tab:{id:8}})).start,undefined);
  assert.equal((await handler({action:'start'},sender)).start,true);
  assert.equal((await handler({action:'start'},sender)).start,undefined);
  const result=await handler({action:'save',transfer:'fictional'},sender);
  assert.equal((await handler({action:'save'},sender)).saved,undefined);
  assert.deepEqual(requests,['claim','save']);
  assert.deepEqual(removed,[]);
  return {handler,result,sender,removed};
}

for (const saved of [true,false]) {
  test('close only the paired tab after '+(saved?'save':'review delivery'),async()=>{
    const {handler,result,sender,removed}=await pairedSync(saved);
    assert.equal(result.saved,saved);
    assert.ok(result.ticket);
    const finish={action:'finish',ticket:result.ticket};
    await handler(finish,{...sender,tab:{id:8}});
    await handler(finish,{...sender,frameId:1});
    await handler(finish,{...sender,url:'https://example.invalid/'});
    await handler({...finish,ticket:'invalid'},sender);
    assert.deepEqual(removed,[]);
    await handler(finish,sender);
    await handler(finish,sender);
    assert.deepEqual(removed,[7]);
  });
}
test('failed or missing save acknowledgement leaves the tab open',async()=>{
  for (const outcome of ['error',undefined]) {
    const {handler,result,sender,removed}=await pairedSync(outcome);
    assert.equal(result.delivered,undefined);
    await handler({action:'finish'},sender);
    assert.deepEqual(removed,[]);
  }
});

test('username notifications precede date fields and each selector sends input then change',()=>{
  const doc=fixture();
  const fields=loginForm(doc);
  const events=[];
  for (const name of ['usn','day','month','year']) {
    fields[name].dispatchEvent=({type})=>{
      events.push(name+':'+type);
      if(name==='usn' && type==='change') fields.day.selectedIndex=-1;
      if(name==='month' && type==='input') fields.year.options.reverse();
    };
  }
  assert.equal(fillLogin(fields,{usn:'Synthetic',dob:'2001-01-12'}),true);
  assert.equal(fields.usn.value,'Synthetic');
  assert.equal(fields.day.value,'11');
  assert.equal(fields.year.value,'31');
  assert.deepEqual(events,['usn:input','usn:change','day:input','day:change','month:input','month:change','year:input','year:change']);
});
test('a reset by a later field is detected instead of reporting success',()=>{
  const fields=loginForm(fixture());
  fields.year.dispatchEvent=()=>{fields.day.selectedIndex=-1;};
  assert.equal(fillLogin(fields,{usn:'Synthetic',dob:'2001-01-12'}),false);
});
