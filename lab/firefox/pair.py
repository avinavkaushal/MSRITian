"""Create an untracked temporary Firefox build using only the debug app's public key."""
import base64
import json
from pathlib import Path
import subprocess
from tempfile import mkdtemp

src = Path(__file__).resolve().parent / 'pilot'
key = subprocess.check_output(['adb','-d','exec-out','run-as','dev.acadence.sessioncheck',
                               'cat','files/pilot-public.b64'],text=True).strip()
if len(base64.b64decode(key,validate=True)) != 91:
    raise ValueError('Missing public pairing key')
dest = Path(mkdtemp(prefix='msritian-pilot-'))
manifest = json.loads((src/'manifest.json').read_text())
scripts = manifest['content_scripts'][0]['js']
parts = ['const receiverKey = '+json.dumps(key)+';'] + [(src/name).read_text() for name in scripts if name!='pair.js']
(dest/'course.js').write_text('(() => {\n'+'\n'.join(parts)+'\n})();')
manifest['content_scripts'][0]['js'] = ['course.js']
(dest/'background.js').write_text('\n'.join([parts[0],(src/'seal.js').read_text(),(src/'bridge.js').read_text()]))
manifest['background']['scripts'] = ['background.js']
(dest/'manifest.json').write_text(json.dumps(manifest))
print(dest)
