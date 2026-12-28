import UIKit

/// Numbers that lift off the play slip and land on the receipt.
/// They leave one paper for another, so they live in a window above everything.
enum Flight {
    struct Number { var value: Int; var from: CGPoint; var to: CGPoint }

    static func launch(_ numbers: [Number], in scene: UIWindowScene, landed: @escaping (Int) -> Void) async {
        let window = UIWindow(windowScene: scene)
        window.windowLevel = .normal + 1
        window.isUserInteractionEnabled = false
        window.isAccessibilityElement = false
        window.accessibilityElementsHidden = true
        window.backgroundColor = .clear
        window.isHidden = false
        await withTaskGroup(of: Void.self) { group in
            for (i, number) in numbers.enumerated() {
                group.addTask { @MainActor in
                    await fly(number, index: i, in: window)
                    landed(number.value)
                }
            }
        }
        window.isHidden = true
    }

    private static func fly(_ number: Number, index: Int, in window: UIWindow) async {
        let label = UILabel()
        label.text = Words.two(number.value)
        label.font = Typeface.thermal(31)
        label.textColor = Ink.ink
        label.sizeToFit()
        label.center = number.from
        label.transform = CGAffineTransform(scaleX: 0.7, y: 0.7)
        label.alpha = 0
        window.addSubview(label)
        let side: CGFloat = index.isMultiple(of: 2) ? -1 : 1
        let middle = CGPoint(x: (number.from.x + number.to.x) / 2 + side * 34, y: min(number.from.y, number.to.y) - 46)
        await withCheckedContinuation { done in
            UIView.animateKeyframes(withDuration: 0.76, delay: Double(index) * 0.055, options: .calculationModeCubic) {
                UIView.addKeyframe(withRelativeStartTime: 0, relativeDuration: 0.05) { label.alpha = 1 }
                UIView.addKeyframe(withRelativeStartTime: 0, relativeDuration: 0.22) {
                    label.center.y -= 16
                    label.transform = CGAffineTransform(scaleX: 1.5, y: 1.5)
                }
                UIView.addKeyframe(withRelativeStartTime: 0.22, relativeDuration: 0.4) {
                    label.center = middle
                    label.transform = CGAffineTransform(rotationAngle: side * 0.24).scaledBy(x: 1.45, y: 1.45)
                }
                UIView.addKeyframe(withRelativeStartTime: 0.62, relativeDuration: 0.38) {
                    label.center = number.to
                    label.transform = CGAffineTransform(scaleX: 1.18, y: 1)
                }
            } completion: { _ in
                label.removeFromSuperview()
                done.resume()
            }
        }
    }
}
