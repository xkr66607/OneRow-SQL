"""Use a fresh AVD test account. Only --one-deepseek enables the strictly scoped provider probe."""
import re,sys,subprocess
from studio_service import studio
if len(sys.argv) not in (2,3) or not re.fullmatch(r"emulator-\d+",sys.argv[1]):
    raise SystemExit("Expected isolated emulator serial")
mode="fixture"
if len(sys.argv)==3:
    assert sys.argv[2]=="--one-deepseek"
    mode="one-deepseek"

def adb(*args):
    r=subprocess.run(["adb","-s",sys.argv[1],*args],capture_output=True,timeout=160)
    if r.returncode:raise RuntimeError("Android test unavailable")
    return r.stdout.decode('utf8',errors='replace')

assert adb("shell","getprop","ro.kernel.qemu").strip()=="1"
with studio("http://127.0.0.1:4173",model=mode) as (base,enroll):
    port=base.rsplit(":",1)[1]
    target="tcp:"+port
    assert target not in adb("reverse","--list")
    adb("reverse","--no-rebind",target,target)
    try:
        s=adb("shell","am","instrument","-w","-r","-e","teamTestPort",port,"-e","teamTestEnroll",enroll,
            "-e","class","cn.shiwen.study.AppliedFlows#teamModelUsesAnEphemeralAccountAndNoSavedToken",
            "cn.shiwen.study.debug.test/androidx.test.runner.AndroidJUnitRunner")
        if "STATUS_CODE: -" in s or "OK (1 test)" not in s:
            for l in s.splitlines():
                if "AppliedFlows.kt:" in l or "Failures:" in l or "stack=" in l:
                    print(re.sub(r"[A-Za-z0-9_-]{32,}","[hidden]",l)[:165])
            raise SystemExit(1)
        print("PASS",mode,"native account, no model key, cancel then send, citations, logout")
    finally:
        adb("reverse","--remove",target)
