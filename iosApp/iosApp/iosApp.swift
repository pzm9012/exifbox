import SwiftUI
import ComposeApp

@main
struct PhotoExifEditorApp: App {
    var body: some Scene {
        WindowGroup {
            ContentView()
                .onOpenURL { url in
                    IosSharedImportBridge.shared.handleIncomingUrl(urlString: url.absoluteString)
                }
        }
    }
}
