import UIKit
import WebKit
import Network

// UDP is only active while the app is in the foreground. A single session owns its peers.
final class DashReceiver {
    private var listener: NWListener?
    private var peers: [ObjectIdentifier: NWConnection] = [:]
    var onPacket: ((Data) -> Void)?
    var onError: ((String) -> Void)?

    func stop() {
        listener?.cancel()
        listener = nil
        peers.values.forEach { $0.cancel() }
        peers.removeAll()
    }
    func start(port: UInt16) {
        stop()
        guard let endpoint = NWEndpoint.Port(rawValue: port), port > 0 else { return }
        do {
            let socket = try NWListener(using: .udp, on: endpoint)
            listener = socket
            socket.stateUpdateHandler = { [weak self, weak socket] state in
                guard let self = self, let socket = socket, self.listener === socket else { return }
                switch state {
                case .ready: self.onError?("")
                case .failed(let error): self.onError?("UDP 监听失败 " + error.localizedDescription)
                case .waiting: self.onError?("等待局域网访问权限")
                default: break
                }
            }
            socket.newConnectionHandler = { [weak self, weak socket] connection in
                guard let self = self, let socket = socket, self.listener === socket,
                      self.peers.count < 12 else { connection.cancel(); return }
                let key = ObjectIdentifier(connection)
                self.peers[key] = connection
                connection.stateUpdateHandler = { [weak self] state in
                    switch state {
                    case .failed, .cancelled: self?.peers.removeValue(forKey: key)
                    default: break
                    }
                }
                connection.start(queue: .main)
                self.receive(connection)
            }
            socket.start(queue: .main)
        } catch { onError?("无法监听端口 " + String(port)) }
    }
    private func receive(_ connection: NWConnection) {
        connection.receiveMessage { [weak self, weak connection] data, _, _, error in
            guard let self = self, let connection = connection,
                  self.peers[ObjectIdentifier(connection)] != nil else { return }
            if let data = data, data.count == 331 || data.count == 311 || data.count == 324 {
                self.onPacket?(data)
            }
            if error == nil { self.receive(connection) } else { connection.cancel() }
        }
    }
    static func ipv4() -> String {
        var head: UnsafeMutablePointer<ifaddrs>?
        guard getifaddrs(&head) == 0 else { return "未找到 Wi-Fi" }
        defer { freeifaddrs(head) }
        var cursor = head
        while let ptr = cursor {
            cursor = ptr.pointee.ifa_next
            guard let address = ptr.pointee.ifa_addr, address.pointee.sa_family == UInt8(AF_INET),
                  String(cString: ptr.pointee.ifa_name).hasPrefix("en") else { continue }
            var host = [CChar](repeating: 0, count: Int(NI_MAXHOST))
            if getnameinfo(address, socklen_t(address.pointee.sa_len), &host, socklen_t(host.count), nil, 0, NI_NUMERICHOST) == 0 {
                return String(cString: host)
            }
        }
        return "未找到局域网 IPv4"
    }
}

final class Cockpit: UIViewController, WKUIDelegate, WKNavigationDelegate {
    private let receiver = DashReceiver()
    private let web = WKWebView(frame: .zero, configuration: WKWebViewConfiguration())
    private let directory = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("Pitwall", isDirectory: true)
    private var port: UInt16 = 5300
    private var ready = false
    private var full = false
    private var foreground = false
    private var pending: [String] = []
    private var busy = false
    override var prefersStatusBarHidden: Bool { full }
    override var prefersHomeIndicatorAutoHidden: Bool { full }
    override var preferredStatusBarStyle: UIStatusBarStyle { .lightContent }

    override func viewDidLoad() {
        super.viewDidLoad()
        try? FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        view.backgroundColor = UIColor(red: 0.035, green: 0.055, blue: 0.08, alpha: 1)
        web.isOpaque = false
        web.backgroundColor = .clear
        web.uiDelegate = self
        web.navigationDelegate = self
        web.scrollView.contentInsetAdjustmentBehavior = .never
        web.scrollView.isScrollEnabled = false
        web.scrollView.bounces = false
        view.addSubview(web)
        receiver.onPacket = { [weak self] data in
            guard let self = self, self.ready else { return }
            if self.pending.count >= 90 { self.pending.removeFirst() }
            self.pending.append(data.base64EncodedString())
            self.flush()
        }
        receiver.onError = { [weak self] text in
            guard let data = try? JSONEncoder().encode(text), let literal = String(data: data, encoding: .utf8) else { return }
            self?.web.evaluateJavaScript("window.Pit && Pit.networkError(\(literal))")
        }
        loadPage()
    }
    private func loadPage() {
        guard let file = Bundle.main.url(forResource: "index", withExtension: "html", subdirectory: "Web") else { return }
        web.loadFileURL(file, allowingReadAccessTo: file.deletingLastPathComponent())
    }
    override func viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        // Keep the complete web viewport inside UIKit's safe area, even when
        // WKWebView reports zero env(safe-area-inset-*) for bundled files.
        web.frame = view.safeAreaLayoutGuide.layoutFrame
        if ready { web.evaluateJavaScript("window.fitSafe && fitSafe()") }
    }
    func activate(_ on: Bool) {
        foreground = on
        UIApplication.shared.isIdleTimerDisabled = on
        if on && ready { receiver.start(port: port) }
        else { receiver.stop(); pending.removeAll() }
    }
    private func flush() {
        guard ready, !busy, !pending.isEmpty else { return }
        let packets = pending.joined(separator: "','")
        pending.removeAll(keepingCapacity: true)
        busy = true
        web.evaluateJavaScript("Pit.packets(['\(packets)'])") { [weak self] _, _ in
            self?.busy = false
            self?.flush()
        }
    }
    func webViewWebContentProcessDidTerminate(_ webView: WKWebView) {
        ready = false
        receiver.stop()
        pending.removeAll()
        busy = false
        loadPage()
    }
    func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
        ready = true
        webView.evaluateJavaScript("fitSafe()")
        if foreground { receiver.start(port: port) }
    }
    func webView(_ webView: WKWebView, decidePolicyFor action: WKNavigationAction, decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
        let url = action.request.url
        decisionHandler(url?.isFileURL == true && url?.lastPathComponent == "index.html" ? .allow : .cancel)
    }
    // WKUIDelegate supplies local, synchronous settings and on-demand lap reads. No remote frames.
    func webView(_ webView: WKWebView, runJavaScriptTextInputPanelWithPrompt prompt: String, defaultText: String?, initiatedByFrame frame: WKFrameInfo, completionHandler: @escaping (String?) -> Void) {
        guard frame.isMainFrame, frame.request.url?.isFileURL == true, prompt == "PitwallLocal",
              let data = defaultText?.data(using: .utf8),
              let args = try? JSONDecoder().decode([String].self, from: data), args.count == 3 else {
            completionHandler(nil); return
        }
        let op = args[0], key = args[1], value = args[2]
        var result: String?
        defer { completionHandler(result) }
        switch op {
        case "ip": result = DashReceiver.ipv4()
        case "port":
            if let p = UInt16(value), p > 0, p != port {
                port = p
                if ready && foreground { receiver.start(port: p) }
            }
        case "full":
            full = value == "1"
            setNeedsStatusBarAppearanceUpdate()
            setNeedsUpdateOfHomeIndicatorAutoHidden()
        case "export":
            guard let bytes = Data(base64Encoded: value) else { return }
            let file = FileManager.default.temporaryDirectory.appendingPathComponent("Pitwall.pitmaps")
            do { try bytes.write(to: file, options: .atomic) } catch { return }
            result = "1"
            DispatchQueue.main.async {
                let sheet = UIActivityViewController(activityItems: [file], applicationActivities: nil)
                sheet.popoverPresentationController?.sourceView = self.view
                sheet.popoverPresentationController?.sourceRect = CGRect(x: self.view.bounds.midX, y: self.view.bounds.midY, width: 1, height: 1)
                self.present(sheet, animated: true)
            }
        default:
            guard key.range(of: "^[a-zA-Z0-9_-]{1,64}$", options: .regularExpression) != nil else { return }
            let file = directory.appendingPathComponent(key + ".json")
            do {
                switch op {
                case "get": result = try String(contentsOf: file, encoding: .utf8)
                case "put": try value.write(to: file, atomically: true, encoding: .utf8); result = "1"
                case "remove": try FileManager.default.removeItem(at: file); result = "1"
                default: break
                }
            } catch { result = nil }
        }
    }
}

@main
final class AppDelegate: UIResponder, UIApplicationDelegate {
    var window: UIWindow?
    private let root = Cockpit()
    func application(_ application: UIApplication, didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]?) -> Bool {
        let window = UIWindow(frame: UIScreen.main.bounds)
        window.rootViewController = root
        self.window = window
        window.makeKeyAndVisible()
        return true
    }
    func applicationDidBecomeActive(_ application: UIApplication) { root.activate(true) }
    func applicationWillResignActive(_ application: UIApplication) { root.activate(false) }
}
