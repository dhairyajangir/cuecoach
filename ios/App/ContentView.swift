import SwiftUI

struct ContentView: View {
    @State private var model = TableModel()

    var body: some View {
        VStack(spacing: 4) {
            HStack {
                Text(model.summary)
                    .font(.subheadline)
                    .lineLimit(2)
                    .frame(maxWidth: .infinity, alignment: .leading)
                Button("Next shot") { model.nextShot() }
                Button("Add ball") { model.addBall() }
                Button("Reset") { model.reset() }
            }
            .buttonStyle(.bordered)
            TableView(model: model)
        }
        .padding(.top, 8)
        .foregroundStyle(.white)
        .tint(.white)
        .background(Color(red: 24 / 255, green: 32 / 255, blue: 52 / 255).ignoresSafeArea())
        .statusBarHidden()
    }
}
