import Foundation

/// One bet: 6 to 20 different numbers from 1 to 60, always sorted.
nonisolated struct Game: Codable, Identifiable, Equatable, Sendable {
    var id = UUID()
    var numbers: [Int]

    func hits(_ draw: [Int]) -> Int { numbers.count { draw.contains($0) } }
}

/// A named collection of games.
nonisolated struct Bolao: Codable, Identifiable, Equatable, Sendable {
    var id = UUID()
    var name: String
    var created = Date.now
    var games: [Game] = []
    var myShares: Int?
    var totalShares: Int?

    var participation: String? { Words.participation(myShares, totalShares) }

    static func shareCount(_ text: String) -> Int? {
        guard text.utf8.allSatisfy({ (48...57).contains($0) }),
              let value = Int32(text), value > 0 else { return nil }
        return Int(value)
    }

    var receiptSummary: String {
        "BOLÃO COM \(Words.count(games.count, "JOGO", "JOGOS"))"
    }

    var accessibilitySummary: String {
        let count = Words.count(games.count, "jogo", "jogos")
        return "\(name), \(count)" + (participation.map { ", sua participação: \($0)" } ?? "")
    }

    func bestHits(_ draw: [Int]?) -> Int {
        guard let draw else { return 0 }
        return games.map { $0.hits(draw) }.max() ?? 0
    }
}

extension Bolao {
    nonisolated init(from decoder: Decoder) throws {
        let values = try decoder.container(keyedBy: CodingKeys.self)
        id = try values.decode(UUID.self, forKey: .id)
        name = try values.decode(String.self, forKey: .name)
        created = try values.decode(Date.self, forKey: .created)
        games = try values.decode([Game].self, forKey: .games)
        // Missing or malformed optional metadata must not cost the user their games.
        if let shares = try? values.decode(Int32.self, forKey: .myShares), shares > 0 {
            myShares = Int(shares)
            if let total = try? values.decode(Int32.self, forKey: .totalShares), total >= shares {
                totalShares = Int(total)
            }
        }
    }
}

nonisolated enum Lottery {
    static let numbers = 1...60
    static let drawSize = 6
    static let gameSizes = 6...20
    /// Price in reais of one simple bet (6 numbers).
    static let simpleBet = 6

    static func combinations(_ n: Int, _ k: Int) -> Int {
        guard k >= 0, k <= n else { return 0 }
        return (0..<min(k, n - k)).reduce(1) { $0 * (n - $1) / ($1 + 1) }
    }

    static func cost(of games: [Game]) -> Int {
        games.reduce(0) { $0 + combinations($1.numbers.count, drawSize) * simpleBet }
    }

    /// "1 em N" odds of hitting all six numbers with a game of this size.
    static func odds(size: Int) -> Int {
        Int((Double(combinations(60, 6)) / Double(combinations(size, 6))).rounded())
    }

    /// A game with more than six numbers wins several prizes at once.
    static func prizes(hits h: Int, size n: Int) -> [(count: Int, hits: Int)] {
        (4...6).reversed().compactMap { tier in
            let count = combinations(h, tier) * combinations(n - h, drawSize - tier)
            return count > 0 ? (count, tier) : nil
        }
    }

    static func tierName(_ hits: Int) -> String? {
        switch hits {
        case 4: "Quadra"
        case 5: "Quina"
        case 6: "Sena"
        default: nil
        }
    }

    static func randomGame(size: Int) -> [Int] {
        Array(numbers.shuffled().prefix(size)).sorted()
    }
}

nonisolated enum Words {
    static let locale = Locale(identifier: "pt_BR")

    static func two(_ n: Int) -> String { n < 10 ? "0\(n)" : "\(n)" }
    static func count(_ n: Int, _ one: String, _ many: String) -> String { "\(n) \(n == 1 ? one : many)" }
    static func money(_ reais: Int) -> String { reais.formatted(.currency(code: "BRL").locale(locale)) }

    static func prizes(hits: Int, size: Int) -> String {
        Lottery.prizes(hits: hits, size: size).map { prize in
            let name = (Lottery.tierName(prize.hits) ?? "").uppercased()
            return count(prize.count, name, name + "S")
        }.joined(separator: " + ")
    }

    static func participation(_ mine: Int?, _ total: Int?) -> String? {
        guard let mine, let total, mine > 0, mine <= total, total <= Int32.max else { return nil }
        if mine == total { return "100%" }
        let points = (mine * 10_000 + total / 2) / total
        if points == 0 { return "<0,01%" }
        if points == 10_000 { return ">99,99%" }
        if points % 100 == 0 { return "\(points / 100)%" }
        let fraction = points % 10 == 0 ? String(points % 100 / 10) : two(points % 100)
        return "\(points / 100),\(fraction)%"
    }

    static func day(_ date: Date) -> String {
        date.formatted(Date.FormatStyle(locale: locale).day(.twoDigits).month(.twoDigits).year())
    }
    static func hour(_ date: Date) -> String {
        date.formatted(Date.FormatStyle(locale: locale).hour(.twoDigits(amPM: .omitted)).minute(.twoDigits))
    }
}
