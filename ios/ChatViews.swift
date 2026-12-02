import UIKit
import PhotosUI

class InboxView: UIViewController, UITableViewDataSource, UITableViewDelegate, UISearchResultsUpdating {
    private let table = UITableView(frame: .zero, style: .plain)
    private let search = UISearchController(searchResultsController: nil)
    private let filterSeg = UISegmentedControl(items: ["Все", "Непрочитанные", "Блок"])
    private let peopleRow = UIStackView()
    private let peopleScroll = UIScrollView()
    private let loginCover = UIView()

    private var conversations: [Object] = []
    private var people: [Object] = []
    private var myHandle = ""
    private var timer: Timer?

    override func viewDidLoad() {
        super.viewDidLoad()
        title = "Сообщения"
        navigationController?.navigationBar.prefersLargeTitles = true
        navigationItem.rightBarButtonItem = UIBarButtonItem(image: UIImage(systemName: "square.and.pencil"), style: .plain, target: self, action: #selector(newChat))
        NotificationCenter.default.addObserver(self, selector: #selector(applyTheme), name: .herstoreThemeChanged, object: nil)
        NotificationCenter.default.addObserver(self, selector: #selector(refresh), name: .herstoreSessionChanged, object: nil)

        search.searchResultsUpdater = self
        search.obscuresBackgroundDuringPresentation = false
        search.searchBar.placeholder = "@юзернейм или имя"
        navigationItem.searchController = search

        let topPanel = UIView(frame: CGRect(x: 0, y: 0, width: 320, height: 158))
        let topStack = UIStackView()
        topStack.axis = .vertical
        topStack.spacing = 10
        topStack.translatesAutoresizingMaskIntoConstraints = false

        peopleScroll.showsHorizontalScrollIndicator = false
        peopleRow.spacing = 10
        peopleRow.translatesAutoresizingMaskIntoConstraints = false
        peopleScroll.addSubview(peopleRow)
        NSLayoutConstraint.activate([
            peopleRow.topAnchor.constraint(equalTo: peopleScroll.topAnchor),
            peopleRow.bottomAnchor.constraint(equalTo: peopleScroll.bottomAnchor),
            peopleRow.leadingAnchor.constraint(equalTo: peopleScroll.leadingAnchor, constant: 16),
            peopleRow.trailingAnchor.constraint(equalTo: peopleScroll.trailingAnchor, constant: -16),
            peopleRow.heightAnchor.constraint(equalTo: peopleScroll.heightAnchor),
            peopleScroll.heightAnchor.constraint(equalToConstant: 92)
        ])

        filterSeg.selectedSegmentIndex = 0
        filterSeg.addTarget(self, action: #selector(filterChanged), for: .valueChanged)
        let segWrap = UIView()
        filterSeg.translatesAutoresizingMaskIntoConstraints = false
        segWrap.addSubview(filterSeg)
        NSLayoutConstraint.activate([
            filterSeg.topAnchor.constraint(equalTo: segWrap.topAnchor),
            filterSeg.bottomAnchor.constraint(equalTo: segWrap.bottomAnchor, constant: -6),
            filterSeg.leadingAnchor.constraint(equalTo: segWrap.leadingAnchor, constant: 16),
            filterSeg.trailingAnchor.constraint(equalTo: segWrap.trailingAnchor, constant: -16)
        ])

        topStack.addArrangedSubview(peopleScroll)
        topStack.addArrangedSubview(segWrap)
        topPanel.addSubview(topStack)
        NSLayoutConstraint.activate([
            topStack.topAnchor.constraint(equalTo: topPanel.topAnchor, constant: 6),
            topStack.leadingAnchor.constraint(equalTo: topPanel.leadingAnchor),
            topStack.trailingAnchor.constraint(equalTo: topPanel.trailingAnchor),
            topStack.bottomAnchor.constraint(equalTo: topPanel.bottomAnchor)
        ])

        table.tableHeaderView = topPanel
        table.dataSource = self
        table.delegate = self
        table.separatorStyle = .none
        table.register(ConversationCell.self, forCellReuseIdentifier: "conv")
        let rc = UIRefreshControl()
        rc.addTarget(self, action: #selector(refresh), for: .valueChanged)
        table.refreshControl = rc
        table.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(table)

        setupLoginCover()
        NSLayoutConstraint.activate([
            table.topAnchor.constraint(equalTo: view.topAnchor),
            table.leadingAnchor.constraint(equalTo: view.leadingAnchor),
            table.trailingAnchor.constraint(equalTo: view.trailingAnchor),
            table.bottomAnchor.constraint(equalTo: view.bottomAnchor),
            loginCover.topAnchor.constraint(equalTo: view.safeAreaLayoutGuide.topAnchor),
            loginCover.leadingAnchor.constraint(equalTo: view.leadingAnchor),
            loginCover.trailingAnchor.constraint(equalTo: view.trailingAnchor),
            loginCover.bottomAnchor.constraint(equalTo: view.safeAreaLayoutGuide.bottomAnchor)
        ])
        applyTheme()
    }

    private func setupLoginCover() {
        loginCover.isHidden = true
        loginCover.translatesAutoresizingMaskIntoConstraints = false
        let card = makeCard()
        card.translatesAutoresizingMaskIntoConstraints = false
        let st = UIStackView(arrangedSubviews: [
            makeLabel("Личные сообщения HerStore", size: 22, weight: .bold),
            makeLabel("Войдите в аккаунт через браузер — можно писать @dlz10 и другим пользователям, отправлять фото и отвечать на сообщения.", size: 15, color: ThemeSpec.muted),
            makeButton("Войти через браузер", symbol: "arrow.up.right.square", filled: true) { [weak self] in
                self?.startBrowserLogin()
            }
        ])
        st.axis = .vertical
        st.spacing = 14
        st.translatesAutoresizingMaskIntoConstraints = false
        card.addSubview(st)
        loginCover.addSubview(card)
        NSLayoutConstraint.activate([
            st.topAnchor.constraint(equalTo: card.topAnchor, constant: 20),
            st.leadingAnchor.constraint(equalTo: card.leadingAnchor, constant: 20),
            st.trailingAnchor.constraint(equalTo: card.trailingAnchor, constant: -20),
            st.bottomAnchor.constraint(equalTo: card.bottomAnchor, constant: -20),
            card.leadingAnchor.constraint(equalTo: loginCover.leadingAnchor, constant: 18),
            card.trailingAnchor.constraint(equalTo: loginCover.trailingAnchor, constant: -18),
            card.centerYAnchor.constraint(equalTo: loginCover.centerYAnchor)
        ])
        view.addSubview(loginCover)
    }

    @objc private func applyTheme() {
        view.backgroundColor = ThemeSpec.background
        table.backgroundColor = ThemeSpec.background
        loginCover.backgroundColor = ThemeSpec.background
        table.reloadData()
    }

    override func viewWillAppear(_ animated: Bool) {
        super.viewWillAppear(animated)
        refresh()
    }

    override func viewDidAppear(_ animated: Bool) {
        super.viewDidAppear(animated)
        timer = Timer.scheduledTimer(withTimeInterval: 4.5, repeats: true) { [weak self] _ in
            if UIApplication.shared.applicationState == .active { self?.refresh() }
        }
    }

    override func viewDidDisappear(_ animated: Bool) {
        super.viewDidDisappear(animated)
        timer?.invalidate()
        timer = nil
    }

    @objc private func filterChanged() { table.reloadData() }
    func updateSearchResults(for searchController: UISearchController) {
        paintPeople()
        table.reloadData()
    }

    @objc private func refresh() {
        Task {
            defer { table.refreshControl?.endRefreshing() }
            let logged = await API.shared.loggedIn()
            loginCover.isHidden = logged
            navigationItem.rightBarButtonItem?.isEnabled = logged
            guard logged else {
                NotificationCenter.default.post(name: .herstoreUnreadChanged, object: nil, userInfo: ["count": 0])
                return
            }
            myHandle = ((await API.shared.user())["handle"] as? String ?? "").lowercased()
            async let msgTask = API.shared.call("/api/messages")
            async let pplTask = API.shared.call("/api/store?people=", authenticated: false)
            do {
                let data = try await msgTask
                conversations = data["conversations"] as? [Object] ?? []
                let unreadTotal = conversations.reduce(0) { sum, item in
                    guard item["unread"] as? Bool == true else { return sum }
                    return sum + max(1, item["unreadCount"] as? Int ?? 1)
                }
                NotificationCenter.default.post(name: .herstoreUnreadChanged, object: nil, userInfo: ["count": unreadTotal])
                table.reloadData()
            } catch {}
            if let pData = try? await pplTask {
                people = pData["users"] as? [Object] ?? []
                paintPeople()
            }
        }
    }

    private func paintPeople() {
        peopleRow.arrangedSubviews.forEach { $0.removeFromSuperview() }
        let q = (search.searchBar.text ?? "").trimmingCharacters(in: .whitespacesAndNewlines).replacingOccurrences(of: "@", with: "").lowercased()
        let matching = people.filter { u in
            let h = (u["handle"] as? String ?? "").lowercased()
            let n = (u["name"] as? String ?? "").lowercased()
            if h == myHandle { return false }
            return q.isEmpty || h.contains(q) || n.contains(q)
        }
        for u in matching.prefix(14) {
            let h = u["handle"] as? String ?? ""
            let n = u["name"] as? String ?? h
            let chip = UIControl()
            chip.backgroundColor = ThemeSpec.surface
            chip.layer.cornerRadius = 16
            chip.layer.borderWidth = 0.75
            chip.layer.borderColor = ThemeSpec.outline.cgColor
            chip.widthAnchor.constraint(equalToConstant: 86).isActive = true

            let av = AvatarView()
            av.bind(url: u["avatar"] as? String, name: n, verified: u["verified"] as? Bool == true || h == "dlz10")
            av.translatesAutoresizingMaskIntoConstraints = false
            av.widthAnchor.constraint(equalToConstant: 42).isActive = true
            av.heightAnchor.constraint(equalToConstant: 42).isActive = true

            let lbl = makeLabel(n, size: 12, weight: .semibold)
            lbl.numberOfLines = 1
            lbl.textAlignment = .center
            let hl = makeLabel("@" + h, size: 10.5, color: ThemeSpec.muted)
            hl.numberOfLines = 1
            hl.textAlignment = .center

            let st = UIStackView(arrangedSubviews: [av, lbl, hl])
            st.axis = .vertical
            st.alignment = .center
            st.spacing = 3
            st.isUserInteractionEnabled = false
            st.translatesAutoresizingMaskIntoConstraints = false
            chip.addSubview(st)
            NSLayoutConstraint.activate([
                st.topAnchor.constraint(equalTo: chip.topAnchor, constant: 8),
                st.leadingAnchor.constraint(equalTo: chip.leadingAnchor, constant: 6),
                st.trailingAnchor.constraint(equalTo: chip.trailingAnchor, constant: -6),
                st.bottomAnchor.constraint(equalTo: chip.bottomAnchor, constant: -8)
            ])
            chip.addAction(UIAction { [weak self] _ in
                let sheet = ProfileSheetVC(handle: h, summary: u) { [weak self] targetHandle, summary in
                    self?.navigationController?.pushViewController(ChatView(peer: targetHandle, knownPeer: summary), animated: true)
                }
                self?.present(UINavigationController(rootViewController: sheet), animated: true)
            }, for: .touchUpInside)
            peopleRow.addArrangedSubview(chip)
        }
    }

    private func visibleConversations() -> [Object] {
        let q = (search.searchBar.text ?? "").trimmingCharacters(in: .whitespacesAndNewlines).replacingOccurrences(of: "@", with: "").lowercased()
        return conversations.filter { item in
            let blocked = item["blockedByMe"] as? Bool == true
            let unread = item["unread"] as? Bool == true
            if filterSeg.selectedSegmentIndex == 0 && blocked { return false }
            if filterSeg.selectedSegmentIndex == 1 && (!unread || blocked) { return false }
            if filterSeg.selectedSegmentIndex == 2 && !blocked { return false }
            let peer = item["peer"] as? Object ?? [:]
            let h = (peer["handle"] as? String ?? "").lowercased()
            let n = (peer["name"] as? String ?? "").lowercased()
            return q.isEmpty || h.contains(q) || n.contains(q)
        }
    }

    @objc private func newChat() {
        let alert = UIAlertController(title: "Новый диалог", message: "Укажите @юзернейм собеседника. До ответа можно отправить 3 сообщения.", preferredStyle: .alert)
        alert.addTextField {
            $0.placeholder = "@юзернейм"
            $0.autocapitalizationType = .none
            $0.autocorrectionType = .no
        }
        alert.addAction(UIAlertAction(title: "Открыть", style: .default) { _ in
            let h = (alert.textFields?.first?.text ?? "").trimmingCharacters(in: .whitespacesAndNewlines).replacingOccurrences(of: "@", with: "").lowercased()
            guard h.range(of: "^[a-z0-9_]{3,64}$", options: .regularExpression) != nil else {
                self.showError(APIError("Укажите корректный @юзернейм"))
                return
            }
            self.navigationController?.pushViewController(ChatView(peer: h, knownPeer: nil), animated: true)
        })
        alert.addAction(UIAlertAction(title: "Отмена", style: .cancel))
        present(alert, animated: true)
    }

    func tableView(_ tableView: UITableView, numberOfRowsInSection section: Int) -> Int {
        visibleConversations().count
    }

    func tableView(_ tableView: UITableView, cellForRowAt path: IndexPath) -> UITableViewCell {
        let cell = tableView.dequeueReusableCell(withIdentifier: "conv", for: path) as! ConversationCell
        cell.configure(with: visibleConversations()[path.row])
        return cell
    }

    func tableView(_ tableView: UITableView, didSelectRowAt path: IndexPath) {
        tableView.deselectRow(at: path, animated: true)
        let item = visibleConversations()[path.row]
        let peer = item["peer"] as? Object ?? [:]
        navigationController?.pushViewController(ChatView(peer: peer["handle"] as? String ?? "", knownPeer: peer), animated: true)
    }
}

class ConversationCell: UITableViewCell {
    private let card = makeCard()
    private let avatar = AvatarView()
    private let titleLbl = makeLabel("", size: 16, weight: .bold)
    private let timeLbl = makeLabel("", size: 12, color: ThemeSpec.muted)
    private let previewLbl = makeLabel("", size: 13.5, color: ThemeSpec.muted)
    private let badgeLbl = makeLabel("", size: 12, weight: .bold, color: .white)
    private let badgeWrap = UIView()

    override init(style: UITableViewCell.CellStyle, reuseIdentifier: String?) {
        super.init(style: style, reuseIdentifier: reuseIdentifier)
        selectionStyle = .none
        backgroundColor = .clear
        contentView.backgroundColor = .clear

        card.translatesAutoresizingMaskIntoConstraints = false
        contentView.addSubview(card)

        avatar.translatesAutoresizingMaskIntoConstraints = false
        badgeWrap.layer.cornerRadius = 11
        badgeWrap.translatesAutoresizingMaskIntoConstraints = false
        badgeLbl.translatesAutoresizingMaskIntoConstraints = false
        badgeWrap.addSubview(badgeLbl)

        titleLbl.numberOfLines = 1
        previewLbl.numberOfLines = 1
        timeLbl.setContentHuggingPriority(.required, for: .horizontal)

        let top = UIStackView(arrangedSubviews: [titleLbl, timeLbl])
        top.spacing = 8
        let bot = UIStackView(arrangedSubviews: [previewLbl, badgeWrap])
        bot.spacing = 8
        let mid = UIStackView(arrangedSubviews: [top, bot])
        mid.axis = .vertical
        mid.spacing = 4

        let row = UIStackView(arrangedSubviews: [avatar, mid])
        row.spacing = 12
        row.alignment = .center
        row.translatesAutoresizingMaskIntoConstraints = false
        card.addSubview(row)

        NSLayoutConstraint.activate([
            card.topAnchor.constraint(equalTo: contentView.topAnchor, constant: 4),
            card.bottomAnchor.constraint(equalTo: contentView.bottomAnchor, constant: -5),
            card.leadingAnchor.constraint(equalTo: contentView.leadingAnchor, constant: 16),
            card.trailingAnchor.constraint(equalTo: contentView.trailingAnchor, constant: -16),
            avatar.widthAnchor.constraint(equalToConstant: 48),
            avatar.heightAnchor.constraint(equalToConstant: 48),
            badgeLbl.topAnchor.constraint(equalTo: badgeWrap.topAnchor, constant: 3),
            badgeLbl.bottomAnchor.constraint(equalTo: badgeWrap.bottomAnchor, constant: -3),
            badgeLbl.leadingAnchor.constraint(equalTo: badgeWrap.leadingAnchor, constant: 7),
            badgeLbl.trailingAnchor.constraint(equalTo: badgeWrap.trailingAnchor, constant: -7),
            row.topAnchor.constraint(equalTo: card.topAnchor, constant: 12),
            row.bottomAnchor.constraint(equalTo: card.bottomAnchor, constant: -12),
            row.leadingAnchor.constraint(equalTo: card.leadingAnchor, constant: 12),
            row.trailingAnchor.constraint(equalTo: card.trailingAnchor, constant: -12)
        ])
    }

    required init?(coder: NSCoder) { fatalError("init(coder:)") }

    func configure(with item: Object) {
        let peer = item["peer"] as? Object ?? [:]
        let handle = peer["handle"] as? String ?? ""
        let name = peer["name"] as? String ?? handle
        let unread = item["unread"] as? Bool == true
        let blocked = item["blockedByMe"] as? Bool == true

        card.backgroundColor = unread ? ThemeSpec.surfaceVariant : ThemeSpec.surface
        card.layer.borderColor = (unread ? ThemeSpec.accent : ThemeSpec.outline).cgColor
        avatar.bind(url: peer["avatar"] as? String, name: name, verified: handle == "dlz10")
        titleLbl.text = name
        titleLbl.textColor = ThemeSpec.ink

        if let last = item["last"] as? Object {
            let mine = last["mine"] as? Bool == true
            let txt = last["text"] as? String ?? "Фотография"
            previewLbl.text = (mine ? "Вы: " : "") + txt
            previewLbl.textColor = unread ? ThemeSpec.ink : ThemeSpec.muted
            previewLbl.font = .systemFont(ofSize: 13.5, weight: unread ? .medium : .regular)
            if let ts = last["ts"] as? Double {
                let f = DateFormatter()
                let d = Date(timeIntervalSince1970: ts / 1000.0)
                f.dateFormat = Calendar.current.isDateInToday(d) ? "HH:mm" : "dd.MM"
                timeLbl.text = f.string(from: d)
            } else { timeLbl.text = "" }
        } else {
            previewLbl.text = "Пока нет сообщений"
            previewLbl.textColor = ThemeSpec.muted
            timeLbl.text = ""
        }
        timeLbl.textColor = unread ? ThemeSpec.accent : ThemeSpec.muted

        if blocked {
            badgeWrap.isHidden = false
            badgeWrap.backgroundColor = ThemeSpec.danger
            badgeLbl.text = "Блок"
        } else if unread {
            badgeWrap.isHidden = false
            badgeWrap.backgroundColor = ThemeSpec.accent
            badgeLbl.text = String(max(1, item["unreadCount"] as? Int ?? 1))
        } else {
            badgeWrap.isHidden = true
        }
    }
}

class BubbleCell: UITableViewCell {
    private let bubble = UIView()
    private let quoteView = UIView()
    private let quoteBar = UIView()
    private let quoteTitle = makeLabel("", size: 11.5, weight: .bold)
    private let quoteBody = makeLabel("", size: 12.5, color: ThemeSpec.muted)
    private let photoView = UIImageView()
    private let bodyLabel = makeLabel("", size: 15.5)
    private let footerLabel = makeLabel("", size: 11, color: ThemeSpec.muted)
    private var leadingConst: NSLayoutConstraint!
    private var trailingConst: NSLayoutConstraint!
    private var photoHeightConst: NSLayoutConstraint!

    var onPhotoTap: ((UIImage) -> Void)?
    var onQuoteTap: ((String) -> Void)?
    private var currentPhotoId: String?
    private var currentQuoteId: String?

    override init(style: UITableViewCell.CellStyle, reuseIdentifier: String?) {
        super.init(style: style, reuseIdentifier: reuseIdentifier)
        selectionStyle = .none
        backgroundColor = .clear
        contentView.backgroundColor = .clear

        bubble.translatesAutoresizingMaskIntoConstraints = false
        contentView.addSubview(bubble)

        quoteView.layer.cornerRadius = 10
        quoteView.translatesAutoresizingMaskIntoConstraints = false
        quoteBar.layer.cornerRadius = 1.5
        quoteBar.translatesAutoresizingMaskIntoConstraints = false
        quoteView.addSubview(quoteBar)

        let qStack = UIStackView(arrangedSubviews: [quoteTitle, quoteBody])
        qStack.axis = .vertical
        qStack.spacing = 2
        qStack.translatesAutoresizingMaskIntoConstraints = false
        quoteView.addSubview(qStack)
        NSLayoutConstraint.activate([
            quoteBar.topAnchor.constraint(equalTo: quoteView.topAnchor, constant: 5),
            quoteBar.bottomAnchor.constraint(equalTo: quoteView.bottomAnchor, constant: -5),
            quoteBar.leadingAnchor.constraint(equalTo: quoteView.leadingAnchor, constant: 6),
            quoteBar.widthAnchor.constraint(equalToConstant: 3),
            qStack.topAnchor.constraint(equalTo: quoteView.topAnchor, constant: 5),
            qStack.bottomAnchor.constraint(equalTo: quoteView.bottomAnchor, constant: -5),
            qStack.leadingAnchor.constraint(equalTo: quoteBar.trailingAnchor, constant: 8),
            qStack.trailingAnchor.constraint(equalTo: quoteView.trailingAnchor, constant: -8)
        ])
        quoteBody.numberOfLines = 2
        quoteView.addGestureRecognizer(UITapGestureRecognizer(target: self, action: #selector(quoteTapped)))

        photoView.contentMode = .scaleAspectFill
        photoView.clipsToBounds = true
        photoView.layer.cornerRadius = 13
        photoView.isUserInteractionEnabled = true
        photoView.addGestureRecognizer(UITapGestureRecognizer(target: self, action: #selector(photoTapped)))
        photoHeightConst = photoView.heightAnchor.constraint(equalToConstant: 190)
        photoHeightConst.isActive = true

        footerLabel.textAlignment = .right

        let inner = UIStackView(arrangedSubviews: [quoteView, photoView, bodyLabel, footerLabel])
        inner.axis = .vertical
        inner.spacing = 6
        inner.translatesAutoresizingMaskIntoConstraints = false
        bubble.addSubview(inner)

        leadingConst = bubble.leadingAnchor.constraint(equalTo: contentView.leadingAnchor, constant: 12)
        trailingConst = bubble.trailingAnchor.constraint(equalTo: contentView.trailingAnchor, constant: -12)

        NSLayoutConstraint.activate([
            bubble.topAnchor.constraint(equalTo: contentView.topAnchor, constant: 3),
            bubble.bottomAnchor.constraint(equalTo: contentView.bottomAnchor, constant: -4),
            bubble.widthAnchor.constraint(lessThanOrEqualTo: contentView.widthAnchor, multiplier: 0.78),
            bubble.widthAnchor.constraint(greaterThanOrEqualToConstant: 92),
            inner.topAnchor.constraint(equalTo: bubble.topAnchor, constant: 9),
            inner.bottomAnchor.constraint(equalTo: bubble.bottomAnchor, constant: -7),
            inner.leadingAnchor.constraint(equalTo: bubble.leadingAnchor, constant: 12),
            inner.trailingAnchor.constraint(equalTo: bubble.trailingAnchor, constant: -12)
        ])
    }

    required init?(coder: NSCoder) { fatalError("init(coder:)") }

    func bind(message: Object, peer: String, peerReadSeq: Int) {
        let mine = message["mine"] as? Bool == true
        let id = message["id"] as? String ?? ""
        leadingConst.isActive = !mine
        trailingConst.isActive = mine

        bubble.backgroundColor = mine ? ThemeSpec.container : ThemeSpec.surface
        bubble.layer.borderWidth = mine ? 0 : 0.75
        bubble.layer.borderColor = ThemeSpec.outline.cgColor
        bubble.layer.cornerRadius = 18
        bubble.layer.maskedCorners = mine
            ? [.layerMinXMinYCorner, .layerMaxXMinYCorner, .layerMinXMaxYCorner]
            : [.layerMinXMinYCorner, .layerMaxXMinYCorner, .layerMaxXMaxYCorner]

        let fg = mine ? ThemeSpec.onContainer : ThemeSpec.ink
        if let quote = message["reply"] as? Object {
            quoteView.isHidden = false
            quoteView.backgroundColor = mine ? UIColor.black.withAlphaComponent(0.08) : ThemeSpec.surfaceVariant
            quoteBar.backgroundColor = ThemeSpec.accent
            quoteTitle.text = (quote["mine"] as? Bool == true) ? "Вы" : "@" + peer
            quoteTitle.textColor = ThemeSpec.accent
            quoteBody.text = quote["text"] as? String ?? "Фотография"
            currentQuoteId = quote["id"] as? String
        } else {
            quoteView.isHidden = true
            currentQuoteId = nil
        }

        let txt = (message["text"] as? String ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        bodyLabel.isHidden = txt.isEmpty
        bodyLabel.text = txt
        bodyLabel.textColor = fg

        let f = DateFormatter()
        f.dateFormat = "HH:mm"
        let tStr = f.string(from: Date(timeIntervalSince1970: (message["ts"] as? Double ?? 0) / 1000.0))
        let seq = message["sequence"] as? Int ?? 0
        let tick = mine ? (seq <= peerReadSeq ? "  ✓✓" : "  ✓") : ""
        footerLabel.text = tStr + tick
        footerLabel.textColor = (mine && seq <= peerReadSeq) ? ThemeSpec.accent : ThemeSpec.muted

        if message["image"] != nil {
            photoView.isHidden = false
            photoView.backgroundColor = ThemeSpec.surfaceVariant
            currentPhotoId = id
            Task {
                if let cached = await ImgCache.shared.cached("chat:" + id) {
                    await MainActor.run {
                        if self.currentPhotoId == id { self.photoView.image = cached }
                    }
                } else {
                    self.photoView.image = nil
                    let qPeer = peer.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? peer
                    if let res = try? await API.shared.call("/api/messages?peer=\(qPeer)&image=\(id)"),
                       let src = (res["image"] as? Object)?["data"] as? String,
                       let img = await ImgCache.shared.image(for: src) {
                        await ImgCache.shared.store(img, for: "chat:" + id)
                        await MainActor.run {
                            if self.currentPhotoId == id { self.photoView.image = img }
                        }
                    }
                }
            }
        } else {
            photoView.isHidden = true
            photoView.image = nil
            currentPhotoId = nil
        }
    }

    @objc private func photoTapped() {
        if let img = photoView.image { onPhotoTap?(img) }
    }

    @objc private func quoteTapped() {
        if let qid = currentQuoteId { onQuoteTap?(qid) }
    }
}

class ChatView: UIViewController, UITableViewDataSource, UITableViewDelegate, UITextViewDelegate, PHPickerViewControllerDelegate {
    private let peer: String
    private var knownPeer: Object?
    private let table = UITableView(frame: .zero, style: .plain)
    private let composerDock = UIView()
    private let limitLabel = makeLabel("", size: 12, color: ThemeSpec.muted)
    private let draftBar = UIStackView()
    private let input = UITextView()
    private let headerAvatar = AvatarView()
    private let headerName = makeLabel("", size: 15.5, weight: .bold)
    private let headerSub = makeLabel("", size: 11.5, color: ThemeSpec.muted)

    private var sendButton: UIButton!
    private var photoButton: UIButton!
    private var messages: [Object] = []
    private var state: Object = [:]
    private var photo: Object?
    private var replyTo: String?
    private var replyPreview: String?
    private var messageID = UUID().uuidString
    private var timer: Timer?
    private var loading = false
    private var sending = false
    private var lastTyping = Date.distantPast
    private var lastRead = 0
    private var lastRenderedSig = ""

    init(peer: String, knownPeer: Object?) {
        self.peer = peer
        self.knownPeer = knownPeer
        super.init(nibName: nil, bundle: nil)
        hidesBottomBarWhenPushed = true
    }
    required init?(coder: NSCoder) { fatalError("init(coder:)") }

    override func viewDidLoad() {
        super.viewDidLoad()
        navigationItem.largeTitleDisplayMode = .never
        setupHeaderTitleView()
        navigationItem.rightBarButtonItem = UIBarButtonItem(image: UIImage(systemName: "ellipsis.circle"), style: .plain, target: self, action: #selector(openMenu))

        table.dataSource = self
        table.delegate = self
        table.separatorStyle = .none
        table.keyboardDismissMode = .interactive
        table.register(BubbleCell.self, forCellReuseIdentifier: "bubble")
        table.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(table)

        setupComposer()
        applyTheme()
        load(initial: true)
    }

    private func setupHeaderTitleView() {
        let wrap = UIControl()
        let row = UIStackView()
        row.spacing = 8
        row.alignment = .center
        row.isUserInteractionEnabled = false
        row.translatesAutoresizingMaskIntoConstraints = false

        headerAvatar.translatesAutoresizingMaskIntoConstraints = false
        headerAvatar.widthAnchor.constraint(equalToConstant: 32).isActive = true
        headerAvatar.heightAnchor.constraint(equalToConstant: 32).isActive = true

        let initName = knownPeer?["name"] as? String ?? peer
        headerAvatar.bind(url: knownPeer?["avatar"] as? String, name: initName, verified: peer == "dlz10")
        headerName.text = initName
        headerName.numberOfLines = 1
        headerSub.text = "@" + peer
        headerSub.numberOfLines = 1

        let col = UIStackView(arrangedSubviews: [headerName, headerSub])
        col.axis = .vertical
        row.addArrangedSubview(headerAvatar)
        row.addArrangedSubview(col)
        wrap.addSubview(row)
        NSLayoutConstraint.activate([
            row.topAnchor.constraint(equalTo: wrap.topAnchor),
            row.bottomAnchor.constraint(equalTo: wrap.bottomAnchor),
            row.leadingAnchor.constraint(equalTo: wrap.leadingAnchor),
            row.trailingAnchor.constraint(equalTo: wrap.trailingAnchor)
        ])
        wrap.addAction(UIAction { [weak self] _ in
            guard let self = self else { return }
            let sheet = ProfileSheetVC(handle: self.peer, summary: self.state["peer"] as? Object ?? self.knownPeer)
            self.present(UINavigationController(rootViewController: sheet), animated: true)
        }, for: .touchUpInside)
        navigationItem.titleView = wrap
    }

    private func setupComposer() {
        composerDock.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(composerDock)

        input.font = .systemFont(ofSize: 16)
        input.layer.cornerRadius = 18
        input.layer.borderWidth = 0.75
        input.delegate = self
        input.contentInset = UIEdgeInsets(top: 6, left: 10, bottom: 6, right: 10)
        input.heightAnchor.constraint(equalToConstant: 44).isActive = true

        photoButton = makeButton("", symbol: "photo", filled: false) { [weak self] in self?.pickPhoto() }
        photoButton.widthAnchor.constraint(equalToConstant: 42).isActive = true
        photoButton.heightAnchor.constraint(equalToConstant: 42).isActive = true

        sendButton = makeButton("", symbol: "paperplane.fill", filled: true) { [weak self] in self?.send() }
        sendButton.widthAnchor.constraint(equalToConstant: 42).isActive = true
        sendButton.heightAnchor.constraint(equalToConstant: 42).isActive = true

        let row = UIStackView(arrangedSubviews: [photoButton, input, sendButton])
        row.spacing = 8
        row.alignment = .center

        draftBar.axis = .horizontal
        draftBar.spacing = 8
        draftBar.alignment = .center
        draftBar.isHidden = true
        limitLabel.isHidden = true

        let col = UIStackView(arrangedSubviews: [limitLabel, draftBar, row])
        col.axis = .vertical
        col.spacing = 6
        col.translatesAutoresizingMaskIntoConstraints = false
        composerDock.addSubview(col)

        NSLayoutConstraint.activate([
            table.topAnchor.constraint(equalTo: view.safeAreaLayoutGuide.topAnchor),
            table.leadingAnchor.constraint(equalTo: view.leadingAnchor),
            table.trailingAnchor.constraint(equalTo: view.trailingAnchor),
            table.bottomAnchor.constraint(equalTo: composerDock.topAnchor),
            composerDock.leadingAnchor.constraint(equalTo: view.leadingAnchor),
            composerDock.trailingAnchor.constraint(equalTo: view.trailingAnchor),
            composerDock.bottomAnchor.constraint(equalTo: view.keyboardLayoutGuide.topAnchor),
            col.topAnchor.constraint(equalTo: composerDock.topAnchor, constant: 8),
            col.leadingAnchor.constraint(equalTo: composerDock.safeAreaLayoutGuide.leadingAnchor, constant: 12),
            col.trailingAnchor.constraint(equalTo: composerDock.safeAreaLayoutGuide.trailingAnchor, constant: -12),
            col.bottomAnchor.constraint(equalTo: composerDock.bottomAnchor, constant: -8)
        ])
    }

    private func applyTheme() {
        view.backgroundColor = ThemeSpec.background
        table.backgroundColor = ThemeSpec.background
        composerDock.backgroundColor = ThemeSpec.surface
        input.backgroundColor = ThemeSpec.surfaceVariant
        input.textColor = ThemeSpec.ink
        input.layer.borderColor = ThemeSpec.outline.cgColor
    }

    override func viewDidAppear(_ animated: Bool) {
        super.viewDidAppear(animated)
        timer = Timer.scheduledTimer(withTimeInterval: 4.0, repeats: true) { [weak self] _ in
            if UIApplication.shared.applicationState == .active { self?.load(initial: false) }
        }
    }

    override func viewDidDisappear(_ animated: Bool) {
        super.viewDidDisappear(animated)
        timer?.invalidate()
        timer = nil
    }

    private func path(_ suffix: String = "") -> String {
        let p = peer.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? peer
        return "/api/messages?peer=" + p + suffix
    }

    private func load(before: Int? = nil, initial: Bool = false) {
        guard !loading, !sending else { return }
        loading = true
        Task {
            defer { loading = false }
            do {
                let res = try await API.shared.call(path(before.map { "&before=\($0)" } ?? ""))
                state = res
                if let pObj = res["peer"] as? Object {
                    let n = pObj["name"] as? String ?? peer
                    headerName.text = n
                    headerAvatar.bind(url: pObj["avatar"] as? String, name: n, verified: peer == "dlz10")
                }

                let incoming = res["messages"] as? [Object] ?? []
                var merged: [String: Object] = [:]
                for m in messages + incoming {
                    if let id = m["id"] as? String { merged[id] = m }
                }
                messages = merged.values.sorted { ($0["sequence"] as? Int ?? 0) < ($1["sequence"] as? Int ?? 0) }

                let peerRead = res["peerReadSequence"] as? Int ?? 0
                let sig = "\(peerRead)|\(messages.compactMap { $0["id"] as? String }.joined(separator: ","))"
                updateStatusUI()
                if sig != lastRenderedSig {
                    let prevCount = table.numberOfRows(inSection: 0)
                    lastRenderedSig = sig
                    table.reloadData()
                    if (initial || prevCount == 0 || (messages.count > prevCount && before == nil)), !messages.isEmpty {
                        table.scrollToRow(at: IndexPath(row: messages.count - 1, section: 0), at: .bottom, animated: !initial)
                    }
                }
                if res["hasOlder"] as? Bool == true {
                    navigationItem.leftBarButtonItem = UIBarButtonItem(title: "Ранее", style: .plain, target: self, action: #selector(loadOlder))
                    navigationItem.leftItemsSupplementBackButton = true
                } else {
                    navigationItem.leftBarButtonItem = nil
                }
                if let seq = res["sequence"] as? Int, seq > lastRead {
                    lastRead = seq
                    _ = try? await API.shared.call("/api/messages", ["action": "read", "peer": peer, "sequence": seq])
                }
            } catch {
                if initial { showError(error) }
            }
        }
    }

    @objc private func loadOlder() {
        if let seq = messages.first?["sequence"] as? Int { load(before: seq, initial: false) }
    }

    private func updateStatusUI() {
        let remaining = state["remaining"] as? Int
        let locked = state["blockedByMe"] as? Bool == true
            || state["blockedByPeer"] as? Bool == true
            || state["privacyLocked"] as? Bool == true
            || (state["unlimited"] as? Bool != true && remaining == 0)

        if state["typing"] as? Bool == true {
            headerSub.text = "печатает…"
            headerSub.textColor = ThemeSpec.accent
        } else if state["blockedByMe"] as? Bool == true {
            headerSub.text = "заблокирован"
            headerSub.textColor = ThemeSpec.danger
        } else if !locked && state["unlimited"] as? Bool != true, let r = remaining {
            headerSub.text = "@\(peer) · осталось \(r)/3"
            headerSub.textColor = ThemeSpec.muted
        } else {
            headerSub.text = "@" + peer
            headerSub.textColor = ThemeSpec.muted
        }

        input.isEditable = !locked && !sending
        photoButton.isEnabled = !locked && !sending
        let hasBody = !input.text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || photo != nil
        sendButton.isEnabled = !locked && !sending && hasBody

        if locked {
            limitLabel.isHidden = false
            limitLabel.textColor = ThemeSpec.danger
            limitLabel.text = state["blockedByMe"] as? Bool == true ? "Вы заблокировали пользователя."
                : (state["blockedByPeer"] as? Bool == true || state["privacyLocked"] as? Bool == true) ? "Переписка ограничена собеседником."
                : "3 сообщения отправлены. Дождитесь первого ответа."
        } else {
            limitLabel.isHidden = true
        }

        draftBar.arrangedSubviews.forEach { $0.removeFromSuperview() }
        if photo == nil && replyTo == nil {
            draftBar.isHidden = true
        } else {
            draftBar.isHidden = false
            let txt = replyPreview != nil ? "Ответ: \(replyPreview!)" : "Фотография прикреплена"
            let lbl = makeLabel(txt, size: 12.5, weight: .semibold, color: ThemeSpec.accent)
            lbl.numberOfLines = 1
            let close = makeButton("Убрать") { [weak self] in
                self?.photo = nil
                self?.replyTo = nil
                self?.replyPreview = nil
                self?.messageID = UUID().uuidString
                self?.updateStatusUI()
            }
            draftBar.addArrangedSubview(lbl)
            draftBar.addArrangedSubview(close)
        }
    }

    func textViewDidChange(_ textView: UITextView) {
        if textView.text.count > 2000 { textView.text = String(textView.text.prefix(2000)) }
        messageID = UUID().uuidString
        updateStatusUI()
        if Date().timeIntervalSince(lastTyping) > 3, (state["sequence"] as? Int ?? 0) > 0 {
            lastTyping = Date()
            let active = !textView.text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            Task { _ = try? await API.shared.call("/api/messages", ["action": "typing", "peer": peer, "active": active]) }
        }
    }

    private func send() {
        guard !sending, input.isEditable else { return }
        let txt = input.text ?? ""
        guard !txt.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || photo != nil else { return }
        sending = true
        updateStatusUI()
        var body: Object = ["action": "send", "peer": peer, "text": txt, "id": messageID]
        if let photo = photo { body["image"] = photo }
        if let replyTo = replyTo { body["replyTo"] = replyTo }
        Task {
            do {
                _ = try await API.shared.call("/api/messages", body)
                input.text = ""
                photo = nil
                replyTo = nil
                replyPreview = nil
                messageID = UUID().uuidString
                sending = false
                load(initial: false)
            } catch {
                sending = false
                updateStatusUI()
                showError(error)
            }
        }
    }

    @objc private func openMenu() {
        let alert = UIAlertController(title: "@" + peer, message: nil, preferredStyle: .actionSheet)
        alert.addAction(UIAlertAction(title: "Открыть профиль", style: .default) { _ in
            let sheet = ProfileSheetVC(handle: self.peer, summary: self.state["peer"] as? Object ?? self.knownPeer)
            self.present(UINavigationController(rootViewController: sheet), animated: true)
        })
        let blocked = state["blockedByMe"] as? Bool == true
        alert.addAction(UIAlertAction(title: blocked ? "Разблокировать" : "Заблокировать", style: blocked ? .default : .destructive) { _ in
            Task {
                do {
                    _ = try await API.shared.call("/api/messages", ["action": "block", "peer": self.peer, "blocked": !blocked])
                    self.load(initial: false)
                } catch { self.showError(error) }
            }
        })
        alert.addAction(UIAlertAction(title: "Отмена", style: .cancel))
        present(alert, animated: true)
    }

    private func pickPhoto() {
        var cfg = PHPickerConfiguration()
        cfg.filter = .images
        cfg.selectionLimit = 1
        let picker = PHPickerViewController(configuration: cfg)
        picker.delegate = self
        present(picker, animated: true)
    }

    func picker(_ picker: PHPickerViewController, didFinishPicking results: [PHPickerResult]) {
        picker.dismiss(animated: true)
        guard let provider = results.first?.itemProvider, provider.canLoadObject(ofClass: UIImage.self) else { return }
        provider.loadObject(ofClass: UIImage.self) { [weak self] obj, _ in
            guard let self = self, let image = obj as? UIImage else { return }
            let size = image.size
            let scale = min(1, 1280 / max(size.width, size.height))
            let target = CGSize(width: max(1, floor(size.width * scale)), height: max(1, floor(size.height * scale)))
            let fmt = UIGraphicsImageRendererFormat(); fmt.scale = 1; fmt.opaque = true
            let rendered = UIGraphicsImageRenderer(size: target, format: fmt).image { ctx in
                UIColor.white.setFill(); ctx.fill(CGRect(origin: .zero, size: target))
                image.draw(in: CGRect(origin: .zero, size: target))
            }
            var data: Data?
            for q in stride(from: CGFloat(0.82), through: CGFloat(0.22), by: -0.12) {
                data = rendered.jpegData(compressionQuality: q)
                if (data?.count ?? Int.max) < 134000 { break }
            }
            DispatchQueue.main.async {
                guard let bytes = data, bytes.count < 134000 else {
                    self.showError(APIError("Фото не удалось сжать"))
                    return
                }
                self.photo = ["data": "data:image/jpeg;base64," + bytes.base64EncodedString(), "width": Int(target.width), "height": Int(target.height)]
                self.messageID = UUID().uuidString
                self.updateStatusUI()
            }
        }
    }

    func tableView(_ tableView: UITableView, numberOfRowsInSection section: Int) -> Int { messages.count }

    func tableView(_ tableView: UITableView, cellForRowAt path: IndexPath) -> UITableViewCell {
        let cell = tableView.dequeueReusableCell(withIdentifier: "bubble", for: path) as! BubbleCell
        let msg = messages[path.row]
        cell.bind(message: msg, peer: peer, peerReadSeq: state["peerReadSequence"] as? Int ?? 0)
        cell.onPhotoTap = { [weak self] img in
            let vc = ZoomImageVC(image: img, caption: "Фотография")
            self?.present(UINavigationController(rootViewController: vc), animated: true)
        }
        cell.onQuoteTap = { [weak self] qid in
            guard let self = self, let idx = self.messages.firstIndex(where: { $0["id"] as? String == qid }) else { return }
            self.table.scrollToRow(at: IndexPath(row: idx, section: 0), at: .middle, animated: true)
        }
        return cell
    }

    func tableView(_ tableView: UITableView, didSelectRowAt path: IndexPath) {
        let msg = messages[path.row]
        let txt = (msg["text"] as? String ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        let alert = UIAlertController(title: nil, message: nil, preferredStyle: .actionSheet)
        alert.addAction(UIAlertAction(title: "Ответить", style: .default) { _ in
            self.replyTo = msg["id"] as? String
            self.replyPreview = txt.isEmpty ? "Фотография" : txt
            self.messageID = UUID().uuidString
            self.updateStatusUI()
            self.input.becomeFirstResponder()
        })
        if !txt.isEmpty {
            alert.addAction(UIAlertAction(title: "Копировать текст", style: .default) { _ in
                UIPasteboard.general.string = txt
                self.showToast("Скопировано")
            })
        }
        alert.addAction(UIAlertAction(title: "Отмена", style: .cancel))
        present(alert, animated: true)
    }

    func tableView(_ tableView: UITableView, contextMenuConfigurationForRowAt path: IndexPath, point: CGPoint) -> UIContextMenuConfiguration? {
        let msg = messages[path.row]
        let txt = (msg["text"] as? String ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        return UIContextMenuConfiguration(identifier: nil, previewProvider: nil) { _ in
            var acts: [UIAction] = [
                UIAction(title: "Ответить", image: UIImage(systemName: "arrowshape.turn.up.left")) { _ in
                    self.replyTo = msg["id"] as? String
                    self.replyPreview = txt.isEmpty ? "Фотография" : txt
                    self.messageID = UUID().uuidString
                    self.updateStatusUI()
                    self.input.becomeFirstResponder()
                }
            ]
            if !txt.isEmpty {
                acts.append(UIAction(title: "Копировать", image: UIImage(systemName: "doc.on.doc")) { _ in
                    UIPasteboard.general.string = txt
                })
            }
            return UIMenu(children: acts)
        }
    }
}
