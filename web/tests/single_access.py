"""Real on-disk loopback enrollment with three new browser profiles. No team .env."""
import os
from pathlib import Path
import subprocess
import tempfile
from urllib.parse import urlsplit
from playwright.sync_api import expect
from web_harness import scenario, checkpoint
from studio_service import StudioUser

root=Path(__file__).resolve().parents[2]
scratch=root/"work"/"studio-test"
scratch.mkdir(exist_ok=True,parents=True)
store=Path(tempfile.mkdtemp(prefix="access-",dir=scratch))
assert store.resolve().parent==scratch
node="""
import {createStudio} from './server/studio/rpc.mjs'
import {issueEnrollment,database} from './server/studio/records.mjs'
import {randomBytes} from 'node:crypto'
const key=randomBytes(32)
const location=process.env.TEST_DB
const srv=createStudio({location,key,webOrigin:process.env.TEST_ORIGIN})
const admin=database(location,key)
const first=issueEnrollment(admin)
const second=issueEnrollment(admin)
admin.close()
srv.listen(0,'127.0.0.1',()=>console.log([srv.address().port,first.code,second.code].join(' ')))
process.stdin.resume()
process.stdin.on('end',()=>{srv.close();srv.closeAllConnections()})
"""
with scenario("single-access") as app:
    app.redact=True
    u=urlsplit(app.base)
    assert u.hostname in {"127.0.0.1","localhost"} and u.scheme=="http"
    with subprocess.Popen(
        ["node","--input-type=module","-e",node],cwd=root,stdin=subprocess.PIPE,stdout=subprocess.PIPE,text=True,
        env={**os.environ,"TEST_DB":str(store/"study.sqlite"),"TEST_ORIGIN":u.scheme+"://"+u.netloc},
    ) as srv:
        try:
            port,first,second=srv.stdout.readline().strip().split()
            url="http://127.0.0.1:"+str(int(port))
            user=StudioUser(app,url,first)
            a=user.client("sprout27","幼苗","平板")
            app.see("独立账号库")
            assert first not in a.url
            checkpoint("File-backed service registered one learner with an individual enrollment pass")
            ctx=app.browser.new_context(viewport={"width":360,"height":844},has_touch=True)
            app.page=b=app.newtab(ctx)
            app.goto("studio")
            hit,field,see=app.hit,app.field,app.see
            hit("注册")
            field("共读服务地址").fill(url)
            field("服务注册口令").fill(first)
            field("个人账号").fill("tulip90")
            field("组内称呼").fill("郁金香")
            field("独立密码").fill(user.phrase)
            field("共读服务地址").fill(url+"/")
            assert field("服务注册口令").input_value()=="" and field("独立密码").input_value()==""
            field("共读服务地址").fill(url+"/#/studio")
            field("服务注册口令").fill(first)
            field("独立密码").fill(user.phrase)
            b.get_by_role("checkbox").last.check()
            hit("创建个人账号")
            see("请核对服务地址和单次注册口令")
            expect(app.btn("创建个人账号")).to_be_visible()
            field("服务注册口令").fill(second)
            hit("创建个人账号")
            see("郁金香 · ")
            assert first not in b.url and second not in b.url
            checkpoint("Changing address cleared credentials. Reuse denied, new pass accepted on same screen")
            app.page=user.client("sprout27","幼苗","电脑",reg=False)
            see("共读与限时题面")
            checkpoint("A new browser can log in without reusing a pass")
        finally:
            srv.stdin.close()
            try:
                srv.wait(12)
            except subprocess.TimeoutExpired:
                srv.terminate()
                srv.wait(5)
                raise
