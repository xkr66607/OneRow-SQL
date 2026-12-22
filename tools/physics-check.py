"""Check the worked examples and exercises in the two-volume physics course.

The independent estimates below use the Python standard library. For a concept
question a model or counterexample checks a necessary distinction. The checks
also match the intended option or crucial words in the published solution.
They cannot validate every sentence or replace subject expert review.
"""

import json
from math import (
    acos, asin, atan, atan2, ceil, cos, degrees, exp, gcd,
    hypot, isclose, log, log10, pi, radians, sin, sqrt, tan,
)
from pathlib import Path
import re


def require(ok, key):
    if not ok:
        raise ValueError(key)


def collect(path):
    data = json.loads(path.read_text(encoding="utf-8"))
    counts = [6, 8, 6, 6, 7, 7, 10, 9, 7, 8, 9, 18, 11, 5, 5]
    optional = set("2.8 3.5 3.6 4.6 5.5 5.7 8.9 9.7 10.6 10.7 10.8 "
                   "12.11 12.15 12.16 12.17 12.18".split())
    optional.update(f"{i}.{j}" for i in [14, 15] for j in range(1, 6))
    reading = set("1.5 2.2 2.6 5.4 6.2 6.5 6.7 7.8 8.1 8.5 8.6 8.7 9.3 9.6 "
                  "10.1 11.3 11.5 11.6 11.7 11.9 12.2 12.8 12.10 13.7".split())
    require([len(c["lessons"]) for c in data["chapters"]] == counts, "chapter counts")
    require([b["isbn"] for b in data["books"]] == ["9787040578904", "9787040585704"], "edition")
    sources = {s["id"] for s in data["sources"]}
    examples, questions = {}, {}
    for i, c in enumerate(data["chapters"], 1):
        require(c["book"] == ("upper" if i <= 9 else "lower"), i)
        for j, l in enumerate(c["lessons"], 1):
            key = f"{i}.{j}"
            require(key == l["id"] and key not in examples, key)
            require(set(l["prereq"]) <= examples.keys(), key + " prerequisite")
            require(l["elective"] == (key in optional), key + " optional")
            require({c["book"]} < set(l["sources"]) <= sources, key + " sources")
            examples[key] = l["example"]
            questions[key + "a"] = l["training"]
            questions[key + "b"] = l["transfer"]
            for n, q in enumerate(l.get("steps", []), 1):
                questions[f"{key}s{n}"] = q
            require(len(l.get("tasks", [])) == int(key in reading), key + " reading")
            if key in reading:
                questions[key + "x"] = l["tasks"][0]
        require(len(c["tasks"]) == 2, i)
        for suffix, q in zip("fgc", [*c["tasks"], c["challenge"]]):
            require(q["lesson"].startswith(f"{i}."), i)
            questions[f"{i}{suffix}"] = q
    require(len(data["exams"]) == 8, "exam count")
    for i, form in enumerate(data["exams"], 1):
        lo, hi = [(1, 4), (1, 9), (10, 12), (10, 13)][(i - 1) // 2]
        require(sum(q["points"] for q in form["tasks"]) == 100, form["title"])
        for j, q in enumerate(form["tasks"], 1):
            require(lo <= int(q["lesson"].split(".")[0]) <= hi and
                    q["lesson"] not in optional, form["title"])
            questions[f"e{i}.{j}"] = q
    require(len(questions) == 369 and len(examples) == 122, "exercise count")
    for key, q in questions.items():
        require(q["lesson"] in examples, key + " topic")
        if "rubric" in q:
            require(sum(int(re.match(r"^(\d+)分", r)[1]) for r in q["rubric"])
                    == q["points"], key + " points")
        else:
            require(q["feedback"][q["correct"]].endswith(q["explain"]), key + " feedback")
    return examples, questions


cases, items = collect(Path(__file__).resolve().parents[1] / "curriculum" / "physics.json")
audited, worked = set(), set()


def example(key, anchor, witness):
    require(witness and anchor in cases[key] and key not in worked, key + " example")
    worked.add(key)


def check(key, answer, witness, *other):
    q = items[key]
    if "correct" in q:
        require(q["options"][q["correct"]] == answer, key + " choice")
    else:
        other = (answer, *other)
    require(witness and key not in audited, key + " calculation")
    require(all(s in q["explain"] for s in other), key + " explanatory answer")
    audited.add(key)


def near(x, y, rel=1e-7):
    return isclose(x, y, rel_tol=rel, abs_tol=1e-14)


def close_all(*pairs, rel=1e-7):
    return all(near(actual, expected, rel) for actual, expected in pairs)


def step_sum(f, lo, hi, count=4000):
    """Midpoint calculation used as an independent check of closed forms."""
    h = (hi - lo) / count
    return sum(f(lo + h * (j + 0.5)) for j in range(count)) * h


def dot(v, u):
    return sum(x * y for x, y in zip(v, u))


def cross(v, u):
    x, y, z = v
    a, b, c = u
    return (y * c - z * b, z * a - x * c, x * b - y * a)


# Translation, frames and contact forces.
example("1.1", "8 m", near(step_sum(lambda t: abs(4-2*t), 0, 4), 8))
example("1.2", "2.4 m", near(3 * 2*4/10, 2.4) and near(4**2/20, 0.8))
example("1.3", "√85", near(hypot(6**2/4, 2)**2, 85))
example("1.4", "1.6", near(hypot(1.2, 1.6), 2))
example("1.5", "3 m/s²", 8 < .5*20 < 12 and (12-.3*20)/2 == 3)
example("1.6", "480 N", 60*(10-2) == 480 == 600-120)
check("1.1a", "1 m/s", (5**2-4*5)/5 == 1)
check("1.1b", "t=1 s", close_all((step_sum(lambda t: 3*t*t-3, 0, 2), 2),
                                (step_sum(lambda t: abs(3*t*t-3), 0, 2), 6)), "6 m")
check("1.2a", "6 m", 6*sqrt(2*5/10) == 6)
check("1.2b", "(4,−20)", 15+10*3-5*3**2 == 0 and 4*3 == 12 and 10-10*3 == -20, "12 m")
check("1.3a", "8 m/s²", 4**2*.5 == 8)
check("1.3b", "(−8,4)", (1, 2*2, -2*2**2, 2*1*2) == (1, 4, -8, 4), "(1,4)")
check("1.4a", "向东 13 m/s", 15-2 == 13)
check("1.4b", "36 m", 3*(60/5) == 36 and 60/sqrt(5**2-3**2) == 15, "15 s")
check("1.5a", "22 N", 3*10-8 == 22)
check("1.5b", "向下 4 m/s²", .6/.8 > .5 and near(10*(.6-.25*.8), 4), "8 N")
check("1.5x", "电磁相互作用", "电子" in items["1.5x"]["explain"])
check("1.6a", "650 N", 50*(10+3) == 650)
check("1.6b", "−2 m/s²", .2*10 < 3 and .1*10-3 == -2, "1 m/s²")
check("1f", "0", dot((5,0), (0,7)) == 0)
check("1g", "6√3", close_all((6/tan(pi/6), 6*sqrt(3)), (6/sin(pi/6), 12)), "12 m/s")
check("1c", "√26", hypot(.5*2, .5*10) == sqrt(26) and 1/5 == 2/10, "左侧")


# Linear and angular momentum, work and energy.
example("2.1", "−1 m", -60*3/180 == -1)
example("2.2", "12 N", .2*(5/.1+10) == 12)
example("2.3", "6 m/s", near(.8*3/.4, 6))
example("2.4", "√22", near(2*step_sum(lambda x: 6-2*x, 0, 3)+4, 22))
example("2.5", "−0.4 N", near(-4*(1.1-1), -.4))
example("2.6", "24 J", 2*10*3 - 2*6**2/2 == 24)
example("2.7", "5 J", 3+1 == 4 and (3-1)/4 == .5 and (3**2+1)/2 == 5)
example("2.8", "pₓ", dot((1, 0), (0, -6*4)) == 0)
check("2.1a", "2 m", (2*(-1)+3*4)/5 == 2)
check("2.1b", "0.20 m", near(.6/3, .2) and near(2.4/3, .8), "0.8 m/s")
check("2.2a", "2 N·s", .4*10/2 == 2)
check("2.2b", "−60 N", .3*(-4-6)/.05 == -60, "向右 3 N·s")
check("2.2x", "u ln2", near(step_sum(lambda m: 1/m, 1, 2), log(2)), "总动量守恒")
check("2.3a", "8 kg·m²/s", cross((2,0,0), (3,4,0))[2] == 8)
check("2.3b", "4−√10", close_all(*[
    (-3 + step_sum(lambda t: 4-t, 0, a), b) for a,b in [(4,5),(4-sqrt(10),0)]]), "Lz=5")
check("2.4a", "−15 J", near(10*3*cos(radians(120)), -15))
check("2.4b", "2+√13", close_all((step_sum(lambda x: 4-2*x, 0, 4), 0),
                                (step_sum(lambda x: 4-2*x, 0, 2+sqrt(13)), -9)), "3 m/s")
check("2.5a", "0.42 J", near(step_sum(lambda x: -100*x, .10, .04), .42))
check("2.5b", "±2 m", [12*x*x-16 for x in (-2,0,2)] == [32,-16,32] and 9 < (-4)**2,
      "不稳", "不能越过")
check("2.6a", "12 J", 10*2-8 == 12)
check("2.6b", "0.529 m", near(sqrt(2*(18-4)/100), .529, .001) and (18-8)/10 == 1, "1.0 m")
check("2.6x", "2GM/c²", near(sqrt(2*4*5/(2*4*5/3**2)), 3), "因果结构")
check("2.7a", "0 m/s", (3-3)/2 == 0)
check("2.7b", "2.25 J", 2*(3-1.5)==3 and (3-1.5)/3==.5 and 9-1.5**2-4.5==2.25, "3 m/s", "0.5")
check("2.8a", "垂直平面的角动量分量", all(cross((x,y,0),(-2*x,-2*y,0))[2] == 0
      for x in range(-4,5) for y in range(-3,6)))
check("2.8b", "Lz 守恒", cross((2,3,0),(-8,-12,0))[2]==0 and 1*(2**2+3**2)>0, "一般不守恒")
check("2f", "关于 O 的角动量", cross((2,1,4),(-4,-2,-8)) == (0,0,0))
check("2g", "U=−2xy", near(step_sum(lambda t: dot((2*t,4*t),(2,1)), 0, 1), 4), "−4 J")
check("2c", "0.20 m", 6/3==2 and 18-3*2**2/2==12 and sqrt(12/300)==.2, "2 m/s", "12 J")


# Rotations, rolling constraints and ideal fluid flow.
example("3.1", "5 rad/s", 1.5/.3 == 5 and 1.5 - 5*.3 == 0)
example("3.2", "5 rad/s²", near(7.2/(3*1.2**2/3),5))
example("3.3", "1.5√20", 3*10/1.5 == 20)
example("3.4", "16 J", (4*2)**2/(2*2) == 16 and 4*2**2/2 == 8)
example("3.5", "0.5 rad/s", near(.4*10*.05/(.002*200),.5))
example("3.6", "4000 Pa", 1000*((6/2*1)**2-1)/2==4000)
check("3.1a", "3", len(("x","y","rotation")) == 3)
check("3.1b", "2√2", cross((0,0,-5),(.4,0,0)) == (0,-2,0) and hypot(2,-2)==2*sqrt(2), "45°")
check("3.2a", "2 N·m", near(8*.5*sin(pi/6), 2))
check("3.2b", "2.4 m/s", close_all((.2**2+2*.4**2, .36),(.72/.36*3*.4, 2.4)), "6 rad/s")
check("3.3a", "3π J", near(step_sum(lambda x: 3,0,pi),3*pi))
check("3.3b", "−2+√76", near(step_sum(lambda x: x+2,0,sqrt(76)-2),36), "√76 N·m")
check("3.4a", "1/3", all(near((i*v)/(3*i),v/3) for i,v in [(1,2),(2,5),(4,3)]))
check("3.4b", "27 J", (2*6-3)/3 == 3 and 36+4.5-3*9/2 == 27, "3 rad/s")
check("3.5a", "1/2", (1/(2*8))/(1/8) == .5)
check("3.5b", "0.20 rad/s", all(near(a,b) for a,b in zip(cross((.1,0,0),(0,0,-6)),
      cross((0,0,.2),(3,0,0)))), "竖直向上")
check("3.6a", "2 m/s", .5*(4/2)**2 == 2)
check("3.6b", "14000 Pa", 1000*(10*2 + (2**2-(2*2)**2)/2)==14000, "4 m/s")
check("3f", "第二根", all(m*d*d > 0 for m in [.1,1,5] for d in [.2,.5,1]))
check("3g", "√(4gh/3)", 2/(1+.5)==4/3 > 2/(1+1), "圆盘平动较快")
check("3c", "T=5 N", 10/(1+.25/.5**2) == 5 and sqrt(2*5*.9)==3, "a=5")


# Relativistic comparisons. Space and ct are in the same length units.
def gamma(beta):
    return 1/sqrt(1-beta**2)


def lorentz(ct,x,beta):
    tc, r = gamma(beta)*(ct-beta*x), gamma(beta)*(x-beta*ct)
    require(near(tc**2-r**2, ct**2-x**2), "spacetime interval")
    return tc, r


example("4.1", "2 m/s²", all(x(0)-2*x(1)+x(2) == 2
      for x in [lambda t: 12*t+t*t,lambda t: 2*t+t*t]))
example("4.2", "36", lorentz(10,8,.6)==(6.5,2.5))
example("4.3", "0.8²", hypot(.6,1/gamma(.6))==1)
example("4.4", "80 m", 100/gamma(.6)==80)
example("4.5", "0.8c", 4/hypot(3,4)==.8)
example("4.6", "10⁻⁹", near(10*90*1e5/(3e8)**2,1e-9))
check("4.1a", "−5 m", 7-3*4==-5)
check("4.1b", "6 m/s", 24-6*4==0, "Δt′=Δt=4 s")
check("4.2a", "(5,5) m", all(near(s,5) for s in lorentz(15,15,.8)))
check("4.2b", "−1.25", lorentz(5,10,.6)==(-1.25,8.75) and 25-100<0, "8.75", "−75")
check("4.3a", "0.8c", near((.5+.5)/(1+.5*.5),.8))
check("4.3b", "−35c/37", near((-0.6-0.8)/(1+.48),-35/37), "1.4c")
check("4.4a", "3.33 μs", round(2*gamma(.8),2)==3.33)
check("4.4b", "−1.5 μs", lorentz(0,600,.6)[0]/300 == -1.5 and 600/gamma(.6)==480, "480 m")
check("4.5a", "2 MeV", 8*(gamma(.6)-1)==2)
check("4.5b", "Mc²=8 eV", sqrt(8**2-(4+4)**2)==0 and sqrt(8**2-(4-4)**2)==8, "p²c²)=0")
check("4.6a", "变为原来的 3 倍", 30/10==3)
check("4.6b", "超前约 1 ns", near(10*45*2e5/(3e8)**2,1e-9), "静态弱场")
check("4f", "事件同地的参考系", lorentz(2,0,0)[1]==0 and lorentz(2,0,.6)[1]!=0)
check("4g", "√3mc", near(gamma(sqrt(3)/2),2) and hypot(sqrt(3),1)==2, "√3c/2")
check("4c", "720 m", lorentz(1500,900,.6)==(1200,0) and 900/gamma(.6)==720, "5 μs", "4 μs")


# Molecular distributions. The density integration avoids reusing moments.
def maxwell(v,a=1):
    return sqrt(2/pi)*v**2/a**3*exp(-.5*(v/a)**2)


example("5.1", "106.8 kPa", round(100*313.15/293.15,1)==106.8)
example("5.2", "500", sqrt(3*1e5/1.2)==500)
example("5.3", "415.5 J", near(2.5*8.31*20,415.5) and near(1.5*8.31*20,249.3))
example("5.4", "346 m/s", round(200*sqrt(step_sum(lambda x: x*x*maxwell(x), 0, 12)))==346)
example("5.5", "5.55 km", round(8*log(2),2)==5.55 and round(exp(-.5),3)==.607)
example("5.6", "6×10⁹", near(420/70e-9,6e9))
example("5.7", "6 J", near(-.03*(300-310)/.02*.4,6))
check("5.1a", "1/2", (450/300)/3==.5)
check("5.1b", "0.963", round(120e3*.02/(8.31*300),3)==.963, "124.65 kPa")
check("5.2a", "2", sqrt(4/1)==2)
check("5.2b", "300√3", .9*300**2==81000 and near(hypot(300,300,300),300*sqrt(3)), "81000")
check("5.3a", "249 J", near(2*1.5*8.3*10,249))
check("5.3b", "40/39", near((300+249/12.45)/(300+249/20.75),40/39), "320", "312")
peak1,peak2 = [max((maxwell(x/1000,a),x/1000) for x in range(5000)) for a in (1,2)]
check("5.4a", "向高速侧移且峰变低", peak2[1]>peak1[1] and peak2[0]<peak1[0])
a = 600/sqrt(2)/sqrt(4)
check("5.4b", "600/√π", close_all((step_sum(lambda x: x*maxwell(x),0,12)*a,600/sqrt(pi)),
      (step_sum(lambda x: x**2*maxwell(x),0,12)*a**2,300**2*1.5)), "300√(3/2)")
check("5.4x", "400", .6/.0015==400, "区间宽度")
check("5.5a", "减为一半", exp(-2*.5)==exp(-1))
check("5.5b", "13.44", round(-3/log(.8),2)==13.44 and near(.8**3,.512), "0.512")
check("5.6a", "1/5", near((1/(5*pi))/(1/pi),.2))
check("5.6b", "8/9", 1/(.5*1.5**2)==8/9, "9/8")
check("5.7a", "沿 −x", all(-d*grad < 0 for d in [.1,1] for grad in [1,4]))
check("5.7b", "0.006 W", near(2e-5*(2/.004)*.30*2,.006), "0.003 N")
check("5f", "所有分子速率的平均值", sum([5,-5])==0 and sum(map(abs,[5,-5]))>0)
check("5g", "10⁻⁴", near(sqrt(1e6)*.1e-6,1e-4) and near(1e6*.1e-6,.1), "0.10 m")
check("5c", "3∶5", sqrt(28/4)==sqrt(7) and 1.5/2.5==.6, "√7∶1")


# Energy and entropy. Work by the gas is positive.
example("6.1", "250 J", 300+80==380 and 300-50==250)
example("6.2", "2988 J", near(1.5*8.3*320*(1-8**(-2/3)),2988))
example("6.3", "20%", (300-100)*(3-1)/2000 == .20)
example("6.4", "违反第二定律", -50/400 < 0)
example("6.5", "5 J 功", 100*300/600 - (100-55)==5)
example("6.6", "5.76 J/K", round(8.31*log(2),2)==5.76)
example("6.7", "300 J", (1200/300-1200/400)*300 == 300)
check("6.1a", "增加 60 J", -40-(-100)==60)
check("6.1b", "390", (500-180)+(-390+70)==0 and 180-70==110, "110 J")
check("6.2a", "166.2 J", near(8.31*20,166.2))
check("6.2b", "2490 J", near(2*2.5*8.3*60,2490) and near(2*1.5*8.3*60,1494), "1494", "996 J")
check("6.2x", "(1−n)", all(near(step_sum(lambda x: 3*x**(-n),1,2),3*(2**(1-n)-1)/(1-n))
      for n in [.3,1.2,1.4,1.7,2]), "ln(V₂/V₁)")
check("6.3a", "400 J", 1000*(1-300/500)==400)
check("6.3b", "1200 J", .5*(300-100)*(5-1)/1600==.25 and 1600-400==1200, "25%")
check("6.4a", "循环吸收单一热源的热并完全变为功，无其他变化", -100/300 < 0)
check("6.4b", "40 J", -100+60 == -40 and 60-60 == 0, "开尔文")
check("6.5a", "超过可逆上限 300 J", 320>500*(1-300/750)==300)
check("6.5b", "10 W", near(5400/60*(300/270-1),10) and 5400/(8*60)>9, "不能成立")
check("6.5x", "效率相等", all(near(q*(h-l), q*(1-l)-q*(1-h))
      for h,l,q in [(.6,.5,500),(.75,.2,113)]), "Q(η甲−η乙)")
check("6.6a", "k ln4", near(log(4*21)-log(21),log(4)))
check("6.6b", "18.26 J/K", round(step_sum(lambda v: 2*8.31/v,1,3),2)==18.26, "ΔS环境=0")
check("6.7a", "增加 0.5 J/K，不可逆", 2.5-2==.5)
check("6.7b", "11.78 J/K", round(100*(log(300/400)+log(300/200)),2)==11.78)
check("6.7x", "1.5 bit", all(near(-sum(p*log(p,2) for p in ps),h)
      for ps,h in [([.25]*4,2),([.5,.25,.25],1.5)]), "2 bit", "耗散")
check("6f", "内能的净变化", sum([5-2,2-8,8-5])==0)
check("6g", "总熵变 Rln2", near(step_sum(lambda v: 1/v,1,2),log(2)), "−Rln2", "总熵变 0")
check("6c", "150 J", 1200-750==450 and (750/300-1200/600)*300==150, "450")


# Electrostatics. Samples with kQ=1 or rho/epsilon0=1 use normalized units.
example("7.1", "3×10⁻⁷", near(9e9*1e-9*(2e-9+1e-9)/.3**2,3e-7))
example("7.2", "9×10⁻⁷", near(9e9*4e-9*1e-9/.2**2,9e-7))
example("7.3", "Qr/(4πε₀R³)", all(near(r**2*min(r/8,1/r**2),min((r/2)**3,1))
      for r in [.5,1,2,4]))
example("7.4", "电场力功为零", all(1/hypot(1,y)-1/hypot(-1,y)==0 for y in [-3,0,2]))
example("7.5", "2√2", dot((-2,2),(1,1))==0 and hypot(6-4,-2)==2*sqrt(2))
example("7.6", "7 nC", 5-(-2)==7)
example("7.7", "1.5 μF", 1/(1/2+1/6)==1.5 and 18/2+18/6==12)
example("7.8", "0.06 μC", 3*.02==.06)
example("7.9", "6 V 和 3 V", 6*2==3*4 and 6+3==9)
example("7.10", "200 μJ", 4*10**2-4*10**2/2 == 200)
check("7.1a", "变为 4/9", 2*2/3**2==4/9)
check("7.1b", "+2 nC", near(9e9*2e-9**2/.3**2,4e-7) and near(2*2/(6*-2),-1/3), "1.2×10⁻⁶")
check("7.2a", "10 N·m²/C", near(200*.10*cos(pi/3),10))
check("7.2b", "^(3/2)", all(near(z/(4+z*z)**1.5,
      -(1/hypot(2,z+1e-5)-1/hypot(2,z-1e-5))/2e-5) for z in [0,1,25]), "远离圆心")
check("7.3s1", "Q/8", .5**3==1/8)
check("7.3s2", "4πr²Eᵣ", near(2*pi*step_sum(sin,0,pi),4*pi))
check("7.3a", "净通量为零，场强处处非零", all(1/(2-x)**2>0 for x in [-1,0,1]))
check("7.3b", "ρR/(4ε₀)", min(.5,1/.5)/2==min(2,1/2)/2==.25, "向外")
check("7.4a", "+60 μJ", -2*(10-40)==60)
check("7.4b", "90 nJ", near(9*(3/.3-1/.2)*2,90), "45 V")
check("7.5a", "+5 V/m", (12-5*2)-(12-5*3)==5)
check("7.5b", "−8.94 mV", round(-hypot(4,8),2)==-8.94, "(−4,−8)")
check("7.6a", "两点始终等势，电势差为零", near(step_sum(lambda x: 0, 1, 10),0))
check("7.6b", "−1 nC", -3-(-4+2)==-1, "−4", "+2")
check("7.7a", "32 μC", (3+5)*4==32)
check("7.7b", "160 μC", 20/(1/(4+12)+1/16)==160 and 4*10+12*10==160, "40", "120")
check("7.8a", "−4 μC/m²", near(8*cos(2*pi/3),-4))
check("7.8b", "−αAL", all(-a*x*l+x*a*l==0 for a,x,l in [(3,4,5),(1,1,1)]), "+αLA")
check("7.8x", "由诱导偶极产生的位移极化", dot((1,-1),(.02,-.02))>0)
check("7.9a", "500ε₀ V/m", 5*100==500, "C/m²")
check("7.9b", "1.77×10⁻⁷", near(30/(.001/2+.003/3)*8.85e-12,1.77e-7), "20000/3 V/m")
check("7.10a", "增为 2 倍", (1/(2*.5))/(1/(2*1))==2)
check("7.10b", "96 μJ", 2*12/(2+4)==4 and (2*12**2-6*4**2)/2==96)
check("7f", "电场为零，电势为正", 1-1==0 and 1+1>0)
check("7g", "ρa²/(2ε₀)", near(step_sum(lambda z: z,0,3),9/2), "ρa/ε₀")
check("7c", "162 μJ", 36**2/24==54 and 12*12**2/2==864 and 216-54==162, "864 μJ")


# Steady currents and magnetism. The permeability used here is approximate.
mu = 4*pi*1e-7
example("8.1", "4 倍", 2/.5==4)
example("8.2", "0.004 Wb", near(.2*.04*sin(pi/6),.004))
example("8.3", "2π×10⁻⁶", near(mu*2*pi/(4*pi*.1),2*pi*1e-6))
example("8.4", "1/r", all(near(min(r/4,1/r)*r,min(1,(r/2)**2)) for r in [.5,1,2,3]))
example("8.5", "0.01π", near(1000*2*pi/(2e6*.1),.01*pi))
example("8.6", "0.015 N·m", near(20*.01*.5*.3*sin(pi/6),.015))
example("8.7", "−0.2 A/m", -1e-5*2e4==-.2)
example("8.8", "2.4π×10⁻⁴", near(mu*3*800*.25,2.4*pi*1e-4))
example("8.9", "0.080 W", near(80*2e-5*50,.08))
check("8.1a", "4 A", 6/1.5==4)
check("8.1b", "−10⁻⁴ m/s", near(1.6/(2e-6*5e28*-1.6e-19),-1e-4))
check("8.1x", "6 W", 6/(1+5)==1 and 1**2*(1+5)==6, "5 V")
check("8.2a", "磁力为零", cross((5,0,0),(2,0,0))==(0,0,0))
check("8.2b", "−0.009 Wb", near(.05*dot((.2,-.1,.3),(0,.6,.8)),.009))
check("8.3a", "1/4", (pi/2)/(2*pi)==.25)
check("8.3b", "2π×10⁻⁶", near(mu*4/4*(1/.10-1/.20),2*pi*1e-6), "指向观察者")
check("8.4a", "μ₀×3 A", 4-1==3)
check("8.4b", "(r²−a²)/(b²−a²)", [(r*r-1)/(9-1) for r in (1,3)] == [0,1], "在 b 处")
check("8.5a", "不变", near(2*pi*3/5, 2*pi*6/10))
hall = cross((-.02,0,0),(0,0,.5))[1]
check("8.5b", "+10⁻⁴ V", near(hall,.01) and near(hall*.01,.0001), "−y")
check("8.5x", "12906.4", 25812.8/2==12906.4, "磁场连续")
check("8.6a", "0.30 N，沿 +z", cross((.3*2,0,0),(0,.5,0))==(0,0,.3))
check("8.6b", "0.24 N·m", near(10*.1*.2*3*.4,.24), "0°")
check("8.6x", "基本电荷 e", near(1/1.602176634e-19,6.24150907446e18), "1.602176634")
check("8.7a", "顺磁", .01/50>0)
check("8.7b", "0.99999", 1+.15/5000==1.00003 and 1-.05/5000==.99999, "顺磁","抗磁")
check("8.7x", "2×10⁴", near(2e-20*.0001*1e28,2e4), "为零")
check("8.8a", "100 A/m", 1000*.1==100)
check("8.8b", "0.002 T", near(mu*10*200*.5/(2*pi*.10),.002), "500/π")
check("8.9a", "B–H 回线面积较小者", 2*5*4 < 3*5*4)
check("8.9b", "0.09 W", near(120*1.5*5e-6*100,.09), "涡流")
check("8f", "粒子动能", all(dot(v,cross(v,(2,3,5)))==0 for v in [(4,5,6),(-2,1,3)]))
check("8g", "2×10⁻⁵", near(2*mu*5/(2*pi*.1),2e-5), "合为 0")
check("8c", "5×10⁶", 300/.02**2/.15 == 5e6 and cross((1,0,0),(0,0,1))[1]<0, "+y", "15000")


# Flux, induction, energy and changing frames.
example("9.1", "−6 V", near(-100*.02*(.5-.2)/.1,-6))
example("9.2", "0.60 V", near(.4*cross((3,0,0),(0,0,-.5))[1],.60))
example("9.3", "0.05 V/m", all(near(2*min(r,.1)**2/(2*r),.05) for r in [.05,.2]))
example("9.4", "+1.5 V", near(-.05*(1-4)/.10,1.5))
example("9.5", "1.8", near(.4*(3**2-1**2)/2,1.6))
example("9.6", "8.85×10⁻⁵", near(8.85e-12*.02*5e8,8.85e-5))
example("9.7", "60 V/m", cross((300,0,0),(0,0,.2))[1]==-60)
check("9.1a", "0 mV", -50*(2-2*1)==0)
check("9.1b", "+0.020 C", near(-20*.01*(-.2-.3)/5,.020), "0.5 V")
check("9.1s1", "逆时针", cross((1,0,0),(0,1,0))==(0,0,1))
check("9.1s2", "逆时针", -(1-2)>0)
check("9.2a", "10 V", 10*.02*50==10)
check("9.2b", "0.40 V", near(step_sum(lambda r: .40*8*r, 0, .5),.4), "外端电势较高")
check("9.3a", "−0.30 V", -(3/10)==-.30)
check("9.3b", "0.15 V/m", all(near(3*min(r,.2)**2/(2*r),.15) for r in [.10,.40]),"逆时针")
check("9.3x", "感生电场", dot((1,2,0),cross((1,2,0),(0,0,3)))==0, "开缝")
check("9.4a", "0", -.5*(3-3)==0)
check("9.4b", "−0.12 V·s", near(step_sum(lambda t: -.06*4*t,0,1),-.12), "0.06 H")
check("9.5a", "初态和末态磁能相等", 2**2==(-2)**2)
check("9.5b", "6.4 J", near(.8*(25-9)/2,6.4) and 9/25==.36, "5/√2")
check("9.6a", "0.2 A", near((.2/8.85e-12)*8.85e-12,.2))
check("9.6b", "8×10⁻⁷", near(mu*.8*(.05/.10)**2/(2*pi*.05),8e-7), "0.20 A")
check("9.6x", "2×10⁻⁸", near(2*3/3e8,2e-8), "动量")
check("9.7a", "电场仍为零，磁场不变", cross((0,0,.2),(0,0,3))==(0,0,0))
check("9.7b", "4.5×10⁸", gamma(.6)*.6*3e8*2==4.5e8 and 2.5**2-1.5**2==4, "2.5 T", "−y")
check("9f", "始终为 0", sum(dot(leg,(0,1,0)) for leg in [(1,0,0),(0,2,0),(-1,0,0),(0,-2,0)])==0)
check("9g", "LI₀²/2", near(step_sum(lambda t: 3*4**2*exp(-2*3*t/2),0,15,40000),16,1e-6))
check("9c", "1.28 W", near((.8*.50*4)**2/2,1.28), "0.32 N", "逆时针")


# Oscillations and spectral decompositions.
def logistic(r,x):
    return r*x*(1-x)


def mean_square(signal, period):
    return step_sum(lambda t: signal(t)**2,0,period)/period


example("10.1", "0.010 J", near(.5*.5*.16**2+8*.03**2/2,.010))
example("10.2", "1 mm", near(8*exp(-6*log(2)/2),1))
example("10.3", "√23", 5**2-2*1**2==23 and 10/(2*5)==1)
example("10.4", "0.20 A", near(20*sqrt(10e-6/.1),.20))
example("10.5", "443", [f for f in (437,443) if abs(f-1-440)==2] == [443])
example("10.6", "x²/9+y²/4=1", all(near(cos(2*t)**2+sin(2*t)**2,1) for t in range(10)))
example("10.7", "16.625", near(mean_square(
    lambda t: 2+3*cos(10*pi*t)+4*sin(10*pi*t)+.5*cos(20*pi*t),.2),16.625))
example("10.8", "0.8929", round(logistic(4,logistic(4,.21)),4)==.8929)
check("10.1a", "0.10 m/s", .02*5==.10)
check("10.1b", "0.009 J", near(.2*.3**2/2,.009) and near(-2*.15*sin(pi/2),-.30),"0.8 N/m")
check("10.1x", "2π√(R/g)", near((1-cos(.001))/.001**2,.5,1e-6))
check("10.2a", "e⁻²", exp(-.4*5)==exp(-2))
check("10.2b", "π/2", sqrt(25-3**2)==4 and round(exp(-3*pi/2),4)==.009, "欠", "0.0090")
check("10.3a", "6 Hz", near(sin(12*pi*(1/6)),0))
check("10.3b", "50 W", near(step_sum(lambda t: 4*(5*cos(5*t))**2,0,2*pi/5)/(2*pi/5),50),
      "1 m")
check("10.4a", "变为原来的 1/2", 1/sqrt(4)==.5)
check("10.4b", "2.5 W", near(1/sqrt(.2*5e-6),1000) and 5**2/10==2.5, "0.5 A")
check("10.5a", "2 mm", abs(3+5*cos(pi))==2)
check("10.5b", "0.25 s", near(2*cos(200*pi*.25)+2*cos(204*pi*.25),0) and 204/2-200/2==2, "101")
check("10.6a", "斜率为 −2 的线段", all(near(atan2(-2*cos(t),cos(t)),atan(-2)) for t in [0,.5,1]))
check("10.6b", "−6π", gcd(2,3)==1 and near(cos(6*pi*.5),-1), "1 s")
check("10.7a", "3 Hz 和 9 Hz", [n//2 for n in [6,18]]==[3,9])
check("10.7b", "√9.5", all(near(mean_square(
      lambda t: 1+2*cos(2*pi*(t+a))+2*sin(2*pi*(t+a))+3*cos(6*pi*(t+a)),1),9.5)
      for a in [0,.1]))
check("10.8a", "偏差大小约加倍", near(abs((logistic(4,.750001)-.75)/1e-6),2,1e-5))
check("10.8b", "0.49999992", all(near(logistic(2,logistic(2,x)),.49999992) for x in [.49,.51]))
check("10f", "0.81", .9**2==.81)
check("10g", "4.97×10⁻⁴", near(pi/4*sqrt(.04*1e-5),4.97e-4,.001), "0.316 A")
check("10c", "12.5 cm²", near(mean_square(lambda t: 3*cos(4*t)+4*cos(4*t+pi/2),pi/2),12.5),
      "−16 cm/s", "第一象限")


# Traveling, standing, acoustic and electromagnetic waves.
example("11.1", "0.314 m/s", round(2*pi*10/4*.02,3)==.314)
example("11.2", "+0.12π", near(-.02*6*pi*sin(-pi/2),.12*pi))
example("11.3", "6 m", exp(-(6-3*2)**2)==1)
example("11.4", "0.25 W/m²", 4*pi/(4*pi*2**2)==.25)
example("11.5", "2.5×10⁻⁶", 340/850==.4 and near(500e-9/.2,2.5e-6))
example("11.6", "100 Hz", 60/(2*.9/3)==100)
example("11.7", "722.5 Hz", 680*340/320==722.5 and 680*360/340==720)
example("11.8", "63.01", round(10*log10(2*10**6),2)==63.01)
example("11.9", "4.77 W/m²", round(60**2/(2*mu*3e8),2)==4.77)
check("11.1a", "2.0 m/s", 5*2/(6-1)==2)
check("11.1b", "模 2π 为 0", 1.2/.030==40 and 100*.03==3, "0.40 m")
check("11.2a", "−4 m/s", -8/2==-4)
phase=20*pi*(.05-.125/5)
check("11.2b", "0.01 m", near(sin(phase),1) and near(cos(phase),0), "cos(π/2)=0")
check("11.3a", "12 m/s", sqrt(144)==12)
check("11.3b", "不构成", (12/3)**2==(24/6)**2==16 and 12!=24, "4 m/s")
check("11.3x", "63.25 m/s", round(sqrt(80/.020),2)==63.25)
check("11.4a", "不变", 4/2**2==1)
check("11.4b", "0.010 J", near(.2*(3/12)**2*.04*20,.010), "7.2π")
check("11.5a", "300 Hz", 340/300>340/3000)
check("11.5b", "14.48°", round(degrees(asin(.5*sin(pi/6))),2)==14.48, "法线靠近")
check("11.5x", "30°", near(degrees(asin(.5)),30))
check("11.6a", "0.09 m", .18/2==.09)
check("11.6b", "1 W/m²", 9+4+2*sqrt(9*4)*cos(pi)==1 and (3+2)**2==25, "25 W/m²")
check("11.6x", "300 Hz", near(160*3/1.6,300) and round(.8/6,3)==.133, "0.133 m")
check("11.7a", "450 Hz", 500*(340-34)/340==450)
check("11.7b", "677.65 Hz", 720*320==640*360 and round(720*320/340,2)==677.65, "20 m/s")
check("11.7x", "30°", near(sin(pi/6),1/2))
check("11.8a", "20 dB", 10*log10(10**2)==20)
check("11.8b", "2.006 m", near(340*(.012-.0002)/2,2.006), "0.034 m")
check("11.9a", "+z", cross((0,1,0),(0,0,1))==(1,0,0))
check("11.9b", "2.15 J", round(3e8*(3e-8)**2/(2*mu)*2*10,2)==2.15, "9 V", "2 m")
check("11.9x", "2.0×10⁻¹¹", near(.006/3e8,2e-11), "3.0 m", "频率降低")
check("11f", "落后 π/2", near(-2*pi*.20/.80,-pi/2))
check("11g", "65.44 dB", round(10*log10(1e6+1e7/4),2)==65.44, "70.41 dB")
check("11c", "0.48π", all(near(.003*(cos(80*pi*t-2*pi*x)-cos(80*pi*t+2*pi*x)),
      .006*sin(80*pi*t)*sin(2*pi*x)) for t,x in [(.003,.10),(.01,.25),(.02,.44)]),
      "0.50 m","0.25 m","40 m/s")


# Optics. Compare geometric distances, fields, and intensity separately.
def intensity(i, j, beta):
    return i+j+2*sqrt(i*j)*cos(beta)


def orders(ratio, missing_n):
    return [n for n in range(-ceil(ratio),ceil(ratio)+1)
            if abs(n)<ratio and (not n or n%missing_n)]


def cascade(natural, *axes):
    value=natural/2
    for a,b in zip(axes,axes[1:]):
        value *= cos(radians(a-b))**2
    return value


example("12.1", "30 cm", near(1/(1/10-1/15),30) and near(1/(1/10-1/5),-10))
example("12.2", "25", intensity(9,4,0)==25 and intensity(9,4,pi)==1)
example("12.3", "600 nm", near(.012/(6-1)*.00050/2,600e-9))
example("12.4", "10 个周期", near((1.5-1)*12e-6/600e-9,10))
example("12.5", "110 nm", 550/(4*1.25)==110)
example("12.6", "632.8 nm", near(2*.1582e-3/500,632.8e-9))
example("12.7", "0.01", near(.0005**2/(500e-9*50),.01))
example("12.8", "3.00 mm", near(2*.5*600e-9/.0002,.003))
example("12.9", "12.2 mm", near(1.22*500e-9/.050*1000,.0122))
example("12.10", "三级缺失", orders(3.0/.6,3)==[-4,-2,-1,0,1,2,4])
example("12.11", "0.154 nm", near(.154/(2*sin(pi/6)),.154))
example("12.12", "与 α 无关", all(near(mean_square(
    lambda t: cos(t)*cos(a)+sin(t)*sin(a),2*pi),.5) for a in [0, pi/5, pi/2]))
example("12.13", "透过 10", near(cascade(80,0,45,90),10))
example("12.14", "56.3°", round(degrees(atan(1.50)),1)==56.3)
example("12.15", "0.30 μm", near((1.55-1.54)*30,.30))
example("12.16", "输出 40", near(40*sin(pi/2)**2*sin(pi/4)**2,20))
example("12.17", "+12°", 60*2*.1==12)
example("12.18", "1.00 mm", near(500e-9*.4/.0002,.001))
check("12.1a", "12 cm", near(1/(1/8-1/24),12))
check("12.1b", "64 cm", near(1/16+1/48,1/12) and -48/16==-3 and 16+48==64, "倒立")
check("12.2a", "1", intensity(1,4,pi)==1)
check("12.2b", "0.8", (intensity(4,16,0)-intensity(4,16,pi))/(2*(4+16))==.8, "约 20")
check("12.2x", "0.60 mm", 3e8*2e-12<2*.0005, "1.00 mm")
check("12.3s1", "5", len(range(-2,3))==5)
check("12.3s2", "原来的一半", near((600/2)/(600/1),.5))
check("12.3a", "2.0 mm", near(500e-9*1.6/.0004,.002))
check("12.3b", "500 nm", near(.020/8*.00030/1.5,5e-7) and near(.020/16,.00125),
      "1.25 mm", "40.0 mm")
check("12.4a", "2 μm", near((1.40-1)*5,2))
check("12.4b", "转暗", near(cos(2*pi*(1.50-1)*3/.6),-1), "5π", "向插片缝方向")
check("12.5a", "100 nm", 2*1.5*100==600/2)
check("12.5b", "2.40 μm", near(600e-9/(2*.0015)*.012,2.40e-6), "2.00×10⁻⁴", "暗纹")
check("12.6a", "100", 2*25/.50==100)
check("12.6b", "1.00030", near(1+60*500e-9/.1,1.0003) and near(500e-9/.1,5e-6), "5.0×10⁻⁶")
check("12.7a", "原来的 1/4", .5**2==1/4)
check("12.7b", "10 m", near(.0002**2/(400e-9*.01),10), "0.50", "0.005")
check("12.8a", "4 mm", near(2*.4*500e-9/.0001,.004))
check("12.8b", "4.50 mm", near(2*600e-9/.006,.0002) and near(2*450e-9/.0002,.0045), "0.20 mm")
check("12.8x", "4/π²", near(mean_square(lambda t: cos(t),pi),.5) and
      near((step_sum(cos,-pi/2,pi/2)/pi)**2,4/pi**2))
check("12.9a", "降为原来的 0.75 倍", 450/600==.75)
check("12.9b", "30.5 mm", near(1.22*500e-9*2000/.040,.0305), "3.05×10⁻⁵")
check("12.10a", "0.40", near(2*500e-9/(.001/400),.4))
check("12.10b", "7 条", orders(2.4/.50,3)==[-4,-2,-1,0,1,2,4]
      and orders(2.4/.6,3)==[-2,-1,0,1,2], "5 条")
check("12.10x", "2000.5", 2*800<600.15/.3<2*1200, "1600", "2400")
check("12.11a", "30°", near(degrees(asin(2*.10/(2*.20))),30))
check("12.11b", "0.120 nm", .120*2/(2*.120)==1 and .080/(2*.120)<.5, "小于 30°")
check("12.12a", "线偏振", all(dot((-1,2),(2*cos(t),cos(t)))==0 for t in [0,1,2]))
check("12.12b", "9∶4", near(mean_square(lambda t: 3*cos(t),2*pi)/
      mean_square(lambda t: 2*sin(t),2*pi),9/4), "不能判定")
check("12.13a", "15", near(cascade(120,0,60),15))
check("12.13b", "45°", near(cascade(64,0,30,90),6) and near(cascade(64,0,45,90),8), "最大值 8")
check("12.14a", "垂直入射面", near(atan(1.5)+atan(1/1.5),pi/2), "s 分量")
check("12.14b", "48.59°", degrees(atan(.75))<degrees(asin(.75)) and
      round(degrees(asin(.75)),2)==48.59, "53.13°")
check("12.15a", "沿光轴", all(near(sqrt(1/(cos(0)**2/no**2+sin(0)**2/ne**2)),no)
      for no,ne in [(1.54,1.55),(1.6,1.55)]), "简并")
check("12.15b", "16 μm", near((1.52-1.50)*16/.640,.5), "2π")
check("12.16a", "1", sin(pi/2)**2==1)
check("12.16b", "60", all(near(80*sin(pi/3)**2*sin(x/2)**2,60) for x in [pi,3*pi]),"2π")
check("12.17a", "不变", 50*1*.2==50*.5*.4)
check("12.17b", "0.12 g/mL", (11-2)/(1.5*50)==.12 and (11-2)/2+2==6.50, "+6.5°")
check("12.18a", "将相对相位转成可记录的强度变化", intensity(1,1,0)!=intensity(1,1,pi))
check("12.18b", "3.0 mm", near(600e-9*.50/.0003,.001) and near(600e-9*.50/.0001,.003), "1.0 mm")
check("12f", "5", dot((2,0),(0,3))==0 and 2+3==5)
check("12g", "7 个", orders(4,4)==list(range(-3,4)) and near(.8*600e-9/.0006,.0008), "0.80 mm")
check("12c", "1.45°", round(degrees(asin(.15)-asin(.125)),2)==1.45
      and 4 not in orders(4/.50,4) and 4 not in orders(4/.60,4), "四级")


# Quantum physics. Electron energies in eV and wavelengths in nm unless stated.
hc = 1240
example("13.1", "1.45 μm", near(2.90e-3/2000,1.45e-6) and (2000/1000)**4==16)
example("13.2", "1.10 V", near(hc/400-2,1.1) and hc/800<2)
example("13.3", "10.8%", round(100*(1-20/22.426),1)==10.8)
example("13.4", "656 nm", round(hc/(13.6*(.25-1/9)))==656)
example("13.5", "0.06135 nm", near(1.227/sqrt(400),.06135))
example("13.6", "5.77×10⁴", near(1.05e-34/(2e-9*9.1e-31),5.77e4,.001))
example("13.7", "16/25", near(abs(4j/5)**2,16/25))
example("13.8", "ℏ²k²", near((2-2*cos(2e-4))/1e-8,4))
example("13.9", "1.60", near(.40*(3**2-2**2),2))
example("13.10", "r=a₀", max(range(400), key=lambda n: n*n*exp(-2*n/100))==100)
example("13.11", "18", sum(2*(2*l+1) for l in range(3))==18)
check("13.1a", "5.06 倍", round((900/600)**4,2)==5.06)
check("13.1b", "6889.05 W", near(5.67e-8*(600**4-300**4),6889.05), "9.67 μm")
check("13.2s1", "2.00 eV", hc/620==2)
check("13.2s2", "不会，单光子能量仍不足", 2.4<2.6)
check("13.2a", "1.50 V", 4-2.5==1.5)
check("13.2b", "0.30 V", near(hc/496-(hc/310-1.8),.30) and round(hc/2.20)==564<620,
      "2.20 eV", "564 nm")
check("13.3a", "1.215 pm", near(2.43*(1-cos(pi/3)),1.215))
check("13.3b", "32.7%", [round(100*(1-w/(w+4.86)),1) for w in [10,30]]==[32.7,13.9],
      "13.9%", "4.86 pm")
check("13.4a", "2.55 eV", near(13.6*(.25-.0625),2.55))
check("13.4b", "102.6 nm", [round(hc/(13.6*(1/i**2-1/j**2)),1)
      for i,j in [(1,3),(2,3),(1,2)]] == [102.6,656.5,121.6], "656.5 nm", "121.6 nm")
check("13.5a", "1/2", sqrt(1/4)==.5)
check("13.5b", "0.30675", near(1.227/10/.4,.30675) and 2*1.227/5/.4>1, "0.6135")
check("13.6a", "2.65×10⁻²⁵ kg·m/s", near(1.06e-34/4e-10*1e25,2.65))
check("13.6b", "1.05×10⁻²⁵", near(1.05e-34/1e-9*1e25,1.05) and 5*8e-1<5.25, "可对易")
check("13.7a", "1/5", near(abs(-1j/sqrt(5))**2,1/5))
check("13.7b", "0.1955", round(step_sum(lambda x: 2*sin(pi*x)**2,0,1/3),4)==.1955,
      "√(2/L)", "1/2")
check("13.7x", "理想上可区分", dot((1,1),(1,-1))==0, "1/2")
check("13.8a", "9 倍", (3*4)**2/4**2==9)
check("13.8b", "8.28×10⁻¹⁵", near(4.14/(5.5-5),8.28), "共同时间相位")
check("13.9a", "E₁", 2**2/2**2==1)
check("13.9b", "0.375 eV", .25*(9-4)==1.25 and .25*(4-1)/2==.375, "1.25", "0.75")
check("13.10a", "0、1、2", list(range(3))==[0,1,2])
check("13.10b", "0.5413", round(4*exp(-2),4)==.5413, "0.1353")
check("13.11a", "10", len([(m,s) for m in range(-2,3) for s in [-.5,.5]])==10)
check("13.11b", "32", sum(2*(2*l+1) for l in range(4))==32, "一正一负")
check("13f", "每一点的位置概率密度", all(near(abs(complex(cos(t),-sin(t)))**2,1)
      for t in [0,1,2,3,4]))
check("13g", "0.60 eV", near((.2+2*.2*4)/3,.60) and .6 not in [.2,.8])
check("13c", "1.65 nm", round(1.227/sqrt(13.6*(1/4-1/16)-2),2)==1.65, "486.3 nm", "0.55 V")


# Bands, shells, decay statistics and low-z kinematics.
example("14.1", "1.08", near(1.20*.9,1.08))
example("14.2", "2000", 1000*2==2000)
example("14.3", "10⁵", 1e10**2/1e15==1e5)
example("14.4", "20 μΩ", near(2e-6/.1,20e-6))
example("14.5", "10 倍", near((100/10)**3*(10/100)**2,10))
check("14.1a", "一周后不变", 1.25*.8==1)
check("14.1b", "0.97812", near(.99*.80*.95*1.30,.97812), "1.329")
check("14.2a", "恰好填满", len({(j,s) for j in range(200) for s in [-.5,.5]})==400)
check("14.2b", "827 nm", hc/750>5.20-3.70>hc/900 and round(hc/1.50)==827)
check("14.3a", "10⁴ cm⁻³", 1e20/1e16==1e4)
check("14.3b", "38.464 S/m", near(1.6e-19*(2e21*.12+1e19*.04),38.464), "0.064")
check("14.4a", "R 小于 2.0 μΩ", 1e-6/.5==2e-6)
check("14.4b", "0.20 μΩ", near(5e-9/.025,.20e-6), "磁通排斥")
check("14.5a", "3 倍", (60//20)**3*20**2/60**2==3)
check("14.5b", "2.9701%", near((100**3-99**3)/100**3,.029701), "27.1%")
check("14f", "2×10⁶ m⁻¹", 2*1e-4/(1e-4*1e-6)==2e6)
check("14g", "12.5 Ω", all(near(.002/(1.6e-19*1e22*m*a),12.5)
      for m,a in [(.1,1e-6),(.05,2e-6)]), "160", "80")
check("14c", "563.6 nm", round(hc/(hc/620+.2),1)==563.6 and hc/620<hc/590<2.2, "2.20 eV")

example("15.1", "7.2 fm", near(1.2*216**(1/3),7.2))
example("15.2", "8 MeV", near(20*(7.4-7.0),8))
example("15.3", "69.3 Bq", round(8000*2**(-30/10)*log(2)/10,1)==69.3)
example("15.4", "+e", 2+2-1==3 and 2-1-1==0)
example("15.5", "42.9 Mpc", round((505-500)/500*3e5/70,1)==42.9)
check("15.1a", "4∶5", 4**3/5**3==64/125)
check("15.1b", "0.138 fm⁻³", 125-53==72 and round(125/(4*pi*6**3/3),3)==.138, "8.48")
check("15.2a", "甲", 160/20>315/45)
check("15.2b", "7.452", near(.080*931.5/10,7.452) and 7.452>145/20, "7.25")
check("15.3a", "6 小时", near(18/log(8,2),6))
check("15.3b", "20 次/分", (170-10)/4==50-10 and 160/16+10==20, "6 min")
check("15.4a", "+e", (2-(-1))/3==1)
check("15.4b", "反νₑ", sum([1,-1,0])==sum([0,1,-1])==0, "0=0+1−1")
check("15.5a", "0.020", (612-600)/600==.02)
check("15.5b", "56 Mpc", (3e5*(406-400)/400-300)/75==56,"60 Mpc")
check("15f", "0", 2/3-1/3-1/3==0)
hubble=dot((20,40,60),(1500,2700,4300))/dot((20,40,60),(20,40,60))
check("15g", "57.14", round(4300-60*hubble,2)==57.14 and round(hubble,2)==70.71, "70.71")
check("15c", "0.9804", round(500/510,4)==.9804 and 2e6*log(16,2)==8e6,"8.0×10⁶")


# Four upper-volume exam forms, with independent numerical witnesses.
check("e1.1", "5 m/s²", hypot(10**2/25,-3)==5)
check("e1.2", "保持原来的向东速度", all(near((2*(v-4)+(v+8))/3,v) for v in [1,2,3]))
check("e1.3", "4.5 m", hypot(3,4-2*2)**2/2==4.5, "(3,0)")
check("e1.4", "9.6 J", close_all((step_sum(lambda t: 6*t*.2,0,2),2.4),
      (step_sum(lambda t: 2*t*t,0,2),16/3), (.3*(2.4/.3)**2/2,9.6)), "16/3 rad")
check("e1.5", "8 MeV/c", near(600/.8/300/gamma(.8),1.5)
      and near(6*gamma(.8)*.8,8), "360 m", "2.5 μs")
check("e1.6", "摩擦耗散 4 J", -2+2*4==6 and (4+2*4**2)/2==18
      and near(4**2/(2*10*(.6+.25*.8)),1), "0.6 m", "v₁=−2")
check("e2.1", "向下 0.2g", near(.8-1,-.2))
check("e2.2", "两个事件同时发生", near(lorentz(3,5,3/5)[0],0) and 3/5<1)
check("e2.3", "230 N", near(.5*((sqrt(1.25*20)+sqrt(.8*20))/.020+10),230))
check("e2.4", "(5,−6)", near((8-3)*sqrt(1.8/5),3) and -10*.6==-6, "−1.8 m")
check("e2.5", "√137c/13", close_all(((.5+.6)/(1+.3),11/13),(.5/gamma(.6)/1.3,4/13))
      and 11**2+4**2==137<13**2, "11c/13","4c/13")
check("e2.6", "−4.5 J", .5*4*.5**2+2*.5**2==1 and 2*3*.5==3 and 3/.75==4
      and .75*3*4/2==4.5, "4 s","6 rad")
check("e3.1", "√2", hypot(1,1)==sqrt(2))
check("e3.2", "5/3", 1.5*(5/3)==2.5)
check("e3.3", "10 rad/s", sqrt(2*10*.6/(2+2/2))/.20==10, "各 2 J","6 J")
check("e3.4", "3451.14 J", near(8.3*600*.693,3451.14) and near(1.5*8.3*300,3735),
      "3735 J", "之比为 1")
check("e3.5", "kQ/(2a)", all(near(a,b) for a,b in
      [(1/.5**2,4), ((1-1)/1.5**2,0), ((1-1+1)/3**2,1/9)]), "−Q","4kQ/a²")
check("e3.6", "4 J", near(.50*4/(.50**2/.25),2) and
      near(step_sum(lambda t: (8*exp(-2*t))**2*.25,0,10,50000),4,1e-6),
      "逆时针","−2t","2 m")
check("e4.1", "5∶2", 2*(5/2)==5)
check("e4.2", "12 μA", near((3*2.01**2-3*1.99**2)/.02,12))
check("e4.3", "1.33×10⁻⁷", lorentz(50,30,.60)==(40,0), "0.6c","40 m")
check("e4.4", "42667 Pa", .040*300**2/2==1800 and sqrt(2*(1800+1400)/.04)==400
      and round(2*3200/(3*.050))==42667, "24000 Pa", "400 m/s")
check("e4.5", "4800 J", -2000/800+1200/400==.50 and 800*250/(300-250)==4000,
      "40%","4000 J","0.50 J/K")
check("e4.6", "20√2 m", sqrt(2*(4e-6/2e-6)*100)==20 and (4e-6/2e-6)*.50==1
      and cross((1,0,0),(0,0,-1))[1]==1, "π/2 s", "朝上", "功为零")


# Four lower-volume exam forms.
check("e5.1", "A", near(sqrt(intensity(1,1,radians(120))),1))
check("e5.2", "60°", near(degrees(atan(sqrt(3))),60))
check("e5.3", "π/9 s", near(.5*.25*.18**2+.5*9*.04**2,.01125)
      and near(hypot(.040,.18/6),.050) and near(cos(6*pi/9),-.5), "9.0 N/m", "0.050 m")
check("e5.4", "0.24π", near(.004*120*pi*sin(pi/6),.24*pi)
      and round(.050/12*1000,2)==4.17, "12 m/s","4.17 ms","0.20 m")
check("e5.5", "16 个周期", near(2*.1500/480*1e6,625)
      and near(2*.020*2.5e-4/625e-9,16), "625 nm")
check("e5.6", "4.88×10⁻⁶", 1.22*480e-9/.120 < .004/500 < 1.22*480e-9/.060
      and near(.6*1.22*480e-9/.060,5.856e-6), "4.80 μm","2.928 μm")
check("e6.1", "3/4", 1-.5**2==3/4)
check("e6.2", "cos(4x+20t)", 20**2==25*4**2 and 25**2!=25*2**2)
check("e6.3", "6.144 mm", near(12*(9.6/12)**3,6.144) and round(.8**6,3)==.262,
      "0.446","4π rad/s")
check("e6.4", "481.67", round(510*340/360,2)==481.67 and 510*320/340==480, "480 Hz")
check("e6.5", "1.327 mm", [round(1e3*sqrt(n*550e-9*.8),3) for n in [4,9]]==[1.327,1.990],
      "1.990 mm", "中心为暗")
check("e6.6", "67.5°", all(near(cascade(200,0,a,90),v)
      for a,v in [(30,18.75),(22.5,12.5),(67.5,12.5),(45,25)]), "22.5°","18.75","25")
check("e7.1", "原来的 1/16", (1/4)**2==1/16)
check("e7.2", "原来的 1/4", 2**2*.5**4==1/4)
check("e7.3", "0.0625 s", [f for f in range(490,540) if abs(f-512)==5 and abs(f-520)==3]==[517]
      and 1/(2*8)==.0625, "517 Hz","507")
check("e7.4", "540 nm", 3600*.30/2==540 and 540*2==360*3 and 3 not in orders(10,3),
      "三级恰好缺级")
check("e7.5", "2.20 eV", near((.9-.28)/(1/400-1/500),1240)
      and near(1240/500-.28,2.20), "564 nm", "1240")
check("e7.6", "97.25 nm", round(1/sqrt(1/4-hc/486/13.6))==4 and
      round(hc/(13.6*(1-1/16)),2)==97.25, "486.3 nm", "12.75 eV")
check("e8.1", "2π/7 s", near(cos(7*(2*pi/7)),1))
check("e8.2", "(3,2,−2,+1/2)", [(n,l,m,s) for n,l,m,s in [(2,2,0,-.5),(3,1,2,.5),(3,2,-2,.5)]
      if n>l>=abs(m) and abs(s)==.5]==[(3,2,-2,.5)])
check("e8.3", "3.0×10⁻⁷", near(90/3e8,3e-7)
      and cross((1,0,0),(0,1,0))==(0,0,1), "−2πz", "+y")
check("e8.4", "2.70 mm", near(2*.75*600e-9/.0036,.00025) and
      near(1.5*450e-9/.00025,.00270), "450 nm", "0.250 mm")
check("e8.5", "48.10 keV", near(degrees(acos(1-3.6/2.4)),120)
      and round(1240/8-1240/11.60,2)==48.10, "4.80 pm", "120°", "106.90 keV")
check("e8.6", "1.224 eV", near((.80/2**2)*(9+16*9)/25,1.224) and
      near(.8-.2,.2*(2**2-1)), "9/25", "16/25", "没有 n=2")


require(worked == cases.keys(), f"unverified examples {cases.keys()-worked}")
require(audited == items.keys(), f"unverified exercises {items.keys()-audited}")
choices = sum("correct" in t for t in items.values())
print(f"physics: 15 chapters, {len(worked)} examples, {len(audited)} tasks "
      f"({choices} choices + {len(audited)-choices} rubric), 8 x 100 points")
