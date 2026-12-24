import SwiftUI

struct ContentView: View {
    @State private var model = TableModel()
    @State private var showAnalyzer = false

    private func tierColor(_ tier: String) -> Color {
        switch tier {
        case "EASY": Color(red: 52/255, green: 211/255, blue: 153/255)
        case "CLEAN": Color(red: 56/255, green: 232/255, blue: 255/255)
        case "BANK": Color(red: 255/255, green: 214/255, blue: 70/255)
        case "RISKY": Color(red: 255/255, green: 92/255, blue: 112/255)
        default: Color(red: 180/255, green: 150/255, blue: 255/255)
        }
    }

    var body: some View {
        ZStack {
            // 2027 deep obsidian ambient backdrop with subtle cyan/emerald glow.
            LinearGradient(
                colors: [
                    Color(red: 6/255, green: 10/255, blue: 22/255),
                    Color(red: 11/255, green: 19/255, blue: 39/255),
                    Color(red: 6/255, green: 20/255, blue: 32/255),
                ],
                startPoint: .topLeading,
                endPoint: .bottomTrailing
            )
            .ignoresSafeArea()

            Circle()
                .fill(Color(red: 56/255, green: 232/255, blue: 255/255).opacity(0.10))
                .frame(width: 420, height: 420)
                .blur(radius: 90)
                .offset(x: -180, y: -120)
                .allowsHitTesting(false)

            Circle()
                .fill(Color(red: 52/255, green: 211/255, blue: 153/255).opacity(0.08))
                .frame(width: 380, height: 380)
                .blur(radius: 90)
                .offset(x: 220, y: 120)
                .allowsHitTesting(false)

            VStack(spacing: 8) {
                // Floating frosted-glass coaching HUD bar.
                HStack(spacing: 8) {
                    if let shot = model.shot {
                        let color = tierColor(shot.tier)
                        Text(shot.tier)
                            .font(.caption2.bold())
                            .tracking(0.8)
                            .foregroundStyle(color)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 4)
                            .background(color.opacity(0.18), in: Capsule())
                            .overlay(Capsule().stroke(color.opacity(0.75), lineWidth: 1))

                        Text("\(shot.confidence)%")
                            .font(.caption.monospacedDigit().bold())
                            .foregroundStyle(.white)
                    }

                    Text(model.summary)
                        .font(.caption)
                        .foregroundStyle(.white.opacity(0.92))
                        .lineLimit(2)
                        .frame(maxWidth: .infinity, alignment: .leading)

                    Button {
                        showAnalyzer = true
                    } label: {
                        Label("Scan", systemImage: "viewfinder")
                            .font(.caption.bold())
                            .foregroundStyle(Color(red: 6/255, green: 12/255, blue: 22/255))
                            .padding(.horizontal, 12)
                            .padding(.vertical, 7)
                            .background(
                                LinearGradient(
                                    colors: [
                                        Color(red: 56/255, green: 232/255, blue: 255/255),
                                        Color(red: 52/255, green: 211/255, blue: 153/255),
                                    ],
                                    startPoint: .leading,
                                    endPoint: .trailing
                                ),
                                in: Capsule()
                            )
                    }

                    GlassPillButton("Alt shot") { model.nextShot() }
                    GlassPillButton("+ Ball") { model.addBall() }
                    GlassPillButton("Reset") { model.reset() }
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 8)
                .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 18, style: .continuous)
                        .stroke(.white.opacity(0.18), lineWidth: 1)
                )
                .padding(.horizontal, 10)

                TableView(model: model)
                    .padding(.horizontal, 6)
            }
            .padding(.top, 8)
            .padding(.bottom, 6)
        }
        .preferredColorScheme(.dark)
        .statusBarHidden()
        .fullScreenCover(isPresented: $showAnalyzer) {
            ScreenshotAnalyzerView()
        }
    }
}

/// Reusable frosted-glass pill action button.
struct GlassPillButton: View {
    let title: String
    let action: () -> Void

    init(_ title: String, action: @escaping () -> Void) {
        self.title = title
        self.action = action
    }

    var body: some View {
        Button(action: action) {
            Text(title)
                .font(.caption.weight(.medium))
                .foregroundStyle(.white)
                .padding(.horizontal, 11)
                .padding(.vertical, 7)
                .background(.white.opacity(0.10), in: Capsule())
                .overlay(Capsule().stroke(.white.opacity(0.24), lineWidth: 1))
        }
    }
}
