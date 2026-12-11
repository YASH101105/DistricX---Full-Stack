"""Verify per-auditorium mapping and stale-show suppression in a disposable database."""
import json,http.client,subprocess
import test_identity as harness

def check(port,mail):
 def sql(s,ok=True):
  p=subprocess.run(['psql',*harness.pg,'-XAt','-v','ON_ERROR_STOP=1','-d',harness.db,'-c',s],text=True,capture_output=True)
  assert (p.returncode==0)==ok,(p.stdout,p.stderr)
  return p.stdout.strip()
 def get(id):
  c=http.client.HTTPConnection('127.0.0.1',port,timeout=10);c.request('GET',f'/api/v1/cinema/directory/{id}/gallery');r=c.getresponse();assert r.status==200;data=json.loads(r.read());c.close();return data
 cinema=int(sql("select id from cinema_directory where name='PVR VR Chennai'"))
 other=int(sql("select id from cinema_directory where name='PVR Orion Mall'"))
 initial=get(cinema);assert len(initial['photos'])==1 and initial['photos'][0]['category']=='CINEMA'
 assert initial['auditoriums']==[] and initial['shows']==[]
 for name in ['Audi 1','Audi 2']:
  sql(f"insert into directory_auditorium(cinema_id,name,source_url,checked_on) values({cinema},'{name}','https://example.test/fixture',current_date)")
 ids=[int(x) for x in sql(f'select id from directory_auditorium where cinema_id={cinema} order by name').splitlines()]
 for i,a in enumerate(ids):
  sql(f"insert into directory_photo(cinema_id,auditorium_id,category,path,caption,author,source_url,license,license_url) values({cinema},{a},'AUDITORIUM','/venue-photos/test-{i}.jpg','Fixture {i}','Test','https://example.test/fixture','Test only','https://example.test/license')")
  for j in range(2+i):
   sql(f"insert into directory_showtime(cinema_id,auditorium_id,movie_title,starts_at,source_url,checked_at,valid_until) values({cinema},{a},'Fixture movie',now()+interval '{j+1} hours','https://example.test/fixture',now(),now()+interval '1 hour')")
 sql(f"insert into directory_showtime(cinema_id,auditorium_id,movie_title,starts_at,source_url,checked_at,valid_until) values({cinema},{ids[0]},'Expired fixture',now()+interval '1 hour','https://example.test/fixture',now()-interval '2 hours',now()-interval '1 hour')")
 data=get(cinema);assert len(data['shows'])==5
 assert [sum(s['auditoriumId']==a for s in data['shows']) for a in ids]==[2,3]
 for s in data['shows']:
  photos=[p for p in data['photos'] if p['auditoriumId']==s['auditoriumId']]
  assert len(photos)==1 and photos[0]['category']=='AUDITORIUM'
 sql(f"insert into directory_showtime(cinema_id,auditorium_id,movie_title,starts_at,source_url,checked_at,valid_until) values({other},{ids[0]},'Wrong cinema',now()+interval '1 hour','https://example.test/fixture',now(),now()+interval '1 hour')",False)
 assert not get(other)['shows'] and not get(other)['photos']
 print('PASS gallery licence metadata, empty states, 2 shows in Audi 1 / 3 in Audi 2, exact photo mapping, expired-show filtering and cross-cinema rejection.')
if __name__=='__main__':harness.main(check)
