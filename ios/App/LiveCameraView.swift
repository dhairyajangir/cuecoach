import AVFoundation
import SwiftUI
import UIKit

/// Live real-time camera analyzer for iOS.
/// Streams frames from `AVCaptureSession`, runs `FrameDetector` + `ShotSolver` off the main thread,
/// and draws an adjustable-opacity aim guide over the live video feed — no screenshots needed.
struct LiveCameraView: View {
    @Environment(\.dismiss) private var dismiss

    @StateObject private var model = LiveCameraModel()
    @State private var showOverlay = true
    @State private var overlayOpacity: Double = 0.85

    private static let brass = Color(red: 226/255, green: 185/255, blue: 111/255)
    private static let danger = Color(red: 224/255, green: 108/255, blue: 117/255)

    var body: some View {
        ZStack {
            Color(red: 14/255, green: 17/255, blue: 22/255).ignoresSafeArea()

            if model.authorized {
                CameraPreview(session: model.session)
                    .ignoresSafeArea()

                if showOverlay, let detected = model.detected, let shot = model.currentShot {
                    GeometryReader { geo in
                        Canvas { ctx, size in
                            if let runner = model.runnerUpShot {
                                drawRunnerUp(ctx: ctx, size: size, detected: detected, shot: runner)
                            }
                            drawOverlay(ctx: ctx, size: size, detected: detected, shot: shot)
                        }
                        .frame(width: geo.size.width, height: geo.size.height)
                    }
                    .ignoresSafeArea()
                    .opacity(overlayOpacity)
                    .allowsHitTesting(false)
                }
            } else {
                ContentUnavailableView(
                    "Camera access needed",
                    systemImage: "camera",
                    description: Text("Allow camera access to analyze a pool table live with no screenshots.")
                )
            }

            VStack {
                HStack(spacing: 10) {
                    GlassPillButton("Close") {
                        model.stop()
                        dismiss()
                    }

                    VStack(alignment: .leading, spacing: 1) {
                        Text(model.headline)
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(Color(red: 245/255, green: 247/255, blue: 250/255))
                            .lineLimit(1)
                        Text(model.detail)
                            .font(.caption)
                            .foregroundStyle(Color(red: 200/255, green: 208/255, blue: 220/255).opacity(0.80))
                            .lineLimit(1)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)

                    if model.shots.count > 1 {
                        GlassPillButton("Alt") { model.nextShot() }
                    }
                }
                .padding(.horizontal, 14)
                .padding(.vertical, 8)
                .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 16, style: .continuous)
                        .stroke(.white.opacity(0.12), lineWidth: 1)
                )
                .padding(.horizontal, 12)
                .padding(.top, 8)

                Spacer()

                HStack(spacing: 14) {
                    Toggle("Overlay", isOn: $showOverlay)
                        .font(.caption.weight(.medium))
                        .tint(Self.brass)
                        .fixedSize()

                    Text("Opacity \(Int(overlayOpacity * 100))%")
                        .font(.caption.monospacedDigit())
                        .foregroundStyle(Color(red: 200/255, green: 208/255, blue: 220/255).opacity(0.82))

                    Slider(value: $overlayOpacity, in: 0.1...1.0)
                        .tint(Self.brass)
                        .frame(maxWidth: 220)
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 8)
                .background(.ultraThinMaterial, in: Capsule())
                .overlay(Capsule().stroke(.white.opacity(0.12), lineWidth: 1))
                .padding(.bottom, 10)
            }
        }
        .preferredColorScheme(.dark)
        .onAppear { model.start() }
        .onDisappear { model.stop() }
    }

    private func drawRunnerUp(ctx: GraphicsContext, size: CGSize, detected: DetectedTable, shot: Shot) {
        let bounds = detected.bounds
        func pt(_ tablePoint: Vec) -> CGPoint {
            let n = bounds.toNormalized(tablePoint)
            return CGPoint(x: n.x * size.width, y: n.y * size.height)
        }
        let style = StrokeStyle(lineWidth: 1.5, lineCap: .round, dash: [6, 8])
        var aim = Path()
        aim.move(to: pt(detected.cue))
        aim.addLine(to: pt(shot.ghost))
        ctx.stroke(aim, with: .color(.white.opacity(0.24)), style: style)
    }

    private func drawOverlay(ctx: GraphicsContext, size: CGSize, detected: DetectedTable, shot: Shot) {
        let bounds = detected.bounds
        func pt(_ tablePoint: Vec) -> CGPoint {
            let n = bounds.toNormalized(tablePoint)
            return CGPoint(x: n.x * size.width, y: n.y * size.height)
        }

        let chalk = Color(red: 245/255, green: 247/255, blue: 250/255)
        let accent = shot.scratchRisk ? Self.danger : Self.brass
        let ballR = CGFloat(bounds.height * (Table.ballRadius / Table.height)) * size.height
        let lineW = max(2.2, ballR * 0.22)

        let tableRect = CGRect(
            x: bounds.left * size.width,
            y: bounds.top * size.height,
            width: bounds.width * size.width,
            height: bounds.height * size.height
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
        let pkR = CGFloat(bounds.height * (Table.captureRadius / Table.height)) * size.height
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

private final class LiveCameraModel: NSObject, ObservableObject, AVCaptureVideoDataOutputSampleBufferDelegate {
    let session = AVCaptureSession()

    @Published var authorized = false
    @Published var detected: DetectedTable?
    @Published var shots: [Shot] = []
    @Published var shotIndex = 0
    @Published var headline = "Looking for table"
    @Published var detail = "Point camera at the 8-ball pool table."

    private let queue = DispatchQueue(label: "com.cuecoach.camera")
    private var configured = false
    private var lastFrameTime: CFAbsoluteTime = 0
    private var processing = false

    var currentShot: Shot? {
        shots.indices.contains(shotIndex) ? shots[shotIndex] : nil
    }

    var runnerUpShot: Shot? {
        guard shots.count > 1 else { return nil }
        return shots[shotIndex == 0 ? 1 : 0]
    }

    func start() {
        switch AVCaptureDevice.authorizationStatus(for: .video) {
        case .authorized:
            authorized = true
            configureAndRun()
        case .notDetermined:
            AVCaptureDevice.requestAccess(for: .video) { [weak self] granted in
                DispatchQueue.main.async {
                    self?.authorized = granted
                    if granted { self?.configureAndRun() }
                }
            }
        default:
            authorized = false
        }
    }

    func stop() {
        queue.async { [weak self] in
            if self?.session.isRunning == true {
                self?.session.stopRunning()
            }
        }
    }

    func nextShot() {
        guard !shots.isEmpty else { return }
        shotIndex = (shotIndex + 1) % shots.count
        updateLabels()
    }

    private func configureAndRun() {
        queue.async { [weak self] in
            guard let self else { return }
            if !self.configured {
                self.session.beginConfiguration()
                self.session.sessionPreset = .hd1280x720

                guard let device = AVCaptureDevice.default(.builtInWideAngleCamera, for: .video, position: .back),
                      let input = try? AVCaptureDeviceInput(device: device),
                      self.session.canAddInput(input) else {
                    self.session.commitConfiguration()
                    return
                }
                self.session.addInput(input)

                let output = AVCaptureVideoDataOutput()
                output.videoSettings = [kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA]
                output.alwaysDiscardsLateVideoFrames = true
                output.setSampleBufferDelegate(self, queue: self.queue)
                if self.session.canAddOutput(output) {
                    self.session.addOutput(output)
                }
                self.session.commitConfiguration()
                self.configured = true
            }
            if !self.session.isRunning {
                self.session.startRunning()
            }
        }
    }

    func captureOutput(_ output: AVCaptureOutput, didOutput sampleBuffer: CMSampleBuffer, from connection: AVCaptureConnection) {
        let now = CFAbsoluteTimeGetCurrent()
        if processing || now - lastFrameTime < 0.14 { return }
        guard let pixelBuffer = CMSampleBufferGetImageBuffer(sampleBuffer) else { return }

        processing = true
        lastFrameTime = now
        defer { processing = false }

        CVPixelBufferLockBaseAddress(pixelBuffer, .readOnly)
        defer { CVPixelBufferUnlockBaseAddress(pixelBuffer, .readOnly) }

        let srcW = CVPixelBufferGetWidth(pixelBuffer)
        let srcH = CVPixelBufferGetHeight(pixelBuffer)
        let bytesPerRow = CVPixelBufferGetBytesPerRow(pixelBuffer)
        guard let base = CVPixelBufferGetBaseAddress(pixelBuffer)?.assumingMemoryBound(to: UInt8.self) else { return }

        let targetW = 360
        let targetH = max(180, targetW * srcH / max(1, srcW))
        var argb = [UInt32](repeating: 0, count: targetW * targetH)
        for y in 0..<targetH {
            let sy = y * srcH / targetH
            let row = sy * bytesPerRow
            for x in 0..<targetW {
                let sx = x * srcW / targetW
                let idx = row + sx * 4
                let b = UInt32(base[idx])
                let g = UInt32(base[idx + 1])
                let r = UInt32(base[idx + 2])
                argb[y * targetW + x] = (0xFF << 24) | (r << 16) | (g << 8) | b
            }
        }

        let result = FrameDetector.detect(argb: argb, width: targetW, height: targetH)
        let solved = result.map { ShotSolver.solve(cue: $0.cue, balls: $0.balls) } ?? []

        DispatchQueue.main.async { [weak self] in
            guard let self else { return }
            let prev = self.currentShot
            self.detected = result
            self.shots = solved
            if solved.isEmpty {
                self.shotIndex = 0
            } else if let prev, self.shotIndex == 0,
                      let idx = solved.firstIndex(where: {
                          $0.pocket.name == prev.pocket.name &&
                              $0.ghost.distance(to: prev.ghost) < Table.ballRadius * 2.5
                      }),
                      idx > 0 && solved[idx].difficulty <= solved[0].difficulty + 4.0 {
                self.shotIndex = idx
            } else {
                self.shotIndex = min(self.shotIndex, solved.count - 1)
            }
            self.updateLabels()
        }
    }

    private func updateLabels() {
        guard let detected else {
            headline = "Looking for table"
            detail = "Point camera at the 8-ball pool table."
            return
        }
        guard let shot = currentShot else {
            headline = "Table detected"
            detail = "\(detected.balls.count) object ball(s), no clear shot."
            return
        }
        headline = "Aim to \(shot.pocket.name)"
        detail = "\(shot.advice) · \(shot.confidence)% likely"
    }
}

private struct CameraPreview: UIViewRepresentable {
    let session: AVCaptureSession

    func makeUIView(context: Context) -> PreviewView {
        let view = PreviewView()
        view.previewLayer.session = session
        view.previewLayer.videoGravity = .resizeAspectFill
        return view
    }

    func updateUIView(_ uiView: PreviewView, context: Context) {
        uiView.previewLayer.session = session
    }

    final class PreviewView: UIView {
        override class var layerClass: AnyClass { AVCaptureVideoPreviewLayer.self }
        var previewLayer: AVCaptureVideoPreviewLayer { layer as! AVCaptureVideoPreviewLayer }
    }
}
