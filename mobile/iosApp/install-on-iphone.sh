#!/usr/bin/env bash
# Prepares the app for your own iPhone on a Mac, with a free Apple ID: no Apple Developer Program, no push. From a
# copy of the repository on the Mac:
#   mobile/iosApp/install-on-iphone.sh https://<your server>/
# It needs Xcode, opened once with its iOS part installed. Everything else (Java, XcodeGen, the Kotlin compiler) is downloaded into
# mobile/iosApp/.tools, so deleting the repository's folder takes it off the Mac again. At the end it opens Xcode and
# says what to click. --no-open leaves Xcode closed (for CI).
# Written for the bash 3.2 that macOS has.
set -euo pipefail

XCODEGEN_VERSION=2.49.1
XCODEGEN_SHA256=85a9fc411a8d0c1679093b9cd56f6cc4d6b360758eb8a0819cc730e10730f63b
JDK_VERSION=21.0.13.1_2
JDK_SHA256_aarch64=48067f2b7c958ed104a9d8a5749be7d25220b0a356b4d2d1bcfaab3e16ad0b14
JDK_SHA256_x64=1b5eff1741bb83d32e2e19aade71452bb42e40f047c01d3e178d438304c9a26d

fail() { echo "$*" >&2; exit 1; }

OPEN=yes
SERVER=""
for arg in "$@"; do
  case "$arg" in
    --no-open) OPEN=no ;;
    *) SERVER="$arg" ;;
  esac
done
[ -n "$SERVER" ] || fail "Usage: install-on-iphone.sh https://<your server>/"
[[ "$SERVER" =~ ^https://[A-Za-z0-9.-]+(:[0-9]+)?/?$ ]] || fail "That address doesn't look right: $SERVER (it should look like https://example.com/)"
export FITPLATFORM_API_BASE_URL="${SERVER%/}/"

[ "$(uname)" = Darwin ] || fail "This runs on a Mac: only Xcode can build an iPhone app."
# The command line tools alone answer too, but can't build for an iPhone.
xcodebuild -version || fail "Xcode is missing. Install it from the App Store, open it once and let it add iOS, then run:
  sudo xcode-select -s /Applications/Xcode.app
and start this again."

case "$(uname -m)" in
  arm64) ARCH=aarch64; JDK_SHA256=$JDK_SHA256_aarch64 ;;
  *) ARCH=x64; JDK_SHA256=$JDK_SHA256_x64; echo "Note: this was only tried on Macs with an Apple chip, not on Intel ones." ;;
esac

cd "$(dirname "$0")"
HERE="$PWD"
TOOLS="$HERE/.tools"
mkdir -p "$TOOLS"

# fetch <url> <sha256> <file>: downloads it, and keeps it only if it's exactly the expected file.
fetch() {
  curl -fL --retry 3 --progress-bar -o "$3.part" "$1"
  echo "$2  $3.part" | shasum -a 256 -c - >/dev/null || { rm -f "$3.part"; fail "The download isn't the expected file: $1"; }
  mv "$3.part" "$3"
}

if [ ! -x "$TOOLS/xcodegen-$XCODEGEN_VERSION/bin/xcodegen" ]; then
  echo "Downloading XcodeGen…"
  fetch "https://github.com/yonaskolb/XcodeGen/releases/download/$XCODEGEN_VERSION/xcodegen.zip" "$XCODEGEN_SHA256" "$TOOLS/xcodegen.zip"
  rm -rf "$TOOLS/unpacked" && unzip -q "$TOOLS/xcodegen.zip" -d "$TOOLS/unpacked"
  mv "$TOOLS/unpacked/xcodegen" "$TOOLS/xcodegen-$XCODEGEN_VERSION"
  rm -rf "$TOOLS/unpacked" "$TOOLS/xcodegen.zip"
fi

JDK="$TOOLS/jdk-$JDK_VERSION-$ARCH"
if [ ! -x "$JDK/Contents/Home/bin/java" ]; then
  echo "Downloading Java (about 200 MB)…"
  fetch "https://github.com/adoptium/temurin21-binaries/releases/download/jdk-${JDK_VERSION/_/%2B}/OpenJDK21U-jdk_${ARCH}_mac_hotspot_$JDK_VERSION.tar.gz" "$JDK_SHA256" "$TOOLS/jdk.tar.gz"
  rm -rf "$JDK.part" && mkdir "$JDK.part"
  tar -xzf "$TOOLS/jdk.tar.gz" -C "$JDK.part" --strip-components 1
  mv "$JDK.part" "$JDK"
  rm -f "$TOOLS/jdk.tar.gz"
fi

# Xcode doesn't see this shell's settings, so its build step (project.yml) reads them from this file.
{
  printf 'export JAVA_HOME=%q\n' "$JDK/Contents/Home"
  printf 'export GRADLE_USER_HOME=%q\n' "$TOOLS/gradle"
  printf 'export KONAN_DATA_DIR=%q\n' "$TOOLS/konan"
} > "$TOOLS/env.sh"
. "$TOOLS/env.sh"

# The long part, here where its progress shows. Xcode then only adds the last step.
echo "Building the app. The first time takes about half an hour…"
(cd ../.. && ./gradlew :mobile:shared:linkReleaseFrameworkIosArm64 --console=plain)

"$TOOLS/xcodegen-$XCODEGEN_VERSION/bin/xcodegen" generate --spec personal.yml --project .

cat <<NEXT

Ready. In Xcode, which opens now:
  1. Menu Xcode > Settings > Accounts (Apple Accounts): add your own Apple ID, with +.
  2. Connect the iPhone with a cable. Tap Trust on it.
  3. In the list on the left click FitPlatform (the top line), then the target iosApp, then Signing & Capabilities.
     Under Team, choose your name (Personal Team). Then the same for the target iosWidgets.
  4. At the top of the window, choose your iPhone instead of a simulator, and press the play button.
  5. The iPhone asks for Developer Mode the first time: Settings > Privacy & Security > Developer Mode, then restart it.
     It may also ask you to trust the app: Settings > General > VPN & Device Management > your Apple ID > Trust.
     Then press play again.

The app works for 7 days, Apple's limit for free accounts. After that, connect the iPhone and press play again in
  $HERE/FitPlatform.xcodeproj
Your training is on your server, so nothing is lost in between.
NEXT
if [ "$OPEN" = yes ]; then open FitPlatform.xcodeproj; fi
