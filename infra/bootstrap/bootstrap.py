"""One-shot, offline initialization. Private keys never enter the source tree."""
import json
import os
from pathlib import Path
import secrets
import subprocess


def write(path, value, mode=0o644):
    path = Path(path)
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(value)
    path.chmod(mode)


def openssl(*args):
    subprocess.run(["openssl", *args], check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)


if Path('/access/initialized').exists():
    print('Existing configuration and certificates retained.')
    raise SystemExit(0)

db_password, app_password, client_secret, admin_password, p12_password = (secrets.token_urlsafe(36) for _ in range(5))
write('/db-config/password', db_password)
write('/kc-config/db-password', db_password)
write('/kc-config/admin-password', admin_password)
write('/app-config/spring.datasource.password', app_password)
write('/app-config/spring.security.oauth2.client.registration.keycloak.client-secret', client_secret)
# The initdb hook creates a separate app DB role; the app cannot read Keycloak tables.
write('/db-config/init.sql', f"CREATE USER macrolab_app WITH PASSWORD '{app_password}';\nCREATE SCHEMA learning AUTHORIZATION macrolab_app;\nCREATE SCHEMA keycloak AUTHORIZATION macrolab;\nALTER ROLE macrolab_app SET search_path = learning;\n")
write('/app-config/spring.datasource.username', 'macrolab_app')

realm = {
    'realm': 'macrolab', 'enabled': True, 'displayName': 'MacroLab · экономическая лаборатория',
    'registrationAllowed': True, 'registrationEmailAsUsername': False,
    'loginWithEmailAllowed': False, 'duplicateEmailsAllowed': False,
    'resetPasswordAllowed': False, 'rememberMe': False, 'sslRequired': 'external',
    'loginTheme': 'macrolab', 'internationalizationEnabled': True,
    'supportedLocales': ['ru', 'en'], 'defaultLocale': 'ru',
    'bruteForceProtected': True, 'permanentLockout': False,
    'failureFactor': 5, 'waitIncrementSeconds': 60, 'maxFailureWaitSeconds': 900,
    'passwordPolicy': 'length(12) and digits(1) and lowerCase(1) and upperCase(1) and notUsername',
    'ssoSessionIdleTimeout': 1200, 'ssoSessionMaxLifespan': 14400, 'accessTokenLifespan': 300,
    'roles': {'realm': [{'name': 'user'}, {'name': 'admin'}]},
    'defaultRole': {'name': 'user'},
    'clients': [{
        'clientId': 'macrolab-web', 'name': 'MacroLab', 'enabled': True,
        'publicClient': False, 'secret': client_secret, 'protocol': 'openid-connect',
        'fullScopeAllowed': True,
        'standardFlowEnabled': True, 'implicitFlowEnabled': False,
        'directAccessGrantsEnabled': False, 'serviceAccountsEnabled': False,
        'redirectUris': ['https://localhost:8443/login/oauth2/code/keycloak'],
        'webOrigins': ['https://localhost:8443'],
        'attributes': {'post.logout.redirect.uris': 'https://localhost:8443/',
                       'pkce.code.challenge.method': 'S256'},
        'defaultClientScopes': ['profile'],
        'protocolMappers': [{
            'name': 'realm roles in signed id token', 'protocol': 'openid-connect',
            'protocolMapper': 'oidc-usermodel-realm-role-mapper',
            'config': {'multivalued': 'true', 'claim.name': 'realm_access.roles',
                       'jsonType.label': 'String', 'id.token.claim': 'true',
                       'access.token.claim': 'true', 'userinfo.token.claim': 'true'}
        }]
    }],
    'eventsEnabled': True, 'eventsExpiration': 604800,
    'enabledEventTypes': ['LOGIN', 'LOGIN_ERROR', 'REGISTER', 'REGISTER_ERROR', 'LOGOUT'],
    'adminEventsEnabled': True, 'adminEventsDetailsEnabled': False,
}
write('/kc-import/macrolab-realm.json', json.dumps(realm, ensure_ascii=False))

for path in ['/pki', '/access']:
    Path(path).mkdir(exist_ok=True)
# Separate server/client CAs: a client certificate cannot impersonate the TLS server.
for ca, name in [('server-ca', 'MacroLab Local Server CA'), ('client-ca', 'MacroLab Client CA')]:
    openssl('req', '-x509', '-newkey', 'rsa:3072', '-sha256', '-days', '365', '-nodes',
            '-keyout', f'/access/{ca}.key', '-out', f'/pki/{ca}.crt', '-subj', f'/O=MacroLab Lab/CN={name}',
            '-addext', 'basicConstraints=critical,CA:TRUE,pathlen:0',
            '-addext', 'keyUsage=critical,keyCertSign,cRLSign')
    Path(f'/access/{ca}.key').chmod(0o600)

for kind, ca, subject, usage, extra in [
    ('server', 'server-ca', '/O=MacroLab Lab/CN=localhost', 'serverAuth', 'subjectAltName=DNS:localhost,IP:127.0.0.1'),
    ('client', 'client-ca', '/O=MacroLab Learners/CN=student', 'clientAuth', '')
]:
    keypath = f'/pki/{kind}.key' if kind == 'server' else '/access/client.key'
    openssl('req', '-new', '-newkey', 'rsa:3072', '-nodes', '-keyout', keypath,
            '-out', f'/tmp/{kind}.csr', '-subj', subject)
    Path(keypath).chmod(0o600)
    write(f'/tmp/{kind}.ext', f'basicConstraints=critical,CA:FALSE\nkeyUsage=critical,digitalSignature,keyEncipherment\nextendedKeyUsage={usage}\n{extra}\n')
    openssl('x509', '-req', '-in', f'/tmp/{kind}.csr', '-CA', f'/pki/{ca}.crt',
            '-CAkey', f'/access/{ca}.key', '-CAcreateserial', '-out', f'/pki/{kind}.crt',
            '-days', '90', '-sha256', '-extfile', f'/tmp/{kind}.ext')

write('/access/client.p12.password', p12_password, 0o600)
openssl('pkcs12', '-export', '-inkey', '/access/client.key', '-in', '/pki/client.crt',
        '-certfile', '/pki/client-ca.crt', '-name', 'MacroLab student',
        '-out', '/access/client.p12', '-passout', 'file:/access/client.p12.password')
Path('/access/client.p12').chmod(0o600)
write('/access/keycloak-admin.password', admin_password, 0o600)
write('/access/initialized', 'Configuration initialized. Do not commit exported access files.\n', 0o600)
print('Created isolated credentials, realm and TLS/mTLS certificates. No secrets printed.')
