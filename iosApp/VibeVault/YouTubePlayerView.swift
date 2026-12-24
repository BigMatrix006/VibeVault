import SwiftUI
import WebKit

struct YouTubePlayerView: UIViewRepresentable {
    let videoId: String
    let isPlaying: Bool
    var seekGeneration: Int = 0
    var seekPositionMs: Int64 = 0
    var onReady: () -> Void
    var onEnded: () -> Void
    var onError: (String) -> Void

    func makeCoordinator() -> Coordinator {
        Coordinator(onReady: onReady, onEnded: onEnded, onError: onError)
    }

    func makeUIView(context: Context) -> WKWebView {
        let config = WKWebViewConfiguration()
        config.allowsInlineMediaPlayback = true
        config.mediaTypesRequiringUserActionForPlayback = []
        config.userContentController.add(context.coordinator, name: "vibe")
        let webView = WKWebView(frame: .zero, configuration: config)
        webView.isOpaque = false
        webView.backgroundColor = .black
        webView.scrollView.isScrollEnabled = false
        webView.navigationDelegate = context.coordinator
        context.coordinator.webView = webView
        context.coordinator.load(videoId: videoId, playing: isPlaying)
        context.coordinator.seekGeneration = seekGeneration
        return webView
    }

    func updateUIView(_ webView: WKWebView, context: Context) {
        context.coordinator.onReady = onReady
        context.coordinator.onEnded = onEnded
        context.coordinator.onError = onError
        if context.coordinator.videoId != videoId {
            context.coordinator.load(videoId: videoId, playing: isPlaying)
        } else if context.coordinator.isPlaying != isPlaying {
            context.coordinator.setPlaying(isPlaying)
        }
        if context.coordinator.seekGeneration != seekGeneration {
            context.coordinator.seekGeneration = seekGeneration
            context.coordinator.seekTo(positionMs: seekPositionMs)
        }
    }

    static func dismantleUIView(_ webView: WKWebView, coordinator: Coordinator) {
        webView.configuration.userContentController.removeScriptMessageHandler(forName: "vibe")
        webView.navigationDelegate = nil
        coordinator.webView = nil
    }

    final class Coordinator: NSObject, WKNavigationDelegate, WKScriptMessageHandler {
        var onReady: () -> Void
        var onEnded: () -> Void
        var onError: (String) -> Void
        weak var webView: WKWebView?
        var videoId: String = ""
        var isPlaying: Bool = false
        var seekGeneration: Int = 0
        var pendingSeekMs: Int64?
        var isReady: Bool = false

        init(onReady: @escaping () -> Void, onEnded: @escaping () -> Void, onError: @escaping (String) -> Void) {
            self.onReady = onReady
            self.onEnded = onEnded
            self.onError = onError
        }

        func load(videoId: String, playing: Bool) {
            guard videoId.range(of: "^[A-Za-z0-9_-]{11}$", options: .regularExpression) != nil else {
                onError("Invalid YouTube video ID.")
                return
            }
            self.videoId = videoId
            self.isPlaying = playing
            self.isReady = false
            self.pendingSeekMs = nil
            let html = """
            <!DOCTYPE html>
            <html>
            <head>
            <meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=1">
            <style>
              html, body { margin: 0; padding: 0; background: #000; height: 100%; overflow: hidden; }
              iframe { position: absolute; inset: 0; width: 100%; height: 100%; border: 0; }
            </style>
            </head>
            <body>
            <iframe
              id="player"
              src="https://www.youtube.com/embed/\(videoId)?playsinline=1&rel=0&modestbranding=1&enablejsapi=1&autoplay=\(playing ? 1 : 0)"
              allow="accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture"
              allowfullscreen>
            </iframe>
            <script>
              function post(msg) { window.webkit.messageHandlers.vibe.postMessage(msg); }
              window.addEventListener('message', function(event) {
                try {
                  var data = typeof event.data === 'string' ? JSON.parse(event.data) : event.data;
                  if (!data) { return; }
                  if (data.event === 'onReady') { post('ready'); }
                  if (data.event === 'onStateChange') {
                    if (data.info === 0) { post('ended'); }
                    if (data.info === 1) { post('playing'); }
                    if (data.info === 2) { post('paused'); }
                    if (data.info === 3) { post('buffering'); }
                  }
                  if (data.event === 'onError') { post('error:' + data.info); }
                } catch (e) {}
              });
              document.getElementById('player').addEventListener('load', function() {
                post('ready');
              });
            </script>
            </body>
            </html>
            """
            webView?.loadHTMLString(html, baseURL: URL(string: "https://www.youtube.com"))
        }

        func setPlaying(_ playing: Bool) {
            isPlaying = playing
            let command = playing ? "playVideo" : "pauseVideo"
            let js = """
            (function() {
              var frame = document.getElementById('player');
              if (!frame || !frame.contentWindow) { return; }
              frame.contentWindow.postMessage(JSON.stringify({event:'command', func:'\(command)', args:[]}), 'https://www.youtube.com');
            })();
            """
            webView?.evaluateJavaScript(js, completionHandler: nil)
        }

        func seekTo(positionMs: Int64) {
            pendingSeekMs = max(positionMs, 0)
            guard isReady else { return }
            applyPendingSeek()
        }

        private func applyPendingSeek() {
            guard let positionMs = pendingSeekMs else { return }
            pendingSeekMs = nil
            let seconds = Double(positionMs) / 1000.0
            let js = """
            (function() {
              var frame = document.getElementById('player');
              if (!frame || !frame.contentWindow) { return; }
              frame.contentWindow.postMessage(JSON.stringify({event:'command', func:'seekTo', args:[\(seconds), true]}), 'https://www.youtube.com');
            })();
            """
            webView?.evaluateJavaScript(js, completionHandler: nil)
        }

        func userContentController(_ userContentController: WKUserContentController, didReceive message: WKScriptMessage) {
            guard let body = message.body as? String else { return }
            DispatchQueue.main.async {
                switch body {
                case "ready":
                    self.isReady = true
                    self.applyPendingSeek()
                    self.onReady()
                case "ended":
                    self.onEnded()
                case "playing", "paused", "buffering":
                    break
                default:
                    if body.hasPrefix("error:") {
                        self.onError("YouTube player error \(body.dropFirst(6)).")
                    }
                }
            }
        }

        func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) {
            onError(error.localizedDescription)
        }
    }
}
