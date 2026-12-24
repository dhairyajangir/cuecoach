import SwiftUI

/// 2027-styled interactive practice table with luminous shot guidance and runner-up preview.
struct TableView: View {
    let model: TableModel

    @State private var dragging: Int?

    private static let rail = 112.0
    private static let grabRadius = 92.0

    private static let ballColors: [Color] = [
        rgb(250, 198, 22), rgb(32, 102, 228), rgb(222, 48, 56), rgb(132, 58, 192),
        rgb(245, 124, 32), rgb(24, 152, 74), rgb(154, 42, 58), rgb(22, 24, 30),
    ]

    private static func rgb(_ r: Double, _ g: Double, _ b: Double) -> Color {
        Color(red: r / 255, green: g / 255, blue: b / 255)
    }

    private struct Layout {
        let scale: Double
        let origin: CGPoint

        init(_ size: CGSize) {
            scale = min(size.width / (Table.width + 2 * rail), size.height / (Table.height + 2 * rail))
            origin = CGPoint(
                x: (size.width - Table.width * scale) / 2,
                y: (size.height - Table.height * scale) / 2
            )
        }

        func screen(_ p: Vec) -> CGPoint { CGPoint(x: origin.x + p.x * scale, y: origin.y + p.y * scale) }
        func table(_ p: CGPoint) -> Vec { Vec((p.x - origin.x) / scale, (p.y - origin.y) / scale) }

        func circle(_ centre: Vec, _ radius: Double) -> Path {
            let c = screen(centre)
            let r = radius * scale
            return Path(ellipseIn: CGRect(x: c.x - r, y: c.y - r, width: 2 * r, height: 2 * r))
        }

        func line(_ points: [Vec]) -> Path {
            Path { $0.addLines(points.map(screen)) }
        }
    }

    var body: some View {
        GeometryReader { geometry in
            let layout = Layout(geometry.size)
            Canvas { context, _ in
                drawTable(&context, layout)
                if let runner = model.runnerUpShot { drawRunnerUp(&context, layout, runner) }
                if let shot = model.shot { drawShot(&context, layout, shot) }
                drawBall(&context, layout, model.cue, 0)
                for ball in model.balls { drawBall(&context, layout, ball.position, ball.number) }
            }
            .contentShape(Rectangle())
            .gesture(drag(layout))
        }
    }

    private func drag(_ layout: Layout) -> some Gesture {
        DragGesture(minimumDistance: 0)
            .onChanged { value in
                if dragging == nil {
                    dragging = model.ball(near: layout.table(value.startLocation), within: Self.grabRadius) ?? -1
                }
                if let number = dragging, number >= 0, value.translation != .zero {
                    model.move(number, to: layout.table(value.location))
                }
            }
            .onEnded { value in
                let at = layout.table(value.location)
                if let number = dragging, number > 0, at.distance(to: Table.clamp(at)) > Self.rail {
                    model.remove(number)
                }
                dragging = nil
            }
    }

    private func drawTable(_ context: inout GraphicsContext, _ layout: Layout) {
        let felt = CGRect(
            origin: layout.origin,
            size: CGSize(width: Table.width * layout.scale, height: Table.height * layout.scale)
        )
        let rail = Self.rail * layout.scale
        let outer = felt.insetBy(dx: -rail, dy: -rail)
        let outerPath = Path(roundedRect: outer, cornerRadius: rail * 0.9)

        context.fill(
            outerPath,
            with: .linearGradient(
                Gradient(colors: [Self.rgb(24, 34, 54), Self.rgb(11, 16, 28)]),
                startPoint: CGPoint(x: outer.minX, y: outer.minY),
                endPoint: CGPoint(x: outer.maxX, y: outer.maxY)
            )
        )
        context.stroke(
            outerPath,
            with: .color(Self.rgb(56, 232, 255).opacity(0.35)),
            lineWidth: max(1, 5 * layout.scale)
        )

        context.fill(
            Path(felt),
            with: .radialGradient(
                Gradient(colors: [Self.rgb(20, 122, 98), Self.rgb(10, 62, 56)]),
                center: CGPoint(x: felt.midX, y: felt.midY),
                startRadius: 0,
                endRadius: felt.width * 0.62
            )
        )
        context.stroke(Path(felt), with: .color(.white.opacity(0.28)), lineWidth: max(1, 4 * layout.scale))

        // Subtle headstring reference line.
        let headX = layout.origin.x + Table.width * 0.25 * layout.scale
        context.stroke(
            Path {
                $0.move(to: CGPoint(x: headX, y: felt.minY))
                $0.addLine(to: CGPoint(x: headX, y: felt.maxY))
            },
            with: .color(.white.opacity(0.14)),
            lineWidth: max(0.8, 3 * layout.scale)
        )

        for pocket in Table.pockets {
            context.fill(layout.circle(pocket.target, Table.captureRadius * 1.12), with: .color(.black.opacity(0.35)))
            context.fill(layout.circle(pocket.target, Table.captureRadius), with: .color(Self.rgb(7, 10, 16)))
            context.stroke(
                layout.circle(pocket.target, Table.captureRadius),
                with: .color(Self.rgb(56, 232, 255).opacity(0.28)),
                lineWidth: max(1, 3.5 * layout.scale)
            )
        }
    }

    private func drawRunnerUp(_ context: inout GraphicsContext, _ layout: Layout, _ shot: Shot) {
        let style = StrokeStyle(
            lineWidth: max(1, 5 * layout.scale),
            lineCap: .round,
            dash: [18 * layout.scale, 22 * layout.scale]
        )
        context.stroke(layout.line([model.cue, shot.ghost]), with: .color(.white.opacity(0.22)), style: style)
        context.stroke(layout.line(shot.objectPath), with: .color(.white.opacity(0.22)), style: style)
    }

    private func drawShot(_ context: inout GraphicsContext, _ layout: Layout, _ shot: Shot) {
        func style(_ width: Double) -> StrokeStyle {
            StrokeStyle(lineWidth: width * layout.scale, lineCap: .round, lineJoin: .round)
        }

        let cyan = Self.rgb(56, 232, 255)
        let gold = shot.scratchRisk ? Self.rgb(255, 92, 112) : Self.rgb(255, 214, 70)
        let aim = (shot.ghost - model.cue).unit

        // Cue stick alignment glow + core.
        context.stroke(
            layout.line([model.cue - aim * 60, model.cue - aim * 540]),
            with: .color(Self.rgb(255, 198, 120).opacity(0.28)),
            style: style(34)
        )
        context.stroke(
            layout.line([model.cue - aim * 60, model.cue - aim * 540]),
            with: .color(Self.rgb(225, 178, 114)),
            style: style(16)
        )

        // Glowing aim line + ghost-ball crosshair reticle.
        context.stroke(layout.line([model.cue, shot.ghost]), with: .color(cyan.opacity(0.30)), style: style(22))
        context.stroke(layout.line([model.cue, shot.ghost]), with: .color(.white), style: style(7.5))

        context.stroke(layout.circle(shot.ghost, Table.ballRadius), with: .color(cyan.opacity(0.38)), style: style(16))
        context.stroke(layout.circle(shot.ghost, Table.ballRadius), with: .color(.white), style: style(6.5))

        let g = layout.screen(shot.ghost)
        let cr = Table.ballRadius * layout.scale * 0.45
        context.stroke(
            Path {
                $0.move(to: CGPoint(x: g.x - cr, y: g.y)); $0.addLine(to: CGPoint(x: g.x + cr, y: g.y))
                $0.move(to: CGPoint(x: g.x, y: g.y - cr)); $0.addLine(to: CGPoint(x: g.x, y: g.y + cr))
            },
            with: .color(cyan.opacity(0.75)),
            style: style(4)
        )

        // Object ball path + glowing pocket lock ring.
        context.stroke(layout.line(shot.objectPath), with: .color(gold.opacity(0.30)), style: style(22))
        context.stroke(layout.line(shot.objectPath), with: .color(gold), style: style(7.5))
        context.stroke(layout.circle(shot.pocket.target, Table.captureRadius * 1.15), with: .color(gold.opacity(0.34)), style: style(18))
        context.stroke(layout.circle(shot.pocket.target, Table.captureRadius * 1.05), with: .color(gold), style: style(7))

        var dashed = style(6.5)
        dashed.dash = [28 * layout.scale, 26 * layout.scale]
        context.stroke(
            layout.line(shot.cuePathAfter),
            with: .color(shot.scratchRisk ? Self.rgb(255, 92, 112) : cyan),
            style: dashed
        )
    }

    private func drawBall(_ context: inout GraphicsContext, _ layout: Layout, _ position: Vec, _ number: Int) {
        let radius = Table.ballRadius * layout.scale
        let ball = layout.circle(position, Table.ballRadius)
        let centre = layout.screen(position)

        // Soft contact shadow.
        let shadowRect = CGRect(
            x: centre.x - radius + radius * 0.14,
            y: centre.y - radius + radius * 0.18,
            width: radius * 2.04,
            height: radius * 2.04
        )
        context.fill(Path(ellipseIn: shadowRect), with: .color(.black.opacity(0.45)))

        if number == 0 {
            context.fill(ball, with: .color(.white))
            context.stroke(ball, with: .color(Self.rgb(56, 232, 255).opacity(0.35)), lineWidth: max(0.8, 3 * layout.scale))
            return
        }
        let color = Self.ballColors[(number - 1) % 8]
        if number > 8 {
            context.fill(ball, with: .color(.white))
            var band = context
            band.clip(to: Path(CGRect(
                x: centre.x - radius, y: centre.y - radius * 0.6, width: 2 * radius, height: radius * 1.2
            )))
            band.fill(ball, with: .color(color))
        } else {
            context.fill(ball, with: .color(color))
        }
        context.fill(layout.circle(position, Table.ballRadius * 0.64), with: .color(.white))
        context.draw(
            Text("\(number)").font(.system(size: radius * 0.96, weight: .semibold)).foregroundStyle(Self.rgb(16, 20, 28)),
            at: centre
        )
    }
}
