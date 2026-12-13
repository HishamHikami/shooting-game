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
        GameHostController()
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}

/** Holds the Kotlin game, filling the screen, and tells it where the fold is on a half-open iPhone Duo. */
final class GameHostController: UIViewController {
    override func loadView() {
        view = FoldWatchingView()
    }

    override func viewDidLoad() {
        super.viewDidLoad()
        let game = MainKt.MainViewController()
        addChild(game)
        game.view.frame = view.bounds
        game.view.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        view.addSubview(game.view)
        game.didMove(toParent: self)
    }

    override var prefersStatusBarHidden: Bool { true }
    override var prefersHomeIndicatorAutoHidden: Bool { true }
}

/**
 * The game's backdrop view: reads the fold (a "division" reserved region, iOS 27.1) and passes its frame,
 * in this view's points (the same as the game's), to the Kotlin side. UIKit runs updateConstraints again
 * whenever the regions read there change, as the phone opens and closes.
 */
final class FoldWatchingView: UIView {
    override class var requiresConstraintBasedLayout: Bool { true }

    override func updateConstraints() {
        reportFold()
        super.updateConstraints()
    }

    override func layoutSubviews() {
        super.layoutSubviews()
        reportFold()
    }

    private func reportFold() {
        if #available(iOS 27.1, *) {
            if let f = reservedRegions(kind: .division).first?.frame, !f.isEmpty {
                MainKt.setFold(x: Double(f.minX), y: Double(f.minY), width: Double(f.width), height: Double(f.height))
                return
            }
        }
        MainKt.clearFold()
    }
}
