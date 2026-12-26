// Standalone Apps Script, owner-only script project.
const keys='id date type description amount paid_by split category note status updated_at payment_method bank source'.split(' ');
const choices={type:['expense','settlement','transfer'],status:['active','void'],payment_method:['เงินสด','โอนเงิน','บัตรเครดิต','บัตรเดบิต','กระเป๋าเงินดิจิทัล','อื่น ๆ'],bank:['KBank','SCB','KTB','BBL','BAY','ttb','GSB','BAAC','UOB','CIMB Thai','KKP','อื่น ๆ'],source:['Slip','App','Sheet']};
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
function edited(e){
 const t=e.range.getSheet();
 if(t.getName()==='Transactions'&&t.getParent().getId()===sheet().getParent().getId())locked(()=>read(t))
}
function normalize(obj,names){
 const r={};for(const k of keys)r[k]=String(obj[k]??'').trim();
 r.status=r.status||'active';
 for(const k in choices)if(r[k]||['type','paid_by','source'].includes(k))check(choices[k].includes(r[k]),k);
 check(names.includes(r.paid_by),'ผู้จ่าย');
 const parts=r.split.split(',').map(x=>x.trim());
 check(parts.every(n=>names.includes(n))&&new Set(parts).size===parts.length,'ผู้ร่วม');
 r.split=parts.join(',');
 if(r.type==='transfer'){
  check(r.split===r.paid_by,'Transfer ต้องเป็นบัญชีของสมาชิกคนเดียวกัน');
 }
 if(r.type==='settlement'){
  check(parts.length===1&&r.paid_by!==r.split,'ผู้รับเงินคืน');
 }
  check(/^[\w-]{8,100}$/.test(r.id)&&r.description&&r.description.length<=200&&r.note.length<=2000&&r.category.length<=60,'ข้อมูลไม่ครบ');
 check(/^\d{4}-\d\d-\d\d$/.test(r.date)&&Number.isFinite(Date.parse(r.date))&&new Date(r.date).toISOString().slice(0,10)===r.date,'date');
 check(/^\d+(\.\d{1,2})?$/.test(r.amount)&&+r.amount>0&&+r.amount<1e9,'amount');
 r.amount=Number(r.amount).toFixed(2);
 r.version=JSON.stringify(keys.filter(k=>k!=='updated_at').map(k=>r[k]));
 return r
}
function read(t,names=members().map(x=>x.name)){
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
   const r=normalize(obj,names);
   check(!(ids.get(r.id)>1),'id ซ้ำ');
   if(!a[0]){t.getRange(row,1).setValue(r.id);ids.set(r.id,1)}
   list.push({...r,row})
  }catch(err){bad.push(row)}
 });
 return {list,bad,ids,names}
}
function save(t,data,obj,base){
 const old=data.list.find(x=>x.id===obj.id);
 if(!old&&(base||data.ids.has(obj.id)))return {error:'ตรวจสอบรายการในชีต',conflict:true};
 const r=normalize({...obj,source:old?old.source:obj.source},data.names);
 if(old&&old.version===r.version)return {ok:true};
 if(old&&old.version!==base)return {error:'รายการถูกแก้ในชีต',conflict:true};
 check(old||['Slip','App'].includes(r.source),'source');
 r.updated_at=new Date().toISOString();
 const line=old?old.row:t.getLastRow()+1;
 check(line<=501,'เกิน 500 รายการ กรุณาขยายสูตรก่อน');
 const values=keys.map(k=>k==='amount'?Number(r[k]):/^[=+@'-]/.test(r[k])?"'"+r[k]:r[k]);
 t.getRange(line,1,1,14).setValues([values]);return {ok:true}
}

// Only the standalone script owner can edit credentials or invite users.
function props(){return PropertiesService.getScriptProperties()}
function members(){return JSON.parse(props().getProperty('GROUP')||'[]')}
function randomKey(){return Utilities.getUuid()+Utilities.getUuid()}
function emailOf(s){
 const email=String(s||'').trim().toLowerCase();
 check(/^[a-z0-9][a-z0-9._+-]*@gmail\.com$/.test(email),'กรอก Gmail ให้ถูกต้อง');
 return email
}
function validName(value){
 const name=String(value||'').trim();
 check(/^[\p{L}\p{M}][\p{L}\p{M}\p{N} ._-]{0,29}$/u.test(name),'ใช้ชื่อที่ขึ้นต้นด้วยตัวอักษร ไม่เกิน 30 ตัว');
 return name
}
function checkUnique(list,name,email){
 check(list.length<5,'ครบ 5 คนแล้ว');
 check(!list.some(x=>x.name.toLowerCase()===name.toLowerCase()||x.email===email),'ชื่อหรืออีเมลซ้ำ')
}
function showMembers(ss,list){
 const m=ss.getSheetByName('Members')||ss.insertSheet('Members');
 m.getRange('A1:A6').setValues([['ชื่อสมาชิก'],...Array.from({length:5},(_,i)=>[list[i]?.name||''])]);
 const names=list.map(x=>x.name),splits=[];
 for(let mask=1;mask<(1<<names.length);mask++)splits.push(names.filter((_,i)=>mask&(1<<i)).join(','));
 const t=ss.getSheetByName('Transactions');
 for(const [key,options] of Object.entries({...choices,paid_by:names,split:splits})){
  t.getRange(2,keys.indexOf(key)+1,500,1).setDataValidation(
    SpreadsheetApp.newDataValidation().requireValueInList(options,true).setAllowInvalid(false).build())
 }
}
function deliver(user,ss){
 const url=webAppUrl();
 check(url&&url.endsWith('/exec'),'Deploy Web app ก่อน');
 const code=randomKey();
 props().setProperty('INV_'+user.email,JSON.stringify({code,expires:Date.now()+86400000}));
 MailApp.sendEmail(user.email,'เข้าร่วมกลุ่ม จดกัน (JotGun)','เปิดลิงก์บน Android หลังติดตั้งแอป ห้ามส่งต่อ ใช้ครั้งเดียวภายใน 24 ชั่วโมง\n'+url+'?join='+code+'\n\nเปิด Google Sheets ด้วยบัญชีที่ได้รับเชิญ\n'+ss.getUrl());
}
function setup(){
 const p=props(),t=sheet(),ss=t.getParent(),owner=Session.getEffectiveUser().getEmail().toLowerCase();
 check(owner&&ss.getOwner().getEmail().toLowerCase()===owner,'ใช้บัญชีเจ้าของชีต');
 const name=validName(p.getProperty('OWNER_NAME'));
 DriveApp.getFileById(ss.getId()).setShareableByEditors(false);
 if(t.getMaxRows()<501)t.insertRowsAfter(t.getMaxRows(),501-t.getMaxRows());
 t.getRange('B2:B501').setNumberFormat('@');
 if(!members().length)p.setProperty('GROUP',JSON.stringify([{name,email:owner}]));
 check(members()[0].email===owner,'ตรวจเจ้าของเดิม');
 if(!ScriptApp.getProjectTriggers().some(x=>x.getHandlerFunction()==='edited'))
 ScriptApp.newTrigger('edited').forSpreadsheet(ss).onEdit().create();
 showMembers(ss,members());
 deliver(members()[0],ss);
}
function invite(ss,list,request){
 const email=emailOf(request.email),name=validName(request.name);
 check(MailApp.getRemainingDailyQuota()>0,'โควตาอีเมลเต็ม');
 let user=list.find(x=>x.email===email);
 if(!user){
  checkUnique(list,name,email);
  user={email,name};
  ss.addEditor(email);
  list.push(user);
  props().setProperty('GROUP',JSON.stringify(list));
 }else{
  check(user.name===name&&user!==list[0],'ตรวจข้อมูลเดิม');
  ss.addEditor(email);
 }
 showMembers(ss,list);
 deliver(user,ss);
 return {ok:true}
}
function rename(t,list,q){
 const next=validName(q.name),who=list.find(x=>x.name===q.previous);
 check(who&&!list.some(x=>x!==who&&x.name.toLowerCase()===next.toLowerCase()),'ชื่อซ้ำหรือไม่พบสมาชิก');
 const count=t.getLastRow()-1;
 if(count>0){
  const range=t.getRange(2,6,count,2);
  const rows=range.getValues().map(row=>row.map(value=>String(value).split(',').map(n=>n.trim()===q.previous?next:n).join(',')));
  check(!range.getFormulas().flat().some(Boolean)&&!rows.flat().some(v=>v.startsWith('=')),'ตรวจคอลัมน์ชื่อ');
  range.clearDataValidations();
  range.setValues(rows)
 }
 who.name=next;
 props().setProperty('GROUP',JSON.stringify(list));
 showMembers(t.getParent(),list);
 return {ok:true}
}
function exchange(list,code){
 const p=props();
 check(typeof code==='string'&&code.length===72,'ลิงก์ไม่ถูกต้อง');
 for(const user of list){
  const key='INV_'+user.email,invite=JSON.parse(p.getProperty(key)||'null');
  if(invite&&invite.code===code&&invite.expires>Date.now()){
   const token=randomKey();
   p.deleteProperty(key);p.setProperty('SESSION_'+user.email,token);
   return {ok:true,token,member:user.name}
  }
 }
 throw Error('หมดอายุ')
}
function saveCategories(p,key,q){
 const current=JSON.parse(p.getProperty(key)||'[]');
 const names=q.categories;
 if(!Array.isArray(names)||!names.length||names.length>40||
    names.some(n=>typeof n!=='string'||!n||n!==n.trim()||n.length>60||/[\x00-\x1f]/.test(n))||
    new Set(names).size!==names.length)return {invalid:true};
 if(JSON.stringify(current)!==JSON.stringify(q.base))return {conflict:true,categories:current};
 p.setProperty(key,JSON.stringify(names));
 return {ok:true,categories:names}
}
function handle(q){
 check(q.schema===4,'อัปเดตแอป');
 const list=members(),p=props();
 if(q.action==='join')return exchange(list,q.code);
 const user=list.find(x=>q.token&&p.getProperty('SESSION_'+x.email)===q.token);
 check(user,'ตรวจสิทธิ์');
 const t=sheet(),ss=t.getParent(),id=ss.getId(),owner=user===list[0];
 if(!owner)check(ss.getEditors().some(x=>x.getEmail().toLowerCase()===user.email),'ไม่มีสิทธิ์แก้ไข');
 const categoryKey='CATEGORIES_'+id;
 if(q.action==='list'){
  const data=read(t,list.map(x=>x.name));
  return {ok:true,id,owner,categories:JSON.parse(p.getProperty(categoryKey)||'[]'),member:user.name,names:data.names,records:q.supportsTransfer?data.list:data.list.filter(r=>r.type!=='transfer'),bad:data.bad}
 }
 check(q.id===id,'ตรวจไฟล์ปลายทาง');
 if(q.action==='categories')return saveCategories(p,categoryKey,q);
 if(q.action==='save')return save(t,read(t),q.record,q.base);
 check(owner,'เฉพาะเจ้าของ');
 if(q.action==='invite')return invite(ss,list,q);
 if(q.action==='rename')return rename(t,list,q);
 throw Error('ไม่พบคำสั่ง')
}
function doPost(e){
 let out;
 try{const q=JSON.parse(e.postData.contents);out=locked(()=>handle(q))}
 catch(err){out={error:'ตรวจสิทธิ์ ชื่อสมาชิก หรือข้อมูลในชีต'}}
 return ContentService.createTextOutput(JSON.stringify(out)).setMimeType(ContentService.MimeType.JSON)
}
function doGet(e){
 const code=String(e.parameter.join||''),url=webAppUrl();
 if(!/^[a-f0-9-]{72}$/.test(code))return HtmlService.createHtmlOutput('ลิงก์ไม่ถูกต้อง');
 const id=url.split('/').slice(-2)[0];
 check(/^[\w-]+$/.test(id),'ตรวจ URL');
 const link='intent://join/'+id+'/'+code+'#Intent;scheme=harngun;package=th.co.harngun;end';
 return HtmlService.createHtmlOutput('<meta name="referrer" content="no-referrer"><h2>จดกัน (JotGun)</h2><a target="_blank" href="'+link+'">เปิดแอปเพื่อเข้าร่วม</a><p>ถ้าเบราว์เซอร์ไม่เปิดแอป ให้คัดลอกลิงก์จากอีเมล ไปที่ ตั้งค่า → วางลิงก์เชิญ</p>').addMetaTag('viewport','width=device-width, initial-scale=1')
}

function webAppUrl(){
 const url=(props().getProperty('WEB_APP_URL')||ScriptApp.getService().getUrl()||'').trim();
 check(/^https:\/\/script[.]google[.]com\/macros\/s\/[A-Za-z0-9_-]+\/exec$/.test(url),'ตรวจ WEB_APP_URL ที่ลงท้าย /exec');
 return url
}

// Run once on an existing v3 sheet. Only the type dropdown and Calc formulas change.
function transferFormula(formula,row,validation){
 const type='Transactions!C'+row;
 const guard='IF('+type+'="transfer",';
 if(formula.startsWith('='+guard))return formula;
 check(formula.startsWith('='),'ตรวจสูตร Calc แถว '+row);
 if(!validation)return '='+guard+'0,'+formula.slice(1)+')';
 // Reuse the sheet's existing expense checks with a single matching recipient.
 const paid='Transactions!F'+row,recipient='Transactions!G'+row;
 const original=formula.slice(1);
 const expense=original.replaceAll(type+'="expense"','TRUE');
 check(expense!==original,'ตรวจรูปแบบ Calc ของ v3');
 return '='+guard+'IF(Transactions!J'+row+'="void","",IF(AND('+paid+'<>"",'+paid+'='+recipient+'),'+expense+',"ตรวจสอบ")),'+original+')';
}
function upgradeTransfer(){
 locked(()=>{
  const t=sheet(),calc=t.getParent().getSheetByName('Calc');
  check(calc&&calc.getMaxRows()>=501,'ต้องใช้ชีต v3');
  const a=calc.getRange('A2:A501'),net=calc.getRange('H2:L501');
  const checks=a.getFormulas().map(([f],i)=>[transferFormula(f,i+2,true)]);
  const balances=net.getFormulas().map((row,i)=>row.map(f=>transferFormula(f,i+2,false)));
  net.setFormulas(balances);
  a.setFormulas(checks);
  t.getRange('C2:C501').setDataValidation(SpreadsheetApp.newDataValidation()
    .requireValueInList(choices.type,true).setAllowInvalid(false).build());
 })
}
