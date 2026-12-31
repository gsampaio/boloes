import Foundation

/// The most recent Mega-Sena result, as published by Caixa.
nonisolated struct LatestDraw: Decodable, Equatable, Sendable {
    var contest: Int
    /// Already written as dd/MM/yyyy.
    var date: String
    var numbers: [Int]
    var payout: Payout

    private struct Rate: Decodable {
        let faixa: Int
        let valorPremio: Decimal
    }

    private enum CodingKeys: String, CodingKey {
        case listaRateioPremio
        case contest = "numero", date = "dataApuracao", numbers = "listaDezenas"
    }

    init(from decoder: Decoder) throws {
        let fields = try decoder.container(keyedBy: CodingKeys.self)
        contest = try fields.decode(Int.self, forKey: .contest)
        date = try fields.decode(String.self, forKey: .date)
        // The numbers come as text: "05", "19"…
        numbers = try fields.decode([String].self, forKey: .numbers).compactMap { Int($0) }.sorted()
        payout = Payout(numbers: numbers, contest: contest, date: date)
        if let rates = try? fields.decode([Rate].self, forKey: .listaRateioPremio) {
            for item in rates where (1...3).contains(item.faixa) && item.valorPremio > 0 {
                let cents = item.valorPremio * 100
                if cents <= Decimal(Int.max), let exact = Int(NSDecimalNumber(decimal: cents).stringValue) {
                    payout.rates[3 - item.faixa] = exact
                }
            }
        }
        guard numbers.count == Lottery.drawSize, Set(numbers).count == Lottery.drawSize,
              numbers.allSatisfy(Lottery.numbers.contains) else {
            throw DecodingError.dataCorruptedError(forKey: .numbers, in: fields, debugDescription: "Not a Mega-Sena draw")
        }
    }

    private static let url = URL(string: "https://servicebus2.caixa.gov.br/portaldeloterias/api/megasena")!
    /// Keeps no cookies or cache on the device.
    private static let session: URLSession = {
        let configuration = URLSessionConfiguration.ephemeral
        configuration.timeoutIntervalForRequest = 10
        return URLSession(configuration: configuration)
    }()

    static func fetch() async throws -> LatestDraw {
        let (data, response) = try await session.data(from: url)
        guard (response as? HTTPURLResponse)?.statusCode == 200 else { throw URLError(.badServerResponse) }
        return try JSONDecoder().decode(LatestDraw.self, from: data)
    }
}
