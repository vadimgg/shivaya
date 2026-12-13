/// Why a session couldn't start or go on; the alert puts it into words.
enum PlaybackFailure: Error {
    case missingRecording, cueMismatch, couldNotStart, couldNotResume, endedEarly, interrupted

    var message: String {
        switch self {
        case .missingRecording: "The chant recording is missing."
        case .cueMismatch: "The chant recording doesn’t match its timing cues."
        case .couldNotStart: "Couldn’t start the chant. Try again."
        case .couldNotResume: "Couldn’t resume the chant. Try again."
        case .endedEarly: "The recording ended before the chant was complete. Try again."
        case .interrupted: "The chant stopped unexpectedly. Try again."
        }
    }
}
