/// One game per nonempty line. A batch can only be saved as a whole.
nonisolated struct GameBatch {
    let games: [[Int]]
    let error: String?

    init(_ text: String, taken: [[Int]]) {
        var seen = Set(taken)
        var parsed: [[Int]] = []
        for (index, line) in text.split(omittingEmptySubsequences: false, whereSeparator: \.isNewline).enumerated() {
            guard let first = line.first(where: { !$0.isWhitespace }) else { continue }
            let parts = line.split { $0.isWhitespace || "-‐‑–—".contains($0) }
            let numbers = parts.compactMap { $0.allSatisfy(\.isNumber) ? Int($0) : nil }.sorted()
            let message: String
            if !first.isNumber || numbers.count != parts.count {
                message = "Separe os números com espaços ou hífens."
            } else if !numbers.allSatisfy(Lottery.numbers.contains) {
                message = "Use números de \(Lottery.numbers.lowerBound) a \(Lottery.numbers.upperBound)."
            } else if Set(numbers).count != numbers.count {
                message = "Há números repetidos no jogo."
            } else if !Lottery.gameSizes.contains(numbers.count) {
                message = "Informe de \(Lottery.gameSizes.lowerBound) a \(Lottery.gameSizes.upperBound) números."
            } else if !seen.insert(numbers).inserted {
                message = taken.contains(numbers) ? "Esse jogo já está no bolão." : "Jogo repetido na lista."
            } else {
                parsed.append(numbers)
                continue
            }
            games = []
            error = "Linha \(index + 1) · \(message)"
            return
        }
        games = parsed
        error = nil
    }
}
