"""Optional rebuild of the static display subset. Usage: python tools/subset_title.py work/serif.ttf"""
from pathlib import Path
from fontTools import subset
from fontTools.ttLib import TTFont
from fontTools.varLib.instancer import instantiateVariableFont
import sys, hashlib
source=Path(sys.argv[1])
assert hashlib.sha256(source.read_bytes()).hexdigest()=="050080d9255a86808f2945bffac582b31ef32bc36411ce29563b4961670c66f9"
target=Path(__file__).resolve().parents[1]/"app/src/main/res/font/shiwen_display.ttf"
if target.exists():raise SystemExit("Choose an empty output path")
target.parent.mkdir(parents=True,exist_ok=True)
font=TTFont(source)
chars="".join(chr(i) for i in range(32,127))+"，。％·！“”《》？「」一、拾问厘续巩界藏疑课谱档"
chars+=b''.join(bytes([x,y]) for x in range(0xb0,0xf8) for y in range(0xa1,0xff)).decode('gb2312',errors='ignore')
options=subset.Options()
options.name_IDs=["*"]
options.name_languages=["*"]
sub=subset.Subsetter(options=options)
sub.populate(text=chars)
sub.subset(font)
instantiateVariableFont(font,{'wght':720},inplace=True)
for n in font['name'].names:
    title={1:'Shiwen Display',2:'Bold',3:'Shiwen Display Bold v1',4:'Shiwen Display Bold',
           6:'ShiwenDisplay-Bold',16:'Shiwen Display',17:'Bold'}.get(n.nameID)
    if title:n.string=title.encode(n.getEncoding())
font.save(target)
print(target.name,target.stat().st_size)
