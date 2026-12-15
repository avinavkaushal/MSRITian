import {readFileSync} from 'node:fs';
import test from 'node:test';
import assert from 'node:assert/strict';
import {runInNewContext} from 'node:vm';
import {webcrypto} from 'node:crypto';

const source = name=>readFileSync(new URL('pilot/'+name+'.js', import.meta.url),'utf8');
const parser = runInNewContext(source('parse')+'; ({...CourseParser,suggestedSemester})');
const table = (...rows)=>({rows: rows.map(r=>({cells:r.map(textContent=>({textContent, querySelector:()=>({})}))}))});
test('dashboard uses the name and reported percentage',()=>{
  const rows = parser.dashboard(table(['Course Code','Course Type','Instructor','Course Name','Attendance','CIE'],
    ['LAB101','Lab','Fictional','Digital Systems','82.5','']));
  assert.equal(rows[0].name,'Digital Systems');
  assert.equal(rows[0].percent,82.5);
});
test('split attendance tables preserve different session lengths and reject duplicate slots',()=>{
  const header=['Sl','Date','Time','Status'];
  const one=table(header,['1','01-Jun-2026','09:00 AM - 09:55 AM','Present']);
  const two=table(header,['2','02/06/2026','13:00 to 14:50','Absent']);
  assert.equal(JSON.stringify(parser.attendance([one,two])),
    '[["2026-06-01",540,595,true],["2026-06-02",780,890,false]]');
  assert.throws(()=>parser.attendance([one,one]));
});
test('zero, unavailable, inapplicable and independent CIE final',()=>{
  const data = parser.marks([table(['T1','T2','T3','Q1','Q2','Lab','Other','CIE','Attendance','Eligible'],
    ['0/20','22.5 / 30','-','NA','4/5','7/10','Pending','41/50','90%','Yes'])]);
  assert.equal(data.final[0],41);
  assert.equal(data.marks[0][2],0);
  assert.equal(data.marks[2][1],'UNAVAILABLE');
  assert.equal(data.marks[3][1],'INAPPLICABLE');
  assert.throws(()=>parser.marks([table(['T1','CIE','Attendance'],['20/10','34/40','82%'])]));
});
test('semester estimate leaves breaks unselected',()=>{
  const sample='1MS'+'24'+'ZZ'+'000';
  for (const [year,month,day,value] of [[2026,11,1,5],[2027,0,15,6],[2027,0,7,0],[2026,6,1,0]])
    assert.equal(parser.suggestedSemester(sample,new Date(year,month,day)),value);
});
test('encrypted handoff hides the record and decrypts only with matching key', async()=>{
  const s=webcrypto.subtle;
  const ec={name:'ECDH',namedCurve:'P-256'};
  const pair=await s.generateKey(ec,false,['deriveBits']);
  const receiverKey=Buffer.from(await s.exportKey('spki',pair.publicKey)).toString('base64');
  const seal=runInNewContext(source('seal')+';seal',{crypto:webcrypto,receiverKey,atob,btoa,TextEncoder,CompressionStream,Blob,Response});
  const record={courses:Array.from({length:10},()=>({code:'LAB101',sample:'x'.repeat(8000)}))};
  const envelope=await seal(record);
  assert.ok(!envelope.includes('LAB101'));
  const [ephemeral,iv,cipher]=envelope.split('.').slice(1).map(s=>Buffer.from(s,'base64'));
  const pub=await s.importKey('spki',ephemeral,ec,false,[]);
  const bits=await s.deriveBits({name:'ECDH',public:pub},pair.privateKey,256);
  const key=await s.importKey('raw',await s.digest('SHA-256',bits),'AES-GCM',false,['decrypt']);
  const clear=await s.decrypt({name:'AES-GCM',iv},key,cipher);
  assert.ok(envelope.endsWith('.end'));
  assert.ok(envelope.length<2048);
  const {gunzipSync}=await import('node:zlib');
  assert.equal(gunzipSync(clear).toString(),JSON.stringify(record));
});

test('one tap stops at a denial without fetching CIE or sending anything',async()=>{
  const origin='https://parents.msrit.edu';
  const controls=new Map(),requests=[];
  const window={};
  window.top=window;
  const node=()=>({style:{},append(){},add(){},selectedIndex:0,attachShadow:()=>({append(){}})});
  const document={body:{...node(),textContent:''},querySelector:()=>null,querySelectorAll:()=>[{querySelector:()=>null}],
    createElement(tag){
      const el=node();
      if(tag==='button') Object.defineProperty(el,'textContent',{set(label){controls.set(label,el);}});
      return el;
    }};
  const CourseParser={dashboard:()=>[{code:'LAB101',name:'Fictional',percent:85,
    links:[{href:origin+'/attendance'},{href:origin+'/marks'}]}]};
  const fetch=async(url,opts)=>{
    requests.push([url.pathname,opts.method,opts.redirect,opts.credentials]);
    return {ok:false,status:403};
  };
  await runInNewContext(source('pilot'),{document,location:{origin},window,CourseParser,fetch,
    Option:class {},URL,AbortSignal,AbortController});
  assert.equal(requests.length,0);
  const read=controls.get('Read course');
  read.onclick({isTrusted:false});
  assert.equal(requests.length,0);
  read.onclick({isTrusted:true});
  await new Promise(resolve=>setImmediate(resolve));
  read.onclick({isTrusted:true});
  assert.deepEqual(requests,[['/attendance','GET','error','same-origin']]);
  assert.ok(controls.get('Share with MSRITian').hidden);
});

async function semesterRun({failAt, cancelAt, incomplete, selfTestFailure}={}) {
  const origin='https://parents.msrit.edu';
  const controls=new Map(), requests=[], envelopes=[];
  const window={}; window.top=window;
  const node=()=>({style:{},append(){},add(){},selectedIndex:0,attachShadow:()=>({append(){}})});
  const document={body:{...node(),textContent:''},querySelector:()=>null,querySelectorAll:()=>[{querySelector:()=>null}],
    createElement(tag){
      const el=node();
      if(tag==='button') Object.defineProperty(el,'textContent',{set(label){controls.set(label,el);}});
      return el;
    }};
  const CourseParser={dashboard:(_,skip)=>{
    if(incomplete)skip();
    return ['LAB101','LAB102'].map(code=>({code,name:'Sample',percent:85,
      links:[{href:origin+'/'+code+'/attendance'},{href:origin+'/'+code+'/marks'}]}));
  },attendance:()=>[],marks:()=>({marks:[],final:[null,null]})};
  const fetch=async url=>{
    requests.push(url.pathname);
    if(requests.length===cancelAt)controls.get('Close').onclick({isTrusted:true});
    return {ok:requests.length!==failAt,headers:{get:()=>'text/html'},text:async()=>''};
  };
  class DOMParser {parseFromString(){return document;}}
  await runInNewContext(source('pilot'),{document,location:{origin},window,CourseParser,fetch,DOMParser,
    Option:class {},URL,AbortSignal,AbortController,setTimeout:(fn,ms)=>{ if(ms<1000)fn(); },suggestedSemester:()=>3,
    seal:async record=>{if(record.sample){
      assert.equal(record.sample.length,65536);
      if(selfTestFailure)throw new RangeError();
      return;
    } envelopes.push(record);return 'encrypted';}});
  const all=controls.get('Sync all (2)');
  if(!all.hidden)all.onclick({isTrusted:true});
  await new Promise(resolve=>setImmediate(resolve));
  return {requests,envelopes,hidden:controls.get('Share with MSRITian').hidden};
}

test('semester reads sequentially and offers one complete encrypted share',async()=>{
  const {requests,envelopes,hidden}=await semesterRun();
  assert.deepEqual(requests,['/LAB101/attendance','/LAB101/marks','/LAB102/attendance','/LAB102/marks']);
  assert.equal(envelopes.length,1);
  assert.equal(envelopes[0].courses.length,2);
  assert.equal(envelopes[0].expected,2);
  assert.equal(hidden,false);
});
test('semester does not share after interruption, rejection or skipped dashboard rows',async()=>{
  for (const [options,n] of [[{failAt:3},3],[{cancelAt:1},1],[{incomplete:true},0],[{selfTestFailure:true},0]]) {
    const {requests,envelopes,hidden}=await semesterRun(options);
    assert.equal(requests.length,n);
    assert.equal(envelopes.length,0);
    assert.equal(hidden,true);
  }
});
