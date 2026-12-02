import UIKit

/// Global two-finger double tap or long press that flips side-lying mode
/// from any screen.
final class SideLyingShortcut: NSObject, UIGestureRecognizerDelegate {
  static let shared = SideLyingShortcut()

  private weak var host: UIWindow?
  private var gate: UILongPressGestureRecognizer?
  private var holdWork: DispatchWorkItem?
  private var holdStarts: [CGPoint] = []
  private var suppressToken = 0
  private(set) var suppressSingleTap = false
  private var lastTapAt: CFTimeInterval = 0
  private var gestureStartedAt: CFTimeInterval = 0
  private var gestureMoved = false
  private var longPressFired = false
  private let holdDuration: TimeInterval = 0.55
  private let tapWindow: CFTimeInterval = 0.36
  private let doubleTapWindow: CFTimeInterval = 0.50
  private let holdSlop: CGFloat = 20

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
    // single-tap action. A two-finger double tap or a still hold toggles it.
    let press = UILongPressGestureRecognizer(
      target: self, action: #selector(twoFingerPress(_:)))
    press.numberOfTouchesRequired = 2
    press.minimumPressDuration = 0
    press.allowableMovement = holdSlop
    press.cancelsTouchesInView = true
    press.delaysTouchesEnded = true
    press.delegate = self
    window.addGestureRecognizer(press)
    gate = press
  }

  @objc private func twoFingerPress(_ gesture: UILongPressGestureRecognizer) {
    switch gesture.state {
    case .began:
      holdWork?.cancel()
      suppressToken += 1
      suppressSingleTap = true
      gestureStartedAt = CACurrentMediaTime()
      gestureMoved = false
      longPressFired = false
      holdStarts = (0..<gesture.numberOfTouches).map {
        gesture.location(ofTouch: $0, in: gesture.view)
      }
      let work = DispatchWorkItem { [weak self, weak gesture] in
        guard let self = self, let gesture = gesture else { return }
        guard gesture.state == .began || gesture.state == .changed else { return }
        guard !self.holdMoved(gesture) else { return }
        self.longPressFired = true
        self.lastTapAt = 0
        self.holdWork = nil
        self.toggle()
      }
      holdWork = work
      DispatchQueue.main.asyncAfter(deadline: .now() + holdDuration, execute: work)
    case .changed:
      if holdMoved(gesture) {
        gestureMoved = true
        cancelHold()
      }
    case .ended:
      cancelHold()
      let wasLongPress = longPressFired
      let duration = CACurrentMediaTime() - gestureStartedAt
      if !wasLongPress && !gestureMoved && duration <= tapWindow {
        let now = CACurrentMediaTime()
        if now - lastTapAt <= doubleTapWindow {
          lastTapAt = 0
          toggle()
        } else {
          lastTapAt = now
        }
      } else if !wasLongPress {
        lastTapAt = 0
      }
      scheduleSuppressReset(after: 0.35)
    case .cancelled, .failed:
      cancelHold()
      lastTapAt = 0
      scheduleSuppressReset(after: 0.35)
    default:
      break
    }
  }

  private func holdMoved(_ gesture: UILongPressGestureRecognizer) -> Bool {
    let count = gesture.numberOfTouches
    guard count > 0, count == holdStarts.count else { return true }
    for index in 0..<count {
      let point = gesture.location(ofTouch: index, in: gesture.view)
      let start = holdStarts[index]
      let dx = point.x - start.x
      let dy = point.y - start.y
      if hypot(dx, dy) > holdSlop { return true }
    }
    return false
  }

  private func cancelHold() {
    holdWork?.cancel()
    holdWork = nil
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
    // The player uses a deliberate two-finger upward pan for its quality
    // toolbar. Let both recognizers observe it; the side-lying gate cancels
    // itself once the fingers move past its hold slop.
    if let pan = otherGestureRecognizer as? UIPanGestureRecognizer,
       pan.minimumNumberOfTouches == 2 {
      return true
    }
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
  private let titleLabel = UILabel()
  private let enabledState: Bool

  init(enabled: Bool) {
    enabledState = enabled
    super.init(frame: .zero)
    isUserInteractionEnabled = false
    translatesAutoresizingMaskIntoConstraints = false
    layer.cornerRadius = NativeTheme.cornerRadius
    layer.cornerCurve = .continuous
    layer.shadowColor = UIColor.black.cgColor
    layer.shadowOpacity = 0.20
    layer.shadowRadius = 18
    layer.shadowOffset = CGSize(width: 0, height: 8)

    blur.layer.cornerRadius = NativeTheme.cornerRadius
    blur.layer.cornerCurve = .continuous
    blur.clipsToBounds = true
    blur.isUserInteractionEnabled = false
    addSubview(blur)

    tint.layer.cornerRadius = NativeTheme.cornerRadius
    tint.layer.cornerCurve = .continuous
    tint.clipsToBounds = true
    tint.isUserInteractionEnabled = false
    addSubview(tint)

    titleLabel.text = enabledState ? "侧躺模式" : "正常模式"
    titleLabel.font = UIFont.systemFont(ofSize: 18, weight: .semibold)
    titleLabel.textAlignment = .center
    titleLabel.numberOfLines = 1
    addSubview(titleLabel)

    for view in [blur, tint, titleLabel] {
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

      titleLabel.leadingAnchor.constraint(equalTo: leadingAnchor, constant: 28),
      titleLabel.trailingAnchor.constraint(equalTo: trailingAnchor, constant: -28),
      titleLabel.topAnchor.constraint(equalTo: topAnchor, constant: 18),
      titleLabel.bottomAnchor.constraint(equalTo: bottomAnchor, constant: -18),
      widthAnchor.constraint(greaterThanOrEqualToConstant: 210),
      heightAnchor.constraint(greaterThanOrEqualToConstant: 64),
    ])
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
    // Thin material shows the page through the card; the light tint only
    // nudges it toward paper glass instead of an opaque sheet.
    tint.backgroundColor = NativeTheme.glassWhite
    titleLabel.textColor = enabledState ? NativeTheme.navBlue : .white
  }
}
