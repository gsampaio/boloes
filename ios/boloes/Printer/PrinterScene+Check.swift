import Foundation

/// The check, told by the printer: every game from the worst to the best, then the verdict.
extension PrinterScene {
    struct Entry { var title: String; var numbers: [Int]; var hits: Int }

    static func entries(_ boloes: [Bolao], draw: [Int]) -> [Entry] {
        boloes.flatMap { bolao in
            bolao.games.enumerated().map { i, game in
                Entry(title: "\(bolao.name.uppercased()), JOGO \(i + 1)", numbers: game.numbers, hits: game.hits(draw))
            }
        }
        .enumerated().sorted { ($0.element.hits, $0.offset) < ($1.element.hits, $1.offset) }.map(\.element)
    }

    func run(draw: [Int], entries: [Entry], finished done: () -> Void) async throws {
        let count = entries.count
        show("", "")
        label("Pular")
        onKey = { [weak self] in self?.hurried = true }
        try await drop()
        show("Resultado", "Lendo")
        try await swallow(draw)

        roll.head(draw)
        show("Conferindo", Words.count(count, "jogo", "jogos"), progress: 0)
        try await feed(900)
        for (i, entry) in entries.enumerated() {
            let left = count - 1 - i, late = left < 3
            if left == 0, count > 1 {
                lamps = 0
                show("Último jogo", "\(count) de \(count)", progress: 1)
                try await hold(1100)
            } else {
                show("Conferindo", "\(i + 1) de \(count)", progress: Double(i + 1) / Double(count))
            }
            let line = PaperRoll.Line(title: entry.title, numbers: entry.numbers, draw: draw)
            line.showsHits = left > 0
            roll.line(line)
            try await feed(late ? 380 : max(90, min(200, 3800 / Double(count))))
            if left > 0 {
                lamps = entry.hits
                for j in line.hits.indices {
                    if !hurried { Synth.shared.play(.hit(j)) }
                    Task { try? await tween(200 + Double(j) * 60) { [self] k in line.rings[j] = max(line.rings[j], k); roll.touch(line) } }
                }
                try await hold(late ? 620 : min(150, 2600 / Double(count)))
            } else {
                // The best game is counted one number at a time.
                for j in line.hits.indices {
                    if !hurried { Synth.shared.play(.pen); Feel.hit(j + 1) }
                    try await tween(300) { [self] k in line.rings[j] = k; roll.touch(line) }
                    lamps = j + 1
                    show("Último jogo", Words.count(j + 1, "acerto", "acertos"), progress: 1)
                    try await hold(420 + Double(j) * 110)
                }
            }
            line.rings = line.rings.map { _ in 1 }
            line.showsHits = true
            roll.touch(line)
        }

        let best = entries.last?.hits ?? 0, tier = Lottery.tierName(best)
        let winners = entries.filter { $0.hits > 3 }.reversed().map { PaperRoll.Line(title: $0.title, numbers: $0.numbers, draw: draw) }
        done()
        roll.foot(winners: winners, best: best)
        try await feed(800)
        hurried = false
        try await hold(300)
        try await stamp(tier.map { $0.uppercased() + "!" } ?? "NÃO DEU", win: tier != nil)
        finished = true
        lamps = best
        show(tier == nil ? "Resultado" : Words.count(best, "acerto", "acertos"), tier ?? "Sem prêmio")
        label("Guardar")
        onKey = { [weak self] in self?.onFinish() }
        if tier != nil {
            Feel.win()
            try await spill([4: 34, 5: 70, 6: 150][best] ?? 0)
        }
    }

    private func drop() async throws {
        func intro(_ k: Double) {
            let e = Float(1 - Ease.inOut(k))
            (introTurn, introLift, introZoom) = (0.62 * e, 0.13 * e, 1 + 0.3 * e)
        }
        intro(0)
        // Three-quarter view first, then it turns to face you.
        Task { try? await hold(950); try? await tween(1100, intro) }
        var landed = false
        try await tween(900) { [self] k in
            let q = k < 0.55 ? 1 - Ease.in(k / 0.55) : k < 0.82 ? 0.05 * sin((k - 0.55) / 0.27 * .pi) : 0
            bodyY = Float(q * 8)
            let s = k > 0.55 ? Float(exp(-(k - 0.55) * 9) * sin((k - 0.55) * 34) * 0.05) : 0
            bodyScale = P3(1 + s * 0.5, 1 - s, 1)
            if k > 0.55, !landed { landed = true; Feel.thud(); shake = 0.09 }
        }
        (bodyY, bodyScale) = (0, P3(1, 1, 1))
    }

    /// The filled slip flies in and is pulled into the slot.
    private func swallow(_ draw: [Int]) async throws {
        paintSlip(draw)
        let front = PrinterBody.front
        func mix(_ a: Float, _ b: Float, _ k: Double) -> Float { a + (b - a) * Float(k) }
        try await hold(350)
        try await tween(620) { [self] k in
            let e = Ease.out(k)
            slip = (P3(0, mix(11.5, 3.1, e), 3.7), mix(0.5, -0.4, e), Float(1 - e) * 0.3)
        }
        try await tween(520) { [self] k in
            let e = Ease.inOut(k)
            slip = (P3(0, mix(3.1, 0.12, e), mix(3.7, front + 1.93, e)), mix(-0.4, -1.52, e), 0)
        }
        if !hurried { Feel.feed() }
        var step = -1.0
        try await tween(820) { [self] k in
            let s = (k * 24).rounded(.down) / 24
            if s != step { step = s; pulse = 1 }
            slip = (P3(0, mix(0.12, 0.24, s), mix(front + 1.93, front - 1.95, s)), -1.52, 0)
            slotGlow = 0.4 + 0.6 * .random(in: 0...1)
        }
        slip = nil
        slotGlow = 0
        Feel.key()
    }

    private func stamp(_ text: String, win: Bool) async throws {
        try await tween(230, skippable: false) { [self] k in
            let e = Ease.in(k)
            roll.stamp = .init(text: text, win: win, scale: 3 - 2 * e, alpha: e)
            roll.touchStamp()
        }
        Feel.thud()
        jolt(0.16)
        try await tween(160, skippable: false) { [self] k in
            roll.stamp?.scale = 1 - 0.06 * sin(k * .pi)
            roll.touchStamp()
        }
    }

    /// Tear the receipt off; the printer sinks out of view.
    func tearOff() async throws {
        onKey = {}
        finished = false
        try await tween(260, skippable: false) { _ in }
        Feel.rip()
        shake = 0.06
        Task {
            try? await tween(620, skippable: false) { [self] k in
                let e = Float(Ease.in(k))
                paperPosition = PrinterBody.mouth + P3(e * 1.2, e * 9, e * 1.6)
                paperRotation = P3(-e * 0.4, 0, -e * 0.5)
            }
        }
        try await tween(260, skippable: false) { _ in }
        try await tween(420, skippable: false) { [self] k in
            bodyY = -Float(Ease.in(k)) * 5.5
            sinkCoins(0.12 * Float(k))
        }
    }
}

enum Ease {
    static func `in`(_ k: Double) -> Double { k * k }
    static func out(_ k: Double) -> Double { 1 - pow(1 - k, 3) }
    static func inOut(_ k: Double) -> Double { k < 0.5 ? 2 * k * k : 1 - pow(2 - 2 * k, 2) / 2 }
}
