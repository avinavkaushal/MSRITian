import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {test} from 'node:test';
import {runInNewContext} from 'node:vm';

const script = readFileSync(new URL('extension/share.js', import.meta.url), 'utf8');
const site = 'http://127.0.0.1:8766/';
const assets = new URL('../../app/src/main/assets/sync_demo/', import.meta.url);
const read = file => readFileSync(new URL(file,assets),'utf8');

// Minimal DOM adapter for the controlled XHTML fixtures. Firefox tests cover the real DOM.
class DOMParser {
  parseFromString(text) {
    const body = {dataset:{profile:'demo',code:text.match(/data-code="(.*?)"/)[1]}};
    const tables = {};
    for (const [,id,content] of text.matchAll(/<table id="(.*?)">([\s\S]*?)<\/table>/g)) {
      tables['#'+id] = {rows:Array.from(content.matchAll(/<tr(.*?)>(.*?)<\/tr>/g), ([,attr,inner]) => ({
        cells:Array.from(inner.matchAll(/<td>(.*?)<\/td>/g), ([,textContent]) => ({textContent})),
        getAttribute: () => attr.match(/key="(.*?)"/)[1]
      }))};
    }
    return {body,querySelector: key => tables[key]};
  }
}

function render({url=site+'courses.html',fail}={}) {
  const sent=[], requests=[];
  const box = {querySelector(){},replaceChildren(original, revision, status, send){
    Object.assign(this,{original,revision,status,send});
  }};
  const rows=Array.from(read('dashboard.xhtml').matchAll(/<tr data-code="(.*?)".*?<td>(.*?)<\/td>(.*?)<\/tr>/g),
    ([,code,textContent,links]) => ({dataset:{code},cells:[{}, {textContent}],
      querySelector: selector => links.includes(selector.slice(2,-1))}));
  const document={getElementById:()=>box,createElement:()=>({}),querySelectorAll:()=>rows};
  const fetch=async (path,options)=>{
    requests.push(path);
    assert.equal(options.redirect,'error');
    assert.equal(options.credentials,'omit');
    assert.ok(path.startsWith(site));
    const file=path.slice(site.length);
    if (requests.length===fail) throw Error();
    return {ok:true,text:()=>file==='revision.xhtml' ?
      read('updated-CS301-marks.xhtml').replace('<td>27</td>','<td>28.5</td>') : read(file)};
  };
  const navigator={share:async ({text})=>sent.push(text)};
  runInNewContext(script,{document,navigator,location:new URL(url),fetch,DOMParser,AbortSignal});
  return {box,sent,requests};
}

test('six linked pages and a separate user action for each share', async()=>{
  const {box,sent,requests}=render();
  await box.original.onclick();
  assert.equal(requests.length,6);
  assert.equal(sent.length,0);
  await box.send.onclick();
  assert.ok(sent[0].includes('t2;PENDING;-;30;-'));
  assert.ok(sent[0].includes('check1;PUBLISHED;0;10;-'));
  await box.revision.onclick();
  await box.send.onclick();
  assert.ok(sent[1].includes('t2;PUBLISHED;28.5;30;-'));
  assert.ok(sent[1].endsWith('HS303;-;-;-;0;-;-'));
});
test('interruption invalidates a previously prepared share',async()=>{
  const {box,sent}=render({fail:10});
  await box.original.onclick();
  await box.revision.onclick();
  await box.send.onclick();
  assert.ok(box.send.hidden);
  assert.equal(sent.length,0);
});
test('wrong origin, port or path cannot read fixture pages',()=>{
  for(const url of ['https://example.invalid/courses.html',site+'other.html',site.replace('8766','8767')+'courses.html']){
    assert.equal(render({url}).box.original,undefined);
  }
});
