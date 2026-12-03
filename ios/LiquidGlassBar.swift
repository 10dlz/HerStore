import UIKit

/// Floating Liquid Glass tab bar with 120Hz spring physics, drag-scrubbing and chromatic dispersion lens.
class LiquidGlassDockBar: UIView {
    struct Item {
        let title: String
        let symbol: String
        let hasBadge: Bool
    }

    private let items: [Item]
    private let onSelect: (Int) -> Void

    private let capsuleShadow = UIView()
    private let blurView = UIVisualEffectView(effect: UIBlurEffect(style: .systemUltraThinMaterial))
    private let capsuleRim = CAShapeLayer()
    private let glassTint = UIView()

    private let lensHost = UIView()
    private let lensFill = CAGradientLayer()
    private let chromaLayer = CAGradientLayer()
    private let chromaMask = CAShapeLayer()
    private let restRim = CAShapeLayer()

    private var iconViews: [UIImageView] = []
    private var titleLabels: [UILabel] = []
    private var tabContainers: [UIView] = []
    private var badgeLabel = UILabel()
    private let rowStack = UIStackView()

    private var activeIndex = 0
    private var previewIndex = 0
    private var pos: CGFloat = 0
    private var targetPos: CGFloat = 0
    private var velocity: CGFloat = 0
    private var lift: CGFloat = 0
    private var targetLift: CGFloat = 0
    private var liftVel: CGFloat = 0
    private var displayLink: CADisplayLink?
    private var lastTime: CFTimeInterval = 0
    private var dragging = false
    private var movedEnough = false
    private var downX: CGFloat = 0
    private let haptics = UISelectionFeedbackGenerator()

    init(items: [Item], onSelect: @escaping (Int) -> Void) {
        self.items = items
        self.onSelect = onSelect
        super.init(frame: .zero)
        setup()
    }
    required init?(coder: NSCoder) { fatalError("init(coder:)") }

    private func setup() {
        clipsToBounds = false
        backgroundColor = .clear

        capsuleShadow.translatesAutoresizingMaskIntoConstraints = false
        capsuleShadow.backgroundColor = .clear
        capsuleShadow.layer.shadowColor = UIColor.black.cgColor
        capsuleShadow.layer.shadowOpacity = 0.35
        capsuleShadow.layer.shadowRadius = 18
        capsuleShadow.layer.shadowOffset = CGSize(width: 0, height: 8)
        addSubview(capsuleShadow)

        blurView.translatesAutoresizingMaskIntoConstraints = false
        blurView.clipsToBounds = true
        capsuleShadow.addSubview(blurView)

        glassTint.translatesAutoresizingMaskIntoConstraints = false
        glassTint.isUserInteractionEnabled = false
        blurView.contentView.addSubview(glassTint)

        capsuleRim.fillColor = UIColor.clear.cgColor
        capsuleRim.lineWidth = 1.0
        capsuleShadow.layer.addSublayer(capsuleRim)

        // Lens floating droplet (can overflow above/below capsule)
        lensHost.isUserInteractionEnabled = false
        lensHost.clipsToBounds = false
        lensHost.layer.shadowColor = UIColor.black.cgColor
        lensHost.layer.shadowOpacity = 0.0
        lensHost.layer.shadowRadius = 14
        lensHost.layer.shadowOffset = CGSize(width: 0, height: 4)
        addSubview(lensHost)

        lensFill.startPoint = CGPoint(x: 0.5, y: 0)
        lensFill.endPoint = CGPoint(x: 0.5, y: 1)
        lensHost.layer.addSublayer(lensFill)

        chromaLayer.type = .conic
        chromaLayer.startPoint = CGPoint(x: 0.5, y: 0.5)
        chromaLayer.endPoint = CGPoint(x: 0.5, y: 0.0)
        chromaLayer.colors = [
            UIColor(red: 0.36, green: 0.88, blue: 1.0, alpha: 1.0).cgColor,
            UIColor.white.cgColor,
            UIColor(red: 1.0, green: 0.65, blue: 0.25, alpha: 1.0).cgColor,
            UIColor(red: 0.72, green: 0.50, blue: 1.0, alpha: 1.0).cgColor,
            UIColor(red: 1.0, green: 0.60, blue: 0.32, alpha: 1.0).cgColor,
            UIColor(red: 0.36, green: 0.88, blue: 1.0, alpha: 1.0).cgColor
        ]
        chromaMask.fillColor = UIColor.clear.cgColor
        chromaMask.strokeColor = UIColor.white.cgColor
        chromaMask.lineWidth = 2.0
        chromaLayer.mask = chromaMask
        chromaLayer.opacity = 0
        lensHost.layer.addSublayer(chromaLayer)

        restRim.fillColor = UIColor.clear.cgColor
        restRim.lineWidth = 0.9
        lensHost.layer.addSublayer(restRim)

        rowStack.axis = .horizontal
        rowStack.distribution = .fillEqually
        rowStack.isUserInteractionEnabled = false
        rowStack.translatesAutoresizingMaskIntoConstraints = false
        addSubview(rowStack)

        for (idx, item) in items.enumerated() {
            let cell = UIView()
            cell.clipsToBounds = false

            let iv = UIImageView()
            iv.contentMode = .scaleAspectFit
            iv.image = UIImage(systemName: item.symbol, withConfiguration: UIImage.SymbolConfiguration(pointSize: 18, weight: .semibold))
            iv.translatesAutoresizingMaskIntoConstraints = false

            let lbl = UILabel()
            lbl.text = item.title
            lbl.font = .systemFont(ofSize: 10.5, weight: .semibold)
            lbl.textAlignment = .center
            lbl.translatesAutoresizingMaskIntoConstraints = false

            let col = UIStackView(arrangedSubviews: [iv, lbl])
            col.axis = .vertical
            col.alignment = .center
            col.spacing = 2
            col.translatesAutoresizingMaskIntoConstraints = false
            cell.addSubview(col)

            NSLayoutConstraint.activate([
                col.centerXAnchor.constraint(equalTo: cell.centerXAnchor),
                col.centerYAnchor.constraint(equalTo: cell.centerYAnchor),
                iv.heightAnchor.constraint(equalToConstant: 21)
            ])

            if item.hasBadge {
                badgeLabel.font = .systemFont(ofSize: 10, weight: .bold)
                badgeLabel.textColor = .white
                badgeLabel.backgroundColor = ThemeSpec.danger
                badgeLabel.textAlignment = .center
                badgeLabel.layer.cornerRadius = 8
                badgeLabel.clipsToBounds = true
                badgeLabel.isHidden = true
                badgeLabel.translatesAutoresizingMaskIntoConstraints = false
                cell.addSubview(badgeLabel)
                NSLayoutConstraint.activate([
                    badgeLabel.topAnchor.constraint(equalTo: col.topAnchor, constant: -3),
                    badgeLabel.leadingAnchor.constraint(equalTo: iv.trailingAnchor, constant: -2),
                    badgeLabel.heightAnchor.constraint(equalToConstant: 16),
                    badgeLabel.widthAnchor.constraint(greaterThanOrEqualToConstant: 16)
                ])
            }

            rowStack.addArrangedSubview(cell)
            iconViews.append(iv)
            titleLabels.append(lbl)
            tabContainers.append(col)
            _ = idx
        }

        NSLayoutConstraint.activate([
            capsuleShadow.topAnchor.constraint(equalTo: topAnchor),
            capsuleShadow.bottomAnchor.constraint(equalTo: bottomAnchor),
            capsuleShadow.leadingAnchor.constraint(equalTo: leadingAnchor),
            capsuleShadow.trailingAnchor.constraint(equalTo: trailingAnchor),

            blurView.topAnchor.constraint(equalTo: capsuleShadow.topAnchor),
            blurView.bottomAnchor.constraint(equalTo: capsuleShadow.bottomAnchor),
            blurView.leadingAnchor.constraint(equalTo: capsuleShadow.leadingAnchor),
            blurView.trailingAnchor.constraint(equalTo: capsuleShadow.trailingAnchor),

            glassTint.topAnchor.constraint(equalTo: blurView.contentView.topAnchor),
            glassTint.bottomAnchor.constraint(equalTo: blurView.contentView.bottomAnchor),
            glassTint.leadingAnchor.constraint(equalTo: blurView.contentView.leadingAnchor),
            glassTint.trailingAnchor.constraint(equalTo: blurView.contentView.trailingAnchor),

            rowStack.topAnchor.constraint(equalTo: topAnchor),
            rowStack.bottomAnchor.constraint(equalTo: bottomAnchor),
            rowStack.leadingAnchor.constraint(equalTo: leadingAnchor, constant: 6),
            rowStack.trailingAnchor.constraint(equalTo: trailingAnchor, constant: -6)
        ])

        refreshColors()
    }

    override func willMove(toSuperview newSuperview: UIView?) {
        super.willMove(toSuperview: newSuperview)
        if newSuperview == nil { stopLink() }
    }

    override func traitCollectionDidChange(_ previousTraitCollection: UITraitCollection?) {
        super.traitCollectionDidChange(previousTraitCollection)
        refreshColors()
    }

    func refreshColors() {
        let dark = traitCollection.userInterfaceStyle == .dark || ThemeSpec.modeKey == "dark" || ThemeSpec.modeKey == "amoled"
        glassTint.backgroundColor = dark ? UIColor(white: 0.08, alpha: 0.45) : UIColor.white.withAlphaComponent(0.45)
        capsuleRim.strokeColor = (dark ? UIColor.white.withAlphaComponent(0.18) : UIColor.white.withAlphaComponent(0.85)).cgColor
        restRim.strokeColor = (dark ? UIColor.white.withAlphaComponent(0.22) : UIColor.white.withAlphaComponent(0.6)).cgColor
        badgeLabel.backgroundColor = ThemeSpec.danger
        updateTabAppearances()
        layoutLens()
    }

    func setUnreadCount(_ count: Int) {
        badgeLabel.isHidden = count <= 0
        badgeLabel.text = count > 99 ? " 99+ " : " \(count) "
    }

    func setSelectedIndex(_ index: Int, animated: Bool) {
        let clamped = max(0, min(items.count - 1, index))
        activeIndex = clamped
        previewIndex = clamped
        targetPos = CGFloat(clamped)
        if animated && window != nil && bounds.width > 0 {
            targetLift = 1.0
            startLink()
        } else {
            pos = CGFloat(clamped)
            velocity = 0
            lift = 0
            targetLift = 0
            updateTabAppearances()
            layoutLens()
        }
    }

    override func layoutSubviews() {
        super.layoutSubviews()
        let r = bounds.height * 0.5
        blurView.layer.cornerRadius = r
        capsuleShadow.layer.shadowPath = UIBezierPath(roundedRect: bounds, cornerRadius: r).cgPath
        capsuleRim.path = UIBezierPath(roundedRect: bounds.insetBy(dx: 0.5, dy: 0.5), cornerRadius: r).cgPath
        layoutLens()
    }

    // MARK: - Touch Scrubbing & Tapping
    override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent?) {
        guard let pt = touches.first?.location(in: self), bounds.width > 0 else { return }
        dragging = true
        movedEnough = false
        downX = pt.x
        targetLift = 1.0
        haptics.prepare()
        let hit = indexForX(pt.x)
        if hit != previewIndex {
            previewIndex = hit
            updateTabAppearances()
        }
        startLink()
    }

    override func touchesMoved(_ touches: Set<UITouch>, with event: UIEvent?) {
        guard let pt = touches.first?.location(in: self), bounds.width > 0 else { return }
        if abs(pt.x - downX) > 7 { movedEnough = true }
        let slotW = max(1, (bounds.width - 12) / CGFloat(items.count))
        let raw = ((pt.x - 6) / slotW) - 0.5
        targetPos = max(-0.18, min(CGFloat(items.count - 1) + 0.18, raw))
        targetLift = 1.0
        if movedEnough {
            pos = pos + (targetPos - pos) * 0.42
            let near = max(0, min(items.count - 1, Int(pos.rounded())))
            if near != previewIndex {
                previewIndex = near
                haptics.selectionChanged()
                updateTabAppearances()
            }
            layoutLens()
        }
        startLink()
    }

    override func touchesEnded(_ touches: Set<UITouch>, with event: UIEvent?) {
        finishTouch(touches.first?.location(in: self), cancelled: false)
    }

    override func touchesCancelled(_ touches: Set<UITouch>, with event: UIEvent?) {
        finishTouch(nil, cancelled: true)
    }

    private func finishTouch(_ pt: CGPoint?, cancelled: Bool) {
        dragging = false
        let chosen: Int
        if cancelled {
            chosen = activeIndex
        } else if movedEnough {
            chosen = max(0, min(items.count - 1, Int(pos.rounded())))
        } else {
            chosen = pt.map { indexForX($0.x) } ?? activeIndex
        }
        targetPos = CGFloat(chosen)
        targetLift = 1.0
        previewIndex = chosen
        updateTabAppearances()
        startLink()
        if !cancelled {
            if chosen != activeIndex { haptics.selectionChanged() }
            activeIndex = chosen
            onSelect(chosen)
        }
    }

    private func indexForX(_ x: CGFloat) -> Int {
        let slotW = max(1, (bounds.width - 12) / CGFloat(items.count))
        return max(0, min(items.count - 1, Int((x - 6) / slotW)))
    }

    // MARK: - 120Hz Damped Spring Loop
    private func startLink() {
        guard displayLink == nil else { return }
        lastTime = CACurrentMediaTime()
        let link = CADisplayLink(target: self, selector: #selector(step))
        if #available(iOS 15.0, *) {
            link.preferredFrameRateRange = CAFrameRateRange(minimum: 60, maximum: 120, preferred: 120)
        }
        link.add(to: .main, forMode: .common)
        displayLink = link
    }

    private func stopLink() {
        displayLink?.invalidate()
        displayLink = nil
    }

    @objc private func step(_ link: CADisplayLink) {
        let now = link.timestamp
        let dt = CGFloat(min(0.032, max(0.004, now - lastTime)))
        lastTime = now

        if !dragging || !movedEnough {
            let f = (targetPos - pos) * 320 - velocity * 24
            velocity += f * dt
            pos += velocity * dt
        }

        if !dragging && abs(targetPos - pos) < 0.045 && abs(velocity) < 0.25 {
            targetLift = 0
        }

        let lf = (targetLift - lift) * 260 - liftVel * 22
        liftVel += lf * dt
        lift = max(0, min(1.18, lift + liftVel * dt))

        updateTabAppearances()
        layoutLens()

        if !dragging && abs(targetPos - pos) < 0.003 && abs(velocity) < 0.01 && abs(targetLift - lift) < 0.004 && abs(liftVel) < 0.01 {
            pos = targetPos
            lift = targetLift
            velocity = 0
            liftVel = 0
            updateTabAppearances()
            layoutLens()
            stopLink()
        }
    }

    private func updateTabAppearances() {
        for i in 0..<items.count {
            let sel = (i == previewIndex)
            let col = sel ? ThemeSpec.accent : ThemeSpec.muted
            iconViews[i].tintColor = col
            titleLabels[i].textColor = col
            let sc = sel ? (1.0 + 0.08 * lift) : 1.0
            tabContainers[i].transform = CGAffineTransform(scaleX: sc, y: sc)
        }
    }

    private func layoutLens() {
        let w = bounds.width, h = bounds.height
        guard w > 0, h > 0 else { return }

        CATransaction.begin()
        CATransaction.setDisableActions(true)

        let innerW = w - 12
        let slotW = innerW / CGFloat(items.count)
        let stretch = min(0.28, abs(velocity) * 0.028)
        let cx = 6 + (pos + 0.5) * slotW
        let lensW = (slotW - 4) * (1 + 0.08 * lift + stretch)
        let padV: CGFloat = 5
        let swellV: CGFloat = 9.5 * lift
        let top = padV - swellV
        let bot = (h - padV) + swellV
        let lensH = bot - top
        let rect = CGRect(x: cx - lensW * 0.5, y: top, width: lensW, height: lensH)

        lensHost.frame = rect
        let r = lensH * 0.5
        lensFill.frame = lensHost.bounds
        lensFill.cornerRadius = r
        lensFill.colors = [
            UIColor.white.withAlphaComponent(0.18 + 0.16 * lift).cgColor,
            UIColor.white.withAlphaComponent(0.05 + 0.05 * lift).cgColor,
            ThemeSpec.accent.withAlphaComponent(0.14 * lift).cgColor
        ]

        chromaLayer.frame = lensHost.bounds
        chromaLayer.cornerRadius = r
        chromaMask.path = UIBezierPath(roundedRect: lensHost.bounds.insetBy(dx: 1, dy: 1), cornerRadius: max(1, r - 1)).cgPath
        chromaMask.lineWidth = 1.6 + 0.9 * lift
        chromaLayer.opacity = Float(min(1, lift))

        restRim.path = UIBezierPath(roundedRect: lensHost.bounds.insetBy(dx: 0.5, dy: 0.5), cornerRadius: r).cgPath
        restRim.opacity = Float(max(0, 1.0 - lift))
        lensHost.layer.shadowOpacity = Float(0.26 * min(1, lift))

        CATransaction.commit()
    }
}
