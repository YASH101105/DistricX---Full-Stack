"""Administrative authorization, assignment and support ownership checks."""
import http.client,json,secrets,subprocess,uuid,os,sys,stat
import test_identity as harness

def check(port,mail):
 def sql(s):return subprocess.check_output(['psql',*harness.pg,'-XAt','-v','ON_ERROR_STOP=1','-d',harness.db,'-c',s],text=True).strip()
 def api(path,status=200,body=None,token=None,method='GET'):
  c=http.client.HTTPConnection('127.0.0.1',port,timeout=15);headers={'Content-Type':'application/json','X-DistrictX-Request':'1'}
  if token:headers['Authorization']='Bearer '+token
  c.request(method,'/api/v1'+path,json.dumps(body) if body is not None else None,headers);r=c.getresponse();raw=r.read();c.close();assert r.status==status,(path,r.status,raw[:300]);return json.loads(raw) if raw else None
 def user(email):
  pw=secrets.token_urlsafe(24);api('/auth/register',202,dict(email=email,password=pw,displayName='Operations tester'),method='POST');code=next(p.read_text().split('Token: ')[1].strip() for p in mail.glob('verify-*.txt') if email in p.read_text());api('/auth/verify',204,{'token':code},method='POST');return api('/auth/login',body=dict(email=email,password=pw),method='POST')['accessToken'],sql(f"select id from account where email='{email}'")
 a,aid=user('admin@example.test');b,bid=user('manager@example.test');c,cid=user('customer@example.test')
 api('/admin/users',403,token=c);api('/support/cases',403,token=c);api('/business/bookings',403,token=c)
 local_env={**os.environ,'PGHOST':harness.host,'PGPORT':harness.pgport,'PGUSER':harness.user,'PGDATABASE':harness.db}
 bootstrap=[sys.executable,str(harness.ROOT/'scripts/bootstrap_admin.py'),'admin@example.test']
 subprocess.run(bootstrap,env=local_env,check=True,stdout=subprocess.DEVNULL)
 assert subprocess.run(bootstrap,env=local_env,capture_output=True).returncode!=0
 api('/admin/users/'+aid+'/role',409,{'role':'CUSTOMER'},a,'PUT')
 api('/admin/users/'+bid+'/role',body={'role':'RESTAURANT_MANAGER'},token=a,method='PUT')
 venue=int(sql("select venue_id from activity_venue where category='DINING' order by venue_id limit 1"))
 api('/admin/assignments',body=dict(accountId=bid,venueId=venue,kind='CINEMA'),token=a,method='POST',status=409)
 api('/admin/assignments',body=dict(accountId=bid,venueId=venue,kind='ACTIVITY'),token=a,method='POST')
 assert api('/activity-management/venues',token=b)[0]['venue_id']==venue
 other=int(sql(f'select venue_id from activity_venue where venue_id<>{venue} limit 1'));api('/activity-management/venues/'+str(other),404,token=b)
 sid=int(sql(f'select s.id from activity_slot s join bookable_resource r on r.id=s.resource_id where r.venue_id={venue} and s.starts_at>now() order by s.id limit 1'))
 hold=api('/me/reservations',body=dict(key=str(uuid.uuid4()),slotId=sid,seatIds=[],quantity=2),token=c,method='POST')
 booking=api('/me/checkout',body=dict(key=str(uuid.uuid4()),reservationId=hold['id'],coupon='',useGiftCard=False,simulateFailure=False),token=c,method='POST')['booking_id']
 assert len(api('/business/bookings',token=b))==1
 api('/admin/users/'+bid+'/role',body={'role':'SPORTS_VENUE_MANAGER'},token=a,method='PUT')
 assert not api('/business/bookings',token=b)
 api('/activity-management/venues/'+str(venue),404,token=b)
 case=api('/me/support',body=dict(bookingId=booking,subject='Demo question',body='Help with my demo booking'),token=c,method='POST')['id']
 api('/me/support',404,dict(bookingId=booking,subject='Foreign booking',body='test'),b,'POST')
 assert not api('/me/support',token=b)
 api('/admin/users/'+bid+'/role',body={'role':'SUPPORT_AGENT'},token=a,method='PUT')
 assert len(api('/support/cases',token=b))==1
 api('/support/cases/'+case,body=dict(response='Resolved in this demo',resolved=True),token=b,method='PUT')
 assert api('/me/support',token=c)[0]['status']=='RESOLVED'
 api('/admin/users',403,token=b)
 assert api('/admin/overview',token=a)['accounts']==3 and len(api('/admin/audit',token=a))>=5
 api('/me/bookings/'+booking+'/review',409,dict(rating=5,body='Too early'),c,'PUT')
 backup=mail.parent/'verification.dump'
 command=[sys.executable,str(harness.ROOT/'scripts/backup_database.py'),str(backup)]
 subprocess.run(command,env=local_env,check=True,stdout=subprocess.DEVNULL)
 assert stat.S_IMODE(backup.stat().st_mode)==0o600
 assert subprocess.run(command,env=local_env,capture_output=True).returncode!=0
 restored=harness.db+'_restore'
 subprocess.run(['createdb',*harness.pg,restored],check=True)
 try:
  subprocess.run(['pg_restore',*harness.pg,'--exit-on-error','--no-owner','--no-acl','-d',restored,str(backup)],check=True)
  count=subprocess.check_output(['psql',*harness.pg,'-XAt','-d',restored,'-c','select count(*) from booking'],text=True).strip()
  assert count==sql('select count(*) from booking')
 finally:subprocess.run(['dropdb',*harness.pg,restored],check=True)
 print('PASS first-admin bootstrap, duplicate bootstrap denial, private backup, overwrite protection and restoration into a new database.')
 print('PASS admin isolation, last-superadmin guard, role-gated assignment, manager ownership and role revocation, support isolation, audit and premature review rejection.')
if __name__=='__main__':harness.main(check)
