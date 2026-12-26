import SwiftUI

@main
struct iOSApp: App {
    init() {
        MainViewControllerKt.startIosApp()
    }

    var body: some Scene {
        WindowGroup {
            ContentView()
        }
    }
}
