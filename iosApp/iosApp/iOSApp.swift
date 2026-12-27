import SwiftUI
import ComposeApp

@main
struct iOSApp: App {
    init() {
        MainViewControllerKt.startIosApp()
    }

    var body: some Scene {
        WindowGroup {
            // Universal links and links with the app's own scheme, also the one that started the app.
            ContentView().onOpenURL { url in
                MainViewControllerKt.openIosLink(link: url.absoluteString)
            }
        }
    }
}
