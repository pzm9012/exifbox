import UIKit
import UniformTypeIdentifiers

/// 极简 Swift Share Extension：严禁在扩展进程内启动 Compose/Skiko 引擎。
/// 仅将分享进来的图片拷贝到 App Group 共享目录，再通过 URL Scheme 拉起主 App 进行编辑。
final class ShareViewController: UIViewController {

    private let appGroupId = "group.com.fmyron.exifbox"
    private let hostUrlScheme = "exifbox://import"
    private let syncQueue = DispatchQueue(label: "com.fmyron.exifbox.share.sync")

    override func viewDidAppear(_ animated: Bool) {
        super.viewDidAppear(animated)
        importSharedImagesAndOpenHostApp()
    }

    private func importSharedImagesAndOpenHostApp() {
        guard let extensionItems = extensionContext?.inputItems as? [NSExtensionItem],
              let containerURL = FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: appGroupId) else {
            extensionContext?.completeRequest(returningItems: nil)
            return
        }

        let importDir = containerURL.appendingPathComponent("SharedImports", isDirectory: true)
        try? FileManager.default.createDirectory(at: importDir, withIntermediateDirectories: true)

        let group = DispatchGroup()
        var copiedFileNames: [String] = []

        for item in extensionItems {
            for provider in item.attachments ?? [] where provider.hasItemConformingToTypeIdentifier(UTType.image.identifier) {
                group.enter()
                provider.loadFileRepresentation(forTypeIdentifier: UTType.image.identifier) { url, _ in
                    defer { group.leave() }
                    guard let sourceURL = url else { return }
                    let targetName = "\(UUID().uuidString)_\(sourceURL.lastPathComponent)"
                    let targetURL = importDir.appendingPathComponent(targetName)
                    if (try? FileManager.default.copyItem(at: sourceURL, to: targetURL)) != nil {
                        self.syncQueue.sync {
                            copiedFileNames.append(targetName)
                        }
                    }
                }
            }
        }

        group.notify(queue: .main) {
            let files = self.syncQueue.sync { copiedFileNames }
            if !files.isEmpty,
               let encoded = files.joined(separator: ",").addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed),
               let url = URL(string: "\(self.hostUrlScheme)?files=\(encoded)") {
                self.openHostApp(url: url) {
                    self.extensionContext?.completeRequest(returningItems: nil)
                }
            } else {
                self.extensionContext?.completeRequest(returningItems: nil)
            }
        }
    }

    private func openHostApp(url: URL, completion: @escaping () -> Void) {
        var responder: UIResponder? = self
        while let current = responder {
            if let application = current as? UIApplication {
                application.open(url, options: [:]) { _ in
                    completion()
                }
                return
            }
            responder = current.next
        }
        completion()
    }
}
