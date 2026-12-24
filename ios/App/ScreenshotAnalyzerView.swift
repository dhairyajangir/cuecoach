import PhotosUI
import SwiftUI
import UIKit

/// Analyzes an 8-ball pool screenshot and draws a transparent, adjustable-opacity aim overlay.
/// iOS does not permit drawing persistent pass-through overlays over third-party apps,
/// so screenshot analysis provides the same ShotSolver & FrameDetector guidance inside CueCoach.
struct ScreenshotAnalyzerView: View {
    @Environment(\.dismiss) private var dismiss

    @State private var selectedItem: PhotosPickerItem?
    @State private var image: UIImage?
    @State private var detected: DetectedTable?
    @State private var shots: [Shot] = []
    @State private var shotIndex = 0
    @State private var showOverlay = true
    @State private var overlayOpacity: Double = 0.78
    @State private var statusText = "Pick an 8 Ball Pool screenshot to analyze."

    var body: some View {
        VStack(spacing: 8) {
            HStack(spacing: 12) {
                Button("Close") { dismiss() }
                PhotosPicker(selection: $selectedItem, matching: .images) {
                    Label("Pick screenshot", systemImage: "photo")
                }
                Toggle("Overlay", isOn: $showOverlay)
                    .toggleStyle(.switch)
                    .fixedSize()
                HStack(spacing: 6) {
                    Text("Opacity \(Int(overlayOpacity * 100))%")
                        .font(.caption)
                        .monospacedDigit()
                    Slider(value: $overlayOpacity, in: 0.1...1.0)
                        .frame(maxWidth: 140)
                }
                if !shots.isEmpty {
                    Button("Next shot") {
                        shotIndex = (shotIndex + 1) % shots.count
                        updateStatus()
                    }
                }
            }
            .buttonStyle(.bordered)
            .padding(.horizontal)

            Text(statusText)
                .font(.caption)
                .foregroundStyle(.white.opacity(0.9))
                .lineLimit(1)

            GeometryReader { geo in
                ZStack {
                    if let image {
                        let fit = fittedRect(imageSize: image.size, in: geo.size)
                        Image(uiImage: image)
                            .resizable()
                            .scaledToFit()
                            .frame(width: fit.width, height: fit.height)
                            .position(x: fit.midX, y: fit.midY)

                        if showOverlay, let detected, let shot = currentShot {
                            Canvas { ctx, _ in
                                drawOverlay(ctx: ctx, rect: fit, detected: detected, shot: shot)
                            }
                            .opacity(overlayOpacity)
                            .allowsHitTesting(false)
                        }
                    } else {
                        ContentUnavailableView(
                            "No screenshot selected",
                            systemImage: "viewfinder",
                            description: Text("Import a screenshot from 8 Ball Pool to see aim guidelines.")
                        )
                    }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            }
        }
        .padding(.vertical, 8)
        .foregroundStyle(.white)
        .tint(.white)
        .background(Color(red: 24 / 255, green: 32 / 255, blue: 52 / 255).ignoresSafeArea())
        .onChange(of: selectedItem) { _, item in
            guard let item else { return }
            Task { await loadAndAnalyze(item) }
        }
    }

    private var currentShot: Shot? {
        shots.indices.contains(shotIndex) ? shots[shotIndex] : nil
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
        var text = "\(shotIndex + 1)/\(shots.count) · \(shot.pocket.name) · cut \(Int(shot.cutDegrees.rounded()))°"
        if shot.isBank { text += " · bank (estimate)" }
        if shot.scratchRisk { text += " · scratch risk" }
        statusText = text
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

    private func drawOverlay(ctx: GraphicsContext, rect: CGRect, detected: DetectedTable, shot: Shot) {
        let bounds = detected.bounds
        func pt(_ tablePoint: Vec) -> CGPoint {
            let n = bounds.toNormalized(tablePoint)
            return CGPoint(x: rect.minX + n.x * rect.width, y: rect.minY + n.y * rect.height)
        }

        let ballR = CGFloat(bounds.height * (Table.ballRadius / Table.height)) * rect.height
        let lineW = max(2.5, ballR * 0.24)

        let tableRect = CGRect(
            x: rect.minX + bounds.left * rect.width,
            y: rect.minY + bounds.top * rect.height,
            width: bounds.width * rect.width,
            height: bounds.height * rect.height
        )
        ctx.stroke(Path(tableRect), with: .color(.cyan.opacity(0.55)), lineWidth: max(1.5, lineW * 0.5))

        // Cue stick alignment line behind white ball.
        let aim = (shot.ghost - detected.cue).unit
        var stick = Path()
        stick.move(to: pt(detected.cue - aim * 60))
        stick.addLine(to: pt(detected.cue - aim * 520))
        ctx.stroke(stick, with: .color(Color(red: 214/255, green: 160/255, blue: 92/255)),
                   style: StrokeStyle(lineWidth: lineW * 1.9, lineCap: .round))

        // Cue ball -> ghost ball ring.
        var aimPath = Path()
        aimPath.move(to: pt(detected.cue))
        aimPath.addLine(to: pt(shot.ghost))
        ctx.stroke(aimPath, with: .color(.white), style: StrokeStyle(lineWidth: lineW, lineCap: .round))
        let g = pt(shot.ghost)
        ctx.stroke(Path(ellipseIn: CGRect(x: g.x - ballR, y: g.y - ballR, width: ballR * 2, height: ballR * 2)),
                   with: .color(.white), lineWidth: lineW)

        // Object ball -> pocket path.
        var objPath = Path()
        for (i, p) in shot.objectPath.enumerated() {
            if i == 0 { objPath.move(to: pt(p)) } else { objPath.addLine(to: pt(p)) }
        }
        ctx.stroke(objPath, with: .color(.yellow), style: StrokeStyle(lineWidth: lineW, lineCap: .round))
        let pk = pt(shot.pocket.target)
        let pkR = CGFloat(bounds.height * (Table.captureRadius / Table.height)) * rect.height
        ctx.stroke(Path(ellipseIn: CGRect(x: pk.x - pkR, y: pk.y - pkR, width: pkR * 2, height: pkR * 2)),
                   with: .color(.yellow), lineWidth: lineW)

        // Dashed cue path after contact.
        if let first = shot.cuePathAfter.first, let last = shot.cuePathAfter.last {
            var after = Path()
            after.move(to: pt(first))
            after.addLine(to: pt(last))
            ctx.stroke(
                after,
                with: .color(shot.scratchRisk ? .red : .blue.opacity(0.85)),
                style: StrokeStyle(lineWidth: lineW, lineCap: .round, dash: [ballR * 1.1, ballR * 0.9])
            )
        }
    }
}
