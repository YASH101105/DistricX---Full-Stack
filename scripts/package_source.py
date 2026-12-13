"""Build a source-only ZIP and verify its contents against the working tree."""
from pathlib import Path
import subprocess,zipfile
root=Path(__file__).resolve().parents[1]
target=root.parent/'DistrictX-Full-Stack.zip'
files=subprocess.check_output(['git','-C',str(root),'ls-files','-co','--exclude-standard','-z']).decode().split('\0')
blocked={'.git','node_modules','dist','target','__pycache__','playwright-report','test-results','.districtx-mail','.districtx-notifications'}
selected=[]
for name in sorted(set(files)):
 if not name:continue
 p=Path(name)
 if any(part in blocked for part in p.parts) or (p.name.startswith('.env') and p.name!='.env.example') or p.suffix in {'.pyc','.log','.dump','.backup'}:continue
 if (root/p).is_file() and not (root/p).is_symlink():selected.append(p)
with zipfile.ZipFile(target,'w',zipfile.ZIP_DEFLATED) as archive:
 for p in selected:archive.write(root/p,'DistrictX/'+p.as_posix())
with zipfile.ZipFile(target) as archive:
 assert archive.testzip() is None
 for p in selected:assert archive.read('DistrictX/'+p.as_posix())==(root/p).read_bytes()
print(f'Verified {len(selected)} source files; ZIP {target.stat().st_size:,} bytes: {target}')
