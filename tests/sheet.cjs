const fs=require('node:fs'),vm=require('node:vm'),assert=require('node:assert/strict');
const ctx=vm.createContext({Utilities:{getUuid:()=>require('node:crypto').randomUUID()}});
vm.runInContext(fs.readFileSync('backend/Code.gs','utf8'),ctx);
const names=['ปาล์ม','เมย์','ฝน','โอ๊ต','อาร์ต'];
const rows=[['','2026-10-06','expense','กาแฟ',80,'ปาล์ม','ปาล์ม,เมย์','อาหาร','','active','','เงินสด','','']];
const sheet={getLastRow:()=>rows.length+1,getRange:(i,j)=>({getValues:()=>rows.map(r=>r.slice()),setValue:v=>rows[i-2][j-1]=v,setValues:([v])=>rows[i-2]=v})};
const direct=ctx.read(sheet,names).list[0];
assert.equal(rows[0][13],'Sheet');
assert.ok(rows[0][0]);
assert.ok(ctx.save(sheet,ctx.read(sheet,names),{...direct,source:'App',amount:'120'},direct.version).ok);
assert.equal(rows[0][13],'Sheet');
assert.equal(ctx.save(sheet,ctx.read(sheet,names),direct,direct.version).conflict,true);
for(const source of ['Slip','App']){
 const row={...direct,source,id:'demo-000'+rows.length,payment_method:'โอนเงิน',bank:'SCB'};
 const index=rows.length;
 assert.ok(ctx.save(sheet,ctx.read(sheet,names),row,'').ok);
 assert.deepEqual(Array.from(rows[index].slice(11)),['โอนเงิน','SCB',source]);
 assert.ok(ctx.save(sheet,ctx.read(sheet,names),row,'').ok);
 assert.equal(rows.length,index+1);
 const current=ctx.read(sheet,names).list[index];
 assert.ok(ctx.save(sheet,ctx.read(sheet,names),{...current,bank:'KBank',source:'App'},current.version).ok);
 assert.equal(rows[index][13],source);
 assert.equal(rows[index][12],'KBank');
}
console.log('Direct entry, edits, original source, stale writes and retries passed');
assert.equal(ctx.normalize({...direct,paid_by:'โอ๊ต',split:'ฝน,อาร์ต'},names).split,'ฝน,อาร์ต');
assert.throws(()=>ctx.normalize({...direct,split:'เมย์,เมย์'},names));
assert.throws(()=>ctx.normalize({...direct,split:'ปาล์ม',type:'settlement'},names));
let storage={},sent=[],shared=[];
ctx.PropertiesService={getScriptProperties:()=>({setProperty:(k,v)=>storage[k]=v,getProperty:k=>storage[k],deleteProperty:k=>delete storage[k]})};
ctx.MailApp={getRemainingDailyQuota:()=>5,sendEmail:(...args)=>sent.push(args)};
ctx.ScriptApp={getService:()=>({getUrl:()=>'https://script.google.com/macros/s/demo/exec'})};
ctx.showMembers=()=>{};
const ss={getUrl:()=>'https://docs.google.com/example',addEditor:email=>shared.push(email)};
const list=[{name:'ปาล์ม',email:'owner@gmail.com'}];
for(let i=1;i<5;i++)ctx.invite(ss,list,{name:names[i],email:'person'+i+'@gmail.com'});
assert.equal(shared.length,4);assert.equal(sent.length,4);
assert.throws(()=>ctx.invite(ss,list,{name:'คนที่หก',email:'six@gmail.com'}));
assert.throws(()=>ctx.invite(ss,list,{name:'คนอื่น',email:'person1@gmail.com'}));
assert.equal(shared.length,4);
const code=sent[0][2].match(/join=([a-f0-9-]+)/)[1];
const auth=ctx.exchange(list,code);assert.equal(auth.member,'เมย์');
assert.throws(()=>ctx.exchange(list,code));
const expired=JSON.parse(storage['INV_person2@gmail.com']);expired.expires=0;
storage['INV_person2@gmail.com']=JSON.stringify(expired);
assert.throws(()=>ctx.exchange(list,expired.code));
ctx.sheet=()=>({getParent:()=>({getId:()=>'example',getEditors:()=>[{getEmail:()=>'person1@gmail.com'}]})});
assert.throws(()=>ctx.handle({schema:4,token:auth.token,id:'example',action:'invite',email:'guest@gmail.com',name:'guest'}));
console.log('Names, cap, Gmail grants, replay, expiry and non-owner denial passed');
let cells=[['เมย์','เมย์,ปาล์ม'],['ฝน','เมย์']];
const fake={getLastRow:()=>3,getParent:()=>ss,getRange:()=>({
 getValues:()=>cells,getFormulas:()=>[['',''],['','']],clearDataValidations(){},setValues:values=>cells=values
})};
ctx.rename(fake,list,{previous:'เมย์',name:'มะลิ'});
assert.deepEqual(cells,[['มะลิ','มะลิ,ปาล์ม'],['ฝน','มะลิ']]);
assert.throws(()=>ctx.rename(fake,list,{previous:'มะลิ',name:'ฝน'}));
console.log('Renames update payers, shares and recipients without duplicate names');
const transfer={...direct,source:'App',id:'own-1000',type:'transfer',paid_by:'เมย์',split:'เมย์',amount:'1000.00'};
assert.ok(ctx.save(sheet,ctx.read(sheet,names),transfer,'').ok);
assert.equal(ctx.read(sheet,names).list.at(-1).type,'transfer');
for(const split of ['','ฝน','เมย์,ฝน'])assert.throws(()=>ctx.normalize({...transfer,split},names));
assert.throws(()=>ctx.normalize({...transfer,type:'settlement'},names));
console.log('Transfers round-trip and reject multiple or different recipients');
const memberRequest={schema:4,token:auth.token,id:'example',action:'categories',base:[],categories:['อาหาร','บ้าน']};
const parent=ctx.sheet().getParent();
ctx.sheet=()=>({...sheet,getParent:()=>parent});
storage['SESSION_owner@gmail.com']='ownerToken';
const ownerRequest={...memberRequest,token:'ownerToken',action:'list'};
assert.equal(ctx.handle(ownerRequest).categories.length,0);
assert.ok(ctx.handle(memberRequest).ok);
assert.equal(ctx.handle(ownerRequest).categories.join(','),'อาหาร,บ้าน');
assert.ok(ctx.handle({...ownerRequest,action:'categories',categories:['รถ']}).conflict);
for(const categories of [[],[' '],['a','a'],['a\nb'],['a'.repeat(61)],Array.from({length:41},(_,i)=>String(i))])
 assert.ok(ctx.handle({...memberRequest,categories}).invalid);
assert.throws(()=>ctx.handle({...memberRequest,id:'wrong'}));
assert.throws(()=>ctx.handle({...memberRequest,token:'wrong'}));
assert.ok(ctx.handle({...ownerRequest,action:'categories',base:memberRequest.categories,categories:['รถ']}).ok);
assert.equal(ctx.handle({...memberRequest,action:'list'}).categories.join(','),'รถ');
// Both devices start with the same snapshot. A stale save must return the
// current list so an add-only client can retry with that exact base.
for(const [first,second] of [[memberRequest,ownerRequest],[ownerRequest,memberRequest]]){
 const read=user=>ctx.handle({...user,action:'list'}).categories;
 const update=(user,base,categories)=>ctx.handle({...user,action:'categories',base,categories});
 const base=read(first);
 const a='หมวด'+base.length, b=a+'ใหม่';
 assert.ok(update(first,base,[...base,a]).ok);
 const stale=update(second,base,[...base,b]);
 assert.ok(stale.conflict);
 assert.equal(stale.categories.at(-1),a);
 assert.ok(update(second,stale.categories,[...stale.categories,b]).ok);
 for(const user of [first,second])assert.deepEqual([...read(user)],[...base,a,b]);
}
console.log('Owner and member converge after simultaneous additions in either order');
parent.getEditors=()=>[];
assert.throws(()=>ctx.handle(memberRequest));
console.log('Shared categories, stale edits, access and validation passed');
