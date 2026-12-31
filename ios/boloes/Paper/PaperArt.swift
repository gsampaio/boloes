import SwiftUI
import UIKit

/// Drawings shared by the SwiftUI receipts and the printer's live paper.
enum PaperArt {
    /// Four leaves around the origin, about 52 points across.
    static let clover: CGPath = {
        let leaf = CGMutablePath()
        leaf.move(to: CGPoint(x: 0, y: -2))
        leaf.addCurve(to: CGPoint(x: -13, y: -17), control1: CGPoint(x: -3, y: -7), control2: CGPoint(x: -13, y: -9))
        leaf.addCurve(to: CGPoint(x: 0, y: -19), control1: CGPoint(x: -13, y: -23), control2: CGPoint(x: -5, y: -26))
        leaf.addCurve(to: CGPoint(x: 13, y: -17), control1: CGPoint(x: 5, y: -26), control2: CGPoint(x: 13, y: -23))
        leaf.addCurve(to: CGPoint(x: 0, y: -2), control1: CGPoint(x: 13, y: -9), control2: CGPoint(x: 3, y: -7))
        leaf.closeSubpath()
        let all = CGMutablePath()
        for i in 0..<4 { all.addPath(leaf, transform: CGAffineTransform(rotationAngle: .pi / 4 + .pi / 2 * CGFloat(i))) }
        return all
    }()

    static func drawClover(_ c: CGContext, x: CGFloat, y: CGFloat, scale: CGFloat, rotation: CGFloat = 0) {
        c.saveGState()
        c.translateBy(x: x, y: y)
        c.rotate(by: rotation)
        c.scaleBy(x: scale, y: scale)
        c.addPath(clover)
        c.fillPath()
        c.restoreGState()
    }

    /// Lettering printed along both sides of the roll, repeating every 190 points.
    static let edge = template(CGSize(width: 20, height: 190)) { c in
        c.saveGState()
        c.translateBy(x: 15, y: 182)
        c.rotate(by: -.pi / 2)
        let font = UIFont(name: "Arial-BoldMT", size: 14) ?? .boldSystemFont(ofSize: 14)
        for (text, x) in [("boa sorte", 0.0), ("bolão", 90.0)] {
            (text as NSString).draw(at: CGPoint(x: x, y: -font.ascender), withAttributes: [.font: font])
        }
        c.restoreGState()
        drawClover(c, x: 10, y: 109, scale: 0.3, rotation: -.pi / 4)
        drawClover(c, x: 10, y: 25, scale: 0.3, rotation: -.pi / 4)
    }

    /// Security waves, repeating every 280 points.
    static let wave = template(CGSize(width: 280, height: 280)) { c in
        c.setLineWidth(1.2)
        for i in 0..<12 {
            c.saveGState()
            c.translateBy(x: 140, y: 140)
            c.rotate(by: CGFloat(i) * .pi / 12)
            let ry = 30 + CGFloat(i) * 2
            c.strokeEllipse(in: CGRect(x: -126, y: -ry, width: 252, height: ry * 2))
            c.restoreGState()
        }
    }

    private static func template(_ size: CGSize, _ draw: (CGContext) -> Void) -> UIImage {
        let format = UIGraphicsImageRendererFormat()
        format.scale = 3
        return UIGraphicsImageRenderer(size: size, format: format).image { draw($0.cgContext) }
            .withRenderingMode(.alwaysTemplate)
    }

    /// Bars that look scanned from the content, always the same for the same games.
    static func bars(_ key: String, width: CGFloat) -> [CGRect] {
        var h = 7
        for scalar in key.unicodeScalars { h = (h * 31 + Int(scalar.value)) % 2147483647 }
        var x: CGFloat = 0, bars: [CGRect] = []
        while x < width - 2 {
            h = (h * 16807) % 2147483647
            let w = CGFloat(1 + h % 4), gap = CGFloat(1 + (h >> 4) % 3)
            bars.append(CGRect(x: x, y: 0, width: min(w, width - x), height: 46))
            x += w + gap
        }
        return bars
    }
}

struct Clover: Shape {
    nonisolated func path(in rect: CGRect) -> Path {
        MainActor.assumeIsolated { Path(PaperArt.clover) }
            .applying(CGAffineTransform(translationX: rect.midX, y: rect.midY).scaledBy(x: rect.width / 56, y: rect.width / 56))
    }
}

/// Paper cut by a serrated blade at both ends.
struct Serrated: Shape {
    nonisolated func path(in r: CGRect) -> Path {
        Path { p in
            let count = max(1, Int((r.width / 12).rounded())), step = r.width / CGFloat(count)
            p.move(to: CGPoint(x: r.minX, y: r.minY + 6))
            for i in 0..<count {
                p.addLine(to: CGPoint(x: r.minX + (CGFloat(i) + 0.5) * step, y: r.minY))
                p.addLine(to: CGPoint(x: r.minX + CGFloat(i + 1) * step, y: r.minY + 6))
            }
            p.addLine(to: CGPoint(x: r.maxX, y: r.maxY - 6))
            for i in (0..<count).reversed() {
                p.addLine(to: CGPoint(x: r.minX + (CGFloat(i) + 0.5) * step, y: r.maxY))
                p.addLine(to: CGPoint(x: r.minX + CGFloat(i) * step, y: r.maxY - 6))
            }
            p.closeSubpath()
        }
    }
}

/// Pen ring around a number that came up.
struct PenLoop: Shape {
    var variant: Int
    nonisolated func path(in r: CGRect) -> Path {
        Path { p in
            for j in 0...26 {
                let a = -2.4 + Double(j) / 26 * 6.7 + (variant.isMultiple(of: 2) ? 0 : 0.4), q = 1 + Double(j) * 0.004
                let point = CGPoint(x: r.midX + cos(a) * r.width / 2 * q, y: r.midY + sin(a) * r.height / 2 * q)
                j == 0 ? p.move(to: point) : p.addLine(to: point)
            }
        }
    }
}

/// The scribble that fills a box on the play slip.
struct Scribble: Shape {
    var variant: Int
    private nonisolated static let strokes: [[(CGFloat, CGFloat)]] = [
        [(1, 4), (36, 2), (2, 9), (37, 7), (1, 14), (36, 12), (3, 18), (35, 17)],
        [(2, 3), (37, 5), (1, 8), (36, 11), (2, 13), (37, 16), (4, 18)],
        [(1, 6), (35, 2), (3, 11), (37, 6), (2, 16), (36, 11), (8, 18), (34, 16)],
    ]
    nonisolated func path(in r: CGRect) -> Path {
        Path { p in
            let points = Self.strokes[variant % 3].map { CGPoint(x: r.minX + $0.0 / 38 * r.width, y: r.minY + $0.1 / 20 * r.height) }
            p.addLines(points)
        }
    }
}

struct Perforation: View {
    var body: some View {
        Line().stroke(Color.ink.opacity(0.42), style: StrokeStyle(lineWidth: 2, dash: [6, 4])).frame(height: 2)
    }
    private struct Line: Shape {
        nonisolated func path(in r: CGRect) -> Path {
            Path { $0.move(to: CGPoint(x: r.minX, y: r.midY)); $0.addLine(to: CGPoint(x: r.maxX, y: r.midY)) }
        }
    }
}

struct Stamp: View {
    var text: String
    var body: some View {
        Text(text)
            .font(.title(16))
            .foregroundStyle(Color.go)
            .padding(.horizontal, 7).padding(.vertical, 2)
            .background(Color.paper.opacity(0.75), in: .rect(cornerRadius: 10))
            .overlay { RoundedRectangle(cornerRadius: 10).strokeBorder(Color.go, lineWidth: 2.5) }
            .rotationEffect(.degrees(-6))
    }
}
