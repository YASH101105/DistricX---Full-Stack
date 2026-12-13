#!/usr/bin/env python3
"""Run the packaged API and Vite together, using an existing native PostgreSQL server."""
import argparse
import http.client
import os
from pathlib import Path
import re
import shutil
import signal
import socket
import subprocess
import sys
import time
from urllib.parse import urlsplit

ROOT = Path(__file__).resolve().parents[1]


def configuration():
    env = {}
    path = ROOT / '.env'
    if path.exists():
        for number, raw in enumerate(path.read_text().splitlines(), 1):
            line = raw.strip()
            if not line or line.startswith('#'):
                continue
            if '=' not in line:
                raise ValueError(f'.env line {number} must use KEY=value')
            key, value = line.split('=', 1)
            if not re.fullmatch(r'[A-Z][A-Z0-9_]*', key):
                raise ValueError(f'.env line {number} has an invalid key')
            # Configuration is data, never a shell script; simple quoted values are supported.
            if len(value) >= 2 and value[0] == value[-1] and value[0] in ('"', "'"):
                value = value[1:-1]
            env[key] = value
    env.update(os.environ)
    for key in ('AUTH_KEY', 'DB_URL', 'DB_USER'):
        if not env.get(key):
            raise ValueError(f'{key} is required. Follow docs/native-run.md to configure local services.')
    return env


def free_port(port):
    if not 1 <= port <= 65535:
        raise ValueError('Ports must be between 1 and 65535')
    with socket.socket() as sock:
        try:
            sock.bind(('127.0.0.1', port))
        except OSError:
            raise ValueError(f'Local port {port} is already in use; choose another port or stop its service') from None


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--api-port', type=int, help='API port (defaults to PORT or 8080)')
    parser.add_argument('--web-port', type=int, help='Frontend port (defaults to WEB_PORT or 8088)')
    args = parser.parse_args()
    children = []
    try:
        env = configuration()
        api_port = args.api_port or int(env.get('PORT', '8080'))
        web_port = args.web_port or int(env.get('WEB_PORT', '8088'))
        if api_port == web_port:
            raise ValueError('API and frontend must use different ports')
        free_port(api_port)
        free_port(web_port)
        java = str(Path(env['JAVA_HOME']) / 'bin/java') if env.get('JAVA_HOME') else shutil.which('java')
        npm = shutil.which('npm')
        jar = ROOT / 'backend/target/districtx-api-0.1.0.jar'
        if not java or not Path(java).is_file() or not npm:
            raise ValueError('Java 25 and Node.js/npm must be installed and available')
        if not jar.is_file() or not (ROOT / 'frontend/node_modules/.bin/vite').exists():
            raise ValueError('Build the API and install frontend dependencies first; see docs/native-run.md')
        url = env['DB_URL']
        if not url.startswith('jdbc:postgresql://'):
            raise ValueError('DB_URL must be a PostgreSQL JDBC URL')
        db_url = urlsplit(url.removeprefix('jdbc:'))
        try:
            with socket.create_connection((db_url.hostname, db_url.port or 5432), timeout=3):
                pass
        except OSError:
            raise ValueError('PostgreSQL is not reachable. Start your native PostgreSQL service first.') from None
        env.update(PORT=str(api_port), SERVER_ADDRESS='127.0.0.1', API_PROXY_TARGET=f'http://127.0.0.1:{api_port}')
        # Ctrl-C stops both process groups, including npm's Vite child.
        def stop(_signum, _frame):
            raise KeyboardInterrupt
        signal.signal(signal.SIGTERM, stop)
        print('Starting native PostgreSQL-connected API; no containers are used.', flush=True)
        app = subprocess.Popen([java, '-Xmx256m', '-jar', str(jar)], cwd=ROOT, env=env, start_new_session=True)
        children.append(app)
        for _ in range(180):
            if app.poll() is not None:
                raise RuntimeError('API exited before readiness; review its output above')
            conn = http.client.HTTPConnection('127.0.0.1', api_port, timeout=1)
            try:
                conn.request('GET', '/api/v1/health')
                response = conn.getresponse()
                response.read()
                if response.status == 200:
                    break
            except OSError:
                pass
            finally:
                conn.close()
            time.sleep(.25)
        else:
            raise RuntimeError('API readiness timed out; check PostgreSQL credentials and the output above')
        web_env = {key: value for key, value in os.environ.items()
                   if key in ('HOME', 'PATH', 'LANG', 'USER', 'TMPDIR', 'TERM', 'SHELL', 'LC_ALL')}
        web_env['API_PROXY_TARGET'] = env['API_PROXY_TARGET']
        web = subprocess.Popen([npm, 'run', 'dev', '--', '--host', '127.0.0.1', '--port', str(web_port), '--strictPort'],
                               cwd=ROOT / 'frontend', env=web_env, start_new_session=True)
        children.append(web)
        print(f'Frontend: http://127.0.0.1:{web_port}\nAPI: http://127.0.0.1:{api_port}/api/v1/health\nPress Ctrl-C to stop frontend and API. PostgreSQL remains running.', flush=True)
        while all(child.poll() is None for child in children):
            time.sleep(.5)
        raise RuntimeError('A service stopped unexpectedly; review its output above')
    except KeyboardInterrupt:
        print('\nStopping frontend and API…', flush=True)
    except (ValueError, RuntimeError) as error:
        print(str(error), file=sys.stderr)
        return 1
    finally:
        for child in reversed(children):
            if child.poll() is None:
                os.killpg(child.pid, signal.SIGTERM)
        for child in children:
            try:
                child.wait(timeout=15)
            except subprocess.TimeoutExpired:
                os.killpg(child.pid, signal.SIGKILL)
                child.wait()
    return 0


if __name__ == '__main__':
    sys.exit(main())
