// Geometric cross-checks for the self-authored practice sets. No CAD installation required.
import assert from 'node:assert/strict'
import {readFileSync} from 'node:fs'

const course = JSON.parse(readFileSync(new URL('../curriculum/drawing.json', import.meta.url), 'utf8'))
const chapter = n => course.chapters[n - 1]
const paper = (n, q) => course.exams[n - 1].tasks[q - 1]
const length = (a,b) => Math.hypot(...a.map((x,i) => x - b[i]))
const near = (x,y) => assert(Math.abs(x - y) < 1e-8, x + ' != ' + y)
const result = (task, values) => values.forEach(v => assert(task.explain.includes(String(v)), task.question))
const sum = a => a.reduce((total,x) => total + x,0)
function iso([x,y,z]){
  return [(x-y)*Math.cos(Math.PI/6), z - (x+y)*Math.sin(Math.PI/6)]
}
function occupied([nx,ny,nz], keep) {
  let cells = 0
  for(let x=0;x<nx;x++) for(let y=0;y<ny;y++) for(let z=0;z<nz;z++)
    if(keep(x+.5,y+.5,z+.5)) cells++
  return cells
}
function triangleArea([a,b,c]) {
  // Independent of the orientation of a three-dimensional triangle.
  const edges = [length(a,b),length(b,c),length(c,a)]
  const p = sum(edges) / 2
  return Math.sqrt(p * edges.reduce((prod,x) => prod * (p-x),1))
}

const two = [[0,2,0],[6,2,0],[0,10,0]]
near(triangleArea(two),24)
near(triangleArea(two.map(([x,,z])=>[x,z])),0)
result(chapter(2).challenge,[24])
const body = occupied([60,36,22],(x,y,z) => z < 8 || (x>10 && x<50 && y<24))
assert.equal(body,30720)
result(chapter(4).challenge,[body, 4 * 4 * 22 + 'π'])
const tray = occupied([48,24,16],(x,y,z) => z < 8 || x < 16 || x > 32)
assert.equal(tray,15360)
result(chapter(5).challenge,[tray])
const desk = occupied([120,80,50], (x,y,z) =>
    x<3 || x>117 || y<3 || y>77 || z<4 || (x>58 && x<62))
assert.equal(desk,105560)
result(chapter(7).challenge,[desk])

// A. Tangency, depth, an inclined cut and a frustum.
const pair = [[(84-60)/2,18],[(84+60)/2,18]]
near(length(...pair),60)
result(paper(1,1),[pair[0][0],pair[1][0],'42×18'])
const ab = [[4,3,2],[16,8,2]]
near(length(...ab),13)
const halfway = ab[0].map((x,i) => (x+ab[1][i])/2)
near(length(halfway,[10,halfway[1],4]),2)
result(paper(1,2),[13,halfway[1],'相距 2'])
const cut = [[9,0,0],[0,9,0],[0,0,9]]
near(triangleArea(cut),81*Math.sqrt(3)/2)
for (let i=0;i<3;i++) near(length(cut[i],cut[(i+1)%3]),9*Math.sqrt(2))
result(paper(1,3),['9√2'])
const topRadius = 18-(18/30)*20
near(topRadius,6)
result(paper(1,4),['顶 '+2*topRadius])

// B. Count cells for the through-slot. Exercise all signs on the intersecting cylinders.
const slot = occupied([72,40,18], (x,y,z) => x<18 || x>36 || z<12)
assert.equal(slot,47520)
result(paper(2,1),[slot])
for (const y of [0,6,-6,Math.sqrt(20),-Math.sqrt(20)]) {
  for (const sx of [-1,1]) for (const sz of [-1,1]) {
    const x=sx*Math.sqrt(100-y*y), z=sz*Math.sqrt(36-y*y)
    near(x*x+y*y,100)
    near(y*y+z*z,36)
    near(x*x-z*z,64)
  }
}
result(paper(2,2),['x²−z²=64'])
near(iso([24,12,6])[0],6*Math.sqrt(3))
near(iso([24,12,6])[1],-12)
result(paper(2,3),['6√3','−12'])
result(paper(2,4),[(42-24)/2,'壁厚 5'])

// C. Independent checks for inward offset, repeated holes, divided box, incline.
near(length([8,8],[8,3]),5)
result(paper(3,1),['94×44','(8,3)'])
const edge = (x,y,r) => Math.min(x,y,96-x,56-y)-r
const holes = [24,48,72].flatMap(x => [15,41].map(y => [x,y]))
assert.equal(Math.min(...holes.map(([x,y])=>edge(x,y,4))),11)
assert.equal(edge(...holes[0],6),9)
result(paper(3,2),[11,'变 9',14])
const box = occupied([90,66,32],(x,y,z)=>z<3 || x<3 || x>87 || y<3 || y>63 || (x>43 && x<47))
assert.equal(box,50880)
result(paper(3,3),[box,4*60*29])
near(length([0,0,0],[48,0,36]),60)
result(paper(3,4),['=60'])
console.log('制图 3 份考核的 12 题及 4 个章任务关键几何量核对通过。未验证 CAD 文件、图线或视图排版。')
