import Observation

/// The balls on the practice table and the shots that can be made from there.
@Observable
final class TableModel {
    private(set) var cue = Vec(0, 0)
    /// Object balls by number, in the order they were added.
    private(set) var balls: [(number: Int, position: Vec)] = []
    private(set) var shots: [Shot] = []
    private var selected = 0

    init() { reset() }

    var shot: Shot? { shots.indices.contains(selected) ? shots[selected] : nil }
    var runnerUpShot: Shot? {
        guard shots.count > 1 else { return nil }
        return shots[selected == 0 ? 1 : 0]
    }
    var isAutoBest: Bool { selected == 0 && !shots.isEmpty }

    var headline: String {
        if balls.isEmpty { return "Add a ball to begin" }
        guard let shot else { return "No clear shot from here" }
        return "Ball \(balls[shot.ballIndex].number) to \(shot.pocket.name)"
    }

    var detail: String {
        guard let shot else { return "" }
        return "\(shot.advice) · \(shot.confidence)% likely"
    }

    var summary: String {
        detail.isEmpty ? headline : "\(headline) — \(detail)"
    }

    func reset() {
        cue = Vec(650, 800)
        balls = [(1, Vec(1800, 420)), (2, Vec(1450, 900)), (3, Vec(2150, 850))]
        solve()
    }

    func addBall() {
        guard let number = (1...15).first(where: { n in !balls.contains { $0.number == n } }),
              let spot = freeSpot()
        else { return }
        balls.append((number, spot))
        solve()
    }

    func nextShot() {
        if !shots.isEmpty { selected = (selected + 1) % shots.count }
    }

    /// Number 0 is the cue ball.
    func position(of number: Int) -> Vec? {
        number == 0 ? cue : balls.first { $0.number == number }?.position
    }

    /// The ball within `radius` of `point` that is closest to it.
    func ball(near point: Vec, within radius: Double) -> Int? {
        ([(number: 0, position: cue)] + balls)
            .filter { $0.position.distance(to: point) < radius }
            .min { $0.position.distance(to: point) < $1.position.distance(to: point) }?
            .number
    }

    func move(_ number: Int, to wanted: Vec) {
        guard let p = separate(wanted, from: others(than: number)) else { return }
        if number == 0 {
            cue = p
        } else if let i = balls.firstIndex(where: { $0.number == number }) {
            balls[i].position = p
        }
        solve()
    }

    func remove(_ number: Int) {
        balls.removeAll { $0.number == number }
        solve()
    }

    private func solve() {
        shots = ShotSolver.solve(cue: cue, balls: balls.map(\.position))
        selected = 0
    }

    private func others(than number: Int) -> [Vec] {
        ([(number: 0, position: cue)] + balls).filter { $0.number != number }.map(\.position)
    }

    /// Pushes `wanted` out of any ball it overlaps, or returns nil if there is no room.
    private func separate(_ wanted: Vec, from others: [Vec]) -> Vec? {
        let diameter = 2 * Table.ballRadius
        var p = Table.clamp(wanted)
        for _ in 0..<8 {
            guard let hit = others.first(where: { $0.distance(to: p) < diameter - 0.01 }) else { return p }
            var away = (p - hit).unit
            if away.length == 0 { away = Vec(1, 0) }
            p = Table.clamp(hit + away * diameter)
        }
        return nil
    }

    private func freeSpot() -> Vec? {
        let taken = others(than: -1)
        for row in 0...4 {
            for column in 0...20 {
                let p = Vec(
                    Table.width / 2 + Double(column - 10) * 100,
                    Table.height / 2 + Double(row - 2) * 100
                )
                if !taken.contains(where: { $0.distance(to: p) < 3 * Table.ballRadius }) { return p }
            }
        }
        return nil
    }
}
