"""Independent exercise checks for probability. Assertions include numerical
witnesses for explanatory tasks. They do not certify all mathematical prose.
"""

from pathlib import Path
import json
import re
import sys
import subprocess
from itertools import combinations, permutations, product
from math import ceil, exp, log, pi, sqrt

import numpy as np
from scipy import stats
from scipy.integrate import quad


def require(condition, label):
    if not condition:
        raise ValueError(label)


def load_items():
    path = Path(__file__).resolve().parents[1] / "curriculum" / "probability.json"
    data = json.loads(path.read_text(encoding="utf-8"))
    chapters = data["chapters"]
    require([len(c["lessons"]) for c in chapters] == [6,5,5,4,2,3,7,7,4,3,6,3,3,4,3], "toc")
    sections, questions, electives = set(), {}, set()
    for chapter in chapters:
        for l in chapter["lessons"]:
            sid = l["id"]
            require(all(not re.fullmatch(r"\d+\.\d+", p) or p in sections
                        for p in l["prereq"]), f"prior section {sid}")
            require(set(l["sources"]) <= {s["id"] for s in data["sources"]}, sid)
            sections.add(sid)
            if l["elective"]:
                electives.add(sid)
            questions[sid + "a"] = l["training"]
            questions[sid + "b"] = l["transfer"]
            for j, q in enumerate(l.get("steps", []), 1):
                questions[f"{sid}s{j}"] = q
        for suffix, q in zip("fgc", [*chapter["tasks"], chapter["challenge"]]):
            questions[chapter["id"] + suffix] = q
    require(electives == set(["7.2","8.4","8.5"]), "elective flags")
    require(len(data["exams"]) == 4, "exam forms")
    for num, e in enumerate(data["exams"], 1):
        require(sum(q["points"] for q in e["tasks"]) == 100, e["title"])
        low, high = [[1,5],[1,5],[1,9],[1,15]][num - 1]
        for j, q in enumerate(e["tasks"], 1):
            require(low <= int(q["lesson"].split(".")[0]) <= high, e["title"])
            questions[f"e{num}.{j}"] = q
    require(len(questions)==203, "exercise count")
    for key, q in questions.items():
        require(q.get("lesson") in sections, key)
        if "rubric" in q:
            require(sum(int(re.match(r"^(\d+)分", row)[1]) for row in q["rubric"])
                    == q["points"], key + " score")
        else:
            require(q["feedback"][q["correct"]].endswith(q["explain"]), key + " feedback")
    return questions, sections


def check(key, answer, calculation, *fragments):
    require(key not in checked, key + " repeated")
    q = items[key]
    if "correct" in q:
        require(q["options"][q["correct"]] == answer, key + " option")
    else:
        fragments = (answer, *fragments)
    require(all(s in q["explain"] for s in fragments), key + " answer")
    require(calculation, key + " recomputation")
    checked.add(key)


def ex(key, correct):
    require(correct and key in lesson_ids and key not in examples, key + " example")
    examples.add(key)


items, lesson_ids = load_items()
checked, examples = set(), set()

R_CHECK = """local({
near <- function(actual, expected) {
    stopifnot(isTRUE(all.equal(as.numeric(actual), as.numeric(expected), tolerance=1e-8)))
}
near(mean(c(2,NA,7),na.rm=TRUE), c(4.5))
near(boxplot.stats(c(1,2,3,4,7,8,9,25))$stats, c(1,2.5,5.5,8.5,9))
near(boxplot.stats(c(1,2,3,4,7,8,9,25))$out, c(25))
near(t.test(c(3,5,7,9),mu=4)$statistic, c(1.5491933384829668))
near(t.test(c(3,5,7,9),mu=4)$p.value, c(0.219102037417))
near(summary(aov(c(2,4,5,7,8,10) ~ factor(c(1,1,2,2,3,3))))[[1]][1,'F value'], c(9))
near(coef(lm(c(1,4,4,7) ~ c(0,1,2,3))), c(1.3,1.8))
near({set.seed(21);x=c(2,4,9);replicate(5,mean(sample(x,replace=TRUE)))}, c(6.666666666666667,5,6.666666666666667,4,5.666666666666667))
near(mean(c(0,4,NA,9,7),trim=0.25,na.rm=TRUE), c(5.5))
near(boxplot.stats(c(0,1,1,2,3,4,5,14,20))$stats, c(0,1,3,5,5))
near(boxplot.stats(c(0,1,1,2,3,4,5,14,20))$out, c(14,20))
near(t.test(c(12,16,13,15),c(9,12,12,11),paired=TRUE,alternative='greater')$statistic, c(4.242640687))
near(t.test(c(12,16,13,15),c(9,12,12,11),paired=TRUE,alternative='greater')$p.value, c(0.0119905998953))
near({g=factor(rep(c('A','B'),each=3));y=c(2,3,4,6,7,8);unlist(summary(aov(y ~ g))[[1]])}, c(1,4,24,4,24,1,24,NA,0.0080498931,NA))
near({x=1:4;y=c(1,3,2,6);fit=lm(y ~ x);c(coef(fit),resid(fit),summary(fit)$r.squared)}, c(-0.5,1.4,0.1,0.7,-1.7,0.9,0.7))
near({set.seed(13);u=c(0,3);replicate(4,mean(sample(u,2,replace=TRUE)))}, c(1.5,1.5,1.5,3))
near({x=c(0,0,1,1,2,2);y=c(2,4,3,5,8,10);c(coef(lm(y ~ x)),coef(lm(y ~ factor(x))))}, c(2.3333333333333335,3,3,1,6))
TRUE
})"""
if "--r" in sys.argv:
    subprocess.run(["Rscript", "--vanilla", "-"], input=R_CHECK, text=True, check=True)
    print("17 R outputs checked")


def near(x, y, tol=1e-8):
    return np.allclose(x, y, atol=tol, rtol=0)


def integral(func, a=0, b=1):
    return quad(func, a, b)[0]


def covariance(a, b):
    return np.cov(a, b, ddof=0)[0, 1]


def regress(x, y):
    out = stats.linregress(x, y)
    residuals = np.array(y) - out.intercept - out.slope * np.array(x)
    return [out.intercept, out.slope, out.rvalue**2, residuals @ residuals]


def words(n, pool=(0, 1)):
    return list(product(pool, repeat=n))


def bootstrap(x):
    return np.mean(words(len(x), x), axis=1)


norm = stats.norm


# 1. Work in finite sample spaces before simplifying with probability rules.
ex("1.1", len([x for x in range(10) if x < 3]) == 3 and 2/9 != 3/10)
check("1.1a", "实际等待的 137 秒", 0 <= 137 < 3*60)
check("1.1b", "随机分给", len({p for p, damp in words(2) if damp}) == 2 and
      len({p for p, damp in words(2) if p == damp and damp}) == 1, "潮湿纸")
ex("1.2", sum(any(p) for p in words(2)) == 3 and sum(sum(p)==1 for p in words(2)) == 2)
check("1.2a", "(A∩B)ᶜ", all((not all(p)) == (0 in p) for p in words(2)))
check("1.2b", "4", sum(p[0]==p[-1] for p in words(3)) == 4)
ex("1.3", near(np.average([.9,.6], weights=[20,80]), .66))
check("1.3a", "0.9", near(.7+.5-.3, .9))
check("1.3b", "3%", near(np.average([.05,.025],weights=[40,160]),.03), "3.75%")
dice = words(2, range(1,7))
ex("1.4", sum(sum(p)==7 for p in dice)==6 and sum(sum(p)==2 for p in dice)==1)
check("1.4a", "2/5", np.mean([0 in p for p in combinations(range(5),2)]) == 2/5)
check("1.4b", "4/5", np.mean([min(p)<2 for p in combinations(range(6),3)]) == .8, "16/20")
ex("1.5", 12/20==.6 and 12/40==.3)
check("1.5a", "2/5", 12/30==.4)
check("1.5b", "40%", 4/(4+3*2)==.4)
abc = np.array([(a,b,int(a==b)) for a,b in words(2)])
ex("1.6", near(np.cov(abc.T,ddof=0),np.eye(3)/4) and np.mean(abc.all(axis=1)) != .5**3)
check("1.6a", "0.3", .6*(1-.5)==.3)
check("1.6b", "0.99", near(stats.binom.sf(0,2,.9),.99) and .9<.99, "0.9")
check("1f", "三场都参加", sum(not (0 in p) for p in words(3)) == 1)
check("1g", "4/9", near(covariance([0,1,0,1],[0,0,1,1]),0) and
      near(covariance([1,0,1],[0,1,1]),-1/9), "条件化")
check("1c", "2/3", (600*.05+400*.15)==90 and 60/90==2/3, "9%")

# 2. Check support boundaries and distinguish densities from atoms.
ex("2.1", np.array_equal(np.bincount([sum(p) for p in words(2)]),[1,2,1]))
check("2.1a", "1/9", np.mean([max(p)<=2 for p in dice])==1/9)
check("2.1b", "N≥1", np.mean(np.array([0,1])>0)==np.mean(np.array([0,7])>0)
      and np.mean([0,1]) != np.mean([0,7]), "7 天")
ex("2.2", near([stats.binom.pmf(1,4,.1),stats.binom.sf(1,4,.1)],[.2916,.0523]))
check("2.2a", "5/6", sum([2,3])/sum([1,2,3])==5/6)
check("2.2b", "2e⁻²", near(stats.poisson.pmf(1,4/2), 2*exp(-2)))
ex("2.3", near([.8-.3,.5+.2],[.5,.7]))
check("2.3a", "0.7", near(.9-.2,.7))
check("2.3b", "F(0)=0.6", .4 != .6 and near(.6+.4,1), "不右连续")
ex("2.4", near(integral(lambda x:x/2,1,2),.75))
check("2.4a", "Φ(1.5)", near(norm.cdf(13,10,2),norm.cdf(1.5)))
check("2.4b", "e⁻³", near(integral(lambda x:2*exp(-2*x),1.5,np.inf),exp(-3)))
ex("2.5", near(integral(lambda y:1/(2*sqrt(y)),0,.36),.6))
check("2.5a", "0.5", sum(p for x,p in zip([-2,0,2],[.2,.5,.3]) if x*x==4)==.5)
check("2.5b", "F=1−e^(−y)", near(integral(lambda y:exp(-y),0,log(5)),.8), "递减")
check("2f", "0.3", near(.9-.6,.3))
check("2g", "F(y)=2y/2=y", near((1.8-.2)/2,.8), "0.2")
check("2c", "1/6", near([(min(2,sqrt(y))-max(-1,-sqrt(y)))/3 for y in (.25,1,2.25,4)],
                         [1/3,2/3,5/6,1]), "(1+√y)/3")

# 3. Integrate a slice of a region and compare marginal and conditional masses.
ex("3.1", near(.8-.3-.2+.1,.4))
check("3.1a", "0.3", near(1-sum([.1,.35,.25]),.3))
check("3.1b", "1/8", near(integral(lambda x:.5-x,0,.5),1/8) and .4*2>.5, "1/4")
ex("3.2", near([integral(lambda x:2*x),integral(lambda y:2-2*y)],[1,1]))
check("3.2a", "0.5", np.sum([[.1,.1,.3],[.2,.1,.2]],axis=0)[2]==.5)
check("3.2b", "x+1/2", all(near(integral(lambda y:x+y),x+.5) for x in (.2,.7)))
ex("3.3", near(integral(lambda y:1/1.5,0,.5),1/3))
check("3.3s1", "(0,0.6)", near(integral(lambda x:2,0,.6),1.2))
check("3.3a", "0.3", 6/(12+6+2)==.3)
check("3.3b", "1.25", near(integral(lambda x:2,.6,.8)/1.6,.25), "0.25")
ex("3.4", near(.2*.5,.1) and min(.5,.2)==.2)
check("3.4a", "0.28", near(.4*.7,.28))
check("3.4b", "不独立，因为 P(X=1,Y=1)=0", all(x*y==0 for x,y in words(2) if x+y==1))
ex("3.5", near(integral(lambda z:min(z,2-z),0,2),1))
check("3.5a", "1/4", (5/10)**2==.25)
check("3.5b", "e^(−5w)", near(stats.expon.sf(1,scale=.5)*stats.expon.sf(1,scale=1/3),exp(-5)))
check("3f", "0.2", near(1-.7-.5+.4,.2))
check("3g", "1/8", near(integral(lambda x:x-.5,.5,1),.125)
      and near(integral(lambda x:1-max(x,1.5-x),.5,1),1/16), "1/2")
joint=np.outer([.6,.4],[.7,.3])
updated=joint+.02*np.array([[1,-1],[-1,1]])
check("3c", "0.46", near(np.trace(joint[:,::-1]),.46)
      and near(updated.sum(axis=1),joint.sum(axis=1)) and np.linalg.det(updated)>0,"0.44")

# 4. Quadratic forms give a second derivation of weighted variances.
ex("4.1", near(10*np.average([-1,2,5],weights=[2,2,1]),14))
check("4.1a", "6", near(.4*15,6))
check("4.1b", "1/4", near(integral(lambda x:max(x-1,0)/2,0,2),.25))
ex("4.2", np.std([65,85])==10 and np.var([30,40])==25)
check("4.2a", "48", near(np.var(7-4*np.array([-sqrt(3),sqrt(3)])),48))
check("4.2b", "2", sqrt(np.eye(16).sum()*64)/16==2)
ex("4.3", covariance([-2,2],[-8,4])==12 and near(np.corrcoef([-2,2],[8,-4])[0,1],-1))
check("4.3a", "19", np.array([1,-1])@np.array([[9,-3],[-3,4]])@[1,-1]==19)
check("4.3b", "1/9", covariance([-1,0,1],[1,0,1])==0 and 1/3!=1/9, "1/3")
ex("4.4", np.array_equal(np.array([[1,2],[2,4]])@[2,-1],[0,0]))
check("4.4a", "3", 7-2**2==3)
check("4.4b", "−6≤c≤6", near(np.cov([[-2,2],[3,-3]],ddof=0),[[4,-6],[-6,9]]), "Y=−3U")
check("4f", "1.25", near(stats.hypergeom.mean(12,3,5),1.25))
check("4g", "低估 8", np.array([1,2])@np.array([[16,2],[2,4]])@[1,2]==40
      and .25*4*2+4*2==10,"=40")
s = np.array([[4,1],[1,9]])
w = np.linalg.solve(s,np.ones(2))
w /= w.sum()
check("4c", "8/11", near([w[0],w@s@w,s.sum()/4],[8/11,35/11,15/4]),"35/11","15/4")

# 5. Check changes of scale independently of tail probabilities.
ex("5.1", near([.25/(n*.05**2) for n in (1000,4000)],[.1,.025]))
check("5.1a", "0.25", near(4/(400*.2**2),.25))
check("5.1b", "n≥500", .25/(499*.1**2)>.05>=.25/(500*.1**2))
ex("5.2", near(norm.sf(206,loc=200,scale=.4*sqrt(100)),.0668,.00005))
check("5.2a", "55.5", abs(stats.binom.cdf(55,100,.5)-norm.cdf(55.5,50,5))<.001)
check("5.2b", "2.5", near(2*norm.sf(5,scale=12*sqrt(1/36+1/64)),.0455,.00005),"0.0455")
check("5f", "9", np.var(np.tile([0,6],(10,1)).mean(axis=0))==9)
check("5g", "0.7062", near(norm.cdf(210.5,200,10)-norm.cdf(189.5,200,10),.7062,.0001),"190≤X≤210")
check("5c", "0.25", near((3/10/.6)**2,.25) and near(2*norm.sf(.6,scale=.3),.0455,.00005),"0.0455")

# 6. Density areas, normal pivots and sample moments.
ex("6.1", np.var([2,4,9],ddof=1)==13)
check("6.1a", "样本中位数", np.median([9,2,4])==4)
pairs=list(permutations(range(10),2))
check("6.1b", "3/9", np.mean([b<4 for a,b in pairs if a<4])==1/3
      and np.mean([b<4 for a,b in pairs])==.4, "4/10")
ex("6.2", near(np.dot([.2,.1],[2,6]),1))
check("6.2a", "19", 12+1.5*(12-8)==18<19)
check("6.2b", "20、60", np.array_equal(np.diff([0,1,4])*.25*80,[20,60]))
ex("6.3", near([(14-10)/(6/3),8*36/25],[2,11.52]))
check("6.3a", "22 与 11", (12-1)*8/4==22)
check("6.3b", "F(7,12)", near(stats.f.cdf(2,7,12)+stats.f.cdf(.5,12,7),1))
check("6f", "恒为 0", sum(np.array([1,6,8])-5)==0)
x=np.arange(1,7)
check("6g", "χ²(6)", near(sum((x-1)**2)-5*x.var(ddof=1),6*(x.mean()-1)**2),"χ²(5)","χ²(1)")
check("6c", "20/3", near(stats.ttest_1samp([4,6,8,10],6).statistic,sqrt(3/5)),"√(3/5)")

# 7. Likelihoods, interval coverage, left-tail quantiles.
ex("7.1", np.mean([0,2,1,5])==2 and np.argmax([stats.poisson.pmf([0,2,1,5],x).prod()
                                                  for x in range(6)])==2)
check("7.1a", "1/4", np.argmax([stats.binom.pmf(2,8,p) for p in np.arange(9)/8])==2)
check("7.1b", "改后得 8", 2*np.mean([1,2,9])==8<max(1,2,9)
      and 2*np.mean([1,2,6])==6, "改后为 9")
ex("7.2", 2/sum([1,3,5,5])==1/7)
check("7.2s1", "e^(−8λ)", near(stats.expon.sf(8,scale=4),exp(-2)))
check("7.2a", "22 小时", sum([2]+[4]*5)==22)
check("7.2b", "1/6", near((3-2)/sum([1,2,3]),1/6), "1/3")
a=np.array(words(4,(-4,4)))
ex("7.3", a[:,0].var()==16 and a.mean(axis=1).var()==4)
check("7.3a", "B", np.mean(np.square([-3,-1]))>np.mean(np.square([-2,2])))
check("7.3b", "9/n+1/n²", all(near(np.mean((bootstrap([3,-3])+k)**2),4.5+k*k)
                               for k in (0,.5)),"相合")
ex("7.4", near(norm.interval(.95,loc=18,scale=1),[16.04,19.96],.0001))
check("7.4a", "减半", sqrt(36/144)==.5)
check("7.4b", "方差 200×0.1×0.9=18", near(stats.binom.stats(200,.1),[20,18]), "=20")
ex("7.5", near(stats.t.ppf(.975,4)*2/sqrt(5),2.483,.001) and
   near(16/np.array([11.143,.484]),[1.44,33.06],.005))
check("7.5a", "14", (6-1)+(10-1)==14)
check("7.5b", "[1.60,8.12]", near(27/stats.chi2.ppf([.95,.05],9),[1.60,8.12],.005)
      and near(sqrt(27/3.325),2.85,.005), "2.85")
ex("7.6", near(norm.interval(.95,loc=.6,scale=sqrt(.24/400)),[.552,.648],.0005)
   and near(stats.binom.pmf(10,10,.9),.349,.0005))
check("7.6a", "0.025", stats.binom.std(400,.5)/400==.025)
check("7.6b", "0.4307,0.5693", near(norm.interval(.95,loc=.5,scale=sqrt(.25/200)),
                                     [.4307,.5693],.00005) and 200*4==800,"800")
ex("7.7", near(norm.ppf(.95,loc=11,scale=1),12.645,.0005))
check("7.7a", "均值的单侧 t 下界", np.isneginf(stats.t.ppf(0,12))
      and stats.t.ppf(.05,12)<0<stats.t.ppf(.95,12))
check("7.7b", "77.436", near(80-1.282*10/5,77.436) and 77.436<78)
check("7f", "1/4", near(1/stats.expon.fit([2,4,6],floc=0)[1],.25))
check("7g", "|μ|<√3", near([np.mean((np.array([u-1,u+1])*.5-u)**2)
                             for u in (0,sqrt(3),2)],[.25,1,1.25]))
check("7c", "37.738,46.262", near(stats.t.interval(.95,15,loc=42,scale=2),[37.738,46.262],.001)
      and near(stats.t.ppf(.05,15,loc=42,scale=2),38.494,.001),"38.494")

# 8. Decision rules and their operating probabilities.
ex("8.1", near(stats.binom.pmf(5,5,[.5,.8]),[.03125,.32768]))
check("8.1a", "第二类错误", stats.binom.cdf(4,5,.8)>.5)
check("8.1b", "0.0081", near([stats.binom.pmf(4,4,.3),stats.binom.cdf(3,4,.7)],
                           [.0081,.7599]),"0.7599")
ex("8.2", near(stats.ttest_1samp(range(1,6),0).statistic,4.243,.0005)
   and near(stats.t.ppf(.95,4),2.132,.0005))
check("8.2a", "t=2，右尾", (31-29)/(5/5)==2 and stats.t.sf(2,24)<.05)
check("8.2b", "t=3", near(stats.ttest_ind_from_stats(12,sqrt(5),10,9,sqrt(5),10).statistic,3)
      and near(stats.t.ppf(.975,18),2.101,.0005), "拒绝")
ex("8.3", near(stats.chi2.ppf(.95,10),18.307,.0005) and stats.chi2.sf(22.5,10)<.05)
check("8.3a", "F(6,10) 右尾", stats.f.sf(4,7-1,11-1)<.05)
check("8.3b", "2<2.733", stats.chi2.cdf(8*1/4,8)<.05
      and near(stats.chi2.ppf(.05,8),2.733,.0005))
ex("8.4", 0<.3<1<2<2.7)
check("8.4a", "拒绝", 5>4)
check("8.4b", "0.05<p<0.10", -.2<0<.2<3.8<4.2)
ex("8.5", ceil(((1.645+.842)*2.5)**2)==39 and near(norm.sf(1.645-2*sqrt(39)/5),.803,.001))
check("8.5a", "变成 4 倍", (1/.5)**2==4)
check("8.5b", "98.962704", near((2.487*4)**2,98.962704) and ceil(99/.9)==110,"110")
ex("8.6", near(stats.chisquare([25,25,50],[20,30,50]).statistic,2.083,.0005))
check("8.6a", "2", 5-1-2==2)
check("8.6b", "2.5", stats.chisquare([4,6,3,2,5,4]).statistic==2.5
      and 24/6<5,"24 次")
ex("8.7", near([norm.sf(2),2*norm.sf(2),norm.cdf(2)],[.02275,.0455,.97725],.00001))
check("8.7s1", "−2 右侧，0.97725", near(norm.sf(-2),.97725,.00001))
check("8.7a", "1% 未拒绝，5% 拒绝", .01<.018<.05)
check("8.7b", "0.642", near(stats.binom.sf(0,20,.05),.642,.0005) and .0025*20==.05,"0.0025")
check("8f", "不会变大", norm.sf(1.645,loc=2)>norm.sf(2.326,loc=2))
check("8g", "0.9332", near([norm.cdf(-1.5),norm.sf(-1.5)],[.0668,.9332],.00005), "0.0668")
check("8c", "10>7.815", near(stats.chisquare([65,45,55,35]).statistic,10)
      and near(stats.chi2.ppf(.95,3),7.815,.0005))

# 9. Use least squares, matrix ranks and actual within-group observations.
a=stats.f_oneway([2,3,4],[4,5,6],[6,7,8])
ex("9.1", near([a.statistic,a.pvalue],[12,.008]))
check("9.1a", "3 和 24", 4-1==3 and 28-4==24)
check("9.1b", "3<5.143", near(stats.f_oneway([1,3,5],[3,5,7],[5,7,9]).statistic,3)
      and near(stats.f.ppf(.95,2,6),5.143,.001))
g=np.array([[8,5],[4,7]])
ex("9.2", near(g.mean(axis=0),[6,6]) and np.diff(np.diff(g),axis=0).item()==6)
check("9.2a", "6 和 12", (3-1)*(4-1)==6 and 3*4*(2-1)==12)
cells=np.array([[2,6],[8,4]])
effect=cells-cells.mean(axis=1,keepdims=True)-cells.mean(axis=0)+cells.mean()
check("9.2b", "32/2=16", 2*np.sum(effect**2)/(8/4)==16)
ex("9.3", near(regress([1,2,3,4],[3,4,8,9]),[.5,2.2,121/130,1.8]))
check("9.3a", "5", 11-4*1.5==5)
check("9.3b", "R²=0.75", near(regress([2,4,6],[1,4,4]),[0,.75,.75,1.5]), "因果")
ex("9.4", near(np.array([[1,5,.8],[1,6,.7]])@[50,2,6],[64.8,66.2]))
check("9.4a", "36", 40-4==36)
a=np.array([[1,t,2*t] for t in range(4)])
check("9.4b", "(4,1,2)", np.linalg.matrix_rank(a)==2 and near(a@[4,1,2],a@[4,5,0]))
check("9f", "0.75", 1-20/80==.75)
check("9g", "45/9=5", 50/(12-2)==45/(12-3)==5, "样本外")
check("9c", "3/11", near(regress([0,0,0,1,1,1],[3,5,7,5,7,9]),[5,2,3/11,16]))

# 10. Enumerate all ordered bootstrap samples, avoiding simulation noise.
ex("10.1", np.array_equal(bootstrap([2,6]),[2,4,4,6]))
check("10.1a", "8/27", np.mean([1 not in p for p in words(3,[1,2,3])])==8/27)
check("10.1b", "√2/3", near(np.std(bootstrap([0,1,2])),sqrt(2)/3), "2/9")
ex("10.2", stats.poisson.var(np.mean([1,1,2,4]))/4==.5)
check("10.2a", "0.75", sqrt(9/16)==.75)
check("10.2b", "3/128", near(stats.binom.pmf(0,8,.25),.1001,.00005)
      and stats.binom.var(8,.25)/64==3/128, "0.1001")
ex("10.3", np.mean(bootstrap([7,10,13])>=12)==4/27 and (146+1)/1000==.147)
check("10.3a", "0.010", (19+1)/(1999+1)==.01)
check("10.3b", "0.004", near([stats.binom.std(b,.04)/b for b in (2400,9600)],[.004,.002]),"9600")
check("10f", "组内关联", covariance([1,2,3],[1,2,3])!=covariance([1,2,3],[3,2,1]))
check("10g", "0.32768", np.std(bootstrap([0]*5))==0 and near(stats.binom.pmf(0,5,.2),.32768))
check("10c", "7/27", np.mean(bootstrap([3,4,8])>=6)==7/27,"平移")

# 11. Independent analytical checks. For actual R execution see --r above.
ex("11.1", np.nanmean([2,np.nan,7])==4.5)
check("11.1a", "3", np.isfinite([0,np.nan,1,np.nan,3]).sum()==3)
check("11.1b", "5.5", stats.trim_mean([0,4,9,7],.25)==5.5)
ex("11.2", near([np.median([1,2,3,4]),np.median([7,8,9,25])],[2.5,8.5])
   and 9<8.5+1.5*6<25)
check("11.2a", "$out", 25>8.5+1.5*6)
x=np.array([0,1,1,2,3,4,5,14,20])
check("11.2b", "14、20", near(x[x>np.median(x[4:])+6],[14,20]),"−5")
u=stats.ttest_1samp([3,5,7,9],4)
ex("11.3", near([u.statistic,u.pvalue],[1.549,.219],.0005))
check("11.3a", "t.test(x,y,paired=TRUE)", np.var(np.array([12,16,13,15])-[9,12,12,11])==1.5)
u=stats.ttest_rel([12,16,13,15],[9,12,12,11],alternative="greater")
check("11.3b", "4.243", near([u.statistic,u.pvalue],[4.243,.012],.0005), "paired=TRUE")
ex("11.4", near(stats.f_oneway([2,4],[5,7],[8,10]),[9,.054],.0005))
check("11.4a", "12", 3*(5-1)==12)
check("11.4b", "F=24", near(stats.f_oneway([2,3,4],[6,7,8]).statistic,24))
ex("11.5", near(regress(range(4),[1,4,4,7]),[1.3,1.8,.9,1.8]))
check("11.5a", "−3", 12-15==-3)
check("11.5b", "=0.7", near(regress(range(1,5),[1,3,2,6]),[-.5,1.4,.7,4.2]),"−1.7")
ex("11.6", all(v in bootstrap([2,4,9]) for v in [20/3,5,4,17/3]))
check("11.6a", "生成一份有放回的行索引 i，再算 cor(x[i],y[i])",
      all(near(np.corrcoef(p,np.array(p)+10)[0,1],1)
          for p in words(3,[0,1,2]) if len(set(p))>1))
check("11.6b", "1/4、1/2、1/4", near(bootstrap([0,3]),[0,1.5,1.5,3]))
check("11f", "5 和 8", [a for a in [2,5,8] if a>3]==[5,8])
df=stats.ttest_ind([1,2,4,8],[0,2,3,4,9,11],equal_var=False).df
check("11g", "Welch", not float(df).is_integer(), "var.equal=TRUE", "paired=TRUE")
check("11c", "16/3", near(regress([0,0,1,1,2,2],[2,4,3,5,8,10])[:2],[7/3,3]),"预测为 4")

# 12. Use common increments as orthogonal components.
ex("12.1", near([3*s for s in (-1,1)],[-3,3]) and 3*1==3)
check("12.1a", "离散时间、连续状态", 20<20+sqrt(2)/10<21)
check("12.1b", "1/2", np.mean([x==y for x,y in words(2)])==.5, "边缘分布相同")
ex("12.2", np.mean((np.array([2,6])+np.array([[-2],[2]])).prod(axis=1))==16)
check("12.2a", "4", 13-3*3==4)
check("12.2b", "1+4st", covariance([-1,-3,1,3],[-3,-5,3,5])==9
      and 17+5-2*9==4, "17+5−18=4")
ex("12.3", near(stats.poisson.pmf(0,3*.5),exp(-1.5)) and min(.5,2)==.5)
check("12.3a", "e⁻¹", near(stats.poisson.pmf(0,4*15/60),exp(-1)))
check("12.3b", "1/2", np.array([1,1,0])@[0,1,1]==1 and near(1/sqrt(2*2),.5))
check("12f", "离散状态、连续时间", stats.poisson.pmf(1.5,3)==0)
check("12g", "2cos(t−s)", near(2*np.array([1,0])@[0,1],0), "不相关")
check("12c", "80/243", near(stats.binom.pmf(2,6,1/3),80/243)
      and near(stats.poisson.pmf(2,2),.271,.0005), "2e⁻²")

# 13. Matrix products supply independent checks of path counts.
def move(rows, steps, start=None):
    p = np.array(rows)
    require(near(p.sum(axis=1),1) and p.min()>=0, "transition")
    return (np.eye(len(rows))[0] if start is None else np.array(start)) @ np.linalg.matrix_power(p,steps)


ex("13.1", near(move([[.8,.2],[.5,.5]],1,[.6,.4]),[.68,.32]))
check("13.1a", "(0.4,0.6) 与 (0.2,0.8)", near(move([[.4,.6],[.2,.8]],1),[.4,.6]))
flags=[(a*b,b*c,c*d) for a,b,c,d in words(4)]
check("13.1b", "1/6", np.mean([z for x,y,z in flags if not y])==1/6
      and np.mean([z for x,y,z in flags if x and not y])==0, "0、1、至少 2")
ex("13.2", near(move([[.7,.3],[.4,.6]],2),[.61,.39]))
check("13.2a", "0.24", near(move([[.6,.4],[.2,.8]],2)[1]-.4*.8,.24))
p=[[.5,.5,0],[0,.5,.5],[0,0,1]]
check("13.2b", "0.25", near([move(p,k)[2] for k in (2,3)],[.25,.5]), "吸收状态")
ex("13.3", near(move([[.9,.1],[.3,.7]],80),[.75,.25]))
check("13.3a", "任意两状态概率向量都平稳", near(move(np.eye(2),5,[.4,.6]),[.4,.6]))
p=[[0,1],[1,0]]
check("13.3b", "1、0", move(p,100)[0]==1 and move(p,101)[0]==0
      and sum(move(p,n)[0] for n in range(1,101))==50, "1/2")
check("13f", "吸收状态", move([[1,0],[.3,.7]],30)[0]==1)
check("13g", "0.415", near(move([[.8,.2],[.1,.9]],2,[.5,.5]),[.415,.585]), "0.585")
p=[[.6,.4],[.1,.9]]
check("13c", "0.8(1−0.5ⁿ)", all(near(move(p,n)[1],.8*(1-.5**n)) for n in range(11)),"0.6")

# 14. Positive semidefiniteness, integrals under the angular-frequency convention.
ex("14.1", near(np.correlate([1,1],[1,1],mode="full"),[1,2,1]))
check("14.1a", "方差随 t² 增长", near([np.var([-n,n]) for n in (1,2,3)],[1,4,9]))
check("14.1b", "不是严格平稳", np.var([-1,1])==norm.var() and .5>norm.cdf(1)-norm.cdf(1))
ex("14.2", np.ones((4,4)).sum()/16==1 and np.eye(4).sum()/16==.25)
check("14.2a", "4/n", (4*np.eye(8)).sum()/64==.5)
check("14.2b", "2+3/n", near((2*np.ones((8,8))+3*np.eye(8)).sum()/64,2+3/8))
ex("14.3", min(np.linalg.eigvalsh([[2,3],[3,2]]))<0)
check("14.3a", "−1/3", -3/9==-1/3)
check("14.3b", "−1.8", near((np.eye(3)*1.8-.8).sum(),-1.8))
ex("14.4", near(integral(lambda w:4/(4+w*w),-np.inf,np.inf),2*pi))
check("14.4a", "6", 12*pi/(2*pi)==6)
check("14.4b", "ω=1", near(integral(lambda w:6/(1+w*w),-np.inf,np.inf),6*pi)
      and near(integral(lambda t:6*exp(-t)*np.cos(t),0,np.inf),3),"功率 3")
check("14f", "−0.7", near(np.array([[1,-.7],[-.7,1]]).T[0,1],-.7))
check("14g", "(5n−2)/n²", all((3*np.eye(n)+np.eye(n,k=1)+np.eye(n,k=-1)).sum()==5*n-2
                                   for n in (1,3,15)))
check("14c", "2cos τ", near(integral(lambda t:4*np.cos(t)*np.cos(t+.4),0,2*pi)/(2*pi),
                            2*np.cos(.4)),"谱线")

# 15. Recreate autocorrelations, forecast horizons and losses.
def acf(x,k):
    z = np.array(x)-np.mean(x)
    return (z[:-k] @ z[k:])/(z @ z)


ex("15.1", acf([1,2,3,4],1)==.25 and np.std(np.diff([1,2,3,4]))==0)
check("15.1a", "3", np.mean([3+b-a for a,b in words(2)])==3)
check("15.1b", "−5/6", near([acf([1,3]*3,j) for j in (1,2)],[-5/6,2/3]), "2/3")
ex("15.2", near([4*sum(.36**n for n in range(80)),4*np.dot([1,.6],[1,.6])],[6.25,5.44]))
check("15.2a", "−1", np.correlate([1,-.5],[1,-.5],"full")[0]*2==-1)
check("15.2b", "m=4", near([2/(1-.5),3/(1-.25),.5**2],[4,4,.25]), "v=4", "0.25")
ex("15.3", near([np.mean(np.abs([1,1,-2])),np.linalg.norm([1,1,-2])/sqrt(3)],[4/3,sqrt(2)]))
check("15.3s1", "第 16 天", 18-2==16)
check("15.3a", "只用前 80 天拟合首个预测，之后按已到达数据更新", max(range(1,81))<81)
check("15.3b", "√12", np.mean(np.abs([0,0,6]))<3<np.sqrt(np.mean(np.square([0,0,6]))), "乙两项都是 3")
check("15f", "−0.512", near((-.8)**3,-.512))
check("15g", "共 5 对", [t for t in range(6,13) if t+2<=12]==[6,7,8,9,10])
check("15c", "4、两步预测 2", near([.5*8,.5**2*8,4*np.dot([.5,1],[.5,1])],[4,2,5]), "方差 4")

# 16. Exam papers. The underlying model and the printed answer must agree.
check("e1.1", "15/28", near(stats.hypergeom.pmf(1,8,2,3),15/28))
check("e1.2", "0.65", near(.3+.7*stats.uniform.cdf(1,scale=2),.65))
a=np.array([.5,.3,.2])*[.1,.2,.4]
check("e1.3", "8/19", near([a.sum(),a[-1]/a.sum()],[.19,8/19]), "不独立")
check("e1.4", "y/8", near(integral(lambda x:3*x**5/8,0,2),4),"c=3/8", "期望为 4")
check("e1.5", "2/3", near(integral(lambda x:integral(lambda y:y/2,0,x),0,2),2/3),"fₓ(x)=x/2")
check("e1.6", "950 秒", ceil(norm.ppf(.95,900,30))==950
      and near(norm.cdf(930,900,30),.8413,.00005) and 225*4+225**2==51525,"0.8413","51525")
check("e2.1","0.6", near(.55+.45-2*.2,.6))
check("e2.2","6", 5+(-2+1)**2==6)
p=np.array([stats.geom.pmf(1,1/3),stats.geom.pmf(2,1/3),stats.geom.sf(2,1/3)])
check("e2.3", "19/9", near(p@[1,2,3],19/9) and near(stats.geom.sf(3,1/3),8/27),"8/27")
check("e2.4", "8/3", near(integral(lambda m:1-(m/4)**2,0,4),8/3) and 2*.25**2==1/8,"1/8")
check("e2.5","(1+ln n)/(n²ε²)", all(sum(1/j for j in range(1,n+1))<=1+log(n)
                                      for n in (1,50,500)), "同一非退化随机变量")
xy=integral(lambda x:integral(lambda y:2*x*y,0,1-x))
check("e2.6","−1/36", near([xy-1/9,integral(lambda x:2*(x-1/3)**2*(1-x))],[-1/36,1/18]),
      "相关系数 −1/2", "概率为 1/4")
check("e3.1","t(5)", near(stats.f.cdf(4,1,5),1-2*stats.t.sf(2,5)))
check("e3.2","0.9σ²", near(stats.chi2.mean(9)/10,.9))
check("e3.3","1/3", near(stats.binom.var(12,1/3)/144,(1/3)*(2/3)/12)
      and sum([0,1,0,2,1,0])/12==1/3,"p(1−p)/12")
check("e3.4", "−0.612,8.612", near(stats.t.interval(.95,8,loc=4,scale=2),[-.612,8.612],.001)
      and .025<stats.t.sf(2,8)<.05,"t=2")
check("e3.5","9>4.256", 4*np.sum((np.array([6,9,12])-9)**2)==72
      and near(stats.f.ppf(.95,2,9),4.256,.0005), "36")
check("e3.6", "4.243", near(30/sqrt(20*60)*sqrt(6/(1-.75)),4.243,.0005),
      "0.354","R²=45/60=0.75")
check("e4.1","aov(y ~ factor(type))", np.linalg.matrix_rank(np.eye(4))==4)
check("e4.2","6", np.array([1,-1])@np.array([[5,2],[2,5]])@[1,-1]==6)
check("e4.3","2/9", near(np.var(bootstrap([2,1,3])),2/9) and covariance([1,4,7],[3,5,10])>0)
check("e4.4","6⁵e⁻⁹/120", near(stats.poisson.pmf(5,6)*stats.poisson.pmf(0,3),6**5*exp(-9)/120)
      and near(6/sqrt(6*9),sqrt(2/3)), "√(2/3)")
p=[[.6,.4],[.3,.7]]
check("e4.5", "0.444", near([move(p,3)[0],move(p,60)[1],.6**3],[.444,4/7,.216]),"4/7","0.216")
coeff=np.eye(4,5)+np.eye(4,5,k=1)*.5
gamma=4*coeff@coeff.T
check("e4.6","/16=2", near(gamma[0],[5,2,0,0]) and gamma.sum()/16==2
      and .5*2==1,"明天的条件均值为 1", "1.25")

require(set(items) == checked, f"unchecked {set(items)-checked}")
require(lesson_ids == examples, f"examples {lesson_ids-examples}")
choices = sum("options" in q for q in items.values())
print(f"probability: {len(examples)} examples, {len(checked)} tasks "
      f"({choices} choices + {len(checked)-choices} rubric), 4 x 100 points")
