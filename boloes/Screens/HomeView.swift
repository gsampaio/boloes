import SwiftUI

/// Where the paper is while it moves between the stack and an open bolão.
@Observable final class StackState {
    static let blank = UUID(), add = UUID()
    /// Space between the bar and the paper.
    static let margin: CGFloat = 12
    /// Cards are off the bottom of the screen. That is where they start: they rise when the app opens.
    var fallen = true
    /// The card that is open, or on its way back.
    var hero: UUID?
    var heroOffset: CGFloat = 0
    /// While a bolão is open its receipt is on the stage, not in the stack.
    var heroHidden = false
    /// How far a swipe has brought everything back: 0 is open, 1 is home.
    var progress: CGFloat = 0
    /// How far that swipe has pushed the paper sideways.
    var shift: CGFloat = 0
    /// Positions on screen, for handing one receipt over to another.
    @ObservationIgnored var tops: [UUID: CGFloat] = [:]
    @ObservationIgnored var rest: CGFloat = 0
    @ObservationIgnored var openTop: CGFloat = 0
}

/// A springy stack of receipts. The last one is blank: it is the next bolão.
struct HomeView: View {
    @Environment(Store.self) private var store
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    var state: StackState
    var height: CGFloat
    var open: (Bolao.ID) -> Void
    var create: () -> Void

    @State private var pull: CGFloat = 0
    static let gap: CGFloat = 126
    private static let tilts: [Double] = [-1, 0.8, -0.5, 1.1, -0.8]

    var body: some View {
        ScrollView {
            ZStack(alignment: .top) {
                ForEach(store.boloes.enumerated(), id: \.element.id) { i, bolao in
                    card(bolao.id, at: i, tilt: Self.tilts[i % 5]) {
                        let isHero = state.hero == bolao.id
                        Receipt(bolao: bolao, draw: store.draw, limit: isHero ? nil : 8, open: isHero,
                                stamp: isHero ? state.progress : 1)
                    }
                    .accessibilityLabel("\(bolao.name), \(Words.count(bolao.games.count, "jogo", "jogos"))")
                }
                card(StackState.blank, at: store.boloes.count, tilt: 0) { BlankReceipt() }
                    .accessibilityLabel("Novo bolão")
            }
            .frame(maxWidth: .infinity)
            .frame(height: CGFloat(store.boloes.count) * Self.gap + 150, alignment: .top)
            .padding(.top, StackState.margin)
        }
        .scrollIndicators(.hidden)
        .scrollBounceBehavior(.always)
        .onScrollGeometryChange(for: CGFloat.self) { max(0, -($0.contentOffset.y + $0.contentInsets.top)) } action: { pull = $1 }
    }

    private func card(_ id: UUID, at index: Int, tilt: Double, @ViewBuilder content: () -> some View) -> some View {
        let isHero = state.hero == id
        // Pulling the stack down fans it open, one receipt after the other.
        let fan = pull * 0.2 * CGFloat(index)
        return Button { id == StackState.blank ? create() : open(id) } label: {
            content()
                .background(alignment: .top) {
                    LinearGradient(colors: [.clear, .black.opacity(index == 0 ? 0 : isHero ? 0.17 * state.progress : 0.17)], startPoint: .top, endPoint: .bottom)
                        .frame(height: 24).padding(.horizontal, 6).offset(y: -9)
                }
        }
        .buttonStyle(PaperPress())
        .accessibilityElement(children: .ignore)
        .accessibilityAddTraits(.isButton)
        .accessibilityAction { id == StackState.blank ? create() : open(id) }
        .rotationEffect(.degrees(tilt * (isHero ? state.progress : 1) + (index.isMultiple(of: 2) ? -1 : 1) * pull * 0.012))
        .offset(x: isHero ? state.shift : 0,
                y: isHero ? state.heroOffset * (1 - state.progress) : state.fallen ? height * (1 - state.progress) : 0)
        .animation(reduceMotion ? nil : .spring(duration: 0.5, bounce: 0.18).delay(Double(index) * 0.03), value: state.fallen)
        .opacity(isHero && state.heroHidden ? 0 : 1)
        .onGeometryChange(for: CGFloat.self) { $0.frame(in: .global).minY } action: { state.tops[id] = $0 }
        .offset(y: CGFloat(index) * Self.gap + fan)
    }
}

private struct PaperPress: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .contentShape(Serrated())
            .scaleEffect(configuration.isPressed ? 0.985 : 1, anchor: .top)
            .animation(.boing, value: configuration.isPressed)
    }
}
