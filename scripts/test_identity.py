"""Black-box identity checks against a disposable PostgreSQL database and the packaged API."""
import base64
import http.client
import json
import os
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
import secrets
import shutil
import socket
import subprocess
import tempfile
import time
import uuid

ROOT = Path(__file__).resolve().parents[1]
user = os.environ.get("PGUSER") or os.environ["USER"]
host = os.environ.get("PGHOST", "127.0.0.1")
pgport = os.environ.get("PGPORT", "5432")
db = "districtx_test_" + uuid.uuid4().hex
pg = ["-h", host, "-p", pgport, "-U", user]
java = str(Path(os.environ["JAVA_HOME"]) / "bin/java") if "JAVA_HOME" in os.environ else shutil.which("java")


def run_checks(port, mail):
    email = "identity-check@example.test"
    password = secrets.token_urlsafe(20)
    new_password = secrets.token_urlsafe(20)

    def call(route, status, body=None, bearer=None, cookie=None, method="POST", header=True):
        headers = {"Content-Type": "application/json"}
        if header:
            headers["X-DistrictX-Request"] = "1"
        if bearer:
            headers["Authorization"] = "Bearer " + bearer
        if cookie:
            headers["Cookie"] = cookie
        conn = http.client.HTTPConnection("127.0.0.1", port, timeout=12)
        try:
            conn.request(method, "/api/v1" + route, json.dumps(body) if body is not None else None, headers)
            res = conn.getresponse()
            data = res.read()
            assert res.status in ((status,) if isinstance(status, int) else status), f"{method} {route}: expected {status}, received {res.status}"
            return json.loads(data) if data else None, res.getheader("Set-Cookie", "")
        finally:
            conn.close()

    def code(purpose):
        return next(mail.glob(purpose + "-*.txt")).read_text().split("Token: ")[1].strip()

    def login(pw):
        data, cookie = call("/auth/login", 200, {"email": email, "password": pw})
        assert "HttpOnly" in cookie and "SameSite=Strict" in cookie
        return data["accessToken"], cookie.split(";")[0]

    registration = {"email": email.upper(), "password": password, "displayName": "Test Customer"}
    call("/me", 401, method="GET")
    call("/auth/register", 403, registration, header=False)
    call("/auth/register", 400, dict(registration, role="ADMIN"))
    call("/auth/register", 202, registration)
    call("/auth/register", 202, registration)
    call("/auth/login", 401, {"email": email, "password": password})
    verification = code("verify")
    call("/auth/verify", 204, {"token": verification})
    call("/auth/verify", 400, {"token": verification})
    token, cookie = login(password)
    me, _ = call("/me", 200, bearer=token, method="GET")
    assert me["email"] == email and me["role"] == "CUSTOMER" and "password_hash" not in me
    call("/admin/access", 403, bearer=token, method="GET")
    mine, _ = call("/me/sessions", 200, bearer=token, method="GET")
    other_email = "another-customer@example.test"
    call("/auth/register", 202, dict(registration, email=other_email))
    other_mail = next(p for p in mail.glob("verify-*.txt") if other_email in p.read_text())
    call("/auth/verify", 204, {"token":other_mail.read_text().split("Token: ")[1].strip()})
    other, _ = call("/auth/login", 200, {"email":other_email, "password":password})
    call("/me/sessions/"+mine[0]["id"], 204, bearer=other["accessToken"], method="DELETE")
    call("/me", 200, bearer=token, method="GET")
    call("/me", 204, {"password":password}, bearer=other["accessToken"], method="DELETE")
    def sql(command):
        subprocess.run(["psql", *pg, "-X", "-v", "ON_ERROR_STOP=1", "-d", db, "-c", command],
                       check=True, stdout=subprocess.DEVNULL)
    sql("update account set role='ADMIN'")
    call("/admin/access", 200, bearer=token, method="GET")
    sql("update account set role='CUSTOMER'")
    call("/admin/access", 403, bearer=token, method="GET")
    settings = {"displayName":"Changed","category":"SPORTS","marketing":True,"favouriteCities":["delhi","pune"]}
    call("/me", 204, settings, bearer=token, method="PUT")
    call("/me", 400, dict(settings, favouriteCities=["unknown"]), bearer=token, method="PUT")
    me, _ = call("/me", 200, bearer=token, method="GET")
    assert me["favouriteCities"] == ["delhi","pune"] and me["category"] == "SPORTS"
    call("/auth/refresh", 403, cookie=cookie, header=False)
    rotated, updated_cookie = call("/auth/refresh", 200, cookie=cookie)
    assert updated_cookie.split(";")[0] != cookie
    call("/auth/refresh", 401, cookie=cookie)
    call("/me", 401, bearer=rotated["accessToken"], method="GET")
    _, racing_cookie = login(password)
    def refresh_once(_):
        return call("/auth/refresh", (200,401), cookie=racing_cookie)[0]
    with ThreadPoolExecutor(max_workers=2) as workers:
        results = list(workers.map(refresh_once, range(2)))
    winners = [r for r in results if r and "accessToken" in r]
    assert len(winners) == 1
    call("/me", 401, bearer=winners[0]["accessToken"], method="GET")
    token, cookie = login(password)
    call("/auth/forgot", 202, {"email": email})
    reset = code("reset")
    call("/auth/reset", 204, {"token":reset,"password":new_password})
    call("/auth/reset", 400, {"token":reset,"password":new_password})
    call("/me", 401, bearer=token, method="GET")
    call("/auth/refresh", 401, cookie=cookie)
    call("/auth/login", 401, {"email":email,"password":password})
    token, cookie = login(new_password)
    sessions, _ = call("/me/sessions", 200, bearer=token, method="GET")
    assert len(sessions) == 1
    call("/me/sessions/"+sessions[0]["id"], 204, bearer=token, method="DELETE")
    call("/me", 401, bearer=token, method="GET")
    token, cookie = login(new_password)
    call("/auth/logout", 204, cookie=cookie)
    call("/me", 401, bearer=token, method="GET")
    token, _ = login(new_password)
    call("/me", 401, {"password":password}, bearer=token, method="DELETE")
    call("/me", 204, {"password":new_password}, bearer=token, method="DELETE")
    call("/me", 401, bearer=token, method="GET")
    for _ in range(10):
        call("/auth/login", 401, {"email":"absent@example.test","password":password})
    call("/auth/login", 429, {"email":"absent@example.test","password":password})
    call("/auth/google", 404, {"credential":"disabled"})
    print("Passed identity lifecycle, role changes, session revocation, replay, profile rollback and throttling.")


def main(suite=run_checks, extra_env=None):
    with tempfile.TemporaryDirectory() as folder:
        root = Path(folder)
        mail = root / "mail"
        with socket.socket() as sock:
            sock.bind(("127.0.0.1", 0))
            port = sock.getsockname()[1]
        env = dict(os.environ, DB_URL=f"jdbc:postgresql://{host}:{pgport}/{db}", DB_USER=user,
                   DB_PASSWORD=os.environ.get("PGPASSWORD",""), PORT=str(port), SERVER_ADDRESS="127.0.0.1",
                   AUTH_KEY=base64.b64encode(secrets.token_bytes(32)).decode(), AUTH_SECURE_COOKIE="false",
                   AUTH_DEV_MAIL_DIR=str(mail), DISTRICTX_NOTIFICATION_DIR=str(root / "notifications"), GOOGLE_CLIENT_ID="", SPRING_LIFECYCLE_TIMEOUT_PER_SHUTDOWN_PHASE="2s")
        if extra_env:
            env.update(extra_env)
        subprocess.run(["createdb", *pg, db], check=True)
        try:
            with (root / "server.log").open("w") as log:
                app = subprocess.Popen([java,"-Xmx256m","-jar",str(ROOT/"backend/target/districtx-api-0.1.0.jar")],
                                       env=env, stdout=log, stderr=log)
                try:
                    for _ in range(120):
                        if app.poll() is not None:
                            raise RuntimeError("API exited before readiness\n" + (root / "server.log").read_text()[-9000:])
                        try:
                            conn = http.client.HTTPConnection("127.0.0.1", port, timeout=1)
                            conn.request("GET","/api/v1/health")
                            if conn.getresponse().status == 200:
                                break
                        except OSError:
                            pass
                        finally:
                            conn.close()
                        time.sleep(.25)
                    else:
                        raise RuntimeError("API readiness timed out")
                    try:
                        suite(port, mail)
                    except Exception:
                        for line in (root / 'server.log').read_text().splitlines():
                            if 'PSQLException: ERROR:' in line:
                                print(line.split('PSQLException: ')[-1][:200])
                        raise
                finally:
                    app.terminate()
                    app.wait(timeout=30)
        finally:
            subprocess.run(["dropdb", *pg, db], check=True)


if __name__ == "__main__":
    main()
