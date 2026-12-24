"""Run from the project root with Python openpyxl and Node installed."""
import json
import subprocess
import openpyxl

book = openpyxl.load_workbook("HarnGun-Sample-v3.1.xlsx")
tx = book["Transactions"]
schema = json.loads(subprocess.check_output([
    "node", "-e",
    "eval(require('fs').readFileSync('backend/Code.gs','utf8')+';console.log(JSON.stringify({keys,choices}))')"
]))
headers = [cell.value for cell in tx[1]]
assert headers == schema["keys"]
seen = set()
for rule in tx.data_validations.dataValidation:
    span = next(iter(rule.sqref.ranges))
    name = headers[span.min_col-1]
    assert span.min_row == 2 and span.max_row == 501
    assert set(rule.formula1.strip('"').split(',')) == set(schema["choices"][name]), name
    seen.add(name)
assert seen == set(schema["choices"])
print("All v3.1 columns and dropdowns match")
from pathlib import Path
import re
rules = Path("app/src/main/java/th/co/harngun/Rules.java").read_text()
for array, key in [("banks", "bank"), ("methods", "payment_method")]:
    snippet = re.search(array + r"\s*=\s*\{([^}]+)\}", rules).group(1)
    options = [s for s in json.loads("[" + snippet + "]") if s]
    assert options == schema["choices"][key], (options, key)
print("Android bank and payment options match the sheet and API")
