"""Verify real-venue separation and safe, owner-scoped auditorium media upload."""
import http.client,json,secrets,subprocess,struct,zlib
import test_identity as harness

def check(port,mail):
 def api(path,expected=200,method='GET',body=None,token=None,content_type='application/json',raw=False):
  c=http.client.HTTPConnection('127.0.0.1',port,timeout=15)
  headers={'X-DistrictX-Request':'1','Content-Type':content_type}
  if token:headers['Authorization']='Bearer '+token
  try:
   c.request(method,'/api/v1'+path,body if isinstance(body,bytes) else json.dumps(body) if body is not None else None,headers)
   r=c.getresponse();data=r.read();assert r.status==expected,(path,r.status,data[:200]);return data if raw else json.loads(data) if data else None
  finally:c.close()
 def sql(s):return subprocess.check_output(['psql',*harness.pg,'-XAt','-v','ON_ERROR_STOP=1','-d',harness.db,'-c',s],text=True).strip()
 def user(email):
  pw=secrets.token_urlsafe(20);api('/auth/register',202,'POST',dict(email=email,password=pw,displayName='Media test'))
  code=next(p.read_text().split('Token: ')[1].strip() for p in mail.glob('verify-*.txt') if email in p.read_text());api('/auth/verify',204,'POST',dict(token=code))
  return api('/auth/login',200,'POST',dict(email=email,password=pw))['accessToken']
 a,b=user('media-a@example.test'),user('media-b@example.test')
 screen=int(sql('select min(id) from screen'))
 show=int(sql(f'select min(id) from movie_show where screen_id={screen}'))
 venues=api('/cinema/directory?city=greater-noida');assert len(venues)==8 and all(v['sourceUrl'].startswith('https://') for v in venues)
 assert len(api('/cinema/directory?city=delhi')) == 2
 assert not api('/cinema/directory?city=unknown-city')
 assert sql("select count(*) from cinema_directory d join venue v on v.name=d.name join cinema ci on ci.venue_id=v.id")=='0'
 def png(w=128,h=64):
  def chunk(tag,data):return struct.pack('!I',len(data))+tag+data+struct.pack('!I',zlib.crc32(tag+data)&0xffffffff)
  return b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('!2I5B',w,h,8,2,0,0,0))+chunk(b'IDAT',zlib.compress((b'\0'+bytes([80,40,120])*w)*h))+chunk(b'IEND',b'')
 def upload(expected=201,who=a,kind='PHOTO',image=None,rights='true'):
  boundary='districtx-'+secrets.token_hex(12)
  fields={'kind':kind,'caption':'Auditorium fixture','credit':'Test generated image','capturedOn':'2026-01-01','rightsConfirmed':rights}
  parts=[f'--{boundary}\r\nContent-Disposition: form-data; name="{k}"\r\n\r\n{v}\r\n'.encode() for k,v in fields.items()]
  parts += [f'--{boundary}\r\nContent-Disposition: form-data; name="file"; filename="fixture.png"\r\nContent-Type: image/png\r\n\r\n'.encode(),png() if image is None else image,f'\r\n--{boundary}--\r\n'.encode()]
  return api(f'/cinema-management/screens/{screen}/media',expected,'POST',b''.join(parts),who,'multipart/form-data; boundary='+boundary)
 upload(403)
 sql("update account set role='CINEMA_MANAGER'")
 sql(f"update cinema set manager_id=(select id from account where email='media-a@example.test') where venue_id=(select cinema_id from screen where id={screen})")
 upload(404,who=b);upload(400,rights='false');upload(400,image=b'<script>alert(1)</script>');upload(400,kind='PANORAMA',image=png(128,128));upload(400,image=png(16,16))
 photo=upload();panorama=upload(kind='PANORAMA')
 assert len(api(f'/cinema/shows/{show}/media'))==2
 data=api('/cinema/media/'+photo['id'],raw=True);assert data.startswith(b'\xff\xd8')
 assert not api(f'/cinema/screens/{screen+1}/media')
 api(f'/cinema-management/screens/{screen}/media/'+photo['id'],404,'DELETE',token=b)
 assert len(api(f'/cinema/screens/{screen}/media'))==2
 api(f'/cinema-management/screens/{screen}/media/'+photo['id'],204,'DELETE',token=a)
 api('/cinema/media/'+photo['id'],404)
 assert api(f'/cinema/screens/{screen}/media')[0]['kind']=='PANORAMA'
 print('Passed directory separation, role/owner checks, image validation, panorama ratio, screen association, JPEG serving and removal.')
if __name__=='__main__':harness.main(check)
