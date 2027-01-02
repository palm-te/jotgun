const fs=require('node:fs'),vm=require('node:vm'),assert=require('node:assert/strict');
const ctx=vm.createContext({Utilities:{getUuid:()=>require('node:crypto').randomUUID()}});
ctx.LockService={getUserLock:()=>({waitLock(){},releaseLock(){}})};ctx.SpreadsheetApp={flush(){}};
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

// Personal Hub: multi-group, Drive folder listing, and period rollover with carry-forward
const transfers=ctx.computeTransfers([
 {type:'expense',status:'active',amount:'300.00',paid_by:'ปาล์ม',split:'ปาล์ม,เมย์'},
 {type:'expense',status:'active',amount:'100.00',paid_by:'เมย์',split:'เมย์,ฝน'},
 {type:'transfer',status:'active',amount:'500.00',paid_by:'ปาล์ม',split:'ปาล์ม'}
],['ปาล์ม','เมย์','ฝน']);
assert.equal(JSON.stringify(transfers),JSON.stringify([{from:'เมย์',to:'ปาล์ม',amount:'100.00'},{from:'ฝน',to:'ปาล์ม',amount:'50.00'}]));
ctx.Session={getEffectiveUser:()=>({getEmail:()=>'owner@gmail.com'})};
let movedTo=[],createdSheets={};
ctx.DriveApp={
 getRootFolder:()=>({getFolders:()=>{let i=0,arr=[{getId:()=>'f1',getName:()=>'JotGun'}];return{hasNext:()=>i<arr.length,next:()=>arr[i++]}}}),
 getFileById:id=>({setShareableByEditors(){},moveTo:f=>movedTo.push([id,f.getId()])}),
 getFolderById:id=>({getId:()=>id})
};
function makeFakeSheet(id,name){
 let header=[];
 const dataRows=[];
 const t={
  _name:'Transactions',
  setName(n){this._name=n},
  setFrozenRows(){},
  getMaxRows:()=>2501,
  insertRowsAfter(){},
  getLastRow:()=>dataRows.length+1,
  getParent:()=>s,
  getRange:(r,c,numR)=>({
   getValues:()=>r===1?[header.slice()]:dataRows.map(x=>x.slice()),
   setValues:vals=>{if(r===1)header=vals[0].slice();else vals.forEach((v,idx)=>dataRows[r-2+idx]=v)},
   setValue:v=>{if(r>1)dataRows[r-2][c-1]=v},
   setNumberFormat(){},
   setDataValidation(){},
   clearDataValidations(){}
  })
 };
 const s={
  _id:id,_name:name,_editors:[],
  getId:()=>s._id,
  getUrl:()=>'https://docs.google.com/spreadsheets/d/'+s._id,
  getSpreadsheetTimeZone:()=>'Asia/Bangkok',
  rename:n=>{s._name=n},
  addEditor:e=>s._editors.push({getEmail:()=>e}),
  getEditors:()=>s._editors,
  getSheets:()=>[t],
  getSheetByName:n=>n==='Transactions'?t:null,
  insertSheet:()=>({getRange:()=>({setValues(){},setFormula(){}})})
 };
 createdSheets[id]=s;
 return s;
}
let sheetSeq=1;
ctx.SpreadsheetApp={
 create:name=>makeFakeSheet('hub-ss-'+(sheetSeq++),name),
 openById:id=>createdSheets[id],
 newDataValidation:()=>({requireValueInList:()=>({setAllowInvalid:()=>({build:()=>({})})})})
};
ctx.Utilities.formatDate=()=>'2026-12-26';
ctx.setupHub();
const hubCode=sent.at(-1)[2].match(/hub=([a-f0-9-]+)/)[1];
const hubAuth=ctx.handle({schema:4,action:'hubJoin',code:hubCode});
assert.ok(hubAuth.ok&&hubAuth.hubToken);
const foldersRes=ctx.handle({schema:4,action:'folders',token:hubAuth.hubToken});
assert.equal(foldersRes.folders.length,2);
const created=ctx.handle({schema:4,action:'createGroup',token:hubAuth.hubToken,groupName:'ทริปญี่ปุ่น',ownerName:'ปาล์ม',folderId:'f1'});
assert.ok(created.ok&&created.group.id&&created.group.sheetId);
assert.equal(movedTo[0][1],'f1');
const gId=created.group.id,gTok=created.group.token,gSheet=created.group.sheetId;
assert.ok(ctx.handle({schema:4,action:'invite',group:gId,id:gSheet,token:gTok,name:'เมย์',email:'may@gmail.com'}).ok);
const invCode=sent.at(-1)[2].match(/join=([a-f0-9-]+)/)[1];
const joined=ctx.handle({schema:4,action:'join',code:invCode});
assert.equal(joined.group,gId);
assert.equal(joined.groupName,'ทริปญี่ปุ่น');
assert.ok(ctx.handle({schema:4,action:'save',group:gId,id:gSheet,token:gTok,base:'',record:{id:'trip-00001',date:'2026-12-26',type:'expense',description:'ราเม็ง',amount:'400.00',paid_by:'ปาล์ม',split:'ปาล์ม,เมย์',category:'อาหาร',note:'',status:'active',payment_method:'เงินสด',bank:'',source:'App'}}).ok);
const rolled=ctx.handle({schema:4,action:'rollover',group:gId,id:gSheet,token:gTok,newName:'ทริปญี่ปุ่น 2027',carryForward:true});
assert.ok(rolled.ok&&rolled.sheetId!==gSheet&&rolled.carried===1&&rolled.archives.length===1);
const memberAfter=ctx.handle({schema:4,action:'list',group:gId,token:joined.token,supportsTransfer:true});
assert.equal(memberAfter.id,rolled.sheetId);
assert.equal(memberAfter.records.length,1);
assert.equal(memberAfter.records[0].amount,'200.00');
assert.equal(memberAfter.archives.length,1);
console.log('Personal Hub multi-group, folder picker, and rollover carry-forward passed');

// Legacy sheet upgradeTo5000() test
let legacyMax=501,calcMax=501,calcWritten=null,sumUpdated={};
const legacyTx={
 getParent:()=>legacyBook,
 getMaxRows:()=>legacyMax,
 insertRowsAfter:(_,n)=>{legacyMax+=n},
 getRange:()=>({setNumberFormat(){},setDataValidation(){}})
};
const legacyCalc={
 getMaxRows:()=>calcMax,
 insertRowsAfter:(_,n)=>{calcMax+=n},
 getRange:(r,c,h,w)=>typeof r==='string'
  ?{getFormulas:()=>[['=IF(Transactions!C501="transfer",0,COUNTIF(Members!A2:A6,Transactions!F501))','=IF(A501="OK",Transactions!E501,0)',...Array(12).fill('=N501')]]}
  :{setFormulas:rows=>{calcWritten={r,h,rows}}}
};
const legacySum={
 getRange:(r,c)=>typeof r==='string'
  ?{getFormulas:()=>[['','=SUM(Calc!B2:B501)','',''],['=IF(Members!A2="","—",Members!A2)','=SUMIF(Transactions!F2:F501,A5,Calc!B2:B501)','','=ROUND(SUM(Calc!H2:H501),2)']]}
  :{setFormula:f=>{sumUpdated[r+','+c]=f}}
};
const legacyBook={
 getId:()=>'legacy-ss',
 getSheetByName:n=>n==='Transactions'?legacyTx:n==='Calc'?legacyCalc:n==='Summary'?legacySum:n==='Members'?{getRange:()=>({setValues(){}})}:null
};
createdSheets['legacy-ss']=legacyBook;
ctx.LockService={getUserLock:()=>({waitLock(){},releaseLock(){}}),getScriptLock:()=>({waitLock(){},releaseLock(){}})};
ctx.SpreadsheetApp.flush=()=>{};
ctx.sheet=()=>legacyTx;
ctx.props().setProperty('SPREADSHEET_ID','legacy-ss');
ctx.upgradeTo5000();
assert.equal(legacyMax,5001);
assert.equal(calcMax,5001);
assert.equal(calcWritten.r,502);
assert.equal(calcWritten.h,4500);
assert.equal(calcWritten.rows[0][0],'=IF(Transactions!C502="transfer",0,COUNTIF(Members!A2:A6,Transactions!F502))');
assert.equal(calcWritten.rows[4499][0],'=IF(Transactions!C5001="transfer",0,COUNTIF(Members!A2:A6,Transactions!F5001))');
assert.equal(sumUpdated['1,2'],'=SUM(Calc!B2:B5001)');
assert.equal(sumUpdated['2,2'],'=SUMIF(Transactions!F2:F5001,A5,Calc!B2:B5001)');
assert.equal(sumUpdated['2,4'],'=ROUND(SUM(Calc!H2:H5001),2)');
assert.equal(ctx.props().getProperty('LEGACY_MAX_ROWS'),'5000');
console.log('Legacy upgradeTo5000() expansion passed');

// Legacy -> Personal Hub zero-downtime migration test
const migSheet=makeFakeSheet('legacy-mig-ss','ค่าใช้จ่ายบ้าน');
migSheet.getName=()=>'ค่าใช้จ่ายบ้าน';
const migEditors=[{getEmail:()=>'owner@gmail.com'},{getEmail:()=>'member@gmail.com'}];
migSheet.getEditors=()=>migEditors;
const migTx=migSheet.getSheetByName('Transactions');
migTx.getRange(1,1,1,14).setValues(['id date type description amount paid_by split category note status updated_at payment_method bank source'.split(' ')]);
migTx.getRange(2,1,1,14).setValues([['leg-tx-001','2026-12-28','expense','ค่าไฟ','300.00','A','A,B','ค่าบ้าน','','active','2026-12-28T00:00:00Z','โอนเงิน','KBank','App']]);
ctx.DriveApp.getFileById=id=>({
 setShareableByEditors(){},
 moveTo(f){movedTo.push([id,f.getId()])},
 getParents:()=>({hasNext:()=>true,next:()=>({getId:()=>'f2'})})
});
ctx.props().setProperty('SPREADSHEET_ID','legacy-mig-ss');
ctx.props().setProperty('GROUP',JSON.stringify([{name:'A',email:'owner@gmail.com'},{name:'B',email:'member@gmail.com'}]));
ctx.props().setProperty('SESSION_owner@gmail.com','tok-owner-legacy');
ctx.props().setProperty('SESSION_member@gmail.com','tok-member-legacy');
ctx.props().setProperty('CATEGORIES_legacy-mig-ss',JSON.stringify(['อาหาร','ค่าบ้าน']));
ctx.props().deleteProperty('LEGACY_HUB_GROUP');
ctx.sheet=()=>migTx;

// Non-owner cannot migrate
assert.throws(()=>ctx.handle({schema:4,action:'migrateLegacy',id:'legacy-mig-ss',token:'tok-member-legacy',groupName:'บ้านเรา'}),/เฉพาะเจ้าของ/);

// Owner migrates legacy group into Personal Hub
const migRes=ctx.handle({schema:4,action:'migrateLegacy',id:'legacy-mig-ss',token:'tok-owner-legacy',groupName:'บ้านเรา'});
assert.ok(migRes.ok&&!migRes.alreadyMigrated&&migRes.hubToken);
const migGid=migRes.group.id;
assert.equal(migRes.group.name,'บ้านเรา');
assert.equal(migRes.group.sheetId,'legacy-mig-ss');
assert.equal(migRes.group.maxRows,5000);
assert.equal(ctx.props().getProperty('LEGACY_HUB_GROUP'),migGid);

// Idempotent second call does not duplicate Hub group
const countBefore=ctx.hubGroups().length;
const migRes2=ctx.handle({schema:4,action:'migrateLegacy',id:'legacy-mig-ss',token:'tok-owner-legacy',groupName:'บ้านเรา'});
assert.ok(migRes2.ok&&migRes2.alreadyMigrated&&migRes2.group.id===migGid);
assert.equal(ctx.hubGroups().length,countBefore);

// Legacy member syncs WITHOUT group param and auto-receives Hub group + preserved data & categories
const memSync1=ctx.handle({schema:4,action:'list',token:'tok-member-legacy',supportsTransfer:true});
assert.ok(memSync1.ok);
assert.equal(memSync1.group,migGid);
assert.equal(memSync1.groupName,'บ้านเรา');
assert.equal(memSync1.id,'legacy-mig-ss');
assert.equal(memSync1.maxRows,5000);
assert.equal(memSync1.records.length,1);
assert.equal(JSON.stringify(memSync1.categories),JSON.stringify(['อาหาร','ค่าบ้าน']));

// Owner can now roll over the migrated group to a fresh 5,000-row sheet in folder f2
const migRoll=ctx.handle({schema:4,action:'rollover',group:migGid,id:'legacy-mig-ss',token:migRes.group.token,newName:'บ้านเรา 2027',carryForward:true});
assert.ok(migRoll.ok&&migRoll.sheetId!=='legacy-mig-ss'&&migRoll.carried===1&&migRoll.archives.length===1);
assert.equal(movedTo.at(-1)[1],'f2');
createdSheets[migRoll.sheetId].getEditors=()=>migEditors;

// Legacy member syncs again (still with legacy token, no re-invite) and seamlessly lands on the new sheet!
const memSync2=ctx.handle({schema:4,action:'list',token:'tok-member-legacy',supportsTransfer:true});
assert.ok(memSync2.ok);
assert.equal(memSync2.group,migGid);
assert.equal(memSync2.id,migRoll.sheetId);
assert.equal(memSync2.records.length,1);
assert.equal(memSync2.records[0].amount,'150.00');
assert.equal(JSON.stringify(memSync2.categories),JSON.stringify(['อาหาร','ค่าบ้าน']));
assert.equal(memSync2.archives.length,1);
console.log('Legacy-to-Hub zero-downtime migration and post-migration rollover passed');

// Rename group (both app-only and also-rename-sheet) test
let renamedSheetTitle='';
createdSheets[migRoll.sheetId].rename=n=>{renamedSheetTitle=n};
// Non-owner cannot rename group
assert.throws(()=>ctx.handle({schema:4,action:'renameGroup',group:migGid,id:migRoll.sheetId,token:'tok-member-legacy',groupName:'ชื่อใหม่',renameSheet:true}),/เฉพาะเจ้าของ/);
// Owner renames in-app only (renameSheet: false)
const rn1=ctx.handle({schema:4,action:'renameGroup',group:migGid,id:migRoll.sheetId,token:migRes.group.token,groupName:'ค่าบ้านปาล์ม-กุน',renameSheet:false});
assert.ok(rn1.ok&&rn1.groupName==='ค่าบ้านปาล์ม-กุน'&&!rn1.renamedSheet);
assert.equal(renamedSheetTitle,'');
const memAfterRn1=ctx.handle({schema:4,action:'list',group:migGid,token:'tok-member-legacy',supportsTransfer:true});
assert.equal(memAfterRn1.groupName,'ค่าบ้านปาล์ม-กุน');
// Owner renames both in-app and Google Sheets file (renameSheet: true)
const rn2=ctx.handle({schema:4,action:'renameGroup',group:migGid,id:migRoll.sheetId,token:migRes.group.token,groupName:'บ้านเรา 2027 ใหม่',renameSheet:true});
assert.ok(rn2.ok&&rn2.groupName==='บ้านเรา 2027 ใหม่'&&rn2.renamedSheet);
assert.equal(renamedSheetTitle,'บ้านเรา 2027 ใหม่');
console.log('Personal Hub renameGroup (in-app and sheet file) passed');

// Custom unequal splits: validation, save, rename preservation, computeTransfers, and Calc auto-upgrade
const csNorm=ctx.normalize({...direct,id:'cs-row-0001',amount:'500',paid_by:'ปาล์ม',split:'ปาล์ม=300,เมย์=200.00'},names);
assert.equal(csNorm.split,'ปาล์ม=300.00,เมย์=200.00');
// Single-member custom split collapses to plain name
assert.equal(ctx.normalize({...direct,id:'cs-row-0002',amount:'500',paid_by:'ปาล์ม',split:'เมย์=500'},names).split,'เมย์');
// Reject sum mismatch, duplicate, zero, custom settlement, custom transfer
assert.throws(()=>ctx.normalize({...direct,id:'cs-bad-0001',amount:'500',paid_by:'ปาล์ม',split:'ปาล์ม=300,เมย์=100'},names));
assert.throws(()=>ctx.normalize({...direct,id:'cs-bad-0002',amount:'500',paid_by:'ปาล์ม',split:'ปาล์ม=300,ปาล์ม=200'},names));
assert.throws(()=>ctx.normalize({...direct,id:'cs-bad-0003',amount:'500',paid_by:'ปาล์ม',split:'ปาล์ม=500,เมย์=0'},names));
assert.throws(()=>ctx.normalize({...direct,id:'cs-bad-0004',type:'settlement',amount:'200',paid_by:'เมย์',split:'ปาล์ม=200'},names));
assert.throws(()=>ctx.normalize({...direct,id:'cs-bad-0005',type:'transfer',amount:'200',paid_by:'ปาล์ม',split:'ปาล์ม=200'},names));

// computeTransfers with custom split
const csTransfers=ctx.computeTransfers([
 {type:'expense',status:'active',amount:'500.00',paid_by:'ปาล์ม',split:'ปาล์ม=300.00,เมย์=200.00'},
 {type:'expense',status:'active',amount:'1177.00',paid_by:'เมย์',split:'ปาล์ม=470.80,เมย์=706.20'}
],['ปาล์ม','เมย์','ฝน']);
// Palm net: +500 - 300 - 470.80 = -270.80; May net: +1177 - 200 - 706.20 = +270.80
assert.equal(JSON.stringify(csTransfers),JSON.stringify([{from:'ปาล์ม',to:'เมย์',amount:'270.80'}]));

// Member rename preserves "=amount" in custom split cells
let csCells=[['เมย์','เมย์=200.00,ปาล์ม=300.00'],['ปาล์ม','ปาล์ม,เมย์']];
const csFakeRename={getLastRow:()=>3,getParent:()=>ss,getRange:()=>({
 getValues:()=>csCells,getFormulas:()=>[['',''],['','']],clearDataValidations(){},setValues:v=>csCells=v
})};
const csRenameList=[{name:'ปาล์ม',email:'owner@gmail.com'},{name:'เมย์',email:'may@gmail.com'}];
ctx.rename(csFakeRename,csRenameList,{previous:'เมย์',name:'กุน'});
assert.equal(JSON.stringify(csCells),JSON.stringify([['กุน','กุน=200.00,ปาล์ม=300.00'],['ปาล์ม','ปาล์ม,กุน']]));

// showMembers allows invalid (free-form) values ONLY on column G (split)
const dvAllowFlags={};
const dvTx={
 getMaxRows:()=>501,
 getRange:(r,c)=>({setDataValidation:rule=>{dvAllowFlags[c]=rule.allowInvalid}})
};
const dvBook={
 getSheetByName:n=>n==='Transactions'?dvTx:n==='Members'?{getRange:()=>({setValues(){}})}:null
};
const ctx2=vm.createContext({Utilities:{getUuid:()=>require('node:crypto').randomUUID()}});
vm.runInContext(fs.readFileSync('backend/Code.gs','utf8'),ctx2);
let storage2={};
ctx2.PropertiesService={getScriptProperties:()=>({setProperty:(k,v)=>storage2[k]=v,getProperty:k=>storage2[k],deleteProperty:k=>delete storage2[k]})};
ctx2.SpreadsheetApp={
 newDataValidation:()=>({requireValueInList:()=>({setAllowInvalid:flag=>({build:()=>({allowInvalid:flag})})})}),
 flush(){}
};
ctx2.LockService={getUserLock:()=>({waitLock(){},releaseLock(){}}),getScriptLock:()=>({waitLock(){},releaseLock(){}})};
ctx2.showMembers(dvBook,[{name:'ปาล์ม'},{name:'กุน'}],500);
assert.equal(dvAllowFlags[7],true);  // column G (split) allows custom "Name=Amount"
assert.equal(dvAllowFlags[6],false); // column F (paid_by) remains strict
assert.equal(dvAllowFlags[3],false); // column C (type) remains strict

// Automatic one-time Calc formula upgrade triggered on first custom split or income save
let calcAFormulas=null,calcCGFormulas=null,calcHLFormulas=null,calcWrites=0;
const csCalcSheet={
 getMaxRows:()=>11,
 getRange:(r,c,h,w)=>({
  setFormulas:f=>{
   calcWrites++;
   if(c===1&&w===1)calcAFormulas=f;
   if(c===3&&w===5)calcCGFormulas=f;
   if(c===8&&w===5)calcHLFormulas=f;
  }
 })
};
const csTxRows=[];
const csAutoBook={
 getId:()=>'calc-auto-ss',
 getSheetByName:n=>n==='Transactions'?csAutoTx:n==='Calc'?csCalcSheet:n==='Members'?{getRange:()=>({setValues(){}})}:null
};
const csAutoTx={
 getLastRow:()=>csTxRows.length+1,
 getMaxRows:()=>11,
 getParent:()=>csAutoBook,
 getRange:(r,c)=>({
  getValues:()=>csTxRows.map(x=>x.slice()),
  setValues:([v])=>{csTxRows[r-2]=v},
  setValue:v=>{csTxRows[r-2][c-1]=v},
  setDataValidation(){}
 })
};
const csAutoNames=['ปาล์ม','กุน'];
// Equal split save must NOT trigger Calc upgrade
assert.ok(ctx2.save(csAutoTx,ctx2.read(csAutoTx,csAutoNames),{id:'auto-eq-0001',date:'2026-12-31',type:'expense',description:'กาแฟ',amount:'100.00',paid_by:'ปาล์ม',split:'ปาล์ม,กุน',category:'อาหาร',note:'',status:'active',payment_method:'เงินสด',bank:'',source:'App'},'',10).ok);
assert.equal(calcWrites,0);
assert.equal(storage2['SHEET_CALC_V2_calc-auto-ss'],undefined);
// First custom split save MUST trigger Calc upgrade once (A, C:G, and H:L)
assert.ok(ctx2.save(csAutoTx,ctx2.read(csAutoTx,csAutoNames),{id:'auto-cs-0002',date:'2026-12-31',type:'expense',description:'หมูกระทะ',amount:'500.00',paid_by:'ปาล์ม',split:'ปาล์ม=300.00,กุน=200.00',category:'อาหาร',note:'',status:'active',payment_method:'โอนเงิน',bank:'SCB',source:'App'},'',10).ok);
assert.equal(calcWrites,3);
assert.equal(storage2['SHEET_CALC_V2_calc-auto-ss'],'1');
assert.equal(calcAFormulas.length,10);
assert.equal(calcCGFormulas.length,10);
assert.equal(calcHLFormulas.length,10);
assert.equal(calcCGFormulas[0].length,5);
assert.equal(calcHLFormulas[0].length,5);
assert.ok(calcAFormulas[0][0].includes('FIND("=",M2)')&&calcAFormulas[0][0].includes('Transactions!C2="income"'));
assert.ok(calcCGFormulas[0][0].includes('FIND("=",M2)')&&calcCGFormulas[0][0].includes('Members!A2'));
assert.ok(calcHLFormulas[0][0].includes('Transactions!C2="income"')&&calcHLFormulas[0][0].includes('Transactions!C2="transfer"'));
// Second custom split or income save must skip redundant Calc rewrite
assert.ok(ctx2.save(csAutoTx,ctx2.read(csAutoTx,csAutoNames),{id:'auto-cs-0003',date:'2026-12-31',type:'expense',description:'ชาบู',amount:'600.00',paid_by:'กุน',split:'ปาล์ม=250.00,กุน=350.00',category:'อาหาร',note:'',status:'active',payment_method:'โอนเงิน',bank:'KBank',source:'App'},'',10).ok);
assert.equal(calcWrites,3);
console.log('Custom unequal splits, rename preservation, allowInvalid, and Calc auto-upgrade passed');

// Income (Type A): normalize, exclusion from computeTransfers, supportsIncome filter, incomeCategories API, and Calc upgrade on first income save
const incNorm=ctx.normalize({...direct,id:'inc-row-0001',type:'income',description:'เงินเดือน',amount:'42000',paid_by:'ปาล์ม',split:'ปาล์ม',category:'เงินเดือน'},names);
assert.equal(incNorm.type,'income');
assert.equal(incNorm.amount,'42000.00');
assert.equal(incNorm.split,'ปาล์ม');
// Income rejects different recipient, multiple split, or custom '='
assert.throws(()=>ctx.normalize({...direct,id:'inc-bad-0001',type:'income',amount:'42000',paid_by:'ปาล์ม',split:'เมย์'},names));
assert.throws(()=>ctx.normalize({...direct,id:'inc-bad-0002',type:'income',amount:'42000',paid_by:'ปาล์ม',split:'ปาล์ม,เมย์'},names));
assert.throws(()=>ctx.normalize({...direct,id:'inc-bad-0003',type:'income',amount:'42000',paid_by:'ปาล์ม',split:'ปาล์ม=42000'},names));
// computeTransfers completely ignores income
const incTransfers=ctx.computeTransfers([
 {type:'expense',status:'active',amount:'400.00',paid_by:'ปาล์ม',split:'ปาล์ม,เมย์'},
 {type:'income',status:'active',amount:'42000.00',paid_by:'ปาล์ม',split:'ปาล์ม'},
 {type:'income',status:'active',amount:'30000.00',paid_by:'เมย์',split:'เมย์'}
],['ปาล์ม','เมย์']);
assert.equal(JSON.stringify(incTransfers),JSON.stringify([{from:'เมย์',to:'ปาล์ม',amount:'200.00'}]));
// Save income & incomeCategories via Personal Hub handle() + verify supportsIncome backward compatibility
assert.ok(ctx.handle({schema:4,action:'save',group:migGid,id:migRoll.sheetId,token:migRes.group.token,base:'',record:{id:'hub-inc-0001',date:'2026-12-31',type:'income',description:'เงินเดือน ธ.ค.',amount:'42000.00',paid_by:'A',split:'A',category:'เงินเดือน',note:'',status:'active',payment_method:'โอนเงิน',bank:'KBank',source:'App'}}).ok);
assert.ok(ctx.handle({schema:4,action:'incomeCategories',group:migGid,id:migRoll.sheetId,token:migRes.group.token,base:[],categories:['เงินเดือน','โบนัส','ปันผล']}).ok);
const oldClientList=ctx.handle({schema:4,action:'list',group:migGid,token:'tok-member-legacy',supportsTransfer:true});
assert.equal(oldClientList.records.some(r=>r.type==='income'),false);
const newClientList=ctx.handle({schema:4,action:'list',group:migGid,token:'tok-member-legacy',supportsTransfer:true,supportsIncome:true});
assert.equal(newClientList.records.some(r=>r.type==='income'&&r.id==='hub-inc-0001'),true);
assert.equal(JSON.stringify(newClientList.incomeCategories),JSON.stringify(['เงินเดือน','โบนัส','ปันผล']));
console.log('Income Type A, supportsIncome compatibility, and shared incomeCategories passed');

// saveBatch: bulk append in 1 setValues, update existing, idempotent retry, and conflict isolation
const batchRes=ctx.handle({
 schema:4,action:'saveBatch',group:migGid,id:migRoll.sheetId,token:migRes.group.token,
 records:[
  {base:'',record:{id:'batch-cc-0001',date:'2026-12-26',type:'expense',description:'TOPS MARKET',amount:'1420.00',paid_by:'A',split:'A',category:'อาหาร',note:'',status:'active',payment_method:'บัตรเครดิต',bank:'KBank',source:'App'}},
  {base:'',record:{id:'batch-cc-0002',date:'2026-12-25',type:'expense',description:'STARBUCKS',amount:'165.00',paid_by:'A',split:'A',category:'อาหาร',note:'',status:'active',payment_method:'บัตรเครดิต',bank:'KBank',source:'App'}},
  {base:'stale-ver',record:{id:'batch-cc-0003',date:'2026-12-24',type:'expense',description:'STALE',amount:'99.00',paid_by:'A',split:'A',category:'อาหาร',note:'',status:'active',payment_method:'บัตรเครดิต',bank:'KBank',source:'App'}}
 ]
});
assert.ok(batchRes.ok);
assert.equal(JSON.stringify(batchRes.saved),JSON.stringify(['batch-cc-0001','batch-cc-0002']));
assert.equal(JSON.stringify(batchRes.conflicts),JSON.stringify(['batch-cc-0003']));
assert.equal(batchRes.failed.length,0);
const afterBatchList=ctx.handle({schema:4,action:'list',group:migGid,token:migRes.group.token,supportsTransfer:true,supportsIncome:true});
assert.ok(afterBatchList.records.some(r=>r.id==='batch-cc-0001'&&r.amount==='1420.00'));
assert.ok(afterBatchList.records.some(r=>r.id==='batch-cc-0002'&&r.amount==='165.00'));
// Idempotent retry + update of an existing row in the same batch
const existingVer=afterBatchList.records.find(r=>r.id==='batch-cc-0002').version;
const batchRes2=ctx.handle({
 schema:4,action:'saveBatch',group:migGid,id:migRoll.sheetId,token:migRes.group.token,
 records:[
  {base:'',record:{id:'batch-cc-0001',date:'2026-12-26',type:'expense',description:'TOPS MARKET',amount:'1420.00',paid_by:'A',split:'A',category:'อาหาร',note:'',status:'active',payment_method:'บัตรเครดิต',bank:'KBank',source:'App'}},
  {base:existingVer,record:{id:'batch-cc-0002',date:'2026-12-25',type:'expense',description:'STARBUCKS CENTRAL',amount:'180.00',paid_by:'A',split:'A',category:'อาหาร',note:'',status:'active',payment_method:'บัตรเครดิต',bank:'KBank',source:'App'}}
 ]
});
assert.ok(batchRes2.ok);
assert.equal(JSON.stringify(batchRes2.saved),JSON.stringify(['batch-cc-0001','batch-cc-0002']));
const afterBatchList2=ctx.handle({schema:4,action:'list',group:migGid,token:migRes.group.token,supportsTransfer:true,supportsIncome:true});
assert.equal(afterBatchList2.records.find(r=>r.id==='batch-cc-0002').amount,'180.00');
console.log('saveBatch bulk append, update, idempotent retry, and conflict isolation passed');

// 5,000-row sheet must NOT rewrite Calc formulas (prevents Google Sheets 503 backendError) while still setting flag & validations
let bigCalcWrites=0,bigDvWrites=0;
const bigCalcSheet={getMaxRows:()=>5001,getRange:()=>({setFormulas:()=>{bigCalcWrites++}})};
const bigTxRows=[];
const bigBook={
 getId:()=>'big-5000-ss',
 getSheetByName:n=>n==='Transactions'?bigTx:n==='Calc'?bigCalcSheet:n==='Members'?{getRange:()=>({setValues(){}})}:null
};
const bigTx={
 getLastRow:()=>bigTxRows.length+1,
 getMaxRows:()=>5001,
 getParent:()=>bigBook,
 getRange:(r,c)=>({
  getValues:()=>bigTxRows.map(x=>x.slice()),
  setValues:([v])=>{bigTxRows[r-2]=v},
  setValue:v=>{bigTxRows[r-2][c-1]=v},
  setDataValidation:()=>{bigDvWrites++}
 })
};
assert.ok(ctx2.save(bigTx,ctx2.read(bigTx,csAutoNames),{id:'big-inc-0001',date:'2027-01-01',type:'income',description:'เงินเดือน',amount:'50000.00',paid_by:'ปาล์ม',split:'ปาล์ม',category:'เงินเดือน',note:'',status:'active',payment_method:'โอนเงิน',bank:'KBank',source:'App'},'',5000).ok);
assert.equal(bigCalcWrites,0);
assert.ok(bigDvWrites>0);
assert.equal(storage2['SHEET_CALC_V2_big-5000-ss'],'1');
console.log('5,000-row Calc overload protection passed');

// recoverSheet: replaces an unreadable/503 sheet without calling sheetById() on the broken sheet, preserves categories, and allows saveBatch recover:true with source='Sheet'
const recRes=ctx.handle({schema:4,action:'recoverSheet',group:migGid,token:migRes.group.token,newName:'Froome_Hub'});
assert.ok(recRes.ok&&recRes.sheetId&&recRes.sheetId!==migRoll.sheetId);
assert.equal(storage['SHEET_CALC_V2_'+recRes.sheetId],'1');
assert.ok(storage['INCOME_CATEGORIES_'+recRes.sheetId].includes('เงินเดือน'));
const recUpload=ctx.handle({
 schema:4,action:'saveBatch',group:migGid,id:recRes.sheetId,token:migRes.group.token,recover:true,
 records:[
  {base:'',record:{id:'rec-row-0001',date:'2026-12-30',type:'expense',description:'จากชีตเดิม',amount:'500.00',paid_by:'A',split:'A',category:'อาหาร',note:'',status:'active',payment_method:'เงินสด',bank:'',source:'Sheet'}},
  {base:'',record:{id:'rec-row-0002',date:'2026-12-31',type:'income',description:'เงินเดือน',amount:'42000.00',paid_by:'A',split:'A',category:'เงินเดือน',note:'',status:'active',payment_method:'โอนเงิน',bank:'KBank',source:'App'}}
 ]
});
assert.ok(recUpload.ok&&recUpload.saved.length===2&&recUpload.failed.length===0);
const recList=ctx.handle({schema:4,action:'list',group:migGid,token:'tok-member-legacy',supportsTransfer:true,supportsIncome:true});
assert.equal(recList.id,recRes.sheetId);
assert.equal(recList.records.length,2);
assert.ok(recList.records.some(r=>r.id==='rec-row-0001'&&r.source==='Sheet'));
console.log('recoverSheet and recovery saveBatch passed');

// Structured error codes, lock-free read-only list, and values-only backupAllGroups
assert.equal(ctx.classifyErrorCode(new Error('LockService timeout waiting for lock')),'LOCK_TIMEOUT');
assert.equal(ctx.classifyErrorCode(new Error('Service spreadsheets timed out (503)')),'SHEET_UNAVAILABLE');
assert.equal(ctx.classifyErrorCode(new Error('ตรวจสิทธิ์')),'AUTH_FAILED');
assert.equal(ctx.classifyErrorCode(new Error('อัปเดตแอป')),'UPDATE_REQUIRED');
assert.equal(ctx.classifyErrorCode(new Error('amount')),'VALIDATION_ERROR');
ctx.ContentService={MimeType:{JSON:'application/json'},createTextOutput:s=>({setMimeType(){return{getContent:()=>s}}})};
const badPostOut=JSON.parse(ctx.doPost({postData:{contents:JSON.stringify({schema:4,action:'list',group:migGid,token:'bad-tok'})}}).getContent());
assert.equal(badPostOut.code,'AUTH_FAILED');
const bakRes=ctx.backupAllGroups();
assert.ok(bakRes.ok&&bakRes.backups.length>=1&&bakRes.backups.every(b=>b.backupId&&b.group));
console.log('Structured error codes, lock-free list, and values-only backupAllGroups passed');








// 0.10.2/3 share the same server. Simulate an interrupted restore and lost acknowledgements.
const crypto=require('node:crypto');
Object.assign(ctx.Utilities,{DigestAlgorithm:{SHA_256:1},Charset:{UTF_8:1},
 computeDigest:(_,s)=>crypto.createHash('sha256').update(s).digest(),base64EncodeWebSafe:b=>b.toString('base64url')});
const inventory={};
ctx.CacheService={getScriptCache:()=>({get:k=>inventory[k],put:(k,v)=>inventory[k]=v,putAll:o=>Object.assign(inventory,o),getAll:ks=>Object.fromEntries(ks.map(k=>[k,inventory[k]]))})};
const ownerCall=(action,extra={})=>ctx.handle({schema:4,token:migRes.group.token,group:migGid,action,opening:true,supportsTransfer:true,supportsIncome:true,...extra});
const current=ownerCall('list',{delta:true});
assert.equal(current.records.length,2);
const same=ownerCall('list',{delta:true,cursor:current.cursor});
assert.equal(same.partial,true); assert.equal(same.records.length,0);
const job={job:crypto.randomUUID(),id:current.id,count:2,total:4250000};
const staged=ownerCall('stageRecovery',job);
assert.notEqual(staged.sheetId,current.id);
assert.equal(ownerCall('stageRecovery',job).sheetId,staged.sheetId);
const upload=r=>ownerCall('uploadRecovery',{...job,records:[{record:r,base:''}]});
assert.ok(upload(current.records[0]).ok);
assert.ok(upload(current.records[0]).ok);
assert.equal(ownerCall('list').id,current.id);
assert.throws(()=>ownerCall('finishRecovery',{...job,versions:[]}));
assert.ok(upload(current.records[1]).ok);
const versions=current.records.map(r=>JSON.parse(r.version));
assert.throws(()=>ownerCall('finishRecovery',{...job,versions:[[],[]]}));
assert.ok(ownerCall('finishRecovery',{...job,versions}).done);
assert.ok(ownerCall('finishRecovery',{...job,versions}).done);
assert.equal(ownerCall('list').id,staged.sheetId);
const beforeEdit=ownerCall('list',{delta:true});
const preview=ownerCall('previewRollover',{id:staged.sheetId});
const tx=createdSheets[staged.sheetId].getSheets()[0];
tx.getRange(2,5).setValue(123);
const changed=ownerCall('list',{delta:true,cursor:beforeEdit.cursor});
assert.equal(changed.records.length,1);assert.equal(changed.records[0].amount,'123.00');
assert.throws(()=>ownerCall('rollover',{id:staged.sheetId,revision:preview.revision}));
tx.getRange(2,1).setValues([Array(14).fill('')]);
const removed=ownerCall('list',{delta:true,cursor:changed.cursor});
assert.deepEqual([...removed.removed],[current.records[0].id]);
assert.equal(ownerCall('list',{delta:true,cursor:'expired'}).records.length,1);
assert.equal(ctx.handle({schema:4,action:'list',group:gId,token:gTok,opening:true}).records[0].type,'opening');
assert.equal(memberAfter.records[0].type,'settlement');
console.log('Verified opening balances, recovery interruption, retry, rollover revision, deltas and cache miss');
