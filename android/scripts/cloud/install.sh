#!/usr/bin/env bash
# Android cloud toolchain for Project Renaissance. No signing credentials are needed.
# For a dedicated Linux cloud workspace. Read android/docs/next-codex.md first.
set -eo pipefail
umask 077
cd /workspace/UnlimitNOW/android
export D=/workspace/android-tools
mkdir -p "$D"
export ANDROID_HOME=$D/sdk ANDROID_USER_HOME=$D/user GRADLE_USER_HOME=$D/gradle CARGO_HOME=$D/cargo RUSTUP_HOME=$D/rustup JAVA_HOME=$D/jdk21
export PATH=$JAVA_HOME/bin:$CARGO_HOME/bin:$ANDROID_HOME/cmake/3.22.1/bin:$ANDROID_HOME/platform-tools:$PATH
export CARGO_BUILD_JOBS=3

jdk() {
  [ -x "$D/jdk$1/bin/javac" ] && return 0
  file=OpenJDK${1}U-jdk_x64_linux_hotspot_${2}_2.tar.gz
  u=https://github.com/adoptium/temurin$1-binaries/releases/download/jdk-$2%2B2/$file
  (cd "$D"
   curl -fsSL --retry 2 "$u.sha256.txt" -o "$file.sha"
   curl -fsSL --retry 2 "$u" -o "$file"
   sha256sum -c "$file.sha"
   mkdir -p "jdk$1"
   tar xf "$file" --strip-components=1 -C "jdk$1")
}
jdk 21 21.0.13.1
jdk 17 17.0.21.1

cp "$JAVA_HOME/lib/security/cacerts" "$D/cacerts.next"
for cert in /usr/local/share/ca-certificates/*.crt; do
[ -f "$cert" ] || continue
keytool -importcert -noprompt -alias "local-$(basename "$cert")" -keystore "$D/cacerts.next" -storepass changeit -file "$cert"
done
mv "$D/cacerts.next" "$D/cacerts"
echo '3b8a25775a69158b5ad2b1d17a80a88dc7b40a352a73eb27d06c612a7ce68e98  gradle/wrapper/gradle-wrapper.jar' | sha256sum -c -
if [ ! -x "$D/gradle-9.8.2/bin/gradle" ]; then
(cd "$D"
curl -fsSL --retry 2 https://services.gradle.org/distributions/gradle-9.8.2-bin.zip -o gradle.zip
echo '21bd5da2de49b642904077f38c0efdc7778e92b3ed0889392dca61b97e389607  gradle.zip' | sha256sum -c -
unzip -qo gradle.zip)
fi
python3 - <<'PY'
import hashlib,os
from pathlib import Path
from zipfile import ZipFile
d=Path(os.environ['D'])
url='https://services.gradle.org/distributions/gradle-9.8.2-bin.zip'
n=int(hashlib.md5(url.encode()).hexdigest(),16)
s=''
while n:
 n,r=divmod(n,36)
 s='0123456789abcdefghijklmnopqrstuvwxyz'[r]+s
dest=d/'gradle/wrapper/dists/gradle-9.8.2-bin'/s
dest.mkdir(parents=True,exist_ok=True)
z=dest/'gradle-9.8.2-bin.zip'
if not z.exists() and not (dest/'gradle-9.8.2-bin.zip.ok').exists():
 assert hashlib.sha256((d/'gradle.zip').read_bytes()).hexdigest()=='21bd5da2de49b642904077f38c0efdc7778e92b3ed0889392dca61b97e389607'
 z.hardlink_to(d/'gradle.zip')
PY
./gradlew --version
sdkpkg() (
set -e
cd "$D"
mkdir -p sys-img/android
[ -f "sdk/$1/source.properties" ] && exit 0
if ! echo "$3  $2" | sha1sum --status -c - 2>/dev/null; then
  curl -fSLs --retry 2 "https://dl.google.com/android/repository/$2" -o "$2.part"
  echo "$3  $2.part" | sha1sum -c -
  mv "$2.part" "$2"
fi
mkdir -p "sdk/$1"
t=$(mktemp -d "$D/pkg.XXXXXX")
unzip -qo "$2" -d "$t"
cp -al "$t/$4/." "sdk/$1/"
)
sdkpkg cmake/3.22.1 cmake-3.22.1-linux.zip fd0a48b4a758310df8c7aa51f59840ed48fe7ed8 .
sdkpkg platforms/android-37.0 platform-37.0_r02.zip ed8ebf7f8822a4de5686d427f237d2fa30ff7410 'android-37.0'
sdkpkg build-tools/37.0.0 build-tools_r37_linux.zip 70954e99f4c3d9d46ee70fa32624672fe7cd6ebe android-37.0
sdkpkg ndk/28.2.13676358 android-ndk-r28c-linux.zip a7b54a5de87fecd125a17d54f73c446199e72a64 android-ndk-r28c
sdkpkg platform-tools platform-tools_r37.0.4-linux.zip ea47cb02c83c6194957d618fe62c3d68bccd7f38 platform-tools
sdkpkg cmdline-tools/latest commandlinetools-linux-17093898_latest.zip 004febf4fc1c08a429c3a8bb9811ce5b48c69652 cmdline-tools

sdkpkg build-tools/36.0.0 build-tools_r36_linux.zip b0b6376977657e8ad9b969bacf4093601da2c6fb android-16
sdkpkg emulator emulator-linux_x64-16970787.zip 5f7314368fc6c05c937f6991bb4106214dc389e7 emulator
sdkpkg system-images/android-37.0/default/x86_64 sys-img/android/x86_64-37.0_r06.zip 8842a57a6b146423debb46c1496a9c0986aa1b9e x86_64
curl -fsSL https://dl.google.com/android/repository/repository2-4.xml -o "$D/repo4.xml"
curl -fsSL https://dl.google.com/android/repository/sys-img/android/sys-img2-3.xml -o "$D/sysimg.xml"
python3 - <<'PY'
from pathlib import Path
from xml.dom.minidom import parse
import os
d=Path(os.environ['D'])
for name,path,sha in [('repo4','emulator','5f7314368fc6c05c937f6991bb4106214dc389e7'),('repo4','ndk;28.2.13676358','a7b54a5de87fecd125a17d54f73c446199e72a64'),('repo4','cmake;3.22.1','fd0a48b4a758310df8c7aa51f59840ed48fe7ed8'),('repo4','platforms;android-37.0','ed8ebf7f8822a4de5686d427f237d2fa30ff7410'),('sysimg','system-images;android-37.0;default;x86_64','8842a57a6b146423debb46c1496a9c0986aa1b9e')]:
 out=d/'sdk'/path.replace(';','/')/'package.xml'
 if out.exists(): continue
 doc=parse(str(d/(name+'.xml')))
 pkg=next(p for p in doc.getElementsByTagName('remotePackage') if p.getAttribute('path')==path and sha in p.toxml())
 lic=next(l for l in doc.getElementsByTagName('license') if l.getAttribute('id')==pkg.getElementsByTagName('uses-license')[0].getAttribute('ref'))
 for tag in ['archives','channelRef','dependencies']:
  for item in pkg.getElementsByTagName(tag): pkg.removeChild(item)
 attrs=' '.join(f'{k}="{v}"' for k,v in doc.documentElement.attributes.items() if k.startswith('xmlns:'))
 out.write_text('<r:repository xmlns:r="http://schemas.android.com/repository/android/common/02" '+attrs+'>'+lic.toxml()+pkg.toxml().replace('remotePackage','localPackage')+'</r:repository>')
PY
export ANDROID_AVD_HOME=$ANDROID_USER_HOME/avd
mkdir -p "$ANDROID_AVD_HOME"

(
cd "$D"
if [ ! -x "$CARGO_HOME/bin/rustup" ]; then
url=https://static.rust-lang.org/rustup/dist/x86_64-unknown-linux-gnu/rustup-init
curl -fsSL "$url" -o rustup-init
curl -fsSL "$url.sha256" -o rustup.sha
sha256sum -c rustup.sha
chmod +x rustup-init
./rustup-init -y --no-modify-path --profile minimal --default-toolchain 1.100.1
fi
rustup default 1.100.1
rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android i686-linux-android
)
cat > $D/activate.sh <<'ACTIVATE'
cd /workspace/UnlimitNOW/android
export D=/workspace/android-tools
mkdir -p "$D"
export ANDROID_HOME=$D/sdk ANDROID_USER_HOME=$D/user GRADLE_USER_HOME=$D/gradle CARGO_HOME=$D/cargo RUSTUP_HOME=$D/rustup JAVA_HOME=$D/jdk21
export PATH=$JAVA_HOME/bin:$CARGO_HOME/bin:$ANDROID_HOME/cmake/3.22.1/bin:$ANDROID_HOME/platform-tools:$PATH
export CARGO_BUILD_JOBS=3
export PATH=$D/gradle-9.8.2/bin:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/emulator:$ANDROID_HOME/build-tools/37.0.0:$PATH
export CARGO=$CARGO_HOME/bin/cargo
mkdir -p "$GRADLE_USER_HOME" "$ANDROID_USER_HOME"
python3 - <<'PY'
import os, tempfile, urllib.parse
d=os.environ['D']
with tempfile.NamedTemporaryFile('w', dir=d+'/gradle', delete=False) as f:
 print('org.gradle.java.installations.paths='+d+'/jdk17,'+d+'/jdk21',file=f)
 print('org.gradle.workers.max=3',file=f)
 print('systemProp.javax.net.ssl.trustStore='+d+'/cacerts',file=f)
 if os.getenv('HTTPS_PROXY'):
  u=urllib.parse.urlsplit(os.environ['HTTPS_PROXY'])
  for protocol in ['http','https']:
   print('systemProp.'+protocol+'.proxyHost='+u.hostname,file=f)
   print('systemProp.'+protocol+'.proxyPort='+str(u.port or 80),file=f)
os.replace(f.name, d+'/gradle/gradle.properties')
PY
export ANDROID_AVD_HOME=$ANDROID_USER_HOME/avd
export JAVA_TOOL_OPTIONS="-Djavax.net.ssl.trustStore=$D/cacerts -Duser.home=$ANDROID_USER_HOME"

ACTIVATE
if [ ! -e /workspace/unlimit-env.sh ] && [ ! -L /workspace/unlimit-env.sh ]; then
  ln -s "$D/activate.sh" /workspace/unlimit-env.sh
fi
. "$D/activate.sh"
export ANDROID_AVD_HOME=$ANDROID_USER_HOME/avd
mkdir -p "$ANDROID_AVD_HOME"
if [ ! -f "$ANDROID_AVD_HOME/Unlimit37.ini" ]; then
echo no | avdmanager create avd -n Unlimit37 -k 'system-images;android-37.0;default;x86_64'
fi
cargo fetch --locked --manifest-path nvst/Cargo.toml --target aarch64-linux-android
