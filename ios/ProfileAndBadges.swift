import UIKit
import PhotosUI

class ZoomImageVC: UIViewController, UIScrollViewDelegate {
    private let image: UIImage
    private let caption: String
    private let scroll = UIScrollView()
    private let imageView = UIImageView()

    init(image: UIImage, caption: String) {
        self.image = image
        self.caption = caption
        super.init(nibName: nil, bundle: nil)
    }
    required init?(coder: NSCoder) { fatalError("init(coder:)") }

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = .black
        title = caption

        navigationItem.rightBarButtonItem = UIBarButtonItem(title: "Закрыть", style: .done, target: self, action: #selector(closeSelf))

        scroll.delegate = self
        scroll.minimumZoomScale = 1.0
        scroll.maximumZoomScale = 4.0
        scroll.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(scroll)

        imageView.image = image
        imageView.contentMode = .scaleAspectFit
        imageView.translatesAutoresizingMaskIntoConstraints = false
        scroll.addSubview(imageView)

        NSLayoutConstraint.activate([
            scroll.topAnchor.constraint(equalTo: view.safeAreaLayoutGuide.topAnchor),
            scroll.leadingAnchor.constraint(equalTo: view.leadingAnchor),
            scroll.trailingAnchor.constraint(equalTo: view.trailingAnchor),
            scroll.bottomAnchor.constraint(equalTo: view.bottomAnchor),
            imageView.widthAnchor.constraint(equalTo: scroll.widthAnchor),
            imageView.heightAnchor.constraint(equalTo: scroll.heightAnchor),
            imageView.topAnchor.constraint(equalTo: scroll.topAnchor),
            imageView.bottomAnchor.constraint(equalTo: scroll.bottomAnchor),
            imageView.leadingAnchor.constraint(equalTo: scroll.leadingAnchor),
            imageView.trailingAnchor.constraint(equalTo: scroll.trailingAnchor)
        ])
    }

    func viewForZooming(in scrollView: UIScrollView) -> UIView? { imageView }
    @objc private func closeSelf() { dismiss(animated: true) }
}

class ProfileSheetVC: UIViewController {
    private let handle: String
    private let initialSummary: Object?
    private let onStartChat: ((String, Object?) -> Void)?
    private let stack = UIStackView()
    private let avatar = AvatarView()
    private let nameLabel = makeLabel("", size: 22, weight: .bold)
    private let handleLabel = makeLabel("", size: 14, color: ThemeSpec.muted)
    private let badgesStack = UIStackView()
    private let reviewsStack = UIStackView()

    init(handle: String, summary: Object? = nil, onStartChat: ((String, Object?) -> Void)? = nil) {
        self.handle = handle
        self.initialSummary = summary
        self.onStartChat = onStartChat
        super.init(nibName: nil, bundle: nil)
    }
    required init?(coder: NSCoder) { fatalError("init(coder:)") }

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = ThemeSpec.background
        title = "@" + handle
        navigationItem.rightBarButtonItem = UIBarButtonItem(title: "Закрыть", style: .done, target: self, action: #selector(closeSelf))

        let scroll = UIScrollView()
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
            stack.topAnchor.constraint(equalTo: scroll.topAnchor, constant: 18),
            stack.leadingAnchor.constraint(equalTo: scroll.frameLayoutGuide.leadingAnchor, constant: 16),
            stack.trailingAnchor.constraint(equalTo: scroll.frameLayoutGuide.trailingAnchor, constant: -16),
            stack.bottomAnchor.constraint(equalTo: scroll.bottomAnchor, constant: -24)
        ])

        let headerCard = makeCard()
        let hRow = UIStackView()
        hRow.spacing = 14
        hRow.alignment = .center
        hRow.translatesAutoresizingMaskIntoConstraints = false

        avatar.translatesAutoresizingMaskIntoConstraints = false
        NSLayoutConstraint.activate([
            avatar.widthAnchor.constraint(equalToConstant: 64),
            avatar.heightAnchor.constraint(equalToConstant: 64)
        ])

        let initialName = initialSummary?["name"] as? String ?? handle
        avatar.bind(url: initialSummary?["avatar"] as? String, name: initialName, verified: handle == "dlz10")
        nameLabel.text = initialName
        handleLabel.text = "@" + handle

        let meta = UIStackView(arrangedSubviews: [nameLabel, handleLabel])
        meta.axis = .vertical
        meta.spacing = 3

        hRow.addArrangedSubview(avatar)
        hRow.addArrangedSubview(meta)
        headerCard.addSubview(hRow)
        NSLayoutConstraint.activate([
            hRow.topAnchor.constraint(equalTo: headerCard.topAnchor, constant: 16),
            hRow.leadingAnchor.constraint(equalTo: headerCard.leadingAnchor, constant: 16),
            hRow.trailingAnchor.constraint(equalTo: headerCard.trailingAnchor, constant: -16),
            hRow.bottomAnchor.constraint(equalTo: headerCard.bottomAnchor, constant: -16)
        ])
        stack.addArrangedSubview(headerCard)

        if let chatAction = onStartChat {
            let msgBtn = makeButton("Написать сообщение", symbol: "bubble.left.fill", filled: true) { [weak self] in
                guard let self = self else { return }
                self.dismiss(animated: true) {
                    chatAction(self.handle, self.initialSummary)
                }
            }
            stack.addArrangedSubview(msgBtn)
        }

        let webBtn = makeButton("Открыть на сайте", symbol: "safari") { [weak self] in
            self?.web(home + "/#u=" + (self?.handle ?? ""))
        }
        stack.addArrangedSubview(webBtn)

        let bCard = makeCard()
        badgesStack.axis = .vertical
        badgesStack.spacing = 8
        badgesStack.translatesAutoresizingMaskIntoConstraints = false
        badgesStack.addArrangedSubview(makeLabel("Значки профиля", size: 16, weight: .bold))
        badgesStack.addArrangedSubview(makeLabel("Загрузка…", size: 14, color: ThemeSpec.muted))
        bCard.addSubview(badgesStack)
        NSLayoutConstraint.activate([
            badgesStack.topAnchor.constraint(equalTo: bCard.topAnchor, constant: 16),
            badgesStack.leadingAnchor.constraint(equalTo: bCard.leadingAnchor, constant: 16),
            badgesStack.trailingAnchor.constraint(equalTo: bCard.trailingAnchor, constant: -16),
            badgesStack.bottomAnchor.constraint(equalTo: bCard.bottomAnchor, constant: -16)
        ])
        stack.addArrangedSubview(bCard)

        let rCard = makeCard()
        reviewsStack.axis = .vertical
        reviewsStack.spacing = 8
        reviewsStack.translatesAutoresizingMaskIntoConstraints = false
        reviewsStack.addArrangedSubview(makeLabel("Отзывы пользователя", size: 16, weight: .bold))
        rCard.addSubview(reviewsStack)
        NSLayoutConstraint.activate([
            reviewsStack.topAnchor.constraint(equalTo: rCard.topAnchor, constant: 16),
            reviewsStack.leadingAnchor.constraint(equalTo: rCard.leadingAnchor, constant: 16),
            reviewsStack.trailingAnchor.constraint(equalTo: rCard.trailingAnchor, constant: -16),
            reviewsStack.bottomAnchor.constraint(equalTo: rCard.bottomAnchor, constant: -16)
        ])
        stack.addArrangedSubview(rCard)

        load()
    }

    private func load() {
        Task {
            do {
                let res = try await API.shared.call("/api/store?profile=" + (handle.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? handle), authenticated: false)
                guard let prof = res["profile"] as? Object else { return }
                let pName = prof["name"] as? String ?? handle
                nameLabel.text = pName
                avatar.bind(url: prof["avatar"] as? String, name: pName, verified: prof["verified"] as? Bool == true)

                badgesStack.arrangedSubviews.dropFirst().forEach { $0.removeFromSuperview() }
                let bs = prof["badges"] as? [Object] ?? []
                if bs.isEmpty {
                    badgesStack.addArrangedSubview(makeLabel("Пока нет значков профиля", size: 14, color: ThemeSpec.muted))
                } else {
                    let labels = bs.compactMap { $0["label"] as? String }.joined(separator: " · ")
                    badgesStack.addArrangedSubview(makeLabel(labels, size: 14.5, weight: .semibold, color: ThemeSpec.accent))
                }

                let revs = res["reviews"] as? [Object] ?? []
                reviewsStack.arrangedSubviews.dropFirst().forEach { $0.removeFromSuperview() }
                if revs.isEmpty {
                    reviewsStack.addArrangedSubview(makeLabel("Отзывов пока нет", size: 14, color: ThemeSpec.muted))
                } else {
                    for rv in revs.prefix(5) {
                        let line = "\(rv["appName"] as? String ?? "") · ★\(rv["rating"] as? Int ?? 5)\n\(rv["text"] as? String ?? "")"
                        reviewsStack.addArrangedSubview(makeLabel(line, size: 13.5, color: ThemeSpec.ink))
                    }
                }
            } catch {
                badgesStack.arrangedSubviews.dropFirst().forEach { $0.removeFromSuperview() }
                badgesStack.addArrangedSubview(makeLabel(error.localizedDescription, size: 14, color: ThemeSpec.danger))
            }
        }
    }

    @objc private func closeSelf() { dismiss(animated: true) }
}

class BadgesView: UIViewController {
    private let scroll = UIScrollView()
    private let stack = UIStackView()
    private let codeField = UITextField()
    private let handleField = UITextField()
    private let resultBox = UIStackView()
    private let myBadgesBox = UIStackView()

    override func viewDidLoad() {
        super.viewDidLoad()
        title = "Коды и значки"
        navigationController?.navigationBar.prefersLargeTitles = true
        NotificationCenter.default.addObserver(self, selector: #selector(applyTheme), name: .herstoreThemeChanged, object: nil)
        setupUI()
        applyTheme()
    }

    override func viewWillAppear(_ animated: Bool) {
        super.viewWillAppear(animated)
        loadMyBadges()
    }

    @objc private func applyTheme() {
        view.backgroundColor = ThemeSpec.background
        codeField.backgroundColor = ThemeSpec.surfaceVariant
        codeField.textColor = ThemeSpec.ink
        handleField.backgroundColor = ThemeSpec.surfaceVariant
        handleField.textColor = ThemeSpec.ink
    }

    private func setupUI() {
        scroll.keyboardDismissMode = .interactive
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
            stack.bottomAnchor.constraint(equalTo: scroll.bottomAnchor, constant: -24)
        ])

        // Code Checker Card
        let codeCard = makeCard()
        let cs = UIStackView()
        cs.axis = .vertical
        cs.spacing = 10
        cs.translatesAutoresizingMaskIntoConstraints = false
        cs.addArrangedSubview(makeLabel("Проверка кода значка", size: 18, weight: .bold))
        cs.addArrangedSubview(makeLabel("Вставьте код из @HerDlz10 (для HerMax или HerTok), чтобы посмотреть награду и остаток активаций.", size: 13.5, color: ThemeSpec.muted))

        codeField.placeholder = "Например: HERMAX_VIP_2026"
        codeField.autocapitalizationType = .allCharacters
        codeField.autocorrectionType = .no
        codeField.layer.cornerRadius = 12
        codeField.leftView = UIView(frame: CGRect(x: 0, y: 0, width: 12, height: 1))
        codeField.leftViewMode = .always
        codeField.heightAnchor.constraint(equalToConstant: 44).isActive = true
        cs.addArrangedSubview(codeField)

        let pasteBtn = makeButton("Вставить", symbol: "doc.on.clipboard") { [weak self] in
            if let s = UIPasteboard.general.string {
                self?.codeField.text = s.trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
            }
        }
        let checkBtn = makeButton("Проверить", symbol: "sparkles", filled: true) { [weak self] in
            self?.checkCode()
        }
        let btnRow = UIStackView(arrangedSubviews: [pasteBtn, checkBtn])
        btnRow.spacing = 8
        btnRow.distribution = .fillEqually
        cs.addArrangedSubview(btnRow)

        resultBox.axis = .vertical
        resultBox.spacing = 8
        resultBox.isHidden = true
        cs.addArrangedSubview(resultBox)

        codeCard.addSubview(cs)
        NSLayoutConstraint.activate([
            cs.topAnchor.constraint(equalTo: codeCard.topAnchor, constant: 16),
            cs.leadingAnchor.constraint(equalTo: codeCard.leadingAnchor, constant: 16),
            cs.trailingAnchor.constraint(equalTo: codeCard.trailingAnchor, constant: -16),
            cs.bottomAnchor.constraint(equalTo: codeCard.bottomAnchor, constant: -16)
        ])
        stack.addArrangedSubview(codeCard)

        // Profile Search Card
        let pCard = makeCard()
        let ps = UIStackView()
        ps.axis = .vertical
        ps.spacing = 10
        ps.translatesAutoresizingMaskIntoConstraints = false
        ps.addArrangedSubview(makeLabel("Профиль и значки пользователя", size: 18, weight: .bold))

        handleField.placeholder = "@юзернейм (например @dlz10)"
        handleField.autocapitalizationType = .none
        handleField.autocorrectionType = .no
        handleField.layer.cornerRadius = 12
        handleField.leftView = UIView(frame: CGRect(x: 0, y: 0, width: 12, height: 1))
        handleField.leftViewMode = .always
        handleField.heightAnchor.constraint(equalToConstant: 44).isActive = true
        ps.addArrangedSubview(handleField)

        let openProfile = makeButton("Показать профиль", symbol: "person.text.rectangle") { [weak self] in
            guard let self = self else { return }
            let h = (self.handleField.text ?? "").trimmingCharacters(in: .whitespacesAndNewlines).replacingOccurrences(of: "@", with: "").lowercased()
            guard h.range(of: "^[a-z0-9_]{3,64}$", options: .regularExpression) != nil else {
                self.showError(APIError("Введите корректный @юзернейм"))
                return
            }
            let vc = ProfileSheetVC(handle: h)
            self.present(UINavigationController(rootViewController: vc), animated: true)
        }
        ps.addArrangedSubview(openProfile)
        pCard.addSubview(ps)
        NSLayoutConstraint.activate([
            ps.topAnchor.constraint(equalTo: pCard.topAnchor, constant: 16),
            ps.leadingAnchor.constraint(equalTo: pCard.leadingAnchor, constant: 16),
            ps.trailingAnchor.constraint(equalTo: pCard.trailingAnchor, constant: -16),
            ps.bottomAnchor.constraint(equalTo: pCard.bottomAnchor, constant: -16)
        ])
        stack.addArrangedSubview(pCard)

        // My Badges
        let mCard = makeCard()
        myBadgesBox.axis = .vertical
        myBadgesBox.spacing = 8
        myBadgesBox.translatesAutoresizingMaskIntoConstraints = false
        mCard.addSubview(myBadgesBox)
        NSLayoutConstraint.activate([
            myBadgesBox.topAnchor.constraint(equalTo: mCard.topAnchor, constant: 16),
            myBadgesBox.leadingAnchor.constraint(equalTo: mCard.leadingAnchor, constant: 16),
            myBadgesBox.trailingAnchor.constraint(equalTo: mCard.trailingAnchor, constant: -16),
            myBadgesBox.bottomAnchor.constraint(equalTo: mCard.bottomAnchor, constant: -16)
        ])
        stack.addArrangedSubview(mCard)
    }

    func inspectRedeem(code: String) {
        codeField.text = code.uppercased()
        checkCode()
    }

    private func checkCode() {
        let raw = (codeField.text ?? "").trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
        guard raw.range(of: "^[A-Z0-9_-]{4,64}$", options: .regularExpression) != nil else {
            showError(APIError("Укажите корректный код"))
            return
        }
        Task {
            do {
                let res = try await API.shared.call("/api/redeem?code=" + (raw.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? raw), authenticated: false)
                resultBox.arrangedSubviews.forEach { $0.removeFromSuperview() }
                resultBox.isHidden = false
                resultBox.addArrangedSubview(makeLabel(res["title_ru"] as? String ?? "Значок", size: 17, weight: .bold))
                if let about = res["about_ru"] as? String, !about.isEmpty {
                    resultBox.addArrangedSubview(makeLabel(about, size: 13.5, color: ThemeSpec.muted))
                }
                let rem = res["remaining"] as? Int ?? 0
                let max = res["max"] as? Int ?? 1
                resultBox.addArrangedSubview(makeLabel("Пресеты: \(res["presets"] as? String ?? "") · Осталось \(rem) из \(max)", size: 13, weight: .semibold, color: rem > 0 ? ThemeSpec.success : ThemeSpec.danger))
                resultBox.addArrangedSubview(makeButton("Копировать код", symbol: "doc.on.doc") { [weak self] in
                    UIPasteboard.general.string = raw
                    self?.showToast("Код скопирован")
                })
                resultBox.addArrangedSubview(makeButton("Страница активации на сайте", symbol: "safari") { [weak self] in
                    self?.web(home + "/#redeem=" + raw)
                })
            } catch {
                showError(error)
            }
        }
    }

    private func loadMyBadges() {
        myBadgesBox.arrangedSubviews.forEach { $0.removeFromSuperview() }
        myBadgesBox.addArrangedSubview(makeLabel("Мои значки", size: 17, weight: .bold))
        Task {
            guard await API.shared.loggedIn() else {
                myBadgesBox.addArrangedSubview(makeLabel("Войдите в профиль, чтобы увидеть ваши значки HerStore.", size: 14, color: ThemeSpec.muted))
                return
            }
            let handle = (await API.shared.user())["handle"] as? String ?? ""
            guard !handle.isEmpty else { return }
            do {
                let res = try await API.shared.call("/api/store?profile=" + handle, authenticated: false)
                let bs = (res["profile"] as? Object)?["badges"] as? [Object] ?? []
                if bs.isEmpty {
                    myBadgesBox.addArrangedSubview(makeLabel("Пока нет выданных значков.", size: 14, color: ThemeSpec.muted))
                } else {
                    let text = bs.compactMap { $0["label"] as? String }.joined(separator: " · ")
                    myBadgesBox.addArrangedSubview(makeLabel(text, size: 14.5, weight: .semibold, color: ThemeSpec.accent))
                }
            } catch {}
        }
    }
}

class AccountView: UITableViewController, PHPickerViewControllerDelegate {
    private var loggedIn = false
    private var user: Object = [:]
    private var preferences: Object = [:]
    private var sessions: [Object] = []

    init() { super.init(style: .insetGrouped) }
    required init?(coder: NSCoder) { fatalError("init(coder:)") }

    override func viewDidLoad() {
        super.viewDidLoad()
        title = "Профиль"
        navigationController?.navigationBar.prefersLargeTitles = true
        NotificationCenter.default.addObserver(self, selector: #selector(reloadAll), name: .herstoreThemeChanged, object: nil)
        NotificationCenter.default.addObserver(self, selector: #selector(reloadAll), name: .herstoreSessionChanged, object: nil)
    }

    override func viewWillAppear(_ animated: Bool) {
        super.viewWillAppear(animated)
        reloadAll()
    }

    @objc private func reloadAll() {
        tableView.backgroundColor = ThemeSpec.background
        Task {
            loggedIn = await API.shared.loggedIn()
            if loggedIn {
                user = await API.shared.user()
                do {
                    let store = try await API.shared.call("/api/store")
                    preferences = store["preferences"] as? Object ?? [:]
                    let auth = try await API.shared.call("/api/app-auth")
                    sessions = auth["sessions"] as? [Object] ?? []
                } catch {}
            } else {
                user = [:]
                preferences = [:]
                sessions = []
            }
            tableView.reloadData()
        }
    }

    override func numberOfSections(in tableView: UITableView) -> Int {
        loggedIn ? 4 : 2
    }

    override func tableView(_ tableView: UITableView, numberOfRowsInSection section: Int) -> Int {
        if !loggedIn {
            return section == 0 ? 1 : 3
        }
        switch section {
        case 0: return 3 // Profile header, edit name/avatar, open web
        case 1: return 2 // Message privacy, update notifications / sideload guide
        case 2: return 2 // Theme mode, accent palette
        default: return max(1, sessions.count + 1)
        }
    }

    override func tableView(_ tableView: UITableView, titleForHeaderInSection section: Int) -> String? {
        if !loggedIn {
            return section == 0 ? "Аккаунт HerStore" : "Оформление и приложение · \(appVersion)"
        }
        switch section {
        case 0: return "Профиль HerStore \(appVersion)"
        case 1: return "Приватность и IPA"
        case 2: return "Оформление Material You"
        default: return "Подключённые устройства"
        }
    }

    override func tableView(_ tableView: UITableView, cellForRowAt path: IndexPath) -> UITableViewCell {
        let cell = UITableViewCell(style: .subtitle, reuseIdentifier: nil)
        cell.backgroundColor = ThemeSpec.surface
        cell.textLabel?.numberOfLines = 0
        cell.detailTextLabel?.numberOfLines = 0
        cell.textLabel?.textColor = ThemeSpec.ink
        cell.detailTextLabel?.textColor = ThemeSpec.muted

        if !loggedIn {
            if path.section == 0 {
                cell.textLabel?.text = "Войти через браузер"
                cell.textLabel?.textColor = ThemeSpec.accent
                cell.textLabel?.font = .boldSystemFont(ofSize: 16)
                cell.detailTextLabel?.text = "Откроются личные сообщения, отзывы и котики-аватары"
                cell.imageView?.image = UIImage(systemName: "person.crop.circle.badge.plus")
                cell.accessoryType = .disclosureIndicator
            } else if path.row == 0 {
                cell.textLabel?.text = "Режим темы"
                cell.detailTextLabel?.text = ThemeSpec.modes.first { $0.key == ThemeSpec.modeKey }?.name
                cell.accessoryType = .disclosureIndicator
            } else if path.row == 1 {
                cell.textLabel?.text = "Цвет акцента"
                cell.detailTextLabel?.text = ThemeSpec.seed().name
                cell.accessoryType = .disclosureIndicator
            } else {
                cell.textLabel?.text = "Установка и sideload IPA"
                cell.detailTextLabel?.text = "AltStore / SideStore · Конфиденциальность"
                cell.accessoryType = .disclosureIndicator
            }
            return cell
        }

        switch path.section {
        case 0:
            if path.row == 0 {
                let name = user["name"] as? String ?? "Профиль"
                let handle = user["handle"] as? String ?? ""
                cell.textLabel?.text = name
                cell.textLabel?.font = .boldSystemFont(ofSize: 18)
                cell.detailTextLabel?.text = "@" + handle
                let av = AvatarView(frame: CGRect(x: 0, y: 0, width: 46, height: 46))
                av.bind(url: user["avatar"] as? String, name: name, verified: handle == "dlz10")
                cell.accessoryView = av
            } else if path.row == 1 {
                cell.textLabel?.text = "Изменить имя и аватар"
                cell.textLabel?.textColor = ThemeSpec.accent
                cell.imageView?.image = UIImage(systemName: "cat.fill") ?? UIImage(systemName: "sparkles")
                cell.accessoryType = .disclosureIndicator
            } else {
                cell.textLabel?.text = "Открыть мой профиль на сайте"
                cell.accessoryType = .disclosureIndicator
            }
        case 1:
            if path.row == 0 {
                let pol = preferences["messagePolicy"] as? String ?? "everyone"
                let polLabel = pol == "initiated" ? "После моего сообщения" : pol == "none" ? "Никто" : "Все пользователи"
                cell.textLabel?.text = "Кто может писать мне"
                cell.detailTextLabel?.text = polLabel
                cell.accessoryType = .disclosureIndicator
            } else {
                cell.textLabel?.text = "Установка IPA и обновления"
                cell.detailTextLabel?.text = "Проверка версий при запуске · AltStore / SideStore"
                cell.accessoryType = .disclosureIndicator
            }
        case 2:
            if path.row == 0 {
                cell.textLabel?.text = "Режим темы"
                cell.detailTextLabel?.text = ThemeSpec.modes.first { $0.key == ThemeSpec.modeKey }?.name
                cell.accessoryType = .disclosureIndicator
            } else {
                cell.textLabel?.text = "Цвет акцента Material You"
                cell.detailTextLabel?.text = ThemeSpec.seed().name
                cell.accessoryType = .disclosureIndicator
            }
        default:
            if path.row < sessions.count {
                let s = sessions[path.row]
                cell.textLabel?.text = s["device"] as? String
                cell.detailTextLabel?.text = s["current"] as? Bool == true ? "Текущее устройство" : "Нажмите, чтобы отключить"
            } else {
                cell.textLabel?.text = "Выйти из аккаунта"
                cell.textLabel?.textColor = ThemeSpec.danger
            }
        }
        return cell
    }

    override func tableView(_ tableView: UITableView, didSelectRowAt path: IndexPath) {
        tableView.deselectRow(at: path, animated: true)
        if !loggedIn {
            if path.section == 0 { startBrowserLogin() }
            else if path.row == 0 { pickThemeMode() }
            else if path.row == 1 { pickSeedPalette() }
            else { showSideloadHelp() }
            return
        }

        switch path.section {
        case 0:
            if path.row == 0 {
                let h = user["handle"] as? String ?? ""
                present(UINavigationController(rootViewController: ProfileSheetVC(handle: h)), animated: true)
            } else if path.row == 1 {
                openProfileEditor()
            } else {
                web(home + "/#u=" + (user["handle"] as? String ?? ""))
            }
        case 1:
            if path.row == 0 { pickMessagePolicy() }
            else { showSideloadHelp() }
        case 2:
            if path.row == 0 { pickThemeMode() }
            else { pickSeedPalette() }
        default:
            if path.row < sessions.count {
                let s = sessions[path.row]
                guard s["current"] as? Bool != true, let id = s["id"] as? String else { return }
                let alert = UIAlertController(title: "Отключить устройство?", message: s["device"] as? String, preferredStyle: .alert)
                alert.addAction(UIAlertAction(title: "Отключить", style: .destructive) { _ in
                    Task {
                        do {
                            _ = try await API.shared.call("/api/app-auth", ["action": "revoke", "id": id])
                            self.reloadAll()
                        } catch { self.showError(error) }
                    }
                })
                alert.addAction(UIAlertAction(title: "Отмена", style: .cancel))
                present(alert, animated: true)
            } else {
                let alert = UIAlertController(title: "Выйти из HerStore?", message: nil, preferredStyle: .alert)
                alert.addAction(UIAlertAction(title: "Выйти", style: .destructive) { _ in
                    Task {
                        do {
                            let id = await API.shared.sessionID()
                            _ = try await API.shared.call("/api/app-auth", ["action": "revoke", "id": id])
                            await API.shared.clear()
                            NotificationCenter.default.post(name: .herstoreSessionChanged, object: nil)
                            self.reloadAll()
                        } catch { self.showError(error) }
                    }
                })
                alert.addAction(UIAlertAction(title: "Отмена", style: .cancel))
                present(alert, animated: true)
            }
        }
    }

    private func pickThemeMode() {
        let alert = UIAlertController(title: "Режим темы", message: nil, preferredStyle: .actionSheet)
        for m in ThemeSpec.modes {
            alert.addAction(UIAlertAction(title: m.name, style: .default) { _ in
                ThemeSpec.modeKey = m.key
                self.view.window?.overrideUserInterfaceStyle = ThemeSpec.uiStyle
                NotificationCenter.default.post(name: .herstoreThemeChanged, object: nil)
            })
        }
        alert.addAction(UIAlertAction(title: "Отмена", style: .cancel))
        present(alert, animated: true)
    }

    private func pickSeedPalette() {
        let alert = UIAlertController(title: "Цвет акцента", message: nil, preferredStyle: .actionSheet)
        for s in ThemeSpec.seeds {
            alert.addAction(UIAlertAction(title: s.name, style: .default) { _ in
                ThemeSpec.seedKey = s.key
                self.view.window?.tintColor = ThemeSpec.accent
                NotificationCenter.default.post(name: .herstoreThemeChanged, object: nil)
            })
        }
        alert.addAction(UIAlertAction(title: "Отмена", style: .cancel))
        present(alert, animated: true)
    }

    private func pickMessagePolicy() {
        let alert = UIAlertController(title: "Кто может писать мне", message: nil, preferredStyle: .actionSheet)
        let choices: [(String, String)] = [
            ("everyone", "Все пользователи"),
            ("initiated", "После моего первого сообщения"),
            ("none", "Никто")
        ]
        for (val, label) in choices {
            alert.addAction(UIAlertAction(title: label, style: .default) { _ in
                Task {
                    do {
                        _ = try await API.shared.call("/api/store", ["messagePolicy": val])
                        self.reloadAll()
                    } catch { self.showError(error) }
                }
            })
        }
        alert.addAction(UIAlertAction(title: "Отмена", style: .cancel))
        present(alert, animated: true)
    }

    private func showSideloadHelp() {
        let alert = UIAlertController(title: "iPhone (.ipa) и Sideload", message: "HerStore для iOS устанавливается через AltStore или SideStore без джейлбрейка. Подписки на версии проверяются автоматически при открытии каталога.", preferredStyle: .alert)
        alert.addAction(UIAlertAction(title: "Релизы на GitHub", style: .default) { _ in
            self.web("https://github.com/10dlz/HerStore/releases")
        })
        alert.addAction(UIAlertAction(title: "Конфиденциальность", style: .default) { _ in
            self.web(home + "/#privacy")
        })
        alert.addAction(UIAlertAction(title: "Закрыть", style: .cancel))
        present(alert, animated: true)
    }

    private func openProfileEditor() {
        let alert = UIAlertController(title: "Редактировать профиль", message: nil, preferredStyle: .actionSheet)
        alert.addAction(UIAlertAction(title: "Изменить отображаемое имя", style: .default) { _ in self.editDisplayName() })
        let cats: [(String, String)] = [
            ("Лаванда (Котик)", "assets/cats/kitty_h_lavender.webp"),
            ("Тёмный (Котик)", "assets/cats/kitty_h_dark.webp"),
            ("Музыка (Котик)", "assets/cats/kitty_music_purple.webp"),
            ("Почта (Котик)", "assets/cats/kitty_send_purple.webp")
        ]
        for (title, path) in cats {
            alert.addAction(UIAlertAction(title: "Аватар: " + title, style: .default) { _ in
                self.patchProfile(["avatar": path])
            })
        }
        alert.addAction(UIAlertAction(title: "Выбрать фото из галереи", style: .default) { _ in
            var cfg = PHPickerConfiguration()
            cfg.filter = .images
            cfg.selectionLimit = 1
            let picker = PHPickerViewController(configuration: cfg)
            picker.delegate = self
            self.present(picker, animated: true)
        })
        alert.addAction(UIAlertAction(title: "Отмена", style: .cancel))
        present(alert, animated: true)
    }

    private func editDisplayName() {
        let alert = UIAlertController(title: "Отображаемое имя", message: nil, preferredStyle: .alert)
        alert.addTextField { $0.text = self.user["name"] as? String }
        alert.addAction(UIAlertAction(title: "Сохранить", style: .default) { _ in
            let next = (alert.textFields?.first?.text ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
            guard next.count >= 2 && next.count <= 40 else {
                self.showError(APIError("Имя должно быть от 2 до 40 символов"))
                return
            }
            self.patchProfile(["name": next])
        })
        alert.addAction(UIAlertAction(title: "Отмена", style: .cancel))
        present(alert, animated: true)
    }

    private func patchProfile(_ payload: Object) {
        var body = payload
        body["action"] = "profile"
        Task {
            do {
                let res = try await API.shared.call("/api/store", body)
                if let u = res["user"] as? Object { try await API.shared.updateUser(u) }
                self.reloadAll()
                self.showToast("Профиль обновлён")
            } catch { self.showError(error) }
        }
    }

    func picker(_ picker: PHPickerViewController, didFinishPicking results: [PHPickerResult]) {
        picker.dismiss(animated: true)
        guard let provider = results.first?.itemProvider, provider.canLoadObject(ofClass: UIImage.self) else { return }
        provider.loadObject(ofClass: UIImage.self) { [weak self] obj, _ in
            guard let self = self, let image = obj as? UIImage else { return }
            let size = image.size
            let scale = min(1, 512 / max(size.width, size.height))
            let target = CGSize(width: max(1, floor(size.width * scale)), height: max(1, floor(size.height * scale)))
            let fmt = UIGraphicsImageRendererFormat(); fmt.scale = 1; fmt.opaque = true
            let rendered = UIGraphicsImageRenderer(size: target, format: fmt).image { ctx in
                UIColor.white.setFill(); ctx.fill(CGRect(origin: .zero, size: target))
                image.draw(in: CGRect(origin: .zero, size: target))
            }
            var jpeg: Data?
            for q in stride(from: CGFloat(0.84), through: CGFloat(0.25), by: -0.12) {
                jpeg = rendered.jpegData(compressionQuality: q)
                if (jpeg?.count ?? Int.max) < 120000 { break }
            }
            guard let bytes = jpeg, bytes.count < 120000 else { return }
            let dataUrl = "data:image/jpeg;base64," + bytes.base64EncodedString()
            DispatchQueue.main.async { self.patchProfile(["avatar": dataUrl]) }
        }
    }
}
