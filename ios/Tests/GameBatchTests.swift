// From ios/: swiftc boloes/Model/{Bolao,GameBatch}.swift Tests/GameBatchTests.swift -o /tmp/test-batch && /tmp/test-batch
@main
struct GameBatchTests {
    static func main() {
        let first = [1, 2, 3, 4, 5, 60]
        let list = GameBatch(" 60  05 4 3 2 01\r\n \t\r\n07-08-09-10-11-12\n20 - 19 18–17\t16-15 14\n", taken: [])
        precondition(list.error == nil)
        precondition(list.games == [first, Array(7...12), Array(14...20)])
        let empty = GameBatch(" \n\t", taken: [])
        precondition(empty.games.isEmpty && empty.error == nil)

        let maxSize = (1...20).map(String.init).joined(separator: "-")
        precondition(GameBatch(maxSize, taken: []).games == [Array(1...20)])
        for invalid in ["1 2 3 4 5", maxSize + "-21", "0 1 2 3 4 5", "1 2 3 4 5 61",
                        "-1 2 3 4 5 6", "1 2 3 4 5 05", "1 2 3 4 5 6 x", "1 2 3 4 5 +6",
                        "60 05 04 03 02 01", "12-11-10-09-08-07"] {
            let batch = GameBatch("7 8 9 10 11 12\n\n" + invalid, taken: [first])
            precondition(batch.games.isEmpty && batch.error?.hasPrefix("Linha 3 ") == true, invalid)
        }
    }
}
