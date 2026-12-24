import Foundation

/// Normalized (0..1) screen bounds of the detected playing surface (felt).
struct TableBounds: Equatable, Sendable {
    let left: Double
    let top: Double
    let right: Double
    let bottom: Double

    var width: Double { right - left }
    var height: Double { bottom - top }

    init(left: Double, top: Double, right: Double, bottom: Double) {
        self.left = left
        self.top = top
        self.right = right
        self.bottom = bottom
    }

    /// Maps a table coordinate in millimetres back to normalized screen space (0..1).
    func toNormalized(_ tablePoint: Vec) -> Vec {
        Vec(
            left + (tablePoint.x / Table.width) * width,
            top + (tablePoint.y / Table.height) * height
        )
    }

    /// Maps a normalized screen point (0..1) into table millimetres.
    func toTable(_ normPoint: Vec) -> Vec {
        Table.clamp(
            Vec(
                ((normPoint.x - left) / width) * Table.width,
                ((normPoint.y - top) / height) * Table.height
            )
        )
    }
}

/// Result of scanning a screenshot for an 8-ball pool table.
struct DetectedTable: Equatable, Sendable {
    let bounds: TableBounds
    let cue: Vec
    let balls: [Vec]
    /// 0..1 confidence score based on table geometry and cue-ball match quality.
    let confidence: Double
}

/// Pure-Swift, zero-dependency detector mirroring Kotlin's `FrameDetector`.
/// Calibrated for solid/gradient felt themes (blue, red, green, teal) such as Miniclip 8 Ball Pool.
enum FrameDetector {
    private static let hueBins = 36
    private static let feltHueTolerance = 22.0
    private static let minFeltFraction = 0.35
    private static let minTableRatio = 0.30
    private static let minAspect = 1.45
    private static let maxAspect = 2.55
    private static let maxBalls = 15

    private struct HSV {
        let h: Double
        let s: Double
        let v: Double
    }

    private struct Blob {
        let cx: Double
        let cy: Double
        let area: Int
        let width: Int
        let height: Int
        let meanS: Double
        let meanV: Double
        let whiteFraction: Double

        var whitenessScore: Double { whiteFraction * 2.0 + (1.0 - meanS) + meanV }
    }

    /// Detects the pool table, white cue ball, and object balls in an ARGB pixel buffer (0xAARRGGBB).
    static func detect(argb: [UInt32], width: Int, height: Int) -> DetectedTable? {
        guard width >= 64, height >= 48, argb.count >= width * height else { return nil }
        guard let felt = estimateFeltColor(argb: argb, width: width, height: height) else { return nil }
        guard let rect = detectTableRect(argb: argb, width: width, height: height, felt: felt) else { return nil }

        let (left, top, right, bottom) = rect
        let tw = right - left
        let th = bottom - top

        let expectedDia = Double(th) * (2.0 * Table.ballRadius / Table.height)
        guard expectedDia >= 4.0 else { return nil }

        let blobs = detectBlobs(
            argb: argb, width: width, height: height,
            left: left, top: top, right: right, bottom: bottom,
            felt: felt, expectedDia: expectedDia
        )
        guard !blobs.isEmpty else { return nil }

        guard let cueIndex = blobs.indices
            .filter({ blobs[$0].whiteFraction >= 0.25 && blobs[$0].meanV >= 0.65 })
            .max(by: { blobs[$0].whitenessScore < blobs[$1].whitenessScore })
        else { return nil }

        let cueBlob = blobs[cueIndex]
        let normBounds = TableBounds(
            left: Double(left) / Double(width),
            top: Double(top) / Double(height),
            right: Double(right) / Double(width),
            bottom: Double(bottom) / Double(height)
        )

        let cue = normBounds.toTable(Vec(cueBlob.cx / Double(width), cueBlob.cy / Double(height)))
        let objectBalls = blobs.enumerated()
            .filter { $0.offset != cueIndex }
            .map(\.element)
            .sorted { $0.area > $1.area }
            .prefix(maxBalls)
            .map { normBounds.toTable(Vec($0.cx / Double(width), $0.cy / Double(height))) }

        let aspect = Double(tw) / Double(th)
        let aspectScore = 1.0 - min(1.0, abs(aspect - 2.0) / 0.6)
        let confidence = min(1.0, max(0.0, 0.45 * aspectScore + 0.35 * min(1.0, cueBlob.whiteFraction / 0.65) + 0.20))

        return DetectedTable(bounds: normBounds, cue: cue, balls: objectBalls, confidence: confidence)
    }

    private static func estimateFeltColor(argb: [UInt32], width: Int, height: Int) -> HSV? {
        var bins = [Int](repeating: 0, count: hueBins)
        var sumS = [Double](repeating: 0, count: hueBins)
        var sumV = [Double](repeating: 0, count: hueBins)

        let x0 = Int(Double(width) * 0.22)
        let x1 = Int(Double(width) * 0.78)
        let y0 = Int(Double(height) * 0.22)
        let y1 = Int(Double(height) * 0.78)
        let step = max(1, min(width, height) / 96)

        var total = 0
        var y = y0
        while y < y1 {
            let row = y * width
            var x = x0
            while x < x1 {
                let hsv = rgbToHsv(argb[row + x])
                if hsv.s >= 0.25 && hsv.v >= 0.20 {
                    let bin = min(hueBins - 1, max(0, Int((hsv.h / 360.0) * Double(hueBins))))
                    bins[bin] += 1
                    sumS[bin] += hsv.s
                    sumV[bin] += hsv.v
                    total += 1
                }
                x += step
            }
            y += step
        }
        guard total >= 20 else { return nil }

        var bestBin = 0
        for i in 1..<hueBins where bins[i] > bins[bestBin] { bestBin = i }
        let count = bins[bestBin]
        guard Double(count) >= Double(total) * 0.25 else { return nil }

        let hue = (Double(bestBin) + 0.5) * (360.0 / Double(hueBins))
        return HSV(h: hue, s: sumS[bestBin] / Double(count), v: sumV[bestBin] / Double(count))
    }

    private static func isFelt(_ pixel: UInt32, felt: HSV) -> Bool {
        let hsv = rgbToHsv(pixel)
        if hsv.s < 0.20 || hsv.v < 0.16 { return false }
        if hueDiff(hsv.h, felt.h) > feltHueTolerance { return false }
        if abs(hsv.v - felt.v) > 0.42 { return false }
        return true
    }

    private static func detectTableRect(
        argb: [UInt32], width: Int, height: Int, felt: HSV
    ) -> (Int, Int, Int, Int)? {
        var rowCounts = [Int](repeating: 0, count: height)
        for y in 0..<height {
            let row = y * width
            var c = 0
            for x in 0..<width where isFelt(argb[row + x], felt: felt) { c += 1 }
            rowCounts[y] = c
        }
        guard let (top, bottom) = longestRun(rowCounts, threshold: Int(Double(width) * minFeltFraction)) else {
            return nil
        }
        let th = bottom - top + 1
        guard Double(th) >= Double(height) * minTableRatio else { return nil }

        var colCounts = [Int](repeating: 0, count: width)
        for y in top...bottom {
            let row = y * width
            for x in 0..<width where isFelt(argb[row + x], felt: felt) { colCounts[x] += 1 }
        }
        guard let (left, right) = longestRun(colCounts, threshold: Int(Double(th) * minFeltFraction)) else {
            return nil
        }
        let tw = right - left + 1
        guard Double(tw) >= Double(width) * minTableRatio else { return nil }

        let aspect = Double(tw) / Double(th)
        guard aspect >= minAspect && aspect <= maxAspect else { return nil }
        return (left, top, right, bottom)
    }

    private static func longestRun(_ counts: [Int], threshold: Int) -> (Int, Int)? {
        var bestStart = -1
        var bestEnd = -1
        var start = -1
        for i in counts.indices {
            if counts[i] >= threshold {
                if start == -1 { start = i }
                if i - start > bestEnd - bestStart {
                    bestStart = start
                    bestEnd = i
                }
            } else {
                start = -1
            }
        }
        return (bestStart >= 0 && bestEnd > bestStart) ? (bestStart, bestEnd) : nil
    }

    private static func detectBlobs(
        argb: [UInt32], width: Int, height: Int,
        left: Int, top: Int, right: Int, bottom: Int,
        felt: HSV, expectedDia: Double
    ) -> [Blob] {
        let inset = max(2, Int(expectedDia * 0.55))
        let x0 = min(width - 1, max(0, left + inset))
        let x1 = min(width - 1, max(x0, right - inset))
        let y0 = min(height - 1, max(0, top + inset))
        let y1 = min(height - 1, max(y0, bottom - inset))

        let maskW = x1 - x0 + 1
        let maskH = y1 - y0 + 1
        var candidate = [Bool](repeating: false, count: maskW * maskH)
        var visited = [Bool](repeating: false, count: maskW * maskH)

        let feltRgb = hsvToRgb(felt)
        let fr = Int((feltRgb >> 16) & 0xFF)
        let fg = Int((feltRgb >> 8) & 0xFF)
        let fb = Int(feltRgb & 0xFF)

        for y in y0...y1 {
            let row = y * width
            let mRow = (y - y0) * maskW
            for x in x0...x1 {
                let p = argb[row + x]
                let r = Int((p >> 16) & 0xFF)
                let g = Int((p >> 8) & 0xFF)
                let b = Int(p & 0xFF)
                let dist = sqrt(Double((r - fr) * (r - fr) + (g - fg) * (g - fg) + (b - fb) * (b - fb)))
                if dist > 82.0 && !isFelt(p, felt: felt) {
                    candidate[mRow + (x - x0)] = true
                }
            }
        }

        let expectedArea = Double.pi * (expectedDia / 2.0) * (expectedDia / 2.0)
        let minArea = Int(max(6.0, expectedArea * 0.25))
        let maxArea = Int(max(40.0, expectedArea * 2.6))
        let maxDim = max(10, Int(expectedDia * 2.2))

        var queue = [Int](repeating: 0, count: maskW * maskH)
        var blobs: [Blob] = []

        for idx in candidate.indices {
            if !candidate[idx] || visited[idx] { continue }
            var head = 0
            var tail = 0
            queue[tail] = idx
            tail += 1
            visited[idx] = true

            var area = 0
            var sumX = 0.0
            var sumY = 0.0
            var minX = Int.max
            var maxX = Int.min
            var minY = Int.max
            var maxY = Int.min
            var sumS = 0.0
            var sumV = 0.0
            var whites = 0

            while head < tail {
                let cur = queue[head]
                head += 1
                let mx = cur % maskW
                let my = cur / maskW
                let px = x0 + mx
                let py = y0 + my

                area += 1
                sumX += Double(px)
                sumY += Double(py)
                if px < minX { minX = px }
                if px > maxX { maxX = px }
                if py < minY { minY = py }
                if py > maxY { maxY = py }

                let hsv = rgbToHsv(argb[py * width + px])
                sumS += hsv.s
                sumV += hsv.v
                if hsv.s < 0.25 && hsv.v > 0.72 { whites += 1 }

                if mx > 0 && candidate[cur - 1] && !visited[cur - 1] {
                    visited[cur - 1] = true; queue[tail] = cur - 1; tail += 1
                }
                if mx + 1 < maskW && candidate[cur + 1] && !visited[cur + 1] {
                    visited[cur + 1] = true; queue[tail] = cur + 1; tail += 1
                }
                if my > 0 && candidate[cur - maskW] && !visited[cur - maskW] {
                    visited[cur - maskW] = true; queue[tail] = cur - maskW; tail += 1
                }
                if my + 1 < maskH && candidate[cur + maskW] && !visited[cur + maskW] {
                    visited[cur + maskW] = true; queue[tail] = cur + maskW; tail += 1
                }
            }

            if area < minArea || area > maxArea { continue }
            let bw = maxX - minX + 1
            let bh = maxY - minY + 1
            if bw > maxDim || bh > maxDim { continue }
            let boxRatio = Double(bw) / Double(bh)
            if boxRatio < 0.45 || boxRatio > 2.2 { continue }
            let fillRatio = Double(area) / Double(bw * bh)
            if fillRatio < 0.32 { continue }

            blobs.append(Blob(
                cx: sumX / Double(area),
                cy: sumY / Double(area),
                area: area,
                width: bw,
                height: bh,
                meanS: sumS / Double(area),
                meanV: sumV / Double(area),
                whiteFraction: Double(whites) / Double(area)
            ))
        }
        return blobs
    }

    private static func hueDiff(_ a: Double, _ b: Double) -> Double {
        let d = abs(a - b).truncatingRemainder(dividingBy: 360.0)
        return d > 180.0 ? 360.0 - d : d
    }

    private static func rgbToHsv(_ argb: UInt32) -> HSV {
        let r = Double((argb >> 16) & 0xFF) / 255.0
        let g = Double((argb >> 8) & 0xFF) / 255.0
        let b = Double(argb & 0xFF) / 255.0
        let maxC = max(r, max(g, b))
        let minC = min(r, min(g, b))
        let delta = maxC - minC

        var h = 0.0
        if delta >= 1e-6 {
            if maxC == r {
                h = 60.0 * ((g - b) / delta).truncatingRemainder(dividingBy: 6.0)
            } else if maxC == g {
                h = 60.0 * (((b - r) / delta) + 2.0)
            } else {
                h = 60.0 * (((r - g) / delta) + 4.0)
            }
            if h < 0.0 { h += 360.0 }
        }
        let s = maxC < 1e-6 ? 0.0 : delta / maxC
        return HSV(h: h, s: s, v: maxC)
    }

    private static func hsvToRgb(_ hsv: HSV) -> UInt32 {
        let c = hsv.v * hsv.s
        let x = c * (1.0 - abs((hsv.h / 60.0).truncatingRemainder(dividingBy: 2.0) - 1.0))
        let m = hsv.v - c
        let r1, g1, b1: Double
        switch Int(hsv.h / 60.0) {
        case 0: (r1, g1, b1) = (c, x, 0.0)
        case 1: (r1, g1, b1) = (x, c, 0.0)
        case 2: (r1, g1, b1) = (0.0, c, x)
        case 3: (r1, g1, b1) = (0.0, x, c)
        case 4: (r1, g1, b1) = (x, 0.0, c)
        default: (r1, g1, b1) = (c, 0.0, x)
        }
        let r = UInt32(min(255, max(0, Int((r1 + m) * 255.0))))
        let g = UInt32(min(255, max(0, Int((g1 + m) * 255.0))))
        let b = UInt32(min(255, max(0, Int((b1 + m) * 255.0))))
        return (0xFF << 24) | (r << 16) | (g << 8) | b
    }
}
