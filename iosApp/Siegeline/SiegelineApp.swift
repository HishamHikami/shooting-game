import SwiftUI
import Siegeline

/** Siegeline on the iPhone: one full-screen view running the shared Kotlin game. */
@main
struct SiegelineApp: App {
    var body: some Scene {
        WindowGroup {
            GameView()
                .ignoresSafeArea()
                .statusBarHidden(true)
                .persistentSystemOverlays(.hidden)
        }
    }
}

/** The Kotlin game's view controller (iosHost's MainViewController), in SwiftUI. */
struct GameView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainKt.MainViewController()
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}
