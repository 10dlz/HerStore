import UIKit
import CryptoKit

@main
class AppDelegate: UIResponder, UIApplicationDelegate {
    var window: UIWindow?

    func application(_ application: UIApplication, didFinishLaunchingWithOptions options: [UIApplication.LaunchOptionsKey: Any]?) -> Bool {
        let w = UIWindow(frame: UIScreen.main.bounds)
        w.tintColor = ThemeSpec.accent
        w.overrideUserInterfaceStyle = ThemeSpec.uiStyle
        w.rootViewController = StoreTabs()
        w.makeKeyAndVisible()
        self.window = w

        Task {
            if await API.shared.loggedIn() {
                do { _ = try await API.shared.call("/api/store") }
                catch { if (error as? APIError)?.status == 401 { NotificationCenter.default.post(name: .herstoreSessionChanged, object: nil) } }
            }
        }
        if let url = options?[.url] as? URL { handle(url) }
        return true
    }

    func application(_ application: UIApplication, open url: URL, options: [UIApplication.OpenURLOptionsKey: Any] = [:]) -> Bool {
        handle(url)
        return true
    }

    private func handle(_ url: URL) {
        guard url.scheme == "herstore" else { return }
        if url.host == "redeem", let items = URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems,
           let code = items.first(where: { $0.name == "code" })?.value, !code.isEmpty {
            if let tabs = window?.rootViewController as? StoreTabs {
                tabs.openRedeem(code: code)
            }
            return
        }
        guard url.host == "auth", let query = URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems else { return }
        let values = Dictionary(query.map { ($0.name, $0.value ?? "") }, uniquingKeysWith: { first, _ in first })
        let flow = Vault.read("flow")
        guard let id = values["id"], let code = values["code"], let state = values["state"],
              id == flow["id"] as? String, state == flow["state"] as? String,
              Date().timeIntervalSince1970 - (flow["createdAt"] as? Double ?? 0) < 360 else {
            window?.rootViewController?.showError(APIError("Запрос входа не совпал или истёк."))
            return
        }
        Task {
            do {
                let res = try await API.shared.call("/api/app-auth", [
                    "action": "exchange",
                    "id": id,
                    "code": code,
                    "verifier": flow["verifier"] as? String ?? ""
                ], authenticated: false)
                try await API.shared.save(res)
                Vault.remove("flow")
                NotificationCenter.default.post(name: .herstoreSessionChanged, object: nil)
            } catch {
                window?.rootViewController?.showError(error)
            }
        }
    }
}

class StoreTabs: UITabBarController, UINavigationControllerDelegate {
    private let badgesVC = BadgesView()
    private let inboxNav = UINavigationController(rootViewController: InboxView())
    private var dockBar: LiquidGlassDockBar!
    private var navs: [UINavigationController] = []

    override func viewDidLoad() {
        super.viewDidLoad()
        tabBar.isHidden = true

        let catalog = UINavigationController(rootViewController: CatalogView())
        let badges = UINavigationController(rootViewController: badgesVC)
        let account = UINavigationController(rootViewController: AccountView())
        navs = [catalog, badges, inboxNav, account]
        for nav in navs {
            nav.delegate = self
            nav.additionalSafeAreaInsets = UIEdgeInsets(top: 0, left: 0, bottom: 80, right: 0)
        }

        viewControllers = navs

        dockBar = LiquidGlassDockBar(items: [
            LiquidGlassDockBar.Item(title: "Каталог", symbol: "square.grid.2x2.fill", hasBadge: false),
            LiquidGlassDockBar.Item(title: "Коды", symbol: "sparkles", hasBadge: false),
            LiquidGlassDockBar.Item(title: "Чаты", symbol: "bubble.left.and.bubble.right.fill", hasBadge: true),
            LiquidGlassDockBar.Item(title: "Профиль", symbol: "person.crop.circle", hasBadge: false)
        ]) { [weak self] idx in
            guard let self = self else { return }
            if self.selectedIndex == idx {
                self.navs[idx].popToRootViewController(animated: true)
            } else {
                self.selectedIndex = idx
            }
        }
        dockBar.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(dockBar)
        NSLayoutConstraint.activate([
            dockBar.leadingAnchor.constraint(equalTo: view.safeAreaLayoutGuide.leadingAnchor, constant: 18),
            dockBar.trailingAnchor.constraint(equalTo: view.safeAreaLayoutGuide.trailingAnchor, constant: -18),
            dockBar.bottomAnchor.constraint(equalTo: view.safeAreaLayoutGuide.bottomAnchor, constant: -10),
            dockBar.heightAnchor.constraint(equalToConstant: 62)
        ])

        NotificationCenter.default.addObserver(self, selector: #selector(onUnread(_:)), name: .herstoreUnreadChanged, object: nil)
        NotificationCenter.default.addObserver(self, selector: #selector(onTheme), name: .herstoreThemeChanged, object: nil)
        onTheme()
    }

    func openRedeem(code: String) {
        selectedIndex = 1
        dockBar.setSelectedIndex(1, animated: true)
        badgesVC.loadViewIfNeeded()
        badgesVC.inspectRedeem(code: code)
    }

    func navigationController(_ navigationController: UINavigationController, willShow viewController: UIViewController, animated: Bool) {
        dockBar.isHidden = viewController.hidesBottomBarWhenPushed
    }

    func navigationController(_ navigationController: UINavigationController, didShow viewController: UIViewController, animated: Bool) {
        dockBar.isHidden = viewController.hidesBottomBarWhenPushed
    }

    @objc private func onUnread(_ note: Notification) {
        let count = note.userInfo?["count"] as? Int ?? 0
        dockBar.setUnreadCount(count)
    }

    @objc private func onTheme() {
        dockBar.refreshColors()
    }
}

class CatalogView: UIViewController, UITableViewDataSource, UITableViewDelegate, UISearchResultsUpdating {
    private let table = UITableView(frame: .zero, style: .plain)
    private let search = UISearchController(searchResultsController: nil)
    private let categorySeg = UISegmentedControl(items: ["Все", "Чаты", "Медиа", "Лаунчер"])
    private let heroCard = UIView()
    private let heroGrad = CAGradientLayer()
    private let heroTitle = makeLabel("HerMax", size: 22, weight: .bold, color: .white)
    private let heroSub = makeLabel("", size: 13.5, color: UIColor.white.withAlphaComponent(0.9))
    private let heroIcon = UIImageView()
    private var featuredApp: Object?

    private var apps: [Object] = []
    private var filtered: [Object] = []
    private var nativeInfo: Object = [:]
    private let catMap = ["all", "messenger", "media", "system"]

    override func viewDidLoad() {
        super.viewDidLoad()
        title = "HerStore"
        navigationController?.navigationBar.prefersLargeTitles = true
        NotificationCenter.default.addObserver(self, selector: #selector(applyTheme), name: .herstoreThemeChanged, object: nil)

        search.searchResultsUpdater = self
        search.obscuresBackgroundDuringPresentation = false
        search.searchBar.placeholder = "Поиск приложений"
        navigationItem.searchController = search

        if let data = UserDefaults.standard.data(forKey: "catalog_v2"),
           let cached = try? JSONSerialization.jsonObject(with: data) as? [Object] {
            apps = cached
        }

        setupTable()
        applyTheme()
        load()
    }

    private func setupTable() {
        let header = UIView(frame: CGRect(x: 0, y: 0, width: 320, height: 222))
        let stack = UIStackView()
        stack.axis = .vertical
        stack.spacing = 12
        stack.translatesAutoresizingMaskIntoConstraints = false

        heroCard.layer.cornerRadius = 24
        heroCard.clipsToBounds = true
        heroGrad.startPoint = CGPoint(x: 0, y: 0)
        heroGrad.endPoint = CGPoint(x: 1, y: 1)
        heroCard.layer.insertSublayer(heroGrad, at: 0)

        heroIcon.contentMode = .scaleAspectFit
        heroIcon.translatesAutoresizingMaskIntoConstraints = false
        heroIcon.widthAnchor.constraint(equalToConstant: 56).isActive = true
        heroIcon.heightAnchor.constraint(equalToConstant: 56).isActive = true

        let hText = UIStackView(arrangedSubviews: [makeLabel("РЕКОМЕНДУЕМ", size: 11, weight: .bold, color: UIColor.white.withAlphaComponent(0.78)), heroTitle, heroSub])
        hText.axis = .vertical
        hText.spacing = 3

        let hRow = UIStackView(arrangedSubviews: [heroIcon, hText])
        hRow.spacing = 14
        hRow.alignment = .center
        hRow.translatesAutoresizingMaskIntoConstraints = false
        heroCard.addSubview(hRow)
        heroCard.addGestureRecognizer(UITapGestureRecognizer(target: self, action: #selector(openHero)))
        NSLayoutConstraint.activate([
            hRow.topAnchor.constraint(equalTo: heroCard.topAnchor, constant: 18),
            hRow.bottomAnchor.constraint(equalTo: heroCard.bottomAnchor, constant: -18),
            hRow.leadingAnchor.constraint(equalTo: heroCard.leadingAnchor, constant: 18),
            hRow.trailingAnchor.constraint(equalTo: heroCard.trailingAnchor, constant: -18),
            heroCard.heightAnchor.constraint(greaterThanOrEqualToConstant: 132)
        ])

        categorySeg.selectedSegmentIndex = 0
        categorySeg.addTarget(self, action: #selector(filterList), for: .valueChanged)

        stack.addArrangedSubview(heroCard)
        stack.addArrangedSubview(categorySeg)
        header.addSubview(stack)
        NSLayoutConstraint.activate([
            stack.topAnchor.constraint(equalTo: header.topAnchor, constant: 8),
            stack.leadingAnchor.constraint(equalTo: header.leadingAnchor, constant: 16),
            stack.trailingAnchor.constraint(equalTo: header.trailingAnchor, constant: -16),
            stack.bottomAnchor.constraint(equalTo: header.bottomAnchor, constant: -10)
        ])

        table.tableHeaderView = header
        table.dataSource = self
        table.delegate = self
        table.separatorStyle = .none
        table.register(AppCardCell.self, forCellReuseIdentifier: "app")
        let rc = UIRefreshControl()
        rc.addTarget(self, action: #selector(load), for: .valueChanged)
        table.refreshControl = rc
        table.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(table)
        NSLayoutConstraint.activate([
            table.topAnchor.constraint(equalTo: view.topAnchor),
            table.leadingAnchor.constraint(equalTo: view.leadingAnchor),
            table.trailingAnchor.constraint(equalTo: view.trailingAnchor),
            table.bottomAnchor.constraint(equalTo: view.bottomAnchor)
        ])
        filterList()
    }

    override func viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        heroGrad.frame = heroCard.bounds
    }

    @objc private func applyTheme() {
        view.backgroundColor = ThemeSpec.background
        table.backgroundColor = ThemeSpec.background
        let seed = ThemeSpec.seed()
        heroGrad.colors = [seed.hStart.cgColor, seed.hEnd.cgColor]
        heroIcon.image = HerGlyph.icon(for: "hermax", size: 56, tile: UIColor.white.withAlphaComponent(0.2), cookieColor: .white)
        table.reloadData()
    }

    @objc private func openHero() {
        if let app = featuredApp {
            navigationController?.pushViewController(DetailView(app: app), animated: true)
        }
    }

    @objc private func load() {
        Task {
            defer { table.refreshControl?.endRefreshing() }
            do {
                let res = try await API.shared.call("/api/store?catalog=1", authenticated: false)
                apps = res["apps"] as? [Object] ?? []
                nativeInfo = res["native"] as? Object ?? [:]
                if let d = try? JSONSerialization.data(withJSONObject: apps) { UserDefaults.standard.set(d, forKey: "catalog_v2") }
                featuredApp = apps.first { ($0["id"] as? String) == "hermax" } ?? apps.first
                if let f = featuredApp {
                    heroTitle.text = "\(f["name"] as? String ?? "") \(f["version"] as? String ?? "")"
                    heroSub.text = f["shortDesc"] as? String ?? ""
                }
                filterList()
                await checkSubscriptions()
            } catch {
                if apps.isEmpty { showError(error) }
            }
        }
    }

    private func checkSubscriptions() async {
        guard await API.shared.loggedIn() else { return }
        guard let settings = try? await API.shared.call("/api/store"),
              let prefs = settings["preferences"] as? Object,
              let subs = prefs["subscriptions"] as? [String] else { return }
        var changed: [String] = []
        for app in apps where subs.contains(app["id"] as? String ?? "") {
            let key = "version_" + (app["id"] as? String ?? "")
            let version = app["version"] as? String ?? ""
            if let old = UserDefaults.standard.string(forKey: key), old != version {
                changed.append((app["name"] as? String ?? "") + " " + version)
            }
            UserDefaults.standard.set(version, forKey: key)
        }
        if !changed.isEmpty {
            showError(APIError("Доступны обновления: " + changed.joined(separator: ", ")))
        }
    }

    func updateSearchResults(for searchController: UISearchController) { filterList() }

    @objc private func filterList() {
        let q = (search.searchBar.text ?? "").lowercased()
        let cat = catMap[max(0, min(3, categorySeg.selectedSegmentIndex))]
        filtered = apps.filter { app in
            if cat != "all", (app["category"] as? String) != cat { return false }
            let hay = ((app["name"] as? String ?? "") + " " + (app["shortDesc"] as? String ?? "")).lowercased()
            return q.isEmpty || hay.contains(q)
        }
        table.reloadData()
    }

    func tableView(_ tableView: UITableView, numberOfRowsInSection section: Int) -> Int { filtered.count }

    func tableView(_ tableView: UITableView, cellForRowAt path: IndexPath) -> UITableViewCell {
        let cell = tableView.dequeueReusableCell(withIdentifier: "app", for: path) as! AppCardCell
        cell.configure(with: filtered[path.row])
        return cell
    }

    func tableView(_ tableView: UITableView, didSelectRowAt path: IndexPath) {
        navigationController?.pushViewController(DetailView(app: filtered[path.row]), animated: true)
    }
}

class AppCardCell: UITableViewCell {
    private let card = makeCard()
    private let iconView = UIImageView()
    private let titleLbl = makeLabel("", size: 18, weight: .bold)
    private let metaLbl = makeLabel("", size: 12.5, color: ThemeSpec.muted)
    private let descLbl = makeLabel("", size: 13.5, color: ThemeSpec.muted)
    private let verLbl = makeLabel("", size: 11.5, weight: .bold, color: ThemeSpec.onContainer)
    private let verWrap = UIView()

    override init(style: UITableViewCell.CellStyle, reuseIdentifier: String?) {
        super.init(style: style, reuseIdentifier: reuseIdentifier)
        selectionStyle = .none
        backgroundColor = .clear
        contentView.backgroundColor = .clear

        card.translatesAutoresizingMaskIntoConstraints = false
        contentView.addSubview(card)

        iconView.contentMode = .scaleAspectFit
        iconView.translatesAutoresizingMaskIntoConstraints = false
        iconView.widthAnchor.constraint(equalToConstant: 52).isActive = true
        iconView.heightAnchor.constraint(equalToConstant: 52).isActive = true

        verWrap.layer.cornerRadius = 10
        verWrap.translatesAutoresizingMaskIntoConstraints = false
        verLbl.translatesAutoresizingMaskIntoConstraints = false
        verWrap.addSubview(verLbl)
        verWrap.setContentHuggingPriority(.required, for: .horizontal)

        let tRow = UIStackView(arrangedSubviews: [titleLbl, verWrap])
        tRow.spacing = 8
        tRow.alignment = .center
        let info = UIStackView(arrangedSubviews: [tRow, metaLbl])
        info.axis = .vertical
        info.spacing = 3

        let top = UIStackView(arrangedSubviews: [iconView, info])
        top.spacing = 12
        top.alignment = .center

        descLbl.numberOfLines = 2
        let col = UIStackView(arrangedSubviews: [top, descLbl])
        col.axis = .vertical
        col.spacing = 10
        col.translatesAutoresizingMaskIntoConstraints = false
        card.addSubview(col)

        NSLayoutConstraint.activate([
            card.topAnchor.constraint(equalTo: contentView.topAnchor, constant: 5),
            card.bottomAnchor.constraint(equalTo: contentView.bottomAnchor, constant: -6),
            card.leadingAnchor.constraint(equalTo: contentView.leadingAnchor, constant: 16),
            card.trailingAnchor.constraint(equalTo: contentView.trailingAnchor, constant: -16),
            verLbl.topAnchor.constraint(equalTo: verWrap.topAnchor, constant: 3),
            verLbl.bottomAnchor.constraint(equalTo: verWrap.bottomAnchor, constant: -3),
            verLbl.leadingAnchor.constraint(equalTo: verWrap.leadingAnchor, constant: 8),
            verLbl.trailingAnchor.constraint(equalTo: verWrap.trailingAnchor, constant: -8),
            col.topAnchor.constraint(equalTo: card.topAnchor, constant: 14),
            col.bottomAnchor.constraint(equalTo: card.bottomAnchor, constant: -14),
            col.leadingAnchor.constraint(equalTo: card.leadingAnchor, constant: 14),
            col.trailingAnchor.constraint(equalTo: card.trailingAnchor, constant: -14)
        ])
    }

    required init?(coder: NSCoder) { fatalError("init(coder:)") }

    func configure(with app: Object) {
        let id = app["id"] as? String ?? "herstore"
        card.backgroundColor = ThemeSpec.surface
        card.layer.borderColor = ThemeSpec.outline.cgColor
        iconView.image = HerGlyph.icon(for: id, size: 52)
        titleLbl.text = app["name"] as? String
        titleLbl.textColor = ThemeSpec.ink
        verWrap.backgroundColor = ThemeSpec.container
        verLbl.text = "v" + (app["version"] as? String ?? "")
        verLbl.textColor = ThemeSpec.onContainer

        let size = app["sizeMb"] as? String ?? ""
        if let rating = app["rating"] as? Double, let count = app["reviewCount"] as? Int, count > 0 {
            metaLbl.text = String(format: "★ %.1f (%d) · %@", rating, count, size)
        } else {
            metaLbl.text = "\(app["base"] as? String ?? "") · \(size)"
        }
        descLbl.text = app["shortDesc"] as? String
    }
}

class DetailView: UIViewController {
    private let app: Object
    private var preferences: Object = [:]
    private var reviews: [Object] = []
    private var ratingAvg: Double?
    private var pickedStars = 5

    private let scroll = UIScrollView()
    private let stack = UIStackView()
    private let seg = UISegmentedControl(items: ["Обзор", "Отзывы", "Изменения"])
    private let tabHost = UIStackView()
    private let progressBar = UIProgressView(progressViewStyle: .default)
    private let progressLabel = makeLabel("", size: 12.5, weight: .semibold, color: ThemeSpec.accent)
    private let progressWrap = UIStackView()
    private var followBtn: UIButton!
    private var dlHelper: ApkDownloadHelper?

    init(app: Object) {
        self.app = app
        super.init(nibName: nil, bundle: nil)
    }
    required init?(coder: NSCoder) { fatalError("init(coder:)") }

    override func viewDidLoad() {
        super.viewDidLoad()
        title = app["name"] as? String
        view.backgroundColor = ThemeSpec.background
        setupUI()
        loadMeta()
    }

    private func setupUI() {
        scroll.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(scroll)
        stack.axis = .vertical
        stack.spacing = 14
        stack.translatesAutoresizingMaskIntoConstraints = false
        scroll.addSubview(stack)

        NSLayoutConstraint.activate([
            scroll.topAnchor.constraint(equalTo: view.safeAreaLayoutGuide.topAnchor),
            scroll.leadingAnchor.constraint(equalTo: view.leadingAnchor),
            scroll.trailingAnchor.constraint(equalTo: view.trailingAnchor),
            scroll.bottomAnchor.constraint(equalTo: view.bottomAnchor),
            stack.topAnchor.constraint(equalTo: scroll.topAnchor, constant: 12),
            stack.leadingAnchor.constraint(equalTo: scroll.frameLayoutGuide.leadingAnchor, constant: 16),
            stack.trailingAnchor.constraint(equalTo: scroll.frameLayoutGuide.trailingAnchor, constant: -16),
            stack.bottomAnchor.constraint(equalTo: scroll.bottomAnchor, constant: -28)
        ])

        // Hero Card
        let card = makeCard()
        let cStack = UIStackView()
        cStack.axis = .vertical
        cStack.spacing = 12
        cStack.translatesAutoresizingMaskIntoConstraints = false

        let id = app["id"] as? String ?? "herstore"
        let icon = UIImageView(image: HerGlyph.icon(for: id, size: 64, tile: ThemeSpec.accent, cookieColor: .white))
        icon.translatesAutoresizingMaskIntoConstraints = false
        icon.widthAnchor.constraint(equalToConstant: 64).isActive = true
        icon.heightAnchor.constraint(equalToConstant: 64).isActive = true

        let info = UIStackView(arrangedSubviews: [
            makeLabel(app["name"] as? String ?? "", size: 22, weight: .bold),
            makeLabel("v\(app["version"] as? String ?? "") · \(app["sizeMb"] as? String ?? "") · \(app["base"] as? String ?? "")", size: 13, color: ThemeSpec.muted)
        ])
        info.axis = .vertical
        info.spacing = 3

        let topRow = UIStackView(arrangedSubviews: [icon, info])
        topRow.spacing = 14
        topRow.alignment = .center
        cStack.addArrangedSubview(topRow)
        cStack.addArrangedSubview(makeLabel(app["shortDesc"] as? String ?? "", size: 14.5))

        progressWrap.axis = .vertical
        progressWrap.spacing = 6
        progressWrap.isHidden = true
        progressWrap.addArrangedSubview(progressLabel)
        progressWrap.addArrangedSubview(progressBar)
        cStack.addArrangedSubview(progressWrap)

        let dlBtn = makeButton("Скачать проверенный APK (передать)", symbol: "arrow.down.circle.fill", filled: true) { [weak self] in
            self?.confirmDownload()
        }
        followBtn = makeButton("Следить за обновлениями", symbol: "bell") { [weak self] in
            self?.toggleSub()
        }
        cStack.addArrangedSubview(dlBtn)
        cStack.addArrangedSubview(followBtn)

        let linksRow = UIStackView()
        linksRow.spacing = 8
        linksRow.distribution = .fillEqually
        if let tg = app["telegramUrl"] as? String, !tg.isEmpty {
            linksRow.addArrangedSubview(makeButton(app["telegramLabel"] as? String ?? "Telegram", symbol: "paperplane") { [weak self] in
                self?.web(tg)
            })
        }
        if let repo = app["repoUrl"] as? String, !repo.isEmpty {
            linksRow.addArrangedSubview(makeButton("GitHub", symbol: "chevron.left.forwardslash.chevron.right") { [weak self] in
                self?.web(repo)
            })
        }
        if !linksRow.arrangedSubviews.isEmpty { cStack.addArrangedSubview(linksRow) }

        card.addSubview(cStack)
        NSLayoutConstraint.activate([
            cStack.topAnchor.constraint(equalTo: card.topAnchor, constant: 16),
            cStack.leadingAnchor.constraint(equalTo: card.leadingAnchor, constant: 16),
            cStack.trailingAnchor.constraint(equalTo: card.trailingAnchor, constant: -16),
            cStack.bottomAnchor.constraint(equalTo: card.bottomAnchor, constant: -16)
        ])
        stack.addArrangedSubview(card)

        seg.selectedSegmentIndex = 0
        seg.addTarget(self, action: #selector(renderTab), for: .valueChanged)
        stack.addArrangedSubview(seg)

        tabHost.axis = .vertical
        tabHost.spacing = 12
        stack.addArrangedSubview(tabHost)
        renderTab()
    }

    private func loadMeta() {
        let id = app["id"] as? String ?? ""
        Task {
            if await API.shared.loggedIn(), let d = try? await API.shared.call("/api/store") {
                preferences = d["preferences"] as? Object ?? [:]
                updateFollowBtn()
            }
            if let r = try? await API.shared.call("/api/store?reviews=" + id, authenticated: false) {
                reviews = r["reviews"] as? [Object] ?? []
                ratingAvg = r["average"] as? Double
                let cnt = r["count"] as? Int ?? 0
                seg.setTitle(cnt > 0 ? "Отзывы (\(cnt))" : "Отзывы", forSegmentAt: 1)
                if seg.selectedSegmentIndex == 1 { renderTab() }
            }
        }
    }

    private func updateFollowBtn() {
        let id = app["id"] as? String ?? ""
        let follows = (preferences["subscriptions"] as? [String] ?? []).contains(id)
        var cfg = followBtn.configuration
        cfg?.title = follows ? "Вы подписаны на обновления ✓" : "Следить за обновлениями"
        cfg?.image = UIImage(systemName: follows ? "bell.fill" : "bell")
        followBtn.configuration = cfg
    }

    private func toggleSub() {
        Task {
            guard await API.shared.loggedIn() else {
                showError(APIError("Войдите в профиль, чтобы следить за обновлениями"))
                return
            }
            let id = app["id"] as? String ?? ""
            var list = preferences["subscriptions"] as? [String] ?? []
            if list.contains(id) { list.removeAll { $0 == id } } else { list.append(id) }
            do {
                let d = try await API.shared.call("/api/store", ["subscriptions": list])
                preferences = d["preferences"] as? Object ?? [:]
                updateFollowBtn()
            } catch { showError(error) }
        }
    }

    @objc private func renderTab() {
        tabHost.arrangedSubviews.forEach { $0.removeFromSuperview() }
        if seg.selectedSegmentIndex == 0 { renderOverview() }
        else if seg.selectedSegmentIndex == 1 { renderReviews() }
        else { renderChangelog() }
    }

    private func renderOverview() {
        let screens = app["screens"] as? [Object] ?? []
        if !screens.isEmpty {
            let galleryScroll = UIScrollView()
            galleryScroll.showsHorizontalScrollIndicator = false
            let row = UIStackView()
            row.spacing = 10
            row.translatesAutoresizingMaskIntoConstraints = false
            galleryScroll.addSubview(row)
            NSLayoutConstraint.activate([
                row.topAnchor.constraint(equalTo: galleryScroll.topAnchor),
                row.bottomAnchor.constraint(equalTo: galleryScroll.bottomAnchor),
                row.leadingAnchor.constraint(equalTo: galleryScroll.leadingAnchor),
                row.trailingAnchor.constraint(equalTo: galleryScroll.trailingAnchor),
                row.heightAnchor.constraint(equalTo: galleryScroll.heightAnchor),
                galleryScroll.heightAnchor.constraint(equalToConstant: 260)
            ])
            for s in screens {
                let src = s["src"] as? String ?? ""
                let cap = s["title"] as? String ?? ""
                let iv = UIImageView()
                iv.contentMode = .scaleAspectFill
                iv.clipsToBounds = true
                iv.layer.cornerRadius = 16
                iv.backgroundColor = ThemeSpec.surfaceVariant
                iv.isUserInteractionEnabled = true
                iv.widthAnchor.constraint(equalToConstant: 146).isActive = true
                Task {
                    if let img = await ImgCache.shared.image(for: src) {
                        await MainActor.run {
                            iv.image = img
                            iv.addGestureRecognizer(UITapGestureRecognizer(target: self, action: #selector(self.screenTapped(_:))))
                            iv.accessibilityLabel = cap
                        }
                    }
                }
                row.addArrangedSubview(iv)
            }
            tabHost.addArrangedSubview(galleryScroll)
        }

        for f in app["features"] as? [Object] ?? [] {
            let c = makeCard()
            let st = UIStackView(arrangedSubviews: [
                makeLabel(f["title"] as? String ?? "", size: 15.5, weight: .bold),
                makeLabel(f["text"] as? String ?? "", size: 13.5, color: ThemeSpec.muted)
            ])
            st.axis = .vertical
            st.spacing = 4
            st.translatesAutoresizingMaskIntoConstraints = false
            c.addSubview(st)
            NSLayoutConstraint.activate([
                st.topAnchor.constraint(equalTo: c.topAnchor, constant: 14),
                st.leadingAnchor.constraint(equalTo: c.leadingAnchor, constant: 14),
                st.trailingAnchor.constraint(equalTo: c.trailingAnchor, constant: -14),
                st.bottomAnchor.constraint(equalTo: c.bottomAnchor, constant: -14)
            ])
            tabHost.addArrangedSubview(c)
        }

        let sha = app["sha256"] as? String ?? ""
        let sc = makeCard()
        let ss = UIStackView(arrangedSubviews: [
            makeLabel("Контрольная сумма SHA-256", size: 15, weight: .bold),
            makeLabel(sha.isEmpty ? "Не опубликована" : sha, size: 12, color: ThemeSpec.muted),
            makeButton("Скопировать SHA-256", symbol: "doc.on.doc") { [weak self] in
                UIPasteboard.general.string = sha
                self?.showToast("SHA-256 скопирован")
            }
        ])
        ss.axis = .vertical
        ss.spacing = 8
        ss.translatesAutoresizingMaskIntoConstraints = false
        sc.addSubview(ss)
        NSLayoutConstraint.activate([
            ss.topAnchor.constraint(equalTo: sc.topAnchor, constant: 14),
            ss.leadingAnchor.constraint(equalTo: sc.leadingAnchor, constant: 14),
            ss.trailingAnchor.constraint(equalTo: sc.trailingAnchor, constant: -14),
            ss.bottomAnchor.constraint(equalTo: sc.bottomAnchor, constant: -14)
        ])
        tabHost.addArrangedSubview(sc)
    }

    @objc private func screenTapped(_ gr: UITapGestureRecognizer) {
        guard let iv = gr.view as? UIImageView, let img = iv.image else { return }
        present(UINavigationController(rootViewController: ZoomImageVC(image: img, caption: iv.accessibilityLabel ?? "")), animated: true)
    }

    private func renderReviews() {
        let compose = makeCard()
        let cs = UIStackView()
        cs.axis = .vertical
        cs.spacing = 10
        cs.translatesAutoresizingMaskIntoConstraints = false
        cs.addArrangedSubview(makeLabel("Оцените приложение", size: 16, weight: .bold))
        let starRow = UIStackView()
        starRow.spacing = 6
        for i in 1...5 {
            let b = UIButton(type: .system)
            b.setImage(UIImage(systemName: i <= pickedStars ? "star.fill" : "star"), for: .normal)
            b.tintColor = i <= pickedStars ? ThemeSpec.gold : ThemeSpec.muted
            b.addAction(UIAction { [weak self] _ in
                self?.pickedStars = i
                self?.renderTab()
            }, for: .touchUpInside)
            starRow.addArrangedSubview(b)
        }
        cs.addArrangedSubview(starRow)
        let writeBtn = makeButton("Написать отзыв", symbol: "square.and.pencil", filled: true) { [weak self] in
            self?.promptReview()
        }
        cs.addArrangedSubview(writeBtn)
        compose.addSubview(cs)
        NSLayoutConstraint.activate([
            cs.topAnchor.constraint(equalTo: compose.topAnchor, constant: 14),
            cs.leadingAnchor.constraint(equalTo: compose.leadingAnchor, constant: 14),
            cs.trailingAnchor.constraint(equalTo: compose.trailingAnchor, constant: -14),
            cs.bottomAnchor.constraint(equalTo: compose.bottomAnchor, constant: -14)
        ])
        tabHost.addArrangedSubview(compose)

        if reviews.isEmpty {
            tabHost.addArrangedSubview(makeLabel("Отзывов пока нет — станьте первым!", size: 14, color: ThemeSpec.muted))
        } else {
            for r in reviews {
                let rc = makeCard()
                let rs = UIStackView()
                rs.axis = .vertical
                rs.spacing = 6
                rs.translatesAutoresizingMaskIntoConstraints = false
                let handle = r["handle"] as? String ?? ""
                let author = r["author"] as? String ?? handle
                let stars = String(repeating: "★", count: r["rating"] as? Int ?? 5)
                rs.addArrangedSubview(makeLabel("\(author) (@\(handle)) · \(stars)", size: 14, weight: .bold, color: ThemeSpec.accent))
                rs.addArrangedSubview(makeLabel(r["text"] as? String ?? "", size: 14))
                rc.addSubview(rs)
                rc.addGestureRecognizer(UITapGestureRecognizer(target: self, action: #selector(reviewProfileTapped(_:))))
                rc.accessibilityValue = handle
                NSLayoutConstraint.activate([
                    rs.topAnchor.constraint(equalTo: rc.topAnchor, constant: 14),
                    rs.leadingAnchor.constraint(equalTo: rc.leadingAnchor, constant: 14),
                    rs.trailingAnchor.constraint(equalTo: rc.trailingAnchor, constant: -14),
                    rs.bottomAnchor.constraint(equalTo: rc.bottomAnchor, constant: -14)
                ])
                tabHost.addArrangedSubview(rc)
            }
        }
    }

    @objc private func reviewProfileTapped(_ gr: UITapGestureRecognizer) {
        guard let h = gr.view?.accessibilityValue, !h.isEmpty else { return }
        present(UINavigationController(rootViewController: ProfileSheetVC(handle: h)), animated: true)
    }

    private func promptReview() {
        Task {
            guard await API.shared.loggedIn() else {
                showError(APIError("Войдите в профиль, чтобы оставить отзыв"))
                return
            }
            let alert = UIAlertController(title: "Отзыв (\(pickedStars) ★)", message: "Поделитесь впечатлением о сборке", preferredStyle: .alert)
            alert.addTextField { $0.placeholder = "Текст отзыва (от 2 символов)" }
            alert.addAction(UIAlertAction(title: "Опубликовать", style: .default) { _ in
                let txt = (alert.textFields?.first?.text ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
                guard txt.count >= 2 else { self.showError(APIError("Напишите хотя бы пару слов")); return }
                Task {
                    do {
                        let id = self.app["id"] as? String ?? ""
                        let res = try await API.shared.call("/api/store", ["action": "review", "appId": id, "rating": self.pickedStars, "text": txt])
                        self.reviews = res["reviews"] as? [Object] ?? []
                        self.seg.setTitle("Отзывы (\(self.reviews.count))", forSegmentAt: 1)
                        self.renderTab()
                        self.showToast("Отзыв сохранён")
                    } catch { self.showError(error) }
                }
            })
            alert.addAction(UIAlertAction(title: "Отмена", style: .cancel))
            present(alert, animated: true)
        }
    }

    private func renderChangelog() {
        for rel in app["changelog"] as? [Object] ?? [] {
            let c = makeCard()
            let st = UIStackView()
            st.axis = .vertical
            st.spacing = 6
            st.translatesAutoresizingMaskIntoConstraints = false
            st.addArrangedSubview(makeLabel("\(rel["tag"] as? String ?? "") · \(rel["date"] as? String ?? "")", size: 16, weight: .bold, color: ThemeSpec.accent))
            for item in rel["items"] as? [String] ?? [] {
                st.addArrangedSubview(makeLabel("• " + item, size: 13.5, color: ThemeSpec.muted))
            }
            c.addSubview(st)
            NSLayoutConstraint.activate([
                st.topAnchor.constraint(equalTo: c.topAnchor, constant: 14),
                st.leadingAnchor.constraint(equalTo: c.leadingAnchor, constant: 14),
                st.trailingAnchor.constraint(equalTo: c.trailingAnchor, constant: -14),
                st.bottomAnchor.constraint(equalTo: c.bottomAnchor, constant: -14)
            ])
            tabHost.addArrangedSubview(c)
        }
    }

    private func confirmDownload() {
        let alert = UIAlertController(title: "Файл для Android", message: "На iPhone нельзя запустить APK. HerStore скачает файл, проверит SHA-256 и откроет «Поделиться» (AirDrop / Файлы).", preferredStyle: .alert)
        alert.addAction(UIAlertAction(title: "Скачать", style: .default) { _ in self.startDownload() })
        alert.addAction(UIAlertAction(title: "Отмена", style: .cancel))
        present(alert, animated: true)
    }

    private func startDownload() {
        Task {
            do {
                let expected = (app["sha256"] as? String ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
                guard expected.range(of: "^[a-fA-F0-9]{64}$", options: .regularExpression) != nil,
                      let url = URL(string: app["apkUrl"] as? String ?? ""), url.scheme == "https" else {
                    throw APIError("Нет контрольной суммы издателя")
                }
                progressWrap.isHidden = false
                progressBar.progress = 0
                progressLabel.text = "Подключение…"
                defer { progressWrap.isHidden = true }

                let tempFile = try await downloadWithProgress(url: url)
                progressLabel.text = "Проверка SHA-256…"
                let actual = try await Task.detached { () throws -> String in
                    let fh = try FileHandle(forReadingFrom: tempFile)
                    defer { try? fh.close() }
                    var hasher = SHA256()
                    while let chunk = try fh.read(upToCount: 65536), !chunk.isEmpty { hasher.update(data: chunk) }
                    return hasher.finalize().map { String(format: "%02x", $0) }.joined()
                }.value
                guard actual == expected.lowercased() else {
                    try? FileManager.default.removeItem(at: tempFile)
                    throw APIError("SHA-256 не совпал. Файл отклонён.")
                }
                let dest = FileManager.default.temporaryDirectory.appendingPathComponent((app["id"] as? String ?? "app") + ".apk")
                try? FileManager.default.removeItem(at: dest)
                try FileManager.default.moveItem(at: tempFile, to: dest)
                let share = UIActivityViewController(activityItems: [dest], applicationActivities: nil)
                share.popoverPresentationController?.sourceView = view
                present(share, animated: true)
            } catch { showError(error) }
        }
    }

    private func downloadWithProgress(url: URL) async throws -> URL {
        try await withCheckedThrowingContinuation { cont in
            let helper = ApkDownloadHelper(
                onProgress: { [weak self] written, expected in
                    Task { @MainActor [weak self] in
                        guard let self = self else { return }
                        if expected > 0 {
                            self.progressBar.progress = Float(written) / Float(expected)
                            self.progressLabel.text = String(format: "Загружено %.1f / %.1f МБ", Double(written) / 1048576.0, Double(expected) / 1048576.0)
                        } else {
                            self.progressLabel.text = String(format: "Загружено %.1f МБ", Double(written) / 1048576.0)
                        }
                    }
                },
                onDone: { [weak self] result in
                    self?.dlHelper = nil
                    cont.resume(with: result)
                }
            )
            self.dlHelper = helper
            helper.start(url: url)
        }
    }
}

final class ApkDownloadHelper: NSObject, URLSessionDownloadDelegate {
    private let onProgress: (Int64, Int64) -> Void
    private let onDone: (Result<URL, Error>) -> Void
    private var session: URLSession?
    private var finished = false

    init(onProgress: @escaping (Int64, Int64) -> Void, onDone: @escaping (Result<URL, Error>) -> Void) {
        self.onProgress = onProgress
        self.onDone = onDone
    }

    func start(url: URL) {
        let s = URLSession(configuration: .default, delegate: self, delegateQueue: nil)
        self.session = s
        s.downloadTask(with: url).resume()
    }

    func urlSession(_ session: URLSession, downloadTask: URLSessionDownloadTask, didWriteData bytesWritten: Int64, totalBytesWritten: Int64, totalBytesExpectedToWrite: Int64) {
        onProgress(totalBytesWritten, totalBytesExpectedToWrite)
    }

    func urlSession(_ session: URLSession, downloadTask: URLSessionDownloadTask, didFinishDownloadingTo location: URL) {
        let kept = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".part")
        do {
            try FileManager.default.copyItem(at: location, to: kept)
            finished = true
            session.finishTasksAndInvalidate()
            onDone(.success(kept))
        } catch {
            finished = true
            session.finishTasksAndInvalidate()
            onDone(.failure(error))
        }
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        guard !finished, let err = error else { return }
        finished = true
        session.finishTasksAndInvalidate()
        onDone(.failure(err))
    }
}
