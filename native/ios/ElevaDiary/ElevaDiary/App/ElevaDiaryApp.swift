import ElevaCore
import SwiftUI

@main
struct ElevaDiaryApp: App {
    @State private var app = AppModel.launch()

    var body: some Scene {
        WindowGroup {
            RootView().environment(app)
        }
    }
}
