#!/usr/bin/env -S uv run --script
# /// script
# dependencies = ["google-auth", "requests"]
# ///
"""Sends store/ (texts, icon, banner, screenshots) to the Google Play listing. See store/README.md."""
import json
import os
import pathlib

from google.auth.transport.requests import AuthorizedSession
from google.oauth2 import service_account

APP = "androidpublisher/v3/applications/io.solidping.app/edits"
API, UPLOAD = f"https://androidpublisher.googleapis.com/{APP}", f"https://androidpublisher.googleapis.com/upload/{APP}"
STORE = pathlib.Path(__file__).resolve().parent.parent / "store"
LIMITS = {"title": 30, "shortDescription": 80, "fullDescription": 4000}

google = AuthorizedSession(service_account.Credentials.from_service_account_info(
    json.loads(os.environ["PLAY_SERVICE_ACCOUNT_JSON"]), scopes=["https://www.googleapis.com/auth/androidpublisher"]))


def call(method, url, **kwargs):
    answer = google.request(method, url, timeout=60, **kwargs)
    if not answer.ok:
        raise SystemExit(f"{method} {url}: {answer.status_code} {answer.text}")
    return answer.json() if answer.text else {}


def listing(path):
    head, body = path.read_text().split("\n---\n", 1)
    fields = dict(line.split(": ", 1) for line in head.splitlines())
    texts = {"title": fields["title"], "shortDescription": fields["short"], "fullDescription": body.strip()}
    for name, text in texts.items():
        if len(text) > LIMITS[name]:
            raise SystemExit(f"{path.name}: {name} has {len(text)} characters, at most {LIMITS[name]}")
    return texts


listings = {path.stem: listing(path) for path in sorted((STORE / "listing").glob("*.txt"))}
edit = call("POST", API, json={})["id"]
call("PUT", f"{API}/{edit}/details", json={
    "defaultLanguage": "en-US", "contactEmail": "contact@solidping.io", "contactWebsite": "https://www.solidping.io"})
for language, texts in listings.items():
    call("PUT", f"{API}/{edit}/listings/{language}", json={"language": language, **texts})
# Other languages show the images of the default one.
for kind, files in {
    "icon": [STORE / "graphics/icon-512.png"],
    "featureGraphic": [STORE / "graphics/feature-graphic-1024x500.png"],
    "phoneScreenshots": sorted((STORE / "screenshots").glob("*.png")),
}.items():
    call("DELETE", f"{API}/{edit}/listings/en-US/{kind}")
    for file in files:
        call("POST", f"{UPLOAD}/{edit}/listings/en-US/{kind}?uploadType=media",
             data=file.read_bytes(), headers={"Content-Type": "image/png"})
call("POST", f"{API}/{edit}:commit")
print("listing published:", ", ".join(listings))
