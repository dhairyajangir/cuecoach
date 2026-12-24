import AppIntents
import SwiftUI
import WidgetKit

@main
struct CueCoachControlBundle: WidgetBundle {
    var body: some Widget { OpenControl() }
}

/// The Control Center button, the iOS counterpart of the Android Quick Settings tile.
struct OpenControl: ControlWidget {
    var body: some ControlWidgetConfiguration {
        StaticControlConfiguration(kind: "com.cuecoach.ios.open") {
            ControlWidgetButton(action: OpenCueCoachIntent()) {
                Label("CueCoach", systemImage: "circle.circle")
            }
        }
        .displayName("CueCoach")
        .description("Opens the practice table.")
    }
}
