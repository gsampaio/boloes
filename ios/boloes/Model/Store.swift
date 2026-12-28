import Foundation
import Observation
import os

/// Everything the app remembers, kept in one small JSON file on the device.
@Observable final class Store {
    private nonisolated struct Contents: Codable {
        var boloes: [Bolao] = []
        var draw: [Int]?
    }

    var boloes: [Bolao] { didSet { save() } }
    /// The last result that was checked.
    var draw: [Int]? { didSet { save() } }

    @ObservationIgnored private let url: URL
    @ObservationIgnored private let log = Logger(subsystem: "com.gsampaio.boloes", category: "store")

    init(url: URL = .applicationSupportDirectory.appending(path: "boloes.json")) {
        self.url = url
        var contents = Contents()
        if let data = try? Data(contentsOf: url) {
            do {
                contents = try JSONDecoder().decode(Contents.self, from: data)
            } catch {
                // Never overwrite games we failed to read: set the file aside.
                log.error("Unreadable store: \(error)")
                let aside = url.deletingPathExtension().appendingPathExtension("unreadable-\(Int(Date.now.timeIntervalSince1970)).json")
                try? FileManager.default.moveItem(at: url, to: aside)
            }
        }
        boloes = contents.boloes
        draw = contents.draw
    }

    var hasGames: Bool { boloes.contains { !$0.games.isEmpty } }

    subscript(id: Bolao.ID) -> Bolao? { boloes.first { $0.id == id } }

    func update(_ id: Bolao.ID, _ change: (inout Bolao) -> Void) {
        guard let i = boloes.firstIndex(where: { $0.id == id }) else { return }
        change(&boloes[i])
    }

    private func save() {
        do {
            try FileManager.default.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
            try JSONEncoder().encode(Contents(boloes: boloes, draw: draw)).write(to: url, options: .atomic)
        } catch {
            log.error("Could not save: \(error)")
        }
    }
}

#if DEBUG
extension Store {
    /// `-demo YES` runs on sample games in a temporary file, away from the real ones.
    static func forLaunchArguments() -> Store {
        guard UserDefaults.standard.bool(forKey: "demo") else { return Store() }
        let url = URL.temporaryDirectory.appending(path: "demo.json")
        try? FileManager.default.removeItem(at: url)
        let store = Store(url: url)
        var seed = 2468
        func next() -> Double { seed = seed * 16807 % 2147483647; return Double(seed) / 2147483647 }
        func game(_ size: Int) -> Game {
            var picked = Set<Int>()
            while picked.count < size { picked.insert(1 + Int(next() * 60)) }
            return Game(numbers: picked.sorted())
        }
        let samples: [(String, Int, [Int])] = [
            ("Família", 21, [6, 7, 6, 6]), ("Firma", 22, [6, 6, 8, 6, 6, 6]),
            ("Eu e a Vó", 26, [9]), ("Amigos", 28, [6, 6, 7, 6, 6, 8, 6, 6, 6, 6]),
        ]
        store.boloes = samples.map { name, day, sizes in
            let date = Calendar.current.date(from: DateComponents(year: 2026, month: 12, day: day, hour: 10, minute: day))
            return Bolao(name: name, created: date ?? .now, games: sizes.map(game))
        }
        return store
    }
}
#endif
