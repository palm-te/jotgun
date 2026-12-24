"""Build the v3.1 template using the same migration as a deployed Sheet."""
from pathlib import Path
import subprocess, json
from openpyxl import load_workbook
book=load_workbook('HarnGun-Sample-v3.xlsx')
calc=book['Calc']
cells=[calc[f'{col}{i}'] for i in range(2,502) for col in 'AHIJKL']
js=Path('backend/Code.gs').read_text()+"""
const rows=JSON.parse(require('fs').readFileSync(0,'utf8'));
console.log(JSON.stringify(rows.map(([f,i,v])=>{
 const updated=transferFormula(f,i,v);
 if(updated!==transferFormula(updated,i,v))throw Error('not idempotent');
 return updated
})));
"""
formulas=json.loads(subprocess.check_output(['node','-e',js],input=json.dumps([[c.value,c.row,c.column==1] for c in cells]).encode()))
for c,f in zip(cells,formulas,strict=True):
 assert f.endswith(','+c.value[1:]+')') and f.startswith(f'=IF(Transactions!C{c.row}="transfer",')
 if c.column!=1:assert f.startswith(f'=IF(Transactions!C{c.row}="transfer",0,')
 c.value=f
for rule in book['Transactions'].data_validations.dataValidation:
 if str(rule.sqref)=='C2:C501':rule.formula1='"expense,settlement,transfer"'
book['Guide']['B5']='expense = ค่าใช้จ่าย • settlement = คืนเงิน • transfer = โอนระหว่างบัญชีตนเอง'
book['Guide']['B8']='ค่าใช้จ่ายเลือกคนหาร • คืนเงินเลือกผู้รับ • transfer เลือกชื่อเดียวกับผู้จ่าย'
book.save('HarnGun-Sample-v3.1.xlsx')
