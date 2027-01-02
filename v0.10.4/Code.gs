// Standalone or Personal Hub Apps Script, owner-only script project.
const keys='id date type description amount paid_by split category note status updated_at payment_method bank source'.split(' ');
const choices={type:['expense','income','settlement','transfer'],status:['active','void'],payment_method:['เงินสด','โอนเงิน','บัตรเครดิต','บัตรเดบิต','กระเป๋าเงินดิจิทัล','อื่น ๆ'],bank:['KBank','SCB','KTB','BBL','BAY','ttb','GSB','BAAC','UOB','CIMB Thai','KKP','อื่น ๆ'],source:['Slip','App','Sheet']};
const MAX_ROWS=5000;
function check(v,msg){if(!v)throw Error(msg)}
function locked(fn){
 const lock=LockService.getScriptLock();lock.waitLock(20000);
 try{return fn()}finally{SpreadsheetApp.flush();lock.releaseLock()}
}
function sheetById(id){
 const t=SpreadsheetApp.openById(id).getSheetByName('Transactions');
 check(t&&t.getRange(1,1,1,14).getValues()[0].join('|')===keys.join('|'),'ตรวจหัวตาราง A:N');
 return t
}
function sheet(){
 return sheetById(PropertiesService.getScriptProperties().getProperty('SPREADSHEET_ID'))
}
function edited(e){
 const t=e.range.getSheet();
 if(t.getName()!=='Transactions')return;
 const sid=t.getParent().getId();
 const g=hubGroups().find(x=>x.sheetId===sid);
 if(g){locked(()=>read(t,g.members.map(x=>x.name)));return}
 if(props().getProperty('SPREADSHEET_ID')===sid)locked(()=>read(t))
}
function parseSplit(splitStr,amountCents,names){
 const raw=String(splitStr||'').trim();
 check(raw,'ผู้ร่วม');
 const parts=raw.split(',').map(x=>x.trim()).filter(Boolean);
 check(parts.length>0,'ผู้ร่วม');
 if(raw.includes('=')){
  const seen=new Set(),entries=[];
  let sum=0;
  for(const p of parts){
   const eq=p.lastIndexOf('=');
   check(eq>0&&eq<p.length-1,'ผู้ร่วม');
   const name=p.slice(0,eq).trim(),amt=p.slice(eq+1).trim();
   check(names.includes(name)&&!seen.has(name),'ผู้ร่วม');
   check(/^\d+(\.\d{1,2})?$/.test(amt),'ยอดหารไม่ถูกต้อง');
   const c=Math.round(Number(amt)*100);
   check(c>0,'ยอดหารไม่ถูกต้อง');
   seen.add(name);
   sum+=c;
   entries.push({name,cents:c});
  }
  check(sum===amountCents,'ผลรวมยอดหารต้องเท่ากับยอดรวม');
  if(entries.length===1)return {canonical:entries[0].name,entries,isCustom:true};
  return {canonical:entries.map(e=>e.name+'='+(e.cents/100).toFixed(2)).join(','),entries,isCustom:true};
 }
 check(parts.every(n=>names.includes(n))&&new Set(parts).size===parts.length,'ผู้ร่วม');
 const each=Math.floor(amountCents/parts.length),rem=amountCents%parts.length;
 const entries=parts.map((name,i)=>({name,cents:each+(i<rem?1:0)}));
 return {canonical:parts.join(','),entries,isCustom:false};
}
function normalize(obj,names){
 const r={};for(const k of keys)r[k]=String(obj[k]??'').trim();
 r.status=r.status||'active';
 for(const k in choices)if(r[k]||['type','paid_by','source'].includes(k))check(choices[k].includes(r[k])||(k==='type'&&r[k]==='opening'),k);
 check(names.includes(r.paid_by),'ผู้จ่าย');
 check(/^[\w-]{8,100}$/.test(r.id)&&r.description&&r.description.length<=200&&r.note.length<=2000&&r.category.length<=60,'ข้อมูลไม่ครบ');
 check(/^\d{4}-\d\d-\d\d$/.test(r.date)&&Number.isFinite(Date.parse(r.date))&&new Date(r.date).toISOString().slice(0,10)===r.date,'date');
 check(/^\d+(\.\d{1,2})?$/.test(r.amount)&&+r.amount>0&&+r.amount<1e9,'amount');
 r.amount=Number(r.amount).toFixed(2);
 const amountCents=Math.round(Number(r.amount)*100);
 const parsed=parseSplit(r.split,amountCents,names);
 r.split=parsed.canonical;
 if(r.type==='transfer'){
  check(!parsed.isCustom&&r.split===r.paid_by,'Transfer ต้องเป็นบัญชีของสมาชิกคนเดียวกัน');
 }
 if(r.type==='income'){
  check(!parsed.isCustom&&r.split===r.paid_by,'รายรับต้องระบุผู้รับคนเดียวกัน');
 }
 if(r.type==='settlement'||r.type==='opening'){
  check(!parsed.isCustom&&parsed.entries.length===1&&r.paid_by!==r.split,'ผู้รับเงินคืน');
 }
 r.version=JSON.stringify(keys.filter(k=>k!=='updated_at').map(k=>r[k]));
 return r
}
function read(t,names=members().map(x=>x.name),repair=false){
 const list=[],bad=[],ids=new Map();
 const rows=t.getLastRow()<2?[]:t.getRange(2,1,t.getLastRow()-1,14).getValues();
 // A separate, short repair section only for direct entries with missing metadata.
 // The web app and edit trigger execute as the same owner. Re-read after acquiring.
 if(!repair&&rows.some(a=>(!a[0]||!a[13])&&a.slice(1,10).some(x=>x!==''))){
  const lock=LockService.getUserLock();
  lock.waitLock(10000);
  try{return read(t,names,true)}finally{SpreadsheetApp.flush();lock.releaseLock()}
 }
 for(const a of rows){const id=String(a[0]).trim();if(id)ids.set(id,(ids.get(id)||0)+1)}
 rows.forEach((a,i)=>{
  if(a.every(x=>x===''))return;
  const row=i+2;
  if(a[1] instanceof Date)a[1]=Utilities.formatDate(a[1],t.getParent().getSpreadsheetTimeZone(),'yyyy-MM-dd');
  if(!a[13]&&a.slice(1,10).some(x=>x!=='')){a[13]='Sheet';t.getRange(row,14).setValue('Sheet')}
  try{
   const obj=Object.fromEntries(keys.map((k,j)=>[k,a[j]]));
   obj.id=obj.id||Utilities.getUuid();
   if(obj.type==='expense'&&obj.source==='Sheet'&&obj.description==='ยอดยกมาจากรอบก่อน'&&String(obj.note).startsWith('ยกยอดจาก '))obj.type='opening';
   const r=normalize(obj,names);
   check(!(ids.get(r.id)>1),'id ซ้ำ');
   if(!a[0]){t.getRange(row,1).setValue(r.id);ids.set(r.id,1)}
   list.push({...r,row})
  }catch(err){bad.push(row)}
 });
 return {list,bad,ids,names}
}
function save(t,data,obj,base,maxRows=MAX_ROWS,memberList=null){
 const old=data.list.find(x=>x.id===obj.id);
 if(!old&&(base||data.ids.has(obj.id)))return {error:'ตรวจสอบรายการในชีต',conflict:true};
 const r=normalize({...obj,source:old?old.source:obj.source},data.names);
 if(old&&old.version===r.version)return {ok:true};
 if(old&&old.version!==base)return {error:'รายการถูกแก้ในชีต',conflict:true};
 check(old||['Slip','App'].includes(r.source),'source');
 if(r.split.includes('=')||r.type==='income'){
  const ss=t.getParent();
  ensureCustomSplitSheet(props(),t,ss,memberList||data.names.map(name=>({name})),maxRows);
 }
 r.updated_at=new Date().toISOString();
 const line=old?old.row:t.getLastRow()+1;
 check(line<=maxRows+1,'เกิน '+maxRows+' รายการ กรุณาปิดรอบขึ้นชีตใหม่');
 const values=keys.map(k=>k==='amount'?Number(r[k]):/^[=+@'-]/.test(r[k])?"'"+r[k]:r[k]);
 t.getRange(line,1,1,14).setValues([values]);return {ok:true}
}
function saveBatch(t,data,items,maxRows=MAX_ROWS,memberList=null,allowSheetSource=false){
 check(Array.isArray(items)&&items.length>0&&items.length<=100,'จำนวนรายการไม่ถูกต้อง');
 const saved=[],conflicts=[],failed=[],updates=[],appends=[];
 const startAppendRow=t.getLastRow()+1;
 let nextRow=startAppendRow,needsCalcV2=false;
 const nowIso=new Date().toISOString();
 const allowedSources=allowSheetSource?['Slip','App','Sheet']:['Slip','App'];
 for(const entry of items){
  const obj=entry&&entry.record?entry.record:entry;
  const base=entry&&entry.record?String(entry.base||''):String((obj&&obj.version)||'');
  if(!obj||typeof obj!=='object'||!obj.id){failed.push('');continue}
  const old=data.list.find(x=>x.id===obj.id);
  if(!old&&(base||data.ids.has(obj.id))){conflicts.push(obj.id);continue}
  let r;
  try{
   r=normalize({...obj,source:old?old.source:obj.source},data.names);
   if(old&&old.version===r.version){saved.push(r.id);continue}
   if(old&&old.version!==base){conflicts.push(r.id);continue}
   check(old||allowedSources.includes(r.source),'source');
  }catch(err){failed.push(obj.id);continue}
  if(r.split.includes('=')||r.type==='income')needsCalcV2=true;
  r.updated_at=nowIso;
  const values=keys.map(k=>k==='amount'?Number(r[k]):/^[=+@'-]/.test(r[k])?"'"+r[k]:r[k]);
  if(old){
   updates.push({row:old.row,values});
   old.version=r.version;
   saved.push(r.id);
  }else{
   if(nextRow>maxRows+1){failed.push(r.id);continue}
   appends.push(values);
   data.list.push({...r,row:nextRow});
   data.ids.set(r.id,1);
   nextRow++;
   saved.push(r.id);
  }
 }
 if(needsCalcV2){
  const ss=t.getParent();
  ensureCustomSplitSheet(props(),t,ss,memberList||data.names.map(name=>({name})),maxRows);
 }
 for(const u of updates)t.getRange(u.row,1,1,14).setValues([u.values]);
 if(appends.length)t.getRange(startAppendRow,1,appends.length,14).setValues(appends);
 return {ok:true,saved,conflicts,failed}
}

// Compute greedy net settlements (in cents) matching Group.java for period rollover carry-forward.
function computeTransfers(list,names){
 const net=names.map(()=>0);
 for(const r of list){
  if(r.status==='void'||r.type==='transfer'||r.type==='income')continue;
  const cents=Math.round(Number(r.amount)*100);
  if(!(cents>0))continue;
  const p=names.indexOf(r.paid_by);
  if(p<0)continue;
  let parsed;
  try{parsed=parseSplit(r.split,cents,names)}catch(err){continue}
  if(r.type==='settlement'||r.type==='opening'){
   const recv=names.indexOf(parsed.entries[0].name);
   if(!parsed.isCustom&&parsed.entries.length===1&&recv>=0&&recv!==p){net[p]+=cents;net[recv]-=cents}
  }else{
   net[p]+=cents;
   for(const e of parsed.entries){
    const idx=names.indexOf(e.name);
    if(idx>=0)net[idx]-=e.cents;
   }
  }
 }
 const owes=net.map((v,i)=>({i,v})).filter(x=>x.v<0).map(x=>({i:x.i,v:-x.v}));
 const gets=net.map((v,i)=>({i,v})).filter(x=>x.v>0);
 const out=[];
 let a=0,b=0;
 while(a<owes.length&&b<gets.length){
  const amt=Math.min(owes[a].v,gets[b].v);
  if(amt>0)out.push({from:names[owes[a].i],to:names[gets[b].i],amount:(amt/100).toFixed(2)});
  owes[a].v-=amt;gets[b].v-=amt;
  if(owes[a].v===0)a++;
  if(gets[b].v===0)b++;
 }
 return out
}

// Only the script owner can edit credentials, create groups, or invite users.
function props(){return PropertiesService.getScriptProperties()}
function members(){return JSON.parse(props().getProperty('GROUP')||'[]')}
function hubGroups(){return JSON.parse(props().getProperty('HUB_GROUPS')||'[]')}
function saveHubGroups(arr){props().setProperty('HUB_GROUPS',JSON.stringify(arr))}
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
function showMembers(ss,list,rowLimit=MAX_ROWS){
 const m=ss.getSheetByName('Members')||ss.insertSheet('Members');
 m.getRange('A1:A6').setValues([['ชื่อสมาชิก'],...Array.from({length:5},(_,i)=>[list[i]?.name||''])]);
 const names=list.map(x=>x.name),splits=[];
 for(let mask=1;mask<(1<<names.length);mask++)splits.push(names.filter((_,i)=>mask&(1<<i)).join(','));
 const t=ss.getSheetByName('Transactions');
 const limit=Math.min(rowLimit,Math.max(500,t.getMaxRows()-1));
 for(const [key,options] of Object.entries({...choices,type:[...choices.type,'opening'],paid_by:names,split:splits})){
  t.getRange(2,keys.indexOf(key)+1,limit,1).setDataValidation(
    SpreadsheetApp.newDataValidation().requireValueInList(options,true).setAllowInvalid(key==='split').build())
 }
}
function buildGroupSheet(name,folderId,memberList){
 const ss=SpreadsheetApp.create(name);
 const file=DriveApp.getFileById(ss.getId());
 file.setShareableByEditors(false);
 if(folderId&&folderId!=='root'){
  try{file.moveTo(DriveApp.getFolderById(folderId))}catch(ignored){}
 }
 const t=ss.getSheets()[0];
 t.setName('Transactions');
 t.getRange(1,1,1,14).setValues([keys]);
 t.setFrozenRows(1);
 if(t.getMaxRows()<MAX_ROWS+1)t.insertRowsAfter(t.getMaxRows(),MAX_ROWS+1-t.getMaxRows());
 t.getRange(2,2,MAX_ROWS,1).setNumberFormat('@');
 const m=ss.insertSheet('Members');
 m.getRange('A1:A6').setValues([['ชื่อสมาชิก'],...Array.from({length:5},(_,i)=>[memberList[i]?.name||''])]);
 const sum=ss.insertSheet('Summary');
 sum.getRange('A1:C1').setValues([['สมาชิก','จ่ายจริง','ยอดสุทธิ']]);
 for(let i=0;i<5;i++){
  const r=i+2;
  sum.getRange(r,1).setFormula('=Members!A'+r);
  sum.getRange(r,2).setFormula('=IF(A'+r+'="","",SUMIFS(Transactions!E:E,Transactions!F:F,A'+r+',Transactions!J:J,"active",Transactions!C:C,"expense"))');
  sum.getRange(r,3).setFormula('=IF(A'+r+'="","",B'+r+')');
 }
 showMembers(ss,memberList,MAX_ROWS);
 for(let i=1;i<memberList.length;i++)ss.addEditor(memberList[i].email);
 return ss
}
function deliver(user,ss,groupId,groupName){
 const url=webAppUrl();
 check(url&&url.endsWith('/exec'),'Deploy Web app ก่อน');
 const code=randomKey();
 const invKey=groupId?'INV_'+groupId+'_'+user.email:'INV_'+user.email;
 props().setProperty(invKey,JSON.stringify({code,expires:Date.now()+86400000,group:groupId||''}));
 const title=groupName?'เข้าร่วมกลุ่ม '+groupName+' — จดกัน (JotGun)':'เข้าร่วมกลุ่ม จดกัน (JotGun)';
 MailApp.sendEmail(user.email,title,'เปิดลิงก์บน Android หลังติดตั้งแอป ห้ามส่งต่อ ใช้ครั้งเดียวภายใน 24 ชั่วโมง\n'+url+'?join='+code+'\n\nเปิด Google Sheets ด้วยบัญชีที่ได้รับเชิญ\n'+ss.getUrl());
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
function setupHub(){
 const p=props(),owner=Session.getEffectiveUser().getEmail().toLowerCase();
 check(owner,'ใช้บัญชีเจ้าของ');
 const url=webAppUrl();
 const code=randomKey();
 p.setProperty('HUB_OWNER',owner);
 p.setProperty('HUB_INV',JSON.stringify({code,expires:Date.now()+86400000}));
 MailApp.sendEmail(owner,'เชื่อมต่อ JotGun Personal Hub','เปิดลิงก์บน Android เพื่อเชื่อมต่อ Personal Hub (ใช้ครั้งเดียวใน 24 ชม.)\n'+url+'?hub='+code);
}
function invite(ss,list,request,groupObj){
 const email=emailOf(request.email),name=validName(request.name);
 check(MailApp.getRemainingDailyQuota()>0,'โควตาอีเมลเต็ม');
 let user=list.find(x=>x.email===email);
 if(!user){
  checkUnique(list,name,email);
  user={email,name};
  ss.addEditor(email);
  list.push(user);
  if(groupObj){
   const gs=hubGroups();
   const g=gs.find(x=>x.id===groupObj.id);
   if(g){g.members=list;saveHubGroups(gs)}
  }else props().setProperty('GROUP',JSON.stringify(list));
 }else{
  check(user.name===name&&user!==list[0],'ตรวจข้อมูลเดิม');
  ss.addEditor(email);
 }
 showMembers(ss,list);
 deliver(user,ss,groupObj?groupObj.id:'',groupObj?groupObj.name:'');
 return {ok:true}
}
function rename(t,list,q,groupObj){
 const next=validName(q.name),who=list.find(x=>x.name===q.previous);
 check(who&&!list.some(x=>x!==who&&x.name.toLowerCase()===next.toLowerCase()),'ชื่อซ้ำหรือไม่พบสมาชิก');
 const count=t.getLastRow()-1;
 if(count>0){
  const range=t.getRange(2,6,count,2);
  const rows=range.getValues().map(row=>row.map(value=>String(value).split(',').map(part=>{
   const s=part.trim();
   const eq=s.lastIndexOf('=');
   if(eq>0){
    const nm=s.slice(0,eq).trim();
    return (nm===q.previous?next:nm)+'='+s.slice(eq+1).trim();
   }
   return s===q.previous?next:part;
  }).join(',')));
  check(!range.getFormulas().flat().some(Boolean)&&!rows.flat().some(v=>v.startsWith('=')),'ตรวจคอลัมน์ชื่อ');
  range.clearDataValidations();
  range.setValues(rows)
 }
 who.name=next;
 if(groupObj){
  const gs=hubGroups();
  const g=gs.find(x=>x.id===groupObj.id);
  if(g){g.members=list;saveHubGroups(gs)}
 }else props().setProperty('GROUP',JSON.stringify(list));
 showMembers(t.getParent(),list);
 return {ok:true}
}
function exchange(list,code){
 const p=props();
 check(typeof code==='string'&&code.length===72,'ลิงก์ไม่ถูกต้อง');
 for(const user of list){
  const key='INV_'+user.email,inv=JSON.parse(p.getProperty(key)||'null');
  if(inv&&inv.code===code&&inv.expires>Date.now()){
   const token=randomKey();
   p.deleteProperty(key);p.setProperty('SESSION_'+user.email,token);
   return {ok:true,token,member:user.name}
  }
 }
 for(const g of hubGroups()){
  for(const user of g.members){
   const key='INV_'+g.id+'_'+user.email,inv=JSON.parse(p.getProperty(key)||'null');
   if(inv&&inv.code===code&&inv.expires>Date.now()){
    const token=randomKey();
    p.deleteProperty(key);p.setProperty('SESSION_'+g.id+'_'+user.email,token);
    return {ok:true,token,member:user.name,group:g.id,groupName:g.name,sheetId:g.sheetId}
   }
  }
 }
 throw Error('หมดอายุ')
}
function exchangeHub(code){
 const p=props();
 check(typeof code==='string'&&code.length===72,'ลิงก์ไม่ถูกต้อง');
 const inv=JSON.parse(p.getProperty('HUB_INV')||'null');
 check(inv&&inv.code===code&&inv.expires>Date.now(),'หมดอายุ');
 const token=randomKey();
 p.deleteProperty('HUB_INV');
 p.setProperty('HUB_TOKEN',token);
 return {ok:true,hubToken:token,owner:p.getProperty('HUB_OWNER')||'',groups:hubGroups().map(g=>({id:g.id,name:g.name,sheetId:g.sheetId}))}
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
function isHubOwner(p,token){
 if(!token)return false;
 if(p.getProperty('HUB_TOKEN')===token)return true;
 const list=members();
 if(list.length&&p.getProperty('SESSION_'+list[0].email)===token)return true;
 return hubGroups().some(g=>g.members.length&&p.getProperty('SESSION_'+g.id+'_'+g.members[0].email)===token);
}
function listFolders(){
 const out=[{id:'root',name:'My Drive'}];
 const it=DriveApp.getRootFolder().getFolders();
 while(it.hasNext()&&out.length<40){
  const f=it.next();
  out.push({id:f.getId(),name:f.getName()});
 }
 out.sort((a,b)=>a.id==='root'?-1:b.id==='root'?1:a.name.localeCompare(b.name));
 return {ok:true,folders:out}
}
function createGroup(p,q){
 const gName=String(q.groupName||'').trim();
 check(gName&&gName.length<=60,'กรอกชื่อกลุ่มไม่เกิน 60 ตัว');
 const ownerName=validName(q.ownerName);
 const ownerEmail=(p.getProperty('HUB_OWNER')||Session.getEffectiveUser().getEmail()||'').toLowerCase();
 check(ownerEmail,'ไม่พบอีเมลเจ้าของ');
 const folderId=String(q.folderId||'root').trim();
 const gid='g'+Utilities.getUuid().replace(/-/g,'').slice(0,12);
 const mList=[{name:ownerName,email:ownerEmail}];
 const ss=buildGroupSheet(gName,folderId,mList);
 const token=randomKey();
 p.setProperty('SESSION_'+gid+'_'+ownerEmail,token);
 const gs=hubGroups();
 gs.push({id:gid,name:gName,sheetId:ss.getId(),folderId,members:mList,archives:[]});
 saveHubGroups(gs);
 return {ok:true,group:{id:gid,name:gName,sheetId:ss.getId(),member:ownerName,token,maxRows:MAX_ROWS}}
}
function rolloverGroup(p,g,q){
 const oldT=sheetById(g.sheetId),oldSs=oldT.getParent();
 const names=g.members.map(x=>x.name);
 const data=read(oldT,names);
 check(!data.bad.length,'ตรวจแถวผิดปกติก่อนปิดรอบ');
 if(q.preview)return {ok:true,count:data.list.length,transfers:computeTransfers(data.list,names),revision:revision(data.list)};
 if(q.revision)check(q.revision===revision(data.list),'รายการเปลี่ยน กรุณาตรวจอีกครั้ง');
 const transfers=q.carryForward===false?[]:computeTransfers(data.list,names);
 const today=Utilities.formatDate(new Date(),oldSs.getSpreadsheetTimeZone(),'yyyy-MM-dd');
 const archiveName=g.name+' ('+today+')';
 const nextName=String(q.newName||g.name).trim()||g.name;
 const newSs=buildGroupSheet(nextName,g.folderId||'root',g.members);
 const newT=newSs.getSheetByName('Transactions');
 if(transfers.length){
  const nowIso=new Date().toISOString();
  const rows=transfers.map(tr=>[
   Utilities.getUuid(),today,'opening','ยอดยกมาจากรอบก่อน',Number(tr.amount),
   tr.to,tr.from,'','ยกยอดจาก '+archiveName,'active',nowIso,'','','Sheet'
  ]);
  newT.getRange(2,1,rows.length,14).setValues(rows);
 }
 if(q.revision){
  const finalData=read(oldT,names);
  check(!finalData.bad.length&&revision(finalData.list)===q.revision,'ข้อมูลเปลี่ยนระหว่างปิดรอบ');
 }
 oldSs.rename(archiveName);
 const oldCatKey='CATEGORIES_'+g.sheetId,newCatKey='CATEGORIES_'+newSs.getId();
 const oldCats=p.getProperty(oldCatKey);
 if(oldCats)p.setProperty(newCatKey,oldCats);
 const oldIncCatKey='INCOME_CATEGORIES_'+g.sheetId,newIncCatKey='INCOME_CATEGORIES_'+newSs.getId();
 const oldIncCats=p.getProperty(oldIncCatKey);
 if(oldIncCats)p.setProperty(newIncCatKey,oldIncCats);
 const gs=hubGroups();
 const target=gs.find(x=>x.id===g.id);
 target.archives=target.archives||[];
 target.archives.unshift({name:archiveName,sheetId:g.sheetId,closedAt:today});
 target.sheetId=newSs.getId();
 target.name=nextName;
 saveHubGroups(gs);
 return {ok:true,sheetId:newSs.getId(),archives:target.archives,carried:transfers.length}
}
function migrateLegacyToHubImpl(p,q){
 const legacyId=p.getProperty('SPREADSHEET_ID');
 const list=members();
 check(legacyId&&list.length,'ไม่พบกลุ่มเดิม');
 const gs=hubGroups();
 const existingGid=p.getProperty('LEGACY_HUB_GROUP')||'';
 const existing=existingGid?gs.find(x=>x.id===existingGid):gs.find(x=>x.sheetId===legacyId);
 const ownerEmail=list[0].email;
 if(!p.getProperty('HUB_OWNER'))p.setProperty('HUB_OWNER',ownerEmail);
 let hubToken=p.getProperty('HUB_TOKEN')||'';
 if(!hubToken){hubToken=randomKey();p.setProperty('HUB_TOKEN',hubToken)}
 if(existing){
  if(!existingGid)p.setProperty('LEGACY_HUB_GROUP',existing.id);
  let ownerTok=p.getProperty('SESSION_'+existing.id+'_'+ownerEmail)||p.getProperty('SESSION_'+ownerEmail)||'';
  if(!ownerTok){ownerTok=randomKey();p.setProperty('SESSION_'+existing.id+'_'+ownerEmail,ownerTok)}
  return {ok:true,alreadyMigrated:true,hubToken,group:{id:existing.id,name:existing.name,sheetId:existing.sheetId,member:list[0].name,token:ownerTok,maxRows:MAX_ROWS}}
 }
 const t=sheetById(legacyId),ss=t.getParent();
 expandSheetTo5000(p,t,ss,list);
 let folderId='root';
 try{
  const f=DriveApp.getFileById(legacyId);
  if(f&&f.getParents){
   const parents=f.getParents();
   if(parents&&parents.hasNext())folderId=parents.next().getId();
  }
 }catch(ignored){}
 const rawName=String((q&&q.groupName)||'').trim();
 const fallbackName=(ss.getName&&ss.getName())||'กลุ่มหลัก';
 const gName=(rawName||fallbackName).slice(0,60);
 const gid='g'+Utilities.getUuid().replace(/-/g,'').slice(0,12);
 const copiedMembers=list.map(x=>({name:x.name,email:x.email}));
 for(const m of copiedMembers){
  const oldTok=p.getProperty('SESSION_'+m.email);
  if(oldTok)p.setProperty('SESSION_'+gid+'_'+m.email,oldTok);
 }
 let ownerTok=p.getProperty('SESSION_'+gid+'_'+ownerEmail)||'';
 if(!ownerTok){ownerTok=randomKey();p.setProperty('SESSION_'+gid+'_'+ownerEmail,ownerTok)}
 gs.push({id:gid,name:gName,sheetId:legacyId,folderId,members:copiedMembers,archives:[]});
 saveHubGroups(gs);
 p.setProperty('LEGACY_HUB_GROUP',gid);
 return {ok:true,alreadyMigrated:false,hubToken,group:{id:gid,name:gName,sheetId:legacyId,member:copiedMembers[0].name,token:ownerTok,maxRows:MAX_ROWS}}
}
function migrateLegacyToHub(){
 return locked(()=>migrateLegacyToHubImpl(props(),{}));
}
function renameGroup(p,g,q){
 const gName=String(q.groupName||'').trim();
 check(gName&&gName.length<=60&&!/[\x00-\x1f]/.test(gName),'กรอกชื่อกลุ่มไม่เกิน 60 ตัว');
 const gs=hubGroups();
 const target=gs.find(x=>x.id===g.id);
 check(target,'ไม่พบกลุ่ม');
 target.name=gName;
 saveHubGroups(gs);
 const renamedSheet=q.renameSheet===true;
 if(renamedSheet){
  const ss=sheetById(target.sheetId).getParent();
  ss.rename(gName);
 }
 return {ok:true,groupName:gName,renamedSheet}
}
function recoverGroupSheet(p,g,list,q){
 const oldSheetId=g?g.sheetId:(p.getProperty('SPREADSHEET_ID')||'');
 const fallbackName=g?g.name:'JotGun';
 const nextName=(String((q&&q.newName)||'').trim()||fallbackName).slice(0,60);
 const folderId=(g&&g.folderId)||'root';
 const newSs=q.stagedId?SpreadsheetApp.openById(q.stagedId):buildGroupSheet(nextName,folderId,list);
 const newId=newSs.getId();
 if(oldSheetId){
  const oldCats=p.getProperty('CATEGORIES_'+oldSheetId);
  if(oldCats)p.setProperty('CATEGORIES_'+newId,oldCats);
  const oldIncCats=p.getProperty('INCOME_CATEGORIES_'+oldSheetId);
  if(oldIncCats)p.setProperty('INCOME_CATEGORIES_'+newId,oldIncCats);
 }
 p.setProperty('CUSTOM_SPLIT_CALC_'+newId,'1');
 p.setProperty('SHEET_CALC_V2_'+newId,'1');
 const today=Utilities.formatDate(new Date(),newSs.getSpreadsheetTimeZone(),'yyyy-MM-dd');
 if(g){
  const gs=hubGroups();
  const target=gs.find(x=>x.id===g.id);
  check(target,'ไม่พบกลุ่ม');
  target.archives=target.archives||[];
  if(oldSheetId)target.archives.unshift({name:(target.name||nextName)+' (backup '+today+')',sheetId:oldSheetId,closedAt:today});
  target.sheetId=newId;
  target.name=nextName;
  saveHubGroups(gs);
  return {ok:true,sheetId:newId,groupName:nextName,archives:target.archives}
 }
 p.setProperty('SPREADSHEET_ID',newId);
 p.setProperty('LEGACY_MAX_ROWS',String(MAX_ROWS));
 return {ok:true,sheetId:newId,groupName:nextName,archives:[]}
}
function revision(rows){
 const serialized=JSON.stringify(rows.map(r=>[r.id,r.version]));
 return Utilities.base64EncodeWebSafe(Utilities.computeDigest(Utilities.DigestAlgorithm.SHA_256,serialized,Utilities.Charset.UTF_8))
}

// The active sheet stays untouched until all batches match the frozen device snapshot.
function stagedRecovery(p,g,list,q){
 const current=g?g.sheetId:p.getProperty('SPREADSHEET_ID');
 const prefix='RECOVERY_'+(g?g.id:'legacy')+'_';
 check(/^[a-f0-9-]{36}$/.test(q.job),'job');
 const key=prefix+q.job;
 const stage=JSON.parse(p.getProperty(key)||'null');
 if(stage&&stage.id===current)return {ok:true,done:true,sheetId:current};
 check(q.id===current,'ตรวจไฟล์ปลายทาง');
 if(q.action==='stageRecovery'){
  if(stage)return {ok:true,sheetId:stage.id};
  check(q.count>0&&q.count<=MAX_ROWS,'จำนวนรายการ');
  const name=String(q.newName||'JotGun').trim().slice(0,60);
  const ss=buildGroupSheet(name,g?g.folderId:'root',list);
  p.setProperty(key,JSON.stringify({id:ss.getId(),name,count:q.count,total:q.total,source:current}));
  return {ok:true,sheetId:ss.getId()}
 }
 check(stage&&stage.source===current,'job');
 const t=sheetById(stage.id), names=list.map(x=>x.name);
 const data=read(t,names);
 check(!data.bad.length,'ตรวจชีตสำรอง');
 if(q.action==='uploadRecovery'){
  const result=saveBatch(t,data,q.records,MAX_ROWS,list,true);
  return {...result,ok:!result.failed.length&&!result.conflicts.length&&result.saved.length===q.records.length}
 }
 check(data.list.length===stage.count&&data.list.reduce((sum,r)=>sum+Math.round(Number(r.amount)*100),0)===stage.total,'ยอดรวมไม่ตรง');
 check(Array.isArray(q.versions)&&q.versions.length===stage.count&&data.list.every((r,i)=>JSON.stringify(q.versions[i])===r.version),'ตรวจเนื้อหาข้อมูล');
 const result=recoverGroupSheet(p,g,list,{stagedId:stage.id,newName:stage.name});
 const prior=p.getProperty(prefix+'last');
 if(prior&&prior!==key)p.deleteProperty(prior);
 p.setProperty(prefix+'last',key);
 return {...result,done:true}
}

// Short-lived, sheet-scoped manifests. Eviction or an incomplete manifest forces a full response.
function deltaPage(id,rows,cursor){
 const cache=CacheService.getScriptCache(), prefix='delta:'+id+':';
 const rev=revision(rows);
 if(cursor===rev)return {cursor:rev,partial:true,records:[],removed:[]};
 let old=null;
 if(typeof cursor==='string'&&/^[\w=-]{1,64}$/.test(cursor)){
  const n=Number(cache.get(prefix+cursor));
  if(n>0&&n<=500){
   const keys=Array.from({length:n},(_,i)=>prefix+cursor+':'+i);
   const parts=cache.getAll(keys);
   if(keys.every(k=>parts[k]))old=new Map(JSON.parse(keys.map(k=>parts[k]).join('')));
  }
 }
 const value=JSON.stringify(rows.map(r=>[r.id,r.version]));
 const pieces=value.match(/[\s\S]{1,18000}/gu)||[];
 if(pieces.length<=500){
  const entries={};
  pieces.forEach((v,i)=>entries[prefix+rev+':'+i]=v);
  cache.putAll(entries,1800);
  cache.put(prefix+rev,String(pieces.length),1800)
 }
 if(!old)return {cursor:rev,records:rows};
 const records=rows.filter(r=>{const changed=old.get(r.id)!==r.version;old.delete(r.id);return changed});
 return {cursor:rev,partial:true,records,removed:Array.from(old.keys())}
}

function handle(q){
 check(q.schema===4,'อัปเดตแอป');
 const p=props();
 if(q.action==='join')return exchange(members(),q.code);
 if(q.action==='hubJoin')return exchangeHub(q.code);
 if(q.action==='folders'){
  check(isHubOwner(p,q.token),'เฉพาะเจ้าของ');
  return listFolders();
 }
 if(q.action==='createGroup'){
  check(isHubOwner(p,q.token),'เฉพาะเจ้าของ');
  return createGroup(p,q);
 }
 if(q.action==='hubGroups'){
  check(isHubOwner(p,q.token),'เฉพาะเจ้าของ');
  return {ok:true,groups:hubGroups().map(g=>({id:g.id,name:g.name,sheetId:g.sheetId,member:g.members[0]?.name||''}))};
 }
 // Multi-group Hub path vs Legacy single-group path (with seamless auto-upgrade after migration)
 const legacyGid=!q.group?(p.getProperty('LEGACY_HUB_GROUP')||''):'';
 const groupObj=q.group
  ?hubGroups().find(x=>x.id===q.group)
  :(legacyGid?hubGroups().find(x=>x.id===legacyGid):null);
 const list=groupObj?groupObj.members:members();
 const sessionPrefix=groupObj?'SESSION_'+groupObj.id+'_':'SESSION_';
 const isMigratedLegacy=!!(groupObj&&p.getProperty('LEGACY_HUB_GROUP')===groupObj.id);
 const user=list.find(x=>q.token&&(p.getProperty(sessionPrefix+x.email)===q.token||(isMigratedLegacy&&p.getProperty('SESSION_'+x.email)===q.token)));
 check(user,'ตรวจสิทธิ์');
 const owner=user===list[0];
 // recoverSheet MUST run before sheetById() so it can replace an unreadable/503 sheet.
 if(q.action==='recoverSheet'){
  check(owner,'เฉพาะเจ้าของ');
  return recoverGroupSheet(p,groupObj,list,{newName:q.newName});
 }
 if(['stageRecovery','uploadRecovery','finishRecovery'].includes(q.action)){
  check(owner,'เฉพาะเจ้าของ');
  return stagedRecovery(p,groupObj,list,q);
 }
 const t=groupObj?sheetById(groupObj.sheetId):sheet(),ss=t.getParent(),id=ss.getId();
 if(!owner)check(ss.getEditors().some(x=>x.getEmail().toLowerCase()===user.email),'ไม่มีสิทธิ์แก้ไข');
 const categoryKey='CATEGORIES_'+id;
 const incomeCategoryKey='INCOME_CATEGORIES_'+id;
 const maxRows=groupObj?MAX_ROWS:Number(p.getProperty('LEGACY_MAX_ROWS')||500);
 if(q.action==='list'){
  const data=read(t,list.map(x=>x.name));
  let recs=data.list.filter(r=>(q.supportsTransfer||r.type!=='transfer')&&(q.supportsIncome||r.type!=='income'));
  if(!q.opening)recs=recs.map(r=>r.type==='opening'?{...r,type:'settlement'}:r);
  let changes={records:recs};
  if(q.delta){
   try{changes=deltaPage(id,recs,q.cursor)}
   catch(err){console.error('Delta cache unavailable',err.stack||err)}
  }
  return {ok:true,protocol:2,...changes,id,owner,group:groupObj?groupObj.id:'',groupName:groupObj?groupObj.name:'',archives:groupObj?(groupObj.archives||[]):[],maxRows,rowCount:data.list.length,categories:JSON.parse(p.getProperty(categoryKey)||'[]'),incomeCategories:JSON.parse(p.getProperty(incomeCategoryKey)||'[]'),member:user.name,names:data.names,bad:data.bad}
 }
 check(q.id===id,'ตรวจไฟล์ปลายทาง');
 if(q.action==='categories')return saveCategories(p,categoryKey,q);
 if(q.action==='incomeCategories')return saveCategories(p,incomeCategoryKey,q);
 if(q.action==='save')return save(t,read(t,list.map(x=>x.name)),q.record,q.base,maxRows,list);
 if(q.action==='saveBatch')return saveBatch(t,read(t,list.map(x=>x.name)),q.records,maxRows,list,owner&&q.recover===true);
 check(owner,'เฉพาะเจ้าของ');
 if(q.action==='migrateLegacy')return migrateLegacyToHubImpl(p,q);
 if(q.action==='invite')return invite(ss,list,q,groupObj);
 if(q.action==='rename')return rename(t,list,q,groupObj);
 if(q.action==='renameGroup'){
  check(groupObj,'ใช้ได้เฉพาะกลุ่ม Personal Hub');
  return renameGroup(p,groupObj,q);
 }
 if(q.action==='previewRollover'||q.action==='rollover'){
  check(groupObj,'ใช้ได้เฉพาะกลุ่ม Personal Hub');
  return rolloverGroup(p,groupObj,{...q,preview:q.action==='previewRollover'});
 }
 throw Error('ไม่พบคำสั่ง')
}
function classifyErrorCode(err){
 const msg=String((err&&err.message)||err||'');
 if(/lock|LockService/i.test(msg))return 'LOCK_TIMEOUT';
 if(msg==='อัปเดตแอป')return 'UPDATE_REQUIRED';
 if(/ตรวจสิทธิ์|เฉพาะเจ้าของ|ไม่มีสิทธิ์แก้ไข|หมดอายุ|ลิงก์ไม่ถูกต้อง/.test(msg))return 'AUTH_FAILED';
 if(/Service|503|500|unavailable|timed out|timeout|openById|ตรวจหัวตาราง|Spreadsheet/i.test(msg))return 'SHEET_UNAVAILABLE';
 return 'VALIDATION_ERROR';
}
function doPost(e){
 let out;
 try{
  const q=JSON.parse(e.postData.contents);
  const readOnlyOrRecover=['list','folders','hubGroups','recoverSheet'].includes(q.action);
  out=readOnlyOrRecover?handle(q):locked(()=>handle(q));
 }
 catch(err){
  console.error('doPost failed:',err&&err.stack?err.stack:err);
  out={error:'ตรวจสิทธิ์ ชื่อสมาชิก หรือข้อมูลในชีต',code:classifyErrorCode(err)};
 }
 return ContentService.createTextOutput(JSON.stringify(out)).setMimeType(ContentService.MimeType.JSON)
}
function doGet(e){
 const joinCode=String(e.parameter.join||''),hubCode=String(e.parameter.hub||''),url=webAppUrl();
 const isHub=!!hubCode;
 const code=isHub?hubCode:joinCode;
 if(!/^[a-f0-9-]{72}$/.test(code))return HtmlService.createHtmlOutput('ลิงก์ไม่ถูกต้อง');
 const id=url.split('/').slice(-2)[0];
 check(/^[\w-]+$/.test(id),'ตรวจ URL');
 const host=isHub?'hub':'join';
 const link='intent://'+host+'/'+id+'/'+code+'#Intent;scheme=harngun;package=th.co.harngun;end';
 return HtmlService.createHtmlOutput('<meta name="referrer" content="no-referrer"><h2>จดกัน (JotGun)</h2><a target="_blank" href="'+link+'">เปิดแอปเพื่อเชื่อมต่อ</a><p>ถ้าเบราว์เซอร์ไม่เปิดแอป ให้คัดลอกลิงก์จากอีเมล ไปที่ ตั้งค่า → วางลิงก์เชิญ</p>').addMetaTag('viewport','width=device-width, initial-scale=1')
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

// Dual-mode Calc formulas supporting both equal ("Palm,Kun") and custom ("Palm=300.00,Kun=200.00") splits.
function calcValExpr(memCell,r){
 const h='","&M'+r+'&","';
 const pos='FIND(","&'+memCell+'&"=",'+h+')+LEN('+memCell+')+2';
 return 'IF('+memCell+'="",0,IFERROR(VALUE(MID('+h+','+pos+',FIND(",",' +h+','+pos+')-('+pos+'))),0))';
}
function calcShareFormula(memCell,r){
 const eq='IFERROR(IF('+memCell+'="",0,(INT(ROUND(B'+r+'*100,0)/N'+r+')+IF(LEN(LEFT(M'+r+',FIND(","&'+memCell+'&",",","&M'+r+'&",")-1))-LEN(SUBSTITUTE(LEFT(M'+r+',FIND(","&'+memCell+'&",",","&M'+r+'&",")-1),",",""))<MOD(ROUND(B'+r+'*100,0),N'+r+'),1,0))/100),0)';
 return '=IF(B'+r+'=0,0,IF(ISNUMBER(FIND("=",M'+r+')),'+calcValExpr(memCell,r)+','+eq+'))';
}
function calcStatusFormula(r){
 const mems=['Members!A2','Members!A3','Members!A4','Members!A5','Members!A6'];
 const eqCount='SUM('+mems.map(m=>'IF(AND('+m+'<>"",ISNUMBER(FIND(","&'+m+'&",",","&M'+r+'&","))),1,0)').join(',')+')=N'+r;
 const customCount='SUM('+mems.map(m=>'IF(AND('+m+'<>"",ISNUMBER(FIND(","&'+m+'&"=",","&M'+r+'&",")),'+calcValExpr(m,r)+'>0),1,0)').join(',')+')=N'+r;
 const customSum='ROUND(SUM('+mems.map(m=>calcValExpr(m,r)).join(',')+'),2)=Transactions!E'+r;
 const splitCheck='IF(ISNUMBER(FIND("=",M'+r+')),AND(Transactions!C'+r+'="expense",'+customCount+','+customSum+'),AND('+eqCount+',OR(Transactions!C'+r+'="expense",AND(Transactions!C'+r+'="settlement",N'+r+'=1,Transactions!F'+r+'<>M'+r+'))))';
 const dateOk='IFERROR(TEXT(DATE(LEFT(Transactions!B'+r+',4),MID(Transactions!B'+r+',6,2),RIGHT(Transactions!B'+r+',2)),"yyyy-mm-dd")=Transactions!B'+r+',FALSE)';
 const baseChecks='AND(OR(Transactions!J'+r+'="",Transactions!J'+r+'="active"),Transactions!D'+r+'<>"",ISNUMBER(Transactions!E'+r+'),Transactions!E'+r+'>0,ROUND(Transactions!E'+r+',2)=Transactions!E'+r+',Transactions!F'+r+'<>"",COUNTIF(Members!A2:A6,Transactions!F'+r+')=1,N'+r+'>0,'+dateOk+')';
 const ownOk='AND('+baseChecks+',NOT(ISNUMBER(FIND("=",M'+r+'))),Transactions!F'+r+'=Transactions!G'+r+')';
 return '=IF(OR(COUNTA(Transactions!B'+r+':J'+r+')=0,Transactions!J'+r+'="void"),"",IF(OR(Transactions!C'+r+'="transfer",Transactions!C'+r+'="income"),IF('+ownOk+',"OK","ตรวจสอบ"),IF(AND('+baseChecks+','+splitCheck+'),"OK","ตรวจสอบ")))';
}
function calcNetFormula(memCell,shareCol,r){
 return '=IF(OR(Transactions!C'+r+'="transfer",Transactions!C'+r+'="income"),0,IF(A'+r+'="OK",ROUND(IF(Transactions!F'+r+'='+memCell+',Transactions!E'+r+',0)-'+shareCol+r+'-IF(AND(Transactions!C'+r+'="settlement",M'+r+'='+memCell+'),Transactions!E'+r+',0),2),0))';
}

// Automatically upgrades column C/G validations and (for <=500-row Legacy sheets only) Calc formulas once per sheet.
// Never writes 5,000 rows of heavy Calc formulas, which can overload Google Sheets calculation and trigger HTTP 503.
const MAX_CALC_FORMULA_ROWS=500;
function ensureCustomSplitSheet(p,t,ss,list,maxRows=MAX_ROWS){
 if(!ss||!t)return;
 const sid=ss.getId();
 const flagKey='SHEET_CALC_V2_'+sid;
 if(p.getProperty(flagKey)==='1')return;
 if(list&&list.length)showMembers(ss,list,maxRows);
 const calc=ss.getSheetByName('Calc');
 if(calc&&calc.getMaxRows()>=2&&calc.getMaxRows()<=MAX_CALC_FORMULA_ROWS+1){
  const endRow=Math.min(calc.getMaxRows(),maxRows+1);
  const aRows=[],cgRows=[],hlRows=[];
  const mems=['Members!A2','Members!A3','Members!A4','Members!A5','Members!A6'];
  const shareCols=['C','D','E','F','G'];
  for(let r=2;r<=endRow;r++){
   aRows.push([calcStatusFormula(r)]);
   cgRows.push(mems.map(m=>calcShareFormula(m,r)));
   hlRows.push(mems.map((m,i)=>calcNetFormula(m,shareCols[i],r)));
  }
  if(aRows.length){
   calc.getRange(2,1,aRows.length,1).setFormulas(aRows);
   calc.getRange(2,3,cgRows.length,5).setFormulas(cgRows);
   calc.getRange(2,8,hlRows.length,5).setFormulas(hlRows);
  }
 }
 p.setProperty('CUSTOM_SPLIT_CALC_'+sid,'1');
 p.setProperty(flagKey,'1');
}

function upgradeCustomSplit(){
 locked(()=>{
  const p=props(),t=sheet(),ss=t.getParent();
  p.deleteProperty('CUSTOM_SPLIT_CALC_'+ss.getId());
  p.deleteProperty('SHEET_CALC_V2_'+ss.getId());
  ensureCustomSplitSheet(p,t,ss,members(),MAX_ROWS);
 })
}

function expandSheetTo5000(p,t,ss,list,force){
 const endRow=MAX_ROWS+1;
 if(!force&&t.getMaxRows()>=endRow&&p.getProperty('LEGACY_MAX_ROWS')===String(MAX_ROWS))return;
 if(t.getMaxRows()<endRow)t.insertRowsAfter(t.getMaxRows(),endRow-t.getMaxRows());
 t.getRange(2,2,MAX_ROWS,1).setNumberFormat('@');
 const calc=ss.getSheetByName('Calc');
 if(calc&&calc.getMaxRows()>=501){
  if(calc.getMaxRows()<endRow)calc.insertRowsAfter(calc.getMaxRows(),endRow-calc.getMaxRows());
  const base=calc.getRange('A501:N501').getFormulas()[0];
  if(base.some(Boolean)&&!String(base[0]||'').includes('FIND("=",M')){
   const rows=[];
   for(let r=502;r<=endRow;r++)rows.push(base.map(f=>f?f.replace(/([A-Z])501\b/g,'$1'+r):''));
   calc.getRange(502,1,rows.length,14).setFormulas(rows);
  }
 }
 const sum=ss.getSheetByName('Summary');
 if(sum){
  const rg=sum.getRange('A1:D15'),fs=rg.getFormulas();
  for(let r=0;r<fs.length;r++){
   for(let c=0;c<fs[r].length;c++){
    if(fs[r][c]&&/(501|2501)\b/.test(fs[r][c]))sum.getRange(r+1,c+1).setFormula(fs[r][c].replace(/([A-Z])(501|2501)\b/g,'$1'+endRow));
   }
  }
 }
 if(list&&list.length)showMembers(ss,list,MAX_ROWS);
 p.setProperty('LEGACY_MAX_ROWS',String(MAX_ROWS));
}

// Run once on an existing legacy sheet (500 or 2,500 rows) to expand Transactions, Calc, and Summary to 5,000 rows.
function upgradeTo5000(){
 locked(()=>{
  const p=props(),t=sheet(),ss=t.getParent();
  expandSheetTo5000(p,t,ss,members(),true);
 })
}

// Optional monthly values-only Auto-Backup (zero formulas, never overloads Google Sheets).
function backupAllGroups(){
 const p=props();
 const gs=hubGroups();
 const targets=gs.length
  ?gs.map(g=>({name:g.name,sheetId:g.sheetId,folderId:g.folderId||'root'}))
  :(p.getProperty('SPREADSHEET_ID')?[{name:'JotGun',sheetId:p.getProperty('SPREADSHEET_ID'),folderId:'root'}]:[]);
 const results=[];
 for(const g of targets){
  try{
   const src=SpreadsheetApp.openById(g.sheetId);
   const tx=src.getSheetByName('Transactions');
   if(!tx)continue;
   const lastRow=tx.getLastRow();
   const vals=lastRow>0?tx.getRange(1,1,lastRow,14).getValues():[keys];
   const ym=Utilities.formatDate(new Date(),src.getSpreadsheetTimeZone(),'yyyy-MM');
   const bakName=g.name+' (AutoBackup '+ym+')';
   const bakSs=SpreadsheetApp.create(bakName);
   const bakSheet=bakSs.getSheets()[0];
   bakSheet.setName('Transactions');
   bakSheet.getRange(1,1,vals.length,14).setValues(vals);
   bakSheet.setFrozenRows(1);
   if(g.folderId&&g.folderId!=='root'){
    try{DriveApp.getFileById(bakSs.getId()).moveTo(DriveApp.getFolderById(g.folderId))}catch(ignored){}
   }
   results.push({group:g.name,backupId:bakSs.getId(),rows:Math.max(0,vals.length-1)});
  }catch(err){
   console.error('backupAllGroups skipped:',g.name,err);
  }
 }
 return {ok:true,backups:results};
}

// Run once in Apps Script to schedule automatic monthly values-only backups (1st of each month, 03:00).
function enableMonthlyBackup(){
 const exists=ScriptApp.getProjectTriggers().some(x=>x.getHandlerFunction()==='backupAllGroups');
 if(!exists){
  ScriptApp.newTrigger('backupAllGroups').timeBased().onMonthDay(1).atHour(3).create();
 }
 return {ok:true,enabled:true};
}



