"""Independent exercise checks for linear-algebra. Assertions include numerical
witnesses for explanatory tasks. They do not certify all mathematical prose.
"""

from pathlib import Path
import json
import re
from itertools import permutations
from sympy import Matrix as M, Rational as R, eye, zeros, solve, simplify, symbols, diag, sqrt


def require(condition, label):
    if not condition:
        raise ValueError(label)


def load_items():
    path = Path(__file__).resolve().parents[1] / "curriculum" / "linear-algebra.json"
    data = json.loads(path.read_text(encoding="utf-8"))
    chapters = data["chapters"]
    require([len(c["lessons"]) for c in chapters] == [5,5,3,5,7,5], "toc")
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
    require(electives == set(["6.1","6.2","6.3","6.4","6.5"]), "elective flags")
    require(len(data["exams"]) == 4, "exam forms")
    for num, e in enumerate(data["exams"], 1):
        require(sum(q["points"] for q in e["tasks"]) == 100, e["title"])
        low, high = [[1,3],[1,3],[1,5],[1,6]][num - 1]
        for j, q in enumerate(e["tasks"], 1):
            require(low <= int(q["lesson"].split(".")[0]) <= high, e["title"])
            questions[f"e{num}.{j}"] = q
    require(len(questions)==104, "exercise count")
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

x, y, z, a, b, c, d, k, s, t = symbols("x y z a b c d k s t", real=True)
I = eye(2)
zero = zeros(2)


def same(a, b):
    return simplify(a - b) == 0


def v(*values):
    return M(values)


def inversions(perm):
    return sum(q < p for i, p in enumerate(perm) for q in perm[i+1:])


def real_roots(f, sym):
    return {p for p in solve(f, sym) if p.is_real}


def valid(A, x0, b0):
    return simplify(A*x0 - b0) == zeros(*b0.shape)



# Determinants and permutations.
ex("1.1", M([[2,1,0],[1,3,0],[0,0,4]]).det()==20)
ex("1.2", inversions([3,1,4,2])==3 and inversions([2,1,4,3])==2)
ex("1.3", inversions([2,3,1,4])==2)
ex("1.4", M([[2,1,0],[4,3,1],[0,2,3]]).det()==2)
ex("1.5", M([[0,2,0],[1,3,4],[2,1,1]]).det()==14)
check("1.1a","−10", M([[1,4],[3,2]]).det()==-10)
A=M([[1,2],[3,6]])
check("1.1b","Y=3X", A.det()==0 and A*v(2,0)==A*v(0,1)==v(2,6))
check("1.2a","3",inversions([2,4,1,3])==3)
check("1.2b","正号",inversions([2,3,4,5,1])%2==0)
check("1.3a","24",sum(q[0]==3 for q in permutations(range(1,6)))==24)
check("1.3b","a₁₂a₂₁a₃₃a₄₄",inversions([2,1,3,4])%2==1 and inversions([1,3,4,2])%2==0)
check("1.4a","16",(-2*diag(1,1,-2)).det()==16)
B=diag(1,2,3)
B.row_swap(0,1)
B[2,:]=5*B[2,:]+7*B[0,:]
check("1.4b","原值为 6",B.det()==-30)
check("1.5a","20",(-1)**(3+2)*(-4)*5==20)
check("1.5b","s=5",solve(v(2,-1,3).dot(v(4,s,-1)),s)==[5])
check("1f","变号",inversions([2,3,4,1])==3)
check("1g","−1",real_roots(M([[a,1,0],[0,a,1],[1,0,a]]).det(),a)=={-1})
check("1c","−2−t",M([[1,1,0],[1,0,1],[0,2,t]]).det()==-2-t,"t=−2")

# Matrix action, two-sided inverse, Cramer's rule and blocks.
ex("2.1",M([[2,1],[0,3]])*v(2,9)==v(13,27))
shear=M([[1,1],[0,1]])
ex("2.2",diag(2,1)*shear*v(0,1)==v(2,1) and shear*diag(2,1)*v(0,1)==v(1,1))
A=M([[3,2],[1,1]])
ex("2.3",A.inv()==M([[1,-2],[-1,3]]) and A*v(2,1)==v(8,3))
ex("2.4",M([[2,-1],[1,3]]).inv()*v(1,11)==v(2,3))
ex("2.5",M([[2,1],[0,3]]).inv()==M([[R(1,2),-R(1,6)],[0,R(1,3)]]))
check("2.1a","5×4",zeros(5,3).row_join(zeros(5,1)).shape==(5,4))
check("2.1b","甲=3、乙=2",M([[2,1],[3,2]])*v(3,2)==v(8,13))
A=M(2,3,range(1,7))
B=M(3,4,range(1,13))
check("2.2a","A 的第二行与 B 的第三列作内积",(A*B)[1,2]==A[1,:].dot(B[:,2]))
A=diag(1,0)
B=M([[0,0],[1,0]])
check("2.2b","BA=B",A*B==zero and B*A==B!=zero)
A=M([[1,3],[2,7]])
B=M([[2,0],[1,2]])
C=M([[3,1],[1,4]])
check("2.3a","A⁻¹CB⁻¹",A*(A.inv()*C*B.inv())*B==C and A*(B.inv()*C*A.inv())*B!=C)
check("2.3b","(3I−A)/2",same(x*(3-x)/2-1,-(x*x-3*x+2)/2))
check("2.4a","−10",M([[8,2],[1,-1]]).det()==-10)
P=M([[1,k],[k,1]])
check("2.4b","k≠±1",valid(P,v(1,1)/(1+k),v(1,1)) and P.subs(k,1).rank()==1
      and P.subs(k,-1).row_join(v(1,1)).rank()==2, "k=−1")
check("2.5a","diag(A⁻¹,D⁻¹)",diag(A,diag(1,2,4)).inv()==diag(A.inv(),1,R(1,2),R(1,4)))
check("2.5b","AC+BD",(zeros(2,1)*zeros(1,4)+zeros(2,3)*zeros(3,4)).shape==(2,4),"3 行")
check("2f","5×4",(zeros(4,2)*zeros(2,5)).T.shape==(5,4))
Q=M([[0,-2],[2,0]])
check("2g","Aᵀ/4",Q.inv()==Q.T/4 and (Q*v(3,4)).norm()==10,"2 倍")
P=M([[2,1],[1,3]])
check("2c","0.3,−0.1",P.inv()*v(7,11)==v(2,3) and P.inv()*v(R(1,2),0)==v(R(3,10),-R(1,10)))

# Row reduction and consistency.
ex("3.1",M([[1,2,5],[3,5,13]]).rref()[0]==M([[1,0,1],[0,1,2]]))
ex("3.2",M([[1,2,3],[2,4,6],[1,1,0]]).rank()==2)
ex("3.3",M([[1,2,-1,1],[2,4,-2,2]]).rank()==1)
check("3.1a","第二行减第一行的 3 倍",M([[1,0],[-3,1]])*v(x,y)==v(x,y-3*x))
check("3.1b","[[5,−2],[−2,1]]",M([[1,2],[2,5]])*M([[5,-2],[-2,1]])==I)
check("3.2a","3",eye(3).row_join(zeros(3,2)).rank()==3)
P=M([[1,2,0],[0,1,1],[1,3,k]])
check("3.2b","k=1",P.det()==k-1 and P.subs(k,1).rank()==2)
check("3.3s1","系数秩小于增广秩，无解",M([[0,0,0,-2]]).rank()==1)
check("3.3a","1",len(eye(3).row_join(zeros(3,1)).nullspace())==1)
P=M([[1,1,1],[1,-1,1],[2,0,2]])
check("3.3b","(1−t,1,t)",P.rank()==2 and valid(P,v(1-t,1,t),v(2,0,2)))
check("3f","交换两行，把非零项换上来",M([[0,1],[1,0]]).rref()[0]==I)
check("3g","自由变量",len(eye(3).row_join(v(3,2,1)).nullspace())==1,"秩 3")
P=M([[1,1,1],[2,2,a],[1,-1,0]])
p2=P.subs(a,2)
check("3c","2−t/2",valid(P,v(2,1,0),v(3,6,1)) and valid(p2,v(2-t/2,1-t/2,t),v(3,6,1))
      and p2.row_join(v(3,7,1)).rank()>p2.rank(),"a=2")

# Spans and nullspaces.
ex("4.1",2*v(1,1,0)+3*v(0,1,1)==v(2,5,3))
ex("4.2",v(1,0)+v(0,1)==v(1,1))
ex("4.3",M([[1,2,0,1],[1,2,1,2],[0,0,1,1]]).rref()[1]==(0,2))
ex("4.4",v(1,-2,1).T*M([[2,-1],[1,0],[0,1]])==zeros(1,2))
ex("4.5",valid(M([[1,1,1],[1,-1,0]]),v(t,t,4-2*t),v(4,0)))
check("4.1a","1 和 2",M([[1,2],[2,1]])*v(1,2)==v(5,4))
check("4.1b","u=−1",M([[1,2],[1,1]]).inv()*v(1,0)==v(-1,1),"非负")
check("4.2a","线性无关",M([[1,1],[1,-1]]).rank()==2)
check("4.2b","2a−b=0",M([[1,2,0],[0,0,1],[0,0,0]]).nullspace()==[v(-2,1,0)])
A=M([[1,2,1,0,1,2],[0,0,1,1,2,3],[0,0,0,0,0,1],[0,0,0,0,0,0]])
check("4.3a","取原矩阵的第 1、3、6 列",A.rref()[1]==(0,2,5) and A[:,[0,2,5]].rank()==3)
check("4.3b","新列可由原组表示",A.row_join(A*v(1,2,3,4,5,6)).rank()==A.rank())
check("4.4a","1",M([[1,-1,0],[0,1,-1]]).nullspace()==[v(1,1,1)])
bad=v(2,1)+v(-1,-2)
check("4.4b","(1,−1)",bad[0]*bad[1]<0,"不构成子空间")
check("4.5a","2",len(eye(4).row_join(zeros(4,2)).nullspace())==2)
check("4.5b","3b≠b",same(3*b-2*b,b) and same(2*b+b,3*b))
check("4f","不变",(-7*A).rank()==A.rank())
U=M([[1,1,0],[0,1,1]])
check("4g","2+2−1=3",len(U.nullspace())==1 and U*v(-1,1,-1)==zeros(2,1)
      and M([[1,-1,0],[0,0,1],[1,0,0]]).rank()==3)
P=M([[1,0,1],[0,1,2],[1,1,3]])
check("4c","(−1,−2,1)",P.rank()==2 and valid(P,v(3-t,4-2*t,t),v(3,4,7))
      and P.row_join(v(3,4,8)).rank()==3,"无解")

# Eigenvectors, quadratic forms and changes of basis.
ex("5.1",v(1,1,0).dot(v(1,-1,1))==0)
ex("5.2",M([[4,1],[0,2]])*v(1,-2)==2*v(1,-2))
ex("5.3",(M([[2,1],[0,3]])**2)[0,1]==5)
Q=M([[1,1],[1,-1]])/sqrt(2)
ex("5.4",Q.T*M([[3,-1],[-1,3]])*Q==diag(2,4))
ex("5.5",Q.T*M([[2,4],[4,2]])*Q==diag(6,-2))
ex("5.6",same(x*x+4*x*y+3*y*y+2*y*z,(x+2*y)**2-(y-z)**2+z*z))
ex("5.7",solve(M([[2,1],[1,k]]).det(),k)==[R(1,2)])
check("5.1a","(3,0)ᵀ",v(3,4).project(v(2,0))==v(3,0))
check("5.1b","距离 √2",same((v(1,2,3)-t*v(1,1,1)).dot(v(1,2,3)-t*v(1,1,1)),2+3*(t-2)**2))
check("5.2s1","(1,−1)ᵀ",M([[2,1],[1,2]])*v(1,-1)==v(1,-1))
check("5.2a","v 是特征值 1 的特征向量",diag(1,2)*v(1,0)==v(1,0))
check("5.2b","不存在",real_roots(M([[-x,-1],[1,-x]]).det(),x)==set())
check("5.3a","能，能找到 3 个独立特征向量",diag(1,1,4).is_diagonalizable())
check("5.3b","[[1,31],[0,32]]",M([[1,1],[0,2]])**5==M([[1,31],[0,32]]))
check("5.4a","Aq₂=5q₂",Q*diag(-2,5)*Q.T*Q[:,1]==5*Q[:,1])
check("5.4b","不能实正交对角化",M([[1,2],[0,3]]).is_symmetric() is False)
check("5.5a","−5",same((v(x,y).T*M([[3,-5],[-5,7]])*v(x,y))[0],3*x*x-10*x*y+7*y*y))
check("5.5b","新矩阵为 diag(4,1)，合同不一定相似",diag(2,1).T*I*diag(2,1)==diag(4,1))
check("5.6a","u²−v²",same((x+y)**2-(x-y)**2,4*x*y))
check("5.6b","2(x−y)²+3y²",same(2*x*x-4*x*y+5*y*y,2*(x-y)**2+3*y*y))
check("5.7a","−2<k<2",real_roots(M([[1,k],[k,4]]).det(),k)=={-2,2})
check("5.7b","−1",diag(0,-1).is_positive_semidefinite is False)
check("5f","7v",(-2)**2+3==7)
B=M([[1,1,0],[0,1,-1]])
check("5g","秩 2",(B.T*B).rank()==2 and B*v(-1,1,1)==zeros(2,1))
check("5c","8u²+2v²",Q.T*M([[5,3],[3,5]])*Q==diag(8,2),"最小值 2")
ex("6.1",same(x*x+(-x*x),0))
ex("6.2",same(-1+2*(1+x)+(1+x+x*x),2+3*x+x*x))
ex("6.3",M([[1,1],[1,-1]])*v(3,2)==v(5,1))
ex("6.4",M([[0,1,0],[0,0,2],[0,0,0]]).rank()==2)
ex("6.5",M([[0,1,0],[0,0,2],[0,0,0]])*v(3,-2,4)==v(-2,8,0))
check("6.1a","所有对称矩阵",(a*M([[x,y],[y,z]])+b*M([[c,d],[d,t]])).is_symmetric())
check("6.1b","零函数",same(a*x+b*y-(a*x+b*y),0) and 0!=0+1,"不构成")
check("6.2a","3",len(M([[0,1,-1,0]]).nullspace())==3)
check("6.2b","(0,1)",M([[-1,-1],[1,0],[0,1]])*v(0,1)==v(-1,0,1))
check("6.3a","(4,3)ᵀ",diag(2,3).inv()*v(8,9)==v(4,3))
P=M([[2,1],[0,1]])
check("6.3b","Q⁻¹P⁻¹",(P*Q).inv()==Q.inv()*P.inv() and Q*P!=P*Q)
check("6.4a","所有 t(−2,1)，t 为实数",M([[1,2],[0,0]]).nullspace()==[v(-2,1)])
T=M([[0,0,0,0],[0,1,-1,0],[0,-1,1,0],[0,0,0,0]])
check("6.4b","3+1=4",T.rank()==1 and len(T.nullspace())==3)
check("6.5a","2b₁+3b₂",M([[0,2],[-1,3]])*v(0,1)==v(2,3))
check("6.5b","[[1,2],[0,1]]",M([[1,1],[0,1]])**2==M([[1,2],[0,1]]))
check("6f","T(0)=b≠0",v(0,0)+v(2,1)!=v(0,0))
check("6g","diag(1,−1)",Q.T*M([[0,1],[1,0]])*Q==diag(1,-1))
M0=M([[1,1,0],[0,2,2],[0,0,3]])
check("6c","2x+6x²",M0*v(1,-1,2)==v(0,2,6) and M0.det()==6)

# Independent midterms and finals.
check("e1.1","5",inversions([5,1,3,2,4])==5)
check("e1.2","B=I",P.inv()*P==I)
check("e1.3","−3",M([[2,1,3],[1,-1,2],[4,2,7]]).det()==-3)
A=M([[1,2,0],[-1,1,3]])
B=M([[1,0],[0,2],[1,-1]])
check("e1.4","[[1,4],[2,−1]]",A*B==M([[1,4],[2,-1]]) and
      B*A==M([[1,2,0],[-2,2,6],[2,1,-3]]),"[−2,2,6]")
check("e1.5","y=z=2",M([[2,1,-1],[1,-1,1],[3,2,1]]).inv()*v(2,1,9)==v(1,2,2))
P=M([[1,2],[2,a]])
check("e1.6","(b−6)/(a−4)",valid(P,v(3-2*(b-6)/(a-4),(b-6)/(a-4)),v(3,b))
      and valid(P.subs(a,4),v(3-2*t,t),v(3,6)),"增广秩 2")
check("e2.1","正号",inversions([4,3,2,1])==6)
check("e2.2","1",M([[1,2,3,4],[3,6,9,12]]).rank()==1)
check("e2.3","−50",M([[0,0,2,0],[1,0,0,3],[0,4,0,1],[2,1,0,0]]).det()==-50)
P=M([[2,1],[1,1]])
check("e2.4","[[2,−3],[−3,5]]",P*M([[2,-3],[-3,5]])*P.T==I)
B=M([[1,1],[2,4]])
C=M([[0,2],[3,1]])
block=P.row_join(zero).col_join(C.row_join(B))
inverse=P.inv().row_join(zero).col_join((-B.inv()*C*P.inv()).row_join(B.inv()))
check("e2.5","−D⁻¹CA⁻¹",block*inverse==eye(4))
P=M([[1,1,1,1],[1,-1,1,-1],[2,0,2,0]])
check("e2.6","(2−s,−1−t,s,t)",P.rank()==2 and valid(P,v(2-s,-1-t,s,t),v(1,3,4)),"无解")
check("e3.1","整组线性相关",len(eye(3).row_join(v(1,1,1)).nullspace())==1)
check("e3.2","9",(diag(1,1,-3)**2).det()==9)
check("e3.3","c=a+2b",M([[1,0,2],[1,1,0],[0,1,0]]).det()==2 and
      v(1,1,0)+2*v(0,1,1)==v(1,3,2))
sol=v(2,4,2)/3
check("e3.4","(2/3,4/3,2/3)",sol.dot(v(1,2,1))==4 and
      sol.dot(v(-2,1,0))==sol.dot(v(-1,0,1))==0)
A=M([[1,1],[1,0],[0,1]])
check("e3.5","(2/3,1/3,1/3)",A*(A.T*A).inv()*A.T*v(1,0,0)==v(2,1,1)/3)
f=x*x+2*a*x*y+2*y*y+4*y*z+5*z*z
check("e3.6","√(6/5)",same(f,(x+a*y)**2+5*(z+2*y/5)**2+(R(6,5)-a*a)*y*y)
      and same(f.subs({x:-a,z:-R(2,5),y:1}),R(6,5)-a*a),"−2/5")
check("e4.1","4",(2*diag(2,1,1).inv()).det()==4)
check("e4.2","2",len(M([[1,0,0,0],[0,1,0,0]]).nullspace())==2)
P=M([[1,1,0],[0,1,1],[1,2,1]])
check("e4.3","(2−t,t,4−t)",P.row_join(v(2,4,7)).rank()>P.rank()
      and valid(P,v(2-t,t,4-t),v(2,4,6)))
check("e4.4","不能对角化",not M([[2,1,0],[0,2,0],[0,0,3]]).is_diagonalizable())
check("e4.5","diag(2,−2)",Q.T*M([[0,2],[2,0]])*Q==diag(2,-2))
P=M([[1,1],[1,-1]])
T=M([[1,0],[1,1]])
D=P.inv()*T*P
check("e4.6","[[3/2,1/2],[−1/2,1/2]]",D==M([[3,1],[-1,1]])/2
      and P*D*v(3,1)/2==T*v(2,1)==v(2,3),"2+3x")

require(set(items) == checked, f"unchecked {set(items)-checked}")
require(lesson_ids == examples, f"examples {lesson_ids-examples}")
choices = sum("options" in q for q in items.values())
print(f"linear-algebra: {len(examples)} examples, {len(checked)} tasks "
      f"({choices} choices + {len(checked)-choices} rubric), 4 x 100 points")
