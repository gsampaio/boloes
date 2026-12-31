import SwiftUI

/// Home, one open bolão, the play slip and the check, all on a single stage so paper can travel between them.
struct RootView: View {
    @Environment(Store.self) private var store
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    @State private var openID: Bolao.ID?
    @State private var scrolledPast = false
    @State private var stack = StackState()
    /// Distance between the open receipt and its resting place.
    @State private var lift: CGFloat = 0
    @State private var slip: Slip?
    /// How far a swipe has taken the slip off the stage, 0 to 1.
    @State private var slipPull: CGFloat = 0
    @State private var pulling = false
    @GestureState private var grabbing = false
    @State private var landing: (game: Game.ID, state: Landing)?
    @State private var check: Check?
    @State private var toast: Toast?
    @State private var renaming = 0
    @State private var sharesRequest = 0
    @State private var ripping = false
    @State private var scene: UIWindowScene?

    struct Check: Equatable { var draw: [Int]; var payout: Payout? }

    var body: some View {
        ZStack {
            NavigationStack {
                GeometryReader { geo in
                    ZStack {
                        HomeView(state: stack, height: geo.size.height + 200, open: open, create: create)
                            .allowsHitTesting(openID == nil && slip == nil)
                            .accessibilityHidden(openID != nil || slip != nil)
                        if let id = openID, store[id] != nil {
                            BolaoView(id: id, state: stack, landing: landing, renaming: renaming,
                                      sharesRequest: sharesRequest, ripping: ripping,
                                      scrolledPast: $scrolledPast,
                                      add: { open(Slip(kind: .new(id), from: stack.tops[StackState.add])) },
                                      edit: { open(Slip(kind: .edit(id, $0), from: stack.tops[$0])) },
                                      strike: strike)
                                .coordinateSpace(.named(Landing.space))
                                .offset(y: slip == nil ? lift : (geo.size.height + 200) * (1 - slipPull))
                                // On the way back its card in the stack stands in for it, tucked between the others.
                                .opacity(stack.heroHidden ? 1 : 0)
                                .overlay(alignment: .leading) { backEdge(geo.size.width) }
                                .allowsHitTesting(slip == nil)
                                .accessibilityHidden(slip != nil)
                                .id(id)
                        }
                        if let slip {
                            SlipView(kind: slip.kind, name: slipName(slip), start: slipStart(slip),
                                     taken: slipTaken(slip), forget: { store.record(nil) },
                                     saveBatch: { saveBatch(slip, $0) }) { save(slip, $0, from: $1, payout: $2) }
                                .offset(x: stack.shift, y: slipPull * (slip.from == nil ? -1 : 1) * (geo.size.height + 200))
                                .overlay(alignment: .leading) { backEdge(geo.size.width) }
                                .id(slip.id)
                                .transition(slipTransition(slip, height: geo.size.height + 200))
                                .zIndex(1)
                        }
                        if openID != nil, scrolledPast, !stack.heroHidden {
                            // The bar only frosts what scrolls. This stands in while a scrolled receipt is pulled away.
                            Rectangle().fill(.bar)
                                .frame(height: geo.safeAreaInsets.top)
                                .frame(maxHeight: .infinity, alignment: .top)
                                .offset(y: -geo.safeAreaInsets.top)
                                .opacity(1 - stack.progress * stack.progress)
                                .allowsHitTesting(false)
                        }
                    }
                    .accessibilityAction(.escape, back)
                }
                .onGeometryChange(for: CGFloat.self) { $0.frame(in: .global).minY + StackState.margin } action: { stack.rest = $0 }
                .ignoresSafeArea(.keyboard)
                .background(Color.desk.ignoresSafeArea())
                .navigationTitle(title)
                .toolbarTitleDisplayMode(openID == nil && slip == nil ? .inlineLarge : .inline)
                .toolbar { toolbar }
            }
            .overlay(alignment: .bottom) { if let toast { ToastView(toast: toast) { self.toast = nil }.id(toast.id) } }
            .accessibilityHidden(check != nil)

            if let check {
                CheckView(draw: check.draw, boloes: store.boloes) { store.record(check.draw, latest: check.payout) } close: { leaveCheck() }
                    .transition(.opacity)
            }
        }
        .background(SceneReader { scene = $0 })
        // A swipe the system takes away never ends by itself.
        .onChange(of: grabbing) { if !grabbing, pulling { release(back: false) } }
        .task {
            // Let the app finish opening first, so the receipts are seen coming up.
            if !reduceMotion { try? await Task.sleep(for: .milliseconds(200)) }
            if openID == nil, slip == nil { raiseStack() }
        }
    }

    private var title: String {
        if let slip { return slipTitle(slip) }
        guard let openID else { return "Bolões" }
        return scrolledPast ? store[openID]?.name.uppercased() ?? "" : ""
    }

    /// Swipe from the left edge to go back. The strip sits in the margin beside the paper.
    private func backEdge(_ width: CGFloat) -> some View {
        Color.clear.frame(width: 24).contentShape(.rect)
            .gesture(DragGesture(minimumDistance: 8)
                .updating($grabbing) { _, grabbing, _ in grabbing = true }
                .onChanged { pull($0.translation.width, of: width) }
                .onEnded {
                    let speed = $0.velocity.width
                    release(back: speed > 500 || ($0.translation.width > 100 && speed > -200))
                })
            .accessibilityHidden(true)
    }

    @ToolbarContentBuilder private var toolbar: some ToolbarContent {
        if openID != nil || slip != nil {
            ToolbarItem(placement: .topBarLeading) {
                Button("Voltar", systemImage: "chevron.backward") { Feel.key(); back() }
            }
        }
        if slip == nil, let id = openID {
            ToolbarItem(placement: .topBarTrailing) {
                Menu("Mais opções", systemImage: "ellipsis") {
                    Button("Renomear", systemImage: "pencil") { renaming += 1 }
                    Button("Minhas cotas", systemImage: "ticket") { sharesRequest += 1 }
                    Button("Rasgar bolão", systemImage: "trash", role: .destructive) { rip(id) }
                }
            }
        } else if slip == nil, store.hasGames {
            ToolbarItem(placement: .topBarTrailing) {
                Button("Conferir") { Feel.key(); open(Slip(kind: .draw)) }
            }
        }
    }

    // MARK: Opening and closing a bolão

    private func open(_ id: Bolao.ID) {
        guard openID == nil else { return }
        toast = nil
        Feel.key()
        scrolledPast = false
        lift = (stack.tops[id] ?? stack.rest) - stack.rest
        stack.hero = id
        stack.heroOffset = 0
        stack.heroHidden = true
        stack.progress = 0
        stack.shift = 0
        openID = id
        Task {
            withAnimation(reduceMotion ? nil : .slide) { lift = 0; stack.fallen = true }
        }
    }

    private func create() {
        guard openID == nil else { return }
        let bolao = Bolao(name: "")
        let top = stack.tops[StackState.blank]
        store.boloes.append(bolao)
        stack.tops[bolao.id] = top
        open(bolao.id)
    }

    private func back() {
        if slip != nil { closeSlip() } else { close() }
    }

    private func close() {
        guard let id = openID else { return }
        var hero = id
        if let bolao = store[id] {
            let name = bolao.name.trimmingCharacters(in: .whitespaces)
            if name.isEmpty, bolao.games.isEmpty, bolao.myShares == nil {
                store.boloes.removeAll { $0.id == id }
                hero = StackState.blank
            } else if name != bolao.name || name.isEmpty {
                store.update(id) { $0.name = name.isEmpty ? "Bolão" : name }
            }
        }
        if stack.heroHidden { handOver() }
        if hero != id {
            // The nameless bolão is gone, so the blank receipt goes home instead, one place further up.
            stack.heroOffset += (stack.tops[id] ?? 0) - (stack.tops[hero] ?? 0) + HomeView.gap
            stack.hero = hero
        }
        openID = nil
        landing = nil
        Task {
            withAnimation(reduceMotion ? nil : .slide) { stack.progress = 1; stack.shift = 0; stack.fallen = false } completion: {
                if openID == nil { stack.hero = nil; stack.progress = 0 }
            }
        }
    }

    /// The card in the stack takes over from exactly where the open receipt is.
    private func handOver() {
        guard let id = openID else { return }
        stack.hero = id
        stack.heroOffset = stack.openTop - (stack.tops[id] ?? stack.rest)
        stack.heroHidden = false
    }

    // MARK: Swiping back

    /// The way back follows the finger, a little ahead of it so the other papers show up early.
    private func pull(_ distance: CGFloat, of width: CGFloat) {
        pulling = true
        let left = 1 - min(1, max(0, distance / width)), progress = 1 - left * left
        stack.shift = max(0, distance) * 0.35
        if slip != nil {
            slipPull = progress
            if openID == nil { stack.progress = progress }
        } else {
            if stack.heroHidden { handOver() }
            stack.progress = progress
        }
    }

    private func release(back goes: Bool) {
        pulling = false
        if goes { return back() }
        withAnimation(reduceMotion ? nil : .slide) { stack.progress = 0; stack.shift = 0; slipPull = 0 } completion: {
            if openID != nil, !pulling, stack.progress == 0 { stack.heroHidden = true }
        }
    }

    // MARK: Changing games

    private func strike(_ game: Game) {
        guard let id = openID, let index = store[id]?.games.firstIndex(where: { $0.id == game.id }) else { return }
        withAnimation(.slide) { store.update(id) { $0.games.remove(at: index) } }
        show("Jogo riscado") {
            withAnimation(.slide) { store.update(id) { $0.games.insert(game, at: min(index, $0.games.count)) } }
        }
    }

    private func rip(_ id: Bolao.ID) {
        guard !ripping, let index = store.boloes.firstIndex(where: { $0.id == id }) else { return }
        let bolao = store.boloes[index]
        ripping = true
        Task {
            try? await Task.sleep(for: .milliseconds(reduceMotion ? 0 : 1050))
            openID = nil
            ripping = false
            stack.hero = nil
            store.boloes.removeAll { $0.id == id }
            withAnimation(.slide) { stack.fallen = false }
            show("Bolão rasgado") {
                withAnimation(.slide) { store.boloes.insert(bolao, at: min(index, store.boloes.count)) }
            }
        }
    }

    private func show(_ message: String, undo: @escaping () -> Void) {
        withAnimation(.boing) { toast = Toast(message: message, undo: undo) }
    }

    // MARK: Play slip

    /// The slip takes the stage the way a receipt does: everything else drops off the bottom.
    private func open(_ new: Slip) {
        guard slip == nil else { return }
        toast = nil
        slipPull = 0
        withAnimation(reduceMotion ? nil : .slide) { slip = new; stack.fallen = true; stack.progress = 0 }
    }

    /// It rises from whatever was tapped and leaves off the bottom, or comes and goes past the button in the bar.
    private func slipTransition(_ slip: Slip, height: CGFloat) -> AnyTransition {
        guard let from = slip.from else { return .offset(y: -height) }
        return .asymmetric(insertion: .offset(y: from - stack.rest).combined(with: .opacity.animation(.linear(duration: 0.08))),
                           removal: .offset(y: height))
    }

    private func closeSlip() {
        withAnimation(reduceMotion ? nil : .slide) {
            slip = nil
            stack.shift = 0
            if openID == nil { stack.fallen = false; stack.progress = 0 }
        }
    }

    private func bolao(_ slip: Slip) -> Bolao? {
        switch slip.kind {
        case .new(let id), .edit(let id, _): store[id]
        case .draw: nil
        }
    }
    private func slipTitle(_ slip: Slip) -> String {
        switch slip.kind {
        case .draw: "Conferir"
        case .new: "Novo jogo"
        case .edit(_, let game): "Jogo \((bolao(slip)?.games.firstIndex { $0.id == game } ?? 0) + 1)"
        }
    }
    private func slipName(_ slip: Slip) -> String { bolao(slip)?.name.lowercased() ?? "resultado" }
    private func slipStart(_ slip: Slip) -> [Int] {
        switch slip.kind {
        case .draw: store.draw ?? []
        case .new: []
        case .edit(_, let game): bolao(slip)?.games.first { $0.id == game }?.numbers ?? []
        }
    }
    private func slipTaken(_ slip: Slip) -> [[Int]] {
        guard let bolao = bolao(slip) else { return [] }
        if case .edit(_, let game) = slip.kind { return bolao.games.filter { $0.id != game }.map(\.numbers) }
        return bolao.games.map(\.numbers)
    }

    private func saveBatch(_ slip: Slip, _ numbers: [[Int]]) {
        guard case .new(let id) = slip.kind, !numbers.isEmpty else { return }
        let games = numbers.map { Game(numbers: $0) }
        store.update(id) { $0.games.append(contentsOf: games) }
        closeSlip()
        show(Words.count(games.count, "jogo guardado", "jogos guardados")) {
            let ids = Set(games.map(\.id))
            withAnimation(.slide) { store.update(id) { $0.games.removeAll { ids.contains($0.id) } } }
        }
    }

    private func save(_ slip: Slip, _ numbers: [Int], from: [Int: CGPoint], payout: Payout?) {
        let game: Game, id: Bolao.ID
        switch slip.kind {
        case .draw:
            withAnimation(.easeOut(duration: 0.25)) { self.slip = nil; check = Check(draw: numbers, payout: payout) }
            return
        case .new(let bolao): (id, game) = (bolao, Game(numbers: numbers))
        case .edit(let bolao, let old): (id, game) = (bolao, Game(id: old, numbers: numbers))
        }
        let state = Landing(numbers)
        let flies = !reduceMotion && scene != nil
        if flies { landing = (game.id, state) }
        store.update(id) { bolao in
            if let i = bolao.games.firstIndex(where: { $0.id == game.id }) { bolao.games[i] = game } else { bolao.games.append(game) }
        }
        guard flies, let scene else { closeSlip(); return }
        Task {
            // The receipt lays out while it is still off screen, so the numbers know where to land.
            try? await Task.sleep(for: .milliseconds(80))
            closeSlip()
            let stage = stack.rest - StackState.margin
            let flight = numbers.compactMap { n -> Flight.Number? in
                guard let start = from[n], let end = state.frames[n], end != .zero else { return nil }
                return .init(value: n, from: start, to: CGPoint(x: end.midX, y: end.midY + stage))
            }
            await Flight.launch(flight, in: scene) { n in
                state.waiting.remove(n)
                Synth.shared.play(.tick)
                Feel.hit((numbers.firstIndex(of: n) ?? 0) % 7)
            }
            state.waiting = []
            if landing?.game == game.id { landing = nil }
        }
    }

    // MARK: The check

    private func leaveCheck() {
        stack.fallen = true
        withAnimation(.easeOut(duration: 0.25)) { check = nil }
        Task { raiseStack() }
    }

    private func raiseStack() {
        withAnimation(reduceMotion ? nil : .slide) { stack.fallen = false }
    }
}

struct Slip: Identifiable {
    enum Kind { case new(Bolao.ID), edit(Bolao.ID, Game.ID), draw }
    let id = UUID()
    var kind: Kind
    /// Where on screen it was asked for.
    var from: CGFloat?
}

/// Hands over the window scene that hosts this view.
private struct SceneReader: UIViewRepresentable {
    var found: (UIWindowScene?) -> Void
    final class Probe: UIView {
        var found: (UIWindowScene?) -> Void = { _ in }
        override func didMoveToWindow() {
            super.didMoveToWindow()
            let scene = window?.windowScene
            Task { found(scene) }
        }
    }
    func makeUIView(context: Context) -> Probe { let probe = Probe(); probe.found = found; probe.isUserInteractionEnabled = false; return probe }
    func updateUIView(_ view: Probe, context: Context) {}
}

struct Toast { let id = UUID(); var message: String; var undo: () -> Void }

private struct ToastView: View {
    var toast: Toast
    var dismiss: () -> Void
    var body: some View {
        HStack(spacing: 18) {
            Text(toast.message)
            Button("Desfazer") { Feel.key(); toast.undo(); dismiss() }.fontWeight(.semibold).foregroundStyle(Color.go).frame(minHeight: 44)
        }
        .padding(.horizontal, 22).padding(.vertical, 4)
        .glassEffect(.regular.interactive())
        .padding(.bottom, 12)
        .transition(.move(edge: .bottom).combined(with: .opacity))
        .task {
            do { try await Task.sleep(for: .seconds(6)) } catch { return }
            withAnimation { dismiss() }
        }
    }
}
