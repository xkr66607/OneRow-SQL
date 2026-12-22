// Compile only these fixed examples, never code supplied by a downloaded course.
import assert from 'node:assert/strict'
import { spawnSync } from 'node:child_process'
import { mkdirSync, mkdtempSync, writeFileSync, readdirSync, readFileSync, realpathSync, unlinkSync, rmdirSync } from 'node:fs'
import { resolve, dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'

const source = {
  "1.1": "#include <stdio.h>\nint main(void) {\n    puts(\"ready\");\n    return 0;\n}",
  "2.1": "int x=4, y=x;\nx=x+1;\ny=2*x+y;",
  "2.2": "#include <stdio.h>\nint main(void) {\n    int a,b;\n    if (scanf(\"%d%d\",&a,&b)!=2) return 1;\n    if (a<0 || b<0 || a>1000 || b>1000) return 2;\n    printf(\"%d\\n\",a+b);\n    return 0;\n}",
  "3.1": "double p=5/2;\ndouble q=5/2.0;",
  "4.2": "int fee=0;\nswitch(level) {\n    case 1: fee=10; break;\n    case 2: fee=20; break;\n    default: fee=-1;\n}",
  "5.1": "long sum=0;\nfor(int i=0;i<n;i++) sum+=i+1;",
  "5.2": "int x,count=0;\nwhile(scanf(\"%d\",&x)==1){\n    if(x==-1) break;\n    if(x<0) continue;\n    if(x<=100) count++;\n}",
  "6.1": "FILE *fp=fopen(\"practice.log\",\"a\");\nif(fp==NULL) return 1;\nint ok=fputs(\"checked\\n\",fp)!=EOF;\nif(fclose(fp)==EOF) ok=0;\nreturn ok?0:2;",
  "6.2": "int x,rc; long sum=0;\nwhile((rc=fscanf(fp,\"%d\",&x))==1) sum+=x;",
  "7.1": "int next(int n);\nint next(int n){ return n+1; }",
  "7.3": "long total(int n){\n    if(n==0) return 0;\n    return n+total(n-1);\n}",
  "8.1": "void swap(int *a,int *b){\n    int t=*a;\n    *a=*b;\n    *b=t;\n}",
  "8.2": "int countCalls(void){\n    static int n=0;\n    return ++n;\n}",
  "9.1": "int a[10]={7,0,5}; int n=3;\nlong sum=0;\nfor(int i=0;i<n;i++) sum+=a[i];",
  "10.1": "char s[8]=\"lab\";\nchar t[]=\"42\";",
  "11.1": "struct Row { char id[8]; int score; };\nstruct Row a={\"007\",72};\nstruct Row b=a;\nstruct Row *p=&a;\np->score=90;"
}
const course = JSON.parse(readFileSync(new URL('../curriculum/programming.json',import.meta.url),'utf8'))
const lessons = course.chapters.flatMap(ch => ch.lessons)
for (const [id,code] of Object.entries(source)) {
  const example = lessons.find(l => l.id === id)?.example
  assert(example?.split('\n').length, '找不到小节 ' + id)
  assert(('\n' + example + '\n').includes('\n' + code + '\n'), '示例源码与固定测试不同，请先复核 ' + id)
}
const root = realpathSync(dirname(fileURLToPath(new URL('../curriculum/programming.json', import.meta.url))))
const scratch = resolve(root, '../work')
mkdirSync(scratch, {recursive:true})
assert.equal(realpathSync(scratch), scratch)
const out = mkdtempSync(join(scratch,'check-c17-'))
assert.equal(realpathSync(out), out)
const target = process.platform==='win32'?'sample.exe':'sample'
const program = join(out,target)
const log = join(out,'practice.log')
let checks = 0
const cc = process.argv[2] ?? 'gcc'
function compile(src) {
  writeFileSync(join(out,'fixture.c'),src+'\n')
  const args = ['-std=c17','-save-temps=obj','-Wall','-Wextra','-Werror','-pedantic','fixture.c','-o',target]
  const run = spawnSync(cc,args,{encoding:'utf8',cwd:out,env:{...process.env,TMP:'.',TEMP:'.',TMPDIR:'.'},timeout:30000})
  if (run.error) throw run.error
  assert.equal(run.status,0,run.stderr)
}
function test(input='',status=0,stdout='') {
  const run=spawnSync(program,[],{input,encoding:'utf8',cwd:out,timeout:5000})
  if (run.error) throw run.error
  assert.equal(run.status,status,run.stderr)
  assert.equal(run.stdout.replaceAll('\r\n','\n'),stdout)
  checks++
}
try {
  compile(source['1.1'])
  test('',0,'ready\n')
  compile(source['2.2'])
  test('7 5\n',0,'12\n')
  test('7\n',1)
  test('7 x\n',1)
  test('-1 0\n',2)
  test('0 1001\n',2)
  test('1000 1000\n',0,'2000\n')
  compile('#include <stdio.h>\nint main(void){\n' + source['6.1'] + '\n}')
  test()
  test()
  assert.equal(readFileSync(log,'utf8').replaceAll('\r\n','\n'),'checked\nchecked\n')
  compile(`#include <assert.h>
#include <stdio.h>
#include <string.h>
${source['7.1']}
${source['7.3']}
${source['8.1']}
${source['8.2']}
int main(void){
  { ${source['2.1']}
    assert(x==5 && y==14); }
  { ${source['3.1']}
    assert(p==2.0 && q==2.5); }
  { int level=1;
    ${source['4.2']}
    assert(fee==10); }
  { int n=3;
    ${source['5.1']}
    assert(sum==6); }
  { ${source['5.2']}
    assert(count==2); }
  { FILE *fp=fopen("practice.log","w+");
    assert(fp);
    assert(fputs("3 8 x",fp)!=EOF);
    rewind(fp);
    ${source['6.2']}
    assert(rc==0 && sum==11);
    assert(fclose(fp)==0); }
  { int n=4; next(n); assert(n==4); n=next(n); assert(n==5);
    assert(total(3)==6); }
  { int x=3,y=8; swap(&x,&y); assert(x==8 && y==3);
    assert(countCalls()==1); assert(countCalls()==2); }
  { ${source['9.1']}
    assert(sum==12 && (double)sum/n==4); }
  { ${source['10.1']}
    assert(strlen(s)+strlen(t)+1<=sizeof s);
    strcat(s,t); assert(strcmp(s,"lab42")==0 && sizeof s==8); }
  { ${source['11.1']}
    assert(a.score==90 && b.score==72 && strcmp(b.id,"007")==0); }
  return 0;
}`)
  test('0 -4 90 -1 70\n')
  console.log('C17 固定示例 '+Object.keys(source).length+' 段，'+checks+' 次运行与结果检查通过。')
} finally {
  // Only remove known names in this run's freshly created directory.
  for (const name of readdirSync(out)) {
    assert(/^(sample(\.exe)?|practice\.log|(?:sample-)?fixture\.[cios])$/.test(name),name)
    const file=join(out,name)
    assert.equal(realpathSync(file), file)
    unlinkSync(file)
  }
  assert.equal(realpathSync(out), out)
  rmdirSync(out)
}
