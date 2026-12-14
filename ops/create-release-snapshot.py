"""Copy tracked and non-ignored release files, including uncommitted work, without build/IDE state."""
import hashlib
import json
from pathlib import Path
import shutil
import subprocess

root = Path(__file__).resolve().parents[1]
target = root / '.local-builds' / 'phase6-release-snapshot'
if target.exists():
    raise SystemExit('Snapshot already exists; select a new explicit verification directory rather than overwriting it.')
paths = subprocess.check_output(['git', 'ls-files', '-z', '--cached', '--others', '--exclude-standard'], cwd=root).decode().split('\0')
manifest = {}
for name in sorted(set(filter(None, paths))):
    # Prior npm audit output is evidence, not an input dependency.
    if name.startswith('frontend/phase6-') and name.endswith('.json'):
        continue
    source = root / name
    if not source.is_file():
        raise SystemExit(f'Release input missing: {name}')
    destination = target / name
    destination.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(source, destination)
    digest = hashlib.sha256(source.read_bytes()).hexdigest()
    if hashlib.sha256(destination.read_bytes()).hexdigest() != digest:
        raise SystemExit(f'Snapshot mismatch: {name}')
    manifest[name] = digest
for forbidden in ['target', 'frontend/node_modules', '.idea', '.env', '.git']:
    if (target / forbidden).exists():
        raise SystemExit(f'Forbidden local state copied: {forbidden}')
(target.parent / 'phase6-release-manifest.json').write_text(json.dumps(manifest, indent=2), encoding='utf-8')
print(json.dumps({'snapshot': str(target), 'verifiedFiles': len(manifest), 'targetPresent': False, 'nodeModulesPresent': False}))
