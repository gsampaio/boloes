import SwiftUI

/// Full-screen check. The printer does the talking; the only chrome is the close button.
struct CheckView: View {
    var draw: [Int]
    var boloes: [Bolao]
    /// The result is known and can be remembered.
    var finished: () -> Void
    var close: () -> Void

    @Environment(\.colorScheme) private var colorScheme
    @State private var scene: PrinterScene?
    @State private var story: Task<Void, Never>?

    var body: some View {
        ZStack(alignment: .topLeading) {
            Color.desk
            if let scene { PrinterSurface(scene: scene, style: colorScheme == .dark ? .dark : .light) }
            LinearGradient(colors: [.desk, .desk.opacity(0)], startPoint: .init(x: 0.5, y: 0.35), endPoint: .bottom)
                .frame(height: 120).allowsHitTesting(false)
        }
        .ignoresSafeArea()
        .overlay(alignment: .topLeading) {
            Button { Feel.key(); close() } label: {
                Image(systemName: "xmark").font(.system(size: 17, weight: .semibold)).frame(width: 30, height: 30)
            }
            .buttonStyle(.glass).buttonBorderShape(.circle)
            .accessibilityLabel("Fechar")
            .padding(.leading, 16)
        }
        .onAppear(perform: start)
        .onDisappear {
            story?.cancel()
            scene?.stop()
            scene = nil
        }
    }

    private func start() {
        guard scene == nil, let scene = PrinterScene() else { return }
        scene.use(colorScheme == .dark ? .dark : .light)
        self.scene = scene
        story = Task {
            let entries = PrinterScene.entries(boloes, draw: draw)
            do { try await scene.run(draw: draw, entries: entries, finished: finished) } catch { return }
        }
        observeKey(scene)
    }

    /// Once the result is out, the key tears the receipt off and leaves.
    private func observeKey(_ scene: PrinterScene) {
        scene.onFinish = { [weak scene] in
            guard let scene else { return }
            story?.cancel()
            story = Task {
                do { try await scene.tearOff() } catch { return }
                close()
            }
        }
    }
}

private struct PrinterSurface: UIViewRepresentable {
    var scene: PrinterScene
    var style: UIUserInterfaceStyle
    func makeUIView(context: Context) -> PrinterView { scene.view }
    func updateUIView(_ view: PrinterView, context: Context) { scene.use(style) }
}
