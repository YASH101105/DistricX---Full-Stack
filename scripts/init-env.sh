#!/bin/sh
# Run at the repository root. Preserve any settings already supplied by the owner.
set -eu
umask 077
if [ ! -e .env ]; then
    cp .env.example .env
fi
python3 - <<'PY'
from pathlib import Path
import base64
import os
import secrets
from tempfile import NamedTemporaryFile

path = Path('.env')
lines = path.read_text().splitlines()
values = {
    'AUTH_KEY': base64.b64encode(secrets.token_bytes(32)).decode(),
    'DB_PASSWORD': secrets.token_hex(24),
    'AUTH_DEV_MAIL_DIR': '.districtx-mail',
    'AUTH_SECURE_COOKIE': 'false',
}
for key, default in values.items():
    for i, line in enumerate(lines):
        if line.startswith(key + '='):
            if not line.split('=',1)[1] and key in ('AUTH_KEY','DB_PASSWORD'):
                lines[i] = key + '=' + default
            break
    else:
        lines.append(key + '=' + default)
with NamedTemporaryFile('w', dir=path.parent, delete=False) as f:
    f.write('\n'.join(lines)+'\n')
os.replace(f.name,path)
PY
echo 'Local configuration ready in .env'
