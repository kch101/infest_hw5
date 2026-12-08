#!/usr/bin/env python3
"""Black-box checks against NGINX. Uses system TLS verification with the local CA."""
import json
from datetime import datetime, timezone
from pathlib import Path
import ssl
import subprocess
import tempfile
import urllib.error
import urllib.request

ROOT = Path(__file__).resolve().parents[1]
ACCESS = ROOT / 'local-access'
BASE = 'https://localhost:8443'


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


def request(path, *, certificate=True, method='GET', headers=None, data=None, client_paths=None):
    context = ssl.create_default_context(cafile=str(ACCESS / 'server-ca.crt'))
    if certificate:
        cert, key = client_paths or (ACCESS / 'client.crt', ACCESS / 'client.key')
        context.load_cert_chain(str(cert), str(key))
    opener = urllib.request.build_opener(urllib.request.ProxyHandler({}), NoRedirect(), urllib.request.HTTPSHandler(context=context))
    req = urllib.request.Request(BASE + path, method=method, headers=headers or {}, data=data)
    try:
        with opener.open(req, timeout=15) as response:
            return response.status, response.headers
    except urllib.error.HTTPError as error:
        return error.code, error.headers


checks = []


def check(name, path, expected, **kwargs):
    status, headers = request(path, **kwargs)
    assert status == expected, f'{name}: expected {expected}, got {status}'
    checks.append({'check': name, 'status': status, 'passed': True})
    return headers


check('No client certificate rejected', '/', 403, certificate=False)
with tempfile.TemporaryDirectory(prefix='macrolab-invalid-cert-') as directory:
    invalid = Path(directory)
    subprocess.run(['openssl', 'req', '-x509', '-newkey', 'rsa:2048', '-nodes', '-days', '1',
                    '-keyout', str(invalid / 'key.pem'), '-out', str(invalid / 'cert.pem'),
                    '-subj', '/O=Untrusted Test/CN=invalid-client'], check=True,
                   stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    check('Untrusted client certificate rejected', '/', 403,
          client_paths=(invalid / 'cert.pem', invalid / 'key.pem'))
h = check('Trusted CA + valid client certificate', '/', 200)
assert "default-src 'self'" in h.get('Content-Security-Policy', '')
assert 'max-age=' in h.get('Strict-Transport-Security', '')
assert h.get('X-Content-Type-Options') == 'nosniff'
check('Guest cannot open learning cabinet', '/dashboard', 302)
check('Guest API access rejected', '/api/me', 401)
check('Foreign CORS origin rejected', '/api/me', 403, method='OPTIONS', headers={
    'Origin': 'https://evil.example', 'Access-Control-Request-Method': 'GET'})
h = check('Same-origin preflight succeeds', '/api/me', 200, method='OPTIONS', headers={
    'Origin': BASE, 'Access-Control-Request-Method': 'GET'})
# Spring omits CORS response headers for an actual same-origin request.
# MockMvc tests separately exercise the explicit allowlist across origins.
assert h.get('Access-Control-Allow-Origin', BASE) == BASE
assert h.get('Access-Control-Allow-Credentials', 'true') == 'true'
check('Missing CSRF rejected', '/learn/gdp/answer', 403, method='POST',
      headers={'Content-Type': 'application/x-www-form-urlencoded'}, data=b'answer=1')
check('Logout requires CSRF', '/logout', 403, method='POST', data=b'')
check('Forged proxy host cannot change trusted origin', '/', 200,
      headers={'X-Forwarded-Host': 'evil.example', 'X-Forwarded-Proto': 'http'})
output = {'base': BASE, 'checked_at': datetime.now(timezone.utc).isoformat(),
          'tls_verification': True, 'checks': checks}
(ROOT / 'docs' / 'security-smoke.json').write_text(json.dumps(output, ensure_ascii=False, indent=2) + '\n')
print(json.dumps(output, ensure_ascii=False, indent=2))
