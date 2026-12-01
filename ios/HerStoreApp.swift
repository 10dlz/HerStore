import UIKit
import Security
import CryptoKit
import PhotosUI

typealias Object = [String: Any]
let home = "https://herstore.pages.dev"

enum Vault {
    static func read(_ key: String) -> Object {
        let query: Object = [kSecClass as String: kSecClassGenericPassword, kSecAttrService as String: "xyz.dlz10.herstore.v2", kSecAttrAccount as String: key, kSecReturnData as String: true]
        var item: CFTypeRef?
        guard SecItemCopyMatching(query as CFDictionary, &item) == errSecSuccess, let data = item as? Data,
              let value = try? JSONSerialization.jsonObject(with: data) as? Object else { return [:] }
        return value
    }
    static func write(_ key: String, _ value: Object) throws {
        let query: Object = [kSecClass as String: kSecClassGenericPassword, kSecAttrService as String: "xyz.dlz10.herstore.v2", kSecAttrAccount as String: key]
        let data = try JSONSerialization.data(withJSONObject: value)
        let attributes: Object = [kSecValueData as String: data, kSecAttrAccessible as String: kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly]
        let updated = SecItemUpdate(query as CFDictionary, attributes as CFDictionary)
        if updated == errSecItemNotFound {
            var insert = query; attributes.forEach { insert[$0.key] = $0.value }
            guard SecItemAdd(insert as CFDictionary, nil) == errSecSuccess else { throw APIError("Не удалось сохранить защищённый сеанс") }
        } else if updated != errSecSuccess { throw APIError("Не удалось обновить защищённый сеанс") }
    }
    static func remove(_ key: String) {
        SecItemDelete([kSecClass as String: kSecClassGenericPassword, kSecAttrService as String: "xyz.dlz10.herstore.v2", kSecAttrAccount as String: key] as CFDictionary)
    }
}
struct APIError: LocalizedError {
    let message: String; var status = 0
    init(_ message: String, _ status: Int = 0) { self.message = message; self.status = status }
    var errorDescription: String? { message }
}
actor API {
    static let shared = API()
    private var session = Vault.read("session")
    private var refreshTask: Task<Object, Error>?
    func user() -> Object { session["user"] as? Object ?? [:] }
    func sessionID() -> String { session["sessionId"] as? String ?? "" }
    func loggedIn() -> Bool { (session["accessToken"] as? String ?? "").hasPrefix("HS1.") }
    func save(_ value: Object) throws { try Vault.write("session", value); session = value }
    func clear() { session = [:]; Vault.remove("session"); Vault.remove("flow") }
    private func request(_ path: String, _ body: Object?, token: String?) async throws -> Object {
        guard path.hasPrefix("/api/"), let url = URL(string: home + path) else { throw APIError("Некорректный адрес") }
        var request = URLRequest(url: url, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: 25)
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        if let token = token { request.setValue("Bearer " + token, forHTTPHeaderField: "Authorization") }
        if let body = body { request.httpMethod = "POST"; request.httpBody = try JSONSerialization.data(withJSONObject: body); request.setValue("application/json", forHTTPHeaderField: "Content-Type") }
        let (data, response) = try await URLSession.shared.data(for: request)
        guard data.count < 2_500_000, let http = response as? HTTPURLResponse,
              let value = try JSONSerialization.jsonObject(with: data) as? Object else { throw APIError("Некорректный ответ сервера") }
        guard http.statusCode < 400, value["ok"] as? Bool == true else { throw APIError(value["error"] as? String ?? "Ошибка запроса", http.statusCode) }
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
        do {
            _ = try await task.value
        } catch { if (error as? APIError)?.status == 401 { clear() }; throw error }
    }
    func call(_ path: String, _ body: Object? = nil, authenticated: Bool = true) async throws -> Object {
        if authenticated, (session["expiresAt"] as? Double ?? 0) < Date().timeIntervalSince1970 * 1000 + 30_000 { try await refresh() }
        do { return try await request(path, body, token: authenticated ? session["accessToken"] as? String : nil) }
        catch { if authenticated, (error as? APIError)?.status == 401 { try await refresh(); return try await request(path, body, token: session["accessToken"] as? String) }; throw error }
    }
}
func randomSecret() throws -> String {
    var bytes = [UInt8](repeating: 0, count: 32)
    guard SecRandomCopyBytes(kSecRandomDefault, bytes.count, &bytes) == errSecSuccess else { throw APIError("Не удалось создать запрос входа") }
    return base64URL(Data(bytes))
}
func base64URL(_ data: Data) -> String { data.base64EncodedString().replacingOccurrences(of: "+", with: "-").replacingOccurrences(of: "/", with: "_").replacingOccurrences(of: "=", with: "") }
func label(_ text: String, size: CGFloat = 16, bold: Bool = false) -> UILabel {
    let view = UILabel(); view.text = text; view.numberOfLines = 0; view.font = bold ? .boldSystemFont(ofSize: size) : .systemFont(ofSize: size); view.adjustsFontForContentSizeCategory = true; return view
}
func action(_ title: String, symbol: String? = nil, handler: @escaping () -> Void) -> UIButton {
    let button = UIButton(type: .system); var config = UIButton.Configuration.tinted(); config.title = title; config.cornerStyle = .large
    if let symbol = symbol { config.image = UIImage(systemName: symbol); config.imagePadding = 8 }
    button.configuration = config; button.addAction(UIAction { _ in handler() }, for: .touchUpInside); return button
}
extension UIViewController {
    func showError(_ error: Error) {
        let alert = UIAlertController(title: "HerStore", message: error.localizedDescription, preferredStyle: .alert); alert.addAction(UIAlertAction(title: "Закрыть", style: .cancel)); present(alert, animated: true)
    }
    func web(_ address: String) { if let url = URL(string: address), url.scheme == "https" { UIApplication.shared.open(url) } }
}

@main
class AppDelegate: UIResponder, UIApplicationDelegate {
    var window: UIWindow?
    func application(_ application: UIApplication, didFinishLaunchingWithOptions options: [UIApplication.LaunchOptionsKey: Any]?) -> Bool {
        let window = UIWindow(frame: UIScreen.main.bounds); window.tintColor = UIColor(red: 0.48, green: 0.34, blue: 0.67, alpha: 1); window.overrideUserInterfaceStyle = [UIUserInterfaceStyle.unspecified, .light, .dark][min(2,max(0,UserDefaults.standard.integer(forKey: "theme")))]; window.rootViewController = UINavigationController(rootViewController: WelcomeView()); window.makeKeyAndVisible(); self.window = window
        Task { if await API.shared.loggedIn() { do { _ = try await API.shared.call("/api/store"); self.showStore() } catch { if (error as? APIError)?.status != 401 { self.showStore() } } } }
        if let url = options?[.url] as? URL { finish(url) }
        return true
    }
    func showStore() { window?.rootViewController = StoreTabs() }
    func showLogin() { window?.rootViewController = UINavigationController(rootViewController: WelcomeView()) }
    func application(_ application: UIApplication, open url: URL, options: [UIApplication.OpenURLOptionsKey: Any] = [:]) -> Bool { finish(url); return true }
    private func finish(_ url: URL) {
        guard url.scheme == "herstore", url.host == "auth", let query = URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems else { return }
        let values = Dictionary(query.map { ($0.name, $0.value ?? "") }, uniquingKeysWith: { first, _ in first })
        let flow = Vault.read("flow")
        guard let id = values["id"], let code = values["code"], let state = values["state"], id == flow["id"] as? String, state == flow["state"] as? String,
              Date().timeIntervalSince1970 - (flow["createdAt"] as? Double ?? 0) < 360 else { window?.rootViewController?.showError(APIError("Запрос входа не совпал. Начните заново.")); return }
        Task {
            do { let result = try await API.shared.call("/api/app-auth", ["action": "exchange", "id": id, "code": code, "verifier": flow["verifier"] as? String ?? ""], authenticated: false); try await API.shared.save(result); Vault.remove("flow"); self.showStore() }
            catch { window?.rootViewController?.showError(error) }
        }
    }
}
class WelcomeView: UIViewController {
    override func viewDidLoad() {
        super.viewDidLoad(); title = "HerStore"; view.backgroundColor = .systemGroupedBackground
        let stack = UIStackView(arrangedSubviews: [label("Твои приложения.\nОдин профиль.", size: 31, bold: true), label("Каталог, обновления и личные сообщения. Войдите через системный браузер — профиль с сайта будет доступен и в приложении."), action("Войти через браузер", symbol: "arrow.up.right.square") { [weak self] in self?.begin() }, action("Конфиденциальность") { [weak self] in self?.web(home + "/#privacy") }]); stack.axis = .vertical; stack.spacing = 22; stack.translatesAutoresizingMaskIntoConstraints = false; view.addSubview(stack)
        NSLayoutConstraint.activate([stack.leadingAnchor.constraint(equalTo: view.safeAreaLayoutGuide.leadingAnchor, constant: 24), stack.trailingAnchor.constraint(equalTo: view.safeAreaLayoutGuide.trailingAnchor, constant: -24), stack.centerYAnchor.constraint(equalTo: view.safeAreaLayoutGuide.centerYAnchor)])
    }
    private func begin() {
        Task { do {
            let verifier = try randomSecret(), state = try randomSecret(), challenge = base64URL(Data(SHA256.hash(data: Data(verifier.utf8))))
            let result = try await API.shared.call("/api/app-auth", ["action": "begin", "challenge": challenge, "state": state, "device": "iPhone · " + UIDevice.current.model], authenticated: false)
            guard let id = result["id"] as? String, let address = result["url"] as? String else { throw APIError("Некорректный запрос входа") }
            try Vault.write("flow", ["id": id, "state": state, "verifier": verifier, "createdAt": Date().timeIntervalSince1970]); web(address)
        } catch { showError(error) } }
    }
}
class StoreTabs: UITabBarController {
    override func viewDidLoad() {
        super.viewDidLoad()
        let catalog = UINavigationController(rootViewController: CatalogView()), inbox = UINavigationController(rootViewController: InboxView()), account = UINavigationController(rootViewController: AccountView())
        catalog.tabBarItem = UITabBarItem(title: "Каталог", image: UIImage(systemName: "square.grid.2x2"), tag: 0)
        inbox.tabBarItem = UITabBarItem(title: "Сообщения", image: UIImage(systemName: "bubble.left.and.bubble.right"), tag: 1)
        account.tabBarItem = UITabBarItem(title: "Аккаунт", image: UIImage(systemName: "person.crop.circle"), tag: 2)
        viewControllers = [catalog, inbox, account]
    }
}
class CatalogView: UITableViewController, UISearchResultsUpdating {
    var apps: [Object] = []; var filtered: [Object] = []; private let search = UISearchController(searchResultsController: nil)
    override func viewDidLoad() {
        super.viewDidLoad(); title = "HerStore"; tableView.backgroundColor = .systemGroupedBackground; navigationController?.navigationBar.prefersLargeTitles = true
        search.searchResultsUpdater = self; search.obscuresBackgroundDuringPresentation = false; search.searchBar.placeholder = "Поиск в каталоге"; navigationItem.searchController = search
        refreshControl = UIRefreshControl(); refreshControl?.addTarget(self, action: #selector(load), for: .valueChanged)
        if let data = UserDefaults.standard.data(forKey: "catalog"), let cached = try? JSONSerialization.jsonObject(with: data) as? [Object] { apps = cached; filtered = cached }
        load()
    }
    @objc func load() { Task { defer { refreshControl?.endRefreshing() }; do {
        let result = try await API.shared.call("/api/store?catalog=1", authenticated: false); apps = result["apps"] as? [Object] ?? []; UserDefaults.standard.set(try JSONSerialization.data(withJSONObject: apps), forKey: "catalog"); updateSearchResults(for: search)
        let settings = try await API.shared.call("/api/store"), prefs = settings["preferences"] as? Object ?? [:], subscriptions = prefs["subscriptions"] as? [String] ?? []
        var changed: [String] = []
        for app in apps where subscriptions.contains(app["id"] as? String ?? "") {
            let key = "version_" + (app["id"] as? String ?? ""), version = app["version"] as? String ?? ""
            if let old = UserDefaults.standard.string(forKey: key), old != version { changed.append((app["name"] as? String ?? "") + " " + version) }; UserDefaults.standard.set(version, forKey: key)
        }
        if !changed.isEmpty { showError(APIError("Доступны обновления: " + changed.joined(separator: ", "))) }
    } catch { showError(error) } } }
    func updateSearchResults(for searchController: UISearchController) { let query = searchController.searchBar.text?.lowercased() ?? ""; filtered = apps.filter { query.isEmpty || (($0["name"] as? String ?? "") + ($0["shortDesc"] as? String ?? "")).lowercased().contains(query) }; tableView.reloadData() }
    override func tableView(_ tableView: UITableView, numberOfRowsInSection section: Int) -> Int { filtered.count }
    override func tableView(_ tableView: UITableView, cellForRowAt indexPath: IndexPath) -> UITableViewCell {
        let cell = UITableViewCell(style: .subtitle, reuseIdentifier: nil), app = filtered[indexPath.row]; cell.textLabel?.text = app["name"] as? String; cell.textLabel?.font = .boldSystemFont(ofSize: 20); cell.detailTextLabel?.text = "v\(app["version"] as? String ?? "") · \(app["sizeMb"] as? String ?? "")\n\(app["shortDesc"] as? String ?? "")"; cell.detailTextLabel?.numberOfLines = 0; cell.accessoryType = .disclosureIndicator; cell.imageView?.image = UIImage(systemName: "app.dashed"); return cell
    }
    override func tableView(_ tableView: UITableView, didSelectRowAt indexPath: IndexPath) { navigationController?.pushViewController(DetailView(app: filtered[indexPath.row]), animated: true) }
}
class DetailView: UITableViewController {
    let app: Object; var preferences: Object = [:]
    init(app: Object) { self.app = app; super.init(style: .insetGrouped) }
    required init?(coder: NSCoder) { fatalError("init(coder:)") }
    override func viewDidLoad() { super.viewDidLoad(); title = app["name"] as? String; Task { do { let data = try await API.shared.call("/api/store"); preferences = data["preferences"] as? Object ?? [:]; tableView.reloadData() } catch { showError(error) } } }
    override func numberOfSections(in tableView: UITableView) -> Int { 2 + (app["changelog"] as? [Object] ?? []).count }
    override func tableView(_ tableView: UITableView, numberOfRowsInSection section: Int) -> Int { section == 0 ? 3 : section == 1 ? 1 : ((app["changelog"] as? [Object] ?? [])[section - 2]["items"] as? [String] ?? []).count }
    override func tableView(_ tableView: UITableView, titleForHeaderInSection section: Int) -> String? { if section == 0 { return "Версия " + (app["version"] as? String ?? "") }; if section == 1 { return "Контрольная сумма SHA-256" }; let release = (app["changelog"] as? [Object] ?? [])[section - 2]; return (release["tag"] as? String ?? "") + " · " + (release["date"] as? String ?? "") }
    override func tableView(_ tableView: UITableView, cellForRowAt path: IndexPath) -> UITableViewCell {
        let cell = UITableViewCell(); cell.textLabel?.numberOfLines = 0
        if path.section == 0 { if path.row == 0 { cell.textLabel?.text = app["shortDesc"] as? String } else if path.row == 1 { cell.textLabel?.text = "Скачать проверенный APK для Android"; cell.imageView?.image = UIImage(systemName: "arrow.down.circle"); cell.textLabel?.textColor = .systemPurple } else { let follows = (preferences["subscriptions"] as? [String] ?? []).contains(app["id"] as? String ?? ""); cell.textLabel?.text = follows ? "Не следить за обновлениями" : "Следить за обновлениями"; cell.imageView?.image = UIImage(systemName: follows ? "bell.slash" : "bell") } }
        else if path.section == 1 { let checksum = app["sha256"] as? String ?? ""; cell.textLabel?.text = checksum.isEmpty ? "Не опубликована. Проверенная загрузка недоступна." : checksum; cell.textLabel?.font = .monospacedSystemFont(ofSize: 12, weight: .regular) }
        else { cell.textLabel?.text = ((app["changelog"] as? [Object] ?? [])[path.section - 2]["items"] as? [String] ?? [])[path.row] }; return cell
    }
    override func tableView(_ tableView: UITableView, didSelectRowAt path: IndexPath) {
        tableView.deselectRow(at: path, animated: true); guard path.section == 0 else { return }
        if path.row == 1 { let alert = UIAlertController(title: "Файл для Android", message: "На iPhone нельзя установить APK. Можно скачать проверенный файл и передать на Android.", preferredStyle: .alert); alert.addAction(UIAlertAction(title: "Скачать", style: .default) { _ in self.download() }); alert.addAction(UIAlertAction(title: "Отмена", style: .cancel)); present(alert, animated: true) }
        if path.row == 2 { Task { do { let id = app["id"] as? String ?? ""; var list = preferences["subscriptions"] as? [String] ?? []; if list.contains(id) { list.removeAll { $0 == id } } else { list.append(id) }; let data = try await API.shared.call("/api/store", ["subscriptions": list]); preferences = data["preferences"] as? Object ?? [:]; tableView.reloadData() } catch { showError(error) } } }
    }
    private func download() { Task { do {
        let expected = app["sha256"] as? String ?? ""
        guard expected.range(of: "^[a-fA-F0-9]{64}$", options: .regularExpression) != nil, let url = URL(string: app["apkUrl"] as? String ?? ""), url.scheme == "https" else { throw APIError("Нет контрольной суммы издателя") }
        navigationItem.prompt = "Загрузка и проверка SHA-256…"
        defer { navigationItem.prompt = nil }
        let (temporary, response) = try await URLSession.shared.download(from: url)
        guard (response as? HTTPURLResponse)?.statusCode == 200 else { throw APIError("Не удалось скачать файл") }
        let actual = try await Task.detached { () throws -> String in let input = try FileHandle(forReadingFrom: temporary); defer { try? input.close() }; var hasher = SHA256(); var total = 0; while let data = try input.read(upToCount: 65536), !data.isEmpty { total += data.count; if total > 800 * 1024 * 1024 { throw APIError("Слишком большой файл") }; hasher.update(data: data) }; return hasher.finalize().map { String(format: "%02x", $0) }.joined() }.value
        guard actual == expected.lowercased() else { try? FileManager.default.removeItem(at: temporary); throw APIError("SHA-256 не совпал. Файл не будет передан.") }
        let destination = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".apk"); try FileManager.default.moveItem(at: temporary, to: destination)
        let share = UIActivityViewController(activityItems: [destination], applicationActivities: nil); share.popoverPresentationController?.sourceView = view; share.completionWithItemsHandler = { _, _, _, _ in try? FileManager.default.removeItem(at: destination) }; present(share, animated: true)
    } catch { showError(error) } } }
}
class InboxView: UITableViewController {
    var conversations: [Object] = []
    override func viewDidLoad() { super.viewDidLoad(); title = "Сообщения"; navigationItem.rightBarButtonItem = UIBarButtonItem(image: UIImage(systemName: "square.and.pencil"), style: .plain, target: self, action: #selector(startChat)); refreshControl = UIRefreshControl(); refreshControl?.addTarget(self, action: #selector(load), for: .valueChanged) }
    override func viewWillAppear(_ animated: Bool) { super.viewWillAppear(animated); load() }
    @objc func load() { Task { defer { refreshControl?.endRefreshing() }; do { let data = try await API.shared.call("/api/messages"); conversations = data["conversations"] as? [Object] ?? []; tableView.reloadData() } catch { showError(error) } } }
    @objc func startChat() { let alert = UIAlertController(title: "Новый диалог", message: "До первого ответа можно отправить три сообщения.", preferredStyle: .alert); alert.addTextField { $0.placeholder = "@юзернейм"; $0.autocapitalizationType = .none; $0.autocorrectionType = .no }; alert.addAction(UIAlertAction(title: "Написать", style: .default) { _ in let handle = (alert.textFields?.first?.text ?? "").trimmingCharacters(in: .whitespacesAndNewlines).replacingOccurrences(of: "@", with: "").lowercased(); guard handle.range(of: "^[a-z0-9_]{3,64}$", options: .regularExpression) != nil else { self.showError(APIError("Укажите корректный юзернейм")); return }; self.navigationController?.pushViewController(ChatView(peer: handle), animated: true) }); alert.addAction(UIAlertAction(title: "Отмена", style: .cancel)); present(alert, animated: true) }
    override func tableView(_ tableView: UITableView, numberOfRowsInSection section: Int) -> Int { conversations.count }
    override func tableView(_ tableView: UITableView, cellForRowAt path: IndexPath) -> UITableViewCell { let item = conversations[path.row], peer = item["peer"] as? Object ?? [:], cell = UITableViewCell(style: .subtitle, reuseIdentifier: nil); cell.textLabel?.text = (peer["name"] as? String ?? "") + (item["unread"] as? Bool == true ? " · Новое" : ""); cell.detailTextLabel?.text = (item["last"] as? Object)?["text"] as? String; cell.accessoryType = .disclosureIndicator; return cell }
    override func tableView(_ tableView: UITableView, didSelectRowAt path: IndexPath) { let peer = conversations[path.row]["peer"] as? Object ?? [:]; navigationController?.pushViewController(ChatView(peer: peer["handle"] as? String ?? ""), animated: true) }
}
class ChatCell: UITableViewCell {
    let body = label(""), quote = label("", size: 12), stamp = label("", size: 11), photo = UIImageView()
    override init(style: UITableViewCell.CellStyle, reuseIdentifier: String?) {
        super.init(style: style, reuseIdentifier: reuseIdentifier); selectionStyle = .none; photo.contentMode = .scaleAspectFit; photo.clipsToBounds = true; photo.layer.cornerRadius = 14; photo.heightAnchor.constraint(equalToConstant: 190).isActive = true; quote.textColor = .systemPurple; stamp.textColor = .secondaryLabel
        let stack = UIStackView(arrangedSubviews: [quote, photo, body, stamp]); stack.axis = .vertical; stack.spacing = 6; stack.translatesAutoresizingMaskIntoConstraints = false; contentView.addSubview(stack); NSLayoutConstraint.activate([stack.leadingAnchor.constraint(equalTo: contentView.leadingAnchor, constant: 18), stack.trailingAnchor.constraint(equalTo: contentView.trailingAnchor, constant: -18), stack.topAnchor.constraint(equalTo: contentView.topAnchor, constant: 12), stack.bottomAnchor.constraint(equalTo: contentView.bottomAnchor, constant: -12)])
    }
    required init?(coder: NSCoder) { fatalError("init(coder:)") }
}
class ChatView: UIViewController, UITableViewDataSource, UITableViewDelegate, UITextViewDelegate, PHPickerViewControllerDelegate {
    let peer: String; let table = UITableView(frame: .zero, style: .plain), input = UITextView(), status = label("", size: 12), attachment = label("", size: 12)
    private var messages: [Object] = [], state: Object = [:], photo: Object?, replyTo: String?, messageID = UUID().uuidString, timer: Timer?, loading = false, sending = false, lastTyping = Date.distantPast
    private var photoCache: [String: UIImage] = [:], lastRead = 0
    private var sendButton: UIButton!, photoButton: UIButton!
    init(peer: String) { self.peer = peer; super.init(nibName: nil, bundle: nil) }
    required init?(coder: NSCoder) { fatalError("init(coder:)") }
    override func viewDidLoad() {
        super.viewDidLoad(); title = "@" + peer; view.backgroundColor = .systemBackground; table.dataSource = self; table.delegate = self; table.register(ChatCell.self, forCellReuseIdentifier: "message"); table.separatorStyle = .none; table.keyboardDismissMode = .interactive
        navigationItem.rightBarButtonItem = UIBarButtonItem(image: UIImage(systemName: "hand.raised"), style: .plain, target: self, action: #selector(block))
        input.font = .systemFont(ofSize: 16); input.layer.cornerRadius = 14; input.backgroundColor = .secondarySystemBackground; input.delegate = self; input.heightAnchor.constraint(equalToConstant: 52).isActive = true
        sendButton = action("", symbol: "paperplane.fill") { [weak self] in self?.send() }; sendButton.accessibilityLabel = "Отправить"
        photoButton = action("", symbol: "photo") { [weak self] in self?.pick() }; photoButton.accessibilityLabel = "Прикрепить фотографию"
        let row = UIStackView(arrangedSubviews: [photoButton, input, sendButton]); row.spacing = 8; row.alignment = .center; photoButton.widthAnchor.constraint(equalToConstant: 44).isActive = true; sendButton.widthAnchor.constraint(equalToConstant: 44).isActive = true
        let clear = action("Убрать вложение / ответ") { [weak self] in self?.photo = nil; self?.replyTo = nil; self?.messageID = UUID().uuidString; self?.updateStatus() }
        let form = UIStackView(arrangedSubviews: [status, attachment, clear, row]); form.axis = .vertical; form.spacing = 4
        table.translatesAutoresizingMaskIntoConstraints = false; form.translatesAutoresizingMaskIntoConstraints = false; view.addSubview(table); view.addSubview(form)
        NSLayoutConstraint.activate([table.topAnchor.constraint(equalTo: view.safeAreaLayoutGuide.topAnchor), table.leadingAnchor.constraint(equalTo: view.leadingAnchor), table.trailingAnchor.constraint(equalTo: view.trailingAnchor), table.bottomAnchor.constraint(equalTo: form.topAnchor, constant: -8), form.leadingAnchor.constraint(equalTo: view.safeAreaLayoutGuide.leadingAnchor, constant: 12), form.trailingAnchor.constraint(equalTo: view.safeAreaLayoutGuide.trailingAnchor, constant: -12), form.bottomAnchor.constraint(equalTo: view.keyboardLayoutGuide.topAnchor, constant: -8)])
        load()
    }
    override func viewDidAppear(_ animated: Bool) { super.viewDidAppear(animated); timer = Timer.scheduledTimer(withTimeInterval: 4, repeats: true) { [weak self] _ in if UIApplication.shared.applicationState == .active { self?.load() } } }
    override func viewDidDisappear(_ animated: Bool) { super.viewDidDisappear(animated); timer?.invalidate(); timer = nil }
    private func path(_ suffix: String = "") -> String { "/api/messages?peer=" + peer + suffix }
    private func load(before: Int? = nil) {
        guard !loading, !sending else { return }; loading = true
        Task { defer { loading = false }; do {
            let result = try await API.shared.call(path(before.map { "&before=\($0)" } ?? "")); state = result
            let incoming = result["messages"] as? [Object] ?? []; var merged: [String: Object] = [:]; for message in messages + incoming { if let id = message["id"] as? String { merged[id] = message } }; messages = merged.values.sorted { ($0["sequence"] as? Int ?? 0) < ($1["sequence"] as? Int ?? 0) }
            let oldCount = table.numberOfRows(inSection: 0); table.reloadData(); updateStatus()
            if oldCount == 0 || (messages.count > oldCount && before == nil) { if !messages.isEmpty { table.scrollToRow(at: IndexPath(row: messages.count - 1, section: 0), at: .bottom, animated: false) } }
            navigationItem.leftItemsSupplementBackButton = true
            if result["hasOlder"] as? Bool == true { navigationItem.leftBarButtonItem = UIBarButtonItem(title: "Ранее", style: .plain, target: self, action: #selector(older)) }
            if let sequence = result["sequence"] as? Int, sequence > lastRead { do { _ = try await API.shared.call("/api/messages", ["action": "read", "peer": peer, "sequence": sequence]); lastRead = sequence } catch {} }
        } catch { showError(error) } }
    }
    @objc private func older() { if let sequence = messages.first?["sequence"] as? Int { load(before: sequence) } }
    private func updateStatus() {
        let remaining = state["remaining"] as? Int, locked = state["blockedByMe"] as? Bool == true || state["blockedByPeer"] as? Bool == true || state["privacyLocked"] as? Bool == true || (state["unlimited"] as? Bool != true && remaining == 0)
        input.isEditable = !locked && !sending; sendButton.isEnabled = !locked && !sending; photoButton.isEnabled = !locked && !sending
        status.text = state["typing"] as? Bool == true ? "Печатает…" : locked ? "Переписка ограничена или требуется первый ответ" : state["unlimited"] as? Bool == true ? "Общение без лимита" : remaining.map { "До первого ответа осталось: \($0)" } ?? "Ответьте, чтобы начать общение без лимита"
        attachment.text = (photo != nil ? "Фото прикреплено. " : "") + (replyTo != nil ? "Ответ на выбранное сообщение." : ""); attachment.isHidden = photo == nil && replyTo == nil
    }
    func textViewDidChange(_ textView: UITextView) {
        if textView.text.count > 2000 { textView.text = String(textView.text.prefix(2000)) }; messageID = UUID().uuidString
        if Date().timeIntervalSince(lastTyping) > 3, (state["sequence"] as? Int ?? 0) > 0 { lastTyping = Date(); Task { _ = try? await API.shared.call("/api/messages", ["action": "typing", "peer": peer, "active": !textView.text.isEmpty]) } }
    }
    private func send() {
        guard !sending, input.isEditable, !input.text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || photo != nil else { return }; sending = true; updateStatus()
        var body: Object = ["action": "send", "peer": peer, "text": input.text ?? "", "id": messageID]; if let photo = photo { body["image"] = photo }; if let replyTo = replyTo { body["replyTo"] = replyTo }
        Task { do { _ = try await API.shared.call("/api/messages", body); input.text = ""; photo = nil; replyTo = nil; messageID = UUID().uuidString; sending = false; load() } catch { sending = false; updateStatus(); showError(error) } }
    }
    @objc private func block() { let blocked = state["blockedByMe"] as? Bool != true; let alert = UIAlertController(title: blocked ? "Заблокировать?" : "Разблокировать?", message: "Блокировка запрещает новые сообщения в обе стороны. История остаётся.", preferredStyle: .alert); alert.addAction(UIAlertAction(title: blocked ? "Заблокировать" : "Разблокировать", style: blocked ? .destructive : .default) { _ in Task { do { _ = try await API.shared.call("/api/messages", ["action": "block", "peer": self.peer, "blocked": blocked]); self.load() } catch { self.showError(error) } } }); alert.addAction(UIAlertAction(title: "Отмена", style: .cancel)); present(alert, animated: true) }
    private func pick() { var config = PHPickerConfiguration(); config.filter = .images; config.selectionLimit = 1; let picker = PHPickerViewController(configuration: config); picker.delegate = self; present(picker, animated: true) }
    func picker(_ picker: PHPickerViewController, didFinishPicking results: [PHPickerResult]) {
        picker.dismiss(animated: true); guard let provider = results.first?.itemProvider, provider.canLoadObject(ofClass: UIImage.self) else { return }
        provider.loadObject(ofClass: UIImage.self) { [weak self] object, error in
            guard let self = self, let image = object as? UIImage else { return }
            let size = image.size, scale = min(1, 1280 / max(size.width, size.height)), target = CGSize(width: max(1, floor(size.width * scale)), height: max(1, floor(size.height * scale)))
            let format = UIGraphicsImageRendererFormat(); format.scale = 1; format.opaque = true
            let reduced = UIGraphicsImageRenderer(size: target, format: format).image { context in UIColor.white.setFill(); context.fill(CGRect(origin: .zero, size: target)); image.draw(in: CGRect(origin: .zero, size: target)) }
            var data: Data?; for quality in stride(from: CGFloat(0.82), through: CGFloat(0.22), by: -0.12) { data = reduced.jpegData(compressionQuality: quality); if (data?.count ?? Int.max) < 134000 { break } }
            DispatchQueue.main.async { guard let bytes = data, bytes.count < 134000 else { self.showError(APIError("Фото не удалось сжать")); return }; self.photo = ["data": "data:image/jpeg;base64," + bytes.base64EncodedString(), "width": Int(target.width), "height": Int(target.height)]; self.messageID = UUID().uuidString; self.updateStatus() }
        }
    }
    func tableView(_ tableView: UITableView, numberOfRowsInSection section: Int) -> Int { messages.count }
    func tableView(_ tableView: UITableView, cellForRowAt path: IndexPath) -> UITableViewCell {
        let cell = tableView.dequeueReusableCell(withIdentifier: "message", for: path) as! ChatCell, message = messages[path.row], id = message["id"] as? String ?? ""
        cell.body.text = message["text"] as? String; cell.backgroundColor = message["mine"] as? Bool == true ? .secondarySystemGroupedBackground : .systemBackground
        let reply = message["reply"] as? Object; cell.quote.isHidden = reply == nil; cell.quote.text = "Ответ: " + (reply?["text"] as? String ?? "Фотография")
        let date = Date(timeIntervalSince1970: (message["ts"] as? Double ?? 0) / 1000), formatter = DateFormatter(); formatter.dateFormat = "HH:mm"; cell.stamp.text = formatter.string(from: date) + ((message["mine"] as? Bool == true && (message["sequence"] as? Int ?? 0) <= (state["peerReadSequence"] as? Int ?? 0)) ? " · Прочитано" : "")
        cell.photo.isHidden = message["image"] == nil; cell.photo.image = nil; cell.accessibilityIdentifier = id
        if message["image"] != nil {
            if let cached = photoCache[id] { cell.photo.image = cached }
            else { Task { do { let result = try await API.shared.call(self.path("&image=" + id)); if let source = (result["image"] as? Object)?["data"] as? String, let encoded = source.split(separator: ",", maxSplits: 1).last, let data = Data(base64Encoded: String(encoded)), let image = UIImage(data: data) { photoCache[id] = image; if cell.accessibilityIdentifier == id { cell.photo.image = image } } } catch {} } }
        }
        return cell
    }
    func tableView(_ tableView: UITableView, didSelectRowAt path: IndexPath) { replyTo = messages[path.row]["id"] as? String; messageID = UUID().uuidString; updateStatus(); input.becomeFirstResponder() }
}
class AccountView: UITableViewController {
    var user: Object = [:], preferences: Object = [:], sessions: [Object] = []
    init() { super.init(style: .insetGrouped) }; required init?(coder: NSCoder) { fatalError("init(coder:)") }
    override func viewDidLoad() { super.viewDidLoad(); title = "Аккаунт" }
    override func viewWillAppear(_ animated: Bool) { super.viewWillAppear(animated); Task { do { user = await API.shared.user(); let data = try await API.shared.call("/api/store"); preferences = data["preferences"] as? Object ?? [:]; let devices = try await API.shared.call("/api/app-auth"); sessions = devices["sessions"] as? [Object] ?? []; tableView.reloadData() } catch { showError(error) } } }
    override func numberOfSections(in tableView: UITableView) -> Int { 2 }
    override func tableView(_ tableView: UITableView, numberOfRowsInSection section: Int) -> Int { section == 0 ? 5 : sessions.count }
    override func tableView(_ tableView: UITableView, titleForHeaderInSection section: Int) -> String? { section == 0 ? "HerStore 2.0.1" : "Приложения с доступом" }
    override func tableView(_ tableView: UITableView, cellForRowAt path: IndexPath) -> UITableViewCell {
        let cell = UITableViewCell(style: .subtitle, reuseIdentifier: nil)
        if path.section == 1 { let session = sessions[path.row]; cell.textLabel?.text = session["device"] as? String; cell.detailTextLabel?.text = session["current"] as? Bool == true ? "Это устройство" : "Нажмите, чтобы отключить" }
        else { let values = [user["name"] as? String ?? "Профиль", "Кто может писать мне", "Тема приложения", "Обновления приложений", "Выйти"]; cell.textLabel?.text = values[path.row]; if path.row == 0 { cell.detailTextLabel?.text = "@" + (user["handle"] as? String ?? "") }; if path.row == 4 { cell.textLabel?.textColor = .systemRed } }; return cell
    }
    override func tableView(_ tableView: UITableView, didSelectRowAt path: IndexPath) {
        tableView.deselectRow(at: path, animated: true)
        if path.section == 1 { let session = sessions[path.row]; guard session["current"] as? Bool != true, let id = session["id"] as? String else { return }; let alert = UIAlertController(title: "Отключить устройство?", message: nil, preferredStyle: .alert); alert.addAction(UIAlertAction(title: "Отключить", style: .destructive) { _ in Task { do { _ = try await API.shared.call("/api/app-auth", ["action": "revoke", "id": id]); self.viewWillAppear(false) } catch { self.showError(error) } } }); alert.addAction(UIAlertAction(title: "Отмена", style: .cancel)); present(alert, animated: true); return }
        if path.row == 0 { web(home + "/#u=" + (user["handle"] as? String ?? "")) }
        if path.row == 1 { let alert = UIAlertController(title: "Входящие сообщения", message: nil, preferredStyle: .alert); for (index, title) in ["Все с профилем", "После моего первого сообщения", "Никто"].enumerated() { alert.addAction(UIAlertAction(title: title, style: .default) { _ in Task { do { _ = try await API.shared.call("/api/store", ["messagePolicy": ["everyone", "initiated", "none"][index]]) } catch { self.showError(error) } } }) }; alert.addAction(UIAlertAction(title: "Отмена", style: .cancel)); present(alert, animated: true) }
        if path.row == 2 { let alert = UIAlertController(title: "Оформление", message: nil, preferredStyle: .alert); for (index, title) in ["Как в системе", "Светлая", "Тёмная"].enumerated() { alert.addAction(UIAlertAction(title: title, style: .default) { _ in self.view.window?.overrideUserInterfaceStyle = [.unspecified, .light, .dark][index]; UserDefaults.standard.set(index, forKey: "theme") }) }; alert.addAction(UIAlertAction(title: "Отмена", style: .cancel)); present(alert, animated: true) }
        if path.row == 3 { showError(APIError("Подписка включается на странице приложения. На iPhone версии проверяются при открытии каталога. Мгновенные push-уведомления не используются.")) }
        if path.row == 4 { let alert = UIAlertController(title: "Выйти из приложения?", message: nil, preferredStyle: .alert); alert.addAction(UIAlertAction(title: "Выйти", style: .destructive) { _ in Task { do { let id = await API.shared.sessionID(); _ = try await API.shared.call("/api/app-auth", ["action": "revoke", "id": id]); await API.shared.clear(); (UIApplication.shared.delegate as? AppDelegate)?.showLogin() } catch { self.showError(error) } } }); alert.addAction(UIAlertAction(title: "Отмена", style: .cancel)); present(alert, animated: true) }
    }
}
