$ErrorActionPreference='Stop'
$root=(Resolve-Path -LiteralPath (Split-Path -Parent $PSScriptRoot)).Path
$dir=Join-Path $root 'work\clip-fixture'
if(Test-Path -LiteralPath $dir){throw "This fixture directory already exists, reuse it or move it aside: $dir"}
[void](New-Item -ItemType Directory -Path $dir)
if((Resolve-Path -LiteralPath $dir).Path -ne $dir){throw 'unexpected test directory'}
$raw=Join-Path $dir 'discuss.pcm'
if(Test-Path -LiteralPath $raw){throw 'fixture in use'}
Add-Type -AssemblyName System.Speech
$voice=[System.Speech.Synthesis.SpeechSynthesizer]::new()
$stream=[IO.MemoryStream]::new()
try{
 $voice.SelectVoiceByHints([System.Speech.Synthesis.VoiceGender]::Female,[System.Speech.Synthesis.VoiceAge]::Adult,0,[Globalization.CultureInfo]::new("zh-CN"))
 $fmt=[System.Speech.AudioFormat.SpeechAudioFormatInfo]::new(16000,[System.Speech.AudioFormat.AudioBitsPerSample]::Sixteen,[System.Speech.AudioFormat.AudioChannel]::Mono)
 $voice.SetOutputToAudioStream($stream,$fmt)
 $voice.Rate=-2
 $voice.Speak("第一章，图书馆的变化。今天上午我在图书馆看书。今天下午我们一起学习。例题一，五个人去图书馆，又来了三个人。请问，一共有多少人？最后我们来回顾一下。")
 $voice.SetOutputToNull()
 [IO.File]::WriteAllBytes($raw,$stream.ToArray())
}finally{
 $voice.Dispose()
 $stream.Dispose()
}

foreach($variant in @(@('morning','0x064c42','1'),@('evening','0x283c62','1.07'))){
 $name,$color,$speed=$variant
 $out=Join-Path $dir "$name.mp4"
 $filter="drawbox=x=20:y=100:w=600:h=2:color=white@0.3:t=fill,drawbox=x=20:y=210:w=380:h=5:color=yellow@0.8:t=fill,drawtext=fontfile='C\:/Windows/Fonts/arial.ttf':text='LIBRARY   /   $name':x=25:y=145:fontsize=30:fontcolor=white,drawtext=fontfile='C\:/Windows/Fonts/arial.ttf':text='%{pts}':x=26:y=243:fontsize=22:fontcolor=white"
 ffmpeg -n -loglevel error -f lavfi -i "color=c=$($color):s=640x360:r=24:d=26" -f s16le -ar 16000 -ac 1 -i $raw -vf $filter -c:v libx264 -pix_fmt yuv420p -af "atempo=$speed,apad=pad_dur=3" -c:a aac -ar 44100 -movflags +faststart -shortest $out
 if($LASTEXITCODE){throw 'ffmpeg fixture failed'}
}
# The authored subtitle intervals intentionally differ from the speech.
# They test loop boundaries and drift controls, not recognition accuracy.
$subs=@'
1
00:00:00,500 --> 00:00:03,600
第一章 图书馆的变化

2
00:00:03,800 --> 00:00:07,200
今天我们在图书馆学习。

3
00:00:07,200 --> 00:00:10,200
例题一 五人先到，另有三人。

4
00:00:10,400 --> 00:00:12,200
图书馆共有几人？

5
00:00:12,500 --> 00:00:14,800
小结 先求总数，再核实范围。
'@
[IO.File]::WriteAllText((Join-Path $dir 'room.srt'),$subs,[Text.UTF8Encoding]::new($false))
& (Join-Path $PSScriptRoot 'test-voice-notice.ps1') | Out-Null
Write-Output $dir
