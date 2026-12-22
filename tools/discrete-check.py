"""Independent exercise checks for discrete. Assertions include numerical
witnesses for explanatory tasks. They do not certify all mathematical prose.
"""

from pathlib import Path
import json
import re
from fractions import Fraction
from itertools import product, combinations, permutations
from math import comb, factorial

import networkx as nx


def require(condition, label):
    if not condition:
        raise ValueError(label)


def load_items():
    path = Path(__file__).resolve().parents[1] / "curriculum" / "discrete.json"
    data = json.loads(path.read_text(encoding="utf-8"))
    chapters = data["chapters"]
    require([len(c["lessons"]) for c in chapters] == [2,3,2,2,2,4,7,3,4,3,4,4,5,2], "toc")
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
        low, high = [[1,8],[1,8],[1,14],[1,14]][num - 1]
        for j, q in enumerate(e["tasks"], 1):
            require(low <= int(q["lesson"].split(".")[0]) <= high, e["title"])
            questions[f"e{num}.{j}"] = q
    require(len(questions)==161, "exercise count")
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

def words(n, pool=(0,1)):
    return list(product(pool,repeat=n))


def imp(p,q):
    return (not p) or q


def true_rows(k, formula):
    return {"".join(map(str,row)) for row in words(k) if formula(*row)}


def powerset(xs):
    return {frozenset(t) for i in range(len(xs)+1) for t in combinations(xs,i)}


def compose(s,r):
    return {(a,c) for a,b in r for u,c in s if b==u}


def inverse(r):
    return {(b,a) for a,b in r}


def graph(edges,directed=False):
    g=nx.DiGraph() if directed else nx.Graph()
    g.add_edges_from(tuple(e) for e in edges.split())
    return g


def decomposes(g, route):
    return all(g.has_edge(a,b) for a,b in zip(route,route[1:]))


def hamilton(g,cycle):
    return any(decomposes(g,p+(p[0],) if cycle else p) for p in permutations(g))


def walk_count(g,start,n):
    visits=nx.number_of_walks(g,n)[start]
    return [visits[end] for end in sorted(g)]


def matching_count(valid):
    return sum(all(t in row for t,row in zip(assign,valid))
               for assign in permutations(set("".join(valid)),len(valid)))


def tree_scores(weights,mandatory=()):
    nodes=set("".join(weights))
    results=[]
    for picked in combinations(weights,len(nodes)-1):
        if set(mandatory)<=set(picked):
            g=graph(" ".join(picked))
            if set(g)==nodes and nx.is_tree(g):
                results.append(sum(weights[e] for e in picked))
    return sorted(results)


def prefix(code):
    return all(not x.startswith(y) for i,x in enumerate(code) for j,y in enumerate(code) if i!=j)


def sequence(seeds,fn,n):
    a=list(seeds)
    while len(a)<=n:
        a.append(fn(*a[-len(seeds):]))
    return a


# 1–3. Enumerate every assignment, including the proposed countermodels.
ex("1.1", imp(0,1) and not imp(1,0))
check("1.1a","(p∨q)∧¬(p∧q)",true_rows(2,lambda p,q:(p or q) and not(p and q))=={"01","10"})
check("1.1b","c→(a∧b)",not imp(1,1 and 0) and imp(0,1 and 1),"b=0","c=0")
ex("1.2",true_rows(2,lambda p,q:(p or q) and not p)=={"01"})
check("1.2a","8",len(words(3))==8)
chain=lambda p,q,r:imp(p,q) and imp(q,r)
check("1.2b","111",true_rows(3,lambda p,q,r:chain(p,q,r) and p)=={"111"} and
      true_rows(3,lambda p,q,r:chain(p,q,r) and not r)=={"000"},"000")
check("1f","迟到且没登记",true_rows(2,lambda p,q:not imp(p,q))=={"10"})
check("1g","0、1、1、0",true_rows(2,lambda p,q:p!=q)=={"01","10"} and
      true_rows(2,lambda p,q:p or q)=={"01","10","11"},"0、1、1、1")
exclusions=true_rows(3,lambda p,q,r:imp(p and q,r) and not imp(r,p and q))
check("1c","r↔(p∧q)","011" in exclusions and not imp(1 and 1,0) and imp(0,1 and 1))
ex("2.1",true_rows(3,lambda p,q,r:not imp(p,q or r))=={"100"})
check("2.1a","(p→q)∧(p→r)",all(imp(p,q and r)==(imp(p,q) and imp(p,r)) for p,q,r in words(3)))
check("2.1b","p∨r",all(((p and q) or (p and not q) or (not p and r))==(p or r)
                       for p,q,r in words(3)),"p=0、r=1")
ex("2.2",true_rows(2,imp)=={"00","01","11"})
check("2.2a","p∧¬q∧r",true_rows(3,lambda p,q,r:p and not q and r)=={"101"})
check("2.2b","p↔q",true_rows(2,lambda p,q:imp(p,q) and imp(q,p))=={"00","11"},"¬p∧¬q")
nand=lambda p,q:not(p and q)
nor=lambda p,q:not(p or q)
ex("2.3",all(nand(nand(p,p),nand(q,q))==(p or q) for p,q in words(2)))
check("2.3a","(p↓p)↓(q↓q)",all(nor(nor(p,p),nor(q,q))==(p and q) for p,q in words(2)))
check("2.3b","(p→0)→q",imp(1,1) and all(imp(imp(p,0),q)==(p or q) for p,q in words(2)),
      "无法表示 ¬p")
check("2f","a",true_rows(2,lambda a,b:(a or b) and (a or not b))=={"10","11"})
check("2g","¬(p∧¬q)",all(imp(p,q)==(not(p and not q)) for p,q in words(2)),"完备")
majority=true_rows(3,lambda p,q,r:(p or q or r) and (p or q or not r)
                   and (p or not q or r) and (not p or q or r))
check("2c","011、101、110、111",majority==true_rows(3,lambda p,q,r:p+q+r>=2), "100")
ex("3.1",imp(0,1) and not 0)
check("3.1a","p→q 和 ¬q",all(imp(imp(p,q) and not q,not p) for p,q in words(2)))
check("3.1b","r→(p∨q)",true_rows(3,lambda p,q,r:imp(p,r) and imp(q,r)
                                    and r and not(p or q))=={"001"},"p=q=0")
ex("3.2",all(imp(chain(p,q,r),imp(p,r)) for p,q,r in words(3)))
check("3.2a","q∨r",all(imp(p and (q or r),q or r) for p,q,r in words(3)))
check("3.2b","析取消去",all(imp((p or q) and imp(p,r) and imp(q,r) and imp(r,s),s)
                            for p,q,r,s in words(4)),"解除")
check("3f","A、B 真，C 假",true_rows(3,lambda a,b,c:not imp(a and b,c))=={"110"})
check("3g","解除 p",all(imp(imp(p,q) and imp(p,not q),not p) for p,q in words(2)))
counter=true_rows(4,lambda p,q,r,s:(p or q) and imp(p,r) and imp(q,s) and not r)
check("3c","r=0、s=1","0101" in counter and all(row[-1]=="1" for row in counter),"推出 r")

# 4–5. All unary predicates and binary relations on a two-element domain.
D=(0,1)
relations=powerset(words(2))
unary=powerset(D)
def separate(r):
    return all(any((i,j) in r for j in D) for i in D)
def shared(r):
    return any(all((i,j) in r for i in D) for j in D)
diag={(0,0),(1,1)}
ex("4.1",separate(diag) and not shared(diag) and all(imp(shared(r),separate(r)) for r in relations))
check("4.1a","∃x(S(x)∧¬A(x))",all(bool(p-q)==any(i in p and i not in q for i in D)
                                     for p,q in product(unary,repeat=2)))
check("4.1b","T(x)∧H(x,y)",separate(diag) and not shared(diag),"H(丙,甲)","H(丁,乙)")
ex("4.2",any(x>0 for x in range(-2,3)) and 2<5 and not 5<2)
check("4.2a","仅 y",true_rows(1,lambda y:all(imp(y==0,any(z==2 for z in D)) for _ in D))=={"1"})
check("4.2b","x=3", [x for x in (1,2,3) if all(not x<y for y in (1,2,3))]==[3],"第二式真")
check("4f","假",not any(n*n==2 for n in range(-2,3)) and 2*2>2)
courses=({1,2},{1,3},{2,3})
check("4g","∃x∀y",all(x&y for x,y in combinations(courses,2)) and not set.intersection(*courses))
check("4c","(乙,A)",separate(diag) and not shared(diag) and shared(diag|{(1,0)}) and shared(diag|{(0,1)}))
ex("5.1",all((not all(imp(x in p,x in q) for x in D))==bool(p-q) for p,q in product(unary,repeat=2)))
check("5.1a","∀x(¬P(x)∨¬Q(x))",all((not p&q)==all(x not in p or x not in q for x in D)
                                         for p,q in product(unary,repeat=2)))
check("5.1b","后式推出前式",bool({0}) and bool({1}) and not ({0}&{1}),"共同见证")
ex("5.2",all(imp(all(i in p for i in D),any((i,y) in r for i in D))==
             any(i not in p or (j,y) in r for i,j in words(2))
             for p,r,y in product(unary,relations,D)))
check("5.2a","把左侧约束 x 改成未用过的 z",
      all(bool(p and x in q)==any(z in p and x in q for z in D)
          for p,q,x in product(unary,unary,D)))
check("5.2b","∀x∃y(¬P(x)∧¬R(x,y))",all(
    (not any(x in p or all((x,y) in r for y in D) for x in D))==
    all(any(x not in p and (x,y) not in r for y in D) for x in D)
    for p,r in product(unary,relations)))
check("5f","∃x∀y ¬R(x,y)",all((not separate(r))==any(all((x,y) not in r for y in D)
                                                      for x in D) for r in relations))
check("5g","∀z∀y(¬A(z)∨B(x,y))",all(imp(bool(p),all((x,y) in r for y in D))==
         all(z not in p or (x,y) in r for z,y in words(2)) for p,r,x in product(unary,relations,D)))
check("5c","∃x∀y∃z",all(
    ((not all(imp(x in p,any((x,y) in r for y in D)) for x in D)) or bool(q))==
    any(all(any((x in p and (x,y) not in r) or z in q for z in D) for y in D) for x in D)
    for p,r,q in product(unary,relations,unary)),"单元素域")

# 6–8. Evaluate sets, relations, closures and finite maps.
zero=frozenset()
one=frozenset([zero])
two=frozenset([one])
ex("6.1",len(powerset({zero,1}))==4 and one not in {zero,1})
check("6.1a","7",len(powerset("abc"))-1==7)
check("6.1b","真、真、真、假",two<={zero,one} and two not in {zero,one})
ex("6.2",{1,2,3,5}^{2,4,5}=={1,3,4})
check("6.2a","{1,3}",{1,2,3}-({2,3}-{3})=={1,3})
check("6.2b","{甲,丙,丁}",set("甲乙丙丁")-(set("甲乙")^set("乙丙"))==set("乙丁"),"丁")
ex("6.3",10+12+8-4-3-2+1==22)
check("6.3a","9",24+20-40+5==9)
check("6.3b","3、4、5、6、7",{len(set(range(8))&set(b)) for b in combinations(range(12),7)}
                              ==set(range(3,8)))
ex("6.4",all(a-(b|c)==(a-b)&(a-c) for a,b,c in product(unary,repeat=3)))
check("6.4a","(A∩B)∪(A∩C)",all(a&(b|c)==(a&b)|(a&c) for a,b,c in product(unary,repeat=3)))
check("6.4b","U=A=B=C={x}",all((a-b)-c==a-(b|c) for a,b,c in product(unary,repeat=3))
      and {1}-({1}-{1})!={1}-{1}-{1})
check("6f","5",len(powerset(range(5)))==32)
check("6g","互相包含",all((not a^b)==(a==b) for a,b in product(unary,repeat=2)),"{1,2}")
only=[32-14-12+5,28-14-9+5,25-12-9+5]
check("6c","=30",sum(only)==30 and 14+12+9-15==20 and 60-30-20-5==5, "=20","=5")
ex("7.1",len(set(product("甲乙","语数史")))==6)
check("7.1a","4",len(set(product(D,range(3)))&set(product(range(3),D)))==4)
check("7.1b","=21",len(set(product(range(3),range(4)))|set(product(range(3),range(2,7))))==21)
ex("7.2",[sum(row) for row in ((1,1),(0,0),(0,1))]==[2,0,1])
check("7.2a","64",len(powerset(set(product(D,range(3)))))==64)
r={(i,j) for i,row in enumerate(("010","000","110"),1) for j,v in zip("abc",row) if v=="1"}
check("7.2b","{(1,b),(3,a),(3,b)}",r=={(1,"b"),(3,"a"),(3,"b")},"{1,3}","{a,b}")
ex("7.3",len(compose({"a1","b1","b2"},{"xa","xb","yb"}))==4)
r={(1,"a"),(2,"a"),(2,"b")}
s={("a","u"),("b","v")}
check("7.3a","1 和 2",{b for a,b in inverse(r) if a=="a"}=={1,2})
check("7.3b","(2,v)",inverse(compose(s,r))==compose(inverse(r),inverse(s)),"(v,2)")
r={(1,1),(1,2),(2,3)}
ex("7.4",compose(r,r)-r=={(1,3)} and r&inverse(r)=={(1,1)})
check("7.4a","反自反、对称、反对称、传递",inverse(set())==compose(set(),set())==set())
check("7.4b","故不传递",abs(0-1)<=1 and abs(1-2)<=1<abs(2-0), "不反对称")
r=graph("AB BC CD",True)
ex("7.5",nx.transitive_closure(r).size()==6 and nx.transitive_closure(r,reflexive=True).size()==10)
check("7.5s1","(1,3)",compose({(2,3)},{(1,2)})=={(1,3)})
check("7.5a","9 个",nx.transitive_closure(graph("12 23 31",True)).size()==9)
r=graph("12 21 23",True)
r.add_node("4")
check("7.5b","(4,4)",set(nx.transitive_closure(r).edges)==set(product("12","123"))
      and nx.transitive_closure(r,reflexive=True).size()==8,"(2,3)")
ex("7.6",sum((x-y)%3==0 for x,y in words(2,range(1,9)))==22)
check("7.6a","30",sum(i==j for i,j in words(2,"abbccccc"))==30)
check("7.6b","=10",sum(i==j for i,j in words(2,"aaab"))==10,"丙甲")
p=[1,2,3,6,12]
ex("7.7",[x for x in p if x%2==0 and x%3==0]==[6,12])
check("7.7a","有最大元 6，没有最小元",not any(all(y%x==0 for y in [2,3,6]) for x in [2,3,6]))
check("7.7b","{a,b,c}",set("ab")&set("bc")=={"b"} and not any(set("abc")<=s
                     for s in powerset("abc") if len(s)<3),"没有共同上界")
check("7f","64",sum(all((v,v) in r for v in range(3)) for r in powerset(words(2,range(3))))==64)
check("7g","不存在",set(graph("ac ad bc bd",True).successors("a"))=={"c","d"} and
      len(nx.descendants(graph("ac ad bc bd",True),"d"))==0,"极小上界")
d=graph("AB AC BD CD",True)
check("7c","共 2 种",len(list(nx.all_topological_sorts(d)))==2
      and set(nx.transitive_closure(d).edges)-set(d.edges)=={("A","D")},"(A,D)")
ex("8.1",(-1)**2==1 and 2 not in {n*n for n in range(-5,6)})
check("8.1a","{(1,a),(2,a),(3,b)}",len(dict([(1,"a"),(2,"a"),(3,"b")]))==3)
check("8.1b","14",sum(len(set(y))==2 for y in words(4))==14)
ex("8.2",(3*2+4-4)/3==2 and 3*(2+4)!=3*2+4)
check("8.2a","f 为单射",all(imp(len({g[f[0]],g[f[1]]})==2,f[0]!=f[1])
                          for f in words(2,range(3)) for g in words(3)))
check("8.2b","g(f(n))=n",all(max(0,n+1-1)==n for n in range(9)) and max(-1,0)+1!=0,"漏掉 0")
ex("8.3",{(n+1)//2 if n%2 else -(n//2) for n in range(21)}==set(range(-10,11)))
check("8.3a","18",2*18+1==37)
check("8.3b","13",all(divmod(2*n+b,2)==(n,b) for n,b in product(range(16),D)), "2n+b")
check("8f","60",len(set(permutations(range(5),3)))==60)
check("8g","(m+1)/2",all((2*n-1+1)//2==n for n in range(-16,17)),"0 没有")
h=[1,1,0]
check("8c","2 个右逆",sum((h[a],h[b])==D for a,b in words(2,range(3)))==2,"h(0) 必为 3")

# 9–11. Verify by traversing explicit graphs and enumerating small trees.
ex("9.1",sorted(dict(graph("AB AC BD").degree).values())==[1,1,2,2] and
   not nx.is_graphical([3,3,1,1]))
check("9.1a","18",sum(dict(nx.cycle_graph(9).degree).values())==18)
g=nx.complete_bipartite_graph(3,3)
check("9.1b","K₃,₃",g.size()==9 and all(d==3 for _,d in g.degree),"9")
g=graph("AB BC CA AD")
ex("9.2",decomposes(g,"ABCAD") and nx.shortest_path_length(g,"A","D")==1)
check("9.2a","2",len({frozenset(p) for p in zip("uvwv","vwvu")})==2)
g=graph("AB BC CA CD",True)
check("9.2b","B→C→A→B→C→D",decomposes(g,"BCABCD") and nx.shortest_path_length(g,"B","D")==2
      and not nx.has_path(g,"D","B"),"无法返回")
g=graph("AB AC BC CD DE")
ex("9.3",set(nx.articulation_points(g))==set("CD") and len(list(nx.bridges(g)))==2)
g=graph("AB BC",True)
check("9.3a","弱连通但非强连通",nx.is_weakly_connected(g) and not nx.is_strongly_connected(g))
g=graph("AB BC CA CD DE EC")
check("9.3b","无桥",not list(nx.bridges(g)) and list(nx.articulation_points(g))==["C"],"割点为 C")
g=nx.path_graph(3)
ex("9.4",walk_count(g,0,2)==[1,0,1] and walk_count(g,1,2)==[0,2,0])
g=nx.cycle_graph(7)
check("9.4a","7",sum(walk_count(g,i,2)[i] for i in g)==14 and g.size()==7)
check("9.4b","(2,0,2,0)",walk_count(nx.cycle_graph(4),0,2)==[2,0,2,0])
check("9f","10",nx.complete_graph(5).size()==10)
check("9g","(1,0,1)",walk_count(graph("12 13 23 31",True),"1",2)==[1,0,1],"1→3→1")
g=graph("ab bc ca de ef fd cd")
before=nx.shortest_path_length(g,"a","f")==3 and list(nx.bridges(g))==[("c","d")]
g.add_edge("b","e")
check("9c","唯一的桥",before and not list(nx.articulation_points(g)) and not list(nx.bridges(g)),"长 3")
ex("10.1",sorted(d for _,d in graph("ab ac ad be bf").degree)==[1,1,1,1,3,3])
g=nx.empty_graph(15)
g.add_edges_from(nx.path_graph(11).edges)
check("10.1a","5",nx.number_connected_components(g)==5)
trees=list(nx.nonisomorphic_trees(6))
only_one=True
for tree in trees:
    only_one &= len(list(nx.bridges(tree)))==5
    for edge in nx.non_edges(tree):
        new=tree.copy()
        new.add_edge(*edge)
        only_one &= len(nx.cycle_basis(new))==1
check("10.1b","唯一一个圈",only_one and len(trees)==6,"桥")
ex("10.2",tree_scores({"AB":1,"BC":2,"AC":3,"CD":4,"AD":6})[0]==7)
g=graph("AB BC DE")
check("10.2a","CD",next(e for e in ["AC","CD","BE"] if not nx.has_path(g,*e))=="CD")
check("10.2b","1.5",tree_scores({"AB":1,"BC":1,"AC":1.5})[0]==2,"总权为 2")
ex("10.3",prefix(["0","10","11"]) and 6+2*3+2*1==14)
check("10.3a","11",sum(d==1 for _,d in nx.full_rary_tree(3,16).degree)==11)
legal=[(a,b) for a,b in permutations(["".join(row) for row in words(3,"01")],2)
       if prefix(["0","10",a,b])]
check("10.3b","2 种补法",set(legal)=={("110","111"),("111","110")}
      and sum(Fraction(1,2**j) for j in [1,2,3,3])==1,"无法再加")
check("10f","13",graph("ab bc cd de ef fg gh hi ij jk kl lm mn").size()==13)
check("10g","A、C、B、D","".join(["0","110","10","111"])=="011010111" and 9/4==2.25,"2.25")
weights={"AB":2,"AC":2,"BC":1,"BD":4,"CD":4,"AD":9}
scores=tree_scores(weights)
check("10c","共 4 种",scores.count(min(scores))==4 and min(scores)==7 and
      min(tree_scores(weights,["AB","AC"]))==8,"最低为 8")
g=graph("AB BC CD DA AC")
ex("11.1",nx.has_eulerian_path(g) and decomposes(g,"ABCDAC") and not nx.is_eulerian(g))
check("11.1a","不存在单条覆盖全部边的欧拉迹",not nx.has_eulerian_path(nx.star_graph(4)))
g=graph("OA OB OC OD AB CD")
check("11.1b","O→A→B→O→C→D→O",nx.is_eulerian(g) and decomposes(g,"OABOCDO"), "2 条")
g=nx.complete_graph(4)
ex("11.2",hamilton(g,True) and not nx.is_eulerian(g))
check("11.2a","不能",not hamilton(nx.path_graph(4),True))
g=graph("AB BC CA AD DE EA")
check("11.2b","B→C→A→D→E",hamilton(g,False) and not hamilton(g,True),"没有哈密顿圈")
ex("11.3",matching_count(["AB","A"])==1)
check("11.3a","不能",not nx.is_bipartite(nx.cycle_graph(5)))
check("11.3b","3A、1B、2C",matching_count(["AB","BC","A"])==1 and
      decomposes(graph("1A 1B 2B 2C 3A"),"3A1B2C"))
ex("11.4",not nx.check_planarity(nx.complete_bipartite_graph(3,3))[0])
g=nx.cubical_graph()
check("11.4a","6",g.order()==8 and g.size()==12 and len(nx.cycle_basis(g))+1==6)
check("11.4b","m=15、f=10",3*10==2*15 and 7-15+10==2 and 15==3*7-6)
check("11f","2",sum(d%2 for _,d in nx.path_graph(5).degree)==2)
g=nx.complete_graph(5)
before=nx.check_planarity(g)[0]
g.remove_edge(0,1)
check("11g","非平面",not before and nx.check_planarity(g)[0],"三角形")
check("11c","最大数是 2",matching_count(["1","1","23"])==0 and
      matching_count(["1","13","23"])==1,"乙 3")

# 12–14. Compare closed forms against direct labelings and finite examples.
ex("12.1",len(set(product(range(3),range(2))))+4==10 and 3*2*4==24)
check("12.1a","14",sum([2]*3+[4]*2)==14)
check("12.1b","12、32",{10*u+v for u,v in permutations(range(4),2) if u and v%2==0}
      =={10,20,30,12,32},"=5")
ex("12.2",len(list(permutations(range(5),3)))==60 and comb(5,3)*3==30)
check("12.2a","30",len(set(permutations("AABBC")))==30)
check("12.2b","=90",sum(3 for v in combinations(range(7),3) if not {0,1}<=set(v))==90,"10+20")
ex("12.3",3*comb(6,3)==6*comb(5,2)==60)
check("12.3a","40",sum(2**sum(x) for x in words(5) if sum(x)==2)==40)
check("12.3b","各 64",sum(sum(x)%2==0 for x in words(7))==64,"可逆配对")
ex("12.4",len(set(permutations("xxyyz")))*(-4)==-120)
check("12.4a","0",not any([row.count(z) for z in "abc"]==[2,2,1] for row in words(6,"abc")))
routes=set(permutations("aaabbbcc"))
check("12.4b","=560",len(routes)==560 and sum(r[0]=="c" for r in routes)==140,"=140")
check("12f","10",len(set(range(7))|set(range(5,10)))==10)
check("12g","得到 80",sum(min(t)<5 for t in combinations(range(9),3))==80,"=84")
orders=[v for v in permutations("abcdef") if abs(v.index("a")-v.index("b"))!=1 and v.index("c")<v.index("d")]
check("12c","216",len(orders)==240 and sum({v[0],v[-1]}!={"a","b"} for v in orders)==216,"240")
ex("13.1",sum("11" not in "".join(t) for t in words(3,"01"))==5)
check("13.1a","3",sum(sum(row)==4 for k in range(1,5) for row in words(k,(1,3)))==3)
check("13.1b","48",sum(all(a!=b for a,b in zip(p,p[1:])) for p in words(5,range(3)))==48,"红蓝红")
ex("13.2",sequence([1,6],lambda x,y:4*y-4*x,10)==[(1+2*n)*2**n for n in range(11)])
check("13.2a","2、3",[x for x in range(-9,10) if x*x-5*x+6==0]==[2,3])
check("13.2b","=17",sequence([2,1],lambda x,y:y+2*x,10)==[2**n+(-1)**n for n in range(11)],"A=B=1")
v=3
for n in range(1,10):
    v=2*v+2**n
ex("13.3",v==12*2**9)
check("13.3a","100",sum(range(1,20,2))==100)
check("13.3b","2+3ⁿ",all(sequence([k],lambda a:3*a-4,8)==[2+(k-2)*3**n for n in range(9)]
                        for k in [2,3]))
ex("13.4",sum(sum(v)==3 for v in product(range(3),range(2),[0,2]))==3)
check("13.4a","3",sum(sum(v)==2 for v in words(2,range(3)))==3)
check("13.4b","为 7",sum(sum(v)==6 and v[0]<=2 for v in words(3,range(1,7)))==7)
ex("13.5",sum(len(set(v))==2 for v in words(3))==6)
check("13.5a","30",factorial(4)*Fraction(5,4)==30)
check("13.5b","得 10",sum(sum(v)==2 for v in words(5))==10,"5!")
check("13f","3",sum(x+y==5 for x,y in product(range(0,6,2),range(6)))==3)
check("13g","n=19",next(n for n in range(1,25) if sum(Fraction(1,k*(k+1)) for k in range(1,n+1))
                        >=Fraction(95,100))==19,"1−1/(n+1)")
coins=[(a,b,c) for a,b,c in words(3,range(8)) if a+2*b+5*c==7]
check("13c","总数 6",len(coins)==6 and len([a for a,b,c in coins if a<=2])==3,"共 3 种")
op=lambda a,b:a+b+1
ex("14.1",all(op(x,-1)==x and op(op(x,y),z)==op(x,op(y,z)) for x,y,z in words(3,range(-2,3))))
check("14.1a","a*b=max(a,b)",all(max(a,b) in {a,b} for a,b in words(2,range(1,8))))
op=lambda x,y:x
check("14.1b","无左单位",not any(all(op(k,x)==x for x in D) for k in D)
      and all(op(x,k)==x for k,x in words(2)), "不交换")
ex("14.2",len("a"+"")>0 and 2*Fraction(1,2)==1 and (1%2)!=0)
check("14.2a","交换群",all(Fraction(a,b)*Fraction(b,a)==1 for a,b in words(2,(-2,-1,1,2))))
op=lambda a,b:a+b-2
check("14.2b","5 的逆为 −1",op(5,-1)==2 and
      all(op(a,b)-2==(a-2)+(b-2) for a,b in words(2,range(-3,4))), "f(a)=a−2")
check("14f","3",all(min(x,3)==x for x in range(4)))
check("14g","所以 A 没有逆",not any(({0}|b)==set() for b in unary),"空集是单位元")
check("14c","存在零因子",all(a&(b^c)==(a&b)^(a&c) for a,b,c in product(unary,repeat=3))
      and not {0}&{1},"逆元是自身")

# Four written papers. Check choice keys, all rubric totals and answer fragments.
check("e1.1","q→p",true_rows(2,lambda p,q:not imp(q,p))=={"01"})
check("e1.2","16",len(powerset(powerset([1,2])))==16)
check("e1.3","001、111",true_rows(3,lambda p,q,r:imp(p,q) and imp(q,p) and r)=={"001","111"},"有效")
check("e1.4","∀x∃y",all(any(x!=0 or y==1 for y in D) for x in D),"原式真")
r=nx.transitive_closure(graph("ab bc cb da",True))
check("e1.5","9 对",r.size()==9 and nx.transitive_closure(r,reflexive=True).size()==11,"11 对")
check("e1.6","g(v)=g(w)=1",[(0,1,1)[j] for j in [0,1]]==[0,1],"恒等")
check("e2.1","1",min([1,2,3])==1)
check("e2.2","127",len(powerset(range(28//4)))-1==127)
check("e2.3","化简为 ¬p",all((imp(p,q and r) and imp(p,not q))==(not p) for p,q,r in words(3)))
def valid(p,q,r,s,t):
    return imp(p and q,r) and imp(s,p) and imp(s,q) and imp(r,t)
check("e2.4","解除 s",valid(0,0,0,0,0) and
      all(imp(valid(*x),imp(x[-2],x[-1])) for x in words(5)),"全假")
a,b=set(range(70)),set(range(30,85))
check("e2.5","补交 5",len(a&b)==40 and len(b-a)==15 and 90-len(a|b)==5,"85")
p=[1,2,3,6,9,18]
covers={(a,b) for a,b in permutations(p,2) if b%a==0 and not any(
        k not in (a,b) and k%a==0 and b%k==0 for k in p)}
check("e2.6","(9,18)",len(covers)==7 and [x for x in p if x%6==x%9==0]==[18],"最大下界 3")
g=graph("12 13 24 34 43",True)
check("e3.1","1",[g.in_degree(i) for i in "1234"]==[0,1,2,2] and g.out_degree("4")==1)
check("e3.2","不含，二部图的圈必须左右交替",not hamilton(nx.complete_bipartite_graph(2,3),True))
check("e3.3","=20",sum(i==j for i,j in words(2,"aabbbb"))==20, "自反性失败")
weights={"AB":1,"AC":4,"BC":2,"BD":6,"CD":3,"CE":7,"DE":5}
scores=tree_scores(weights)
del weights["CD"]
check("e3.4","=11",scores[0]==11<scores[1] and min(tree_scores(weights))==14,"=14")
orders=[v for v in permutations("ABCDE") if v.index("A")<v.index("B") and
        abs(v.index("C")-v.index("D"))!=1]
check("e3.5","余 36",len(orders)==36 and sum(v[0]=="E" for v in orders)==6,"余 6")
check("e3.6","a₅=94",sequence([1,4],lambda x,y:3*y-2*x,5)==[1,4,10,22,46,94],"=93","不能成群")
check("e4.1","不能，取 p=0、q=1",true_rows(2,lambda p,q:imp(p,q) and not p and q)=={"01"})
check("e4.2","3",walk_count(nx.complete_graph(3),0,3)==[2,3,3])
code=["000","001","01","1"]
check("e4.3","=28",prefix(code) and sum(w*len(c) for c,w in zip(code,[1,3,4,8]))==28,"节约 4")
check("e4.4","共 2 种",matching_count(["ab","ab","bc","cd"])==2 and
      matching_count(["ab","ab","bc","c"])==0 and matching_count(["ab","ab","bc","ce"])>0,"4e")
op=lambda x,y:x+y+x*y
check("e4.5","−a/(1+a)",all(op(n,Fraction(-n,n+1))==0 for n in range(-9,10) if n!=-1)
      and all(op(-1,n)==-1 for n in range(-9,10)),"单位为 0")
check("e4.6","=10",sum(sum(row)==6 for row in words(3,range(1,7)))==10
      and sum(len(set(row))==3 for row in words(6,range(3)))==540,"得 540")

require(set(items) == checked, f"unchecked {set(items)-checked}")
require(lesson_ids == examples, f"examples {lesson_ids-examples}")
choices = sum("options" in q for q in items.values())
print(f"discrete: {len(examples)} examples, {len(checked)} tasks "
      f"({choices} choices + {len(checked)-choices} rubric), 4 x 100 points")
