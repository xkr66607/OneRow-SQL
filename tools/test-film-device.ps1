param([Parameter(Mandatory=$true)][ValidatePattern('^emulator-\d+$')][string]$Serial)
$ErrorActionPreference='Stop'
$root=(Resolve-Path -LiteralPath (Split-Path -Parent $PSScriptRoot)).Path
$fixture=Join-Path $root 'work\clip-fixture'
if((Resolve-Path -LiteralPath $fixture).Path -ne $fixture){throw 'Unexpected fixture directory'}
foreach($name in @('morning.mp4','evening.mp4','room.srt')){
    $path=Join-Path $fixture $name
    if((Get-Item -LiteralPath $path).Attributes -band [IO.FileAttributes]::ReparsePoint){throw 'Refusing symlink'}
    $expected=(Get-FileHash -LiteralPath $path -Algorithm SHA256).Hash.ToLowerInvariant()
    $target="/data/local/tmp/shiwen-clip-$name"
    & adb -s $Serial shell "test ! -e $target && test ! -L $target"
    if($LASTEXITCODE -eq 0){
        & adb -s $Serial push $path $target
        if($LASTEXITCODE){throw 'Cannot copy fixture'}
    }
    $digest=& adb -s $Serial shell "sha256sum $target"
    if($LASTEXITCODE -or -not "$digest".StartsWith($expected)){throw "Unexpected file on test emulator: $target"}
    Write-Output "verified $target"
}
