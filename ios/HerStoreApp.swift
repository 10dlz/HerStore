import UIKit
import WebKit

@main
class AppDelegate: UIResponder, UIApplicationDelegate, WKNavigationDelegate {
    var window: UIWindow?
    private var webView: WKWebView!
    private let homeURL = URL(string: "https://herstore.pages.dev")!

    func application(
        _ application: UIApplication,
        didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]?
    ) -> Bool {
        let win = UIWindow(frame: UIScreen.main.bounds)
        let vc = UIViewController()
        let bg = UIColor(red: 19/255, green: 17/255, blue: 24/255, alpha: 1)
        vc.view.backgroundColor = bg

        let cfg = WKWebViewConfiguration()
        cfg.allowsInlineMediaPlayback = true
        cfg.websiteDataStore = .default()

        let wv = WKWebView(frame: vc.view.bounds, configuration: cfg)
        wv.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        wv.isOpaque = false
        wv.backgroundColor = bg
        wv.scrollView.backgroundColor = bg
        wv.allowsBackForwardNavigationGestures = true
        wv.navigationDelegate = self
        wv.load(URLRequest(url: homeURL))

        vc.view.addSubview(wv)
        self.webView = wv

        win.rootViewController = vc
        win.makeKeyAndVisible()
        self.window = win
        return true
    }

    func webView(
        _ webView: WKWebView,
        decidePolicyFor navigationAction: WKNavigationAction,
        decisionHandler: @escaping (WKNavigationActionPolicy) -> Void
    ) {
        if let url = navigationAction.request.url, let host = url.host?.lowercased() {
            if host.hasSuffix("herstore.pages.dev")
                || host.contains("accounts.google.")
                || host.contains("firebaseapp.com")
                || host.contains("telegram.org") {
                decisionHandler(.allow)
                return
            }
            if navigationAction.navigationType == .linkActivated {
                UIApplication.shared.open(url, options: [:], completionHandler: nil)
                decisionHandler(.cancel)
                return
            }
        }
        decisionHandler(.allow)
    }
}
