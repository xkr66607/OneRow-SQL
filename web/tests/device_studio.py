"""Run the native account or room scenario with only an ephemeral local service."""
import re
import subprocess
import sys

from studio_service import studio


def run(name, prefix, message, *, expected_tests=1):
    if len(sys.argv) != 2 or not re.fullmatch(r"emulator-\d+", sys.argv[1]):
        raise SystemExit("Supply the isolated Android emulator serial")


    def device(*args):
        r = subprocess.run(["adb", "-s", sys.argv[1], *args], capture_output=True, timeout=260)
        if r.returncode:
            raise RuntimeError("Android test unavailable")
        return r.stdout.decode("utf8", errors="replace")


    if device("shell", "getprop", "ro.kernel.qemu").strip() != "1":
        raise SystemExit("Only use an isolated emulator")

    with studio("http://127.0.0.1:4173") as (base, enroll):
        port = base.rsplit(":", 1)[1]
        target = "tcp:" + port
        if target in device("reverse", "--list"):
            raise RuntimeError("The allocated port is already mapped")
        device("reverse", "--no-rebind", target, target)
        try:
            out = device("shell", "am", "instrument", "-w", "-r",
                         "-e", prefix + "Port", port, "-e", prefix + "Join", enroll,
                         "-e", "class", "cn.shiwen.study." + name,
                         "cn.shiwen.study.debug.test/androidx.test.runner.AndroidJUnitRunner")
            summary = re.search(r"(?m)^OK \((\d+) tests?\)\s*$", out)
            passed = int(summary[1]) if summary else 0
            if "STATUS_CODE: -" in out or passed != expected_tests:
                print(f"Expected {expected_tests} passed, reported {passed}. Negative status in output: {'STATUS_CODE: -' in out}")
                for line in out.splitlines():
                    if any(s in line for s in (name + ".kt:", "Failures:", "stack=", "Caused by:",
                                                 "AssertionError:", "DisciplineDesk.kt:", "StudioProblem")):
                        print(re.sub(r"[A-Za-z0-9_-]{32,}", "[hidden]", line)[:190])
                raise SystemExit(1)
            print(f"PASS Android {message} ({passed} tests)")
        finally:
            device("reverse", "--remove", target)
