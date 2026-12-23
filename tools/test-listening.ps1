# Make a ten-minute local listening exercise with a known correction in its last round.
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path -LiteralPath (Split-Path -Parent $PSScriptRoot)).Path
$work = Join-Path $root 'work'
if (-not (Test-Path -LiteralPath $work)) { [void](New-Item -ItemType Directory -Path $work) }
if ((Get-Item -LiteralPath $work).Attributes -band [IO.FileAttributes]::ReparsePoint) { throw 'Unexpected work link' }
$dir = Join-Path $work 'listening-fixture'
if (Test-Path -LiteralPath $dir) { throw 'Keep or move the existing work/listening-fixture before regenerating.' }
[void](New-Item -ItemType Directory -Path $dir)
if ((Resolve-Path -LiteralPath $dir).Path -ne $dir) { throw 'Unexpected fixture location' }
$raw = Join-Path $dir 'shuttle.pcm'
$mp4 = Join-Path $dir 'shuttle.mp4'
$vtt = Join-Path $dir 'shuttle.vtt'
$lines = @(
    'The morning shuttle leaves from the east gate.'
    'A student card is enough for the first ride.'
    'The first stop is the main library.'
    'The driver will wait for two minutes.'
    'Bicycles must stay outside the gate.'
    'Leave the front seat free for anyone who needs it.'
    'The next stop is the science centre.'
    'On rainy days the bus uses the upper road.'
    'The road by the lake is closed for repairs.'
    'The station clock runs three minutes fast.'
    'Tell the driver if you need a ramp.'
    'The lift is on the west side of the building.'
    'Keep your ticket for the return journey.'
    'The last stop is the new sports hall.'
    'The second bus only runs on weekdays.'
    'The notice board shows changes in blue.'
    'Visitors can ask for a map at the desk.'
    'The evening service goes back by the river.'
    'The return shuttle leaves at nine.'
    'Take all your bags before you leave.'
)
if ($lines.Length -ne 20) { throw 'Expected twenty prompts per round' }
function Get-CueTime([int]$second) {
    return [TimeSpan]::FromSeconds($second).ToString('hh\:mm\:ss\.fff')
}

Add-Type -AssemblyName System.Speech
$narrator = [System.Speech.Synthesis.SpeechSynthesizer]::new()
$stream = [IO.MemoryStream]::new()
$track = [Text.StringBuilder]::new("WEBVTT`n`n")
try {
    $narrator.SelectVoiceByHints([System.Speech.Synthesis.VoiceGender]::Female,
        [System.Speech.Synthesis.VoiceAge]::Adult,0,[Globalization.CultureInfo]::new('en-US'))
    if ($narrator.Voice.Culture.Name -ne 'en-US') { throw 'An offline US English voice is required' }
    $format = [System.Speech.AudioFormat.SpeechAudioFormatInfo]::new(16000,
        [System.Speech.AudioFormat.AudioBitsPerSample]::Sixteen,[System.Speech.AudioFormat.AudioChannel]::Mono)
    $narrator.SetOutputToAudioStream($stream, $format)
    for ($i = 0; $i -lt 60; $i++) {
        $start = 10 * $i + 1
        $end = $start + 7
        $line = $lines[$i % 20]
        $narrator.Rate = @(-2, 0, 1)[[int][math]::Floor($i / 20)]
        $stream.Position = 32000 * $start
        $narrator.Speak($line)
        if ($stream.Position -gt 32000 * $end) { throw "Voice too slow at cue $i" }
        $shown = if ($i -eq 58) { $line.Replace('nine.', 'five.') } else { $line }
        [void]$track.AppendLine("$(Get-CueTime $start) --> $(Get-CueTime $end)")
        [void]$track.AppendLine($shown)
        [void]$track.AppendLine()
    }
    $stream.SetLength(32000 * 600)
    [IO.File]::WriteAllBytes($raw, $stream.ToArray())
    [IO.File]::WriteAllText($vtt, $track.ToString(), [Text.UTF8Encoding]::new($false))
} finally {
    $narrator.Dispose()
    $stream.Dispose()
}
$filter = "drawtext=fontfile='C\:/Windows/Fonts/arial.ttf':text='CAMPUS SHUTTLE':x=26:y=65:fontsize=24:fontcolor=white,drawtext=fontfile='C\:/Windows/Fonts/arial.ttf':text='%{pts\:hms}':x=26:y=112:fontsize=22:fontcolor=white"
ffmpeg -nostdin -n -loglevel error -f lavfi -i "color=c=0x064c42:s=400x224:r=5:d=600" -f s16le -ar 16000 -ac 1 -i $raw -vf $filter -c:v libx264 -threads 1 -g 10 -pix_fmt yuv420p -c:a aac -b:a 64k -movflags +faststart $mp4
if ($LASTEXITCODE -ne 0) { throw 'FFmpeg failed' }
Write-Output "Generated 600 seconds, 60 cues. At 09:41 the audio says nine and the caption says five."
