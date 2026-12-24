// Standalone Apps Script, owner-only script project.
const keys='id date type description amount paid_by split category note status updated_at payment_method bank source'.split(' ');
const choices={type:['expense','settlement'],paid_by:['A','B'],split:['A','B','HALF'],status:['active','void'],payment_method:['เงินสด','โอนเงิน','บัตรเครดิต','บัตรเดบิต','กระเป๋าเงินดิจิทัล','อื่น ๆ'],bank:['KBank','SCB','KTB','BBL','BAY','ttb','GSB','BAAC','UOB','CIMB Thai','KKP','อื่น ๆ'],source:['Slip','App','Sheet']};
function check(v,msg){if(!v)throw Error(msg)}
function locked(fn){
 const lock=LockService.getScriptLock();lock.waitLock(20000);
 try{return fn()}finally{SpreadsheetApp.flush();lock.releaseLock()}
}
function sheet(){
 const id=PropertiesService.getScriptProperties().getProperty('SPREADSHEET_ID');
 const t=SpreadsheetApp.openById(id).getSheetByName('Transactions');
 check(t&&t.getRange(1,1,1,14).getValues()[0].join('|')===keys.join('|'),'ตรวจหัวตาราง A:N');
 return t
}
function setup(){
 const p=PropertiesService.getScriptProperties(),t=sheet();
 if(t.getMaxRows()<501)t.insertRowsAfter(t.getMaxRows(),501-t.getMaxRows());
 t.getRange('B2:B501').setNumberFormat('@');
 for(const k in choices)t.getRange(2,keys.indexOf(k)+1,500,1).setDataValidation(
 SpreadsheetApp.newDataValidation().requireValueInList(choices[k],true).setAllowInvalid(false).build());
 for(const name of ['TOKEN_A','TOKEN_B'])if(!p.getProperty(name))p.setProperty(name,Utilities.getUuid()+Utilities.getUuid());
 if(!ScriptApp.getProjectTriggers().some(x=>x.getHandlerFunction()==='edited'))
 ScriptApp.newTrigger('edited').forSpreadsheet(t.getParent()).onEdit().create();
 locked(()=>read(t));
}
function edited(e){
 const t=e.range.getSheet();
 if(t.getName()==='Transactions'&&t.getParent().getId()===sheet().getParent().getId())locked(()=>read(t))
}
function normalize(obj){
 const r={};for(const k of keys)r[k]=String(obj[k]??'').trim();
 r.status=r.status||'active';
 for(const k in choices)if(r[k]||['type','paid_by','source'].includes(k))check(choices[k].includes(r[k]),k);
 check(r.type==='settlement'||r.split,'split');
 if(r.type==='settlement')r.split='';
 check(/^[\w-]{8,100}$/.test(r.id)&&r.description&&r.description.length<=200&&r.note.length<=2000&&r.category.length<=60,'ข้อมูลไม่ครบ');
 check(/^\d{4}-\d\d-\d\d$/.test(r.date)&&Number.isFinite(Date.parse(r.date))&&new Date(r.date).toISOString().slice(0,10)===r.date,'date');
 check(/^\d+(\.\d{1,2})?$/.test(r.amount)&&+r.amount>0&&+r.amount<1e9,'amount');
 r.amount=Number(r.amount).toFixed(2);
 r.version=JSON.stringify(keys.filter(k=>k!=='updated_at').map(k=>r[k]));
 return r
}
function read(t){
 const list=[],bad=[],ids=new Map();
 const rows=t.getLastRow()<2?[]:t.getRange(2,1,t.getLastRow()-1,14).getValues();
 for(const a of rows){const id=String(a[0]).trim();if(id)ids.set(id,(ids.get(id)||0)+1)}
 rows.forEach((a,i)=>{
  if(a.every(x=>x===''))return;
  const row=i+2;
  if(a[1] instanceof Date)a[1]=Utilities.formatDate(a[1],t.getParent().getSpreadsheetTimeZone(),'yyyy-MM-dd');
  if(!a[13]&&a.slice(1,10).some(x=>x!=='')){a[13]='Sheet';t.getRange(row,14).setValue('Sheet')}
  try{
   const obj=Object.fromEntries(keys.map((k,j)=>[k,a[j]]));
   obj.id=obj.id||Utilities.getUuid();
   const r=normalize(obj);
   check(!(ids.get(r.id)>1),'id ซ้ำ');
   if(!a[0]){t.getRange(row,1).setValue(r.id);ids.set(r.id,1)}
   list.push({...r,row})
  }catch(err){bad.push(row)}
 });
 return {list,bad,ids}
}
function save(t,data,obj,base){
 const old=data.list.find(x=>x.id===obj.id);
 if(!old&&(base||data.ids.has(obj.id)))return {error:'ตรวจสอบรายการในชีต',conflict:true};
 const r=normalize({...obj,source:old?old.source:obj.source});
 if(old&&old.version===r.version)return {ok:true};
 if(old&&old.version!==base)return {error:'รายการถูกแก้ในชีต',conflict:true};
 check(old||['Slip','App'].includes(r.source),'source');
 r.updated_at=new Date().toISOString();
 const line=old?old.row:t.getLastRow()+1;
 check(line<=501,'เกิน 500 รายการ กรุณาขยายสูตรก่อน');
 const values=keys.map(k=>k==='amount'?Number(r[k]):/^[=+@'-]/.test(r[k])?"'"+r[k]:r[k]);
 t.getRange(line,1,1,14).setValues([values]);return {ok:true}
}
function doPost(e){
 let out;
 try{
  const q=JSON.parse(e.postData.contents),p=PropertiesService.getScriptProperties();
  const member=['A','B'].find(m=>q.token&&p.getProperty('TOKEN_'+m)===q.token);
  check(member&&member===q.member,'ตรวจรหัสสมาชิก');
  out=locked(()=>{
   const t=sheet(),data=read(t),id=t.getParent().getId();
   if(q.action==='list')return {ok:true,id,records:data.list,bad:data.bad};
   check(q.action==='save'&&q.id===id,'ตรวจไฟล์ปลายทาง');
   return save(t,data,q.record,q.base)
  })
 }catch(err){out={error:'ตรวจการเชื่อมต่อ รหัสสมาชิก ข้อมูล และขนาดตาราง'}}
 return ContentService.createTextOutput(JSON.stringify(out)).setMimeType(ContentService.MimeType.JSON)
}
