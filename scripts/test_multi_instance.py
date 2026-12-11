"""Competing requests through two independent Java processes sharing PostgreSQL.

Both processes use the same ephemeral signing key and Redis is disabled. This is
a correctness/restart test, not a throughput or capacity benchmark.
"""
import base64
from concurrent.futures import ThreadPoolExecutor
from contextlib import contextmanager
import http.client
import json
import os
import secrets
import socket
import subprocess
import threading
import time
import uuid
import test_identity as harness

shared_key = base64.b64encode(secrets.token_bytes(32)).decode()

def check(first, mail):
    with socket.socket() as sock:
        sock.bind(('127.0.0.1', 0))
        second = sock.getsockname()[1]
    env = dict(os.environ, DB_URL=f'jdbc:postgresql://{harness.host}:{harness.pgport}/{harness.db}',
               DB_USER=harness.user, DB_PASSWORD=os.environ.get('PGPASSWORD', ''),
               PORT=str(second), SERVER_ADDRESS='127.0.0.1', AUTH_KEY=shared_key,
               AUTH_SECURE_COOKIE='false', AUTH_DEV_MAIL_DIR=str(mail),
               DISTRICTX_NOTIFICATION_DIR=str(mail.parent/'second-notifications'),
               REDIS_ENABLED='false', GOOGLE_CLIENT_ID='', SPRING_LIFECYCLE_TIMEOUT_PER_SHUTDOWN_PHASE='2s')

    @contextmanager
    def instance():
        with (mail.parent/'second-api.log').open('a') as log:
            process = subprocess.Popen([harness.java, '-Xmx256m', '-jar',
                str(harness.ROOT/'backend/target/districtx-api-0.1.0.jar')], env=env, stdout=log, stderr=log)
            try:
                for _ in range(160):
                    if process.poll() is not None:
                        raise AssertionError('Second API exited before readiness')
                    connection = http.client.HTTPConnection('127.0.0.1', second, timeout=1)
                    try:
                        connection.request('GET', '/api/v1/health')
                        response = connection.getresponse()
                        response.read()
                        if response.status == 200:
                            break
                    except OSError:
                        pass
                    finally:
                        connection.close()
                    time.sleep(.25)
                else:
                    raise AssertionError('Second API readiness timeout')
                yield
            finally:
                process.terminate()
                try:
                    process.wait(timeout=15)
                except subprocess.TimeoutExpired:
                    process.kill()
                    process.wait(timeout=5)

    def sql(statement):
        return subprocess.check_output(['psql', *harness.pg, '-XAt', '-v', 'ON_ERROR_STOP=1',
            '-d', harness.db, '-c', statement], text=True).strip()

    def api(port, path, body=None, token=None, method='POST', expected=(200,)):
        headers = {'Content-Type':'application/json', 'X-DistrictX-Request':'1'}
        if token:
            headers['Authorization'] = 'Bearer '+token
        connection = http.client.HTTPConnection('127.0.0.1', port, timeout=20)
        try:
            connection.request(method, '/api/v1'+path, json.dumps(body) if body is not None else None, headers)
            response = connection.getresponse()
            raw = response.read()
            assert response.status in expected, (path, response.status, raw[:300])
            return response.status, json.loads(raw) if raw else None
        finally:
            connection.close()

    def register(email):
        password = secrets.token_urlsafe(24)
        api(first, '/auth/register', dict(email=email,password=password,displayName='Multi-instance fixture'), expected=(202,))
        code = next(p.read_text().split('Token: ')[1].strip() for p in mail.glob('verify-*.txt') if email in p.read_text())
        api(first, '/auth/verify', {'token':code}, expected=(204,))
        return api(first, '/auth/login', dict(email=email,password=password))[1]['accessToken']

    tokens = [register('multi-a@example.test'), register('multi-b@example.test')]
    show = int(sql("select id from movie_show where starts_at>now()+interval '1 hour' order by id limit 1"))
    seat = int(sql(f"select seat_id from show_seat where show_id={show} and status='AVAILABLE' order by seat_id limit 1"))
    tier = int(sql("select id from event_ticket_inventory where sale_status='ON_SALE' order by id limit 1"))
    # Only one unit remains, so racing event requests must have a single winner.
    sql(f'update admission_tier set capacity=1,allocated=0 where id={tier}')
    selections = [dict(showId=show,seatIds=[seat]), dict(tierId=tier)]
    for category in ('DINING','SPORTS'):
        slot = int(sql(f"select s.id from activity_slot s join listing l on l.id=s.listing_id join experience e on e.id=l.experience_id where e.category_code='{category}' and s.starts_at>now() order by s.id limit 1"))
        selections.append(dict(slotId=slot))

    def race(work):
        barrier = threading.Barrier(2)
        def start(index):
            barrier.wait(timeout=10)
            return work(index)
        with ThreadPoolExecutor(2) as workers:
            return list(workers.map(start, range(2)))

    ports = [first, second]
    with instance():
        for selection in selections:
            requests = [dict(key=str(uuid.uuid4()),seatIds=[],quantity=1) for _ in range(2)]
            for request in requests:
                request.update(selection)
            results = race(lambda i: api(ports[i], '/me/reservations', requests[i], tokens[i], expected=(200,409)))
            assert sorted(r[0] for r in results) == [200,409], 'Exactly one hold must win across instances'
            winner = next(i for i,r in enumerate(results) if r[0] == 200)
            hold = results[winner][1]
            token = tokens[winner]
            command = dict(reservationId=hold['id'],key=str(uuid.uuid4()),coupon='',useGiftCard=False,simulateFailure=False)
            paid = race(lambda i: api(ports[i], '/me/checkout', command, token)[1])
            booking = paid[0]['booking_id']
            assert booking == paid[1]['booking_id']
            assert sql(f"select count(*) from booking where reservation_id='{hold['id']}'") == '1'
            assert sql(f"select count(*) from payment_attempt where booking_id='{booking}'") == '1'
            api(ports[1-winner], '/me/reservations', dict(requests[1-winner],key=str(uuid.uuid4())), tokens[1-winner], expected=(409,))
            if 'showId' in selection:
                durable_booking, durable_token = booking, token
                continue
            cancelled = race(lambda i: api(ports[i], '/me/bookings/'+booking+'/cancel', {}, token)[1])
            assert all(b['status']=='CANCELLED' for b in cancelled)
            assert sql(f"select count(*) from demo_refund where booking_id='{booking}'") == '1'
    # Stop and start a real second JVM; the first stays online throughout.
    with instance():
        stored = api(second, '/me/bookings/'+durable_booking, token=durable_token, method='GET')[1]
        assert stored['status'] == 'CONFIRMED'
        assert sql(f"select status from show_seat where show_id={show} and seat_id={seat}") == 'BOOKED'
        api(second, '/me/bookings/'+durable_booking+'/cancel', {}, durable_token)
        assert sql(f"select status from show_seat where show_id={show} and seat_id={seat}") == 'AVAILABLE'
        again = api(first, '/me/reservations', dict(key=str(uuid.uuid4()),showId=show,seatIds=[seat],quantity=1),tokens[0])[1]
        api(second, '/me/reservations/'+again['id'], token=tokens[0], method='DELETE')
    print('PASS two-JVM competing holds for all four categories, cross-instance checkout/refund idempotency, durable restart and inventory release without Redis.')

if __name__ == '__main__':
    harness.main(check, {'AUTH_KEY':shared_key, 'REDIS_ENABLED':'false'})
