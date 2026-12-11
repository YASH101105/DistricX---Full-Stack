"""Exercise cinema reads and competing manager schedule requests on an isolated database."""
import datetime as dt
import http.client
import json
import secrets
import subprocess
from concurrent.futures import ThreadPoolExecutor
import test_identity as harness


def check(port, mail):
    def api(path, body=None, token=None):
        headers = {"Content-Type":"application/json", "X-DistrictX-Request":"1"}
        if token:
            headers["Authorization"] = "Bearer " + token
        connection = http.client.HTTPConnection("127.0.0.1", port, timeout=10)
        try:
            connection.request("POST" if body is not None else "GET", "/api/v1"+path,
                               json.dumps(body) if body is not None else None, headers)
            response = connection.getresponse()
            raw = response.read()
            return response.status, json.loads(raw) if raw else None
        finally:
            connection.close()

    def sql(statement):
        return subprocess.check_output(["psql", *harness.pg, "-XAt", "-v", "ON_ERROR_STOP=1",
                                        "-d", harness.db, "-c", statement], text=True).strip()

    status, listings = api("/discovery/listings?category=MOVIES&city=delhi")
    assert status == 200 and len(listings["items"]) == 2
    movie = listings["items"][0]
    path = "/cinema/listings/"+str(movie["id"])
    status, programme = api(path)
    assert status == 200 and programme["film"]["minutes"] == 112 and len(programme["credits"]) == 3
    assert {s["cinema"] for s in programme["shows"]} == {"Lantern Cinema","Lantern Studio"}
    assert all(s["seatsAvailable"] == 31 and s["fromPrice"] == movie["price"] for s in programme["shows"])
    show = programme["shows"][0]
    status, layout = api("/cinema/shows/"+str(show["id"])+"/seats")
    assert status == 200 and len(layout["seats"]) == 32
    assert sum(s["accessible"] for s in layout["seats"]) == 2
    assert len({s["price"] for s in layout["seats"]}) == 3
    assert api("/cinema/shows/0/seats")[0] == 404 and api("/cinema/listings/0")[0] == 404
    before = sql("select count(*) from movie_show")
    sql("select extend_demo_programme()")
    assert before == sql("select count(*) from movie_show")
    assert api("/cinema-management/screens")[0] == 401
    password = secrets.token_urlsafe(20)
    email = "cinema-manager@example.test"
    assert api("/auth/register", {"email":email,"password":password,"displayName":"Tester"})[0] == 202
    code = next(mail.glob("verify-*.txt")).read_text().split("Token: ")[1].strip()
    assert api("/auth/verify", {"token":code})[0] == 204
    status, auth = api("/auth/login", {"email":email,"password":password})
    assert status == 200
    token = auth["accessToken"]
    assert api("/cinema-management/screens",token=token)[0] == 403
    sql("update account set role='CINEMA_MANAGER'")
    assert api("/cinema-management/screens",token=token) == (200,[])
    screen = sql(f"select screen_id from movie_show where id={show['id']}")
    sql(f"update cinema set manager_id=(select id from account) where venue_id=(select cinema_id from screen where id={screen})")
    status, screens = api("/cinema-management/screens",token=token)
    assert status == 200 and len(screens) == 1 and screens[0]["capacity"] == 32
    start = dt.datetime.now(dt.timezone.utc).replace(hour=0,minute=0,second=0,microsecond=0)+dt.timedelta(days=2)
    form = {"screenId":int(screen),"filmId":programme["film"]["id"],"startsAt":start.isoformat(),"standardPrice":301.50}
    assert api("/cinema-management/shows",dict(form,screenId=int(sql(f"select min(id) from screen where id<>{screen}"))),token)[0] == 404
    with ThreadPoolExecutor(2) as workers:
        results = list(workers.map(lambda _: api("/cinema-management/shows",form,token),range(2)))
    assert sorted(s for s,_ in results) == [201,409], results
    accepted = next(r["id"] for s,r in results if s==201)
    assert len(api("/cinema/shows/"+str(accepted)+"/seats")[1]["seats"]) == 32
    assert any(s["id"] == accepted and s["fromPrice"] == 301.5 for s in api(path)[1]["shows"])
    assert api("/cinema-management/shows",dict(form,startsAt=(start+dt.timedelta(minutes=111)).isoformat()),token)[0] == 409
    assert api("/cinema-management/shows",dict(form,startsAt=(start+dt.timedelta(minutes=112)).isoformat()),token)[0] == 201
    assert api("/cinema-management/shows",dict(form,startsAt="2000-01-01T00:00:00Z"),token)[0] == 400
    print("Cinema checks passed: film metadata, city schedules, per-show seats, price tiers, ownership, concurrent overlap and adjacent shows.")


if __name__ == "__main__":
    harness.main(check)
