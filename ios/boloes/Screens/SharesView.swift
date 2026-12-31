import SwiftUI

struct SharesView: View {
    let pool: Bolao
    @Environment(Store.self) private var store
    @Environment(\.dismiss) private var dismiss
    @State private var mine: String
    @State private var total: String
    @State private var prize: String

    init(pool: Bolao, payout: Payout?) {
        self.pool = pool
        _mine = State(initialValue: pool.myShares.map(String.init) ?? "")
        _total = State(initialValue: pool.totalShares.map(String.init) ?? "")
        let cents = payout?.manual[pool.id.uuidString]
        _prize = State(initialValue: cents.map { "\($0 / 100),\(Words.two($0 % 100))" } ?? "")
    }

    private var owned: Int? { Bolao.shareCount(mine) }
    private var all: Int? { Bolao.shareCount(total) }
    private var manual: Int? { Payout.readMoney(prize) }
    private var error: String? {
        if mine.isEmpty && total.isEmpty && prize.isEmpty { return nil }
        guard let owned else { return "Informe quantas cotas você tem." }
        guard let all else { return "Informe o total de cotas do bolão." }
        if owned > all { return "Suas cotas não podem ultrapassar o total." }
        if !prize.isEmpty && manual == nil { return "Use um valor como 1.250,50." }
        return nil
    }

    var body: some View {
        let payout = store.payout
        let automatic = payout?.automatic(pool)
        NavigationStack {
            Form {
                Section {
                    amount("Minhas cotas", "2", $mine)
                    amount("Total de cotas", "10", $total)
                    if let owned, let all, let percent = Words.participation(owned, all) {
                        LabeledContent("Participação", value: "\(owned) de \(all) · \(percent)")
                    }
                } header: {
                    Text(pool.name.isEmpty ? "Bolão" : pool.name)
                } footer: {
                    if let error { Text(error).foregroundStyle(Color.ring) }
                }
                Section {
                    if let payout, let contest = payout.contest, let date = payout.date {
                        Text(verbatim: "Concurso \(contest) · \(date)").font(.subheadline).foregroundStyle(.secondary)
                    } else if let draw = store.draw {
                        Text(draw.map(Words.two).joined(separator: "  ")).font(.subheadline)
                    }
                    if let automatic {
                        LabeledContent("Total pela Caixa", value: Payout.money(automatic))
                    } else if let draw = store.draw, pool.bestHits(draw) >= 4, prize.isEmpty {
                        Text("Rateio indisponível. Informe o prêmio do bolão.").font(.subheadline)
                    }
                    amount(automatic == nil ? "Prêmio total (R$)" : "Outro valor (R$)", "Opcional", $prize, decimal: true)
                    if !prize.isEmpty && automatic != nil {
                        Button("Usar valor da Caixa") { prize = "" }
                    }
                    if let cents = prize.isEmpty ? automatic : manual,
                       let result = Payout.part(cents, mine: owned, total: all) {
                        VStack(alignment: .leading, spacing: 4) {
                            Text("Minha parte estimada").font(.subheadline)
                            Text(Payout.money(result)).font(.title2.bold()).foregroundStyle(Color.go)
                        }
                    }
                } header: {
                    Text(store.draw == nil ? "Simular prêmio" : "Prêmio do bolão")
                } footer: {
                    Text(store.draw == nil
                         ? "Informe o prêmio de todos os jogos juntos. A simulação não será salva."
                         : "O cálculo considera os jogos cadastrados. Um valor informado substitui o automático só para estas dezenas. Confira o concurso e o valor no bilhete.")
                }
                Button("Limpar cotas e valor informado", role: .destructive) {
                    mine = ""; total = ""; prize = ""
                }
            }
            .scrollDismissesKeyboard(.interactively)
            .navigationTitle("Minhas cotas")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancelar") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Guardar") {
                        store.saveShares(pool.id, mine: owned, total: all, manual: manual)
                        Feel.key()
                        dismiss()
                    }.disabled(error != nil)
                }
            }
        }
        .task {
            guard let draw = store.draw, pool.bestHits(draw) >= 4, automatic == nil,
                  let latest = try? await LatestDraw.fetch(), latest.numbers == draw,
                  !Task.isCancelled, store.draw == draw else { return }
            store.record(draw, latest: latest.payout)
        }
    }

    private func amount(_ label: String, _ hint: String, _ value: Binding<String>, decimal: Bool = false) -> some View {
        HStack {
            Text(label).fixedSize(horizontal: true, vertical: false)
            TextField(hint, text: value).keyboardType(decimal ? .decimalPad : .numberPad)
                .multilineTextAlignment(.trailing).monospacedDigit().accessibilityLabel(label)
        }
    }
}
