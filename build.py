"""Build a standalone Android DEX helper using the local Android SDK."""
from pathlib import Path
import os, subprocess, zipfile, shutil

ROOT = Path(__file__).resolve().parent
SDK = Path(os.environ.get('ANDROID_HOME', str(Path.home()/'AppData/Local/Android/Sdk')))
JAVA = Path(os.environ.get('JAVA_HOME', 'C:/Program Files/Java/jdk-21.0.9+10'))/'bin'
BUILD = Path('R:/Temp/vivo-refresh-rate/build')
BUILD.mkdir(parents=True, exist_ok=True)
CLASSES = BUILD/'classes'
if CLASSES.exists(): shutil.rmtree(CLASSES)
CLASSES.mkdir(exist_ok=True)
ANDROID = SDK/'platforms/android-36/android.jar'
subprocess.run([str(JAVA/'javac.exe'), '--release', '8', '-Xlint:-options', '-encoding', 'UTF-8', '-cp', str(ANDROID),
                '-d', str(CLASSES), *map(str, (ROOT/'src').rglob('*.java'))], check=True)
with zipfile.ZipFile(BUILD/'classes.jar', 'w') as jar:
    for item in CLASSES.rglob('*.class'):
        jar.write(item, item.relative_to(CLASSES).as_posix())
module = ROOT/'module'
module.mkdir(exist_ok=True)
subprocess.run([str(SDK/'build-tools/37.0.0/d8.bat'), '--lib', str(ANDROID), '--min-api', '29',
                '--output', str(BUILD), str(BUILD/'classes.jar')], check=True)
with zipfile.ZipFile(module/'refreshctl.jar', 'w', zipfile.ZIP_DEFLATED) as jar:
    jar.write(BUILD/'classes.dex', 'classes.dex')
print(module/'refreshctl.jar')
dist = ROOT/'dist'
dist.mkdir(exist_ok=True)
for name in ['LICENSE', 'README.md', 'THIRD_PARTY.md']:
    shutil.copy2(ROOT/name, module/name)
release = dict(line.split('=', 1) for line in (module/'module.prop').read_text('utf-8').splitlines() if '=' in line)['version']
output = dist/f'vivo-refresh-rate-{release}.zip'
with zipfile.ZipFile(output, 'w', zipfile.ZIP_DEFLATED) as archive:
    for item in sorted(module.rglob('*')):
        if item.is_file():
            info = zipfile.ZipInfo(item.relative_to(module).as_posix())
            info.create_system = 3; info.compress_type = zipfile.ZIP_DEFLATED
            info.external_attr = (0o100755 if item.suffix == '.sh' else 0o100644) << 16
            archive.writestr(info, item.read_bytes())
print(output)
