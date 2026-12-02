import UIKit
import Security
import CryptoKit

typealias Object = [String: Any]
let home = "https://herstore.pages.dev"
let appVersion = "2.1.0"

enum Vault {
    static func read(_ key: String) -> Object {
        let query: Object = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: "xyz.dlz10.herstore.v2",
            kSecAttrAccount as String: key,
            kSecReturnData as String: true
        ]
        var item: CFTypeRef?
        guard SecItemCopyMatching(query as CFDictionary, &item) == errSecSuccess,
              let data = item as? Data,
              let value = try? JSONSerialization.jsonObject(with: data) as? Object else { return [:] }
        return value
    }

    static func write(_ key: String, _ value: Object) throws {
        let query: Object = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: "xyz.dlz10.herstore.v2",
            kSecAttrAccount as String: key
        ]
        let data = try JSONSerialization.data(withJSONObject: value)
        let attrs: Object = [
            kSecValueData as String: data,
            kSecAttrAccessible as String: kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        ]
        let updated = SecItemUpdate(query as CFDictionary, attrs as CFDictionary)
        if updated == errSecItemNotFound {
            var insert = query
            attrs.forEach { insert[$0.key] = $0.value }
            guard SecItemAdd(insert as CFDictionary, nil) == errSecSuccess else {
                throw APIError("Не удалось сохранить защищённый сеанс")
            }
        } else if updated != errSecSuccess {
            throw APIError("Не удалось обновить защищённый сеанс")
        }
    }

    static func remove(_ key: String) {
        SecItemDelete([
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: "xyz.dlz10.herstore.v2",
            kSecAttrAccount as String: key
        ] as CFDictionary)
    }
}

struct APIError: LocalizedError {
    let message: String
    var status = 0
    init(_ message: String, _ status: Int = 0) {
        self.message = message
        self.status = status
    }
    var errorDescription: String? { message }
}

actor API {
    static let shared = API()
    private var session = Vault.read("session")
    private var refreshTask: Task<Object, Error>?

    func user() -> Object { session["user"] as? Object ?? [:] }
    func sessionID() -> String { session["sessionId"] as? String ?? "" }
    func loggedIn() -> Bool { (session["accessToken"] as? String ?? "").hasPrefix("HS1.") }

    func save(_ value: Object) throws {
        try Vault.write("session", value)
        session = value
    }

    func updateUser(_ user: Object) throws {
        guard loggedIn() else { return }
        var next = session
        next["user"] = user
        try save(next)
    }

    func clear() {
        session = [:]
        Vault.remove("session")
        Vault.remove("flow")
    }

    private func request(_ path: String, _ body: Object?, token: String?) async throws -> Object {
        guard path.hasPrefix("/api/"), let url = URL(string: home + path) else {
            throw APIError("Некорректный адрес")
        }
        var request = URLRequest(url: url, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: 25)
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        if let token = token { request.setValue("Bearer " + token, forHTTPHeaderField: "Authorization") }
        if let body = body {
            request.httpMethod = "POST"
            request.httpBody = try JSONSerialization.data(withJSONObject: body)
            request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        }
        let (data, response) = try await URLSession.shared.data(for: request)
        guard data.count < 3_500_000,
              let http = response as? HTTPURLResponse,
              let value = try JSONSerialization.jsonObject(with: data) as? Object else {
            throw APIError("Некорректный ответ сервера")
        }
        guard http.statusCode < 400, value["ok"] as? Bool == true else {
            throw APIError(value["error"] as? String ?? "Ошибка запроса", http.statusCode)
        }
        return value
    }

    private func refresh() async throws {
        let token = session["refreshToken"] as? String ?? ""
        guard !token.isEmpty else { throw APIError("Войдите через браузер", 401) }
        if let running = refreshTask { _ = try await running.value; return }
        let current = session
        let task = Task { () throws -> Object in
            let result = try await self.request("/api/app-auth", ["action": "refresh", "refreshToken": token], token: nil)
            var next = current
            for key in ["accessToken", "refreshToken", "expiresAt"] { next[key] = result[key] }
            try self.save(next)
            return result
        }
        refreshTask = task
        defer { refreshTask = nil }
        do { _ = try await task.value }
        catch {
            if (error as? APIError)?.status == 401 { clear() }
            throw error
        }
    }

    func call(_ path: String, _ body: Object? = nil, authenticated: Bool = true) async throws -> Object {
        if authenticated, (session["expiresAt"] as? Double ?? 0) < Date().timeIntervalSince1970 * 1000 + 30_000 {
            try await refresh()
        }
        do {
            return try await request(path, body, token: authenticated ? session["accessToken"] as? String : nil)
        } catch {
            if authenticated, (error as? APIError)?.status == 401 {
                try await refresh()
                return try await request(path, body, token: session["accessToken"] as? String)
            }
            throw error
        }
    }
}

actor ImgCache {
    static let shared = ImgCache()
    private let mem = NSCache<NSString, UIImage>()

    init() { mem.countLimit = 120 }

    func cached(_ key: String) -> UIImage? {
        mem.object(forKey: key as NSString)
    }

    func store(_ img: UIImage, for key: String) {
        mem.setObject(img, forKey: key as NSString)
    }

    func image(for raw: String) async -> UIImage? {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return nil }
        if let hit = mem.object(forKey: trimmed as NSString) { return hit }

        if trimmed.hasPrefix("data:image/") {
            if let comma = trimmed.firstIndex(of: ","),
               let data = Data(base64Encoded: String(trimmed[trimmed.index(after: comma)...])),
               let img = UIImage(data: data) {
                mem.setObject(img, forKey: trimmed as NSString)
                return img
            }
            return nil
        }

        let resolved: String
        if trimmed.hasPrefix("https://") { resolved = trimmed }
        else if trimmed.hasPrefix("/") { resolved = home + trimmed }
        else { resolved = home + "/" + trimmed }

        guard let url = URL(string: resolved), url.scheme == "https" else { return nil }
        let disk = diskPath(for: resolved)
        if let diskData = try? Data(contentsOf: disk), let img = UIImage(data: diskData) {
            mem.setObject(img, forKey: trimmed as NSString)
            return img
        }
        do {
            let (data, resp) = try await URLSession.shared.data(from: url)
            guard (resp as? HTTPURLResponse)?.statusCode == 200,
                  data.count < 6_000_000,
                  let img = UIImage(data: data) else { return nil }
            try? FileManager.default.createDirectory(at: disk.deletingLastPathComponent(), withIntermediateDirectories: true)
            try? data.write(to: disk)
            mem.setObject(img, forKey: trimmed as NSString)
            return img
        } catch {
            return nil
        }
    }

    private func diskPath(for key: String) -> URL {
        let hash = SHA256.hash(data: Data(key.utf8)).prefix(16).map { String(format: "%02x", $0) }.joined()
        return FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("herstore_img", isDirectory: true)
            .appendingPathComponent(hash)
    }
}

func randomSecret() throws -> String {
    var bytes = [UInt8](repeating: 0, count: 32)
    guard SecRandomCopyBytes(kSecRandomDefault, bytes.count, &bytes) == errSecSuccess else {
        throw APIError("Не удалось создать запрос входа")
    }
    return base64URL(Data(bytes))
}

func base64URL(_ data: Data) -> String {
    data.base64EncodedString()
        .replacingOccurrences(of: "+", with: "-")
        .replacingOccurrences(of: "/", with: "_")
        .replacingOccurrences(of: "=", with: "")
}

extension UIViewController {
    func showError(_ error: Error) {
        let alert = UIAlertController(title: "HerStore", message: error.localizedDescription, preferredStyle: .alert)
        alert.addAction(UIAlertAction(title: "Закрыть", style: .cancel))
        present(alert, animated: true)
    }

    func showToast(_ text: String) {
        let alert = UIAlertController(title: nil, message: text, preferredStyle: .alert)
        present(alert, animated: true)
        DispatchQueue.main.asyncAfter(deadline: .now() + 1.2) { [weak alert] in
            alert?.dismiss(animated: true)
        }
    }

    func web(_ address: String) {
        if let url = URL(string: address), ["https", "hermax", "hertok", "tg"].contains(url.scheme ?? "") {
            UIApplication.shared.open(url)
        }
    }

    func startBrowserLogin() {
        Task {
            do {
                let verifier = try randomSecret()
                let state = try randomSecret()
                let challenge = base64URL(Data(SHA256.hash(data: Data(verifier.utf8))))
                let result = try await API.shared.call("/api/app-auth", [
                    "action": "begin",
                    "challenge": challenge,
                    "state": state,
                    "device": "iPhone · " + UIDevice.current.model
                ], authenticated: false)
                guard let id = result["id"] as? String, let address = result["url"] as? String else {
                    throw APIError("Некорректный запрос входа")
                }
                try Vault.write("flow", ["id": id, "state": state, "verifier": verifier, "createdAt": Date().timeIntervalSince1970])
                web(address)
            } catch {
                showError(error)
            }
        }
    }
}
