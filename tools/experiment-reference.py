"""Produce independent numeric expectations from known roots and analytic signals.

Run with Python 3.10+. To regenerate: python tools/experiment-reference.py --write
The clients only see the expanded coefficients, never the factors used here.
"""
import json
import math
import random
import sys
from fractions import Fraction as F
from pathlib import Path

rng = random.Random(71024)
cases = []
for degree in range(1,7):
    for _ in range(18):
        roots = [F(rng.randint(-8,8),2) for _ in range(degree)]
        poly = [F(rng.choice([-2,-1,1,2]))]
        for x in roots:
            out = [F(0)]*(len(poly)+1)
            for j,c in enumerate(poly):
                out[j] -= c*x
                out[j+1] += c
            poly = out
        terms = [format(float(c),'+.6f').rstrip('0').rstrip('.')+('*x^'+str(j) if j else '') for j,c in enumerate(poly) if c]
        a,b,t = [F(rng.randint(-10,10),2) for _ in range(3)]
        low,high = sorted((a,b))
        cuts = sorted(set([low,high]+[x for x in roots if low<x<high]))
        def area(l,r):
            return sum(c*(r**i-l**i)/i for i,c in enumerate(poly,1))
        net = area(a,b)
        geometric = sum(abs(area(l,r)) for l,r in zip(cuts,cuts[1:]))
        slope = sum(j*poly[j]*t**(j-1) for j in range(1,len(poly)))
        cases.append(['CURVE',[''.join(terms)]+[str(float(x)) for x in (a,b,t)],list(map(float,(net,geometric,slope)))])
for _ in range(32):
    a,b,x,y=rng.choices(range(-8,9),k=4)
    c,d,e,f,g,h=rng.choices(range(-8,9),k=6)
    # Explicitly multiply matrices first. The app transforms the vector twice.
    ba=[(e*a+f*c)*x+(e*b+f*d)*y,(g*a+h*c)*x+(g*b+h*d)*y]
    ab=[(a*e+b*g)*x+(a*f+b*h)*y,(c*e+d*g)*x+(c*f+d*h)*y]
    cases.append(['MATRIX',[f'{a} {b} {c} {d}',f'{e} {f} {g} {h}',str(x),str(y)],ba+ab])
for _ in range(24):
    r,c,hz=rng.randint(1,200),rng.randint(1,40)/100,rng.randint(25,1900)
    impedance=1/(2j*math.pi*hz*c*1e-6)
    output=impedance/(r*1000+impedance)
    cases.append(['CIRCUIT',[str(r),str(c),str(hz),'4096',''],[1/(2*math.pi*r*1000*c*1e-6),abs(output)]])
for _ in range(16):
    a,b=rng.randint(-100,100),rng.randint(-100,100)
    cases.append(['MOTION',[str(a),str(b)],[a+b,abs(a)+abs(b)]])
folder = Path(__file__).resolve().parents[1] / 'core/src/test/resources'
target = folder / 'experiment-reference.json'
assert target.resolve()==target and folder.resolve()==folder
if '--write' in sys.argv:
    folder.mkdir(exist_ok=True,parents=True)
    with target.open('x',encoding='utf-8',newline='\n') as f:
        f.write('[\n'+',\n'.join(json.dumps(row,separators=(',',':')) for row in cases)+'\n]\n')
assert json.loads(target.read_text(encoding='utf-8')) == cases
print('Independent numeric cases:',len(cases))
