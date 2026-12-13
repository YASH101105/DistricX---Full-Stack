"""Verify private, non-reserving event availability alerts against a disposable database."""
from concurrent.futures import ThreadPoolExecutor
import time
import test_identity as harness
from test_customer_utils import customer_tools


def check(port, mail):
    api, sql, customer = customer_tools(port, mail)

    def until(predicate):
        for _ in range(60):
            if predicate():
                return
            time.sleep(.2)
        raise AssertionError("Waitlist worker did not reach expected state")

    route = "/me/event-waitlist"
    api(route, 401)
    alice, bob = customer("waitlist-alpha@example.test"), customer("waitlist-beta@example.test")
    tier, session, listing = map(int, sql("select i.id,i.session_id,s.listing_id from event_ticket_inventory i join event_session s on s.id=i.session_id where sale_status='ON_SALE' order by i.id limit 1").split("|"))
    join = {"tierId": tier, "quantity": 2}
    api(route, 400, "POST", dict(join, quantity=0), alice)
    api(route, 400, "POST", dict(join, quantity=11), alice)
    api(route, 404, "POST", dict(join, tierId=9223372036854775807), alice)
    api(route, 409, "POST", join, alice)  # Already available: reserve normally.
    sql(f"update admission_tier set capacity=0 where id={tier}")
    for mode in ("NATIVE", "PARTNER"):
        sql(f"update listing set mode='{mode}' where id={listing}")
        api(route, 409, "POST", join, alice)
    sql(f"update listing set mode='DEMO' where id={listing}")

    with ThreadPoolExecutor(max_workers=4) as workers:
        joined = list(workers.map(lambda _: api(route, 200, "POST", join, alice), range(4)))
    assert len({entry["id"] for entry in joined}) == 1
    alert = joined[0]["id"]
    assert joined[0]["status"] == "WAITING"
    api(route, 409, "POST", dict(join, quantity=1), alice)
    assert not api(route, token=bob)
    assert len(api(route + f"?sessionId={session}", token=alice)) == 1
    assert not api(route + "?sessionId=9223372036854775807", token=alice)
    api(route + "/" + alert, 404, "DELETE", token=bob)
    sql(f"update admission_tier set capacity=1 where id={tier}")
    time.sleep(2.3)
    assert api(route, token=alice)[0]["status"] == "WAITING"
    assert sql("select count(*) from booking_notification") == "0"
    sql(f"update admission_tier set capacity=2 where id={tier}")
    until(lambda: api(route, token=alice)[0]["status"] == "NOTIFIED")
    notice = api("/me/notifications", token=alice)[0]
    assert notice["booking_id"] is None and "No tickets are reserved" in notice["message"]
    assert not api("/me/notifications", token=bob)
    api("/me/notifications/" + str(notice["id"]) + "/read", 404, "POST", token=bob)
    api("/me/notifications/" + str(notice["id"]) + "/read", 200, "POST", token=alice)
    until(lambda: sql("select count(*) from notification_outbox where delivered_at is not null") == "1")
    files = list((mail.parent / "notifications").glob("notice-*.txt"))
    assert len(files) == 1 and "No tickets are reserved" in files[0].read_text()
    assert sql(f"select allocated from admission_tier where id={tier}") == "0"
    assert sql("select count(*) from reservation") == "0"
    time.sleep(2.3)
    assert sql(f"select count(*) from booking_notification where waitlist_id='{alert}'") == "1"

    # A new sold-out period can be subscribed to; historical alerts are retained.
    sql(f"update admission_tier set capacity=0 where id={tier}")
    next_alert = api(route, 200, "POST", dict(join, quantity=1), alice)["id"]
    assert next_alert != alert
    api(route + "/" + next_alert, 204, "DELETE", token=alice)
    api(route + "/" + next_alert, 204, "DELETE", token=alice)
    sql(f"update admission_tier set capacity=2 where id={tier}")
    time.sleep(2.3)
    assert sql(f"select status from event_waitlist where id='{next_alert}'") == "LEFT"
    assert sql(f"select count(*) from booking_notification where waitlist_id='{next_alert}'") == "0"

    sql(f"update admission_tier set capacity=0 where id={tier}")
    closing = api(route, 200, "POST", join, alice)["id"]
    sql(f"update event_session set cancelled=true where id={session}")
    until(lambda: sql(f"select status from event_waitlist where id='{closing}'") == "CLOSED")
    assert "has closed" in sql(f"select message from booking_notification where waitlist_id='{closing}'")
    api(route, 409, "POST", join, alice)
    api(route + "/" + closing, 204, "DELETE", token=alice)
    assert sql(f"select status from event_waitlist where id='{closing}'") == "CLOSED"
    assert sql("select count(*) from reservation") == "0"
    print("Waitlist ownership, concurrent joins, quantity threshold, non-reserving alerts, local delivery, leave, rejoin and cancellation passed.")


if __name__ == "__main__":
    harness.main(check)
