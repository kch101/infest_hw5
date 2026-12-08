#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
test "$(uname)" = Darwin || { printf '%s\n' 'This script is for macOS.'; exit 1; }
test -f local-access/client.p12 || ./scripts/export-local.sh
printf '%s\n' 'Adds the MacroLab server CA to the login keychain and imports the client identity.'
printf '%s\n' 'macOS can ask for your login keychain password. No system keychain changes.'
security add-trusted-cert -r trustRoot -k "$HOME/Library/Keychains/login.keychain-db" local-access/server-ca.crt
# Do not pass the export password in process arguments. Keychain import prompts for it.
printf '%s\n' 'Open local-access/client.p12 and use the password from local-access/client.p12.password.'
open local-access/client.p12
