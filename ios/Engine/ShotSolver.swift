import Foundation

struct Shot: Sendable {
    let ballIndex: Int
    let pocket: Pocket
    /// Cue ball centre at the moment of contact.
    let ghost: Vec
    let cutDegrees: Double
    /// Object ball, then the cushion bounce for a bank, then the pocket.
    let objectPath: [Vec]
    /// Rough cue ball path after contact, assuming a stun shot.
    let cuePathAfter: [Vec]
    let scratchRisk: Bool
    /// Lower is easier.
    let difficulty: Double
    /// Estimated make confidence (8..99).
    let confidence: Int
    /// Short badge ("EASY", "CLEAN", "TRICKY", "BANK", "RISKY").
    let tier: String
    /// Concise auto-coaching instruction for where/how to hit.
    let advice: String

    var isBank: Bool { objectPath.count > 2 }
}

enum ShotSolver {
    private static let maxCutDegrees = 75.0
    private static let r = Table.ballRadius

    /// Keeps bank bounces away from the pocket mouths, where there is no cushion.
    private static let pocketMouth = 100.0
    private static let afterContactReach = 1200.0
    private static let step = 5.0

    private struct Cushion {
        let vertical: Bool
        let at: Double

        func coordinate(_ p: Vec) -> Double { vertical ? p.x : p.y }
        func mirror(_ p: Vec) -> Vec { vertical ? Vec(2 * at - p.x, p.y) : Vec(p.x, 2 * at - p.y) }
    }

    private static let cushions = [
        Cushion(vertical: true, at: r),
        Cushion(vertical: true, at: Table.width - r),
        Cushion(vertical: false, at: r),
        Cushion(vertical: false, at: Table.height - r),
    ]

    /// Every makeable shot, easiest first.
    static func solve(cue: Vec, balls: [Vec]) -> [Shot] {
        var shots: [Shot] = []
        for (index, ball) in balls.enumerated() {
            var others = balls
            others.remove(at: index)
            for pocket in Table.pockets {
                if let s = direct(cue, index, ball, others, pocket) { shots.append(s) }
                for cushion in cushions {
                    if let s = bank(cue, index, ball, others, pocket, cushion) { shots.append(s) }
                }
            }
        }
        return shots.sorted { $0.difficulty < $1.difficulty }
    }

    private static func direct(_ cue: Vec, _ index: Int, _ ball: Vec, _ others: [Vec], _ pocket: Pocket) -> Shot? {
        guard entersPocket(ball, pocket),
              Geometry.pathClear(from: ball, to: pocket.target, others: others)
        else { return nil }
        return shot(cue, index, others, pocket, [ball, pocket.target])
    }

    private static func bank(
        _ cue: Vec, _ index: Int, _ ball: Vec, _ others: [Vec], _ pocket: Pocket, _ cushion: Cushion
    ) -> Shot? {
        // A pocket sitting on this cushion cannot be banked into off it.
        if abs(cushion.coordinate(pocket.target) - cushion.at) < 2 * r { return nil }

        let mirrored = cushion.mirror(pocket.target)
        let travel = cushion.coordinate(mirrored) - cushion.coordinate(ball)
        if travel == 0 { return nil }
        let t = (cushion.at - cushion.coordinate(ball)) / travel
        if t <= 0 || t >= 1 { return nil }

        let bounce = ball + (mirrored - ball) * t
        // The cue ball is still close to the contact point when the ball comes back.
        let ghost = Geometry.ghostBall(ball, towards: bounce)
        guard Table.contains(bounce),
              !Table.pockets.contains(where: { $0.target.distance(to: bounce) < pocketMouth }),
              entersPocket(bounce, pocket),
              Geometry.pathClear(from: ball, to: bounce, others: others),
              Geometry.pathClear(from: bounce, to: pocket.target, others: others + [ghost])
        else { return nil }
        return shot(cue, index, others, pocket, [ball, bounce, pocket.target])
    }

    private static func entersPocket(_ from: Vec, _ pocket: Pocket) -> Bool {
        Geometry.angleDegrees(pocket.target - from, pocket.axis) <= pocket.maxEntryDegrees
    }

    private static func shot(_ cue: Vec, _ index: Int, _ others: [Vec], _ pocket: Pocket, _ path: [Vec]) -> Shot? {
        let ball = path[0]
        let ghost = Geometry.ghostBall(ball, towards: path[1])
        if !Table.contains(ghost) { return nil }

        let aim = ghost - cue
        let line = (path[1] - ball).unit
        let cut = Geometry.angleDegrees(aim, line)
        if cut > maxCutDegrees { return nil }
        if !Geometry.pathClear(from: cue, to: ghost, others: others) { return nil }

        // A stun shot leaves along the tangent line, faster the thinner the cut.
        let direction = aim.unit
        let tangent = (direction - line * direction.dot(line)).unit
        let reach = afterContactReach * sin(cut * .pi / 180)
        let (end, scratch) = roll(from: ghost, direction: tangent, reach: reach, others: others)

        let length = aim.length + zip(path, path.dropFirst()).reduce(0) { $0 + $1.0.distance(to: $1.1) }
        let railClearance = max(0, min(end.x - r, Table.width - r - end.x, end.y - r, Table.height - r - end.y))
        let railPenalty = railClearance < 90 ? 6.0 : 0.0
        let isBankShot = path.count > 2
        let difficulty = cut / maxCutDegrees * 50
            + length / Table.width * 20
            + (isBankShot ? 30 : 0)
            + (scratch ? 40 : 0)
            + railPenalty

        let confidence = min(99, max(8, Int(98.0 - difficulty * 0.92)))
        let tier: String
        if scratch {
            tier = "RISKY"
        } else if isBankShot {
            tier = "BANK"
        } else if cut <= 18 && length < Table.width * 0.85 {
            tier = "EASY"
        } else if cut <= 40 {
            tier = "CLEAN"
        } else {
            tier = "TRICKY"
        }

        let cross = direction.x * line.y - direction.y * line.x
        let sideHint = cut < 7 ? "Hit center" : (cross > 0 ? "Aim slightly left" : "Aim slightly right")
        let leaveHint = scratch ? " · watch scratch"
            : isBankShot ? " · cushion estimate"
            : railClearance < 90 ? " · tight leave"
            : " · safe leave"
        let advice = "\(sideHint) · \(Int(cut.rounded()))° cut\(leaveHint)"

        return Shot(
            ballIndex: index, pocket: pocket, ghost: ghost, cutDegrees: cut,
            objectPath: path, cuePathAfter: [ghost, end], scratchRisk: scratch,
            difficulty: difficulty, confidence: confidence, tier: tier, advice: advice
        )
    }

    /// Rolls until `reach` runs out or a cushion, ball or pocket is met.
    private static func roll(from: Vec, direction: Vec, reach: Double, others: [Vec]) -> (Vec, Bool) {
        var at = from
        var travelled = 0.0
        while travelled + step <= reach {
            let next = at + direction * step
            if Table.pockets.contains(where: { $0.target.distance(to: next) < Table.captureRadius }) {
                return (next, true)
            }
            if !Table.contains(next) || others.contains(where: { $0.distance(to: next) < 2 * r }) { break }
            at = next
            travelled += step
        }
        return (at, false)
    }
}
