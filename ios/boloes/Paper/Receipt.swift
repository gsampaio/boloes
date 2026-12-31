import SwiftUI

/// Blank thermal paper with its blue print. Everything else is printed on top.
struct ReceiptPaper: ViewModifier {
    static let width: CGFloat = 334
    func body(content: Content) -> some View {
        content
            .padding(.init(top: 26, leading: 34, bottom: 24, trailing: 34))
            .frame(width: Self.width)
            .background {
                ZStack(alignment: .top) {
                    Color.paper
                    Image(uiImage: PaperArt.wave).resizable(resizingMode: .tile)
                        .foregroundStyle(Color.wave).frame(width: 280).padding(.top, 40)
                    HStack(spacing: 0) {
                        Image(uiImage: PaperArt.edge).resizable(resizingMode: .tile).frame(width: 20)
                        Spacer()
                        Image(uiImage: PaperArt.edge).resizable(resizingMode: .tile).frame(width: 20).padding(.top, 90)
                    }
                    .foregroundStyle(Color.printBlue).padding(.horizontal, 5)
                }
            }
            .clipShape(Serrated())
    }
}

extension View {
    func receiptPaper() -> some View { modifier(ReceiptPaper()) }
}

/// Eight numbers per line, with a pen ring around the ones that came up.
struct NumberGrid: View {
    var numbers: [Int]
    var draw: [Int]?
    var landing: Landing?

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            ForEach(Array(stride(from: 0, to: numbers.count, by: 8)), id: \.self) { start in
                HStack(spacing: 0) {
                    ForEach(numbers[start..<min(start + 8, numbers.count)], id: \.self) { n in
                        PrintedNumber(n: n, ringed: draw?.contains(n) == true, landing: landing)
                    }
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(numbers.map(String.init).joined(separator: ", "))
        .accessibilityValue(draw.map { d in Words.count(numbers.count { d.contains($0) }, "acerto", "acertos") } ?? "")
    }
}

/// Numbers in flight: hidden on the receipt until each one lands.
@Observable final class Landing {
    /// Places are measured on the receipt itself, so they hold while it is still moving.
    nonisolated static let space = "receipt"
    var waiting: Set<Int>
    @ObservationIgnored var frames: [Int: CGRect] = [:]
    init(_ numbers: [Int]) { waiting = Set(numbers) }
}

private struct PrintedNumber: View {
    var n: Int
    var ringed: Bool
    var landing: Landing?

    var body: some View {
        let hidden = landing?.waiting.contains(n) == true
        Text(Words.two(n))
            .font(.thermal(31))
            .scaleEffect(x: 1.18)
            .frame(width: 33.25, height: 33)
            .overlay {
                if ringed {
                    PenLoop(variant: n).stroke(Color.ring, style: StrokeStyle(lineWidth: 2.8, lineCap: .round))
                        .frame(width: 34, height: 30)
                }
            }
            .opacity(hidden ? 0 : 1)
            .keyframeAnimator(initialValue: CGFloat(1), trigger: hidden) { view, y in
                view.scaleEffect(x: 2 - y, y: y)
            } keyframes: { _ in
                KeyframeTrack { MoveKeyframe(hidden ? 1 : 0.7); SpringKeyframe(1, duration: 0.3, spring: .bouncy) }
            }
            .onGeometryChange(for: CGRect.self) { $0.frame(in: .named(Landing.space)) } action: { landing?.frames[n] = $0 }
    }
}

struct ReceiptMeta: View {
    var bolao: Bolao
    var stamp: CGFloat = 0
    var body: some View {
        VStack(spacing: 6) {
            Text(bolao.receiptSummary).lineLimit(1).minimumScaleFactor(0.6)
                .frame(maxWidth: 266 - 110 * stamp)
                .offset(x: -55 * stamp)
            HStack {
                Text(Words.day(bolao.created))
                Spacer()
                if let percent = bolao.participation {
                    Text(percent).accessibilityLabel("Sua participação: \(percent)")
                    Spacer()
                }
                Text("HORA \(Words.hour(bolao.created))")
            }
        }
        .font(.thermal(21))
        .padding(.bottom, 10)
    }
}

struct PrizeLine: View {
    var pool: Bolao
    @Environment(Store.self) private var store

    var body: some View {
        if let payout = store.payout, let result = payout.receipt(pool) {
            Perforation()
            VStack(spacing: 4) {
                HStack {
                    Text(pool.participation == nil ? "PRÊMIO DO BOLÃO" : "MEU PRÊMIO")
                    Spacer()
                    Text(result)
                }.font(.thermal(21))
                Text(payout.source(pool).uppercased() + " · ESTIMATIVA").font(.thermal(16)).foregroundStyle(Color.muted)
            }
            .lineLimit(1).minimumScaleFactor(0.55)
            .padding(.vertical, 8)
            .accessibilityElement(children: .combine)
        }
    }
}

struct AddLine: View {
    var body: some View {
        Text("+ NOVO JOGO").font(.thermal(24)).foregroundStyle(Color.go).frame(maxWidth: .infinity, minHeight: 54)
    }
}

struct ReceiptTotal: View {
    var name: String
    var games: [Game]
    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Perforation()
            HStack {
                Text("TOTAL")
                Spacer()
                Text("\(Words.money(Lottery.cost(of: games)))*").contentTransition(.numericText())
            }
            .font(.thermal(27)).padding(.top, 14)
            Text("* APOSTA SIMPLES A \(Words.money(Lottery.simpleBet))").font(.thermal(18))
            Barcode(key: name + games.map { $0.numbers.map(String.init).joined(separator: ",") }.joined(separator: "|"))
                .padding(.top, 12).padding(.bottom, 8)
            Text("CONTROLE PESSOAL. GUARDE O BILHETE.").font(.thermal(18)).frame(maxWidth: .infinity)
        }
    }
}

private struct Barcode: View {
    var key: String
    var body: some View {
        Canvas { context, size in
            var path = Path()
            path.addRects(PaperArt.bars(key, width: size.width))
            context.fill(path, with: .color(.ink))
        }
        .frame(height: 46)
        .accessibilityHidden(true)
    }
}

/// A finished receipt, as it sits in the stack on the home screen.
struct Receipt: View {
    var bolao: Bolao
    var draw: [Int]?
    /// In the stack only the top shows, so long receipts are cut short.
    var limit: Int?
    /// Printed exactly like the open bolão it stands in for.
    var open = false
    var stamp: CGFloat = 1

    var body: some View {
        let tier = Lottery.tierName(bolao.bestHits(draw))
        VStack(spacing: 0) {
            HStack(spacing: 8) {
                if !open || !bolao.name.isEmpty { Clover().frame(width: 32, height: 32) }
                Text(open && bolao.name.isEmpty ? "NOME?" : bolao.name.uppercased())
                    .foregroundStyle(open && bolao.name.isEmpty ? Color(.placeholderText) : .ink)
                    .font(.title(Typeface.titleSize(bolao.name))).lineLimit(1).minimumScaleFactor(0.5)
            }
            .frame(height: 48)
            ReceiptMeta(bolao: bolao, stamp: tier == nil ? 0 : stamp)
            if limit == nil {
                PrizeLine(pool: bolao)
            }
            ForEach(bolao.games.prefix(limit ?? .max)) { game in
                Perforation()
                NumberGrid(numbers: game.numbers, draw: draw).padding(.vertical, 8)
            }
            if open {
                Perforation()
                AddLine()
            }
            if limit == nil, !bolao.games.isEmpty { ReceiptTotal(name: bolao.name, games: bolao.games) }
        }
        .foregroundStyle(Color.ink)
        .receiptPaper()
        .overlay(alignment: .topTrailing) {
            if let tier {
                Stamp(text: tier.uppercased()).offset(x: -28, y: 72).opacity(stamp)
            }
        }
    }
}

struct BlankReceipt: View {
    var body: some View {
        HStack(spacing: 8) {
            Image(systemName: "plus").font(.system(size: 23, weight: .black))
            Text("NOVO BOLÃO").font(.title(23))
        }
        .frame(maxWidth: .infinity, minHeight: 48)
        .foregroundStyle(Color.muted)
        .frame(height: 850, alignment: .top)
        .receiptPaper()
    }
}
