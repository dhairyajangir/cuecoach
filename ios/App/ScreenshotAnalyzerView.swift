import PhotosUI
import SwiftUI
import UIKit

/// 2027 glassmorphic screenshot analyzer for iOS.
/// Automatically detects the table & cue ball, ranks the best shot, and draws a luminous
/// adjustable-opacity aim overlay directly on top of the imported screenshot.
struct ScreenshotAnalyzerView: View {
    @Environment(\.dismiss) private var dismiss

    @State private var selectedItem: PhotosPickerItem?
    @State private var image: UIImage?
    @State private var detected: DetectedTable?
    @State private var shots: [Shot] = []
    @State private var shotIndex = 0
    @State private var showOverlay = true
    @State private var overlayOpacity: Double = 0.82
    @State private var statusText = "Import an 8 Ball Pool screenshot for automatic shot analysis."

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

            VStack(spacing: 8) {
                // Floating glass header controls.
                HStack(spacing: 10) {
                    GlassPillButton("Close") { dismiss() }

                    PhotosPicker(selection: $selectedItem, matching: .images) {
                        Label("Pick screenshot", systemImage: "photo")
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

                    Toggle("Overlay", isOn: $showOverlay)
                        .font(.caption.weight(.medium))
                        .tint(Color(red: 56/255, green: 232/255, blue: 255/255))
                        .fixedSize()

                    HStack(spacing: 6) {
                        Text("\(Int(overlayOpacity * 100))%")
                            .font(.caption.monospacedDigit())
                            .foregroundStyle(.white.opacity(0.8))
                        Slider(value: $overlayOpacity, in: 0.1...1.0)
                            .tint(Color(red: 56/255, green: 232/255, blue: 255/255))
                            .frame(maxWidth: 120)
                    }

                    if !shots.isEmpty {
                        GlassPillButton("Alt shot") {
                            shotIndex = (shotIndex + 1) % shots.count
                            updateStatus()
                        }
                    }
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 8)
                .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 18, style: .continuous)
                        .stroke(.white.opacity(0.18), lineWidth: 1)
                )
                .padding(.horizontal, 10)

                // Auto-coaching status pill.
                HStack(spacing: 8) {
                    if let shot = currentShot {
                        let color = tierColor(shot.tier)
                        Text(shot.tier)
                            .font(.caption2.bold())
                            .tracking(0.8)
                            .foregroundStyle(color)
                            .padding(.horizontal, 9)
                            .padding(.vertical, 3)
                            .background(color.opacity(0.18), in: Capsule())
                            .overlay(Capsule().stroke(color.opacity(0.75), lineWidth: 1))

                        Text("\(shot.confidence)%")
                            .font(.caption.monospacedDigit().bold())
                    }
                    Text(statusText)
                        .font(.caption)
                        .foregroundStyle(.white.opacity(0.92))
                        .lineLimit(1)
                }
                .padding(.horizontal, 14)
                .padding(.vertical, 5)
                .background(.ultraThinMaterial, in: Capsule())
                .overlay(Capsule().stroke(.white.opacity(0.14), lineWidth: 1))

                GeometryReader { geo in
                    ZStack {
                        if let image {
                            let fit = fittedRect(imageSize: image.size, in: geo.size)
                            Image(uiImage: image)
                                .resizable()
                                .scaledToFit()
                                .frame(width: fit.width, height: fit.height)
                                .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                                .position(x: fit.midX, y: fit.midY)

                            if showOverlay, let detected, let shot = currentShot {
                                Canvas { ctx, _ in
                                    if let runner = runnerUpShot {
                                        drawRunnerUp(ctx: ctx, rect: fit, detected: detected, shot: runner)
                                    }
                                    drawOverlay(ctx: ctx, rect: fit, detected: detected, shot: shot)
                                }
                                .opacity(overlayOpacity)
                                .allowsHitTesting(false)
                            }
                        } else {
                            ContentUnavailableView(
                                "No screenshot selected",
                                systemImage: "viewfinder",
                                description: Text("Pick a screenshot from 8 Ball Pool to get an automatic best-shot guide.")
                            )
                        }
                    }
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                }
            }
            .padding(.vertical, 8)
        }
        .preferredColorScheme(.dark)
        .onChange(of: selectedItem) { _, item in
            guard let item else { return }
            Task { await loadAndAnalyze(item) }
        }
    }

    private var currentShot: Shot? {
        shots.indices.contains(shotIndex) ? shots[shotIndex] : nil
    }

    private var runnerUpShot: Shot? {
        guard shots.count > 1 else { return nil }
        return shots[shotIndex == 0 ? 1 : 0]
    }

    private func loadAndAnalyze(_ item: PhotosPickerItem) async {
        guard let data = try? await item.loadTransferable(type: Data.self),
              let uiImage = UIImage(data: data) else {
            statusText = "Could not load image."
            return
        }
        image = uiImage
        guard let result = analyze(uiImage) else {
            detected = nil
            shots = []
            shotIndex = 0
            statusText = "No pool table or cue ball detected in this image."
            return
        }
        detected = result
        shots = ShotSolver.solve(cue: result.cue, balls: result.balls)
        shotIndex = 0
        updateStatus()
    }

    private func updateStatus() {
        guard let detected else { return }
        guard let shot = currentShot else {
            statusText = "Detected \(detected.balls.count) object ball(s), no clear shot found."
            return
        }
        let tag = shotIndex == 0 ? "AUTO" : "\(shotIndex + 1)/\(shots.count)"
        statusText = "\(tag) · \(shot.pocket.name) · \(shot.advice)"
    }

    private func analyze(_ image: UIImage) -> DetectedTable? {
        guard let cg = image.cgImage else { return nil }
        let targetW = 480
        let targetH = max(240, Int(Double(targetW) * Double(cg.height) / max(1.0, Double(cg.width))))
        var rgba = [UInt8](repeating: 0, count: targetW * targetH * 4)
        let colorSpace = CGColorSpaceCreateDeviceRGB()
        guard let ctx = CGContext(
            data: &rgba,
            width: targetW,
            height: targetH,
            bitsPerComponent: 8,
            bytesPerRow: targetW * 4,
            space: colorSpace,
            bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
        ) else { return nil }
        ctx.draw(cg, in: CGRect(x: 0, y: 0, width: targetW, height: targetH))

        var argb = [UInt32](repeating: 0, count: targetW * targetH)
        for i in 0..<argb.count {
            let r = UInt32(rgba[i * 4])
            let g = UInt32(rgba[i * 4 + 1])
            let b = UInt32(rgba[i * 4 + 2])
            argb[i] = (0xFF << 24) | (r << 16) | (g << 8) | b
        }
        return FrameDetector.detect(argb: argb, width: targetW, height: targetH)
    }

    private func fittedRect(imageSize: CGSize, in container: CGSize) -> CGRect {
        let scale = min(container.width / max(1, imageSize.width), container.height / max(1, imageSize.height))
        let w = imageSize.width * scale
        let h = imageSize.height * scale
        return CGRect(x: (container.width - w) / 2, y: (container.height - h) / 2, width: w, height: h)
    }

    private func drawRunnerUp(ctx: GraphicsContext, rect: CGRect, detected: DetectedTable, shot: Shot) {
        let bounds = detected.bounds
        func pt(_ tablePoint: Vec) -> CGPoint {
            let n = bounds.toNormalized(tablePoint)
            return CGPoint(x: rect.minX + n.x * rect.width, y: rect.minY + n.y * rect.height)
        }
        let style = StrokeStyle(lineWidth: 2, lineCap: .round, dash: [6, 8])
        var aim = Path()
        aim.move(to: pt(detected.cue))
        aim.addLine(to: pt(shot.ghost))
        ctx.stroke(aim, with: .color(.white.opacity(0.28)), style: style)
    }

    private func drawOverlay(ctx: GraphicsContext, rect: CGRect, detected: DetectedTable, shot: Shot) {
        let bounds = detected.bounds
        func pt(_ tablePoint: Vec) -> CGPoint {
            let n = bounds.toNormalized(tablePoint)
            return CGPoint(x: rect.minX + n.x * rect.width, y: rect.minY + n.y * rect.height)
        }

        let cyan = Color(red: 56/255, green: 232/255, blue: 255/255)
        let gold = shot.scratchRisk ? Color(red: 255/255, green: 92/255, blue: 112/255) : Color(red: 255/255, green: 214/255, blue: 70/255)
        let ballR = CGFloat(bounds.height * (Table.ballRadius / Table.height)) * rect.height
        let lineW = max(2.5, ballR * 0.24)

        let tableRect = CGRect(
            x: rect.minX + bounds.left * rect.width,
            y: rect.minY + bounds.top * rect.height,
            width: bounds.width * rect.width,
            height: bounds.height * rect.height
        )
        ctx.stroke(Path(tableRect), with: .color(cyan.opacity(0.45)), lineWidth: max(1.5, lineW * 0.5))

        // Cue stick alignment glow + core.
        let aim = (shot.ghost - detected.cue).unit
        var stick = Path()
        stick.move(to: pt(detected.cue - aim * 60))
        stick.addLine(to: pt(detected.cue - aim * 540))
        ctx.stroke(stick, with: .color(Color(red: 255/255, green: 198/255, blue: 120/255).opacity(0.32)),
                   style: StrokeStyle(lineWidth: lineW * 3.0, lineCap: .round))
        ctx.stroke(stick, with: .color(Color(red: 225/255, green: 178/255, blue: 114/255)),
                   style: StrokeStyle(lineWidth: lineW * 1.8, lineCap: .round))

        // Cue -> ghost ball glowing line + crosshair.
        var aimPath = Path()
        aimPath.move(to: pt(detected.cue))
        aimPath.addLine(to: pt(shot.ghost))
        ctx.stroke(aimPath, with: .color(cyan.opacity(0.34)), style: StrokeStyle(lineWidth: lineW * 2.6, lineCap: .round))
        ctx.stroke(aimPath, with: .color(.white), style: StrokeStyle(lineWidth: lineW, lineCap: .round))

        let g = pt(shot.ghost)
        let gRect = CGRect(x: g.x - ballR, y: g.y - ballR, width: ballR * 2, height: ballR * 2)
        ctx.stroke(Path(ellipseIn: gRect), with: .color(cyan.opacity(0.40)), lineWidth: lineW * 2.2)
        ctx.stroke(Path(ellipseIn: gRect), with: .color(.white), lineWidth: lineW)

        // Object ball -> pocket glowing path.
        var objPath = Path()
        for (i, p) in shot.objectPath.enumerated() {
            if i == 0 { objPath.move(to: pt(p)) } else { objPath.addLine(to: pt(p)) }
        }
        ctx.stroke(objPath, with: .color(gold.opacity(0.34)), style: StrokeStyle(lineWidth: lineW * 2.6, lineCap: .round))
        ctx.stroke(objPath, with: .color(gold), style: StrokeStyle(lineWidth: lineW, lineCap: .round))

        let pk = pt(shot.pocket.target)
        let pkR = CGFloat(bounds.height * (Table.captureRadius / Table.height)) * rect.height
        let pkRect = CGRect(x: pk.x - pkR, y: pk.y - pkR, width: pkR * 2, height: pkR * 2)
        ctx.stroke(Path(ellipseIn: pkRect), with: .color(gold.opacity(0.36)), lineWidth: lineW * 2.2)
        ctx.stroke(Path(ellipseIn: pkRect), with: .color(gold), lineWidth: lineW)

        // Dashed cue path after contact.
        if let first = shot.cuePathAfter.first, let last = shot.cuePathAfter.last {
            var after = Path()
            after.move(to: pt(first))
            after.addLine(to: pt(last))
            ctx.stroke(
                after,
                with: .color(shot.scratchRisk ? Color(red: 255/255, green: 92/255, blue: 112/255) : cyan),
                style: StrokeStyle(lineWidth: lineW * 0.9, lineCap: .round, dash: [ballR * 1.1, ballR * 0.9])
            )
        }
    }
}
