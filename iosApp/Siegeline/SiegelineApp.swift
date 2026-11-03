import SwiftUI
import SiegelineCore

/** Siegeline on the iPhone: one full-screen view running the shared Kotlin game. */
@main
struct SiegelineApp: App {
    var body: some Scene {
        WindowGroup {
            GameView()
                .ignoresSafeArea()
                .statusBarHidden(true)
                .hideHomeIndicator()
        }
    }
}

extension View {
    /** Keeps the home bar out of the way while playing (iOS 16 and later). */
    @ViewBuilder func hideHomeIndicator() -> some View {
        if #available(iOS 16.0, *) { self.persistentSystemOverlays(.hidden) } else { self }
    }
}

/** The Kotlin game's view controller (iosHost's MainViewController), in SwiftUI. */
struct GameView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainKt.MainViewController()
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}
