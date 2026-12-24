import PhotosUI
import SwiftUI
import UIKit

/// Calm, material-grounded screenshot analyzer for iOS.
/// Automatically detects the table & cue ball, ranks the best shot, and draws an
/// adjustable-opacity aim guide over the imported screenshot.
struct ScreenshotAnalyzerView: View {
    @Environment(\.dismiss) private var dismiss

    @State private var selectedItem: PhotosPickerItem?
    @State private var image: UIImage?
    @State private var detected: DetectedTable?
    @State private var shots: [Shot] = []
    @State private var shotIndex = 0
    @State private var showOverlay = true
    @State private var overlayOpacity: Double = 0.85
    @State private var headline = "Scan a screenshot"
    @State private var detail = "Pick an 8 Ball Pool screenshot to see the best shot."

    private static let brass = Color(red: 226/255, green: 185/255, blue: 111/255)
    private static let danger = Color(red: 224/255, green: 108/255, blue: 117/255)

    var body: some View {
        ZStack {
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
                    GlassPillButton("Close") { dismiss() }

                    VStack(alignment: .leading, spacing: 1) {
                        Text(headline)
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(Color(red: 245/255, green: 247/255, blue: 250/255))
                            .lineLimit(1)
                        if !detail.isEmpty {
                            Text(detail)
                                .font(.caption)
                                .foregroundStyle(Color(red: 200/255, green: 208/255, blue: 220/255).opacity(0.76))
                                .lineLimit(1)
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)

                    PhotosPicker(selection: $selectedItem, matching: .images) {
                        Text("Pick image")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(Color(red: 16/255, green: 14/255, blue: 10/255))
                            .padding(.horizontal, 13)
                            .padding(.vertical, 7)
                            .background(Self.brass, in: Capsule())
                    }

                    if !shots.isEmpty {
                        GlassPillButton("Alt") {
                            shotIndex = (shotIndex + 1) % shots.count
                            updateStatus()
                        }
                    }
                }
                .padding(.horizontal, 14)
                .padding(.vertical, 8)
                .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 16, style: .continuous)
                        .stroke(.white.opacity(0.11), lineWidth: 1)
                )
                .padding(.horizontal, 12)

                GeometryReader { geo in
                    ZStack {
                        if let image {
                            let fit = fittedRect(imageSize: image.size, in: geo.size)
                            Image(uiImage: image)
                                .resizable()
                                .scaledToFit()
                                .frame(width: fit.width, height: fit.height)
                                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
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
                                description: Text("Pick a screenshot from 8 Ball Pool to see the best shot.")
                            )
                        }
                    }
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                }

                // Bottom frosted opacity & toggle dock.
                HStack(spacing: 14) {
                    Toggle("Overlay", isOn: $showOverlay)
                        .font(.caption.weight(.medium))
                        .tint(Self.brass)
                        .fixedSize()

                    Text("Opacity \(Int(overlayOpacity * 100))%")
                        .font(.caption.monospacedDigit())
                        .foregroundStyle(Color(red: 200/255, green: 208/255, blue: 220/255).opacity(0.8))

                    Slider(value: $overlayOpacity, in: 0.1...1.0)
                        .tint(Self.brass)
                        .frame(maxWidth: 220)
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 8)
                .background(.ultraThinMaterial, in: Capsule())
                .overlay(Capsule().stroke(.white.opacity(0.11), lineWidth: 1))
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
            headline = "Could not load image"
            detail = ""
            return
        }
        image = uiImage
        guard let result = analyze(uiImage) else {
            detected = nil
            shots = []
            shotIndex = 0
            headline = "No pool table found"
            detail = "Try a full-screen screenshot of the table."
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
            headline = "No clear shot found"
            detail = "Detected \(detected.balls.count) object ball(s)."
            return
        }
        headline = "Aim to \(shot.pocket.name)"
        detail = "\(shot.advice) · \(shot.confidence)% likely"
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
        let style = StrokeStyle(lineWidth: 1.5, lineCap: .round, dash: [6, 8])
        var aim = Path()
        aim.move(to: pt(detected.cue))
        aim.addLine(to: pt(shot.ghost))
        ctx.stroke(aim, with: .color(.white.opacity(0.24)), style: style)
    }

    private func drawOverlay(ctx: GraphicsContext, rect: CGRect, detected: DetectedTable, shot: Shot) {
        let bounds = detected.bounds
        func pt(_ tablePoint: Vec) -> CGPoint {
            let n = bounds.toNormalized(tablePoint)
            return CGPoint(x: rect.minX + n.x * rect.width, y: rect.minY + n.y * rect.height)
        }

        let chalk = Color(red: 245/255, green: 247/255, blue: 250/255)
        let accent = shot.scratchRisk ? Self.danger : Self.brass
        let ballR = CGFloat(bounds.height * (Table.ballRadius / Table.height)) * rect.height
        let lineW = max(2.2, ballR * 0.22)

        let tableRect = CGRect(
            x: rect.minX + bounds.left * rect.width,
            y: rect.minY + bounds.top * rect.height,
            width: bounds.width * rect.width,
            height: bounds.height * rect.height
        )
        ctx.stroke(Path(tableRect), with: .color(.white.opacity(0.28)), lineWidth: 1.2)

        let aim = (shot.ghost - detected.cue).unit
        var stick = Path()
        stick.move(to: pt(detected.cue - aim * 60))
        stick.addLine(to: pt(detected.cue - aim * 540))
        ctx.stroke(stick, with: .color(Color(red: 198/255, green: 154/255, blue: 98/255)),
                   style: StrokeStyle(lineWidth: lineW * 1.7, lineCap: .round))

        var aimPath = Path()
        aimPath.move(to: pt(detected.cue))
        aimPath.addLine(to: pt(shot.ghost))
        ctx.stroke(aimPath, with: .color(chalk), style: StrokeStyle(lineWidth: lineW, lineCap: .round))

        let g = pt(shot.ghost)
        let gRect = CGRect(x: g.x - ballR, y: g.y - ballR, width: ballR * 2, height: ballR * 2)
        ctx.stroke(Path(ellipseIn: gRect), with: .color(chalk.opacity(0.92)), lineWidth: lineW)
        let dotR = max(2, ballR * 0.14)
        ctx.fill(Path(ellipseIn: CGRect(x: g.x - dotR, y: g.y - dotR, width: dotR * 2, height: dotR * 2)), with: .color(chalk))

        var objPath = Path()
        for (i, p) in shot.objectPath.enumerated() {
            if i == 0 { objPath.move(to: pt(p)) } else { objPath.addLine(to: pt(p)) }
        }
        ctx.stroke(objPath, with: .color(accent), style: StrokeStyle(lineWidth: lineW, lineCap: .round))

        let pk = pt(shot.pocket.target)
        let pkR = CGFloat(bounds.height * (Table.captureRadius / Table.height)) * rect.height
        let pkRect = CGRect(x: pk.x - pkR, y: pk.y - pkR, width: pkR * 2, height: pkR * 2)
        ctx.stroke(Path(ellipseIn: pkRect), with: .color(accent), lineWidth: lineW)

        if let first = shot.cuePathAfter.first, let last = shot.cuePathAfter.last {
            var after = Path()
            after.move(to: pt(first))
            after.addLine(to: pt(last))
            ctx.stroke(
                after,
                with: .color(shot.scratchRisk ? Self.danger : Color(red: 225/255, green: 232/255, blue: 242/255).opacity(0.72)),
                style: StrokeStyle(lineWidth: lineW * 0.85, lineCap: .round, dash: [ballR * 1.0, ballR * 0.9])
            )
        }
    }
}
