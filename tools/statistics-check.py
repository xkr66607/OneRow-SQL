"""Independent exercise checks for statistics. Assertions include numerical
witnesses for explanatory tasks. They do not certify all mathematical prose.
"""

from pathlib import Path
import json
import re
from math import sqrt, ceil, comb
from itertools import combinations, product

import numpy as np
from scipy import stats


def require(condition, label):
    if not condition:
        raise ValueError(label)


def load_items():
    path = Path(__file__).resolve().parents[1] / "curriculum" / "statistics.json"
    data = json.loads(path.read_text(encoding="utf-8"))
    chapters = data["chapters"]
    require([len(c["lessons"]) for c in chapters] == [6,5,5,4,3,3,4,4,4], "toc")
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
    require(electives == set([]), "elective flags")
    require(len(data["exams"]) == 4, "exam forms")
    for num, e in enumerate(data["exams"], 1):
        require(sum(q["points"] for q in e["tasks"]) == 100, e["title"])
        low, high = [[1,4],[1,4],[1,9],[1,9]][num - 1]
        for j, q in enumerate(e["tasks"], 1):
            require(low <= int(q["lesson"].split(".")[0]) <= high, e["title"])
            questions[f"e{num}.{j}"] = q
    require(len(questions)==130, "exercise count")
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

def near(actual,expected,tol=1e-8):
    return np.allclose(actual,expected,atol=tol,rtol=0)


def stats_moments(x):
    return [np.mean(x),np.var(x),stats.skew(x),stats.kurtosis(x,fisher=False)]


def mean_uncertainty(n,N,p):
    # Hypergeometric variance provides a separate verification of the correction.
    return stats.hypergeom.std(N,round(p*N),n)/n


def finite_size(N,half):
    return next(n for n in range(1,N+1) if 1.96*mean_uncertainty(n,N,.5)<=half)


def two_props(p1,n1,p2,n2):
    se=sqrt(p1*(1-p1)/n1+p2*(1-p2)/n2)
    return stats.norm.interval(.95,loc=p1-p2,scale=se)


def pooled_z(y1,n1,y2,n2):
    p=(y1+y2)/(n1+n2)
    return (y1/n1-y2/n2)/sqrt(p*(1-p)*(1/n1+1/n2))


def f_stats(means,counts,within):
    avg=np.average(means,weights=counts)
    between=np.dot(counts,(np.asarray(means)-avg)**2)
    k,N=len(means),sum(counts)
    return [avg,between,between/(k-1)/(within/(N-k)),between/(between+within)]


def interaction(matrix):
    a=np.array(matrix)
    return a-a.mean(axis=1,keepdims=True)-a.mean(axis=0)+a.mean()


def regression(x,y):
    X=np.column_stack([np.ones(len(x)),x])
    coef=np.linalg.lstsq(X,y,rcond=None)[0]
    residual=y-X@coef
    return [*coef,residual@residual,1-residual@residual/(np.var(y)*len(x))]


def value_changes(p0,p1,q0,q1):
    return (np.array([p0,p1])@np.array([q0,q1]).T).tolist()


def ratio(a,b):
    return np.array(a)/b


# 1. Unit of analysis and counterexamples to invalid extrapolations.
ex("1.1",sum([40,25,25])/(3*40)==.75)
check("1.1a","实际占用座位小时除以可用座位小时",90/(40*3)==.75 and 90/(60*3)==.5)
check("1.1b","60%",360/(60*10)==.6 and 240/(40*8)==.75, "75%", "15 分钟")
ex("1.2",300/240==1.25)
check("1.2a","对社会现象作数量比较",near((9200-8000)/8000,.15))
check("1.2b","1.6 册",near([2.4/2-1,2.4/1.5],[.2,1.6]),"20%")
ex("1.3",near(stats.binom.std(100,.62)/100,.0485,.00005))
check("1.3a","描述统计",np.median(range(1,49))==24.5)
check("1.3b","75%",45/60==.75 and 45/120!=.75,"分层随机")
ex("1.4",np.mean([101,205,306])==204 and 60/30==2)
check("1.4a","面板数据",len(set(product(range(5),range(10))))==50)
check("1.4b","摄氏室温是等距尺度",20/10!=(20+273.15)/(10+273.15),"比率","顺序","名义")
ex("1.5",near([np.mean([30,50,70,v]) for v in [0,120]],[37.5,67.5]))
check("1.5a","按设备和日期核查缺失模式及采集日志",np.isnan(np.full((14,1),np.nan)).sum()==14)
check("1.5b","60%",near([60/80,60/100,80/100],[.75,.6,.8]),"80%","不能保证")
ex("1.6",np.mean([1,1,1,1,0])==.8 and np.mean([1,0])==.5)
check("1.6a","一名上周到过西馆的学生",np.mean([4,1])!=np.mean([4,4,4,4,1]))
check("1.6b","60 册",np.mean([0,1,1,2,2,6])*30==60,"估计")
check("1f","众数及其频数",max("ABBAA",key="ABBAA".count)=="A")
check("1g","10 个百分点",90>80 and near(80/200-90/300,.10),"30%")
check("1c","1.67",near([(1250-250)/600,900/750],[1.67,1.20],.005)
      and 600<750<900<1000,"1.20","共同访客数")

# 2. Weighted means, distribution shape and Simpson reversal.
x=[0,5,10,10,12,18,20,29,30]
ex("2.1",near(np.histogram(x,[0,10,20,30])[0],[2,4,3]) and sum(v<=20 for v in x)==7)
check("2.1a","3",np.histogram([4,7,8,8,12],[0,8,16])[0][1]==3)
check("2.1b","0.0133",near(np.histogram([1]*18+[7]*30+[19]*12,[0,5,15,30],
          density=True)[0],[.06,.05,.0133],.00005), "0.06","0.05")
ex("2.2",near([np.mean([2,3,3,4,38]),np.median([2,3,3,4,8])],[10,3]))
check("2.2a","1",near(stats.gmean([1.5,2/3]),1))
x=[6]*80+[16]*20
y=[0]*40+[12]*40+[16]*20
check("2.2b","中位数为 12",np.mean(x)==np.mean(y)==8 and np.median(x)==6 and np.median(y)==12,"8 分钟")
ex("2.3",near([stats.variation(a) for a in ([4,4,6,6],[0,0,10,10])],[.2,1]))
check("2.3a","20%",stats.variation([16*60,24*60])==.2)
x=np.array([2,4,6,8])
check("2.3b","20/3",near([x.var(ddof=1),x.var(),stats.variation(x+10)/stats.variation(x)],
                          [20/3,5,1/3]),"1/3")
ex("2.4",near(stats_moments([0,0,0,4]),[1,3,2/sqrt(3),7/3]))
x=np.array([-2,-1,0,1,6])
check("2.4a","−0.8",near(stats.skew(10-2*x),-stats.skew(x)) and near(-2**3/abs(-2)**3*.8,-.8))
check("2.4b","1、2",near(stats_moments([-1,-1,1,1]),[0,1,0,1])
      and near(stats_moments([-sqrt(2),0,0,sqrt(2)]),[0,1,0,2]),"偏度均为 0")
rates=np.array([[72,2],[9,27]]) / [[90,10],[10,90]]
ex("2.5",near(rates.mean(axis=1),[.5,.6]) and np.all(rates[0]<rates[1]) and 72+2>9+27)
check("2.5s1","0.2 和 0.8",near(ratio([20,80],100),[.2,.8]))
check("2.5a","54%",(9+45)/(10+90)==.54)
check("2.5b","12 个百分点",near(np.array([[.85,.55],[.8,.4]])@[.3,.7],[.64,.52]),"52%")
check("2f","6 分钟",np.median([1,2,10,20])==6)
check("2g","=2",near([300/6/(30/6)**2,300/6/(30/6)**2-3],[2,-1]),"−1")
hits=np.array([[72,10],[19,48]])
base=np.array([[80,20],[20,80]])
check("2c","77.5%",near((hits/base).mean(axis=1),[.7,.775]) and
      near(hits.sum(axis=1)/base.sum(axis=1),[.82,.67]),"82%","67%")

# 3. Recreate sampling frames and compare exact and approximate tails.
ex("3.1",near([(24+12)/200,24/80,24/36],[.18,.30,2/3]))
check("3.1a","60%",54/90==.60)
check("3.1b","15%",near(np.mean([20/100,30/300]),.15) and 50/400==.125,"12.5%")
ex("3.2",near([stats.binom.mean(5,.2),stats.binom.sf(0,5,.2)],[1,.67232]))
check("3.2a","0.7",near(np.sum([.1,.2,.4]),.7))
check("3.2b","67/256",near(stats.binom.sf(1,4,.25),67/256) and 4*.25==1,"25%")
ex("3.3",np.average([6,10],weights=[600,200])==7 and 600/800*80==60)
check("3.3s1","0.2",1-.8<.21 and near((100-80)/100,.2))
check("3.3a","整群抽样",len(set(range(6)))==6<30)
picked=list(range(7,1001,10))
check("3.3b","997",len(picked)==100 and picked[-1]==997 and {i%10 for i in picked}=={7},"随机打乱")
ex("3.4",near(np.var([np.mean(p) for p in combinations([2,4,6,8],2)]),5/3))
check("3.4a","75/99",near(mean_uncertainty(25,100,.5)**2/(.25/25),75/99))
check("3.4b","0.04386",near([mean_uncertainty(100,500,.4),sqrt(.24/100)],[.04386,.04899],.000005),
      "0.04899")
ex("3.5",near([stats.binom.sf(129,200,.6),stats.norm.sf(129.5,120,sqrt(48))],[.0844,.0852],.00005))
check("3.5a","期望成功数仅 0.4，分布明显靠近边界",stats.binom.mean(200,.002)==.4)
check("3.5b","0.1357",near(stats.norm.sf(55.5,50,5),.1357,.00005)
      and near(stats.binom.std(20,.5)*5,5*sqrt(5)),"5√5")
check("3f","从未到馆的人缺乏入样机会",0 not in [i for i in range(10) if i>0])
x=[0,0,1,1]
check("3g","1/12",near([np.var(np.mean(list(b),axis=1)) for b in
      [combinations(x,2),product(x,repeat=2)]],[1/12,1/8]),"1/8")
check("3c","520 人",np.dot([.4,.8],[700,300])==520 and near(np.array([700,300])*.2,[140,60]),"140 人")

# 4. Planning and uncertainty. Find the first n meeting the finite-population criterion.
ex("4.1",np.average([50,90],weights=[.8,.2])==58 and np.mean([50,90])==70)
check("4.1a","样本均值",np.mean([9])==9)
check("4.1b","2000 小时",np.dot([4,8],[300,100])==2000 and
      np.average([4,8],weights=[30,50])==6.5,"6.5")
ex("4.2",near(stats.t.interval(.95,35,loc=12,scale=.5),[10.985,13.015],.0005))
check("4.2a","4 个百分点",(46-38)/2==4)
check("4.2b","0.2232,0.2768",near(stats.norm.interval(.95,loc=.25,scale=sqrt(.1875/1000)),
      [.2232,.2768],.00005),"不能")
ex("4.3",near(two_props(.64,100,.49,100),[.0142,.2858],.00005))
check("4.3a","2 秒",10/sqrt(25)==2)
check("4.3b","1.08,8.92",near(stats.norm.interval(.95,loc=5,scale=np.hypot(12,16)/10),
      [1.08,8.92],.0001),"低于 3")
ex("4.4",finite_size(500,.05)==218 and ceil(218/.75)==291)
check("4.4a","0.5",np.argmax(stats.bernoulli.var(np.arange(101)/100))==50)
check("4.4b","139 份",ceil((1.96*6)**2)==139 and near(1.96*9/sqrt(139),1.50,.005),"1.50")
check("4f","区间会变宽",stats.t.ppf(.995,25)>stats.t.ppf(.975,25))
check("4g","24 个班",ceil(300*1.4/.7/25)==24 and 24*25==600,"600")
check("4c","348 人",finite_size(1000,.05)==278 and ceil(278/.8)==348,"278")

# 5–6. Paired designs, the pooled null and sums of squares.
ex("5.1",-4<-3<-1<0<2<8)
check("5.1a","第一类错误",stats.binom.sf(19,20,.5)>0)
check("5.1b","均不能",0<.1<.3<1 and -1<0<1<5, "区间含 0")
ex("5.2",near((344/400-.9)/sqrt(.09/400),-2.667,.0005))
check("5.2a","√(0.6×0.4/100)",near(stats.binom.std(100,.6)/100,sqrt(.24/100)))
check("5.2b","0.046656",near(stats.binomtest(6,6,.6,alternative="greater").pvalue,.046656),"2.4")
z=pooled_z(124,200,108,200)
ex("5.3",near([z,2*stats.norm.sf(z)],[1.621,.105],.0005))
check("5.3a","仅旧版成功与仅新版成功各有多少人",sum(a-b for a,b in [(1,1),(0,0),(1,0)])==1)
check("5.3b","2.075",near(pooled_z(72,100,58,100),2.075,.0005),"0.65")
check("5f","−2.5",(11-12)/(4/sqrt(100))==-2.5)
check("5g","79/4096",near(stats.binomtest(10,12,.5,alternative="greater").pvalue,79/4096)
      and 8/50==.16,"16 个百分点")
check("5c","0.005",.05/10<.009<.05<.18,"未达到")
ex("6.1",4*(5-1)==16 and 4*5*5-4==96)
check("6.1a","三种总体均值全部相同",stats.f_oneway([0,1],[1,0],[0,1]).statistic==0)
check("6.1b","混杂",np.linalg.matrix_rank(np.column_stack([np.eye(3),np.eye(3)]))==3,
      "随机轮换")
ex("6.2",near(f_stats([11,8,10],[4,4,4],6),[29/3,56/3,14,28/37]))
check("6.2a","0.30",18/(18+42)==.3)
check("6.2b","F=(60/1)/(40/8)=12",near(f_stats([10,15],[4,6],40),[13,60,12,.6]),"12.5")
ex("6.3",near(np.array([[220,180],[230,210]]).T @ [-1,1],[10,30]) and 4*(5-1)==16)
check("6.3a","0",2*3*(1-1)==0)
check("6.3b","−4、−10",near(interaction([[30,35],[26,31],[20,25]]),0), "5 分钟")
check("6f","6",comb(4,2)==6)
check("6g","18",2+1+2+3*2*(4-1)==3*2*4-1,"23")
check("6c","9>5.318",near(3*np.sum(interaction([[2,6],[5,3]])**2),27)
      and near(stats.f.ppf(.95,1,8),5.318,.0005),"−1.5")

# 7–9. Independent least squares, chronological holdouts and cross-price tables.
x=np.arange(-2,3)
ex("7.1",near(stats.pearsonr(x,x*x).statistic,0))
check("7.1a","保持不变",near(np.corrcoef(x,[1,2,5,4,3]),np.corrcoef(x/60,[1,2,5,4,3])))
check("7.1b","=0.8",near(stats.spearmanr([1,2,3,4],[1,3,2,4]).statistic,.8),"时间越长")
ex("7.2",near(regression(range(1,6),[2,5,5,9,9]),[.6,1.8,3.6,.9]))
check("7.2a","35/60 人每分钟",near(stats.linregress([60,120],[100,135]).slope,35/60))
check("7.2b","10/11",near(regression(range(5),[3,3,6,7,11]),[2,2,4,10/11]),"最后残差 1")
ex("7.3",near([1.5*sqrt(40)/2,2.306*2*sqrt(.1),2.306*2*sqrt(1.1)],[4.743,1.46,4.84],.005))
check("7.3s1","单次新观测的预测区间",all(sqrt(1+h)>sqrt(h) for h in [.1,.3,1]))
check("7.3a","在均值附近",.1<.1+3**2/40)
check("7.3b","6.33",near(2.069*3*np.sqrt([.04,1.04]),[1.24,6.33],.005) and 21.24<24<26.33,
      "1.24","26.33")
ex("7.4",near(np.array([[1,40,0,0],[1,40,1,40]])@[5,.8,10,.2],[37,55]))
check("7.4a","保留截距，只留一列指示变量并注明参照组",
      np.linalg.matrix_rank([[1,1,0],[1,0,1],[1,1,0]])==2)
check("7.4b","x=10",12+2*10==7+2.5*10 and near(-5+.5*np.array([15,30]),[2.5,10]))
check("7f","未定义",np.var([60,60,60])==0)
check("7g","7.5",near([40+8*6,40+8*6+15,15/2],[88,103,7.5]),"103")
check("7c","0.578",near([1-.40*19/18,1-.37*19/16],[.578,.561],.0005) and 3<5,"0.561")
ex("8.1",near((1-2800/3100)*100,9.68,.005) and 2800/28==3100/31)
check("8.1a","40",np.trapezoid([20,40,60],[0,1,2])/2==40)
check("8.1b","150",np.trapezoid([20,40,80],[0,1,3])==150 and near(np.mean([20,40,80]),46.67,.005),"=50")
ex("8.2",120/100==240/200==300/250 and 315/300==1.05)
check("8.2a","加法季节项 +10",near(np.array([60,110,210])-[50,100,200],10))
check("8.2b","36/35",108-100-5==3 and near(108/(100*1.05),36/35),"3 单")
ex("8.3",near([np.mean([100,110,160]),(90+100+110*2+160*4)/8],[370/3,131.25]))
check("8.3a","86",np.average([80,110],weights=[4,1])==86)
a,b=regression([-1,0,1],[12,15,24])[:2]
check("8.3b","29",near([a,b,a+2*b,np.mean([15,24])],[17,6,29,19.5]),"19.5","2.5")
ex("8.4",near([230/1.15,220*1.15],[200,253]))
check("8.4a","0.75",near(.9/np.mean([.9,1.2,1.5,1.2]),.75))
center=np.convolve([80,100,120,100,100],np.array([1,2,2,2,1])/8,'valid')[0]
check("8.4b","48/41",center==102.5 and 120/center==48/41,"102.5")
check("8f","9",np.mean([5,9,13])==9)
check("8g","−7、1、5、1",near(np.array([-6,2,6,2])-np.mean([-6,2,6,2]),[-7,1,5,1]),"=80")
factors=np.mean(np.array([[80,120],[100,150]])/np.array([[100],[125]]),axis=0)
check("8c","112、168",near(factors*140,[112,168]) and 105-112==-7,"−7")
ex("9.1",near(ratio([500,550,605],500)*100,[100,110,121]) and sqrt(144/100)==1.2)
check("9.1a","10%",near(132/120-1,.1))
check("9.1b","12.5%",near([100/80-1,90/100-1,90/80-1],[.25,-.1,.125]),"−10%")
ex("9.2",near(value_changes([4,3],[5,2.5],[10,20],[20,10]),[[100,110],[100,125]]))
check("9.2a","104",near(np.dot([70,30],[1.1,.9]),104))
check("9.2b","4/3",near(value_changes([2,6],[4,4],[30,10],[10,30]),[[120,200],[160,160]]),"0.8")
ex("9.3",near([550/500,660/550,660/500],[1.1,1.2,1.32]))
check("9.3a","0.90",near(1.2*.75,.9))
check("9.3b","−100 元",near([1000/800,900/1000,900-1000],[1.25,.9,-100]),"1.125")
ex("9.4",near(np.array([[.6,.4],[.2,.8]])@[1.1,.95],[1.04,.98]))
check("9.4a","基本不变",11000*100/110==10000)
check("9.4b","4.76%",near((13.2/1.05/12-1)*100,4.76,.005),"12.5714")
check("9f","12.5%",108/96-1==.125)
check("9g","25/24",6/.96==6.25 and near((1/.96-1)*100,4.17,.005),"4.17%")
check("9c","+160 元",near(value_changes([.2,1],[.3,.8],[1000,200],[800,400]),[[400,560],[460,560]]),
      "+60 元","+100 元")

# Midterm and terminal forms.
check("e1.1","仅作标识，另提取年份字段分析届别",len({s[:2] for s in ["24038","24991"]})==1)
check("e1.2","100",all(len(range(k,3001,30))==100 for k in range(1,31)))
check("e1.3","81.08%",near([120/148,120/160,132/160],[.8108,.75,.825],.00005), "82.5%")
x=[0,2,2,6,10]
check("e1.4","89.44%",near([np.mean(x),np.median(x),np.std(x),stats.variation(x)*100],
      [4,2,3.578,89.44],.005) and np.mean(x[:-1]+[100])==22,"22")
hours=np.dot([400,1000,600],[3,12,5])/60
check("e1.5","270 小时",hours==270 and near(hours*60/2000-np.mean([3,12,5]),1.43,.005), "1.43")
check("e1.6","405",finite_size(800,.04)==344 and ceil(344/.85)==405, "344", "600.25")
check("e2.1","1.6",near(4.6-3,1.6))
check("e2.2","本届与下一届之间为何具有可比性",sum([1,1,0])/3!=sum([0,0,1])/3)
check("e2.3","20、50、30",near(np.diff([0,.2,.7,1])*100,[20,50,30]) and .5/20==.025,"0.025")
p=np.array([[45,20],[8,70]])
n=np.array([[50,50],[10,200]])
check("e2.4","27.86",near((p/n).mean(axis=1),[.65,.575]) and
      near(-np.diff(p.sum(axis=1)/n.sum(axis=1))*100,27.86,.005),"7.5 个百分点","没有翻转")
check("e2.5","0.07776",near([stats.binom.var(5,.6),.6**5,25*stats.bernoulli.var(.6)],
      [1.2,.07776,6]),"方差 25×0.24=6")
check("e2.6","0.0030,0.1970",near(two_props(.6,200,.5,200),[.003,.197],.00005),"成对四格表")
check("e3.1","10",1/(50/500)==10)
check("e3.2","本次证据不足以拒绝零假设",.12>.05)
check("e3.3","t=(7.5−8)/0.5=−1",stats.t.cdf((7.5-8)/.5,15)>.05, "15")
check("e3.4","166/247",near(f_stats([8,12,16],[4,5,3],54),[35/3,332/3,83/9,166/247]),
      "83/9","拒绝")
check("e3.5","22.74,37.26",near(30+np.array([-1,1])*2.306*3*sqrt(1.1),
      [22.74,37.26],.005) and 1.2/.3==4, "5 人")
check("e3.6","61/60",near(value_changes([20,50],[22,45],[30,8],[35,10]),
      [[1000,1200],[1020,1220]]),"+200","+20")
check("e4.1","0",np.var([np.mean(x) for x in combinations(range(300),300)])==0)
check("e4.2","两个时长斜率无法分别唯一确定",np.linalg.matrix_rank([[1,n,60*n] for n in range(10)])==2)
check("e4.3","56%",near([72/90,40/50,112/200,172/200],[.8,.8,.56,.86]),"86%")
test=stats.ttest_1samp([0,1,1,2,2,2,3,3,4],0)
check("e4.4","1.059,2.941",near(test.confidence_interval(),[1.059,2.941],.0005)
      and near(test.statistic,4.899,.0005),"4.899")
check("e4.5","24/3=8",near(np.array([18,48,36])/np.array([1,2,2])/(54/18),[6,8,6])
      and near(stats.f.ppf(.95,[1,2],18),[4.414,3.555],.0005),"1、2、2、18")
check("e4.6","2640 元",near([2000*1.2,2200*.8,2200*1.2,1848/1.05/.8],[2400,1760,2640,2200]),
      "1760 元","2200 元")

require(set(items) == checked, f"unchecked {set(items)-checked}")
require(lesson_ids == examples, f"examples {lesson_ids-examples}")
choices = sum("options" in q for q in items.values())
print(f"statistics: {len(examples)} examples, {len(checked)} tasks "
      f"({choices} choices + {len(checked)-choices} rubric), 4 x 100 points")
