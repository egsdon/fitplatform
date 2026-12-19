# Makes your own Android signing key, for release builds you install on your phone (docs/06-your-part.md, item 3).
# Writes two files to $HOME\.fitplatform, outside the repository:
#   release.jks         the key
#   signing.properties  where it is and its password, read by mobile/androidApp/build.gradle.kts
# Back up that folder: every update must be signed with the same key. Without it you'd uninstall the app and
# install it again (your data is on the server, so nothing is lost).
$ErrorActionPreference = "Stop"
$dir = Join-Path $HOME ".fitplatform"
$store = Join-Path $dir "release.jks"
$props = Join-Path $dir "signing.properties"
if (Test-Path $store) { Write-Output "A key already exists at $store. Nothing changed."; exit 0 }

$keytool = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME "bin\keytool.exe" } else { "keytool" }
New-Item -ItemType Directory -Force $dir | Out-Null

# A random password, never shown: it only lives in signing.properties.
$bytes = New-Object byte[] 24
[System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
$password = [Convert]::ToBase64String($bytes) -replace '[+/=]', 'x'

& $keytool -genkeypair -keystore $store -storetype PKCS12 -alias fitplatform -keyalg RSA -keysize 3072 `
    -validity 10000 -storepass $password -keypass $password -dname "CN=FitPlatform personal" | Out-Null
if ($LASTEXITCODE -ne 0) { throw "keytool failed" }

@"
# Release signing for FitPlatform's Android app. Back up this folder; keep it out of any repository.
storeFile=release.jks
storePassword=$password
keyAlias=fitplatform
keyPassword=$password
"@ | Set-Content -Encoding ascii $props
Write-Output "Made $store and $props. Back up $dir."
