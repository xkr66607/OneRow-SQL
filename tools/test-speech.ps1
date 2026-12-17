param([string]$Device = 'emulator-5582',[switch]$PrepareOnly)
$ErrorActionPreference = 'Stop'
if ($Device -notmatch '^emulator-\d+$') { throw 'Use an isolated test emulator' }
Add-Type -AssemblyName System.Speech
$voice = New-Object System.Speech.Synthesis.SpeechSynthesizer
$stream = New-Object System.IO.MemoryStream
$base = Split-Path -Parent $PSScriptRoot
$folder = Join-Path $base 'work'
[void][IO.Directory]::CreateDirectory($folder)
$sample = Join-Path $folder ("voice-16k-" + [guid]::NewGuid().ToString("N") + ".pcm")
try {
    $voice.SelectVoiceByHints([System.Speech.Synthesis.VoiceGender]::Female,[System.Speech.Synthesis.VoiceAge]::Adult,0,[Globalization.CultureInfo]::new("zh-CN"))
    $fmt=[System.Speech.AudioFormat.SpeechAudioFormatInfo]::new(16000,[System.Speech.AudioFormat.AudioBitsPerSample]::Sixteen,[System.Speech.AudioFormat.AudioChannel]::Mono)
    $voice.SetOutputToAudioStream($stream, $fmt)
    $voice.Rate=-2
    $voice.Speak("今天我们一起去图书馆学习。今天下午我在图书馆看书。")
    $voice.SetOutputToNull()
    [IO.File]::WriteAllBytes($sample,$stream.ToArray())
} finally {
    $voice.Dispose()
    $stream.Dispose()
}
$target='/data/local/tmp/shiwen-voice-16k.pcm'
$remote = adb -s $Device shell "if [ -f '$target' ]; then sha256sum '$target'; fi"
if ($remote) {
    if (($remote -split ' ')[0] -ne (Get-FileHash -LiteralPath $sample).Hash) { throw 'Another speech fixture is already present' }
} else {
    adb -s $Device push "$sample" "$target"
    if ($LASTEXITCODE) { throw 'Failed to upload generated test fixture' }
}
if (-not $PrepareOnly) {
    adb -s $Device shell am instrument -w -r -e voiceFixture true -e class cn.shiwen.study.DeviceChecks#speechFixture cn.shiwen.study.debug.test/androidx.test.runner.AndroidJUnitRunner
}
