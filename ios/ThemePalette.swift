import UIKit

extension Notification.Name {
    static let herstoreThemeChanged = Notification.Name("herstoreThemeChanged")
    static let herstoreSessionChanged = Notification.Name("herstoreSessionChanged")
    static let herstoreUnreadChanged = Notification.Name("herstoreUnreadChanged")
}

struct ThemeSpec {
    static let seeds: [(key: String, name: String, light: UIColor, dark: UIColor, lightCont: UIColor, darkCont: UIColor, hStart: UIColor, hEnd: UIColor)] = [
        ("violet", "Фиалка", hex(0x6747B8), hex(0xD0BCFF), hex(0xEBDDFF), hex(0x3A2864), hex(0x4D2F8B), hex(0x764FD1)),
        ("ocean", "Океан", hex(0x006782), hex(0x6CD3F5), hex(0xCDEEFB), hex(0x0E3947), hex(0x0D4E66), hex(0x157699)),
        ("lime", "Лайм", hex(0x4F6600), hex(0xBBE743), hex(0xE3F5AD), hex(0x2B380B), hex(0x425906), hex(0x668714)),
        ("blossom", "Роза", hex(0x9C3D63), hex(0xFFB0CD), hex(0xFFD8E6), hex(0x4C1C30), hex(0x7D274A), hex(0xB44973)),
        ("sage", "Шалфей", hex(0x236B48), hex(0x8BD8AC), hex(0xC5F2D6), hex(0x153826), hex(0x1C573B), hex(0x2F845A)),
        ("gold", "Золото", hex(0x8C5600), hex(0xFFBA57), hex(0xFFE1B8), hex(0x422A06), hex(0x704200), hex(0xA6680B))
    ]
    static let modes: [(key: String, name: String)] = [
        ("system", "Как в системе"),
        ("light", "Светлая"),
        ("dark", "Тёмная"),
        ("amoled", "AMOLED")
    ]

    static func hex(_ rgb: UInt32) -> UIColor {
        UIColor(red: CGFloat((rgb >> 16) & 0xFF) / 255.0,
                green: CGFloat((rgb >> 8) & 0xFF) / 255.0,
                blue: CGFloat(rgb & 0xFF) / 255.0,
                alpha: 1.0)
    }

    static var modeKey: String {
        get { UserDefaults.standard.string(forKey: "hs_theme_mode") ?? "system" }
        set { UserDefaults.standard.set(newValue, forKey: "hs_theme_mode") }
    }

    static var seedKey: String {
        get { UserDefaults.standard.string(forKey: "hs_theme_seed") ?? "violet" }
        set { UserDefaults.standard.set(newValue, forKey: "hs_theme_seed") }
    }

    static var isAmoled: Bool { modeKey == "amoled" }

    static func seed() -> (key: String, name: String, light: UIColor, dark: UIColor, lightCont: UIColor, darkCont: UIColor, hStart: UIColor, hEnd: UIColor) {
        seeds.first { $0.key == seedKey } ?? seeds[0]
    }

    static func dynamic(_ light: UIColor, _ dark: UIColor) -> UIColor {
        UIColor { traits in traits.userInterfaceStyle == .dark ? dark : light }
    }

    static var accent: UIColor { let s = seed(); return dynamic(s.light, s.dark) }
    static var container: UIColor { let s = seed(); return dynamic(s.lightCont, s.darkCont) }
    static var onContainer: UIColor { let s = seed(); return dynamic(hex(0x1B102E), s.lightCont) }
    static var background: UIColor { dynamic(hex(0xF7F4FB), isAmoled ? .black : hex(0x110F16)) }
    static var surface: UIColor { dynamic(.white, isAmoled ? hex(0x121117) : hex(0x1B1823)) }
    static var surfaceVariant: UIColor { dynamic(hex(0xEFEAF7), isAmoled ? hex(0x1B1922) : hex(0x252130)) }
    static var outline: UIColor { dynamic(hex(0xDAD1E8), isAmoled ? hex(0x2E2A3A) : hex(0x383247)) }
    static var ink: UIColor { dynamic(hex(0x1C1826), hex(0xF2ECF9)) }
    static var muted: UIColor { dynamic(hex(0x6B627B), hex(0xABA1BC)) }
    static var success: UIColor { dynamic(hex(0x1A7F49), hex(0x6CE59A)) }
    static var successContainer: UIColor { dynamic(hex(0xD4F4E0), hex(0x133622)) }
    static var danger: UIColor { dynamic(hex(0xC52C3D), hex(0xFF7A85)) }
    static var gold: UIColor { dynamic(hex(0xD98200), hex(0xFFCA64)) }
    static var verified: UIColor { dynamic(hex(0x1D9BF0), hex(0x69C5FF)) }
    static var uiStyle: UIUserInterfaceStyle {
        switch modeKey {
        case "light": return .light
        case "dark", "amoled": return .dark
        default: return .unspecified
        }
    }
}

enum HerGlyph {
    static func icon(for appId: String, size: CGFloat = 56, tile: UIColor? = nil, cookieColor: UIColor? = nil) -> UIImage {
        let renderer = UIGraphicsImageRenderer(size: CGSize(width: size, height: size))
        return renderer.image { ctx in
            let cg = ctx.cgContext
            let s = size / 108.0
            cg.scaleBy(x: s, y: s)

            let bg = tile ?? ThemeSpec.container
            let fg = cookieColor ?? ThemeSpec.accent

            bg.setFill()
            UIBezierPath(roundedRect: CGRect(x: 0, y: 0, width: 108, height: 108), cornerRadius: 28).fill()

            let flower = UIBezierPath()
            let lobes = 10.0
            for i in 0...180 {
                let theta = Double(i) * Double.pi * 2.0 / 180.0
                let r = 30.5 + 3.4 * cos(lobes * theta)
                let pt = CGPoint(x: 54.0 + r * cos(theta), y: 54.0 + r * sin(theta))
                if i == 0 { flower.move(to: pt) } else { flower.addLine(to: pt) }
            }
            flower.close()
            fg.setFill()
            flower.fill()

            bg.setFill()
            bg.setStroke()
            switch appId {
            case "hermax":
                UIBezierPath(roundedRect: CGRect(x: 39.5, y: 40, width: 6, height: 28), cornerRadius: 3).fill()
                UIBezierPath(roundedRect: CGRect(x: 62.5, y: 40, width: 6, height: 28), cornerRadius: 3).fill()
                UIBezierPath(roundedRect: CGRect(x: 41, y: 50.8, width: 26, height: 6.4), cornerRadius: 2).fill()
            case "hergram":
                let p = UIBezierPath()
                p.move(to: CGPoint(x: 67.5, y: 40.5))
                p.addLine(to: CGPoint(x: 38.5, y: 51.8))
                p.addLine(to: CGPoint(x: 50.2, y: 56.5))
                p.addLine(to: CGPoint(x: 54.8, y: 68.5))
                p.close()
                p.fill()
            case "hertok":
                let circle = UIBezierPath(arcCenter: CGPoint(x: 47.2, y: 62.5), radius: 7.2, startAngle: 0, endAngle: .pi * 2, clockwise: true)
                circle.lineWidth = 6.0
                circle.stroke()
                UIBezierPath(roundedRect: CGRect(x: 52.5, y: 37.5, width: 6, height: 25.5), cornerRadius: 3).fill()
                let tail = UIBezierPath()
                tail.move(to: CGPoint(x: 55.5, y: 37.8))
                tail.addQuadCurve(to: CGPoint(x: 69, y: 47.5), controlPoint: CGPoint(x: 60, y: 46.5))
                tail.lineWidth = 5.8
                tail.lineCapStyle = .round
                tail.stroke()
            case "herlauncher":
                let p = UIBezierPath()
                p.move(to: CGPoint(x: 54, y: 38.2))
                p.addLine(to: CGPoint(x: 69, y: 51))
                p.addLine(to: CGPoint(x: 65, y: 51))
                p.addLine(to: CGPoint(x: 65, y: 67))
                p.addLine(to: CGPoint(x: 57.5, y: 67))
                p.addLine(to: CGPoint(x: 57.5, y: 57.5))
                p.addLine(to: CGPoint(x: 50.5, y: 57.5))
                p.addLine(to: CGPoint(x: 50.5, y: 67))
                p.addLine(to: CGPoint(x: 43, y: 67))
                p.addLine(to: CGPoint(x: 43, y: 51))
                p.addLine(to: CGPoint(x: 39, y: 51))
                p.close()
                p.fill()
            default:
                UIBezierPath(roundedRect: CGRect(x: 41, y: 41, width: 11, height: 11), cornerRadius: 3).fill()
                UIBezierPath(roundedRect: CGRect(x: 56, y: 41, width: 11, height: 11), cornerRadius: 3).fill()
                UIBezierPath(roundedRect: CGRect(x: 41, y: 56, width: 11, height: 11), cornerRadius: 3).fill()
                UIBezierPath(roundedRect: CGRect(x: 56, y: 56, width: 11, height: 11), cornerRadius: 3).fill()
            }
        }
    }
}

class AvatarView: UIView {
    private let imageView = UIImageView()
    private let letterLabel = UILabel()
    private let badgeView = UIImageView()
    private var currentKey: String?

    override init(frame: CGRect) {
        super.init(frame: frame)
        setup()
    }

    required init?(coder: NSCoder) {
        super.init(coder: coder)
        setup()
    }

    private func setup() {
        backgroundColor = ThemeSpec.container
        layer.masksToBounds = false
        imageView.contentMode = .scaleAspectFill
        imageView.clipsToBounds = true
        imageView.translatesAutoresizingMaskIntoConstraints = false
        addSubview(imageView)

        letterLabel.font = .boldSystemFont(ofSize: 18)
        letterLabel.textAlignment = .center
        letterLabel.textColor = ThemeSpec.onContainer
        letterLabel.translatesAutoresizingMaskIntoConstraints = false
        addSubview(letterLabel)

        let cfg = UIImage.SymbolConfiguration(pointSize: 13, weight: .bold)
        badgeView.image = UIImage(systemName: "checkmark.seal.fill", withConfiguration: cfg)
        badgeView.tintColor = ThemeSpec.verified
        badgeView.backgroundColor = ThemeSpec.surface
        badgeView.isHidden = true
        badgeView.translatesAutoresizingMaskIntoConstraints = false
        addSubview(badgeView)

        NSLayoutConstraint.activate([
            imageView.topAnchor.constraint(equalTo: topAnchor),
            imageView.leadingAnchor.constraint(equalTo: leadingAnchor),
            imageView.trailingAnchor.constraint(equalTo: trailingAnchor),
            imageView.bottomAnchor.constraint(equalTo: bottomAnchor),
            letterLabel.centerXAnchor.constraint(equalTo: centerXAnchor),
            letterLabel.centerYAnchor.constraint(equalTo: centerYAnchor),
            badgeView.trailingAnchor.constraint(equalTo: trailingAnchor, constant: 2),
            badgeView.bottomAnchor.constraint(equalTo: bottomAnchor, constant: 2),
            badgeView.widthAnchor.constraint(equalToConstant: 16),
            badgeView.heightAnchor.constraint(equalToConstant: 16)
        ])
    }

    override func layoutSubviews() {
        super.layoutSubviews()
        let r = min(bounds.width, bounds.height) * 0.5
        layer.cornerRadius = r
        imageView.layer.cornerRadius = r
        badgeView.layer.cornerRadius = 8
        letterLabel.font = .boldSystemFont(ofSize: max(13, r * 0.85))
    }

    func bind(url: String?, name: String, verified: Bool) {
        backgroundColor = ThemeSpec.container
        letterLabel.textColor = ThemeSpec.onContainer
        badgeView.backgroundColor = ThemeSpec.surface
        badgeView.tintColor = ThemeSpec.verified
        badgeView.isHidden = !verified

        let cleanName = name.trimmingCharacters(in: .whitespacesAndNewlines)
        letterLabel.text = cleanName.isEmpty ? "?" : String(cleanName.prefix(1)).uppercased()

        let cleanUrl = (url ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        if cleanUrl.isEmpty {
            currentKey = nil
            imageView.image = nil
            imageView.isHidden = true
            letterLabel.isHidden = false
            return
        }
        if cleanUrl == currentKey && imageView.image != nil {
            return
        }
        currentKey = cleanUrl
        imageView.image = nil
        imageView.isHidden = true
        letterLabel.isHidden = false
        Task { [weak self] in
            guard let img = await ImgCache.shared.image(for: cleanUrl) else { return }
            await MainActor.run {
                guard let self = self, self.currentKey == cleanUrl else { return }
                self.imageView.image = img
                self.imageView.isHidden = false
                self.letterLabel.isHidden = true
            }
        }
    }
}

func makeLabel(_ text: String, size: CGFloat = 15, weight: UIFont.Weight = .regular, color: UIColor = ThemeSpec.ink) -> UILabel {
    let l = UILabel()
    l.text = text
    l.numberOfLines = 0
    l.font = .systemFont(ofSize: size, weight: weight)
    l.textColor = color
    return l
}

func makePill(_ text: String, bg: UIColor = ThemeSpec.container, fg: UIColor = ThemeSpec.onContainer) -> UIView {
    let wrap = UIView()
    wrap.backgroundColor = bg
    wrap.layer.cornerRadius = 11
    let lbl = makeLabel(text, size: 11.5, weight: .semibold, color: fg)
    lbl.translatesAutoresizingMaskIntoConstraints = false
    wrap.addSubview(lbl)
    NSLayoutConstraint.activate([
        lbl.topAnchor.constraint(equalTo: wrap.topAnchor, constant: 4),
        lbl.bottomAnchor.constraint(equalTo: wrap.bottomAnchor, constant: -4),
        lbl.leadingAnchor.constraint(equalTo: wrap.leadingAnchor, constant: 9),
        lbl.trailingAnchor.constraint(equalTo: wrap.trailingAnchor, constant: -9)
    ])
    return wrap
}

func makeButton(_ title: String, symbol: String? = nil, filled: Bool = false, bg: UIColor? = nil, fg: UIColor? = nil, handler: @escaping () -> Void) -> UIButton {
    let b = UIButton(type: .system)
    var cfg = filled ? UIButton.Configuration.filled() : UIButton.Configuration.tinted()
    cfg.title = title
    cfg.cornerStyle = .large
    cfg.baseBackgroundColor = bg ?? (filled ? ThemeSpec.accent : ThemeSpec.container)
    cfg.baseForegroundColor = fg ?? (filled ? .white : ThemeSpec.onContainer)
    if let sym = symbol {
        cfg.image = UIImage(systemName: sym)
        cfg.imagePadding = 6
    }
    b.configuration = cfg
    b.addAction(UIAction { _ in handler() }, for: .touchUpInside)
    return b
}

func makeCard() -> UIView {
    let v = UIView()
    v.backgroundColor = ThemeSpec.surface
    v.layer.cornerRadius = 20
    v.layer.borderWidth = 0.75
    v.layer.borderColor = ThemeSpec.outline.cgColor
    return v
}
