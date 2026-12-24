"""Synthetic OCR experiment. Run from repo root with Pillow and Tesseract 5."""
import os, re, io
import subprocess
from PIL import Image, ImageDraw, ImageFont

os.environ['OMP_THREAD_LIMIT'] = '1'
def read(image, mode, lang='tha+eng'):
    buf = io.BytesIO()
    image.save(buf,format='PNG')
    cmd = ['tesseract', 'stdin', 'stdout', '--tessdata-dir',
           'app/src/main/assets/tessdata', '-l', lang, '--psm', str(mode)]
    return ' '.join(subprocess.check_output(cmd, input=buf.getvalue(), stderr=subprocess.DEVNULL).decode().split())

for size in [16, 24, 32]:
    font = ImageFont.truetype('/usr/share/fonts/truetype/noto/NotoSansThai-Regular.ttf', size)
    latin = ImageFont.truetype('/usr/share/fonts/truetype/noto/NotoSans-Regular.ttf', size)
    for i, month in enumerate('ม.ค. ก.พ. มี.ค. เม.ย. พ.ค. มิ.ย. ก.ค. ส.ค. ก.ย. ต.ค. พ.ย. ธ.ค.'.split(),1):
        im = Image.new('L', (640, 960), 255)
        draw = ImageDraw.Draw(im)
        for y, label in [(70,'โอนเงินสำเร็จ'), (165,f'17 {month} 69, 09:29 น.'), (260,'990.00'), (540,'ธนาคาร')]:
            runs = [(v,font if v[0] >= 'ก' else latin) for v in re.findall('[ก-๙]+|[^ก-๙]+',label)]
            x = 320 - sum(f.getlength(v) for v,f in runs)/2
            for v,f in runs:
                draw.text((x,y),v,font=f,fill=155 if y==165 else 40,anchor='ls')
                x += f.getlength(v)
        top = im.crop((0,0,640,480)).resize((1280,960),Image.Resampling.BILINEAR)
        line = top.crop((180,265,1100,395))
        print(f'2026-{i:02d}-17',read(im,3),read(top,11),read(line,7),read(line,7,'tha'),sep='\t',flush=True)
