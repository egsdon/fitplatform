<#
.SYNOPSIS
Puts your server's address into the iPhone app that GitHub's Mac built, ready for a Windows tool to sign and install.

.DESCRIPTION
The workflow "iPhone with a free Apple ID" builds the app for a real iPhone, unsigned and without an address: what it
makes in a public repository can be downloaded by others. This fetches the newest one (with GitHub's gh, signed in) or
takes the file you give it, and writes build\FitPlatform.ipa. Then: docs/06-your-part.md, item 3c.

.EXAMPLE
mobile\iosApp\iphone-from-windows.ps1 https://<your server>/
#>
param(
    [Parameter(Mandatory)] [string] $Server,
    # The workflow's FitPlatform-unsigned.ipa, when you have downloaded it yourself.
    [string] $Ipa,
    # Whose build to take; the newest successful one on any branch otherwise.
    [string] $Branch,
    [string] $Repo = 'egsdon/fitplatform'
)
$ErrorActionPreference = 'Stop'
if ($Server -notmatch '^https://[A-Za-z0-9.-]+(:[0-9]+)?/?$') { throw "That address doesn't look right: $Server (it should look like https://example.com/)" }
$Server = $Server.TrimEnd('/') + '/'
$placeholder = 'https://fitplatform.example.test/'

$root = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$out = Join-Path $root 'build\FitPlatform.ipa'
New-Item -ItemType Directory -Force (Split-Path $out) | Out-Null

$temp = Join-Path ([IO.Path]::GetTempPath()) ('fitplatform-ipa-' + [guid]::NewGuid().ToString('N'))
try {
    if (-not $Ipa) {
        $gh = (Get-Command gh -ErrorAction SilentlyContinue).Source
        if (-not $gh) { $gh = Join-Path $env:ProgramFiles 'GitHub CLI\gh.exe' }
        if (-not (Test-Path $gh)) { throw "GitHub's gh isn't installed. Download FitPlatform-unsigned from the workflow's page and pass the .ipa with -Ipa." }
        $query = @('run', 'list', '-R', $Repo, '--workflow', 'iphone-free-apple-id.yml', '--status', 'success', '-L', '1', '--json', 'databaseId', '-q', '.[0].databaseId')
        if ($Branch) { $query += @('--branch', $Branch) }
        $run = & $gh @query
        if ($LASTEXITCODE -ne 0 -or -not $run) { throw 'Found no finished build of the iPhone app.' }
        & $gh run download $run -R $Repo -n FitPlatform-unsigned -D $temp
        if ($LASTEXITCODE -ne 0) { throw "Build $run has no app to download (GitHub keeps them for 30 days). Run the workflow again." }
        $Ipa = Join-Path $temp 'FitPlatform-unsigned.ipa'
    }
    Copy-Item -LiteralPath $Ipa -Destination $out -Force
} finally {
    if (Test-Path $temp) { Remove-Item -Recurse -Force $temp }
}

Add-Type -AssemblyName System.IO.Compression, System.IO.Compression.FileSystem
$zip = [IO.Compression.ZipFile]::Open($out, 'Update')
try {
    $name = 'Payload/FitPlatform.app/Info.plist'
    $entry = $zip.GetEntry($name)
    if (-not $entry) { throw "That isn't the app: it has no $name." }
    $reader = New-Object IO.StreamReader($entry.Open())
    $text = $reader.ReadToEnd()
    $reader.Dispose()
    $key = "<key>APIBaseURL</key>\s*<string>" + [regex]::Escape($placeholder) + '</string>'
    if ([regex]::Matches($text, $key).Count -ne 1) { throw "The app's settings don't have the address where it was expected." }
    $text = [regex]::Replace($text, $key, "<key>APIBaseURL</key>`n`t<string>$Server</string>")
    $rights = $entry.ExternalAttributes
    $entry.Delete()
    $entry = $zip.CreateEntry($name)
    $entry.ExternalAttributes = $rights
    $writer = New-Object IO.StreamWriter($entry.Open(), (New-Object Text.UTF8Encoding $false))
    $writer.Write($text)
    $writer.Dispose()
} catch {
    $zip.Dispose(); $zip = $null
    Remove-Item -LiteralPath $out -Force
    throw
} finally {
    if ($zip) { $zip.Dispose() }
}

# Windows marks every file in the archive as made by Windows, and then the Mac's file rights (what may run) don't count.
# Marks them as Unix again: the second byte of "version made by", in each entry of the list at the end.
$bytes = [IO.File]::ReadAllBytes($out)
$end = $bytes.Length - 22
while ([BitConverter]::ToUInt32($bytes, $end) -ne 0x06054b50) { $end-- }
$at = [BitConverter]::ToUInt32($bytes, $end + 16)
for ($i = [BitConverter]::ToUInt16($bytes, $end + 10); $i -gt 0; $i--) {
    if ([BitConverter]::ToUInt32($bytes, $at) -ne 0x02014b50) { throw 'The archive came out wrong.' }
    $bytes[$at + 5] = 3
    $at += 46 + [BitConverter]::ToUInt16($bytes, $at + 28) + [BitConverter]::ToUInt16($bytes, $at + 30) + [BitConverter]::ToUInt16($bytes, $at + 32)
}
[IO.File]::WriteAllBytes($out, $bytes)
"Ready: $out ({0:N0} MB), for {1}" -f ((Get-Item $out).Length / 1MB), $Server
