import SwiftUI

/// One bolão, open for editing: the receipt itself is the form.
struct BolaoView: View {
    @Environment(Store.self) private var store
    var id: Bolao.ID
    var state: StackState
    var landing: (game: Game.ID, state: Landing)?
    var renaming: Int
    var sharesRequest: Int
    var ripping: Bool
    @Binding var scrolledPast: Bool
    var add: () -> Void
    var edit: (Game.ID) -> Void
    var strike: (Game) -> Void

    @FocusState private var naming: Bool
    @State private var name = ""
    @State private var refusals = 0
    @State private var printed = 0
    @State private var editingShares = false

    var body: some View {
        if let bolao = store[id] {
            ScrollViewReader { reader in
                ScrollView {
                    ZStack(alignment: .top) {
                        if ripping {
                            TornReceipt(bolao: bolao, draw: store.draw)
                        } else {
                            form(bolao)
                        }
                    }
                    .onGeometryChange(for: CGFloat.self) { $0.frame(in: .global).minY } action: { state.openTop = $0 }
                    .frame(maxWidth: .infinity)
                    .padding(.top, StackState.margin).padding(.bottom, 90)
                }
                .scrollIndicators(.hidden)
                .scrollClipDisabled(ripping)
                .scrollDismissesKeyboard(.interactively)
                .onScrollGeometryChange(for: Bool.self) { $0.contentOffset.y + $0.contentInsets.top > 58 } action: { scrolledPast = $1 }
                .onChange(of: landing?.game) { _, game in
                    if let game { reader.scrollTo(game, anchor: .center) }
                }
                .onChange(of: renaming) {
                    withAnimation { reader.scrollTo(Self.top, anchor: .top) }
                    naming = true
                }
            }
            .onChange(of: sharesRequest) { editShares() }
            .sheet(isPresented: $editingShares) {
                SharesView(pool: bolao, payout: store.payout)
            }
            .onChange(of: name) { type(name) }
            .onAppear {
                name = bolao.name.uppercased()
                if bolao.name.isEmpty { naming = true }
            }
        }
    }

    private func editShares() {
        naming = false
        editingShares = true
        Feel.key()
    }

    private static let top = "top"

    private func form(_ bolao: Bolao) -> some View {
        VStack(spacing: 0) {
            HStack(spacing: 8) {
                if !bolao.name.isEmpty {
                    Clover().frame(width: 32, height: 32).transition(.scale.combined(with: .opacity))
                }
                TextField("NOME?", text: $name)
                    .font(.title(Typeface.titleSize(bolao.name)))
                    .textInputAutocapitalization(.characters)
                    .autocorrectionDisabled()
                    .submitLabel(.done)
                    .focused($naming)
                    .multilineTextAlignment(bolao.name.isEmpty ? .center : .leading)
                    .fixedSize(horizontal: !bolao.name.isEmpty, vertical: false)
                    .tint(Color.go)
                    .accessibilityLabel("Nome do bolão")
            }
            .frame(maxWidth: .infinity).frame(height: 48)
            .animation(.boing, value: bolao.name.isEmpty)
            .modifier(Shake(trigger: refusals))
            .id(Self.top)

            ReceiptMeta(bolao: bolao)
            PrizeLine(pool: bolao)

            ForEach(bolao.games) { game in
                GameRow(game: game, draw: store.draw, landing: landing?.game == game.id ? landing?.state : nil,
                        edit: { edit(game.id) }, strike: { strike(game) })
                    .id(game.id)
                    .onGeometryChange(for: CGFloat.self) { $0.frame(in: .global).minY } action: { state.tops[game.id] = $0 }
                    .transition(.opacity)
            }

            Perforation()
            Button {
                if bolao.name.trimmingCharacters(in: .whitespaces).isEmpty {
                    Feel.no()
                    refusals += 1
                    naming = true
                } else {
                    naming = false
                    Feel.key()
                    add()
                }
            } label: {
                AddLine().contentShape(.rect)
            }
            .buttonStyle(.plain)
            .onGeometryChange(for: CGFloat.self) { $0.frame(in: .global).minY } action: { state.tops[StackState.add] = $0 }

            if !bolao.games.isEmpty { ReceiptTotal(name: bolao.name, games: bolao.games) }
        }
        .foregroundStyle(Color.ink)
        .receiptPaper()
        // The paper jolts one line with every printed letter.
        .keyframeAnimator(initialValue: CGFloat.zero, trigger: printed) { view, y in
            view.offset(y: y)
        } keyframes: { _ in
            KeyframeTrack { MoveKeyframe(3); LinearKeyframe(0, duration: 0.09) }
        }
    }

    /// Names are always printed in capitals, whatever the keyboard sends.
    private func type(_ new: String) {
        let printable = String(new.uppercased().prefix(22))
        if printable != new { name = printable }
        guard let old = store[id]?.name, printable != old.uppercased() else { return }
        store.update(id) { $0.name = printable }
        printed += 1
        Synth.shared.play(.tick)
    }
}

/// Tap to edit; swipe across to strike it out with the pen.
private struct GameRow: View {
    var game: Game
    var draw: [Int]?
    var landing: Landing?
    var edit: () -> Void
    var strike: () -> Void

    @State private var width: CGFloat = 266
    @State private var line: ClosedRange<CGFloat>?
    @State private var struck = false

    var body: some View {
        VStack(spacing: 0) {
            Perforation()
            NumberGrid(numbers: game.numbers, draw: draw, landing: landing)
                .padding(.vertical, 8)
                .overlay(alignment: .leading) {
                    if let line {
                        Capsule().fill(Color.pen)
                            .frame(width: line.upperBound - line.lowerBound, height: 4)
                            .offset(x: line.lowerBound)
                            .rotationEffect(.degrees(-1.2))
                    }
                }
        }
        .contentShape(.rect)
        .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { width = $0 }
        .onTapGesture { if !struck { Feel.key(); edit() } }
        .gesture(SidewaysPan { start, dx in
            guard !struck else { return }
            if line == nil { Feel.pen() }
            let a = min(max(start, 0), width), b = min(max(start + dx, 0), width)
            line = min(a, b)...max(a, b)
        } ended: { dx, cancelled in
            guard !struck else { return }
            if cancelled || abs(dx) < width * 0.38 {
                withAnimation(.easeOut(duration: 0.18)) { line = line.map { $0.lowerBound...$0.lowerBound } } completion: { line = nil }
            } else {
                struck = true
                Feel.pen()
                withAnimation(.easeOut(duration: 0.16)) { line = 0...width }
                Task {
                    try? await Task.sleep(for: .milliseconds(330))
                    strike()
                }
            }
        })
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(.isButton)
        .accessibilityHint("Toque para editar")
        .accessibilityAction(named: "Riscar jogo", strike)
    }
}

/// The receipt torn in two by hand.
private struct TornReceipt: View {
    var bolao: Bolao
    var draw: [Int]?
    @State private var torn = false
    @State private var gone = false
    @State private var trembling = 0

    var body: some View {
        ZStack(alignment: .top) {
            half(top: true)
                .rotationEffect(.degrees(gone ? -26 : torn ? -5 : 0))
                .offset(x: gone ? -60 : torn ? -20 : 0, y: gone ? -1000 : torn ? -40 : 0)
            half(top: false)
                .rotationEffect(.degrees(gone ? 18 : torn ? 3 : 0))
                .offset(x: gone ? 40 : torn ? 14 : 0, y: gone ? 1100 : torn ? 20 : 0)
        }
        .modifier(Shake(trigger: trembling))
        .task {
            trembling += 1
            Feel.key()
            try? await Task.sleep(for: .milliseconds(260))
            Feel.rip()
            withAnimation(.easeOut(duration: 0.2)) { torn = true }
            try? await Task.sleep(for: .milliseconds(200))
            withAnimation(.easeIn(duration: 0.5)) { gone = true }
        }
    }

    private func half(top: Bool) -> some View {
        Receipt(bolao: bolao, draw: draw).mask { TornHalf(top: top) }
    }
}

private struct TornHalf: Shape {
    var top: Bool
    nonisolated func path(in r: CGRect) -> Path {
        Path { p in
            let cut = min(r.height * 0.55, 330), edge = top ? r.minY : r.maxY
            p.move(to: CGPoint(x: r.minX, y: edge))
            for k in 0...16 {
                p.addLine(to: CGPoint(x: r.minX + r.width * CGFloat(k) / 16, y: cut + (k.isMultiple(of: 2) ? -9 : 9) + CGFloat(k) * 2))
            }
            p.addLine(to: CGPoint(x: r.maxX, y: edge))
            p.closeSubpath()
        }
    }
}
