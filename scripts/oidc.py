#!/usr/bin/env python3
"""A minimal OpenID Connect provider for the end-to-end test: it signs everyone in as one user, at once.

The browser of the emulator and the server reach it at different addresses: the issuer is the server's,
the authorization endpoint is the browser's. Never use it for anything else.
Usage: scripts/oidc.py <issuer> <browser base URL> <email>
"""
import base64
import json
import subprocess
import sys
import tempfile
import time
import urllib.parse
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

ISSUER, BROWSER, EMAIL = sys.argv[1:4]
KEY = tempfile.NamedTemporaryFile(suffix=".pem").name
nonces = {}


def openssl(*args, data=None):
    return subprocess.run(["openssl", *args], input=data, capture_output=True, check=True).stdout


def b64(data):
    return base64.urlsafe_b64encode(data).rstrip(b"=").decode()


def id_token(client, nonce):
    now = int(time.time())
    claims = {"iss": ISSUER, "sub": "e2e", "aud": client, "iat": now, "exp": now + 300, "email": EMAIL,
              "email_verified": True, "name": "Alice", **({"nonce": nonce} if nonce else {})}
    signed = ".".join(b64(json.dumps(part).encode()) for part in ({"alg": "RS256", "kid": "e2e"}, claims))
    return signed + "." + b64(openssl("dgst", "-sha256", "-sign", KEY, data=signed.encode()))


class Provider(BaseHTTPRequestHandler):
    def answer(self, body):
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.end_headers()
        self.wfile.write(json.dumps(body).encode())

    def do_GET(self):
        path, _, query = self.path.partition("?")
        if path == "/.well-known/openid-configuration":
            self.answer({
                "issuer": ISSUER, "authorization_endpoint": f"{BROWSER}/authorize",
                "token_endpoint": f"{ISSUER}/token", "jwks_uri": f"{ISSUER}/jwks",
                "id_token_signing_alg_values_supported": ["RS256"],
            })
        elif path == "/jwks":
            modulus = openssl("rsa", "-in", KEY, "-noout", "-modulus").decode().strip().split("=")[1]
            self.answer({"keys": [{"kty": "RSA", "alg": "RS256", "use": "sig", "kid": "e2e", "e": "AQAB",
                                   "n": b64(bytes.fromhex(modulus))}]})
        elif path == "/authorize":
            asked = dict(urllib.parse.parse_qsl(query))
            code = f"code{len(nonces)}"
            nonces[code] = asked.get("nonce")
            self.send_response(302)
            self.send_header("Location", asked["redirect_uri"] + "?" + urllib.parse.urlencode(
                {"code": code, "state": asked["state"]}))
            self.end_headers()
        else:
            self.send_error(404)

    def do_POST(self):
        form = dict(urllib.parse.parse_qsl(self.rfile.read(int(self.headers["Content-Length"])).decode()))
        self.answer({"access_token": "e2e", "token_type": "Bearer", "expires_in": 300,
                     "id_token": id_token("solidping", nonces.pop(form["code"]))})


openssl("genrsa", "-out", KEY, "2048")
ThreadingHTTPServer(("0.0.0.0", 9998), Provider).serve_forever()
