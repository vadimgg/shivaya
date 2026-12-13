import Foundation
import Testing

/// A choreography fixture in shared/fixtures: one row of numbers per sampled moment, named by `fields`. The iOS tests
/// compare against it here, and Android's tests read the same files, which keeps the two apps' curves equal.
///
/// To record them again (only after the look was changed on purpose): `make fixtures`.
struct Fixture: Codable, Equatable {
    /// What was sampled, and how, in words.
    var about: String
    var fields: [String]
    var rows: [[Double]]

    /// The repository's shared/fixtures, found from this file (the Simulator can read and write the Mac's files).
    static let folder = URL(fileURLWithPath: #filePath)
        .deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent()
        .appendingPathComponent("shared/fixtures")

    /// Set by `make fixtures` (xcodebuild passes TEST_RUNNER_RECORD_FIXTURES on as RECORD_FIXTURES).
    static var recording: Bool { ProcessInfo.processInfo.environment["RECORD_FIXTURES"] == "1" }

    static let tolerance = 1e-6

    /// Records `sampled` under `name` when recording; otherwise checks it against the saved fixture, field by field.
    static func check(_ sampled: Fixture, named name: String, sourceLocation: SourceLocation = #_sourceLocation) throws {
        let url = folder.appendingPathComponent("\(name).json")
        if recording {
            try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
            let encoder = JSONEncoder()
            encoder.outputFormatting = [.sortedKeys]
            try encoder.encode(sampled).write(to: url)
            return
        }
        let saved = try JSONDecoder().decode(Fixture.self, from: Data(contentsOf: url))
        #expect(saved.fields == sampled.fields, "\(name): fields", sourceLocation: sourceLocation)
        #expect(saved.rows.count == sampled.rows.count, "\(name): rows", sourceLocation: sourceLocation)
        var mismatches = 0
        for (r, (a, b)) in zip(saved.rows, sampled.rows).enumerated() {
            for (f, (x, y)) in zip(a, b).enumerated() where abs(x - y) > tolerance {
                mismatches += 1
                if mismatches <= 10 {
                    Issue.record("\(name) row \(r) (\(sampled.fields[0]) \(b[0])) \(sampled.fields[f]): saved \(x), now \(y)",
                                 sourceLocation: sourceLocation)
                }
            }
        }
        #expect(mismatches == 0, "\(name): \(mismatches) values differ", sourceLocation: sourceLocation)
    }

    /// Moments from 0 up to `end` (inclusive), `step` apart, without accumulating rounding.
    static func times(through end: Double, step: Double) -> [Double] {
        (0...Int((end / step).rounded(.down))).map { Double($0) * step }
    }
}
