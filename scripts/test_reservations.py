"""Exercise holds over HTTP, with races against an actual disposable PostgreSQL database."""
import http.client
import json
import secrets
import subprocess
import uuid
from concurrent.futures import ThreadPoolExecutor
import test_identity as harness


def check(port, mail):
    def api(path, expected=200, method='GET', body=None, token=None):
        c=http.client.HTTPConnection('127.0.0.1',port,timeout=15)
        headers={'Content-Type':'application/json','X-DistrictX-Request':'1'}
        if token: headers['Authorization']='Bearer '+token
        try:
            c.request(method,'/api/v1'+path,json.dumps(body) if body is not None else None,headers)
            r=c.getresponse();raw=r.read()
            assert r.status in (expected if isinstance(expected,tuple) else (expected,)),(path,r.status,raw[:300])
            return r.status,json.loads(raw) if raw else None
        finally:c.close()
    def sql(s):
        return subprocess.check_output(['psql',*harness.pg,'-XAt','-v','ON_ERROR_STOP=1','-d',harness.db,'-c',s],text=True).strip()
    def user(email):
        password=secrets.token_urlsafe(22)
        api('/auth/register',202,'POST',dict(email=email,password=password,displayName='Reservation tester'))
        code=next(p.read_text().split('Token: ')[1].strip() for p in mail.glob('verify-*.txt') if email in p.read_text())
        api('/auth/verify',204,'POST',{'token':code})
        return api('/auth/login',200,'POST',dict(email=email,password=password))[1]['accessToken'],password
    a,pw=user('hold-a@example.test');b,_=user('hold-b@example.test')
    show=int(sql("select id from movie_show where starts_at>now()+interval '1 hour' order by id limit 1"))
    seats=[int(s) for s in sql(f"select seat_id from show_seat where show_id={show} and status='AVAILABLE' order by seat_id limit 5").splitlines()]
    path='/me/reservations'
    def body(chosen):return dict(key=str(uuid.uuid4()),showId=show,seatIds=chosen,quantity=1)
    api(path,401,'POST',body(seats[:1]))
    with ThreadPoolExecutor(max_workers=2) as pool:
        results=list(pool.map(lambda t:api(path,(200,409),'POST',body(seats[:1]),t),[a,b]))
    assert sorted(r[0] for r in results)==[200,409]
    winner=next(i for i,r in enumerate(results) if r[0]==200);owner=[a,b][winner];other=[b,a][winner]
    h=results[winner][1];hid=h['id']
    assert h['status']=='RESERVED' and len(h['items'])==1 and float(h['total'])>0
    api(path+'/'+hid,404,token=other);api(path+'/'+hid,404,'DELETE',token=other)
    # All-or-nothing: a free seat acquired before a conflicting seat is rolled back.
    api(path,409,'POST',body([seats[0],seats[1]]),other)
    assert sql(f"select status from show_seat where show_id={show} and seat_id={seats[1]}")=='AVAILABLE'
    assert api(path+'/'+hid,200,'DELETE',token=owner)[1]['status']=='CANCELLED'
    assert api(path+'/'+hid,200,'DELETE',token=owner)[1]['status']=='CANCELLED'
    assert sql(f"select status from show_seat where show_id={show} and seat_id={seats[0]}")=='AVAILABLE'
    payload=body(seats[:2]);h=api(path,200,'POST',payload,a)[1]
    assert api(path,200,'POST',payload,a)[1]['id']==h['id']
    api(path,409,'POST',dict(payload,seatIds=seats[2:3]),a)
    api(path,400,'POST',body([seats[0],seats[0]]),a)
    sql(f"update reservation set expires_at=now()-interval '1 second' where id='{h['id']}'")
    assert api(path+'/'+h['id'],token=a)[1]['status']=='EXPIRED'
    assert sql(f"select count(*) from show_seat where show_id={show} and status='HELD'")=='0'
    assert sql(f"select string_agg(status,',' order by id) from reservation_history where reservation_id='{h['id']}'")=='RESERVED,EXPIRED'
    # Cross-user event oversell, price snapshot, release and account-deletion cleanup.
    tier=int(sql("select id from event_ticket_inventory where sale_status='ON_SALE' order by id limit 1"))
    sql(f'update admission_tier set capacity=3 where id={tier}')
    def event():return dict(key=str(uuid.uuid4()),tierId=tier,seatIds=[],quantity=2)
    with ThreadPoolExecutor(max_workers=2) as pool:
        result=list(pool.map(lambda t:api(path,(200,409),'POST',event(),t),[a,b]))
    assert sorted(r[0] for r in result)==[200,409]
    idx=next(i for i,r in enumerate(result) if r[0]==200)
    h=result[idx][1]
    assert sql(f'select allocated from admission_tier where id={tier}')=='2'
    assert float(h['total'])==2*float(sql(f'select effective_price from event_ticket_inventory where id={tier}'))
    api(path+'/'+h['id'],200,'DELETE',token=[a,b][idx])
    assert sql(f'select allocated from admission_tier where id={tier}')=='0'
    h=api(path,200,'POST',event(),a)[1]
    cinema=api(path,200,'POST',body(seats[:1]),a)[1]
    api('/me',204,'DELETE',{'password':pw},a)
    assert sql(f'select allocated from admission_tier where id={tier}')=='0'
    assert sql(f"select status from show_seat where show_id={show} and seat_id={seats[0]}")=='AVAILABLE'
    h=api(path,200,'POST',event(),b)[1]
    sql(f'update event_session set cancelled=true where id=(select session_id from admission_tier where id={tier})')
    assert api(path+'/'+h['id'],token=b)[1]['status']=='EXPIRED'
    assert sql(f'select allocated from admission_tier where id={tier}')=='0'
    print('Passed concurrent cinema/event holds, ownership, rollback, idempotency, expiry, history, cancellation and deletion cleanup.')

if __name__=='__main__':harness.main(check)
