import XCTest
@testable import CueCoachEngine

final class FrameDetectorTests: XCTestCase {
    private func renderTable(
        width: Int = 400,
        height: Int = 200,
        bgColor: UInt32 = 0xFF182034,
        feltColor: UInt32,
        cueNorm: Vec,
        ballsNorm: [(Vec, UInt32)]
    ) -> [UInt32] {
        var pixels = [UInt32](repeating: bgColor, count: width * height)
        let left = Int(Double(width) * 0.16)
        let right = Int(Double(width) * 0.84)
        let top = Int(Double(height) * 0.16)
        let bottom = Int(Double(height) * 0.84)

        for y in top...bottom {
            for x in left...right {
                pixels[y * width + x] = feltColor
            }
        }

        let radius = max(3.0, Double(bottom - top) * (Table.ballRadius / Table.height))
        func drawBall(_ norm: Vec, _ color: UInt32) {
            let cx = Double(left) + norm.x * Double(right - left)
            let cy = Double(top) + norm.y * Double(bottom - top)
            let r2 = radius * radius
            for y in Int(cy - radius)...Int(cy + radius) where y >= 0 && y < height {
                for x in Int(cx - radius)...Int(cx + radius) where x >= 0 && x < width {
                    let dx = Double(x) - cx
                    let dy = Double(y) - cy
                    if dx * dx + dy * dy <= r2 {
                        pixels[y * width + x] = color
                    }
                }
            }
        }

        drawBall(cueNorm, 0xFFFFFFFF)
        for (pos, color) in ballsNorm { drawBall(pos, color) }
        return pixels
    }

    func testDetectsBlueFeltTableAndBalls() {
        let pixels = renderTable(
            feltColor: 0xFF2B8FC0,
            cueNorm: Vec(0.35, 0.50),
            ballsNorm: [
                (Vec(0.70, 0.35), 0xFFF5BE00),
                (Vec(0.78, 0.65), 0xFFC82323),
            ]
        )
        let result = FrameDetector.detect(argb: pixels, width: 400, height: 200)
        XCTAssertNotNil(result)
        XCTAssertEqual(result?.balls.count, 2)
        XCTAssertGreaterThan(result?.confidence ?? 0, 0.7)
    }

    func testDetectsRedFeltTableAndFindsShot() {
        let pixels = renderTable(
            feltColor: 0xFF9E1A16,
            cueNorm: Vec(0.28, 0.52),
            ballsNorm: [(Vec(0.65, 0.48), 0xFFF5BE00)]
        )
        guard let result = FrameDetector.detect(argb: pixels, width: 400, height: 200) else {
            return XCTFail("Expected table detection")
        }
        XCTAssertEqual(result.balls.count, 1)
        XCTAssertFalse(ShotSolver.solve(cue: result.cue, balls: result.balls).isEmpty)
    }

    func testRejectsNonTableScreen() {
        let pixels = [UInt32](repeating: 0xFF182034, count: 400 * 200)
        XCTAssertNil(FrameDetector.detect(argb: pixels, width: 400, height: 200))
    }
}
