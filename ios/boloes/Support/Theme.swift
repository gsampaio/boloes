import CoreText
import SwiftUI
import UIKit

extension UIColor {
    nonisolated convenience init(hex: UInt32, alpha: CGFloat = 1) {
        self.init(red: CGFloat(hex >> 16 & 255) / 255, green: CGFloat(hex >> 8 & 255) / 255,
                  blue: CGFloat(hex & 255) / 255, alpha: alpha)
    }
    nonisolated static func pair(_ light: UInt32, _ dark: UInt32) -> UIColor {
        UIColor { UIColor(hex: $0.userInterfaceStyle == .dark ? dark : light) }
    }
}

/// The two papers (receipt and play slip) and what is printed on them.
enum Ink {
    static let desk = UIColor.pair(0xececf1, 0x000000)
    static let paper = UIColor.pair(0xffffff, 0x232528)
    static let ink = UIColor.pair(0x1d1f22, 0xf0f0ec)
    static let muted = UIColor.pair(0x5f6266, 0xa3a7ab)
    static let blue = UIColor.pair(0x74b4dc, 0x33698d)
    static let wave = UIColor.pair(0xdeecf5, 0x29343c)
    static let field = UIColor.pair(0xfbf3cb, 0x2b281b)
    static let number = UIColor.pair(0xa8431f, 0xf2a583)
    static let pen = UIColor.pair(0x2b1a4a, 0xcfc5ff)
    static let go = UIColor.pair(0x0b7a4f, 0x40cf91)
    static let onGo = UIColor.pair(0xffffff, 0x04231a)
    static let red = UIColor.pair(0xd3301f, 0xff7867)
}

extension Color {
    static let desk = Color(Ink.desk), paper = Color(Ink.paper), ink = Color(Ink.ink), muted = Color(Ink.muted)
    static let printBlue = Color(Ink.blue), wave = Color(Ink.wave), field = Color(Ink.field)
    static let slipNumber = Color(Ink.number), pen = Color(Ink.pen), go = Color(Ink.go), ring = Color(Ink.red)
}

/// Printed lettering. Sizes are fixed because the paper is.
enum Typeface {
    static func register() {
        let urls = ["VT323-Regular", "Archivo-Italic", "Jost"].compactMap { Bundle.main.url(forResource: $0, withExtension: "ttf") }
        CTFontManagerRegisterFontURLs(urls as CFArray, .process, true, nil)
    }

    private static var cache: [String: UIFont] = [:]
    private static func font(_ name: String, _ size: CGFloat, _ axes: [Int: CGFloat] = [:]) -> UIFont {
        let key = "\(name)\(size)\(axes[0x77676874] ?? 0)"
        if let hit = cache[key] { return hit }
        var attributes: [UIFontDescriptor.AttributeName: Any] = [.name: name]
        if !axes.isEmpty { attributes[.init(rawValue: kCTFontVariationAttribute as String)] = axes }
        let font = UIFont(descriptor: UIFontDescriptor(fontAttributes: attributes), size: size)
        cache[key] = font
        return font
    }
    private static let weight = 0x77676874, width = 0x77647468

    static func thermal(_ size: CGFloat) -> UIFont { font("VT323-Regular", size) }
    static func title(_ size: CGFloat) -> UIFont { font("ArchivoItalic-Thin", size, [weight: 900, width: 112]) }
    static func slip(_ size: CGFloat, _ w: CGFloat = 500) -> UIFont { font("JostRoman-Thin", size, [weight: w]) }

    /// Names shrink to fit the width of the receipt.
    static func titleSize(_ name: String) -> CGFloat {
        let size = min(31, max(15, (226 / CGFloat(max(5, name.count)) / 0.72).rounded(.down)))
        let width = (name as NSString).size(withAttributes: [.font: title(size)]).width
        return width > 226 ? (size * 226 / width).rounded(.down) : size
    }
}

extension Font {
    static func thermal(_ size: CGFloat) -> Font { Font(Typeface.thermal(size)) }
    static func title(_ size: CGFloat) -> Font { Font(Typeface.title(size)) }
    static func slip(_ size: CGFloat, _ weight: CGFloat = 500) -> Font { Font(Typeface.slip(size, weight)) }
}

extension Animation {
    static let boing = Animation.spring(duration: 0.38, bounce: 0.5)
    static let slide = Animation.spring(duration: 0.5, bounce: 0.2)
}
