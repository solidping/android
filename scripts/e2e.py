#!/usr/bin/env python3
"""End-to-end test: the debug APK on an emulator, against a SolidPing server in test mode.

The app connects to the server, signs in through the web page, registers for alerts, receives a real
push over Google's push service, and draws its widgets from the session of the web page.

Needs a booted emulator on adb and a server on localhost:4000 (SP_RUNMODE=test).
Usage: scripts/e2e.py app-debug.apk        Writes screenshots/ and screenshots/logcat.txt.
OUTDATED_WEBVIEW=1 checks instead what the app says on a phone whose web view is too old.
"""
import json
import os
import re
import subprocess
import sys
import time
import urllib.request
import xml.etree.ElementTree as ET

API = os.environ.get("SOLIDPING_TEST_URL", "http://localhost:4000")
# What the emulator sees as the host's loopback.
APP_SERVER = os.environ.get("APP_SERVER_URL", "http://10.0.2.2:4000")
PACKAGE = "io.solidping.app"
OUT = "screenshots"


def adb(*args, check=True, timeout=120):
    done = subprocess.run(["adb", *args], capture_output=True, timeout=timeout)
    if check and done.returncode:
        raise SystemExit(f"adb {' '.join(args)}: {done.stderr.decode()}{done.stdout.decode()}")
    return done.stdout


def sh(command, check=True):
    return adb("shell", command, check=check).decode(errors="replace")


def log(text):
    print("==", text, flush=True)


def screenshot(name):
    with open(f"{OUT}/{name}.png", "wb") as file:
        file.write(adb("exec-out", "screencap", "-p"))


def nodes():
    """The elements on screen. The dump fails while the screen moves: the callers poll."""
    sh("rm -f /sdcard/ui.xml; uiautomator dump /sdcard/ui.xml", check=False)
    try:
        return list(ET.fromstring(adb("exec-out", "cat", "/sdcard/ui.xml", check=False)).iter("node"))
    except ET.ParseError:
        return []


def find(pattern, attrs=("text", "content-desc", "resource-id")):
    regex = re.compile(pattern, re.IGNORECASE)
    return next((n for n in nodes() if any(regex.search(n.get(a, "")) for a in attrs)), None)


def wait(pattern, seconds=60, **kwargs):
    end = time.time() + seconds
    while time.time() < end:
        node = find(pattern, **kwargs)
        if node is not None:
            return node
        time.sleep(1)
    screenshot("failure")
    seen = sorted({n.get("text") or n.get("content-desc") for n in nodes()} - {"", None})
    raise SystemExit(f"FAIL: nothing on screen matches {pattern!r}. On screen: {seen}")


def tap(pattern, seconds=60, **kwargs):
    node = wait(pattern, seconds, **kwargs)
    left, top, right, bottom = map(int, re.findall(r"\d+", node.get("bounds")))
    sh(f"input tap {(left + right) // 2} {(top + bottom) // 2}")


def type_into(node_pattern, text):
    tap(node_pattern)
    time.sleep(1)
    sh("input keyevent KEYCODE_MOVE_END")
    sh("input keyevent " + " ".join(["KEYCODE_DEL"] * 40))
    sh(f"input text '{text}'")


def api(method, path, body=None, token=None):
    request = urllib.request.Request(
        API + path,
        method=method,
        data=None if body is None else json.dumps(body).encode(),
        headers={"Content-Type": "application/json", **({"Authorization": f"Bearer {token}"} if token else {})},
    )
    with urllib.request.urlopen(request, timeout=30) as answer:
        text = answer.read()
    return json.loads(text) if text else {}


def check_no_crash():
    crash = adb("logcat", "-d", "-b", "crash", check=False).decode(errors="replace")
    if PACKAGE in crash:
        raise SystemExit(f"FAIL: the app crashed\n{crash}")


def main(apk):
    os.makedirs(OUT, exist_ok=True)
    token = api("POST", "/api/v1/auth/login", {"org": "test", "email": "test@test.com", "password": "test"})["accessToken"]

    log("install")
    for attempt in range(3):
        if b"Success" in adb("install", "-r", apk, check=False, timeout=180):
            break
        time.sleep(10)
    else:
        raise SystemExit("FAIL: install")
    sh(f"pm clear {PACKAGE}")
    adb("logcat", "-c", check=False)

    log("first run: choose the server")
    sh(f"am start -W -n {PACKAGE}/.MainActivity")
    # The emulator images keep the web view of their time; phones update theirs from Google Play.
    if os.environ.get("OUTDATED_WEBVIEW"):
        wait("Update the web view of this phone")
        screenshot("1-outdated-web-view")
        check_no_crash()
        return
    wait("Connect to SolidPing")
    screenshot("1-first-run")
    type_into(":id/server$", APP_SERVER)
    sh("input keyevent KEYCODE_BACK")
    tap("^Connect$", attrs=("text",))

    log("sign in through the web page")
    wait("^(email|.*e-mail.*|.*email.*)$", 120)
    screenshot("2-sign-in")
    type_into("^email$", "test@test.com")
    sh("input keyevent KEYCODE_BACK")
    type_into("^password$", "test")
    sh("input keyevent KEYCODE_ENTER")

    tap("Test Organization", 120)

    log("the native side follows: it offers the alerts")
    wait("Set up alerts", 120)
    time.sleep(8)
    screenshot("3-dashboard")

    log("turn the alerts on")
    sh(f"pm grant {PACKAGE} android.permission.POST_NOTIFICATIONS", check=False)
    tap("Set up alerts")
    tap("^Turn on alerts$")
    wait("Alerts are on for test", 120)
    screenshot("4-alerts-on")
    routes = api("GET", "/api/v1/orgs/test/users/me/notification-routes", token=token)["data"]
    pushes = [r for r in routes if r["contact"]["type"] == "webpush"]
    if len(pushes) != 1:
        raise SystemExit(f"FAIL: expected one webpush contact, got {routes}")

    log("receive a real push")
    tap("Send a test alert")
    end = time.time() + 90
    while time.time() < end and f"pkg={PACKAGE}" not in sh("dumpsys notification --noredact | grep NotificationRecord", check=False):
        time.sleep(2)
    record = sh("dumpsys notification --noredact", check=False)
    if f"pkg={PACKAGE}" not in record:
        screenshot("failure")
        raise SystemExit("FAIL: the test push did not arrive")
    sh("cmd statusbar expand-notifications")
    time.sleep(3)
    screenshot("5-notification")
    sh("cmd statusbar collapse")

    log("allow the critical alerts in Do Not Disturb")
    sh(f"cmd notification allow_dnd {PACKAGE}")
    sh("input keyevent KEYCODE_HOME")
    time.sleep(2)
    sh(f"am start -W -n {PACKAGE}/.SettingsActivity")
    wait("Outages ring through Do Not Disturb")
    screenshot("6-do-not-disturb")

    log("widgets")
    for button, name in (("Add the status widget", "status"), ("Add the incidents widget", "incidents")):
        if find(button) is None:
            sh("input swipe 500 1600 500 500 300")
        tap(button)
        tap("^(Add automatically|Add to home screen)$")
        time.sleep(3)
    sh("input keyevent KEYCODE_HOME")
    wait(r"^\d+ up · ", 90, attrs=("text",))
    time.sleep(3)
    screenshot("7-widgets")

    check_no_crash()
    log("all passed")


if __name__ == "__main__":
    try:
        main(sys.argv[1])
    finally:
        with open(f"{OUT}/logcat.txt", "wb") as out:
            out.write(adb("logcat", "-d", check=False))
