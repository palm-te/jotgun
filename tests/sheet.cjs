const fs=require('node:fs'),vm=require('node:vm'),assert=require('node:assert/strict');
const ctx=vm.createContext({Utilities:{getUuid:()=>require('node:crypto').randomUUID()}});
vm.runInContext(fs.readFileSync('backend/Code.gs','utf8'),ctx);
const rows=[['','2026-10-06','expense','กาแฟ',80,'A','HALF','อาหาร','','active','','เงินสด','','']];
const sheet={getLastRow:()=>rows.length+1,getRange:(i,j)=>({getValues:()=>rows.map(r=>r.slice()),setValue:v=>rows[i-2][j-1]=v,setValues:([v])=>rows[i-2]=v})};
const direct=ctx.read(sheet).list[0];
assert.equal(rows[0][13],'Sheet');
assert.ok(rows[0][0]);
assert.ok(ctx.save(sheet,ctx.read(sheet),{...direct,source:'App',amount:'120'},direct.version).ok);
assert.equal(rows[0][13],'Sheet');
assert.equal(ctx.save(sheet,ctx.read(sheet),direct,direct.version).conflict,true);
for(const source of ['Slip','App']){
 const row={...direct,source,id:'demo-000'+rows.length,payment_method:'โอนเงิน',bank:'SCB'};
 const index=rows.length;
 assert.ok(ctx.save(sheet,ctx.read(sheet),row,'').ok);
 assert.deepEqual(Array.from(rows[index].slice(11)),['โอนเงิน','SCB',source]);
 assert.ok(ctx.save(sheet,ctx.read(sheet),row,'').ok);
 assert.equal(rows.length,index+1);
 const current=ctx.read(sheet).list[index];
 assert.ok(ctx.save(sheet,ctx.read(sheet),{...current,bank:'KBank',source:'App'},current.version).ok);
 assert.equal(rows[index][13],source);
 assert.equal(rows[index][12],'KBank');
}
console.log('Direct entry, edits, original source, stale writes and retries passed');
