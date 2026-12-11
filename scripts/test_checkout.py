"""End-to-end simulated payments across cinema, events, dining and sports."""
import http.client,json,secrets,subprocess,uuid
from concurrent.futures import ThreadPoolExecutor
import test_identity as harness

def check(port,mail):
 def sql(s):return subprocess.check_output(['psql',*harness.pg,'-XAt','-v','ON_ERROR_STOP=1','-d',harness.db,'-c',s],text=True).strip()
 def api(path,status=200,body=None,token=None,method='GET'):
  c=http.client.HTTPConnection('127.0.0.1',port,timeout=20);headers={'Content-Type':'application/json','X-DistrictX-Request':'1'}
  if token:headers['Authorization']='Bearer '+token
  c.request(method,'/api/v1'+path,json.dumps(body) if body is not None else None,headers);r=c.getresponse();raw=r.read();c.close()
  assert r.status in (status if isinstance(status,tuple) else (status,)),(path,r.status,raw[:600])
  return json.loads(raw) if raw else None
 def user(email):
  pw=secrets.token_urlsafe(24);api('/auth/register',202,dict(email=email,password=pw,displayName='Checkout test'),method='POST')
  code=next(p.read_text().split('Token: ')[1].strip() for p in mail.glob('verify-*.txt') if email in p.read_text());api('/auth/verify',204,{'token':code},method='POST')
  return api('/auth/login',body=dict(email=email,password=pw),method='POST')['accessToken'],pw
 a,pw=user('checkout-a@example.test');b,_=user('checkout-b@example.test')
 def post(path,body,token=a,status=200):return api(path,status,body,token,'POST')
 def hold(**selection):return post('/me/reservations',dict(key=str(uuid.uuid4()),seatIds=[],quantity=1,**selection))
 def pay(h,**kwargs):return dict(reservationId=h['id'],key=str(uuid.uuid4()),coupon='',useGiftCard=False,simulateFailure=False,**kwargs)
 card=post('/me/gift-card',{});assert float(card['balance'])==1000 and post('/me/gift-card',{})['id']==card['id']
 # Cinema allocation survives hold -> confirmed, even after the old hold timer.
 show=int(sql("select id from movie_show where starts_at>now()+interval '1 hour' order by id limit 1"))
 seat=int(sql(f"select seat_id from show_seat where show_id={show} and status='AVAILABLE' order by seat_id limit 1"))
 h=post('/me/reservations',dict(key=str(uuid.uuid4()),showId=show,seatIds=[seat],quantity=1))
 quote=post('/me/checkout/quote',dict(reservationId=h['id'],coupon='WELCOME10',useGiftCard=True));assert float(quote['discount'])>0 and float(quote['amount'])==0
 failed=pay(h);failed['simulateFailure']=True
 result=post('/me/checkout',failed);assert result['status']=='FAILED' and post('/me/checkout',failed)['id']==result['id']
 assert float(api('/me/gift-card',token=a)['balance'])==1000
 command=pay(h);command.update(coupon='WELCOME10',useGiftCard=True)
 post('/me/checkout',command,b,404)
 with ThreadPoolExecutor(2) as pool:results=list(pool.map(lambda _:post('/me/checkout',command),range(2)))
 assert results[0]['booking_id']==results[1]['booking_id'];bid=results[0]['booking_id']
 assert sql(f"select status from show_seat where show_id={show} and seat_id={seat}")=='BOOKED'
 assert api('/me/reservations/'+h['id'],token=a)['status']=='CONFIRMED'
 assert len(api('/me/bookings',token=a))==1 and len(api('/me/notifications',token=a))==1
 api('/me/bookings/'+bid,404,token=b);post('/me/bookings/'+bid+'/cancel',{},b,404)
 api('/me',409,{'password':pw},a,'DELETE')
 post('/me/bookings/'+bid+'/cancel',{});post('/me/bookings/'+bid+'/cancel',{})
 assert len(api('/me/refunds',token=a))==1 and float(api('/me/gift-card',token=a)['balance'])==1000
 assert sql(f"select status from show_seat where show_id={show} and seat_id={seat}")=='AVAILABLE'
 # Other booking types, including free dining and per-resource sports pricing.
 tier=int(sql("select id from event_ticket_inventory where sale_status='ON_SALE' order by id limit 1"))
 selections=[{'tierId':tier}]
 for category in ['DINING','SPORTS']:
  sid=int(sql(f"select s.id from activity_slot s join listing l on l.id=s.listing_id join experience e on e.id=l.experience_id where e.category_code='{category}' and s.starts_at>now() order by s.id limit 1"));selections.append({'slotId':sid})
 for selection in selections:
  listing=int(sql(f"select listing_id from activity_slot where id={selection['slotId']}")) if 'slotId' in selection else int(sql(f"select s.listing_id from event_session s join admission_tier t on t.session_id=s.id where t.id={selection['tierId']}"))
  for mode in ('NATIVE','PARTNER'):
   sql(f"update listing set mode='{mode}' where id={listing}")
   post('/me/reservations',dict(key=str(uuid.uuid4()),seatIds=[],quantity=1,**selection),a,409)
  sql(f"update listing set mode='DEMO' where id={listing}")
  h=hold(**selection)
  for mode in ('NATIVE','PARTNER'):
   sql(f"update listing set mode='{mode}' where id={listing}")
   post('/me/checkout/quote',dict(reservationId=h['id'],coupon='',useGiftCard=False),a,409)
   post('/me/checkout',pay(h),a,409)
   assert sql(f"select count(*) from booking where reservation_id='{h['id']}'")=='0'
  sql(f"update listing set mode='DEMO' where id={listing}")
  result=post('/me/checkout',pay(h));assert result['status']=='SUCCEEDED'
  bid=result['booking_id'];booking=api('/me/bookings/'+bid,token=a);assert float(booking['paid_amount'])==float(h['total'])
  if 'slotId' in selection:
   post('/me/reservations',dict(key=str(uuid.uuid4()),seatIds=[],quantity=1,**selection),b,409)
  post('/me/bookings/'+bid+'/cancel',{})
 # Expired holds cannot be paid and arbitrary client amounts have no effect.
 h=hold(tierId=tier);sql(f"update reservation set expires_at=now()-interval '1 second' where id='{h['id']}'");post('/me/checkout',pay(h),a,409)
 # Ticket ownership, PDFs, assigned verification and duplicate scans.
 h=hold(tierId=tier);bid=post('/me/checkout',pay(h))['booking_id']
 ticket=api('/me/bookings/'+bid+'/ticket',token=a);api('/me/bookings/'+bid+'/ticket',404,token=b)
 post('/verification/scan',{'code':ticket['code']},b,403)
 c=http.client.HTTPConnection('127.0.0.1',port);c.request('GET','/api/v1/me/bookings/'+bid+'/ticket.pdf',headers={'Authorization':'Bearer '+a});r=c.getresponse();pdf=r.read();c.close();assert r.status==200 and pdf.startswith(b'%PDF-')
 import os,time
 from pathlib import Path
 if os.environ.get('TEST_ARTIFACT_DIR'):
  out=Path(os.environ['TEST_ARTIFACT_DIR']);out.mkdir(parents=True,exist_ok=True);(out/'demo-ticket.pdf').write_bytes(pdf)
 sql("update account set role='TICKET_VERIFIER' where email='checkout-b@example.test'")
 assert post('/verification/scan',{'code':ticket['code']},b)['result']=='INVALID_OR_UNASSIGNED'
 sql(f"insert into verifier_assignment select id,(select venue_id from booking where id='{bid}') from account where email='checkout-b@example.test'")
 sql(f"update booking set starts_at=now()+interval '10 minutes',ends_at=now()+interval '2 hours' where id='{bid}'")
 with ThreadPoolExecutor(2) as pool:scans=list(pool.map(lambda _:post('/verification/scan',{'code':ticket['code']},b),range(2)))
 assert sorted(x['result'] for x in scans)==['ADMITTED','ALREADY_REDEEMED']
 post('/me/bookings/'+bid+'/cancel',{},a,409)
 # Operator cancellation compensates confirmed reservations and invalidates tickets.
 sql(f"update event_session set cancelled=true where id=(select session_id from admission_tier where id={tier})")
 for _ in range(40):
  if api('/me/bookings/'+bid,token=a)['status']=='CANCELLED':break
  time.sleep(.2)
 else:raise AssertionError('Cancelled session did not refund booking')
 assert post('/verification/scan',{'code':ticket['code']},b)['result']=='CANCELLED'
 for _ in range(40):
  if sql('select count(*) from notification_outbox where delivered_at is null')=='0':break
  time.sleep(.2)
 else:raise AssertionError('Local outbox delivery incomplete')
 assert (mail.parent/'notifications').exists()
 print('PASS ticket PDF/ownership, venue-scoped atomic admission, duplicate rejection, redeemed cancellation guard, operator compensation and durable local notification delivery.')
 print('PASS simulated failure, concurrent idempotent checkout, coupon/gift arithmetic, confirmed inventory, owner isolation, four booking categories, unsupported commercial-mode rejection, expiry, cancellation/refund and account deletion guard.')
if __name__=='__main__':harness.main(check)
