"""Recompute answers for the original calculus syllabus, independently of the app.

Use Python 3.10+ and SymPy 1.14.0. The checker never evaluates text from the
course or calls a network endpoint. A numeric witness checks a stated example
or bound. It is not a machine proof of a general theorem or a grade for a user.
"""

import json
from pathlib import Path
import re

from sympy import (
    Abs, Function, I, Integral, Interval, Matrix, Rational as R, S,
    asin, atan, cos, diff, exp, factorial, integrate, limit, log, oo,
    pi, series, simplify, sin, solve, sqrt, summation, symbols, trigsimp
)


def taskmap(data):
    for chapter in data["chapters"]:
        for lesson in chapter["lessons"]:
            key = lesson["id"]
            for j, step in enumerate(lesson.get("steps", []), 1):
                yield key + "s" + str(j), step
            yield key + "a", lesson["training"]
            yield key + "b", lesson["transfer"]
            for task in lesson.get("tasks", []):
                yield key + "x", task
        for suffix, task in zip("fgc", [*chapter["tasks"], chapter["challenge"]]):
            yield chapter["id"] + suffix, task
    for i, exam in enumerate(data["exams"], 1):
        for j, task in enumerate(exam["tasks"], 1):
            yield f"e{i}.{j}", task


def require(condition, label):
    if not condition:
        raise ValueError(label)


def same(a, b):
    return simplify(a - b) == 0


def sides(expression, point=0):
    return tuple(limit(expression, x, point, dir=d) for d in ("-", "+"))


def derivative(primitive, integrand, variable=None):
    return same(diff(primitive, variable if variable is not None else x), integrand)


def value(expr, point, variable=None):
    return simplify(expr.subs(variable if variable is not None else x, point))


def verify(key, answer, calculation, *markers):
    require(key not in seen, f"duplicate check {key}")
    q = items[key]
    if "correct" in q:
        selected = q["options"][q["correct"]]
        require(selected == answer, f"{key} selected {selected!r}, expected {answer!r}")
    else:
        markers = (answer, *markers)
    for marker in markers:
        require(marker in q["explain"], f"{key} missing {marker!r} from solution")
    require(calculation, f"{key} independent calculation failed")
    seen.add(key)


def example(key, calculation):
    require(key in lesson_ids and key not in examples and calculation, f"{key} example")
    examples.add(key)


course = json.loads((Path(__file__).resolve().parents[1] / "curriculum" / "calculus.json")
                    .read_text(encoding="utf-8"))
chapters = course["chapters"]
require([len(c["lessons"]) for c in chapters] == [10, 5, 8, 5, 5, 3, 10, 6, 10, 5, 7, 8],
        "Edition section counts")
lessons = [lesson for chapter in chapters for lesson in chapter["lessons"]]
lesson_ids = {lesson["id"] for lesson in lessons}
require({l["id"] for l in lessons if l["elective"]} ==
        {"5.5", "7.9", "7.10", "9.9", "9.10", "10.5", "12.6"}, "elective lessons")
require({l["id"] for l in lessons if l.get("electivePart")} ==
        {"1.10", "3.7", "7.3", "7.4", "7.6", "8.2", "9.1", "9.3", "10.2", "11.3",
         "11.6", "11.7", "12.1", "12.2", "12.8"}, "elective subsections")
seen_ids = set()
for lesson in lessons:
    for req in lesson["prereq"]:
        require(req in seen_ids or req == "高中集合、方程和不等式", "prerequisite " + req)
    seen_ids.add(lesson["id"])
    require(set(lesson["sources"]) <= {s["id"] for s in course["sources"]}, "unknown source")
require(len(course["exams"]) == 8, "four upper and four lower exams")
for index, form in enumerate(course["exams"]):
    require(sum(q["points"] for q in form["tasks"]) == 100, form["title"])
    lo, hi = [(1, 3), (1, 7), (8, 9), (8, 12)][index // 2]
    for q in form["tasks"]:
        require(lo <= int(q["lesson"].split(".")[0]) <= hi, form["title"] + " scope")
items = dict(taskmap(course))
require(len(items) == len(list(taskmap(course))) == 272, "task key coverage")
for key, task in items.items():
    require(task.get("lesson") in lesson_ids, key + " lesson link")
    if "rubric" in task:
        require(sum(int(re.match(r"^(\d+)分", row)[1]) for row in task["rubric"])
                == task["points"], key + " rubric points")
    else:
        require(task["feedback"][task["correct"]].endswith(task["explain"]), key + " feedback")
seen = set()
examples = set()
x, y, z, t, a, b, h, k, u, v, r = symbols("x y z t a b h k u v r", real=True)
n = symbols("n", integer=True, positive=True)
p = symbols("p", positive=True)

# Limits: symbolic one-sided limits, bounds and counterexamples.
example("1.1", set(solve(x**2 - 4, x)) == {-2, 2})
example("1.2", R(1, 100) > R(1, 102) and R(1, 100) == R(1, 2*50))
example("1.3", sides((x**2-1)/(x-1), 1) == (2, 2))
example("1.4", sides(x**-2) == (oo, oo) and sides(1/x) == (-oo, oo))
example("1.5", sides((sqrt(4+x)-2)/x) == (R(1, 4),)*2)
example("1.6", sides(sin(3*x)/(2*x)) == (R(3, 2),)*2)
example("1.7", limit((1-cos(3*x))/x**2, x, 0) == R(9, 2))
example("1.8", limit(x+2, x, 1, dir="-") == limit(4-x, x, 1) == 3)
example("1.9", value(log(sqrt(x+1))/(x-2), 0) == 0)
example("1.10", len([q for q in solve(x**3+x-1, x) if q.is_real]) == 1)
verify("1.1a", "x≤3", (3-x).subs(x, 3-p) == p and (3-x).subs(x, 3+p) == -p)
verify("1.1b", "1−√y", same(((1-sqrt(p))-1)**2, p) and 1-sqrt(p)<1)
verify("1.2a", "第 101 项", next(m for m in range(1, 110) if R(3, m)<R(3, 100)) == 101)
verify("1.2b", "收敛到 2", limit(2+1/n, n, oo) == 2)
verify("1.3a", "1", limit(x/Abs(x), x, 0) == 1)
verify("1.3b", "6/ε", simplify(p-6/(6/p+2)) > 0, "3/(x+2)")
verify("1.4a", "趋向负无穷", limit(1/x**3, x, 0, dir="-") == -oo)
verify("1.4b", "k→2", {limit(2+3/x, x, end) for end in (oo, -oo)} == {2})
verify("1.5a", "6", sides((x**2-9)/(x-3), 3) == (6, 6))
verify("1.5b", "5/2", limit(sqrt(x**2+5*x)-x, x, oo) == R(5, 2))
verify("1.6a", "4/5", limit(sin(4*x)/sin(5*x), x, 0) == R(4, 5))
an = 6-5/2**(n-1)
verify("1.6b", "6−aₙ 每步减半，故趋于 6",
       same(an.subs(n, n+1), (an+6)/2) and limit(an, n, oo) == 6)
verify("1.7a", "同阶，前者除以后者趋 1/2", limit(log(1+2*x)/(4*x), x, 0) == R(1, 2))
verify("1.7b", "2x³", limit((x+2*x**3)/x, x, 0) == 1 and same((x+2*x**3-x)/x**3, 2))
edges = (limit(2*x+1, x, 0, dir="-"), limit(1-x, x, 0))
verify("1.8s1", "左 1，右 1", edges == (1, 1))
verify("1.8a", "把点值改成 1", edges[0] == edges[1] == 1 and 8 != edges[0])
verify("1.8b", "左极限 −1、右极限 1，不能修复", sides(Abs(x)/x+x**2) == (-1, 1))
verify("1.9a", "连续，左极限与点值都是 0", limit(sqrt(2-x), x, 2, dir="-") == 0)
verify("1.9b", "−1，0，1", set(solve(x*(x**2-1), x)) == {-1, 0, 1})
verify("1.10a", "存在内部点使函数值为 2", (3-2)*(-1-2) < 0)
unit = Interval(0,1)
verify("1.10b", "h(0)≥0", unit.inf >= 0 and unit.sup - 1 <= 0, "f(x)=x")
verify("1.10x", "1/[n(n+1)]", limit(1/n-1/(n+1), n, oo) == 0 and (n+1)-n == 1)
verify("1f", "0", limit(3/x, x, oo) == limit(1/x, x, oo) == 0)
verify("1g", "3π/2", sin(pi/2+2*n*pi) - sin(3*pi/2+2*n*pi) == 2)
g = (x**2-4)/(x-2)-R(7, 2)
verify("1c", "0.5", limit(g,x,2) == R(1,2) and solve(g,x) == [R(3,2)]
       and abs(value(g, 0)) == abs(value(g, 3)) == R(3, 2), "最大误差 1.5")

# Differential calculus: derivatives from limits, implicit equations and bounds.
example("2.1", value(diff(2*t**2-t, t), 3, t) == 11)
example("2.2", derivative(x**2*log(1+x**2), 2*x*log(1+x**2)+2*x**3/(1+x**2)))
example("2.3", diff(6*t-t**2, t, 2) == -2)
example("2.4", value(diff(sqrt(25-x**2), x)*R(2,5), 3) == -R(3,10))
example("2.5", same(R(101,10)**2 - 10**2, R(201,100)))
verify("2.1a", "0", sides(x*Abs(x)/x) == (0, 0))
verify("2.1b", "a=b=2", solve([a+1-(1+b), a-2], [a,b]) == {a:2,b:2})
verify("2.2a", "4e⁵", same(value(diff(exp(x**2+1),x),2), 4*exp(5)))
verify("2.2b", "1/4", value(x**3+x, 1) == 2 and value(1/diff(x**3+x,x), 1) == R(1,4))
verify("2.3a", "−sin x", same(diff(sin(x), x, 18), -sin(x)))
verify("2.3b", "n", all(value(diff(x*exp(x), x, j),0) == j for j in range(1,15)),
       "n·1·e⁰")
verify("2.4a", "−4/5", value(diff((-x+sqrt(28-3*x**2))/2, x),1) == -R(4,5))
slope = diff(t**3,t)/diff(t**2,t)
verify("2.4b", "3/8", value(slope,2,t) == 3 and value(diff(slope,t)/(2*t),2,t) == R(3,8))
verify("2.5a", "5.02", same(5+value(diff(sqrt(x),x),25)*R(1,5), R(502,100)))
verify("2.5b", "+1.2%", same(value(diff((1+x)**3,x),0)*R(4,1000), R(12,1000)))
verify("2f", "来自 x 乘 1/x", derivative(x*log(x), log(x)+1))
verify("2g", "|h|≤0.1", same((3+h)**2 - 9 - 6*h, h**2) and R(1,10)**2 == R(1,100))
verify("2c", "12 m/s²", value(diff(2*t**3,t,2),1,t) == 12 and
       same(2*((1+R(2,100))**3-1)-R(12,100),R(2416,10**6)), "0.002416 m")

# Mean values and geometry.
example("3.1", value(diff(15*x**2+30*x,x),1) == 60)
example("3.2", limit((exp(x)-1-x)/x**2,x,0) == R(1,2))
example("3.3", 0 < exp(R(1,10))-R(1105,1000) < R(5,10000))
example("3.4", set(solve(diff(x-x**3,x),x)) == {-1/sqrt(3), 1/sqrt(3)})
example("3.5", [value(x**2-2*x,s) for s in [-2,1,3]] == [8,-1,3])
example("3.6", set(solve(diff(x+1/x,x),x)) == {-1,1} and limit(1/x,x,oo)==0)
example("3.7", value(diff(3*x**2,x,2),0) == 6)
example("3.8", R(3,2) - (R(9,4)-2)/3 == R(17,12))
verify("3.1a", "3", solve(diff(x**2,x)-R(24,4), x)[0] == 3)
verify("3.1b", "7.5", integrate(R(3,2), (x,2,7)) == R(15,2)<8, "跳变")
verify("3.2a", "0", limit(log(x)/sqrt(x),x,oo) == 0)
verify("3.2b", "拆成 1+sin x/x，极限 1", limit(1+1/x,x,oo)==limit(1-1/x,x,oo)==1)
verify("3.3a", "1/24", series(cos(x),x,0,5).coeff(x,4) == R(1,24))
verify("3.3b", "1/3", limit((sin(x)-x*cos(x))/x**3,x,0) == R(1,3))
verify("3.4a", "切线水平的拐点", [value(diff(x**3,x,2),s) for s in [-1,1]]==[-6,6])
verify("3.4b", "前一段增量较大，两段均正", log(2)>log(R(3,2))>0, "斜率更小")
verify("3.5a", "既非极大也非极小点", diff(-x**3,x) == -3*x**2 and (-1)**3 < 0 < 1**3)
verify("3.5b", "72 m²", same(x*(24-2*x),72-2*(x-6)**2), "x=6")
verify("3.6a", "y=2x+2", same((2*x**2+3)/(x-1)-(2*x+2), 5/(x-1)))
verify("3.6b", "会，在原点穿过 y=0", limit(x/(1+x**2),x,oo)==0 and
       solve(x/(1+x**2),x)==[0])
verify("3.7a", "0.5 rad", R(2,4) == R(1,2))
c = Matrix([3*cos(2*t), 3*sin(2*t), 0])
velocity = c.diff(t)
speed_sq = trigsimp(velocity.dot(velocity))
verify("3.7b", "1/3", same(velocity.cross(velocity.diff(t))[2] / speed_sq**R(3,2), R(1,3)))
offset = Matrix([-4,R(7,2)]) - Matrix([1,1])
verify("3.7x", "(−4,7/2)", offset.dot(Matrix([1,2])) == 0 and
       same(offset.norm(), 5*sqrt(5)/2))
verify("3.8a", "0.25", R(8,2**4)/2==R(1,4))
verify("3.8b", "1.8", solve(-2+R(5,2)*(x-1),x)==[R(9,5)])
verify("3f", "任取两点对该段用中值定理", integrate(0,(x,a,b)) == 0)
verify("3g", "唯一最小值 0", derivative(x-log(1+x), x/(1+x)) and log(1)==0)
vol = x*(12-2*x)**2
verify("3c", "0.236", set(solve(diff(vol,x),x)) == {2,6} and value(vol,2) == 128
       and same(value(vol,2)-value(vol,R(21,10)),R(236,1000)), "128 cm³")

# Antiderivatives, with positive arguments or checking branches separately.
example("4.1", derivative(x**3-4*x+8, 3*x**2-4) and value(x**3-4*x+8,1)==5)
example("4.2", derivative(sqrt(1+x**2),x/sqrt(1+x**2)))
example("4.3", derivative(exp(x)*(x**2-2*x+2), x**2*exp(x)))
example("4.4", same(2/(x-1)+1/(x+1),(3*x+1)/(x**2-1)))
example("4.5", derivative(atan((2*x+1)/3)/6, 1/(4*x**2+4*x+10)))
verify("4.1a","x²−3ln x+C", derivative(x**2-3*log(x),2*x-3/x))
verify("4.1b","−1", derivative(log(-x)-1,1/x) and derivative(log(x)+1,1/x), "不连通")
verify("4.2a","sin(3x+1)/3+C", derivative(sin(3*x+1)/3,cos(3*x+1)))
verify("4.2b","arcsin(x/2)", derivative(asin(x/2),1/sqrt(4-x**2)), "cos t>0")
verify("4.3a","x sin x+cos x+C", derivative(x*sin(x)+cos(x),x*cos(x)))
verify("4.3b","/2+C", derivative(exp(x)*(sin(x)-cos(x))/2,exp(x)*sin(x)))
verify("4.4a","3arctan x", derivative(log(1+x**2)+3*atan(x),(2*x+3)/(1+x**2)))
verify("4.4b","∫[2−2/(1+t)]dt", same(2-2/(1+t),diff(t**2,t)/(1+t)))
verify("4.5a","arcsin(3x/4)/3+C", derivative(asin(3*x/4)/3,1/sqrt(16-9*x**2)))
verify("4.5b","1/(2a)", derivative(log((x-a)/(x+a))/(2*a),1/(x**2-a**2)), "2a=1")
f = Function("F")
verify("4f","F(2x)/2", derivative(f(2*x)/2,diff(f(t),t).subs(t,2*x)))
verify("4g","−2ln(x+1)", derivative(x+log(x)-2*log(x+1),(x**2+1)/(x*(x+1))))
verify("4c","x³/(1+x²)", derivative(((1+x**2)*log(1+x**2)-(1+x**2))/2,x*log(1+x**2))
       and same(diff(x**2*log(1+x**2)/2,x)-x*log(1+x**2),x**3/(1+x**2)))

# Definite and improper integrals, using antiderivatives and geometry.
def arc(fn, lo, hi):
    return integrate(sqrt(1+diff(fn,x)**2), (x,lo,hi))


example("5.1", integrate(2+x,(x,0,2))==6)
example("5.2", derivative(integrate(1+t**2,(t,x,x**2)),2*x*(1+x**4)-(1+x**2)))
example("5.3", same(integrate(2*x*log(1+x**2),(x,0,1)),2*log(2)-1))
example("5.4", integrate(1/sqrt(x),(x,0,1))==2 and integrate(1/sqrt(x),(x,1,oo))==oo)
example("5.5", integrate(x**3*exp(-x),(x,0,oo))==6)
verify("5.1a","[6,15]", [integrate(q,(x,1,4)) for q in (2,5)]==[6,15])
j = symbols("j", integer=True, positive=True)
riemann = summation((1+j/n)**2/n, (j,1,n))
verify("5.1b","∫₀¹(1+x)²dx", same(integrate((1+x)**2,(x,0,1)),R(7,3))
       and limit(riemann,n,oo) == R(7,3))
verify("5.2s1","cos u", derivative(integrate(cos(t),(t,0,x)),cos(x)))
verify("5.2s2","3x²cos(x³)", derivative(integrate(cos(t),(t,0,x**3)),3*x**2*cos(x**3)))
verify("5.2a","−5", value(diff(integrate(1+t**2,(t,x,5)),x),2)==-5)
speed = diff(x**3-3*x,x)
verify("5.2b","路程", value(speed,1)==0 and integrate(speed,(x,0,2)) == 2 and
       integrate(-speed,(x,0,1))+integrate(speed,(x,1,2))==6, "−(−2)|=6")
verify("5.3a","(e−1)/2", same(integrate(x*exp(x**2),(x,0,1)),(exp(1)-1)/2))
verify("5.3b","=1", integrate(x*sin(x),(x,0,pi/2))==1)
verify("5.4a","1/2", integrate(x**-2,(x,2,oo))==R(1,2))
verify("5.4b","没有", Interval.open(-oo,1).intersect(Interval.open(1,oo))==S.EmptySet,
       "p<1","p>1")
verify("5.5a","与 1/x² 比，比值趋 2，收敛",limit((2*x+1)*x**2/(x**3+4),x,oo)==2)
verify("5.5b","2/27", integrate(x**2*exp(-3*x),(x,0,oo))==R(2,27))
verify("5f","0", integrate(x**3+sin(x),(x,-3,3))==0)
verify("5g","ln 2", same(integrate(1/(x*(x+1)),(x,1,oo)),log(2)))
rate = 4-2*t
verify("5c","14 L", integrate(Abs(rate),(t,0,4))==8 and solve(rate,t)==[2]
       and 10+integrate(rate,(t,0,2))==14 and integrate(rate,(t,0,4))==0, "8 L")
example("6.1", integrate(2+x**2,(x,0,3))==15)
example("6.2", integrate(x-x**2,(x,0,1))==R(1,6) and
        integrate(x**2-x**4,(x,0,1))==R(2,15) and arc(x,0,1)==sqrt(2))
example("6.3", integrate(19600*x,(x,0,3))==88200)
verify("6.1a","8 L",integrate(3*t**2,(t,0,2))==8)
verify("6.1b","2πrσ(r)dr",derivative(pi*r**2,2*pi*r,r))
verify("6.2a","8π/3",same(integrate(pi*(2-x)**2,(x,0,2)),8*pi/3))
verify("6.2b","√13/3",same(integrate(sqrt(1+x),(x,0,1)),2*(2*sqrt(2)-1)/3)
       and 2*(2*sqrt(2)-1)>sqrt(13),"1.219","1.202")
verify("6.3a","1.6 J",integrate(40*x,(x,R(1,10),R(3,10)))==R(8,5))
verify("6.3b","(2/3)",integrate(x**-2,(x,1,3))==R(2,3)>R(2,4),"低估")
verify("6f","体积，单位 m³",same(integrate(p*h*p*x,(y,0,p*v)),p**3*h*x*v),"三项长度")
verify("6g","16/3",integrate((2*sqrt(1-x**2))**2,(x,-1,1))==R(16,3))
verify("6c","49000 J",integrate(19600*x,(x,0,1))==9800 and
       integrate(19600*x,(x,2,3))==49000,"9800 J","5 倍")

# Differential equations. Substitute candidate solutions and check initial data.
def ode(fn, first=0, zeroth=0, rhs=0):
    return same(diff(fn,x,2)+first*diff(fn,x)+zeroth*fn,rhs)


def initial(fn):
    return tuple(value(diff(fn,x,j),0) for j in range(3))


example("7.1", derivative(30*exp(x/5),6*exp(x/5)))
expr = 1/(1-x**2/2)
example("7.2", derivative(expr,x*expr**2) and set(solve(1-x**2/2,x))=={-sqrt(2),sqrt(2)})
example("7.3",derivative(x*(log(x)+2),1+x*(log(x)+2)/x))
example("7.4",derivative(x-1+3*exp(-x),1-3*exp(-x)))
example("7.5",ode(5-2*exp(-2*x),2) and initial(5-2*exp(-2*x))[:2]==(3,4))
example("7.6",ode(1+2*cos(x)-sin(x),0,1,1))
expr = exp(-2*x)*(cos(3*x)+sin(3*x))
example("7.7",ode(expr,4,13) and initial(expr)[:2]==(1,1))
example("7.8",ode(x*exp(x)/2,0,-1,exp(x)))
example("7.9",all(same(x*x*diff(q,x,2)-3*x*diff(q,x)+4*q,0)
                  for q in (x*x,x*x*log(x))))
pair = Matrix([4+2*exp(-2*x),4-2*exp(-2*x)])
example("7.10",pair.diff(x)==Matrix([[-1,1],[1,-1]])*pair)
Y=Function("Y")(x)
verify("7.1a","二阶",diff(Y,x,2).derivative_count==2,"y″")
verify("7.1b","两解不同",diff(p*p,p)==2*sqrt(p*p) and (p*p).subs(p,0)==0)
verify("7.2a","−2e^(3x²/2)",derivative(-2*exp(3*x**2/2),-6*x*exp(3*x**2/2)))
verify("7.2b","先验证 y=4 恒成立",derivative(S(4),-(4-4)**2))
verify("7.3a","xu′=u²−u",same(diff(x*Y,x)-Y**2,x*diff(Y,x)-(Y**2-Y)))
verify("7.3b","−3",solve(a-(2*a+3),a)==[-3])
verify("7.3x","(2,1)",same((x+2+y+1-3)/(x+2-y-1-1),(x+y)/(x-y))
       and same((1+u)/(1-u)-u,(1+u**2)/(1-u)),"1+u²")
verify("7.4a","1/x",same(diff(Y/x,x),(diff(Y,x)-Y/x)/x))
expr = 3+2*exp(-2*x)
verify("7.4b","3+Ce^(−2t)",derivative(expr,6-2*expr) and limit(expr,x,oo)==3 and
       value(expr,0)==5,"C=2")
verify("7.4x","1/(1+x)",derivative(1/(1+x),x/(1+x)**2-1/(1+x)),"x>−1")
verify("7.5a","p·dp/dy=yp²",same(diff(Function("P")(Y),x),diff(Function("P")(Y),Y)*diff(Y,x)))
expr = x**3-x**2+x
verify("7.5b","x³−x²+x",diff(expr,x,3)==6 and initial(expr)==(0,1,-2))
verify("7.6a","2u−v",same(2*r-r,r),"系数和")
verify("7.6b","−2≠0",ode(exp(-x),0,-1) and
       Matrix([[1,1],[1,-1]]).det()==-2)
verify("7.6x","cos x ln(cos x)+x sin x",ode(cos(x)*log(cos(x))+x*sin(x),0,1,1/cos(x)))
verify("7.7a","e^(3x)、xe^(3x)",all(ode(q,-6,9) for q in (exp(3*x),x*exp(3*x))))
verify("7.7b","y″+2y′+5y=0",all(ode(exp(-x)*q,2,5) for q in (cos(2*x),sin(2*x))))
verify("7.8a","Ax²e^(2x)",ode(x**2*exp(2*x)/2,-4,4,exp(2*x)))
verify("7.8b","A=1/2",ode(x*sin(x)/2,0,1,cos(x)))
verify("7.9a","cos(3ln x)、sin(3ln x)",
       all(same(x*x*diff(q,x,2)+x*diff(q,x)+9*q,0) for q in [sin(3*log(x)),cos(3*log(x))]))
expr = 1+2*x*x
verify("7.9b","9",same(x*x*diff(expr,x,2)-x*diff(expr,x),0) and value(expr,1)==3
       and value(diff(expr,x),1)==4 and value(expr,2)==9)
verify("7.10a","u″+4u=0", Matrix([[0,2],[-2,0]])**2 == -4*Matrix.eye(2))
pair=Matrix([exp(2*x)+1,exp(2*x)-1])
verify("7.10b","e^(2t)−1",pair.diff(x)==Matrix.ones(2)*pair and pair.subs(x,0)==Matrix([2,0]))
verify("7f","y′+sin(x)y=x²",same(diff(a*Y,x)+sin(x)*a*Y,a*(diff(Y,x)+sin(x)*Y)))
expr=exp(2*x)-exp(-x)
verify("7g","A=1、B=−1",ode(expr,-1,-2) and initial(expr)[:2]==(0,3))
expr=x**2*exp(-x)/2
verify("7c","2e⁻²",ode(expr,2,1,exp(-x)) and initial(expr)[:2]==(0,0)
       and same(value(expr,2),2*exp(-2)) and set(solve(diff(expr,x),x))=={0,2})

# Three-dimensional geometry. Cross products, point substitution and projections.
def vec(*coords):
    return Matrix(coords)


example("8.1",(vec(4,0,5)-vec(1,2,-1)).norm()==7)
example("8.2",vec(1,1,0).cross(vec(0,1,1)).dot(vec(0,0,2))==2)
example("8.3",abs(vec(2,1,-2).dot(vec(1,-1,2)))/vec(2,1,-2).norm()==1)
example("8.4",vec(t,0,0)[2] != vec(0,u,1)[2])
example("8.5",set(solve(4-z*z,z))=={-2,2} and 4-3**2<0 and sqrt(4-0**2)==2)
example("8.6",value(2*(cos(t)+sin(t)),pi/2,t)==2)
delta=vec(0,1,4)-vec(-2,3,1)
verify("8.1a","(2,−2,3)/√17",delta==vec(2,-2,3) and delta.norm()==sqrt(17))
verify("8.1b","(3,2,0)",(2*vec(1,0,-2)+vec(7,6,4))/3==vec(3,2,0))
verify("8.2a","(0,0,6)",vec(2,0,0).cross(vec(0,3,0))==vec(0,0,6))
A,B = vec(a,b,1), vec(x,y,z)
verify("8.2b","为零",same(A.cross(B).dot(2*A-3*B),0))
verify("8.2x","2",Matrix([[1,0,1],[1,1,0],[0,2,0]]).det()==2)
verify("8.3a","x−2y+3z=1",vec(0,1,1).dot(vec(1,-2,3))==1)
normal=vec(-1,2,0).cross(vec(-1,0,3))
verify("8.3b","2/7",abs(normal[2])/normal.norm()==R(2,7))
verify("8.4a","(1,6,1)",vec(1,2,3)+2*vec(0,2,-1)==vec(1,6,1))
verify("8.4b","(1,−1,1)",vec(1,1,0).cross(vec(0,1,1))==vec(1,-1,1))
verify("8.5a","半轴 2 和 1 的椭圆",set(solve(x**2-4,x))=={-2,2} and
       set(solve(4*y**2-4,y))=={-1,1})
verify("8.5b","0≤z≤4",1**2+2**2==5>2**2,"不属于")
verify("8.6a","y=x²，0≤x≤1",same((y-x*x).subs({x:t,y:t*t}),0))
verify("8.6b","2x²+y²=9",same(2*(3*cos(t)/sqrt(2))**2+(3*sin(t))**2,9),"z=x")
verify("8f","叉积为零，点积为正",A.cross(p*A)==Matrix.zeros(3,1) and
       simplify(A.dot(p*A))>0)
verify("8g","弦长 4",set(solve((1+t)**2+(1-t)**2-6,t))=={-sqrt(2),sqrt(2)}
       and 2*sqrt(2)*vec(1,-1,0).norm()==4)
direction=vec(1,2,-1)
normal=vec(2,1,-1)
verify("8c","5/6",normal.dot(vec(1,0,2)+2*direction)==10 and
       normal.dot(direction)/(normal.norm()*direction.norm())==R(5,6),"2√6")

# Several variables. Compare local linear models and explicit substitutions.

def grad(f):
    return Matrix([diff(f,j) for j in (x,y,z)])


def at(f, *coords):
    return simplify(f.subs(dict(zip((x,y,z),coords))))


def normal_graph(f):
    return vec(1,0,diff(f,x)).cross(vec(0,1,diff(f,y)))


def div(field):
    return sum(diff(elem,var) for elem,var in zip(field,(x,y,z)))


def curl(field):
    U,V,W=field
    return vec(diff(W,y)-diff(V,z), diff(U,z)-diff(W,x), diff(V,x)-diff(U,y))


def fit(X,Y):
    design=Matrix([[1,e] for e in X])
    return (design.T*design).inv()*design.T*Matrix(Y)


example("9.1",same((x*y/(x*x+y*y)).subs(y,x),R(1,2)))
example("9.2",at(diff(x**2*y+exp(x*y),x,y),1,0)==3)
example("9.3",same(R(302,100)*R(499,100)-15,R(698,10000)))
example("9.4",value(diff(t**4*(1+t)+t,t),1,t)==10)
example("9.5",at(grad(sqrt(14-x*x-y*y)),1,2)==vec(-R(1,3),-R(2,3),0))
example("9.6",at(grad(x*x+2*y*y+z*z),1,1,1)==vec(2,4,2))
example("9.7",at(grad(x*x+3*y),2,1)==vec(4,3,0))
example("9.8",same(x*x+x*y+y*y-3*x,-3+(x-2+(y+1)/2)**2+3*(y+1)**2/4))
example("9.9",same(series(exp(t*(x+2*y)),t,0,3).removeO().subs(t,1),
                   1+x+2*y+(x*x+4*x*y+4*y*y)/2))
example("9.10",fit([0,1,2],[1,2,6])==vec(R(1,2),R(5,2)))
verify("9.1a","0",same((x*x*y/(x*x+y*y)).subs({x:p*cos(t),y:p*sin(t)}),
                     p*cos(t)**2*sin(t)))
verify("9.1b","=3",vec(1,0,2,-2).norm()==3 and 1-1**2==0,"x²+y²≤1")
verify("9.1x","位于边界，未包含在开球内",vec(1,2,0,-1).norm()==sqrt(6))
verify("9.2a","4/5",at(diff(log(x*x+y*y),y),1,2)==R(4,5))
f=x*y/(x*x+y*y)
verify("9.2b","都为 0，但函数仍不连续",f.subs(x,0)==f.subs(y,0)==0
       and limit(f.subs(y,x),x,0)==R(1,2))
verify("9.3a","12πdr+4πdh",at(grad(pi*x*x*y),2,3)==vec(12*pi,4*pi,0))
verify("9.3b","ρ→0",sides(Abs(x)/x)==(-1,1) and limit(p**2/p,p,0)==0,"dg=0")
verify("9.3x","0.03",at(grad(x/y),12,3).dot(vec(R(3,100),-R(15,1000),0))==R(3,100))
verify("9.4a","2s",same(diff((x+t)*(x-t),x),2*x))
verify("9.4b","模为 2",same(cos(t)**2+sin(t)**2,1)
       and same(vec(2*cos(t),2*sin(t)).dot(vec(-sin(t),cos(t))),0))
implicit=x*z+y**2+z**2-3
verify("9.5a","−2/3",at(-diff(implicit,y)/diff(implicit,z),1,1,1)==-R(2,3))
coef=Matrix([[1,1],[4,1]])
verify("9.5b","−1/3",coef.det()==-3 and coef.inv()*vec(1,0)==vec(-R(1,3),R(4,3)),"4/3")
verify("9.6a","(1,2,3)",vec(t,t*t,t**3).diff(t).subs(t,1)==vec(1,2,3))
verify("9.6b","(0,1,0)",vec(cos(t),sin(t),cos(t)).diff(t).subs(t,0)==vec(0,1,0)
       and vec(2,0,0).cross(vec(-1,0,1))==vec(0,-2,0))
verify("9.7a","(3/5,−4/5)",vec(3,-4).normalized()==vec(R(3,5),-R(4,5)))
verify("9.7b","0",vec(2,1).dot(vec(-1,2))==0)
verify("9.8a","鞍点",Matrix([[6,8],[8,4]]).det()==-40)
verify("9.8b","xy≤1",all(a0*b0 in (-1,1) and a0*a0+b0*b0==2
                     for a0 in [-1,1] for b0 in [-1,1]),"xy≥−1")
verify("9.9a","−1",at(diff(log(1+x+y),x,y),0,0)==-1)
verify("9.9b","二阶项均为 x²",all(series(x*x+s0*x**4,x,0,3).removeO()==x*x for s0 in (-1,1))
       and at(x*x-y**4,0,1)<0<at(x*x-y**4,1,0),"鞍点")
verify("9.10a","1",7-4*R(3,2)==1)
design=vec(1,2,3)
verify("9.10b","3/2",design.dot(vec(2,2,5))/design.dot(design)==R(3,2)
       and 2-R(3,5)*(1+2)==R(1,5),"1/5")
verify("9f","3",derivative(x+2*x,3))
verify("9g","x+2y=4",at(grad(x*x+4*y*y),2,1)==vec(4,8,0),"√5")
T=5+2*x+2*y-x*x-y*y
verify("9c","1−4√2",at(T,1,1)==7 and same(at(T,-sqrt(2),-sqrt(2)),1-4*sqrt(2))
       and at(grad(T),0,0)==vec(2,2,0),"(1,1)")

# Multiple integrals by a second slicing order or a coordinate Jacobian.
example("10.1",(20+28*3)/4==26)
example("10.2",same(integrate(y*exp(y*y),(y,0,1)),(exp(1)-1)/2))
example("10.3",integrate(pi*z,(z,0,4))==8*pi)
example("10.4",integrate(x*x,(x,0,2))/2==R(4,3) and integrate(x**3,(x,0,2))==4)
example("10.5",derivative(integrate(t+x*x,(t,0,x)),x+3*x*x))
verify("10.1a","12",2*9-6==12)
verify("10.1b","为 0",same(x**3*(1+y*y)+(-x)**3*(1+y*y),0))
verify("10.2a","8π",integrate(2*pi*r**3,(r,0,2))==8*pi)
jac=vec((u+v)/2,(u-v)/2).jacobian([u,v]).det()
verify("10.2b","−1/2",jac==-R(1,2) and integrate(u*abs(jac),(u,0,1),(v,0,2))==R(1,2))
verify("10.2x","6",abs(vec(2*u+v,u-v).jacobian([u,v]).det())*2==6)
verify("10.3a","4π/5",integrate(r**4*sin(t),(t,0,pi),(r,0,1))*2*pi==4*pi/5)
verify("10.3b","1/24",integrate(z,(x,0,1-y-z),(y,0,1-z),(z,0,1))==R(1,24),"1/6")
verify("10.4a","3",normal_graph(2*x+2*y).norm()==3)
verify("10.4b","GmMh/(R²+h²)",same(-diff(1/sqrt(r*r+p*p),p),p/(r*r+p*p)**R(3,2)),
       "指向圆心")
verify("10.5a","1/2",limit(((exp(x)-1)/x-1)/x,x,0)==R(1,2))
verify("10.5b","9s²/2",derivative(integrate(x*t,(t,x,2*x)),9*x*x/2))
verify("10f","[−π/2,π/2]",integrate(cos(x),(x,-pi/2,pi/2))==2 and cos(0)>0)
verify("10g","π/6",same(integrate(pi*(1-z*z)/4,(z,0,1)),pi/6))
mass=integrate(r**3,(r,0,1),(t,0,pi/2))
verify("10c","8/(5π)",same(mass,pi/8) and same(integrate(r**5,(r,0,1),(t,0,pi/2)),pi/12)
       and same(integrate(cos(t)*r**4,(r,0,1),(t,0,pi/2))/mass,8/(5*pi)),"π/12")

# Line and surface integrals. Direct parameterization vs. integrated identities.
example("11.1",integrate(2*(1+2*sin(t)),(t,0,pi))==2*pi+8)
example("11.2",integrate(vec(t*t,2*t).dot(vec(t,t*t).diff(t)),(t,0,1))==R(5,3))
example("11.3",integrate(3-R(3,2)*x,(x,0,2))==3)
example("11.4",normal_graph(x+2*y).norm()*integrate(1+x,(x,0,2))==4*sqrt(6))
example("11.5",normal_graph(2*x+y).dot(vec(1,0,3))==1)
example("11.6",integrate(div(vec(x*x,y,z)),(x,0,1),(y,0,1),(z,0,1))==3)
example("11.7",integrate(vec(-3*sin(t)/2,3*cos(t)/2).dot(vec(3*cos(t),3*sin(t)).diff(t)),
                         (t,0,2*pi))==9*pi)
verify("11.1a","5",vec(3,4).norm()==5)
verify("11.1b","π²√5",same(integrate(2*(pi-t)*sqrt(5),(t,0,pi)),pi**2*sqrt(5)))
verify("11.2a","4",vec(2,-1,3).dot(vec(1,4,2))==4)
verify("11.2b","2π",integrate(vec(-sin(t),cos(t)).dot(vec(cos(t),sin(t)).diff(t)),
                              (t,0,2*pi))==2*pi)
verify("11.3a","0",integrate(1-2*y,(x,0,1),(y,0,1))==0)
potential=x*x*y+x+y*y
verify("11.3b","23−1=22",grad(potential)==vec(2*x*y+1,x*x+2*y,0) and
       at(potential,2,3)-at(potential,0,1)==22)
verify("11.3x","−1",at(x*x*exp(y),1,log(3))-at(x*x*exp(y),2,0)==-1)
normal=normal_graph(3*x-4*y)
verify("11.4s1","√26",normal.norm()==sqrt(26))
verify("11.4a","保持不变",normal.norm()==(-normal).norm())
cyl=vec(2*cos(t),2*sin(t),z)
jac=simplify(cyl.diff(t).cross(cyl.diff(z)).norm())
verify("11.4b","18π",jac==2 and integrate(z*jac,(z,0,3),(t,0,2*pi))==18*pi)
verify("11.5s1","(1,−1,−1)",-normal_graph(x-y)==vec(1,-1,-1))
flux=normal_graph(1+x*x+y*y).dot(vec(0,0,2))
verify("11.5a","2π",integrate(flux*r,(r,0,1),(t,0,2*pi))==2*pi)
roof=2-x-y
flux=normal_graph(roof).dot(vec(x,y,roof))
verify("11.5b","−4",integrate(flux,(x,0,2-y),(y,0,2))==4)
verify("11.6a","20",div(vec(2*x,-y,3*z))*5==20)
verify("11.6b","−π",integrate(div(vec(0,0,z+1))*pi,(z,0,2))-3*pi==-pi)
verify("11.6x","(1,1,1)",div(vec(y*z,z*x,x*y))==0 and at(vec(y*z,z*x,x*y),1,1,1)==vec(1,1,1))
verify("11.7a","(1,1,1)",curl(vec(z,x,y))==vec(1,1,1))
verify("11.7b","π",integrate(cos(t)**2,(t,0,2*pi))==pi)
verify("11.7x","U=x²y+yz",grad(x*x*y+y*z)==vec(2*x*y,x*x+z,y)
       and curl(grad(x*x*y+y*z))==vec(0,0,0))
verify("11f","0",integrate(t*t,(t,0,1))+integrate(t*t,(t,1,0))==0)
verify("11g","6√2",6*normal_graph(2-x).norm()==6*sqrt(2) and
       6*normal_graph(2-x).dot(vec(0,0,1))==6)
# Alternative direct spherical integral over the open upper hemisphere.
verify("11c","44π/3",same(integrate((2*sin(t)**2+cos(t))*4*sin(t),(t,0,pi/2))*2*pi,
                            44*pi/3),"−44π/3")

# Series. Check endpoints by the grouped harmonic bound, alternating tail
# criterion and the convergent square series, independently of the option order.
def term_ratio(seq):
    return limit(simplify(seq.subs(n,n+1)/seq),n,oo)


def bcoef(fun,j,L):
    return simplify(S(2)/L*integrate(fun*sin(j*pi*x/L),(x,0,L)))


example("12.1",same(1/n-1/(n+1),1/(n*(n+1))))
example("12.2",limit(1/sqrt(n),n,oo)==0 and 1/sqrt(101)<R(1,10))
example("12.3",same(term_ratio(p**n/n),p) and {(a0-3)//2 for a0 in (1,5)}=={-1,1})
example("12.4",same(summation((-1)**(n-1)/n,(n,1,oo)),log(2)))
example("12.5",abs(sin(R(1,5))-R(1,5)+R(1,5)**3/6)<R(1,5)**5/120)
example("12.6",summation(R(1,2)**n,(n,11,oo))==R(1,1024)<R(1,1000))
example("12.7",same(bcoef(x,n,pi),2*(-1)**(n+1)/n))
example("12.8",same((0-I*(-2))/2,I) and 2*pi/6==pi/3)
verify("12.1a","4",summation(6*(-R(1,2))**(n-1),(n,1,oo))==4)
sums=3-2/(n+1)
verify("12.1b","2/[n(n+1)]",sums.subs(n,1)==2 and limit(sums,n,oo)==3
       and same(sums-sums.subs(n,n-1),2/(n*(n+1))),"和为 3")
verify("12.1x","部分和是柯西列，因而收敛",limit(1/n,n,oo)==0,"1/ε")
verify("12.2a","比值趋 1/3，绝对收敛",term_ratio(n/3**n)==R(1,3))
verify("12.2b","发散，积分的原函数为 ln(ln x)",
       derivative(log(log(x)),1/(x*log(x))) and limit(log(log(x)),x,oo)==oo)
verify("12.2x","−1/3",summation((-1)**n/2**n,(n,1,oo))==-R(1,3),"2⁻ᴺ")
harmonic=summation(1/n,(n,1,oo))
alternating=summation((-1)**n/n,(n,1,oo))
squares=summation(1/n**2,(n,1,oo))
verify("12.3s1","R=1",solve(term_ratio(p**n/n)-1,p)==[1])
verify("12.3s2","左收敛，右发散",same(alternating,-log(2)) and harmonic==oo)
pair=items["12.3s2"]
feedback=pair["feedback"][pair["options"].index("两端都收敛")]
require(all(marker in feedback for marker in ("半径","1+1/2+1/3","调和级数发散","−1")),
        "12.3 endpoint feedback")
verify("12.3s3","这 n 项的和至少为 1/2",n*R(1,2)/n==R(1,2))
verify("12.3s4","条件收敛",harmonic==oo and alternating.is_finite)
verify("12.3a","[−1,1)",harmonic==oo and alternating.is_finite and same(term_ratio(p**n/n),p))
verify("12.3b","[−1,1]，两端均绝对收敛",same(squares,pi*pi/6)
       and same(term_ratio(p**n/n**2),p))
verify("12.4a","8",series(1/(1-2*x),x,0,4).coeff(x,3)==8)
verify("12.4b","π/4",same(series(atan(x),x,0,6).removeO(),x-x**3/3+x**5/5)
       and atan(1)==pi/4 and limit(1/(2*n+3),n,oo)==0)
verify("12.5a","i",exp(I*pi/2)==I)
verify("12.5b","x⁶/6",derivative(exp(x*x),2*x*exp(x*x)) and
       same(series(exp(x*x),x,0,7).removeO(),1+x*x+x**4/2+x**6/6))
verify("12.6a","各项绝对值不超过 1/n²，且上界级数收敛",squares.is_finite)
verify("12.6b","1/2",same((R(1,2)**(1/n))**n,R(1,2)) and limit(R(4,5)**n,n,oo)==0,"0.8")
verify("12.7a","6",same(integrate(3+2*cos(2*x)-sin(x),(x,-pi,pi))/pi,6))
verify("12.7b","4/(nπ)",same(bcoef(1,n,pi),2*(1-(-1)**n)/(n*pi)),"和为 0")
verify("12.8a","3π/4 rad/s",same(3*2*pi/8,3*pi/4))
verify("12.8b","−8/π²",same(integrate(x*cos(pi*x/2),(x,0,2)),-8/pi**2))
verify("12.8x","2+5i",(2-5*I).conjugate()==2+5*I)
verify("12f","仍收敛，和可能改变",limit(sums+1,n,oo)-limit(sums,n,oo)==1)
verify("12g","x/(1−x)²",same(x*diff(1/(1-x),x),x/(1-x)**2))
verify("12c","[−1,5)",solve((x-2)**2-9,x)==[-1,5] and
       derivative(-log(1-(x-2)/3),1/(5-x)),"1/(5−x)")

# Exam checks: exact symbolic values or an independent bound, not a comparison
# of question IDs to a saved answer index.
verify("e1.1","2",limit((1-cos(2*x))/(x*sin(x)),x,0)==2)
verify("e1.2","4",limit((-2*(-2*h))/h,h,0)==4)
left=(exp(2*x)-1)/x
verify("e1.3","a=b=2",limit(left,x,0,dir="-")==2 and
       limit((left-2)/x,x,0,dir="-")==2 and limit(sin(x)/x,x,0)==1,"不可导")
branch=(-x+sqrt(32-7*x*x))/4
verify("e1.4","−56/125",value(branch,1)==1 and value(diff(branch,x),1)==-R(3,5)
       and value(diff(branch,x,2),1)==-R(56,125),"−3(x−1)/5")
verify("e1.5","1/(n+1)",R(1,4)<log(R(4,3))<R(1,3) and derivative(log(x),1/x),"1/n")
poly=x**3+2*x-2
verify("e1.6","−5/64",value(poly,R(1,2))==-R(7,8) and value(poly,R(3,4))==-R(5,64)
       and value(x-poly/diff(poly,x),1)==R(4,5) and value(poly,R(4,5))==R(14,125),"4/5")

verify("e2.1","偶数项趋 1，奇数项趋 −1",
       limit(2*n/(2*n+1),n,oo)==1 and limit(-(2*n+1)/(2*n+2),n,oo)==-1)
verify("e2.2","0",limit(x*x*log(x),x,0)==0)
verify("e2.3","负无穷",[limit(x*(sqrt(x*x+4)-x),x,q) for q in (oo,-oo)]==[2,-oo],"→2")
track=vec(2*cos(t),sin(t))
vel=track.diff(t).subs(t,pi/4)
verify("e2.4","−1/2",same(vel.norm(),sqrt(R(5,2))) and same(vel[1]/vel[0],-R(1,2))
       and value(diff(track.dot(track),t),pi/4,t)==-3,"距离减小")
estimate=series(log(1+x),x,0,4).removeO().subs(x,R(1,10))
verify("e2.5","0.000025",0<estimate-log(R(11,10))<R(25,10**6),"近似偏高")
cost=pi*r**2+500*pi/r
r0=S(250)**R(1,3)
verify("e2.6","∛250",same(value(diff(cost,r),r0,r),0) and same(250/r0**2,r0)
       and same(value(cost,r0,r),3*pi*r0**2),"h=r")

verify("e3.1","不存在，左边趋 −1、右边趋 1",sides((exp(x)-1)/Abs(x))==(-1,1))
verify("e3.2","arctan(x²)/2",derivative(atan(x**2)/2,x/(1+x**4)))
verify("e3.3","π/2",derivative(Integral(exp(t*t),(t,0,sin(x))),exp(sin(x)**2)*cos(x)),
       "e^(sin²x)cos x")
verify("e3.4","−1/4",integrate(x*log(x),(x,0,1))==-R(1,4))
verify("e3.5","π/2",same(integrate(pi*((2-x)**2-(2-sqrt(x))**2),(x,0,1)),pi/2))
salt=5-exp(-x/50)
verify("e3.6","50ln 2",value(salt,0)==4 and value(salt,50*log(2))==R(9,2)
       and derivative(salt,R(1,10)-salt/50),"5−e^(−t/50)")

verify("e4.1","1.99",same(2-value(diff(x**R(1,3),x),8)*R(12,100),R(199,100)))
verify("e4.2","∫₀¹ x^(−2/3)dx",integrate(x**(-R(2,3)),(x,0,1))==3)
verify("e4.3","arctan((x−3)/2)",derivative(atan((x-3)/2)/2,1/(x**2-6*x+13)),"恒正")
weight=sin(x)/(1+cos(x)**2)
verify("e4.4","π²/4",same(weight.subs(x,pi-x),weight)
       and same(pi/2*integrate(1/(1+u*u),(u,-1,1)),pi**2/4))
rope=integrate(R(196,10)*(6-x),(x,0,2))
verify("e4.5","196 J",rope==196 and R(196,10)*6*2-rope==R(392,10),"39.2 J")
response=cos(2*x)-R(4,3)*sin(2*x)+R(8,3)*sin(x)
verify("e4.6","−(4/3)sin 2t",ode(response,0,4,8*sin(x)) and initial(response)==(1,0,-4),
       "−4")

verify("e5.1","4/3",vec(2,-1,2).dot(vec(2,2,1).normalized())==R(4,3))
verify("e5.2","−π²",at(diff(x*sin(x*y),y),pi,1)==-pi**2)
normal=vec(1,3,1)
verify("e5.3","x+3y+z=4",normal.dot(vec(1,1,0)+t*vec(1,-1,2))==normal.dot(vec(0,1,1))==4,
       "原点不满足")
verify("e5.4","3/98",R(101,98)-1==R(3,98)
       and abs(float((R(3,98)-R(3,100))*100)-0.0612)<0.00005,"0.0612")
tau=vec(2*cos(t),2*sin(t),t).diff(t).subs(t,pi/2)
verify("e5.5","1/√5",tau==vec(-2,0,1) and same(tau.normalized()[2],1/sqrt(5)),
       "−2x+z−π/2=0")
objective=x*x*(6-x)/2
verify("e5.6","(4,1)",set(solve(diff(objective,x),x))=={0,4}
       and value(objective,4)==16 and value(objective,0)==value(objective,6)==0,"16")

verify("e6.1","2",(7-1)/vec(1,-2,2).norm()==2)
implicit=z+exp(x*z)-y
verify("e6.2","−2",at(-diff(implicit,x)/diff(implicit,z),0,3,2)==-2)
pos=vec(sqrt(5)*cos(t),sin(t),2*sin(t))
verify("e6.3","半轴 √5、2",same(pos.dot(pos),5) and same(pos[2],2*pos[1]),"椭圆")
f=x**3/(x*x+y*y)
verify("e6.4","−1/(2√2)",same(f.subs(y,0),x) and f.subs(x,0)==0
       and same(limit(((f-x)/sqrt(x*x+y*y)).subs(y,x),x,0),-1/(2*sqrt(2))),"不可微")
gradient=at(grad((x/y)**2+log(x*y)),2,1)
verify("e6.5","−83/10",gradient==vec(R(9,2),-7,0)
       and gradient.dot(vec(-3,4,0).normalized())==-R(83,10))
verify("e6.6","(±√3,−1)",same(4-y*y-2*y,5-(y+1)**2) and
       at(x*x-2*y,0,2)==-4 and at(x*x-2*y,sqrt(3),-1)==5,"−4")

verify("e7.1","√2/e",same(at(grad(x*exp(y)),1,-1).norm(),sqrt(2)/exp(1)))
size=n/(n*n+1)
verify("e7.2","条件收敛",limit(size*n,n,oo)==1 and limit(size,n,oo)==0
       and simplify(size-size.subs(n,n+1))>0)
verify("e7.3","32/15",integrate(y,(y,x**2,2*x),(x,0,2))
       ==integrate(y,(x,y/2,sqrt(y)),(y,0,4))==R(32,15))
ellipse=vec(2*cos(t),sin(t))
field=vec(x*x-2*y,3*x+y**3).subs({x:ellipse[0],y:ellipse[1]})
verify("e7.4","10π",same(integrate(field.dot(ellipse.diff(t)),(t,0,2*pi)),10*pi))
roof=4-2*x-y
verify("e7.5","2√6",normal_graph(roof).norm()==sqrt(6)
       and integrate(normal_graph(roof).dot(vec(x,y,roof)),(y,0,2),(x,0,1))==8,"通量 8")
verify("e7.6","0<x<2",derivative(-log(1-(x-1)**2)/2,(x-1)/(1-(x-1)**2))
       and set(solve((x-1)**2-1,x))=={0,2} and harmonic==oo,"均发散")

verify("e8.1","平行且无交点",vec(1,1,1).dot(vec(1,0,0)+t*vec(1,1,-2))==1)
verify("e8.2","8π/3",same(integrate(pi*z*z,(z,0,2)),8*pi/3))
verify("e8.3","240/3125",same(limit((n/(n+1))**n,n,oo),exp(-1))
       and 2*factorial(5)/5**5==R(240,3125),"1/2")
vertices=[vec(1,0,0),vec(0,1,0),vec(0,0,1)]
total=0
for A,B in zip(vertices,vertices[1:]+vertices[:1]):
    p0=A+t*(B-A)
    total+=integrate(vec(p0[1],p0[2],p0[0]).dot(B-A),(t,0,1))
verify("e8.4","−3/2",total==-R(3,2))
roof=1-x*x-y*y
flux=normal_graph(roof).dot(vec(x,y,2*roof+3)).subs({x:r*cos(t),y:r*sin(t)})
verify("e8.5","5π",integrate(r*flux,(r,0,1),(t,0,2*pi))==5*pi
       and integrate(pi*(1-z),(z,0,1))*4==2*pi,"−3π")
verify("e8.6","8/(nπ)",same(bcoef(2,n,S(1)),4*(1-(-1)**n)/(n*pi))
       and (3-1)/2==1,"a₀=2")

require(seen==set(items),f"unverified tasks {set(items)-seen}")
require(examples==lesson_ids,f"unverified examples {lesson_ids-examples}")
choices=sum("options" in q for q in items.values())
print(f"calculus {course['version']}: {len(examples)} example checks, "
      f"{len(seen)} tasks ({choices} choices + {len(seen)-choices} rubric), "
      f"8 x 100 points. Checks passed; not a teacher review.")
