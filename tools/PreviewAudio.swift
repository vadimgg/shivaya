import Foundation

func previewFFmpeg(_ arguments: [String]) -> Process {
    let process = Process()
    process.executableURL = URL(fileURLWithPath: "/usr/bin/env")
    process.arguments = ["ffmpeg"] + arguments
    return process
}

/// Trim the repeated FLAC input by sample number. FFmpeg's timestamp-based input seeks can
/// give the next pass a different origin when a preview spans the file boundary.
func previewAudioTrim(_ timeline: ChantTimeline, from start: Double, duration: Double) -> String {
    let sampleRate = 48000.0
    let local = max(start, 0).truncatingRemainder(dividingBy: timeline.duration)
    let first = Int((local * sampleRate).rounded())
    let count = Int((duration * sampleRate).rounded())
    return "atrim=start_sample=\(first):end_sample=\(first + count),asetpts=N/SR/TB"
}
