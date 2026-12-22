param([string]$Device = '')
$ErrorActionPreference = 'Stop'
if ($Device -and $Device -notmatch '^emulator-\d+$') { throw 'Test emulator only' }
$base = (Resolve-Path -LiteralPath (Split-Path -Parent $PSScriptRoot)).Path
$fixture = Join-Path $base 'work\clip-fixture'
if ((Resolve-Path -LiteralPath $fixture).Path -ne $fixture) { throw 'Prepare local video fixtures first' }
$path = Join-Path $fixture 'schedule-speaker.pcm'
Add-Type -AssemblyName System.Speech
$voice = New-Object System.Speech.Synthesis.SpeechSynthesizer
$stream = New-Object System.IO.MemoryStream
try {
    $voice.SelectVoiceByHints([System.Speech.Synthesis.VoiceGender]::Female,[System.Speech.Synthesis.VoiceAge]::Adult,0,[Globalization.CultureInfo]::new("zh-CN"))
    $fmt = [System.Speech.AudioFormat.SpeechAudioFormatInfo]::new(16000,[System.Speech.AudioFormat.AudioBitsPerSample]::Sixteen,[System.Speech.AudioFormat.AudioChannel]::Mono)
    $voice.SetOutputToAudioStream($stream, $fmt)
    $voice.Rate = -2
    $voice.Speak("大家好。四月十四日下午三点，展示观察日志。请记住，四月十四日下午三点展示观察日志。")
    $voice.SetOutputToNull()
    $content = $stream.ToArray()
    if ($content.Length -lt 64000 -or $content.Length -gt 950000) { throw 'Check local Chinese speech pack' }
    if (Test-Path -LiteralPath $path) {
        $record = Get-Item -LiteralPath $path
        if ($record.Attributes -band [IO.FileAttributes]::ReparsePoint) { throw 'Unexpected link' }
        if ([Convert]::ToBase64String($content) -cne [Convert]::ToBase64String([IO.File]::ReadAllBytes($path))) {
            throw 'Another local speech fixture exists'
        }
    } else {
        $dst = [IO.File]::Open($path,[IO.FileMode]::CreateNew)
        try { $dst.Write($content,0,$content.Length) } finally { $dst.Dispose() }
    }
} finally {
    $voice.Dispose()
    $stream.Dispose()
}
$hash = (Get-FileHash -LiteralPath $path -Algorithm SHA256).Hash.ToLowerInvariant()
if ($Device) {
    $target='/data/local/tmp/shiwen-notice-16k.pcm'
    & adb -s $Device shell "test ! -e $target && test ! -L $target"
    if ($LASTEXITCODE -eq 0) {
        & adb -s $Device push $path $target
        if ($LASTEXITCODE) { throw "Cannot prepare synthetic speech" }
    }
    $digest = & adb -s $Device shell "sha256sum $target"
    if ($LASTEXITCODE -or -not "$digest".StartsWith($hash)) { throw 'Speech fixture on emulator differs' }
}
Write-Output ("Synthesized schedule prompt {0} bytes" -f $content.Length)
