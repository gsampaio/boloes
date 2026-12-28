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
    @State private var landing: (game: Game.ID, state: Landing)?
    @State private var check: Check?
    @State private var toast: Toast?
    @State private var renaming = 0
    @State private var ripping = false
    @State private var scene: UIWindowScene?

    struct Check: Equatable { var draw: [Int] }

    var body: some View {
        ZStack {
            NavigationStack {
                GeometryReader { geo in
                    ZStack {
                        HomeView(state: stack, height: geo.size.height + 200, open: open, create: create)
                            .allowsHitTesting(openID == nil)
                            .accessibilityHidden(openID != nil)
                        if let id = openID, store[id] != nil {
                            BolaoView(id: id, state: stack, landing: landing, renaming: renaming, ripping: ripping,
                                      scrolledPast: $scrolledPast,
                                      add: { slip = Slip(kind: .new(id)) },
                                      edit: { slip = Slip(kind: .edit(id, $0)) },
                                      strike: strike)
                                .offset(y: lift)
                                .offset(x: stack.pullBack * 0.4)
                                .overlay(alignment: .leading) { backEdge }
                                .id(id)
                        }
                    }
                }
                .onGeometryChange(for: CGFloat.self) { $0.frame(in: .global).minY + 12 } action: { stack.rest = $0 }
                .ignoresSafeArea(.keyboard)
                .background(Color.desk.ignoresSafeArea())
                .navigationTitle(title)
                .toolbarTitleDisplayMode(openID == nil ? .inlineLarge : .inline)
                .toolbar { toolbar }
            }
            .overlay(alignment: .bottom) { if let toast { ToastView(toast: toast) { self.toast = nil }.id(toast.id) } }
            .accessibilityHidden(check != nil)

            if let check {
                CheckView(draw: check.draw, boloes: store.boloes) { store.draw = check.draw } close: { leaveCheck() }
                    .transition(.opacity)
            }
        }
        .sheet(item: $slip) { slip in
            SlipView(kind: slip.kind, title: slipTitle(slip), name: slipName(slip), start: slipStart(slip),
                     taken: slipTaken(slip)) { save(slip, $0, from: $1) }
        }
        .background(SceneReader { scene = $0 })
    }

    private var title: String {
        guard let openID else { return "Bolões" }
        return scrolledPast ? store[openID]?.name.uppercased() ?? "" : ""
    }

    /// Swipe from the left edge to go back. The strip sits in the margin beside the paper.
    private var backEdge: some View {
        Color.clear.frame(width: 24).contentShape(.rect)
            .gesture(DragGesture(minimumDistance: 8)
                .onChanged { stack.pullBack = max(0, $0.translation.width) }
                .onEnded {
                    if $0.translation.width > 90 || $0.velocity.width > 500 { close() } else { withAnimation(.slide) { stack.pullBack = 0 } }
                })
            .accessibilityHidden(true)
    }

    @ToolbarContentBuilder private var toolbar: some ToolbarContent {
        if let id = openID {
            ToolbarItem(placement: .topBarLeading) {
                Button("Voltar", systemImage: "chevron.backward") { Feel.key(); close() }
            }
            ToolbarItem(placement: .topBarTrailing) {
                Menu("Mais opções", systemImage: "ellipsis") {
                    Button("Renomear", systemImage: "pencil") { renaming += 1 }
                    Button("Rasgar bolão", systemImage: "trash", role: .destructive) { rip(id) }
                }
            }
        } else if store.hasGames {
            ToolbarItem(placement: .topBarTrailing) {
                Button("Conferir") { slip = Slip(kind: .draw) }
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

    private func close() {
        guard let id = openID else { return }
        var hero = id
        if let bolao = store[id] {
            let name = bolao.name.trimmingCharacters(in: .whitespaces)
            if name.isEmpty, bolao.games.isEmpty {
                store.boloes.removeAll { $0.id == id }
                hero = StackState.blank
            } else if name != bolao.name || name.isEmpty {
                store.update(id) { $0.name = name.isEmpty ? "Bolão" : name }
            }
        }
        // The card in the stack takes over from exactly where the open receipt is.
        let top = stack.openTop
        openID = nil
        landing = nil
        stack.pullBack = 0
        stack.hero = hero
        stack.heroHidden = false
        stack.heroOffset = top - (stack.tops[hero] ?? stack.rest)
        Task {
            withAnimation(reduceMotion ? nil : .slide) { stack.heroOffset = 0; stack.fallen = false } completion: {
                if openID == nil { stack.hero = nil }
            }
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

    private func save(_ slip: Slip, _ numbers: [Int], from: [Int: CGPoint]) {
        let game: Game, id: Bolao.ID
        switch slip.kind {
        case .draw:
            self.slip = nil
            toast = nil
            withAnimation(.easeOut(duration: 0.25)) { check = Check(draw: numbers) }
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
        guard flies, let scene else { self.slip = nil; return }
        Task {
            // The receipt behind the sheet lays out first, so the numbers know where to land.
            try? await Task.sleep(for: .milliseconds(80))
            self.slip = nil
            let flight = numbers.compactMap { n -> Flight.Number? in
                guard let start = from[n], let end = state.frames[n], end != .zero else { return nil }
                return .init(value: n, from: start, to: CGPoint(x: end.midX, y: end.midY))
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
        Task { withAnimation(reduceMotion ? nil : .slide) { stack.fallen = false } }
    }
}

struct Slip: Identifiable {
    enum Kind { case new(Bolao.ID), edit(Bolao.ID, Game.ID), draw }
    let id = UUID()
    var kind: Kind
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
