import SwiftUI

struct BatchView: View {
    var taken: [[Int]]
    var save: ([[Int]]) -> Void

    @Environment(\.dismiss) private var dismiss
    @State private var text = ""
    @FocusState private var typing: Bool

    var body: some View {
        let batch = GameBatch(text, taken: taken)
        NavigationStack {
            VStack(alignment: .leading, spacing: 14) {
                Text("Cole um jogo por linha. Separe os números com espaços ou hífens.")
                    .foregroundStyle(.secondary)
                TextEditor(text: $text)
                    .font(.body.monospaced())
                    .foregroundStyle(Color.pen)
                    .keyboardType(.numbersAndPunctuation)
                    .autocorrectionDisabled()
                    .scrollDismissesKeyboard(.interactively)
                    .scrollContentBackground(.hidden)
                    .focused($typing)
                    .accessibilityLabel("Jogos, um por linha")
                    .overlay(alignment: .topLeading) {
                        if text.isEmpty {
                            Text("01 12 23 34 45 56\n05-14-22-38-41-60")
                                .font(.body.monospaced()).foregroundStyle(Color.muted)
                                .padding(.horizontal, 5).padding(.vertical, 8)
                                .allowsHitTesting(false).accessibilityHidden(true)
                        }
                    }
                    .padding(10)
                    .background(Color.field)
                    .padding(7)
                    .background(Color.paper, in: .rect(cornerRadius: 6))
                if let error = batch.error {
                    Label(error, systemImage: "exclamationmark.circle")
                        .font(.subheadline).foregroundStyle(Color.ring)
                        .fixedSize(horizontal: false, vertical: true)
                }
                Button {
                    Feel.key()
                    dismiss()
                    save(batch.games)
                } label: {
                    Text(batch.games.isEmpty ? "Guardar jogos" : "Guardar \(Words.count(batch.games.count, "jogo", "jogos"))")
                        .fontWeight(.semibold).frame(maxWidth: .infinity)
                        .foregroundStyle(batch.games.isEmpty ? Color.muted : Color(Ink.onGo))
                }
                .buttonStyle(.glassProminent).controlSize(.extraLarge).tint(Color.go)
                .disabled(batch.games.isEmpty)
            }
            .padding()
            .background(Color.desk)
            .navigationTitle("Vários jogos")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancelar") { dismiss() }
                }
            }
            .onAppear { typing = true }
        }
    }
}
