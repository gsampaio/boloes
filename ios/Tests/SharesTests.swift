// From ios/: swiftc boloes/Model/Bolao.swift Tests/SharesTests.swift -o /tmp/test-shares && /tmp/test-shares
import Foundation

@main
struct SharesTests {
    static func main() throws {
        for text in ["", "0", "-1", "2.5", "1a", "+2", "2147483648"] {
            precondition(Bolao.shareCount(text) == nil)
        }
        precondition(Bolao.shareCount("002") == 2)
        let old = Bolao(name: "Sorte", created: Date(timeIntervalSinceReferenceDate: 1),
                        games: [Game(numbers: [1, 2, 3, 4, 5, 6])])
        var pool = old
        pool.myShares = 1
        precondition(pool.receiptSummary == "BOLÃO COM 1 JOGO")
        precondition(old.participation == nil && pool.participation == nil)
        precondition(Words.participation(2, 1) == nil)
        precondition(Words.participation(1, 8) == "12,5%")
        precondition(Words.participation(1, 3) == "33,33%")
        precondition(Words.participation(1, 32) == "3,13%")
        precondition(Words.participation(1, 100_000) == "<0,01%")
        precondition(Words.participation(99_999, 100_000) == ">99,99%")
        precondition(Words.participation(10, 10) == "100%")
        let encoder = JSONEncoder(), decoder = JSONDecoder()
        let original = try encoder.encode(old)
        precondition(!String(decoding: original, as: UTF8.self).contains("myShares"))
        let restored = try decoder.decode(Bolao.self, from: original)
        precondition(restored == old)
        let data = try encoder.encode(pool)
        let saved = try decoder.decode(Bolao.self, from: data)
        precondition(saved == pool)
        var json = try JSONSerialization.jsonObject(with: data) as! [String: Any]
        for value in [0, -1, 1.25, 2147483648, true, NSNull(), "bad"] as [Any] {
            json["myShares"] = value
            let recovered = try decoder.decode(Bolao.self, from: JSONSerialization.data(withJSONObject: json))
            precondition(recovered == old)
        }
    }
}
