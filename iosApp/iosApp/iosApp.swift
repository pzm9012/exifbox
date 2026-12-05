import SwiftUI
import ComposeApp

@main
struct ExifBoxApp: App {
    @Environment(\.scenePhase) private var scenePhase

    var body: some Scene {
        WindowGroup {
            ContentView()
                .onOpenURL { url in
                    IosSharedImportBridge.shared.handleIncomingUrl(urlString: url.absoluteString)
                }
                .onAppear {
                    // 分享扩展拉起主 App 失败、或用户上次没点进分享流程时，启动即补收队列
                    IosSharedImportBridge.shared.scanPendingImports()
                }
                .onChange(of: scenePhase) { phase in
                    if phase == .active {
                        IosSharedImportBridge.shared.scanPendingImports()
                    }
                }
        }
    }
}
