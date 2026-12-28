import SwiftUI

/// The play slip: pale paper, numbers in brackets, filled with a pen.
struct SlipView: View {
    var kind: Slip.Kind
    var title: String
    var name: String
    var start: [Int]
    var taken: [[Int]]
    var save: ([Int], [Int: CGPoint]) -> Void

    @Environment(\.dismiss) private var dismiss
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var picked: Set<Int> = []
    @State private var quickSize: Int?
    @State private var voiding = false
    @State private var wave = Wave()
    @State private var refusal: String?
    @State private var refusals = 0
    @State private var refused: Int?
    @State private var filling: Task<Void, Never>?
    @State private var cells = CellFrames()

    struct Wave: Equatable { var count = 0; var column = 0 }
    final class CellFrames { var centers: [Int: CGPoint] = [:] }

    private var isDraw: Bool { if case .draw = kind { true } else { false } }
    private var limit: Int { isDraw ? Lottery.drawSize : Lottery.gameSizes.upperBound }

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                ticket.frame(maxWidth: 410, maxHeight: isDraw ? 540 : 650)
                Spacer(minLength: 8)
                controls
            }
            .padding(.horizontal, 8)
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarLeading) { Button(role: .close) { dismiss() } }
            }
        }
        .presentationDetents([.large])
        .presentationDragIndicator(.visible)
        .presentationBackground(Color.sheet)
        .onAppear { picked = Set(start) }
        .onDisappear { filling?.cancel() }
        .task {
            // Get the printer ready while the result is being marked, so it drops in without a hitch.
            guard isDraw, (try? await Task.sleep(for: .milliseconds(700))) != nil else { return }
            _ = PrinterGPU.shared
        }
    }

    private var ticket: some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack(spacing: 9) {
                Clover().fill(Color.ink).frame(width: 28, height: 28)
                Text(name).font(.slip(min(38, 430 / CGFloat(max(8, name.count))), 800)).kerning(-1).lineLimit(1).foregroundStyle(Color.ink)
                Spacer(minLength: 0)
            }
            .padding(.leading, 18).padding(.trailing, 12).frame(height: 60).background(Color.paper)

            VStack(alignment: .leading, spacing: 0) {
                prompt(isDraw ? "Marque as 6 dezenas sorteadas" : "Marque de \(Lottery.gameSizes.lowerBound) a \(limit) números")
                numbers
                if !isDraw {
                    prompt("Surpresinha: quantos números?")
                    quickPick
                }
                void
            }
            .background(Color.field)
            .padding([.horizontal, .bottom], 7)
            .background(Color.paper)
        }
        .clipShape(.rect(cornerRadius: 4))
    }

    private func prompt(_ text: String) -> some View {
        Text(text).font(.slip(16, 600)).foregroundStyle(Color.ink)
            .padding(.top, 11).padding(.bottom, 3).padding(.leading, 26)
    }

    private var numbers: some View {
        VStack(spacing: 0) {
            ForEach(0..<6, id: \.self) { row in
                HStack(spacing: 0) {
                    ReadMark()
                    ForEach(1...10, id: \.self) { column in
                        let n = row * 10 + column
                        SlipCell(text: "[\(Words.two(n))]", variant: n, on: picked.contains(n), color: .slipNumber) { tap(n) }
                            .modifier(Shake(trigger: refused == n ? refusals : 0))
                            .modifier(Ripple(wave: wave, delay: Double(5 - row) * 0.038 + Double(abs(column - wave.column)) * 0.022))
                            .onGeometryChange(for: CGPoint.self) {
                                let f = $0.frame(in: .global); return CGPoint(x: f.midX, y: f.midY)
                            } action: { cells.centers[n] = $0 }
                            .accessibilityLabel("\(n)")
                    }
                }
                .frame(minHeight: 36, maxHeight: .infinity)
            }
        }
        .padding(.trailing, 6)
    }

    private var quickPick: some View {
        // Ten to a row, lined up with the numbers above.
        VStack(spacing: 0) {
            ForEach([6...15, 16...20], id: \.self) { row in
                HStack(spacing: 0) {
                    ReadMark()
                    ForEach(Array(row), id: \.self) { size in
                        SlipCell(text: "[\(size)]", variant: size, on: quickSize == size, color: .ink) { surprise(size) }
                            .accessibilityLabel("Surpresinha com \(size) números")
                    }
                    ForEach(row.count..<10, id: \.self) { _ in Color.clear.frame(maxWidth: .infinity) }
                }
                .frame(height: 44)
            }
        }
        .padding(.trailing, 6)
    }

    private var void: some View {
        Button(action: clear) {
            HStack {
                Text("Para anular este jogo, marque ao lado").font(.slip(15)).foregroundStyle(Color.ink)
                Spacer()
                SlipMark(text: "[    ]", variant: 1, on: voiding, color: .slipNumber).frame(width: 44)
            }
            .padding(.leading, 26).padding(.trailing, 10).frame(height: 46).contentShape(.rect)
        }
        .buttonStyle(.plain)
        .disabled(picked.isEmpty)
        .accessibilityLabel("Anular jogo")
    }

    private var controls: some View {
        VStack(spacing: 8) {
            Text(status).font(.subheadline.monospacedDigit()).foregroundStyle(.secondary)
                .contentTransition(.numericText()).animation(.snappy, value: status)
                .lineLimit(1).minimumScaleFactor(0.5).frame(minHeight: 24)
            Button(action: finish) {
                Text(isDraw ? "Conferir" : "Guardar").fontWeight(.semibold)
                    .foregroundStyle(picked.count < Lottery.drawSize ? Color.muted : Color(Ink.onGo)).frame(maxWidth: .infinity)
            }
            .buttonStyle(.glassProminent).controlSize(.extraLarge).tint(Color.go)
            .disabled(picked.count < Lottery.drawSize)
            .modifier(Shake(trigger: refused == nil ? refusals : 0))
        }
        .padding(.horizontal, 12).padding(.bottom, 8)
    }

    private var status: String {
        if let refusal { return refusal }
        let left = Lottery.drawSize - picked.count
        if picked.isEmpty { return " " }
        if left > 0 { return left == 1 ? "Falta 1" : "Faltam \(left)" }
        if isDraw { return "Tudo pronto" }
        return "\(picked.count) números, chance de 1 em \(Lottery.odds(size: picked.count).formatted(.number.locale(Words.locale)))"
    }

    private func tap(_ n: Int) {
        filling?.cancel()
        refusal = nil
        if picked.remove(n) != nil { Feel.key(); return }
        guard picked.count < limit else { return refuse("No máximo \(limit) números", cell: n) }
        picked.insert(n)
        Feel.pen()
    }

    private func refuse(_ message: String, cell: Int? = nil) {
        Feel.no()
        refusal = message
        refused = cell
        refusals += 1
        AccessibilityNotification.Announcement(message).post()
    }

    private func surprise(_ size: Int) {
        filling?.cancel()
        refusal = nil
        quickSize = size
        Feel.pen()
        picked = []
        wave = Wave(count: wave.count + 1, column: (size - 6) % 10 + 1)
        let game = Lottery.randomGame(size: size)
        if reduceMotion { picked = Set(game); return }
        filling = Task {
            try? await Task.sleep(for: .milliseconds(260))
            for (i, n) in game.enumerated() {
                if Task.isCancelled { return }
                picked.insert(n)
                Synth.shared.play(.pen)
                Feel.hit(i % 7)
                try? await Task.sleep(for: .milliseconds(size > 9 ? 85 : 120))
            }
        }
    }

    private func clear() {
        filling?.cancel()
        refusal = nil
        voiding = true
        Feel.pen()
        filling = Task {
            try? await Task.sleep(for: .milliseconds(420))
            guard !Task.isCancelled else { voiding = false; return }
            picked = []
            quickSize = nil
            try? await Task.sleep(for: .milliseconds(220))
            voiding = false
        }
    }

    private func finish() {
        filling?.cancel()
        let numbers = picked.sorted()
        guard numbers.count >= Lottery.drawSize else { return }
        if taken.contains(numbers) { return refuse("Esse jogo já está no bolão") }
        Feel.key()
        save(numbers, cells.centers)
    }
}

/// The black bars a lottery machine uses to find each row.
private struct ReadMark: View {
    var body: some View {
        Rectangle().fill(Color.ink).frame(width: 13, height: 8).padding(.leading, 5).padding(.trailing, 4)
            .accessibilityHidden(true)
    }
}

private struct SlipMark: View {
    var text: String
    var variant: Int
    var on: Bool
    var color: Color
    var body: some View {
        Text(text).font(.slip(16)).kerning(-0.3).monospacedDigit().lineLimit(1).minimumScaleFactor(0.7).foregroundStyle(color)
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .overlay {
                Scribble(variant: variant).trim(from: 0, to: on ? 1 : 0)
                    .stroke(Color.pen, style: StrokeStyle(lineWidth: 4.2, lineCap: .round, lineJoin: .round))
                    .frame(height: 21).padding(.horizontal, 4)
                    .opacity(on ? 1 : 0)
                    .animation(on ? .linear(duration: 0.28) : nil, value: on)
            }
    }
}

private struct SlipCell: View {
    var text: String
    var variant: Int
    var on: Bool
    var color: Color
    var action: () -> Void
    var body: some View {
        Button(action: action) { SlipMark(text: text, variant: variant, on: on, color: color).contentShape(.rect) }
            .buttonStyle(.plain)
            .keyframeAnimator(initialValue: CGFloat(1), trigger: on) { view, scale in
                view.scaleEffect(scale)
            } keyframes: { _ in
                KeyframeTrack { MoveKeyframe(on ? 1.32 : 0.78); SpringKeyframe(1, duration: 0.36, spring: .bouncy) }
            }
            .accessibilityAddTraits(on ? .isSelected : [])
    }
}

/// A wave that runs up the slip before a surpresinha is filled in.
private struct Ripple: ViewModifier {
    var wave: SlipView.Wave
    var delay: Double
    func body(content: Content) -> some View {
        content.keyframeAnimator(initialValue: CGFloat.zero, trigger: wave) { view, y in
            view.offset(y: y)
        } keyframes: { _ in
            KeyframeTrack {
                LinearKeyframe(0, duration: max(0.001, delay))
                CubicKeyframe(-8, duration: 0.14)
                CubicKeyframe(0, duration: 0.14)
            }
        }
    }
}
