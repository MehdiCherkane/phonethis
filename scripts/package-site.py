"""Prepare the static website after running :app:assembleRelease in android/."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import secrets
import subprocess
from tempfile import TemporaryDirectory
from zipfile import ZIP_DEFLATED, ZipFile

root = Path(__file__).resolve().parents[1]
out = root / 'website/downloads'
keys = root / '.signing'
store = keys / 'phonethis.p12'
password = keys / 'password'
release = root / 'android/app/build/outputs/apk/release'
extension = root / 'extension'
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--init-key', action='store_true', help='Only for the very first release')
options = parser.parse_args()
sdk = os.environ.get('ANDROID_HOME') or os.environ.get('ANDROID_SDK_ROOT')
if not sdk:
    sdk = next(line.split('=', 1)[1] for line in (root / 'android/local.properties').read_text().splitlines()
               if line.startswith('sdk.dir='))
tools = Path(sdk) / 'build-tools/36.0.0'
manifest = json.loads((extension / 'manifest.json').read_text())
metadata, = json.loads((release / 'output-metadata.json').read_text())['elements']
if manifest['version'] != metadata['versionName'] or not re.fullmatch(
        r'(?:0|[1-9][0-9]{0,4})(?:[.](?:0|[1-9][0-9]{0,4})){2}', manifest['version']
) or any(int(n) > 65535 for n in manifest['version'].split('.')):
    raise SystemExit('Android and extension must use the same numeric x.y.z release version.')
unsigned = release / metadata['outputFile']
if not unsigned.name.endswith('-unsigned.apk') or not unsigned.is_file():
    raise SystemExit('Build the unsigned Android release before packaging.')

if options.init_key:
    keys.mkdir(mode=0o700, exist_ok=False)
    previous_mask = os.umask(0o077)
    password.write_text(secrets.token_hex(32) + '\n')
    subprocess.run(['keytool', '-genkeypair', '-keystore', store, '-storetype', 'PKCS12',
                    '-alias', 'phonethis', '-keyalg', 'RSA', '-keysize', '3072', '-validity', '12000',
                    '-dname', 'CN=PhoneThis', '-storepass:file', password], check=True)
    os.umask(previous_mask)
if not (store.exists() and password.exists()):
    raise SystemExit('Restore the original private .signing folder before packaging updates.')

out.mkdir(exist_ok=True)
with TemporaryDirectory(dir=out.parent) as temp:
    tmp = Path(temp)
    apk = tmp / 'PhoneThis.apk'
    subprocess.run([tools/'apksigner', 'sign', '--ks', store, '--ks-pass', 'file:' + str(password),
                    '--out', apk, unsigned], check=True)
    subprocess.run([tools/'apksigner', 'verify', '--Werr', apk], check=True, stdout=subprocess.DEVNULL)
    archive = tmp / 'PhoneThis-extension.zip'
    with ZipFile(archive, 'w', ZIP_DEFLATED) as z:
        z.write(root / 'LICENSE', 'LICENSE')
        z.write(extension / 'manifest.json', 'manifest.json')
        for folder in ['src', 'icons', 'fonts']:
            for file in sorted((extension/folder).rglob('*')):
                if file.is_file() and not file.is_symlink() and not file.name.startswith('.'):
                    z.write(file, file.relative_to(extension))
    data = {}
    for file, version in [(apk, metadata['versionName']), (archive, manifest['version'])]:
        with file.open('rb') as f:
            data[file.name] = dict(version=version, bytes=file.stat().st_size,
                                  sha256=hashlib.file_digest(f, 'sha256').hexdigest())
    info = tmp / 'release.json'
    info.write_text(json.dumps(data, indent=2)+'\n')
    index = out.parent / 'index.html'
    release_label = f"v{metadata['versionName']} · {apk.stat().st_size / 2**20:.1f} MiB"
    html, count = re.subn('<span data-release>[^<]*</span>', f'<span data-release>{release_label}</span>',
                          index.read_text())
    if count != 1:
        raise SystemExit('Expected one version label on the download page.')
    for file in [apk, archive, info]:
        file.chmod(0o644)
        file.replace(out / file.name)
    index.write_text(html)
    print((out / 'release.json').read_text())
