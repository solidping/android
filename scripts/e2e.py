#!/usr/bin/env python3
"""End-to-end test: the debug APK on an emulator, against a SolidPing server in test mode.

The app connects to the server, signs in through the web page, registers for alerts, receives a real
push over Google's push service, draws its widgets from the session of the web page, rings through Do Not
Disturb for an outage, acknowledges it, and signs in again through a provider in the browser.

Needs a booted emulator on adb and a server on localhost:4000 (SP_RUNMODE=test) that signs in with scripts/oidc.py.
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


def dismiss_other_crash():
    """Closes the crash dialog of another app of the emulator image. Ours fails in check_no_crash."""
    seen = nodes()
    crash = next((n for n in seen if re.search(r" (has stopped|keeps stopping|isn't responding)$", n.get("text", ""))), None)
    close = next((n for n in seen if n.get("text") == "Close app"), None)
    if crash is None or close is None or crash.get("text").startswith("SolidPing"):
        return
    log(f"closing a dialog of the emulator: {crash.get('text')}")
    press(close)


def wait(pattern, seconds=60, **kwargs):
    end = time.time() + seconds
    while time.time() < end:
        node = find(pattern, **kwargs)
        if node is not None:
            return node
        dismiss_other_crash()
        time.sleep(1)
    screenshot("failure")
    seen = sorted({n.get("text") or n.get("content-desc") for n in nodes()} - {"", None})
    raise SystemExit(f"FAIL: nothing on screen matches {pattern!r}. On screen: {seen}")


def tap(pattern, seconds=60, **kwargs):
    press(wait(pattern, seconds, **kwargs))


def scroll_to(pattern, seconds=60):
    """Scrolls down until the element shows: a busy emulator can drop a swipe."""
    end = time.time() + seconds
    while find(pattern) is None and time.time() < end:
        dismiss_other_crash()
        sh("input swipe 500 1600 500 500 300")
        time.sleep(1)


def press(node):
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


def shrink_status_widget():
    """Resizes the status widget to its smallest width with the handles of the launcher."""
    widget = wait("^SolidPing status$", attrs=("content-desc",))
    left, top, right, bottom = map(int, re.findall(r"\d+", widget.get("bounds")))
    x, y = (left + right) // 2, (top + bottom) // 2
    sh(f"input swipe {x} {y} {x} {y} 1500")
    time.sleep(2)
    sh(f"input swipe {right} {y} {left + (right - left) // 4} {y} 1000")
    time.sleep(2)
    sh("input keyevent KEYCODE_HOME")
    # Only the small layout describes itself this way: the row has the same words as texts.
    wait("^(All up|\\d+ down|\\d+ degraded)$", 30, attrs=("content-desc",))
    screenshot("7-widgets-one-cell")


def connect():
    """The first run: chooses the server."""
    sh(f"am start -W -n {PACKAGE}/.MainActivity")
    wait("Connect to SolidPing")
    screenshot("1-first-run")
    type_into(":id/server$", APP_SERVER)
    sh("input keyevent KEYCODE_BACK")
    tap("^Connect$", attrs=("text",))


def outage(token, user):
    """Breaks a check whose escalation policy pages the user at once."""
    policy = api("POST", "/api/v1/orgs/test/escalation-policies", {
        "name": "Phone", "steps": [{"delaySeconds": 0, "targets": [{"type": "user", "targetUid": user}]}],
    }, token)
    return api("POST", "/api/v1/orgs/test/checks", {
        "type": "tcp", "name": "Checkout", "slug": "checkout", "period": "00:00:10",
        "confirmationPeriodSeconds": 0, "config": {"host": "localhost", "port": 1},
        "escalationPolicyUid": policy["uid"],
    }, token)["uid"]


def notification(channel):
    """The posted notification of the app on this channel, as Android describes it."""
    records = sh("dumpsys notification --noredact", check=False).split("NotificationRecord(")
    return next((r for r in records if f"pkg={PACKAGE} " in r and re.search(rf"channel={channel}\b", r)), None)


def posted():
    """Whether the app has a notification on the phone."""
    return f"pkg={PACKAGE}" in sh("dumpsys notification --noredact | grep NotificationRecord", check=False)


def critical_alert(token, user):
    sh("cmd notification set_dnd priority")
    # The test alert used the same channel.
    sh("cmd statusbar expand-notifications")
    tap("^Clear all$", 20)
    sh("cmd statusbar collapse")
    check = outage(token, user)
    end = time.time() + 120
    while (record := notification("critical")) is None:
        if time.time() > end:
            screenshot("failure")
            raise SystemExit("FAIL: the outage did not reach the phone on the critical channel")
        time.sleep(2)
    if "mIntercept=false" not in record:
        raise SystemExit(f"FAIL: Do Not Disturb silenced the outage\n{record[:3000]}")

    sh("cmd statusbar expand-notifications")
    if find("^Acknowledge$") is None:
        tap("^Expand$", 20)
    wait("^Acknowledge$", 20)
    screenshot("9-outage")
    tap("^Acknowledge$")
    end = time.time() + 60
    path = f"/api/v1/orgs/test/incidents?checkUid={check}"
    while not any(i.get("acknowledgedAt") for i in api("GET", path, token=token)["data"]):
        if time.time() > end:
            screenshot("failure")
            raise SystemExit("FAIL: the Acknowledge button did not acknowledge the incident")
        time.sleep(2)
    screenshot("9-outage-acknowledged")
    sh("cmd statusbar collapse")
    sh("cmd notification set_dnd off")


def status_text(pattern, seconds=60):
    """Waits for the status notification to show this text under its title."""
    end = time.time() + seconds
    while True:
        record = notification("status") or ""
        text = re.search(r"android\.text=String \((.*)\)", record)
        if text and re.search(pattern, text.group(1)):
            return
        if time.time() > end:
            screenshot("failure")
            raise SystemExit(f"FAIL: no status notification with {pattern!r}\n{record[:3000]}")
        time.sleep(2)


def lock_screen(name):
    """Takes a picture of the lock screen, which must show the status."""
    # The power button locks at once; any other way to sleep leaves a few seconds without a lock.
    sh("locksettings set-disabled false", check=False)
    sh("input keyevent KEYCODE_POWER")
    time.sleep(3)
    sh("input keyevent KEYCODE_WAKEUP")
    wait(r"^\d+ down$", 30, attrs=("text",))
    if not re.search(r"(mDreamingLockscreen|isKeyguardShowing|showing)=true", sh("dumpsys window", check=False)):
        raise SystemExit("FAIL: the phone is not locked")
    screenshot(name)
    sh("wm dismiss-keyguard")
    time.sleep(2)


def status_notification():
    sh(f"am start -W -n {PACKAGE}/.SettingsActivity")
    if notification("status"):
        raise SystemExit("FAIL: the status notification shows before it is turned on")
    scroll_to("^Always show the status$")
    tap("^Always show the status$")
    status_text(r"Check\b")
    wait("^Show the names of failing checks$")
    screenshot("8-status-settings")
    lock_screen("8-status-lock-screen")
    tap("^Show the names of failing checks$")
    status_text(r"^\d+ up$")
    lock_screen("8-status-lock-screen-no-names")
    tap("^Always show the status$")
    time.sleep(3)
    if notification("status"):
        raise SystemExit("FAIL: the status notification stays once turned off")
    sh("input keyevent KEYCODE_HOME")
    time.sleep(2)


def provider_sign_in(token):
    # The sign-in page of the dashboard's root is that of the organization "default".
    api("POST", "/api/v1/orgs", {"name": "Default", "slug": "default"}, token)
    # Chrome's welcome screens would stand between the app and the provider.
    sh("echo 'chrome --disable-fre --no-first-run --no-default-browser-check' > /data/local/tmp/chrome-command-line")
    sh("am set-debug-app --persistent com.android.chrome")
    sh(f"pm clear {PACKAGE}")
    connect()
    tap("Acme SSO", 120)
    # The provider approves at once; the server then asks before the app gets the session.
    wait("Sign in to the SolidPing app on this phone as test@test.com", 120)
    screenshot("10-confirm-in-the-browser")
    tap("^Continue$")
    # Offered by the app itself, once it holds a session.
    wait("Set up alerts", 120)
    screenshot("11-signed-in-through-a-provider")


def main(apk):
    os.makedirs(OUT, exist_ok=True)
    login = api("POST", "/api/v1/auth/login", {"org": "test", "email": "test@test.com", "password": "test"})
    token = login["accessToken"]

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
    # The emulator images keep the web view of their time; phones update theirs from Google Play.
    if os.environ.get("OUTDATED_WEBVIEW"):
        sh(f"am start -W -n {PACKAGE}/.MainActivity")
        wait("Update the web view of this phone")
        screenshot("1-outdated-web-view")
        check_no_crash()
        return
    connect()

    log("sign in through the web page")
    wait("^(email|.*e-mail.*|.*email.*)$", 120)
    # No menu here: the app shows its own button.
    wait(":id/appSettings$", 30)
    screenshot("2-sign-in")
    type_into("^Email or username$", "test@test.com")
    sh("input keyevent KEYCODE_BACK")
    type_into("^password$", "test")
    sh("input keyevent KEYCODE_ENTER")

    tap("Test Organization", 120)

    log("the native side follows: it offers the alerts")
    wait("Set up alerts", 120)
    time.sleep(8)
    screenshot("3-dashboard")

    log("the dashboard's menu opens the settings of the app")
    if find(":id/appSettings$") is not None:
        raise SystemExit("FAIL: the app's own settings button is still there next to the menu")
    tap("^Toggle Sidebar$")
    wait("^App settings$", attrs=("text",))
    time.sleep(1)
    screenshot("3-menu")
    tap("^App settings$", attrs=("text",))
    wait("^Alerts on this phone$")
    screenshot("3-app-settings")
    sh("input keyevent KEYCODE_BACK")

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
    # Google's push service can lose or delay a message to an emulator that has just registered: send a second one.
    for attempt in range(2):
        if attempt:
            log("no push after 60 s: sending another test alert")
        tap("Send a test alert")
        end = time.time() + 60
        while not (arrived := posted()) and time.time() < end:
            time.sleep(2)
        if arrived:
            break
    else:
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
        scroll_to(button)
        tap(button)
        tap("^(Add automatically|Add to home screen)$")
        time.sleep(3)
    sh("input keyevent KEYCODE_HOME")
    wait(r"^\d+ up · ", 90, attrs=("text",))
    # The status widget names the failing checks of the test organization.
    wait(r"^\D.* Check\b.* · \d+:\d+", 30, attrs=("text",))
    time.sleep(3)
    screenshot("7-widgets")

    log("the status widget in one cell")
    shrink_status_widget()

    log("a tap on the status opens the failing checks")
    tap(r"^\d+ down$", attrs=("content-desc",))
    # The button of the checks page that clears its filters: the list opened filtered.
    wait("^Reset$", 60, attrs=("text",))
    screenshot("7-widget-tap")
    sh("input keyevent KEYCODE_HOME")
    time.sleep(2)

    log("the status stays on the lock screen")
    status_notification()

    log("an outage rings through Do Not Disturb, and is acknowledged from the notification")
    critical_alert(token, login["user"]["uid"])

    log("sign in through a provider, in the browser")
    provider_sign_in(token)

    if int(sh("getprop ro.build.version.sdk")) >= 33:
        log("the app's own texts follow the language of the app")
        sh(f"cmd locale set-app-locales {PACKAGE} --locales nl")
        sh(f"am start -W -n {PACKAGE}/.SettingsActivity")
        wait("^Alerts op deze telefoon$")
        screenshot("12-dutch-settings")
        sh("input keyevent KEYCODE_BACK")
        sh(f"am start -W -n {PACKAGE}/.MainActivity")
        time.sleep(15)
        screenshot("12-dutch-dashboard")

    check_no_crash()
    log("all passed")


if __name__ == "__main__":
    try:
        main(sys.argv[1])
    finally:
        with open(f"{OUT}/logcat.txt", "wb") as out:
            out.write(adb("logcat", "-d", check=False))
