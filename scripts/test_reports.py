"""Owner-scoped financial aggregates and local outbox operations over real HTTP/PostgreSQL."""
import http.client
import json
import secrets
import subprocess
import time
import uuid
from decimal import Decimal
import test_identity as harness


def check(port, mail):
    def sql(statement):
        return subprocess.check_output(['psql', *harness.pg, '-XAt', '-v', 'ON_ERROR_STOP=1', '-d', harness.db, '-c', statement], text=True).strip()

    def api(path, status=200, body=None, token=None, method='GET'):
        connection = http.client.HTTPConnection('127.0.0.1', port, timeout=20)
        headers = {'Content-Type': 'application/json', 'X-DistrictX-Request': '1'}
        if token:
            headers['Authorization'] = 'Bearer ' + token
        try:
            connection.request(method, '/api/v1' + path, json.dumps(body) if body is not None else None, headers)
            response = connection.getresponse()
            raw = response.read()
            assert response.status == status, (path, response.status, raw[:600])
            return json.loads(raw) if raw else None
        finally:
            connection.close()

    def user(name, role='CUSTOMER'):
        email = name + '@example.test'
        password = secrets.token_urlsafe(24)
        api('/auth/register', 202, dict(email=email, password=password, displayName='Report tester'), method='POST')
        code = next(p.read_text().split('Token: ')[1].strip() for p in mail.glob('verify-*.txt') if email in p.read_text())
        api('/auth/verify', 204, {'token': code}, method='POST')
        token = api('/auth/login', body=dict(email=email, password=password), method='POST')['accessToken']
        identifier = sql(f"update account set role='{role}' where email='{email}' returning id").splitlines()[0]
        return token, identifier

    admin, _ = user('report-admin', 'ADMIN')
    cinema, cinema_id = user('report-cinema', 'CINEMA_MANAGER')
    event, event_id = user('report-event', 'EVENT_ORGANIZER')
    dining, dining_id = user('report-dining', 'RESTAURANT_MANAGER')
    sports, sports_id = user('report-sports', 'SPORTS_VENUE_MANAGER')
    customer, _ = user('report-customer')
    api('/admin/reports', 401)
    api('/admin/reports', 403, token=cinema)
    api('/business/reports', 403, token=customer)
    api('/admin/health', 403, token=customer)
    api('/admin/outbox', 403, token=cinema)
    for dates in ('?from=2026-02-02&to=2026-01-01', '?from=2020-01-01&to=2022-01-01', '?from=bad'):
        api('/admin/reports' + dates, 400, token=admin)
    assert api('/admin/reports', token=admin)['totals']['bookings'] == 0

    show, venue = map(int, sql("select s.id,sc.cinema_id from movie_show s join screen sc on sc.id=s.screen_id where starts_at>now()+interval '1 hour' order by s.id limit 1").split('|'))
    seats = [int(row) for row in sql(f"select seat_id from show_seat where show_id={show} and status='AVAILABLE' order by seat_id limit 2").splitlines()]
    sql(f"update cinema set manager_id='{cinema_id}' where venue_id={venue}")
    tier, organizer, listing = map(int, sql("select t.id,p.organizer_id,s.listing_id from admission_tier t join event_session s on s.id=t.session_id join event_programme p on p.listing_id=s.listing_id where s.starts_at>now()+interval '1 hour' order by t.id limit 1").split('|'))
    sql(f"update organizer set owner_id='{event_id}' where id={organizer}")
    # A different owner's event shares this cinema venue: venue-only scoping must not expose it.
    sql(f'update listing set venue_id={venue} where id={listing}')
    selections = []
    for category, owner in [('DINING', dining_id), ('SPORTS', sports_id)]:
        slot, place = map(int, sql(f"select s.id,r.venue_id from activity_slot s join bookable_resource r on r.id=s.resource_id join activity_venue a on a.venue_id=r.venue_id where a.category='{category}' and s.starts_at>now()+interval '1 hour' order by s.id limit 1").split('|'))
        sql(f"update activity_venue set manager_id='{owner}' where venue_id={place}")
        selections.append(dict(slotId=slot))

    # Simulate a local filesystem outage to exercise the real outbox worker's error path.
    directory = mail.parent / 'notifications'
    if directory.exists():
        directory.rmdir()
    directory.write_text('Temporary test obstruction')

    def book(selection, gift=False, coupon=''):
        hold = api('/me/reservations', body=dict(key=str(uuid.uuid4()), seatIds=[], quantity=1) | selection, token=customer, method='POST')
        result = api('/me/checkout', body=dict(key=str(uuid.uuid4()), reservationId=hold['id'], coupon=coupon, useGiftCard=gift, simulateFailure=False), token=customer, method='POST')
        return api('/me/bookings/' + result['booking_id'], token=customer)

    first = book(dict(showId=show, seatIds=seats[:1]))
    api('/me/bookings/' + first['id'] + '/cancel', body={}, token=customer, method='POST')
    api('/me/gift-card', body={}, token=customer, method='POST')
    second = book(dict(showId=show, seatIds=seats[1:]), True, 'WELCOME10')
    others = [book(dict(tierId=tier)), *(book(selection) for selection in selections)]
    reports = {role: api('/business/reports', token=token) for role, token in [('cinema', cinema), ('event', event), ('dining', dining), ('sports', sports)]}
    assert {b['id'] for b in api('/business/bookings',token=cinema)} == {first['id'],second['id']}
    assert reports['cinema']['totals']['bookings'] == 2
    for role in ('event', 'dining', 'sports'):
        assert reports[role]['totals']['bookings'] == 1, (role, reports[role])
    totals = reports['cinema']['totals']
    assert totals['confirmed'] == 1 and totals['cancelled'] == 1
    assert Decimal(str(totals['refunded'])) == Decimal(str(first['paid_amount']))
    assert Decimal(str(totals['retained'])) == Decimal(str(second['paid_amount']))
    assert Decimal(str(totals['discounts'])) == Decimal(str(second['discount'])) > 0
    assert Decimal(str(totals['giftCredit'])) == Decimal(str(second['gift_amount'])) > 0
    combined = api('/admin/reports', token=admin)
    assert combined['mode'] == 'DEMO' and combined['currency'] == 'INR'
    assert combined['totals']['bookings'] == 5
    assert sum(row['totals']['bookings'] for row in combined['daily']) == 5
    assert sum(row['totals']['bookings'] for row in combined['venues']) == 5
    expected_paid = sum(Decimal(str(row['paid_amount'])) for row in [first, second, *others])
    assert Decimal(str(combined['totals']['paid'])) == expected_paid
    assert not any(email in json.dumps(combined) for email in ('@example.test', 'password', 'owner_id'))
    # Cohort boundary uses India local midnight, independent of the host timezone.
    sql(f"update booking set created_at='2024-05-01 18:29:59+00' where id='{first['id']}'")
    sql(f"update booking set created_at='2024-05-01 18:30:00+00' where id='{second['id']}'")
    assert api('/business/reports?from=2024-05-01&to=2024-05-01', token=cinema)['totals']['bookings'] == 1
    assert api('/business/reports?from=2024-05-02&to=2024-05-02', token=cinema)['totals']['bookings'] == 1
    sql(f"update account set role='SPORTS_VENUE_MANAGER' where id='{cinema_id}'")
    assert api('/business/reports', token=cinema)['totals']['bookings'] == 0

    for _ in range(60):
        if int(sql('select coalesce(max(attempts),0) from notification_outbox')) > 0:
            break
        time.sleep(.2)
    else:
        raise AssertionError('Directory failure did not update outbox attempts')
    pending = api('/admin/outbox', token=admin)
    assert pending and pending[0]['lastError'] == 'Local notification delivery failed'
    assert api('/admin/health', token=admin)['pendingNotifications'] > 0
    identifier = pending[0]['id']
    sql(f'update notification_outbox set attempts=10 where id={identifier}')
    assert api('/admin/health', token=admin)['exhaustedNotifications'] >= 1
    api(f'/admin/outbox/{identifier}/retry', 403, {}, customer, 'POST')
    api('/admin/outbox/9223372036854775807/retry', 404, {}, admin, 'POST')
    api(f'/admin/outbox/{identifier}/retry', 204, {}, admin, 'POST')
    assert sql(f'select attempts from notification_outbox where id={identifier}') == '0'
    assert sql("select count(*) from operations_audit where action='RETRY_LOCAL_NOTIFICATION'") == '1'
    directory.unlink()
    for _ in range(60):
        if sql('select count(*) from notification_outbox where delivered_at is null') == '0':
            break
        time.sleep(.2)
    else:
        raise AssertionError('Outbox did not recover after directory obstruction was removed')
    api(f'/admin/outbox/{identifier}/retry', 409, {}, admin, 'POST')
    health = api('/admin/health', token=admin)
    assert health['database'] == 'UP' and health['pendingNotifications'] == 0 and health['oldestPendingSeconds'] is None
    print('PASS owner/category scoping, shared-venue isolation, role revocation, aggregate arithmetic, refund/gift separation, IST date boundaries, private health, filesystem delivery failure and audited retry recovery.')


if __name__ == '__main__':
    harness.main(check)
