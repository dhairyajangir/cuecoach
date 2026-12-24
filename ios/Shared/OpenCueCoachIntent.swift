import AppIntents

/// Opens the app. Used by the Control Center button, so it belongs to both targets.
struct OpenCueCoachIntent: AppIntent {
    static let title: LocalizedStringResource = "Open CueCoach"
    static let openAppWhenRun = true

    func perform() async throws -> some IntentResult { .result() }
}
