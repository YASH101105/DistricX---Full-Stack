"""Verify organizer ownership and event inventory on a disposable PostgreSQL database."""
import datetime as dt
import http.client
import json
import secrets
import subprocess
import test_identity as harness


def check(port, mail):
    def api(path, expected, method="GET", body=None, token=None):
        headers = {"Content-Type":"application/json", "X-DistrictX-Request":"1"}
        if token:
            headers["Authorization"] = "Bearer " + token
        conn = http.client.HTTPConnection("127.0.0.1", port, timeout=10)
        try:
            conn.request(method, "/api/v1"+path, json.dumps(body) if body is not None else None, headers)
            response = conn.getresponse()
            raw = response.read()
            assert response.status == expected, (method,path,response.status)
            return json.loads(raw) if raw else None
        finally:
            conn.close()

    def sql(statement):
        return subprocess.check_output(["psql",*harness.pg,"-XAt","-v","ON_ERROR_STOP=1","-d",harness.db,"-c",statement],text=True).strip()

    def organizer(email):
        password = secrets.token_urlsafe(22)
        api("/auth/register",202,"POST",{"email":email,"password":password,"displayName":"Demo organizer"})
        code = next(p.read_text().split("Token: ")[1].strip() for p in mail.glob("verify-*.txt") if email in p.read_text())
        api("/auth/verify",204,"POST",{"token":code})
        token = api("/auth/login",200,"POST",{"email":email,"password":password})["accessToken"]
        api("/event-management/venues",403,token=token)
        sql("update account set role='EVENT_ORGANIZER' where role='CUSTOMER'")
        return token

    def at(hours):
        return (now+dt.timedelta(hours=hours)).isoformat()

    now = dt.datetime.now(dt.timezone.utc)
    a,b = organizer("alpha@example.test"),organizer("beta@example.test")
    venues = api("/event-management/venues",200,token=a)
    venue = next(v["id"] for v in venues if v["city"]=="Delhi")
    tier = {"label":"Floor","price":400,"capacity":5,"earlyPrice":300,"earlyUntil":at(6)}
    draft = {"title":"Evening Workshop","genre":"Workshop","description":"A demo workshop.","language":"English",
             "venueId":venue,"rules":"Bring ID","minimumAge":16,"startsAt":at(72),"endsAt":at(74),
             "opensAt":at(-1),"closesAt":at(70),"tiers":[tier,{"label":"Community","price":0,"capacity":0}]}
    api("/event-management/events",400,"POST",dict(draft, endsAt=at(50)),a)
    api("/event-management/events",400,"POST",dict(draft, tiers=[dict(tier,earlyPrice=500)]),a)
    created = api("/event-management/events",201,"POST",draft,a)
    listing,session=created["listingId"],created["sessionId"]
    private="/event-management/sessions"
    assert len(api(private,200,token=a))==1 and not api(private,200,token=b)
    data=api(f"/events/listings/{listing}",200)
    assert data["minimumAge"]==16 and len(data["sessions"])==1
    path=f"/events/sessions/{session}/tiers"
    tickets=api(path,200)
    assert tickets[0]["status"]=="SOLD_OUT" and tickets[1]["remaining"]==5 and tickets[1]["effectivePrice"]==300
    found="/discovery/listings?q=Evening%20Workshop&city=delhi"
    assert api(found,200)["items"][0]["price"]==300
    change=f"/event-management/tiers/{tickets[1]['id']}/capacity"
    api(change,404,"PUT",{"capacity":3},b)
    api(change,204,"PUT",{"capacity":3},a)
    sql(f"update admission_tier set allocated=2 where id={tickets[1]['id']}")
    api(change,409,"PUT",{"capacity":1},a)
    assert api(path,200)[1]["remaining"]==1
    sql(f"update admission_tier set early_until=now()-interval '1 minute' where id={tickets[1]['id']}")
    assert api(path,200)[1]["effectivePrice"]==400
    session_path=f"{private}/{session}/cancel"
    api(session_path,404,"POST",token=b)
    api(session_path,204,"POST",token=a)
    assert all(t["status"]=="CANCELLED" for t in api(path,200))
    assert not api(found,200)["items"]
    api(change,404,"PUT",{"capacity":3},a)
    before=sql("select count(*) from event_session")
    sql("select extend_demo_events()")
    assert before==sql("select count(*) from event_session")
    print("Event lifecycle, free and early-bird pricing, inventory bounds, ownership and cancellation passed.")


if __name__ == "__main__":
    harness.main(check)
