import UIKit

/// Global two-finger double tap that flips side-lying mode from any screen.
final class SideLyingShortcut: NSObject, UIGestureRecognizerDelegate {
  static let shared = SideLyingShortcut()

  private weak var host: UIWindow?
  private var gate: UILongPressGestureRecognizer?
  private var lastTapAt: CFTimeInterval = 0
  private var pressStartedAt: CFTimeInterval = 0
  private var suppressToken = 0
  private(set) var suppressSingleTap = false
  private let doubleTapWindow: CFTimeInterval = 0.45
  private let pressWindow: CFTimeInterval = 0.36

  func install(on window: UIWindow) {
    host = window
    window.isMultipleTouchEnabled = true
    window.rootViewController?.view.isMultipleTouchEnabled = true
    if let gate = gate, gate.view === window { return }
    if let gate = gate {
      gate.view?.removeGestureRecognizer(gate)
    }
    // Recognize the moment the second finger lands, not on lift. That lets
    // the gate cancel the touch in the card/button below before it can fire a
    // single-tap action. Two completed presses inside the window toggle.
    let press = UILongPressGestureRecognizer(
      target: self, action: #selector(twoFingerPress(_:)))
    press.numberOfTouchesRequired = 2
    press.minimumPressDuration = 0
    press.allowableMovement = 12
    press.cancelsTouchesInView = true
    press.delaysTouchesEnded = true
    press.delegate = self
    window.addGestureRecognizer(press)
    gate = press
  }

  @objc private func twoFingerPress(_ gesture: UILongPressGestureRecognizer) {
    switch gesture.state {
    case .began:
      pressStartedAt = CACurrentMediaTime()
      suppressToken += 1
      suppressSingleTap = true
    case .ended:
      guard pressStartedAt > 0 else { return }
      let duration = CACurrentMediaTime() - pressStartedAt
      pressStartedAt = 0
      if duration <= pressWindow {
        let now = CACurrentMediaTime()
        if now - lastTapAt <= doubleTapWindow {
          lastTapAt = 0
          toggle()
        } else {
          lastTapAt = now
        }
      }
      scheduleSuppressReset(after: 0.55)
    case .cancelled, .failed:
      pressStartedAt = 0
      scheduleSuppressReset(after: 0.25)
    default:
      break
    }
  }

  private func scheduleSuppressReset(after delay: TimeInterval) {
    suppressToken += 1
    let token = suppressToken
    DispatchQueue.main.asyncAfter(deadline: .now() + delay) { [weak self] in
      guard let self = self, token == self.suppressToken else { return }
      self.suppressSingleTap = false
    }
  }

  private func toggle() {
    let enabled = !SideLyingMode.enabled
    SideLyingMode.enabled = enabled
    UIImpactFeedbackGenerator(style: .medium).impactOccurred()
    SideLyingHUD.show(enabled: enabled, in: host ?? gate?.view?.window)
  }

  func gestureRecognizer(
    _ gestureRecognizer: UIGestureRecognizer,
    shouldRecognizeSimultaneouslyWith otherGestureRecognizer: UIGestureRecognizer
  ) -> Bool {
    return false
  }
}

enum SideLyingHUD {
  private static var active: UIView?

  static func show(enabled: Bool, in window: UIWindow?) {
    guard let window = window ?? keyWindow() else { return }
    if let current = active {
      current.removeFromSuperview()
    }

    let card = SideLyingHUDCard(enabled: enabled)
    card.alpha = 0
    card.transform = CGAffineTransform(scaleX: 0.90, y: 0.90)
    window.addSubview(card)
    window.bringSubviewToFront(card)
    NSLayoutConstraint.activate([
      card.centerXAnchor.constraint(equalTo: window.centerXAnchor),
      card.centerYAnchor.constraint(equalTo: window.centerYAnchor),
      card.leadingAnchor.constraint(greaterThanOrEqualTo: window.leadingAnchor,
                                    constant: 24),
      card.trailingAnchor.constraint(lessThanOrEqualTo: window.trailingAnchor,
                                     constant: -24),
    ])
    active = card

    UIView.animate(
      withDuration: 0.34, delay: 0,
      usingSpringWithDamping: 0.80,
      initialSpringVelocity: 0.5,
      options: [.curveEaseOut]) {
      card.alpha = 1
      card.transform = .identity
    }

    DispatchQueue.main.asyncAfter(deadline: .now() + 1.45) {
      guard let current = active, current === card else { return }
      UIView.animate(withDuration: 0.22, delay: 0,
                     options: [.curveEaseIn]) {
        card.alpha = 0
        card.transform = CGAffineTransform(scaleX: 0.96, y: 0.96)
      } completion: { _ in
        if let current = active, current === card {
          active = nil
        }
        card.removeFromSuperview()
      }
    }
  }

  private static func keyWindow() -> UIWindow? {
    return UIApplication.shared.connectedScenes
      .compactMap { $0 as? UIWindowScene }
      .flatMap { $0.windows }
      .first { $0.isKeyWindow }
  }
}

private final class SideLyingHUDCard: UIView {
  private let blur = UIVisualEffectView(effect: UIBlurEffect(style: .systemThinMaterial))
  private let tint = UIView()
  private let iconWrap = UIView()
  private let iconView = UIImageView()
  private let titleLabel = UILabel()
  private let statusLabel = UILabel()
  private let enabledState: Bool

  init(enabled: Bool) {
    enabledState = enabled
    super.init(frame: .zero)
    isUserInteractionEnabled = false
    translatesAutoresizingMaskIntoConstraints = false
    layer.cornerRadius = NativeTheme.cornerRadius
    layer.cornerCurve = .continuous
    layer.borderWidth = 1
    layer.shadowColor = UIColor.black.cgColor
    layer.shadowOpacity = 0.20
    layer.shadowRadius = 18
    layer.shadowOffset = CGSize(width: 0, height: 8)

    blur.layer.cornerRadius = NativeTheme.cornerRadius
    blur.layer.cornerCurve = .continuous
    blur.clipsToBounds = true
    addSubview(blur)

    tint.layer.cornerRadius = NativeTheme.cornerRadius
    tint.layer.cornerCurve = .continuous
    tint.clipsToBounds = true
    tint.isUserInteractionEnabled = false
    addSubview(tint)

    iconWrap.layer.cornerRadius = 10
    iconWrap.layer.cornerCurve = .continuous
    iconWrap.addSubview(iconView)
    iconView.contentMode = .scaleAspectFit
    iconView.translatesAutoresizingMaskIntoConstraints = false

    titleLabel.text = "侧躺模式"
    titleLabel.font = UIFont.systemFont(ofSize: 14, weight: .semibold)
    statusLabel.text = enabled ? "已开启" : "已关闭"
    statusLabel.font = UIFont.systemFont(ofSize: 11.5, weight: .medium)

    let labels = UIStackView(arrangedSubviews: [titleLabel, statusLabel])
    labels.axis = .vertical
    labels.alignment = .leading
    labels.spacing = 2

    let row = UIStackView(arrangedSubviews: [iconWrap, labels])
    row.axis = .horizontal
    row.alignment = .center
    row.spacing = 11
    row.isLayoutMarginsRelativeArrangement = true
    row.layoutMargins = UIEdgeInsets(top: 13, left: 16, bottom: 13, right: 18)
    addSubview(row)

    for view in [blur, tint, iconWrap, row] {
      view.translatesAutoresizingMaskIntoConstraints = false
    }
    NSLayoutConstraint.activate([
      blur.leadingAnchor.constraint(equalTo: leadingAnchor),
      blur.trailingAnchor.constraint(equalTo: trailingAnchor),
      blur.topAnchor.constraint(equalTo: topAnchor),
      blur.bottomAnchor.constraint(equalTo: bottomAnchor),

      tint.leadingAnchor.constraint(equalTo: leadingAnchor),
      tint.trailingAnchor.constraint(equalTo: trailingAnchor),
      tint.topAnchor.constraint(equalTo: topAnchor),
      tint.bottomAnchor.constraint(equalTo: bottomAnchor),

      iconWrap.widthAnchor.constraint(equalToConstant: 34),
      iconWrap.heightAnchor.constraint(equalToConstant: 34),
      iconView.centerXAnchor.constraint(equalTo: iconWrap.centerXAnchor),
      iconView.centerYAnchor.constraint(equalTo: iconWrap.centerYAnchor),
      iconView.widthAnchor.constraint(equalToConstant: 18),
      iconView.heightAnchor.constraint(equalToConstant: 18),

      row.leadingAnchor.constraint(equalTo: leadingAnchor),
      row.trailingAnchor.constraint(equalTo: trailingAnchor),
      row.topAnchor.constraint(equalTo: topAnchor),
      row.bottomAnchor.constraint(equalTo: bottomAnchor),
      widthAnchor.constraint(greaterThanOrEqualToConstant: 156),
    ])

    let symbol = UIImage(systemName: "rectangle.landscape")
      ?? UIImage(systemName: "rectangle")
    iconView.image = symbol?.withConfiguration(
      UIImage.SymbolConfiguration(pointSize: 17, weight: .semibold))
    applyTheme()
  }

  required init?(coder: NSCoder) {
    fatalError("init(coder:) has not been implemented")
  }

  override func layoutSubviews() {
    super.layoutSubviews()
    layer.shadowPath = UIBezierPath(
      roundedRect: bounds,
      cornerRadius: NativeTheme.cornerRadius).cgPath
  }

  override func traitCollectionDidChange(_ previousTraitCollection: UITraitCollection?) {
    super.traitCollectionDidChange(previousTraitCollection)
    applyTheme()
  }

  private func applyTheme() {
    tint.backgroundColor = NativeTheme.sheetGlass
    layer.borderColor = NativeTheme.barBorder.cgColor
    let accent = enabledState ? NativeTheme.navBlue : NativeTheme.secondary
    iconWrap.backgroundColor = accent.withAlphaComponent(0.13)
    iconView.tintColor = accent
    titleLabel.textColor = NativeTheme.foreground
    statusLabel.textColor = enabledState ? NativeTheme.navBlue : NativeTheme.secondary
  }
}
