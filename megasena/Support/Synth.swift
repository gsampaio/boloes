import AVFoundation
import UIKit

/// Tiny synthesizer: every sound is computed once, cached, then played from a pool.
/// Uses the ambient session, so the silent switch mutes it.
final class Synth {
    static let shared = Synth()

    private nonisolated enum Wave { case sine, square, triangle, saw }
    private nonisolated enum Layer {
        case tone(from: Float, to: Float, length: Float, volume: Float, wave: Wave, at: Float)
        case noise(length: Float, volume: Float, cutoff: Float, band: Bool, at: Float)
    }
    enum Sound: Hashable {
        case key, pen, tick, feed, thud, no, coin, clink, rip, win, press
        case hit(Int)
    }

    private let engine = AVAudioEngine()
    private let format = AVAudioFormat(standardFormatWithSampleRate: 44100, channels: 1)!
    private var players: [AVAudioPlayerNode] = []
    private var next = 0
    private var cache: [Sound: AVAudioPCMBuffer] = [:]

    func prepare() {
        guard players.isEmpty else { return }
        try? AVAudioSession.sharedInstance().setCategory(.ambient, options: .mixWithOthers)
        players = (0..<14).map { _ in
            let node = AVAudioPlayerNode()
            engine.attach(node)
            try? engine.connectNode(node, to: engine.mainMixerNode, format: format)
            return node
        }
        for sound in [Sound.key, .pen, .tick, .feed, .thud, .no, .coin, .clink, .rip, .win, .press] + (0...7).map(Sound.hit) {
            cache[sound] = render(layers(sound))
        }
        try? engine.start()
    }

    func play(_ sound: Sound) {
        guard !players.isEmpty, let buffer = cache[sound] else { return }
        // The engine stops on interruptions and route changes.
        if !engine.isRunning { do { try engine.start() } catch { return } }
        let node = players[next]
        next = (next + 1) % players.count
        node.scheduleBuffer(buffer, at: nil, options: .interrupts)
        try? node.playAudio()
    }

    private func layers(_ sound: Sound) -> [Layer] {
        func tone(_ a: Float, _ b: Float, _ t: Float, _ v: Float, _ w: Wave = .sine, at: Float = 0) -> Layer {
            .tone(from: a, to: b, length: t, volume: v, wave: w, at: at)
        }
        func noise(_ t: Float, _ v: Float, _ f: Float, band: Bool = false, at: Float = 0) -> Layer {
            .noise(length: t, volume: v, cutoff: f, band: band, at: at)
        }
        return switch sound {
        case .key: [noise(0.03, 0.3, 2600), tone(190, 120, 0.05, 0.08)]
        case .press: [noise(0.03, 0.3, 2600), tone(210, 120, 0.07, 0.14)]
        case .pen: (0..<4).map { (i: Int) in noise(0.055, 0.14, 4200, band: true, at: Float(i) * 0.065) }
        case .tick: [tone(118, 96, 0.045, 0.07, .square), noise(0.04, 0.1, 3200, band: true)]
        case .feed: (0..<9).map { (i: Int) in tone(82 + Float(i) * 4, 76 + Float(i) * 4, 0.06, 0.06, .saw, at: Float(i) * 0.055) }
        case .thud: [tone(130, 42, 0.28, 0.5), noise(0.09, 0.5, 700)]
        case .no: [tone(150, 140, 0.12, 0.1, .square), tone(120, 110, 0.2, 0.1, .square, at: 0.15)]
        case .coin: [tone(1976, 1970, 0.08, 0.05, .square), tone(2637, 2630, 0.35, 0.05, .square, at: 0.07)]
        case .clink: [tone(2300, 2290, 0.1, 0.025, .square)]
        case .rip: [noise(0.45, 0.6, 2400, band: true)]
        case .win: ([523, 659, 784, 1047, 1319] as [Float]).enumerated().map { tone($0.element, $0.element, 0.4, 0.1, .triangle, at: Float($0.offset) * 0.1) }
        case .hit(let n): [tone(520 + Float(n) * 110, 524 + Float(n) * 110, 0.16, 0.1, .triangle)]
        }
    }

    private func render(_ layers: [Layer]) -> AVAudioPCMBuffer? {
        let rate = Float(format.sampleRate)
        let end: Float = layers.map { layer -> Float in
            switch layer {
            case let .tone(_, _, length, _, _, at), let .noise(length, _, _, _, at): length + at
            }
        }.max() ?? 0
        let count = Int(end * rate) + 64
        guard let buffer = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: AVAudioFrameCount(count)),
              let out = buffer.floatChannelData?[0] else { return nil }
        buffer.frameLength = AVAudioFrameCount(count)
        for i in 0..<count { out[i] = 0 }
        for layer in layers {
            switch layer {
            case let .tone(from, to, length, volume, wave, at):
                let start = Int(at * rate), n = Int(length * rate)
                var phase: Float = 0
                for i in 0..<n {
                    let k = Float(i) / Float(n)
                    phase += from * powf(to / from, k) / rate
                    phase -= phase.rounded(.down)
                    let s: Float = switch wave {
                    case .sine: sinf(phase * 2 * .pi)
                    case .square: phase < 0.5 ? 1 : -1
                    case .triangle: 1 - 4 * abs(phase - 0.5)
                    case .saw: phase * 2 - 1
                    }
                    out[start + i] += s * volume * powf(0.0008 / volume, k)
                }
            case let .noise(length, volume, cutoff, band, at):
                let start = Int(at * rate), n = Int(length * rate)
                let w = 2 * Float.pi * cutoff / rate, alpha = sinf(w) / 2, a0 = 1 + alpha
                let b0 = (band ? alpha : (1 - cosf(w)) / 2) / a0, b1 = (band ? 0 : 1 - cosf(w)) / a0
                let b2 = (band ? -alpha : (1 - cosf(w)) / 2) / a0, a1 = -2 * cosf(w) / a0, a2 = (1 - alpha) / a0
                var x1: Float = 0, x2: Float = 0, y1: Float = 0, y2: Float = 0
                for i in 0..<n {
                    let x = Float.random(in: -1...1) * (1 - Float(i) / Float(n))
                    let y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
                    (x2, x1, y2, y1) = (x1, x, y1, y)
                    out[start + i] += y * volume
                }
            }
        }
        return buffer
    }
}

/// Sound and touch always go together.
enum Feel {
    private static let light = UIImpactFeedbackGenerator(style: .light)
    private static let rigid = UIImpactFeedbackGenerator(style: .rigid)
    private static let heavy = UIImpactFeedbackGenerator(style: .heavy)
    private static let notice = UINotificationFeedbackGenerator()

    static func key() { Synth.shared.play(.key); light.impactOccurred(intensity: 0.7) }
    static func press() { Synth.shared.play(.press); rigid.impactOccurred() }
    static func pen() { Synth.shared.play(.pen); light.impactOccurred() }
    static func tick() { Synth.shared.play(.tick); light.impactOccurred(intensity: 0.35) }
    static func feed() { Synth.shared.play(.feed); light.impactOccurred() }
    static func thud() { Synth.shared.play(.thud); heavy.impactOccurred() }
    static func no() { Synth.shared.play(.no); notice.notificationOccurred(.warning) }
    static func rip() { Synth.shared.play(.rip); rigid.impactOccurred() }
    static func win() { Synth.shared.play(.win); notice.notificationOccurred(.success) }
    static func hit(_ n: Int) { Synth.shared.play(.hit(min(7, n))); rigid.impactOccurred(intensity: 0.6) }
    static func coin() { Synth.shared.play(.coin); light.impactOccurred(intensity: 0.5) }
    static func clink() { Synth.shared.play(.clink) }
}
