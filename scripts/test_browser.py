"""Playwright customer flow on a disposable PostgreSQL DB, local mail sink and built frontend."""
import os
from pathlib import Path
import secrets
import socket
from test_customer_utils import customer_tools
import subprocess
import time
import urllib.request
import test_identity as harness


def check(api_port, mail):
    with socket.socket() as sock:
        sock.bind(('127.0.0.1',0))
        web_port=sock.getsockname()[1]
    root=Path(__file__).resolve().parents[1]
    env=dict(os.environ,API_PROXY_TARGET=f'http://127.0.0.1:{api_port}',
             DISTRICTX_WEB_URL=f'http://127.0.0.1:{web_port}',DISTRICTX_TEST_MAIL_DIR=str(mail))
    if not (root/'frontend/dist/index.html').is_file():
        raise RuntimeError('Run npm --prefix frontend run build before browser tests')
    _, sql, customer = customer_tools(api_port, mail)
    env['DISTRICTX_STAFF_PASSWORD'] = secrets.token_urlsafe(22)
    for role in ('ADMIN','CINEMA_MANAGER'):
        email = role.lower()+'@example.test'
        customer(email, env['DISTRICTX_STAFF_PASSWORD'])
        sql(f"update account set role='{role}' where email='{email}'")
    sql("update cinema set manager_id=(select id from account where role='CINEMA_MANAGER') where venue_id=(select min(venue_id) from cinema)")
    mode = [] if os.environ.get('DISTRICTX_TEST_DEV') == '1' else ['preview']
    with (mail.parent/'vite.log').open('w') as log:
        server=subprocess.Popen(['node','node_modules/vite/bin/vite.js',*mode,'--host','127.0.0.1','--port',str(web_port),'--strictPort'],cwd=root/'frontend',env=env,stdout=log,stderr=log)
        try:
            for _ in range(100):
                if server.poll() is not None:raise RuntimeError('Vite exited before readiness')
                try:
                    with urllib.request.urlopen(env['DISTRICTX_WEB_URL']+'/api/v1/health',timeout=1) as response:
                        if response.status==200:break
                except OSError:time.sleep(.2)
            else:raise RuntimeError('Frontend readiness timed out')
            subprocess.run(['node','node_modules/@playwright/test/cli.js','test'],cwd=root/'frontend',env=env,check=True)
        finally:
            server.terminate()
            server.wait(timeout=10)

if __name__=='__main__':harness.main(check)
