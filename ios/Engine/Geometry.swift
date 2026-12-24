import Foundation

enum Geometry {
    private static let diameter = 2 * Table.ballRadius

    /// Where the cue ball's centre must be on contact to send `ball` towards `aim`.
    static func ghostBall(_ ball: Vec, towards aim: Vec) -> Vec { ball - (aim - ball).unit * diameter }

    static func angleDegrees(_ a: Vec, _ b: Vec) -> Double {
        acos(min(max(a.unit.dot(b.unit), -1), 1)) * 180 / .pi
    }

    private static func distanceToSegment(_ p: Vec, from: Vec, to: Vec) -> Double {
        let d = to - from
        let lengthSquared = d.dot(d)
        if lengthSquared == 0 { return p.distance(to: from) }
        let t = min(max((p - from).dot(d) / lengthSquared, 0), 1)
        return p.distance(to: from + d * t)
    }

    /// True if a ball can roll from `from` to `to` without touching any of `others`.
    static func pathClear(from: Vec, to: Vec, others: [Vec]) -> Bool {
        !others.contains { distanceToSegment($0, from: from, to: to) < diameter - 0.01 }
    }
}
