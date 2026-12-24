import Foundation
import Testing
@testable import CueCoachEngine

struct ShotSolverTests {
    let r = Table.ballRadius
    let topRight = Table.pockets.first { $0.name == "top right" }!

    /// A point `back` millimetres behind `ball` on the line from the top right pocket.
    func behind(_ ball: Vec, _ back: Double) -> Vec { ball - (topRight.target - ball).unit * back }

    func direct(to pocket: Pocket, _ shots: [Shot]) -> Shot? {
        shots.first { !$0.isBank && $0.pocket == pocket }
    }

    @Test func ghostBallSitsOneDiameterBehindTheBall() {
        let ghost = Geometry.ghostBall(Vec(500, 500), towards: Vec(900, 500))
        #expect(abs(ghost.x - (500 - 2 * r)) < 1e-9)
        #expect(abs(ghost.y - 500) < 1e-9)
    }

    @Test func straightShotHasNoCutAndCueStops() throws {
        let ball = Vec(2000, 500)
        let shot = try #require(direct(to: topRight, ShotSolver.solve(cue: behind(ball, 600), balls: [ball])))
        #expect(shot.cutDegrees < 0.01)
        #expect(abs(shot.cuePathAfter.last!.x - shot.ghost.x) < 1e-6)
        #expect(!shot.scratchRisk)
    }

    @Test func ballInTheWayOfThePocketBlocksTheShot() {
        let ball = Vec(2000, 500)
        let blocker = ball + (topRight.target - ball) * 0.5
        let shots = ShotSolver.solve(cue: behind(ball, 600), balls: [ball, blocker])
        #expect(!shots.contains { $0.ballIndex == 0 && !$0.isBank && $0.pocket == topRight })
    }

    @Test func ballInTheWayOfTheCueBlocksTheShot() {
        let ball = Vec(2000, 500)
        let shots = ShotSolver.solve(cue: behind(ball, 600), balls: [ball, behind(ball, 300)])
        #expect(!shots.contains { $0.ballIndex == 0 && !$0.isBank && $0.pocket == topRight })
    }

    @Test func tooThinACutIsRejected() {
        let ball = Vec(2000, 500)
        // Cue ball past the object ball, on the pocket side: the cut would be over 90 degrees.
        let cue = ball + (topRight.target - ball).unit * 200
        #expect(!ShotSolver.solve(cue: cue, balls: [ball]).contains { $0.pocket == topRight && !$0.isBank })
    }

    @Test func bankBouncesAtMirrorAngles() {
        let banks = ShotSolver.solve(cue: Vec(900, 900), balls: [Vec(1100, 600)]).filter(\.isBank)
        #expect(!banks.isEmpty)
        for shot in banks {
            let bounce = shot.objectPath[1]
            let incoming = (bounce - shot.objectPath[0]).unit
            let outgoing = (shot.objectPath[2] - bounce).unit
            let onSideRail = bounce.x == r || bounce.x == Table.width - r
            let kept = onSideRail ? (incoming.y, outgoing.y) : (incoming.x, outgoing.x)
            let flipped = onSideRail ? (incoming.x, outgoing.x) : (incoming.y, outgoing.y)
            #expect(abs(kept.0 - kept.1) < 1e-6)
            #expect(abs(flipped.0 + flipped.1) < 1e-6)
        }
    }

    @Test func bankThatComesBackIntoTheCueBallIsRejected() {
        let bottomLeft = Table.pockets.first { $0.name == "bottom left" }!
        let rightRail = Table.width - r
        let ball = Vec(2300, 1050)
        let mirrored = Vec(2 * rightRail - bottomLeft.target.x, bottomLeft.target.y)
        let cue = Geometry.ghostBall(ball, towards: mirrored) - (mirrored - ball).unit * 500
        let shots = ShotSolver.solve(cue: cue, balls: [ball])
        #expect(!shots.contains { $0.isBank && $0.pocket == bottomLeft && $0.objectPath[1].x == rightRail })
    }

    @Test func cuePathIntoAPocketIsFlaggedAsScratchRisk() throws {
        // A 40 degree cut just below the top middle pocket: the tangent line runs into it.
        let ball = Vec(1370, 250)
        let line = (topRight.target - ball).unit
        let across = Vec(line.y, -line.x)
        let ghost = Geometry.ghostBall(ball, towards: topRight.target)
        let cut = 40.0 * .pi / 180
        let cue = ghost - (line * cos(cut) + across * sin(cut)) * 400
        let shot = try #require(direct(to: topRight, ShotSolver.solve(cue: cue, balls: [ball])))
        #expect(shot.scratchRisk)
    }

    @Test func shotsAreOrderedEasiestFirst() {
        let shots = ShotSolver.solve(cue: Vec(700, 700), balls: [Vec(1900, 400), Vec(500, 300)])
        #expect(shots.count > 1)
        #expect(shots.map(\.difficulty) == shots.map(\.difficulty).sorted())
    }
}
