from openpyxl import load_workbook
from pathlib import Path

paths=[
 Path(r'C:/Users/Long0/Downloads/LUMI_Danh_gia_AI_Tao_De_KetQua_2026-12-01_025041.xlsx'),
 Path(r'C:/Users/Long0/Downloads/LUMI_Danh_gia_AI_Chatbot_v2_KetQua_2026-11-27_1907.xlsx'),
]
for path in paths:
 print('\nFILE',path.name)
 wb=load_workbook(path,read_only=True,data_only=True)
 for ws in wb.worksheets:
  print('SHEET',ws.title,'size',ws.max_row,ws.max_column)
  n=0
  for row in ws.iter_rows():
   vals=[f'{c.column_letter}:{str(c.value)[:115]}' for c in row if c.value is not None]
   if not vals:continue
   print(' ',row[0].row,' | '.join(vals[:9]))
   n+=1
   if n>=14:break
