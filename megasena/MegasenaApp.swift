import SwiftUI

@main struct MegasenaApp: App {
    @State private var store: Store

    init() {
        Typeface.register()
        #if DEBUG
        _store = State(initialValue: Store.forLaunchArguments())
        #else
        _store = State(initialValue: Store())
        #endif
    }

    var body: some Scene {
        WindowGroup {
            RootView()
                .environment(store)
                .task { Synth.shared.prepare() }
        }
    }
}
