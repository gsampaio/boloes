import CoreGraphics
import UIKit

/// The receipt while it is being printed: a list of blocks painted into the paper's texture.
/// Measurements are in paper points; the roll is 334 wide and shows at most 1280 at a time.
final class PaperRoll {
    static let width: CGFloat = 334, window: CGFloat = 1280, scale: CGFloat = 3
    private static let inner: CGFloat = 266
    /// Paper between the print head and the cutter. Feeding this much extra brings the last line out into view.
    static let lead: CGFloat = 32

    final class Line {
        let title: String, numbers: [Int], hits: [Int]
        /// How much of each ring has been drawn, 0 to 1.
        var rings: [CGFloat]
        var showsHits = false
        init(title: String, numbers: [Int], draw: [Int]) {
            self.title = title
            self.numbers = numbers
            hits = numbers.indices.filter { draw.contains(numbers[$0]) }
            rings = hits.map { _ in 0 }
        }
    }
    private enum Block { case head([Int]), line(Line), foot(winners: [Line], best: Int) }
    struct StampMark { var text: String; var win: Bool; var scale: CGFloat; var alpha: CGFloat }

    private var blocks: [(block: Block, height: CGFloat)] = []
    private(set) var total: CGFloat = 0
    var stamp: StampMark?
    private let canvas: CGContext
    private var traits = UITraitCollection(userInterfaceStyle: .light)

    init() {
        let w = Int(Self.width * Self.scale), h = Int(Self.window * Self.scale)
        canvas = CGContext(data: nil, width: w, height: h, bitsPerComponent: 8, bytesPerRow: w * 4,
                           space: CGColorSpace(name: CGColorSpace.sRGB)!,
                           bitmapInfo: CGImageAlphaInfo.premultipliedFirst.rawValue | CGBitmapInfo.byteOrder32Little.rawValue)!
    }

    func use(_ style: UIUserInterfaceStyle) { traits = UITraitCollection(userInterfaceStyle: style); painted = 0..<0 }

    func head(_ draw: [Int]) { append(.head(draw), 172) }
    func line(_ line: Line) { append(.line(line), 45 + 33 * CGFloat((line.numbers.count + 7) / 8)) }
    func foot(winners: [Line], best: Int) { append(.foot(winners: winners, best: best), 216 + CGFloat(winners.count) * 50) }
    private func append(_ block: Block, _ height: CGFloat) {
        // Blank paper fed past the last block may already be painted.
        touched.append(Int(total)..<Int(total + height + 1))
        blocks.append((block, height))
        total += height
    }

    // MARK: Painting

    /// The texture is a loop: paper position `y` lives at row `y % window`, so feeding only paints the new strip.
    private var painted = 0..<0
    private var touched: [Range<Int>] = []

    func touch(_ line: Line) {
        var y: CGFloat = 0
        for (block, height) in blocks {
            if case .line(let other) = block, other === line { touched.append(Int(y)..<Int(y + height)); return }
            y += height
        }
    }
    func touchStamp() { touched.append(max(0, Int(total) - 180)..<Int(total)) }

    /// Brings the visible stretch up to date. `upload` gets the first `rows` of the canvas and their place in the texture.
    func update(visible: Range<CGFloat>, upload: (_ canvas: CGContext, _ rows: Int, _ destination: Int) -> Void) {
        let length = Int(Self.window)
        let low = max(0, Int(visible.lowerBound.rounded(.down))), high = max(low + 1, Int(visible.upperBound.rounded(.up)))
        let goal = max(low, high - length)..<high
        var strips = touched.map { $0.clamped(to: goal) }
        touched = []
        if painted.overlaps(goal) {
            if goal.upperBound > painted.upperBound { strips.append(painted.upperBound..<goal.upperBound) }
            if goal.lowerBound < painted.lowerBound { strips.append(goal.lowerBound..<painted.lowerBound) }
            let joined = min(painted.lowerBound, goal.lowerBound)..<max(painted.upperBound, goal.upperBound)
            // Whatever the loop has overwritten is on the far side of the new strip.
            painted = goal.upperBound > painted.upperBound ? max(joined.lowerBound, joined.upperBound - length)..<joined.upperBound
                : joined.lowerBound..<min(joined.upperBound, joined.lowerBound + length)
        } else {
            strips = [goal]
            painted = goal
        }
        for strip in strips where !strip.isEmpty {
            var top = strip.lowerBound
            while top < strip.upperBound {
                let bottom = min(strip.upperBound, (top / length + 1) * length)
                paint(CGFloat(top), CGFloat(bottom))
                upload(canvas, (bottom - top) * Int(Self.scale), top % length * Int(Self.scale))
                top = bottom
            }
        }
    }

    private func paint(_ top: CGFloat, _ bottom: CGFloat) {
        let c = canvas
        traits.performAsCurrent {
            c.saveGState()
            c.translateBy(x: 0, y: CGFloat(c.height))
            c.scaleBy(x: Self.scale, y: -Self.scale)
            c.translateBy(x: 0, y: -top)
            c.clip(to: CGRect(x: 0, y: top, width: Self.width, height: bottom - top))
            c.clear(CGRect(x: 0, y: top, width: Self.width, height: bottom - top))
            UIGraphicsPushContext(c)
            sheet(from: top, to: bottom, torn: top < 8)
            var y: CGFloat = 0
            for (block, height) in blocks {
                if y + height > top, y < bottom {
                    c.saveGState()
                    c.translateBy(x: 34, y: y)
                    draw(block)
                    c.restoreGState()
                }
                y += height
            }
            if let stamp, bottom > total - 180 { draw(stamp) }
            UIGraphicsPopContext()
            c.restoreGState()
        }
    }

    private func sheet(from top: CGFloat, to bottom: CGFloat, torn: Bool) {
        let c = canvas, w = Self.width
        Ink.paper.setFill()
        if torn {
            c.move(to: CGPoint(x: 0, y: bottom + 8))
            c.addLine(to: CGPoint(x: 0, y: 7))
            for x in stride(from: CGFloat(0), to: w, by: 12) {
                c.addLine(to: CGPoint(x: x + 6, y: 0))
                c.addLine(to: CGPoint(x: x + 12, y: 7))
            }
            c.addLine(to: CGPoint(x: w, y: bottom + 8))
            c.fillPath()
        } else {
            c.fill(CGRect(x: 0, y: top, width: w, height: bottom - top))
        }
        func repeated(_ image: UIImage, _ color: UIColor, x: CGFloat, first: CGFloat, step: CGFloat) {
            color.setFill()
            var y = first + max(0, ((top - first) / step).rounded(.down)) * step
            while y < bottom { image.draw(at: CGPoint(x: x, y: y)); y += step }
        }
        repeated(tinted(PaperArt.wave, Ink.wave), Ink.wave, x: 27, first: 40, step: 280)
        repeated(tinted(PaperArt.edge, Ink.blue), Ink.blue, x: 5, first: 8, step: 190)
        repeated(tinted(PaperArt.edge, Ink.blue), Ink.blue, x: w - 25, first: 103, step: 190)
    }

    private var tints: [String: UIImage] = [:]
    private func tinted(_ image: UIImage, _ color: UIColor) -> UIImage {
        let key = "\(image.size.width)-\(traits.userInterfaceStyle.rawValue)"
        if let hit = tints[key] { return hit }
        // Render to pixels once: tinting on every frame is slow.
        let flat = image.withTintColor(color.resolvedColor(with: traits), renderingMode: .alwaysOriginal)
        let format = UIGraphicsImageRendererFormat()
        format.scale = Self.scale
        let result = UIGraphicsImageRenderer(size: image.size, format: format).image { _ in flat.draw(at: .zero) }
        tints[key] = result
        return result
    }

    // MARK: Printing

    private enum Side { case left, center, right }
    /// Text wider than `fit` is condensed, like a real printer does with long lines.
    private func text(_ string: String, _ x: CGFloat, _ y: CGFloat, size: CGFloat = 21, _ side: Side = .left, fit: CGFloat = inner) {
        let font = Typeface.thermal(size), s = string as NSString
        let attributes: [NSAttributedString.Key: Any] = [.font: font, .foregroundColor: Ink.ink]
        let w = s.size(withAttributes: attributes).width
        canvas.saveGState()
        canvas.translateBy(x: x, y: y)
        canvas.scaleBy(x: min(1, fit / w), y: 1)
        s.draw(at: CGPoint(x: side == .left ? 0 : side == .center ? -w / 2 : -w, y: -font.ascender), withAttributes: attributes)
        canvas.restoreGState()
    }

    private func number(_ n: Int, _ x: CGFloat, _ y: CGFloat, size: CGFloat) {
        canvas.saveGState()
        canvas.translateBy(x: x, y: y)
        canvas.scaleBy(x: 1.18, y: 1)
        text(Words.two(n), 0, 0, size: size, .center)
        canvas.restoreGState()
    }

    private func perforation() {
        canvas.saveGState()
        Ink.ink.withAlphaComponent(0.42).setStroke()
        canvas.setLineWidth(2)
        canvas.setLineDash(phase: 0, lengths: [6, 4])
        canvas.strokeLineSegments(between: [CGPoint(x: 0, y: 1), CGPoint(x: Self.inner, y: 1)])
        canvas.restoreGState()
    }

    private func ring(_ x: CGFloat, _ y: CGFloat, _ k: CGFloat, _ variant: Int) {
        guard k > 0 else { return }
        Ink.red.setStroke()
        canvas.setLineWidth(2.8)
        canvas.setLineCap(.round)
        for j in 0...max(1, Int(26 * k)) {
            let a = -2.4 + CGFloat(j) / 26 * 6.7 + (variant.isMultiple(of: 2) ? 0 : 0.4), q = 1 + CGFloat(j) * 0.004
            let p = CGPoint(x: x + cos(a) * 17 * q, y: y + sin(a) * 15 * q)
            if j == 0 { canvas.move(to: p) } else { canvas.addLine(to: p) }
        }
        canvas.strokePath()
    }

    private func draw(_ block: Block) {
        let w = Self.inner
        switch block {
        case .head(let draw):
            Ink.ink.setFill()
            PaperArt.drawClover(canvas, x: 48, y: 53, scale: 0.62)
            let font = Typeface.title(29)
            ("RESULTADO" as NSString).draw(at: CGPoint(x: 72, y: 54 - font.lineHeight / 2), withAttributes: [.font: font, .foregroundColor: Ink.ink])
            text("DEZENAS SORTEADAS", w / 2, 96, .center)
            for (i, n) in draw.enumerated() { number(n, 22 + CGFloat(i) * 44.4, 141, size: 41) }
        case .line(let line):
            perforation()
            text(line.title, 0, 28, fit: w - 86)
            if line.showsHits { text(Words.count(line.hits.count, "ACERTO", "ACERTOS"), w, 28, .right) }
            for (j, n) in line.numbers.enumerated() { number(n, 16.6 + CGFloat(j % 8) * 33.25, 60 + 33 * CGFloat(j / 8), size: 31) }
            for (q, j) in line.hits.enumerated() { ring(16.6 + CGFloat(j % 8) * 33.25, 50 + 33 * CGFloat(j / 8), line.rings[q], j) }
        case .foot(let winners, let best):
            perforation()
            text(winners.isEmpty ? "MELHOR JOGO" : "PREMIADOS", 0, 38, size: 27)
            text(winners.isEmpty ? Words.count(best, "ACERTO", "ACERTOS") : "\(winners.count)", w, 38, size: 27, .right)
            for (i, line) in winners.enumerated() {
                text(line.title, 0, 66 + CGFloat(i) * 50)
                text(Words.prizes(hits: line.hits.count, size: line.numbers.count), 0, 88 + CGFloat(i) * 50)
            }
            text(winners.isEmpty ? "O PRÓXIMO PODE SER O NOSSO" : "VALIDADE DO PRÊMIO: 90 DIAS", w / 2, 72 + CGFloat(winners.count) * 50, size: 18, .center)
        }
    }

    private func draw(_ stamp: StampMark) {
        let c = canvas, short = stamp.text.count < 6
        let font = Typeface.title(short ? 48 : stamp.win ? 38 : 30), color = stamp.win ? Ink.go : Ink.number
        let attributes: [NSAttributedString.Key: Any] = [.font: font, .foregroundColor: color]
        let size = (stamp.text as NSString).size(withAttributes: attributes)
        let w = size.width / 2 + 16, h: CGFloat = short ? 34 : 28
        c.saveGState()
        c.translateBy(x: Self.width / 2, y: total - 82)
        c.rotate(by: -0.19)
        c.scaleBy(x: stamp.scale, y: stamp.scale)
        c.setAlpha(stamp.alpha)
        c.beginTransparencyLayer(auxiliaryInfo: nil)
        let frame = UIBezierPath(roundedRect: CGRect(x: -w, y: -h, width: w * 2, height: h * 2), cornerRadius: 10)
        Ink.paper.withAlphaComponent(0.75).setFill()
        frame.fill()
        color.setStroke()
        frame.lineWidth = 5
        frame.stroke()
        (stamp.text as NSString).draw(at: CGPoint(x: -size.width / 2, y: -size.height / 2), withAttributes: attributes)
        c.endTransparencyLayer()
        c.restoreGState()
    }
}
