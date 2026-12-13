"""Private API fixtures shared by availability and recommendation checks."""
import http.client
import json
import secrets
import subprocess
import test_identity as harness


def customer_tools(port, mail):
    def api(path, expected=200, method="GET", body=None, token=None):
        headers = {"Content-Type": "application/json", "X-DistrictX-Request": "1"}
        if token:
            headers["Authorization"] = "Bearer " + token
        conn = http.client.HTTPConnection("127.0.0.1", port, timeout=10)
        try:
            conn.request(method, "/api/v1" + path, json.dumps(body) if body is not None else None, headers)
            response = conn.getresponse()
            raw = response.read()
            assert response.status == expected, (method, path, response.status, raw)
            return json.loads(raw) if raw else None
        finally:
            conn.close()

    def sql(statement):
        return subprocess.check_output(["psql", *harness.pg, "-XAt", "-v", "ON_ERROR_STOP=1", "-d", harness.db, "-c", statement], text=True).strip()

    def customer(email, password=None):
        password = password or secrets.token_urlsafe(22)
        api("/auth/register", 202, "POST", {"email": email, "password": password, "displayName": "Alert customer"})
        code = next(p.read_text().split("Token: ")[1].strip() for p in mail.glob("verify-*.txt") if email in p.read_text())
        api("/auth/verify", 204, "POST", {"token": code})
        return api("/auth/login", 200, "POST", {"email": email, "password": password})["accessToken"]

    return api, sql, customer
