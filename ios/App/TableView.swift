import SwiftUI

/// Refined billiard practice table grounded in real materials:
/// matte walnut-slate rails, tournament emerald cloth, crisp chalk-white aim line,
/// warm brass target path, and quiet dashed runner-up preview.
struct TableView: View {
    let model: TableModel

    @State private var dragging: Int?

    private static let rail = 112.0
    private static let grabRadius = 92.0

    private static let ballColors: [Color] = [
        rgb(232, 184, 34), rgb(34, 88, 178), rgb(198, 52, 54), rgb(106, 56, 148),
        rgb(224, 114, 42), rgb(28, 122, 68), rgb(128, 42, 52), rgb(22, 24, 28),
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
        let outerPath = Path(roundedRect: outer, cornerRadius: rail * 0.85)

        // Subtle table drop shadow.
        context.fill(
            Path(roundedRect: outer.offsetBy(dx: 0, dy: rail * 0.14), cornerRadius: rail * 0.85),
            with: .color(.black.opacity(0.42))
        )

        // Matte walnut-slate rail frame.
        context.fill(
            outerPath,
            with: .linearGradient(
                Gradient(colors: [Self.rgb(42, 35, 31), Self.rgb(24, 20, 18)]),
                startPoint: CGPoint(x: outer.minX, y: outer.minY),
                endPoint: CGPoint(x: outer.maxX, y: outer.maxY)
            )
        )
        context.stroke(outerPath, with: .color(.white.opacity(0.14)), lineWidth: max(0.8, 3.5 * layout.scale))

        // Tournament emerald cloth with natural overhead light falloff.
        context.fill(
            Path(felt),
            with: .radialGradient(
                Gradient(colors: [Self.rgb(24, 110, 86), Self.rgb(15, 76, 62)]),
                center: CGPoint(x: felt.midX, y: felt.midY),
                startRadius: 0,
                endRadius: felt.width * 0.62
            )
        )
        context.stroke(Path(felt), with: .color(.black.opacity(0.28)), lineWidth: max(1, 6 * layout.scale))

        // Quiet headstring reference line.
        let headX = layout.origin.x + Table.width * 0.25 * layout.scale
        context.stroke(
            Path {
                $0.move(to: CGPoint(x: headX, y: felt.minY))
                $0.addLine(to: CGPoint(x: headX, y: felt.maxY))
            },
            with: .color(.white.opacity(0.13)),
            lineWidth: max(0.7, 2.5 * layout.scale)
        )

        for pocket in Table.pockets {
            context.fill(layout.circle(pocket.target, Table.captureRadius), with: .color(Self.rgb(9, 10, 12)))
            context.stroke(
                layout.circle(pocket.target, Table.captureRadius),
                with: .color(.white.opacity(0.15)),
                lineWidth: max(0.7, 2.5 * layout.scale)
            )
        }
    }

    private func drawRunnerUp(_ context: inout GraphicsContext, _ layout: Layout, _ shot: Shot) {
        let style = StrokeStyle(
            lineWidth: max(1, 4 * layout.scale),
            lineCap: .round,
            dash: [16 * layout.scale, 22 * layout.scale]
        )
        context.stroke(layout.line([model.cue, shot.ghost]), with: .color(.white.opacity(0.20)), style: style)
        context.stroke(layout.line(shot.objectPath), with: .color(.white.opacity(0.20)), style: style)
    }

    private func drawShot(_ context: inout GraphicsContext, _ layout: Layout, _ shot: Shot) {
        func style(_ width: Double) -> StrokeStyle {
            StrokeStyle(lineWidth: width * layout.scale, lineCap: .round, lineJoin: .round)
        }

        let chalk = Self.rgb(245, 247, 250)
        let accent = shot.scratchRisk ? Self.rgb(224, 108, 117) : Self.rgb(226, 185, 111)
        let aim = (shot.ghost - model.cue).unit

        // Natural maple cue stick silhouette.
        context.stroke(
            layout.line([model.cue - aim * 60, model.cue - aim * 540]),
            with: .color(Self.rgb(198, 154, 98)),
            style: style(16)
        )

        // Crisp chalk-white aim line & ghost-ball ring with center dot.
        context.stroke(layout.line([model.cue, shot.ghost]), with: .color(chalk), style: style(6.5))
        context.stroke(layout.circle(shot.ghost, Table.ballRadius), with: .color(chalk.opacity(0.90)), style: style(5.5))
        context.fill(layout.circle(shot.ghost, Table.ballRadius * 0.14), with: .color(chalk.opacity(0.90)))

        // Warm brass object-ball path & pocket ring.
        context.stroke(layout.line(shot.objectPath), with: .color(accent), style: style(6.5))
        context.stroke(layout.circle(shot.pocket.target, Table.captureRadius * 1.06), with: .color(accent), style: style(6))

        // Quiet dashed cue leave path.
        var dashed = style(5)
        dashed.dash = [24 * layout.scale, 24 * layout.scale]
        context.stroke(
            layout.line(shot.cuePathAfter),
            with: .color(shot.scratchRisk ? Self.rgb(224, 108, 117) : Self.rgb(225, 232, 242).opacity(0.68)),
            style: dashed
        )
    }

    private func drawBall(_ context: inout GraphicsContext, _ layout: Layout, _ position: Vec, _ number: Int) {
        let radius = Table.ballRadius * layout.scale
        let ball = layout.circle(position, Table.ballRadius)
        let centre = layout.screen(position)

        let shadowRect = CGRect(
            x: centre.x - radius + radius * 0.12,
            y: centre.y - radius + radius * 0.16,
            width: radius * 2.02,
            height: radius * 2.02
        )
        context.fill(Path(ellipseIn: shadowRect), with: .color(.black.opacity(0.42)))

        if number == 0 {
            context.fill(ball, with: .color(Self.rgb(248, 248, 244)))
            return
        }
        let color = Self.ballColors[(number - 1) % 8]
        if number > 8 {
            context.fill(ball, with: .color(Self.rgb(248, 248, 244)))
            var band = context
            band.clip(to: Path(CGRect(
                x: centre.x - radius, y: centre.y - radius * 0.6, width: 2 * radius, height: radius * 1.2
            )))
            band.fill(ball, with: .color(color))
        } else {
            context.fill(ball, with: .color(color))
        }
        context.fill(layout.circle(position, Table.ballRadius * 0.64), with: .color(Self.rgb(248, 248, 244)))
        context.draw(
            Text("\(number)").font(.system(size: radius * 0.94, weight: .semibold)).foregroundStyle(Self.rgb(20, 22, 26)),
            at: centre
        )
    }
}
