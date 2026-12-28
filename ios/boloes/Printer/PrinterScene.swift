import MetalKit
import UIKit

/// The 3D printer: state, motion and drawing. The story it tells is in `PrinterScene+Check.swift`.
final class PrinterScene: NSObject, MTKViewDelegate {
    let view: PrinterView
    private let gpu: PrinterGPU

    // Paper, in paper points.
    let roll = PaperRoll()
    var fed: CGFloat = 0
    private var scroll: CGFloat = 0, scrollGoal: CGFloat = 0
    private var sway: CGFloat = 0, swaySpeed: CGFloat = 0
    var paperPosition = PrinterBody.mouth, paperRotation = P3.zero

    // Body and camera.
    var bodyY: Float = 8, bodyScale = P3(1, 1, 1)
    var keyDepth: Float = 0
    var pulse: Float = 0, shake: Float = 0
    var introTurn: Float = 0, introLift: Float = 0, introZoom: Float = 1
    private var turn: Float = 0, turnSpeed: Float = 0
    private var camera = matrix_identity_float4x4
    private var night = false
    private var style = UIUserInterfaceStyle.unspecified
    private var deskColor = P3(1, 1, 1)

    // Lights, display and slip.
    var lamps = 0
    var slotGlow: Float = 0
    var slip: (position: P3, tilt: Float, spin: Float)?
    private var display = Display()
    private(set) var keyTitle = ""
    var onKey: () -> Void = {}
    var onFinish: () -> Void = {}

    struct Display: Equatable { var caption = "", value = "", progress: Double?; }
    private var shownProgress = 0.0, displayChanged = 0.0, displayDrawn = ""

    private struct Coin { var p: P3, v: P3, a: Float, b: Float, wa: Float, wb: Float, resting = false }
    private var coins: [Coin] = []

    // Time.
    private struct Tween { var start: Double, length: Double, skippable: Bool, step: (Double) -> Void, done: CheckedContinuation<Void, Never> }
    private var tweens: [Tween] = []
    private var stopped = false
    private var last = 0.0
    /// Rush through everything up to the result.
    var hurried = false
    let still = UIAccessibility.isReduceMotionEnabled
    var finished = false { didSet { if !finished { scrollGoal = 0 } } }
    private var grab: (point: CGPoint, turn: Float, scroll: CGFloat)?

    static let elevation: Float = 0.47, lean: CGFloat = 0.3
    private static let unit = 2.9 / PaperRoll.width, segments = 100
    private static let fov: Float = 28 * .pi / 180

    init?(gpu: PrinterGPU? = .shared) {
        guard let gpu else { return nil }
        self.gpu = gpu
        view = PrinterView(frame: .zero, device: gpu.device)
        super.init()
        view.colorPixelFormat = PrinterGPU.color
        view.depthStencilPixelFormat = PrinterGPU.depth
        view.sampleCount = PrinterGPU.samples
        view.preferredFramesPerSecond = 60
        view.delegate = self
        view.scene = self
    }

    func use(_ style: UIUserInterfaceStyle) {
        guard style != self.style else { return }
        self.style = style
        night = style == .dark
        roll.use(style)
        let traits = UITraitCollection(userInterfaceStyle: style)
        deskColor = Ink.desk.resolvedColor(with: traits).rgb
        paperBack = Ink.paper.resolvedColor(with: traits).rgb.linear
    }
    private var paperBack = P3(1, 1, 1)

    func stop() {
        stopped = true
        view.isPaused = true
        view.delegate = nil
        let waiting = tweens
        tweens = []
        waiting.forEach { $0.done.resume() }
    }

    // MARK: Motion

    /// Calls `step` with 0...1 on every frame. Throws once the check has been closed.
    func tween(_ ms: Double, skippable: Bool = true, _ step: @escaping (Double) -> Void) async throws {
        try Task.checkCancellation()
        if stopped { throw CancellationError() }
        await withCheckedContinuation { done in
            tweens.append(Tween(start: CACurrentMediaTime(), length: ms / 1000, skippable: skippable, step: step, done: done))
        }
        try Task.checkCancellation()
    }
    func hold(_ ms: Double) async throws { if !hurried, !still { try await tween(ms) { _ in } } }

    private func advanceTweens(_ now: Double) {
        var done: [CheckedContinuation<Void, Never>] = [], active: [Tween] = []
        let current = tweens
        tweens = []
        for t in current {
            let k = still || (hurried && t.skippable) ? 1 : min(1, max(0, (now - t.start) / t.length))
            t.step(k)
            if k < 1 { active.append(t) } else { done.append(t.done) }
        }
        tweens = active + tweens
        done.forEach { $0.resume() }
    }

    func feed(_ ms: Double) async throws {
        let a = fed, b = roll.total + PaperRoll.lead, steps = max(2, Int((b - a) / 11))
        var shown = -1
        try await tween(ms) { [self] k in
            let s = Int(k * Double(steps))
            guard s != shown else { return }
            if shown >= 0, s % 2 == 0, !hurried { Feel.tick() }
            shown = s
            fed = a + (b - a) * CGFloat(s) / CGFloat(steps)
            swaySpeed += .random(in: -0.12...0.16)
            pulse = 1
            }
    }

    func jolt(_ amount: Float) { shake = amount; pulse = 1; swaySpeed += 2.4 }

    func show(_ caption: String, _ value: String, progress: Double? = nil) {
        func words(_ s: String) -> String { s.filter { !$0.isNumber } }
        if caption != display.caption || words(value) != words(display.value) { displayChanged = CACurrentMediaTime() }
        if progress == nil || display.progress == nil { shownProgress = progress ?? 0 }
        display = Display(caption: caption, value: value, progress: progress)
    }
    var spoken: String { "\(display.caption) \(display.value)" }

    func label(_ title: String) {
        keyTitle = title
        gpu.paintKey(title)
        UIAccessibility.post(notification: .layoutChanged, argument: nil)
    }

    func spill(_ count: Int) async throws {
        if still { return }
        for i in 0..<min(count, PrinterGPU.maxCoins) {
            coins.append(Coin(p: P3(.random(in: -1.3...1.3), PrinterBody.mouth.y + 0.35, 0.5),
                              v: P3(.random(in: -1.7...1.7), .random(in: 4.5...10.5), .random(in: 1.2...3.6)),
                              a: .random(in: 0...6), b: .random(in: 0...6), wa: .random(in: -13...13), wb: .random(in: -9...9)))
            if i % 5 < 2 { Feel.coin() }
            if i % 2 == 1 { try await hold(26) }
        }
    }
    func sinkCoins(_ dy: Float) { for i in coins.indices { coins[i].p.y -= dy } }

    private func moveCoins(_ dt: Float) {
        let front = PrinterBody.front
        for i in coins.indices where !coins[i].resting {
            var c = coins[i]
            c.v.y -= 16 * dt
            c.p += c.v * dt
            c.a += c.wa * dt
            c.b += c.wb * dt
            if c.p.z < front + 0.05, abs(c.p.x) < PrinterBody.width / 2, c.v.y < 0 {
                let top = PrinterBody.top(min(front, c.p.z)) + 0.06
                if c.p.y < top, c.p.y > top - 0.5 {
                    c.p.y = top
                    c.v.y = max(1.1, -c.v.y * 0.34)
                    c.v.z = max(c.v.z, 1.3)
                    c.wa *= 0.6
                } else if c.p.y < top { c.p.z = front + 0.06 }
            }
            let ground = 0.04 + Float(i % 4) * 0.03
            if c.p.y < ground, c.v.y < 0 {
                c.p.y = ground
                if c.v.y > -1.4 {
                    c.resting = true
                    c.a = 0
                    c.b = .random(in: -0.06...0.06)
                } else {
                    if Int.random(in: 0..<4) == 0 { Feel.clink() }
                    c.v *= P3(0.55, -0.36, 0.55)
                    c.wa *= 0.5
                    c.wb *= 0.4
                }
            }
            coins[i] = c
        }
    }

    // MARK: Touch

    var maxScroll: CGFloat { max(0, fed - 430) }

    func touchBegan(_ point: CGPoint) { grab = (point, turn, scrollGoal) }
    func touchMoved(_ point: CGPoint) {
        guard let grab else { return }
        turn = max(-0.75, min(0.75, grab.turn - Float(point.x - grab.point.x) * 0.005))
        turnSpeed = 0
        if finished { scrollGoal = max(0, min(maxScroll, grab.scroll + (point.y - grab.point.y) * 1.15)) }
    }
    func touchEnded(fling: CGFloat = 0) {
        grab = nil
        if finished { scrollGoal = max(0, min(maxScroll, scrollGoal + fling * 0.22)) }
    }
    func scrollBy(_ dy: CGFloat) { if finished { scrollGoal = max(0, min(maxScroll, scrollGoal + dy)) } }

    /// Where the key is on screen right now.
    var keyFrame: CGRect {
        let size = view.bounds.size
        let model = bodyMatrix * .translate(PrinterBody.key)
        let corners = [(-0.78, -0.24), (0.78, -0.24), (-0.78, 0.24), (0.78, 0.24)].map { x, y -> CGPoint in
            let p = camera * model * SIMD4<Float>(Float(x), Float(y), 0.03, 1)
            return CGPoint(x: CGFloat(p.x / p.w + 1) / 2 * size.width, y: CGFloat(1 - p.y / p.w) / 2 * size.height)
        }
        let xs = corners.map(\.x), ys = corners.map(\.y)
        return CGRect(x: xs.min()!, y: ys.min()!, width: xs.max()! - xs.min()!, height: ys.max()! - ys.min()!)
    }
    func press() {
        Feel.press()
        Task { try? await tween(170, skippable: false) { [self] k in keyDepth = -0.03 * Float(sin(k * .pi)) } }
        onKey()
    }

    // MARK: Drawing

    private var bodyMatrix: float4x4 { .translate(P3(sin(Float(last * 130)) * 0.012 * pulse, bodyY, 0)) * .scale(bodyScale) }
    private var slack: CGFloat { max(0, scroll - 400) }

    func mtkView(_ view: MTKView, drawableSizeWillChange size: CGSize) {}

    func draw(in view: MTKView) {
        let now = CACurrentMediaTime(), dt = Float(min(0.034, max(0, now - last)))
        last = now
        advanceTweens(now)
        if grab == nil {
            turnSpeed += (-turn * 70 - turnSpeed * 9) * dt
            turn += turnSpeed * dt
        }
        swaySpeed += (-sway * 90 - swaySpeed * 7) * CGFloat(dt)
        sway += swaySpeed * CGFloat(dt) * 0.4
        let toGoal = (scrollGoal - scroll) * CGFloat(min(1, dt * 14))
        if abs(toGoal) > 0.02 { scroll += toGoal }
        pulse *= exp(-dt * 22)
        shake *= exp(-dt * 11)
        moveCoins(dt)
        render(now)
    }

    private func render(_ now: Double) {
        let size = view.bounds.size
        guard size.width > 0, size.height > 0 else { return }
        let end = fed - slack
        roll.update(visible: max(0, end - PaperRoll.window + 2)..<max(end, 1), upload: gpu.uploadPaper)
        paintDisplay(now)

        let aspect = Float(size.width / size.height)
        let height = max(4.3 / aspect, 7.4), distance = height / 2 / tan(Self.fov / 2) * introZoom
        let idle = still ? 0 : Float(sin(now / 2.1)) * 0.075
        let a = turn + introTurn + idle, e = Self.elevation + introLift
        let along = Float(scroll * Self.unit), wobble = Float(sin(now * 90)) * shake
        let target = P3(0, (height / 2 - 0.46 - PrinterBody.front * sin(Self.elevation)) / cos(Self.elevation) + along * cos(Float(Self.lean)) + wobble,
                        -along * sin(Float(Self.lean)))
        let eye = target + P3(sin(a) * cos(e), sin(e), cos(a) * cos(e)) * distance
        camera = .perspective(fov: Self.fov, aspect: aspect, near: 1, far: 60) * .look(from: eye, at: target)

        var scene = PrinterGPU.Drawing(camera: camera, eye: eye, night: night, desk: deskColor, paperBack: paperBack)
        scene.body = bodyMatrix
        scene.key = bodyMatrix * .translate(PrinterBody.key + P3(0, 0, keyDepth))
        scene.paper = bodyMatrix * .translate(paperPosition) * .rotate(x: paperRotation.x) * .rotate(z: paperRotation.z)
        scene.paperMesh = paperMesh()
        scene.lamps = lamps
        scene.slotGlow = slotGlow
        scene.height = bodyY
        if let slip { scene.slip = .translate(slip.position) * .rotate(x: slip.tilt) * .rotate(z: slip.spin) }
        scene.coins = coins.enumerated().map { i, c in .translate(c.p) * .rotate(x: c.a) * .rotate(y: Float(i)) * .rotate(z: c.b) }
        gpu.draw(scene, in: view)
    }

    /// The strip leaves the mouth almost flat, straightens up and leans back.
    private func paperMesh() -> [Vertex] {
        let start = slack, length = max(0.01, min(PaperRoll.window - 2, fed - start)), ds = length / CGFloat(Self.segments)
        let curl = 1.05 * min(1, fed / 90), u = Self.unit
        var y = start * u * cos(Self.lean), z = -start * u * sin(Self.lean)
        var rows: [(Vertex, Vertex)] = []
        for i in 0...Self.segments {
            let s = start + CGFloat(i) * ds
            let angle = Self.lean + curl * exp(-(fed - s) / 95 ) + sway * min(1, s / 500)
            let shade = (1 - 0.5 * max(0, sin(angle - Self.lean))) * (s < 34 ? 0.72 + 0.28 * s / 34 : 1)
            func vertex(_ side: Float) -> Vertex {
                Vertex(position: SIMD4(side * 1.45, Float(y), Float(z), Float(shade)),
                       normal: SIMD4(0, Float(sin(angle)), Float(cos(angle)), 0),
                       uv: SIMD4(side < 0 ? 0 : 1, Float((fed - s) / PaperRoll.window), 0, 0))
            }
            rows.append((vertex(-1), vertex(1)))
            y += cos(angle) * ds * u
            z -= sin(angle) * ds * u
        }
        return (0..<Self.segments).flatMap { i in
            let (a, b) = rows[i], (c, d) = rows[i + 1]
            return [a, b, c, b, d, c]
        }
    }

    private func paintDisplay(_ now: Double) {
        let fade = min(1, max(0, (now - displayChanged) / 0.18))
        shownProgress += ((display.progress ?? 0) - shownProgress) * 0.2
        let key = "\(display.caption)|\(display.value)|\(display.progress != nil)|\(Int(fade * 20))|\(Int(shownProgress * 1096))"
        guard key != displayDrawn else { return }
        displayDrawn = key
        gpu.paintDisplay(caption: display.caption, value: display.value, progress: display.progress == nil ? nil : shownProgress, alpha: fade)
    }

    func paintSlip(_ draw: [Int]) { gpu.paintSlip(draw, style: night ? .dark : .light) }
}

/// Receives touches and describes the printer to VoiceOver.
final class PrinterView: MTKView {
    weak var scene: PrinterScene?
    private lazy var pan = UIPanGestureRecognizer(target: self, action: #selector(dragged))

    override func didMoveToWindow() {
        super.didMoveToWindow()
        guard window != nil, pan.view == nil else { return }
        addGestureRecognizer(pan)
        addGestureRecognizer(UITapGestureRecognizer(target: self, action: #selector(tapped)))
    }

    @objc private func tapped(_ tap: UITapGestureRecognizer) {
        guard let scene, scene.keyFrame.insetBy(dx: -8, dy: -10).contains(tap.location(in: self)) else { return }
        scene.press()
    }
    @objc private func dragged(_ pan: UIPanGestureRecognizer) {
        switch pan.state {
        case .began: scene?.touchBegan(pan.location(in: self))
        case .changed: scene?.touchMoved(pan.location(in: self))
        case .ended: scene?.touchEnded(fling: pan.velocity(in: self).y)
        default: scene?.touchEnded()
        }
    }

    private final class Element: UIAccessibilityElement {
        weak var view: PrinterView?
        var isKey = false
        override var accessibilityFrame: CGRect {
            get {
                guard let view, let scene = view.scene else { return .zero }
                let local = isKey ? scene.keyFrame : CGRect(x: 0, y: 120, width: view.bounds.width, height: max(0, scene.keyFrame.minY - 130))
                return UIAccessibility.convertToScreenCoordinates(local, in: view)
            }
            set {}
        }
        override var accessibilityLabel: String? {
            get { isKey ? view?.scene?.keyTitle : "Impressora. \(view?.scene?.spoken ?? "")" }
            set {}
        }
        override func accessibilityActivate() -> Bool {
            guard isKey, let scene = view?.scene else { return false }
            scene.press()
            return true
        }
        override func accessibilityScroll(_ direction: UIAccessibilityScrollDirection) -> Bool {
            guard direction == .up || direction == .down else { return false }
            view?.scene?.scrollBy(direction == .up ? 300 : -300)
            return true
        }
    }
    private lazy var elements: [Element] = [false, true].map { isKey in
        let element = Element(accessibilityContainer: self)
        element.view = self
        element.isKey = isKey
        element.accessibilityTraits = isKey ? .button : .updatesFrequently
        element.accessibilityIdentifier = isKey ? "printer-key" : "printer-display"
        return element
    }
    override var isAccessibilityElement: Bool { get { false } set {} }
    override var accessibilityElements: [Any]? { get { elements } set {} }
}

extension UIColor {
    var rgb: P3 {
        var r: CGFloat = 0, g: CGFloat = 0, b: CGFloat = 0
        getRed(&r, green: &g, blue: &b, alpha: nil)
        return P3(Float(r), Float(g), Float(b))
    }
}
extension P3 {
    var linear: P3 {
        func f(_ c: Float) -> Float { c <= 0.04045 ? c / 12.92 : pow((c + 0.055) / 1.055, 2.4) }
        return P3(f(x), f(y), f(z))
    }
    static func hex(_ v: UInt32) -> P3 { P3(Float(v >> 16 & 255), Float(v >> 8 & 255), Float(v & 255)) / 255 }
}
