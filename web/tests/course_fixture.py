"""Transfer only synthetic test files via an isolated local test APK."""

import base64
import re
import subprocess


def android(data, device, compare=False):
    assert re.fullmatch(r"emulator-\d{4,5}", device)
    assert len(data) < 4000
    case = (
        "cn.shiwen.study.CourseComparison#sameQuestionTwoDevicesNotesAreOptionalPerLesson"
        if compare
        else "cn.shiwen.study.CampusFlows#handoffResumesAWebDraftAndReturnsTwoVerifiedRows"
    )
    run = subprocess.run(
        [
            "adb",
            "-s",
            device,
            "shell",
            "am",
            "instrument",
            "-w",
            "-r",
            "-e",
            "class",
            case,
            "-e",
            "courseFixture",
            base64.b64encode(data).decode("ascii"),
            "cn.shiwen.study.debug.test/androidx.test.runner.AndroidJUnitRunner",
        ],
        capture_output=True,
        check=True,
        timeout=180,
    )
    log = run.stdout.decode("utf-8", errors="replace")
    assert "OK (1 test)" in log and "INSTRUMENTATION_STATUS_CODE: -" not in log, (
        "\n".join(
            l[:200]
            for l in log.splitlines()
            if "stack=" in l or ".kt:" in l and "cn.shiwen." in l
        )[:800]
    )
    found = re.search(r"courseReply=([A-Za-z0-9+/=]+)", log)
    assert found
    return base64.b64decode(found[1], validate=True)
