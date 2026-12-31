// From ios/: swiftc boloes/Model/{Bolao,Payout,LatestDraw}.swift Tests/PayoutTests.swift -o /tmp/test-payout && /tmp/test-payout
import Foundation

@main
struct PayoutTests {
    static func main() throws {
        let raw = #"{"numero":99,"dataApuracao":"10/10/2026","listaDezenas":["01","02","03","04","05","06"],"listaRateioPremio":[{"faixa":3,"valorPremio":795.2},{"faixa":1,"valorPremio":10000.01},{"faixa":2,"valorPremio":1000}]}"#
        let latest = try JSONDecoder().decode(LatestDraw.self, from: Data(raw.utf8))
        var payout = latest.payout
        precondition(payout.rates == [79520, 100000, 1000001])
        let pool = Bolao(name: "Time", games: [Game(numbers: [1,2,3,4,8,9])], myShares: 2, totalShares: 10)
        precondition(pool.receiptSummary == "BOLÃO COM 1 JOGO")
        precondition(pool.participation == "20%")
        var incomplete = pool
        incomplete.totalShares = nil
        precondition(payout.receipt(incomplete) == Payout.money(79520))
        precondition(payout.receipt(pool) == Payout.money(15904))
        var multiple = pool
        multiple.games.append(Game(numbers: [1,2,3,4,5,6,7]))
        precondition(payout.automatic(multiple) == 1679521)
        var pending = payout
        pending.rates[1] = 0
        precondition(pending.automatic(multiple) == nil)
        payout.manual[pool.id.uuidString] = 20000
        precondition(payout.receipt(pool) == Payout.money(4000))
        precondition(payout.updated(for: payout.numbers, latest: latest.payout) == payout)
        let other = [2,3,4,5,6,7]
        precondition(payout.updated(for: other, latest: latest.payout) == Payout(numbers: other))
        precondition(Payout.part(1, mine: 1, total: 2) == 1)
        precondition(Payout.part(10000, mine: 1, total: 3) == 3333)
        precondition(Payout.part(10000, mine: 2, total: 3) == 6667)
        precondition(Payout.part(Int.max, mine: 2147483647, total: 2147483647) == Int.max)
        precondition(Payout.part(100, mine: 11, total: 10) == nil)
        for value in ["R$ 1.234,50", "1234,5", "1234.50"] { precondition(Payout.readMoney(value) == 123450) }
        for value in ["-1", "2,345", "abc", "2.23,54", ""] { precondition(Payout.readMoney(value) == nil) }
        let stored = try JSONEncoder().encode(payout)
        let decoded = try JSONDecoder().decode(Payout.self, from: stored)
        precondition(decoded == payout)
    }
}
