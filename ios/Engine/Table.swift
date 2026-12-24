import Foundation

/// A point or direction on the table. Units are millimetres, origin top left.
struct Vec: Equatable, Sendable {
    var x: Double
    var y: Double

    init(_ x: Double, _ y: Double) {
        self.x = x
        self.y = y
    }

    static func + (a: Vec, b: Vec) -> Vec { Vec(a.x + b.x, a.y + b.y) }
    static func - (a: Vec, b: Vec) -> Vec { Vec(a.x - b.x, a.y - b.y) }
    static func * (a: Vec, k: Double) -> Vec { Vec(a.x * k, a.y * k) }

    func dot(_ o: Vec) -> Double { x * o.x + y * o.y }
    var length: Double { hypot(x, y) }
    var unit: Vec { length == 0 ? Vec(0, 0) : Vec(x / length, y / length) }
    func distance(to o: Vec) -> Double { (self - o).length }
}

/// A pocket. `target` is where a potted ball's centre is aimed, `axis` is the direction of
/// travel straight into it, and `maxEntryDegrees` is how far off that axis a ball can drop.
struct Pocket: Equatable, Sendable {
    let name: String
    let target: Vec
    let axis: Vec
    let maxEntryDegrees: Double
}

enum Table {
    static let width = 2540.0
    static let height = 1270.0
    static let ballRadius = 28.6

    /// A ball centre this close to a pocket target drops.
    static let captureRadius = 55.0

    private static let inset = 15.0

    static let pockets: [Pocket] = [
        corner("top left", inset, inset, -1, -1),
        side("top middle", 0, -1),
        corner("top right", width - inset, inset, 1, -1),
        corner("bottom left", inset, height - inset, -1, 1),
        side("bottom middle", height, 1),
        corner("bottom right", width - inset, height - inset, 1, 1),
    ]

    private static func corner(_ name: String, _ x: Double, _ y: Double, _ ax: Double, _ ay: Double) -> Pocket {
        Pocket(name: name, target: Vec(x, y), axis: Vec(ax, ay).unit, maxEntryDegrees: 50)
    }

    private static func side(_ name: String, _ y: Double, _ ay: Double) -> Pocket {
        Pocket(name: name, target: Vec(width / 2, y), axis: Vec(0, ay), maxEntryDegrees: 60)
    }

    /// Keeps a ball centre on the playing surface.
    static func clamp(_ p: Vec) -> Vec {
        Vec(min(max(p.x, ballRadius), width - ballRadius), min(max(p.y, ballRadius), height - ballRadius))
    }

    static func contains(_ p: Vec) -> Bool { p.distance(to: clamp(p)) < 1e-6 }
}
