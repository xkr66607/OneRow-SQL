# Run after :app:assembleRelease, with the Windows account that owns the signing material.
[CmdletBinding()]
param(
    [switch]$NewSigningKey,
    [string]$OutputName
)
$ErrorActionPreference = 'Stop'
if ($env:OS -ne 'Windows_NT') { throw 'Windows DPAPI is required for this helper.' }
if (!$env:ANDROID_HOME) { throw 'Set ANDROID_HOME to your Android SDK folder.' }
$repo = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '..')).Path
$dir = Join-Path $repo 'work\signing'
$out = Join-Path $repo 'outputs'
$unsigned = Join-Path $repo 'app\build\outputs\apk\release\app-release-unsigned.apk'
$tools = Join-Path $env:ANDROID_HOME 'build-tools\35.0.0'
$signer = Join-Path $tools 'apksigner.bat'
$aligner = Join-Path $tools 'zipalign.exe'
foreach ($f in @($unsigned,$signer,$aligner)) {
    if (!(Test-Path -LiteralPath $f -PathType Leaf)) { throw "Missing input $f" }
}
foreach ($name in @('work','work\signing','outputs')) {
    $folder = Join-Path $repo $name
    $item = [IO.Directory]::CreateDirectory($folder)
    if ($item.Attributes -band [IO.FileAttributes]::ReparsePoint) { throw 'Refusing to use a linked output directory.' }
}
$signingKey = Join-Path $dir 'shiwen-release.p12'
$credential = Join-Path $dir 'shiwen-password.dpapi'
if (!$OutputName) {
    $config = Get-Content -Raw -LiteralPath (Join-Path $repo 'app\build.gradle')
    $version = [regex]::Match($config, "versionName\s+'([a-zA-Z0-9.-]+)'").Groups[1].Value
    if (!$version) { throw 'Missing version name' }
    $OutputName = "Shiwen-$version"
}
if ($OutputName -notmatch '^[a-zA-Z0-9][a-zA-Z0-9._-]{0,80}$') { throw 'Invalid base name.' }
$apk = Join-Path $out "$OutputName.apk"
foreach ($file in @($apk,"$apk.sha256","$apk.idsig")) {
    if (Test-Path -LiteralPath $file) { throw "File already exists. Use another -OutputName. $file" }
}
if (Test-Path -LiteralPath Env:SHIWEN_SIGNING_SECRET) { throw 'Unset SHIWEN_SIGNING_SECRET in this process.' }
try {
    if ($NewSigningKey) {
        if ((Test-Path -LiteralPath $signingKey) -or (Test-Path -LiteralPath $credential)) {
            throw 'A signing key or credential already exists. Never replace an existing app key.'
        }
        $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
        $entropy = [byte[]]::new(40)
        try { $rng.GetBytes($entropy) } finally { $rng.Dispose() }
        $env:SHIWEN_SIGNING_SECRET = [Convert]::ToBase64String($entropy)
        [Array]::Clear($entropy,0,$entropy.Length)
        $protected = ConvertTo-SecureString -String $env:SHIWEN_SIGNING_SECRET -AsPlainText -Force | ConvertFrom-SecureString
        $protected | Out-File -LiteralPath $credential -Encoding ascii -NoClobber
        & keytool -genkeypair -alias shiwen -storetype PKCS12 -keystore $signingKey -storepass:env SHIWEN_SIGNING_SECRET -keypass:env SHIWEN_SIGNING_SECRET -dname 'CN=Shiwen Android Release,O=Shiwen' -keyalg RSA -keysize 3072 -validity 10000
        if ($LASTEXITCODE) { throw 'Unable to create key.' }
    } else {
        $secure = Get-Content -LiteralPath $credential | ConvertTo-SecureString
        $env:SHIWEN_SIGNING_SECRET = [Net.NetworkCredential]::new('', $secure).Password
    }
    & $aligner -c -P 16 4 $unsigned
    if ($LASTEXITCODE) { throw 'Alignment check failed.' }
    & $signer sign --ks $signingKey --ks-key-alias shiwen --ks-pass env:SHIWEN_SIGNING_SECRET --v4-signing-enabled false --out $apk $unsigned
    if ($LASTEXITCODE) { throw 'Signing failed.' }
} finally {
    $env:SHIWEN_SIGNING_SECRET = $null
}
& $signer verify --verbose --print-certs $apk
if ($LASTEXITCODE) { throw 'Signature check failed.' }
$checksum = (Get-FileHash -LiteralPath $apk -Algorithm SHA256).Hash.ToLowerInvariant()
"$checksum  $OutputName.apk" | Out-File -LiteralPath "$apk.sha256" -Encoding ascii -NoClobber
Write-Output "$apk  $checksum"
