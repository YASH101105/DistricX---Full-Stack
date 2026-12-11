"""Create a private PostgreSQL custom-format backup using standard PG* settings."""
import argparse
import os
from pathlib import Path
import subprocess
import tempfile

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('destination', type=Path)
args = parser.parse_args()
destination = args.destination.resolve()
if destination.exists():
    parser.error('Destination already exists; choose a new filename')
temp = None
try:
    with tempfile.NamedTemporaryFile(dir=destination.parent, delete=False) as f:
        temp = Path(f.name)
    subprocess.run(['pg_dump', '--format=custom', '--no-owner', '--no-acl', '--file', str(temp)], check=True)
    # A hard link refuses to overwrite even if another writer created the target.
    os.link(temp, destination)
    print('Private database backup written: ' + str(destination))
finally:
    if temp is not None:
        temp.unlink(missing_ok=True)
