"""Verify public SSE revisions against a disposable PostgreSQL database."""
import http.client
import subprocess
import test_identity as harness

def check(port,mail):
 def sql(s):
  return subprocess.check_output(['psql',*harness.pg,'-XAt','-v','ON_ERROR_STOP=1','-d',harness.db,'-c',s],text=True).strip()
 for kind,table,path in [('cinema','movie_show','cinema/shows'),('event','event_session','events/sessions')]:
  ident=int(sql(f'select id from {table} order by id limit 1'))
  conn=http.client.HTTPConnection('127.0.0.1',port,timeout=8)
  conn.request('GET',f'/api/v1/{path}/{ident}/stream')
  response=conn.getresponse();assert response.status==200,response.status
  def event():
   lines=[]
   while True:
    raw=response.readline()
    assert raw, 'Stream closed before inventory event'
    line=raw.decode().strip()
    if not line and lines:return '\n'.join(lines)
    if line:lines.append(line)
  first=event();assert 'event:inventory' in first,first
  version=int(sql(f"select version from inventory_revision where kind='{kind}' and resource_id={ident}"))
  if kind=='cinema':sql(f'update show_seat set price_inr=price_inr where show_id={ident}')
  else:sql(f'update admission_tier set capacity=capacity where session_id={ident}')
  second=event();assert 'event:inventory' in second,second
  assert int(sql(f"select version from inventory_revision where kind='{kind}' and resource_id={ident}"))>version
  response.close();conn.close()
 print('PASS cinema/event SSE initial snapshot and committed inventory revision notifications (Redis disabled).')
if __name__=='__main__':harness.main(check)
