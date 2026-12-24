import SwiftUI

struct ContentView: View {
    @State private var model = TableModel()
    @State private var showLive = false

    private static let brass = Color(red: 226/255, green: 185/255, blue: 111/255)

    var body: some View {
        ZStack {
            // Matte slate-charcoal background grounded in real billiard room light.
            LinearGradient(
                colors: [
                    Color(red: 14/255, green: 17/255, blue: 22/255),
                    Color(red: 20/255, green: 24/255, blue: 32/255),
                ],
                startPoint: .top,
                endPoint: .bottom
            )
            .ignoresSafeArea()

            VStack(spacing: 10) {
                HStack(spacing: 10) {
                    VStack(alignment: .leading, spacing: 1) {
                        Text(model.headline)
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(Color(red: 245/255, green: 247/255, blue: 250/255))
                            .lineLimit(1)
                        if !model.detail.isEmpty {
                            Text(model.detail)
                                .font(.caption)
                                .foregroundStyle(Color(red: 200/255, green: 208/255, blue: 220/255).opacity(0.76))
                                .lineLimit(1)
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)

                    Button {
                        showLive = true
                    } label: {
                        Text("Live")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(Color(red: 16/255, green: 14/255, blue: 10/255))
                            .padding(.horizontal, 14)
                            .padding(.vertical, 7)
                            .background(Self.brass, in: Capsule())
                    }

                    GlassPillButton("Alt") { model.nextShot() }
                    GlassPillButton("+ Ball") { model.addBall() }
                    GlassPillButton("Reset") { model.reset() }
                }
                .padding(.horizontal, 14)
                .padding(.vertical, 8)
                .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 16, style: .continuous)
                        .stroke(.white.opacity(0.11), lineWidth: 1)
                )
                .padding(.horizontal, 12)

                TableView(model: model)
                    .padding(.horizontal, 8)
            }
            .padding(.top, 8)
            .padding(.bottom, 6)
        }
        .preferredColorScheme(.dark)
        .statusBarHidden()
        .fullScreenCover(isPresented: $showLive) {
            LiveCameraView()
        }
    }
}

/// Quiet frosted-glass pill action button.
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
                .foregroundStyle(Color(red: 245/255, green: 247/255, blue: 250/255))
                .padding(.horizontal, 11)
                .padding(.vertical, 7)
                .background(.white.opacity(0.07), in: Capsule())
                .overlay(Capsule().stroke(.white.opacity(0.13), lineWidth: 1))
        }
    }
}
