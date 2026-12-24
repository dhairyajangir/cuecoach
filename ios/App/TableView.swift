import SwiftUI

/// Draws the table and the selected shot, and lets balls be dragged.
struct TableView: View {
    let model: TableModel

    @State private var dragging: Int?

    private static let rail = 110.0
    /// Wider than a ball so that a finger can pick one up.
    private static let grabRadius = 90.0

    private static let ballColors: [Color] = [
        rgb(245, 190, 0), rgb(25, 80, 190), rgb(200, 35, 35), rgb(110, 40, 140),
        rgb(235, 110, 20), rgb(20, 120, 50), rgb(125, 30, 40), rgb(20, 20, 20),
    ]

    private static func rgb(_ r: Double, _ g: Double, _ b: Double) -> Color {
        Color(red: r / 255, green: g / 255, blue: b / 255)
    }

    /// Maps table millimetres to points on screen.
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
                // A plain touch must not rebuild the list and lose the selected shot.
                if let number = dragging, number >= 0, value.translation != .zero {
                    model.move(number, to: layout.table(value.location))
                }
            }
            .onEnded { value in
                // Dropping an object ball beyond the rail takes it off the table.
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
        context.fill(
            Path(roundedRect: felt.insetBy(dx: -rail, dy: -rail), cornerRadius: rail),
            with: .color(Self.rgb(62, 39, 35))
        )
        context.fill(Path(felt), with: .color(Self.rgb(27, 110, 83)))
        for pocket in Table.pockets {
            context.fill(layout.circle(pocket.target, Table.captureRadius), with: .color(Self.rgb(12, 12, 12)))
        }
    }

    private func drawShot(_ context: inout GraphicsContext, _ layout: Layout, _ shot: Shot) {
        func style(_ width: Double) -> StrokeStyle {
            StrokeStyle(lineWidth: width * layout.scale, lineCap: .round)
        }

        let aim = (shot.ghost - model.cue).unit
        context.stroke(
            layout.line([model.cue - aim * 60, model.cue - aim * 520]),
            with: .color(Self.rgb(214, 160, 92)), style: style(18)
        )
        context.stroke(layout.line([model.cue, shot.ghost]), with: .color(.white), style: style(8))
        context.stroke(layout.circle(shot.ghost, Table.ballRadius), with: .color(.white), style: style(8))

        let gold = GraphicsContext.Shading.color(Self.rgb(255, 214, 64))
        context.stroke(layout.line(shot.objectPath), with: gold, style: style(8))
        context.stroke(layout.circle(shot.pocket.target, Table.captureRadius), with: gold, style: style(8))

        var dashed = style(8)
        dashed.dash = [30 * layout.scale, 30 * layout.scale]
        context.stroke(
            layout.line(shot.cuePathAfter),
            with: .color(shot.scratchRisk ? Self.rgb(255, 82, 82) : Self.rgb(144, 202, 249)),
            style: dashed
        )
    }

    private func drawBall(_ context: inout GraphicsContext, _ layout: Layout, _ position: Vec, _ number: Int) {
        let radius = Table.ballRadius * layout.scale
        let ball = layout.circle(position, Table.ballRadius)
        if number == 0 {
            context.fill(ball, with: .color(.white))
            return
        }
        let color = Self.ballColors[(number - 1) % 8]
        let centre = layout.screen(position)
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
        context.fill(layout.circle(position, Table.ballRadius * 0.66), with: .color(.white))
        context.draw(
            Text("\(number)").font(.system(size: radius)).foregroundStyle(.black),
            at: centre
        )
    }
}
