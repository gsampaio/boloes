import Foundation

/// Amounts are in centavos, in order of 4, 5 and 6 hits. Zero denotes an unavailable rate.
nonisolated struct Payout: Codable, Equatable, Sendable {
    let numbers: [Int]
    var contest: Int?
    var date: String?
    var rates = [0, 0, 0]
    var manual: [String: Int] = [:]

    func updated(for draw: [Int], latest: Payout?) -> Payout {
        let previous = numbers == draw ? self : Payout(numbers: draw)
        guard var latest, latest.numbers == draw else { return previous }
        if latest.contest == previous.contest || previous.contest == nil {
            latest.manual = previous.manual
            if latest.rates.allSatisfy({ $0 == 0 }), previous.rates.contains(where: { $0 > 0 }) { return previous }
        }
        return latest
    }

    func automatic(_ pool: Bolao) -> Int? {
        guard rates.count == 3, contest != nil else { return nil }
        var total = 0
        for game in pool.games {
            for prize in Lottery.prizes(hits: game.hits(numbers), size: game.numbers.count) {
                let rate = rates[prize.hits - 4]
                guard rate > 0, rate <= (Int.max - total) / prize.count else { return nil }
                total += rate * prize.count
            }
        }
        return total > 0 ? total : nil
    }

    func source(_ pool: Bolao) -> String {
        if manual[pool.id.uuidString] != nil { return "Valor informado" }
        if let contest, let date { return "Concurso \(contest) · \(date)" }
        return "Conferência manual"
    }

    func receipt(_ pool: Bolao) -> String? {
        let amount = manual[pool.id.uuidString] ?? automatic(pool)
        guard let amount else { return pool.bestHits(numbers) >= 4 ? "RATEIO INDISPONÍVEL" : nil }
        guard let share = Self.part(amount, mine: pool.myShares, total: pool.totalShares) else {
            return Self.money(amount)
        }
        return Self.money(share)
    }

    /// Split before multiplying to avoid overflow. Round once, after summing all winning games.
    static func part(_ cents: Int, mine: Int?, total: Int?) -> Int? {
        guard let mine, let total, cents >= 0, mine > 0, mine <= total, total <= Int32.max else { return nil }
        return (cents / total) * mine + ((cents % total) * mine + total / 2) / total
    }

    static func money(_ cents: Int) -> String {
        (Decimal(cents) / 100).formatted(.currency(code: "BRL").locale(Words.locale))
    }

    static func readMoney(_ input: String) -> Int? {
        var value = input.trimmingCharacters(in: .whitespaces)
        if value.hasPrefix("R$") { value = value.dropFirst(2).trimmingCharacters(in: .whitespaces) }
        let pattern = #"^(?:[0-9]+(?:[.,][0-9]{1,2})?|[0-9]{1,3}(?:\.[0-9]{3})+(?:,[0-9]{1,2})?)$"#
        guard value.range(of: pattern, options: .regularExpression) != nil else { return nil }
        if value.contains(",") || value.split(separator: ".").last?.count == 3 {
            value = value.replacingOccurrences(of: ".", with: "")
        }
        let parts = value.split { $0 == "," || $0 == "." }
        let fraction = parts.count == 2 ? String((parts[1] + "0").prefix(2)) : "00"
        return Int(String(parts[0]) + fraction)
    }
}
