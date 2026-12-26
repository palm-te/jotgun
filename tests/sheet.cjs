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
ctx.LockService={getScriptLock:()=>({waitLock(){},releaseLock(){}})};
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


