"""Publish a Mikva Android build to Play internal testing by driving a logged-in Play Console tab
over raw CDP. Needs Brave on :9222 (`cdp dev`) with a Play Console tab open, signed in as the
developer account. Needs python websocket-client.

Usage:
  python3 tools/play.py start
  python3 tools/play.py upload $PWD/app/build/outputs/bundle/fullRelease/app-full-release.aab "2 (0.1.0)"
  (kosher: prefix every step with PLAY_APP=kosher and upload .../kosherRelease/app-kosher-release.aab)
  python3 tools/play.py notes "<en-US>\nInitial internal test release.\n</en-US>"
  python3 tools/play.py next && python3 tools/play.py publish && python3 tools/play.py check

Build first:
  JAVA_HOME=~/Android/jdk-21 ANDROID_HOME=~/Android/Sdk ./gradlew -Pplay bundleFullRelease bundleKosherRelease
Bump versionCode + versionName in app/build.gradle.kts for every upload.
"""
import json, sys, time, urllib.request, websocket

DEVELOPER_ID = "8426550334088417348"
# Two Play Console apps (created 2026-12-06). Pick with PLAY_APP=full (default) or PLAY_APP=kosher.
APP_IDS = {
    "full": "4975409339088786422",    # "Mikva: Kosher Traveler"  dev.yidy.mikva         (bundleFullRelease)
    "kosher": "4976298425426518764",  # "Mikva Kosher"            dev.yidy.mikva.kosher  (bundleKosherRelease)
}
import os
APP_ID = APP_IDS[os.environ.get("PLAY_APP", "full")]
TRACK = f"https://play.google.com/console/u/1/developers/{DEVELOPER_ID}/app/{APP_ID}/tracks/internal-testing"

if APP_ID == "REPLACE_WITH_MIKVA_APP_ID":
    raise SystemExit(
        "Update APP_ID in tools/play.py with the new Mikva app ID from Play Console before running."
    )

tabs = json.load(urllib.request.urlopen("http://127.0.0.1:9222/json"))
tab = next(t for t in tabs if t.get("type") == "page" and "/console/" in t.get("url", ""))
ws = websocket.create_connection(tab["webSocketDebuggerUrl"], timeout=60, suppress_origin=True)
n = [0]

def cmd(method, **params):
    n[0] += 1; i = n[0]
    ws.send(json.dumps({"id": i, "method": method, "params": params}))
    while True:
        m = json.loads(ws.recv())
        if m.get("id") == i:
            if "error" in m:
                raise RuntimeError(m["error"])
            return m.get("result", {})

def js(expr):
    r = cmd("Runtime.evaluate", expression=expr, returnByValue=True, awaitPromise=True)
    return r.get("result", {}).get("value")

def text():
    return js("document.body.innerText") or ""

def wait_text(s, t=60):
    end = time.time() + t
    while time.time() < end:
        if s in text():
            return True
        time.sleep(1)
    raise SystemExit("timeout waiting for: " + s)

def click_button(label):
    ok = js(
        """(() => { const b=[...document.querySelectorAll('button,[role=button]')].filter(e=>e.innerText.trim()==%s && e.offsetParent!==null && !e.disabled);
        if(!b.length) return false; b[b.length-1].click(); return true })()"""
        % json.dumps(label)
    )
    if not ok:
        raise SystemExit("no button: " + label)

step = sys.argv[1]
if step == "start":
    cmd("Page.navigate", url=TRACK); wait_text("Create new release"); time.sleep(2)
    click_button("Create new release"); wait_text("Upload app bundles"); print("on create page")
if step == "upload":
    cmd("DOM.enable")
    root = cmd("DOM.getDocument", depth=-1, pierce=True)["root"]["nodeId"]
    nid = cmd("DOM.querySelector", nodeId=root, selector="input[type=file]")["nodeId"]
    cmd("DOM.setFileInputFiles", nodeId=nid, files=[sys.argv[2]])
    wait_text(sys.argv[3], 180); print("uploaded", sys.argv[3])
if step == "notes":
    ok = js(
        """(() => { const t=[...document.querySelectorAll('textarea')].find(e=>e.value.includes('<en-US>')); if(!t) return false;
        const set=Object.getOwnPropertyDescriptor(HTMLTextAreaElement.prototype,'value').set; set.call(t, %s);
        t.dispatchEvent(new Event('input',{bubbles:true})); t.dispatchEvent(new Event('change',{bubbles:true})); return true })()"""
        % json.dumps(sys.argv[2])
    )
    print("notes", ok)
if step == "next":
    click_button("Next"); wait_text("Save and publish"); time.sleep(2)
    t = text(); i = t.find("Errors, warnings"); print(t[i:i+200] if i >= 0 else "no errors section")
if step == "publish":
    click_button("Save and publish"); wait_text("Publish change on Google Play?", 20); time.sleep(1)
    click_button("Save and publish"); time.sleep(6); print("published")
if step == "check":
    cmd("Page.navigate", url=TRACK); wait_text("Latest release"); time.sleep(2)
    t = text(); i = t.find("Latest release"); print(t[i:i+160])
if step == "text":
    print(text()[:3000])
