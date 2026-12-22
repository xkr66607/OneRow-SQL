"""Run one emulator-only Android UI test via the isolated loopback gateway."""
import os
import re
import subprocess
import sys

from step_flow import gateway

if len(sys.argv) != 2 or not re.fullmatch("emulator-[0-9]+", sys.argv[1]):
    raise SystemExit("Pass the serial of an isolated Android emulator")


def adb(*args):
    reply = subprocess.run(
        ["adb", "-s", sys.argv[1], *args], capture_output=True, text=True, encoding="utf-8",
        errors="replace", timeout=180,
    )
    if reply.returncode:
        raise RuntimeError("adb command failed")
    return reply.stdout


with gateway() as (port, code, live):
    target = "tcp:" + port
    if target in adb("reverse", "--list"):
        raise RuntimeError("Test port is already in use")
    adb("reverse", "--no-rebind", target, target)
    try:
        result = adb(
            "shell", "am", "instrument", "-w", "-r",
            "-e", "stepPort", port, "-e", "stepCode", code,
            "-e", "liveStep", "true" if live else "false",
            "-e", "memoryStyle", "true" if not live and os.getenv("SHIWEN_TEST_STYLE")=="contrast" else "false",
            "-e", "class", "cn.shiwen.study.AppliedFlows#onePrivateAttemptWithLocalGateway",
            "cn.shiwen.study.debug.test/androidx.test.runner.AndroidJUnitRunner",
        )
        if "OK (1 test)" not in result or "STATUS_CODE: -" in result:
            for line in result.replace(code, "[hidden]").splitlines():
                if any(s in line for s in ("STATUS_CODE", "stack=", "Error", "Exception", "AppliedFlows.kt", "Failures:", "runner=")):
                    print(line[:220])
            raise SystemExit(1)
        print("PASS Android step with " + ("local Ollama" if live else "mocked provider"))
    finally:
        adb("reverse", "--remove", target)
