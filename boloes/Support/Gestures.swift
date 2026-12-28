import SwiftUI
import UIKit

/// A pan that only starts sideways, so vertical scrolling is never blocked.
struct SidewaysPan: UIGestureRecognizerRepresentable {
    /// Starting x and horizontal translation, in the view's own coordinates.
    var changed: (_ start: CGFloat, _ dx: CGFloat) -> Void
    var ended: (_ dx: CGFloat, _ cancelled: Bool) -> Void

    final class Coordinator: NSObject, UIGestureRecognizerDelegate {
        var start: CGFloat = 0
        func gestureRecognizerShouldBegin(_ gesture: UIGestureRecognizer) -> Bool {
            guard let pan = gesture as? UIPanGestureRecognizer else { return true }
            let v = pan.velocity(in: pan.view)
            return abs(v.x) > abs(v.y) && pan.location(in: nil).x - pan.translation(in: nil).x > 24
        }
    }
    func makeCoordinator(converter: CoordinateSpaceConverter) -> Coordinator { Coordinator() }
    func makeUIGestureRecognizer(context: Context) -> UIPanGestureRecognizer {
        let pan = UIPanGestureRecognizer()
        pan.maximumNumberOfTouches = 1
        pan.delegate = context.coordinator
        return pan
    }
    func handleUIGestureRecognizerAction(_ pan: UIPanGestureRecognizer, context: Context) {
        let dx = pan.translation(in: pan.view).x
        switch pan.state {
        case .began:
            context.coordinator.start = context.converter.localLocation.x - dx
            changed(context.coordinator.start, dx)
        case .changed: changed(context.coordinator.start, dx)
        case .ended: ended(dx, false)
        case .cancelled, .failed: ended(dx, true)
        default: break
        }
    }
}

struct Shake: ViewModifier {
    var trigger: Int
    func body(content: Content) -> some View {
        content.keyframeAnimator(initialValue: CGFloat.zero, trigger: trigger) { view, x in
            view.offset(x: x)
        } keyframes: { _ in
            KeyframeTrack { for x in [-7, 7, -4, 3, 0] as [CGFloat] { LinearKeyframe(x, duration: 0.05) } }
        }
    }
}
