import {readFileSync} from 'node:fs';
import test from 'node:test';
import assert from 'node:assert/strict';
import {runInNewContext} from 'node:vm';

const script = readFileSync(new URL('layout/layout.js',import.meta.url),'utf8');
function render(text = '',origin='https://parents.msrit.edu') {
  let control, output;
  const window = {};
  window.top = window;
  const root = {append(o,c){ output=o; control=c; }};
  const table = {querySelector:()=>null,rows:[
    {cells:['Subject code','Course','Attendance','CIE']},
    {cells:['LAB101','Fictional Title','83.75%','12/20']}
  ].map(({cells})=>({cells:cells.map((textContent,i)=>({
    textContent, hasAttribute:()=>false,
    querySelector:sel=>sel==='a' && i===2 ? {getAttribute:()=>'/fictional'} : null
  }))}))};
  const document = {
    body:{innerText:text,append(){}},querySelector:()=>null,
    querySelectorAll:()=>[table],
    createElement:()=>({style:{},attachShadow:()=>root,remove(){}})
  };
  runInNewContext(script,{window,document,location:{origin}});
  return {output,control};
}
test('only layout tokens appear on an explicit tap',()=>{
  const {output,control}=render();
  control.onclick({isTrusted:false});
  assert.equal(output.textContent,undefined);
  control.onclick({isTrusted:true});
  assert.equal(output.textContent,'Layout only · + link · * control\ncode course att+ cie\nid text pct+ ratio');
});
test('no UI on login, blocked or unrelated pages',()=>{
  for (const text of ['Date of birth','CAPTCHA','Verification code','Session expired','Access denied','Too many requests'])
    assert.equal(render(text).control,undefined);
  assert.equal(render('', 'https://example.invalid').control,undefined);
});
