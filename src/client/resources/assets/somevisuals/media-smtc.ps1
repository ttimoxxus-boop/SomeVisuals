$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Runtime.WindowsRuntime
$null = [Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager, Windows.Media.Control, ContentType=WindowsRuntime]
$null = [Windows.Media.Control.GlobalSystemMediaTransportControlsSessionMediaProperties, Windows.Media.Control, ContentType=WindowsRuntime]
$null = [Windows.Storage.Streams.DataReader, Windows.Storage.Streams, ContentType=WindowsRuntime]
$null = [Windows.Storage.Streams.IRandomAccessStreamWithContentType, Windows.Storage.Streams, ContentType=WindowsRuntime]
$asTask = [System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object {
    $_.Name -eq 'AsTask' -and $_.IsGenericMethodDefinition -and $_.GetParameters().Length -eq 1 -and
    $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1'
} | Select-Object -First 1
function Await-WinRT($operation, $type) {
    $task = $asTask.MakeGenericMethod($type).Invoke($null, @($operation))
    if (!$task.Wait(2000)) { throw 'SMTC timed out' }
    $task.Result
}
function Encode-Field($value) {
    [Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes([string]$value))
}
$manager = Await-WinRT ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager]::RequestAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager])
Add-Type -TypeDefinition @'
using System;
using System.Collections.Concurrent;
using System.Threading;

public static class MediaInput {
    public static readonly ConcurrentQueue<string> Commands = new ConcurrentQueue<string>();
    public static readonly AutoResetEvent Ready = new AutoResetEvent(false);
    public static volatile bool Closed;
    public static void Start() {
        var thread = new Thread(() => {
            for (string line; (line = Console.ReadLine()) != null;) {
                Commands.Enqueue(line);
                Ready.Set();
            }
            Closed = true;
            Ready.Set();
        });
        thread.IsBackground = true;
        thread.Start();
    }
}
'@
[MediaInput]::Start()
$coverKey = $null
$cover = ''
$readFailures = 0
while (![MediaInput]::Closed) {
    try {
        $session = $manager.GetCurrentSession()
        [string]$action = ''
        if ([MediaInput]::Commands.TryDequeue([ref]$action)) {
            if ($session) {
                switch -Regex ($action) {
                    '^toggle$' { $null = Await-WinRT ($session.TryTogglePlayPauseAsync()) ([bool]) }
                    '^next$' { $null = Await-WinRT ($session.TrySkipNextAsync()) ([bool]) }
                    '^prev$' { $null = Await-WinRT ($session.TrySkipPreviousAsync()) ([bool]) }
                    '^seek ([0-9]{1,5})$' {
                        $timeline = $session.GetTimelineProperties()
                        $fraction = [Math]::Min(10000, [int]$Matches[1]) / 10000.0
                        $accepted = $false
                        if ($session.GetPlaybackInfo().Controls.IsPlaybackPositionEnabled -and $timeline.EndTime -gt $timeline.StartTime) {
                            $position = $timeline.StartTime.Ticks + [long](($timeline.EndTime.Ticks - $timeline.StartTime.Ticks) * $fraction)
                            if ($timeline.MaxSeekTime -gt $timeline.MinSeekTime) {
                                $position = [Math]::Max($timeline.MinSeekTime.Ticks, [Math]::Min($position, $timeline.MaxSeekTime.Ticks))
                            }
                            try { $accepted = Await-WinRT ($session.TryChangePlaybackPositionAsync([long]$position)) ([bool]) } catch {}
                        }
                        [Console]::WriteLine(('@seek|{0}' -f ([int]$accepted)))
                    }
                }
            } elseif ($action -match '^seek ') { [Console]::WriteLine('@seek|0') }
        }
        if ($null -eq $session) { $coverKey = $null; [Console]::WriteLine('-') }
        else {
            $playback = $session.GetPlaybackInfo()
            $status = [string]$playback.PlaybackStatus
            if ($status -ne 'Playing' -and $status -ne 'Paused') { $coverKey = $null; [Console]::WriteLine('-') }
            else {
                $media = Await-WinRT ($session.TryGetMediaPropertiesAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionMediaProperties])
                $timeline = $session.GetTimelineProperties()
                $total = ($timeline.EndTime - $timeline.StartTime).TotalSeconds
                $elapsed = ($timeline.Position - $timeline.StartTime).TotalSeconds
                $rate = if ($status -eq 'Playing') { if ($playback.PlaybackRate -gt 0) { [double]$playback.PlaybackRate } else { 1.0 } } else { 0.0 }
                $staleness = ([DateTimeOffset]::UtcNow - $timeline.LastUpdatedTime).TotalSeconds
                if ($total -gt 0 -and $staleness -ge 0 -and $staleness -le $total) { $elapsed += $staleness * $rate }
                $elapsed = [Math]::Max(0.0, $elapsed)
                if ($total -gt 0) { $elapsed = [Math]::Min($total, $elapsed) }
                $canSeek = [int]($total -gt 0 -and $playback.Controls.IsPlaybackPositionEnabled)
                $key = "$($session.SourceAppUserModelId)|$($media.Title)|$($media.Artist)|$($media.AlbumTitle)"
                $art = ''
                if ($key -ne $coverKey) {
                    $coverKey = $key
                    $cover = ''
                    if ($media.Thumbnail) {
                        try {
                            $stream = Await-WinRT ($media.Thumbnail.OpenReadAsync()) ([Windows.Storage.Streams.IRandomAccessStreamWithContentType])
                            try {
                                if ($stream.Size -gt 0 -and $stream.Size -le 786432) {
                                    $reader = [Windows.Storage.Streams.DataReader]::new($stream)
                                    try {
                                        $length = Await-WinRT ($reader.LoadAsync([uint32]$stream.Size)) ([uint32])
                                        $bytes = New-Object byte[] $length
                                        $reader.ReadBytes($bytes)
                                        $cover = [Convert]::ToBase64String($bytes)
                                    } finally { $reader.Dispose() }
                                }
                            } finally { $stream.Dispose() }
                        } catch {}
                    }
                    $art = if ($cover) { $cover } else { '-' }
                }
                [Console]::WriteLine(('{0}|{1}|{2}|{3}|{4}|{5}|{6}|{7}|{8}' -f (Encode-Field $media.Title), (Encode-Field $media.Artist), $status, [long]($elapsed * 1000), [long]([Math]::Max(0, $total) * 1000), (Encode-Field $media.Subtitle), $art, $canSeek, $rate.ToString([Globalization.CultureInfo]::InvariantCulture)))
            }
        }
        $readFailures = 0
    } catch {
        $readFailures++
        if ($readFailures -ge 5) { $coverKey = $null; [Console]::WriteLine('-') }
    }
    if ([MediaInput]::Commands.IsEmpty) { $null = [MediaInput]::Ready.WaitOne(180) }
}
