"""Optional Redis hints, outage fallback and recovery with an isolated Redis process."""
import os,socket,subprocess,time,http.client,json
from pathlib import Path
import test_identity as harness
redis=os.environ.get('REDIS_SERVER')
if not redis:raise SystemExit('Set REDIS_SERVER to a local redis-server executable')
with socket.socket() as s:s.bind(('127.0.0.1',0));redisport=s.getsockname()[1]
os.environ.update(REDIS_ENABLED='true',REDIS_PORT=str(redisport),DISTRICTX_REDIS_RECONNECT_MS='1000')
process=None

def start():
 global process
 process=subprocess.Popen([redis,'--bind','127.0.0.1','--port',str(redisport),'--save','','--appendonly','no'],stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
 time.sleep(.4)
def stop():
 global process
 if process:process.terminate();process.wait(timeout=5);process=None

def check(port,mail):
 def sql(q):return subprocess.check_output(['psql',*harness.pg,'-XAt','-v','ON_ERROR_STOP=1','-d',harness.db,'-c',q],text=True).strip()
 show=int(sql('select id from movie_show order by id limit 1'))
 c=http.client.HTTPConnection('127.0.0.1',port,timeout=10);c.request('GET',f'/api/v1/cinema/shows/{show}/stream');r=c.getresponse();assert r.status==200
 def event():
  lines=[]
  while True:
   raw=r.readline();assert raw,'stream closed'
   line=raw.decode().strip()
   if not line and lines:return '\n'.join(lines)
   if line:lines.append(line)
 assert 'event:inventory' in event()
 # A different publisher's hint proves Redis subscription reaches the browser stream.
 def hint():
  cmd=[str(Path(redis).with_name('redis-cli')),'-p',str(redisport),'PUBLISH','districtx:inventory',f'test-other-node|cinema:{show}']
  for _ in range(15):
   result=subprocess.check_output(cmd,text=True).strip()
   if result.isdigit() and int(result)>0:return
   time.sleep(.3)
  raise AssertionError('Redis subscriber did not recover')
 hint();assert 'event:invalidate' in event()
 stop()
 sql(f'update show_seat set price_inr=price_inr where show_id={show}')
 assert 'event:inventory' in event()
 h=http.client.HTTPConnection('127.0.0.1',port);h.request('GET','/actuator/health');hr=h.getresponse();assert hr.status==200 and json.loads(hr.read())['status']=='UP';h.close()
 start();hint()
 for _ in range(4):
  if 'event:invalidate' in event():break
 else:raise AssertionError('No recovered hint')
 r.close();c.close()
 print('PASS Redis hints from another publisher, outage-safe PostgreSQL updates, healthy core during outage and Redis reconnection.')
try:
 start();harness.main(check)
finally:stop()
