"""Run the HTTP regression suites sequentially on disposable local databases."""
import os
from pathlib import Path
import subprocess
import sys

ROOT = Path(__file__).resolve().parent
SUITES = ('identity', 'cinema', 'events', 'reservations', 'cinema_media',
          'directory_gallery', 'activities', 'inventory_updates', 'checkout', 'operations', 'multi_instance',
          'waitlist', 'personalization', 'reports')
for suite in SUITES:
    print('Running ' + suite, flush=True)
    subprocess.run([sys.executable, str(ROOT / ('test_' + suite + '.py'))], check=True)

# Discovery also gets an isolated migrated database instead of depending on a preview.
import test_identity as harness
import test_discovery
def discovery(port, mail):
    test_discovery.base = f'http://127.0.0.1:{port}/api/v1/discovery/'
    test_discovery.check()
harness.main(discovery)
if os.environ.get('REDIS_SERVER'):
    subprocess.run([sys.executable, str(ROOT / 'test_realtime_redis.py')], check=True)
else:
    print('Optional Redis outage suite skipped: set REDIS_SERVER to a local executable.')
print('All requested HTTP regression suites passed.', flush=True)
