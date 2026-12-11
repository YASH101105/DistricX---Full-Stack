"""Dining/sports inventory and manager controls tested against actual PostgreSQL."""
import http.client,json,secrets,subprocess,uuid,datetime
from concurrent.futures import ThreadPoolExecutor
import test_identity as harness

def check(port,mail):
 def sql(s,ok=True):
  p=subprocess.run(['psql',*harness.pg,'-XAt','-v','ON_ERROR_STOP=1','-d',harness.db,'-c',s],text=True,capture_output=True)
  assert (p.returncode==0)==ok,(p.stdout,p.stderr);return p.stdout.strip()
 def api(path,status=200,body=None,token=None,method='GET'):
  c=http.client.HTTPConnection('127.0.0.1',port,timeout=15);headers={'Content-Type':'application/json','X-DistrictX-Request':'1'}
  if token:headers['Authorization']='Bearer '+token
  c.request(method,'/api/v1'+path,json.dumps(body) if body is not None else None,headers);r=c.getresponse();raw=r.read();c.close()
  assert r.status in (status if isinstance(status,tuple) else (status,)),(path,r.status,raw[:300])
  return r.status,json.loads(raw) if raw else None
 def user(email):
  pw=secrets.token_urlsafe(24);api('/auth/register',202,dict(email=email,password=pw,displayName='Activity test'),method='POST')
  code=next(p.read_text().split('Token: ')[1].strip() for p in mail.glob('verify-*.txt') if email in p.read_text());api('/auth/verify',204,{'token':code},method='POST')
  return api('/auth/login',body=dict(email=email,password=pw),method='POST')[1]['accessToken']
 a=user('activity-a@example.test');b=user('activity-b@example.test')
 for category in ['DINING','SPORTS']:
  listing=int(sql(f"select l.id from listing l join experience e on e.id=l.experience_id where e.category_code='{category}' order by l.id limit 1"))
  data=api('/activities/listings/'+str(listing))[1];assert data['dates']
  data=api('/activities/listings/'+str(listing)+'?date='+data['dates'][0])[1];slot=data['slots'][0];assert slot['status']=='AVAILABLE'
  if category=='DINING':assert data['menu'] and data['price_for_two']>0
  def body():return dict(key=str(uuid.uuid4()),slotId=slot['id'],seatIds=[],quantity=2)
  api('/me/reservations',401,body(),method='POST')
  api('/me/reservations',409,{**body(),'quantity':slot['capacity']+1},a,'POST') if slot['capacity']<10 else None
  with ThreadPoolExecutor(2) as pool:results=list(pool.map(lambda token:api('/me/reservations',(200,409),body(),token,'POST'),[a,b]))
  assert sorted(x[0] for x in results)==[200,409];winner=next(i for i,x in enumerate(results) if x[0]==200);token=[a,b][winner];h=results[winner][1]
  assert float(h['total'])==float(slot['price'])
  api('/me/reservations/'+h['id'],404,token=[a,b][1-winner])
  assert next(s for s in api('/activities/listings/'+str(listing)+'?date='+data['dates'][0])[1]['slots'] if s['id']==slot['id'])['status']=='HELD'
  api('/me/reservations/'+h['id'],token=token,method='DELETE')
  retry=body();h=api('/me/reservations',body=retry,token=a,method='POST')[1]
  assert api('/me/reservations',body=retry,token=a,method='POST')[1]['id']==h['id']
  sql(f"update reservation set expires_at=now()-interval '1 second' where id='{h['id']}'")
  assert api('/me/reservations/'+h['id'],token=a)[1]['status']=='EXPIRED'
  # The database rejects even direct overlapping schedule writes.
  sql(f"insert into activity_slot(resource_id,listing_id,starts_at,ends_at,price) select resource_id,listing_id,starts_at+interval '5 minutes',ends_at,price from activity_slot where id={slot['id']}",False)
  venue=int(sql(f'select venue_id from listing where id={listing}'))
  api('/activity-management/venues',403,token=a)
  role='RESTAURANT_MANAGER' if category=='DINING' else 'SPORTS_VENUE_MANAGER'
  sql(f"update account set role='{role}' where email='activity-a@example.test';update activity_venue set manager_id=(select id from account where email='activity-a@example.test') where venue_id={venue}")
  api('/activity-management/venues/'+str(venue),token=a)
  foreign=int(sql(f'select venue_id from activity_venue where venue_id<>{venue} limit 1'));api('/activity-management/venues/'+str(foreign),404,token=a)
  profile=dict(cuisineOrSport='Updated cuisine or sport',facilities='Accessible entrance',policy='Arrive 10 minutes early. DEMO only.',opensAt='07:00',closesAt='23:30',priceForTwo=950)
  base='/activity-management/venues/'+str(venue)
  api(base+'/profile',body=profile,token=a,method='PUT')
  assert api('/activities/listings/'+str(listing))[1]['facilities']=='Accessible entrance'
  api('/activity-management/venues/'+str(foreign)+'/profile',404,profile,a,'PUT')
  api(base+'/profile',400,{**profile,'opensAt':'23:50'},a,'PUT')
  api(base+'/profile',409,{**profile,'closesAt':'08:00'},a,'PUT')
  menu=dict(name='Fresh bowl',dietary='Vegetarian; contains dairy',price=299)
  if category=='DINING':
   item=api(base+'/menu',201,menu,a,'POST')[1]['id']
   assert any(m['id']==item for m in api('/activities/listings/'+str(listing))[1]['menu'])
   api('/activity-management/venues/'+str(foreign)+'/menu/'+str(item),404,token=a,method='DELETE')
   api(base+'/menu/'+str(item),token=a,method='DELETE')
   assert not any(m['id']==item for m in api('/activities/listings/'+str(listing))[1]['menu'])
  else:api(base+'/menu',400,menu,a,'POST')
  h=api('/me/reservations',body=body(),token=b,method='POST')[1]
  api('/activity-management/slots/'+str(slot['id']),token=a,method='DELETE')
  assert api('/me/reservations/'+h['id'],token=b)[1]['status']=='CANCELLED'
  sql("update account set role='CUSTOMER' where email='activity-a@example.test'")
 print('PASS dining/sports discovery, menus, guest limits, concurrent exclusive holds, server pricing, retry, expiry, cancellation, overlap constraints and manager ownership.')
if __name__=='__main__':harness.main(check)
