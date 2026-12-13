"""Small, bounded read-only benchmark on disposable local demo data."""
import http.client
import json
import time
from concurrent.futures import ThreadPoolExecutor
import test_identity as harness


def check(port, mail):
    routes = ['/api/v1/discovery/listings?city=delhi&size=8',
              '/api/v1/discovery/listings?city=mumbai&category=MOVIES',
              '/api/v1/discovery/listings?city=pune&q=tennis',
              '/api/v1/discovery/listings?city=noida&sort=price']
    def fetch(index):
        conn = http.client.HTTPConnection('127.0.0.1', port, timeout=10)
        start = time.perf_counter()
        try:
            conn.request('GET', routes[index % len(routes)])
            response = conn.getresponse()
            data = json.loads(response.read())
            if response.status != 200 or not data.get('items'):
                raise RuntimeError('Unexpected discovery response')
            return (time.perf_counter()-start)*1000
        finally:
            conn.close()
    for i in range(len(routes)):
        fetch(i)
    with ThreadPoolExecutor(4) as pool:
        start = time.perf_counter()
        times = sorted(pool.map(fetch,range(100)))
        elapsed = time.perf_counter()-start
    print(f'100 successful discovery requests, 4 workers, {100/elapsed:.1f} requests/s, '
          f'p50 {times[49]:.1f} ms, p95 {times[94]:.1f} ms, maximum {times[-1]:.1f} ms.')


if __name__ == '__main__':
    harness.main(check)
