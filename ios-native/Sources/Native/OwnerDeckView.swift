import UIKit

/// The uploader card. A single owner renders exactly like the original detail
/// card; several collaborators are stacked as a deck and can be swiped through.
final class OwnerDeckView: UIView, UIGestureRecognizerDelegate {
  var onOpenProfile: ((Int64) -> Void)?
  var onFollow: ((VideoOwner, Bool) -> Void)?

  private let pan = UIPanGestureRecognizer()
  private let tap = UITapGestureRecognizer()

  private var cards: [OwnerCardView] = []
  private(set) var owners: [VideoOwner] = []
  private var currentIndex = 0
  private var dragX: CGFloat = 0
  private var spread: CGFloat = 0
  private var isSnapping = false
  private let deckHeight: CGFloat = 180
  private let cardHeight: CGFloat = 138
  private let queueGap: CGFloat = 24
  private var panBaseDrag: CGFloat = 0
  private var panBaseSpread: CGFloat = 0

  private var settleLink: CADisplayLink?
  private var settleStartTime: CFTimeInterval = 0
  private var settleDuration: CFTimeInterval = 0
  private var settleFromDrag: CGFloat = 0
  private var settleFromSpread: CGFloat = 0
  private var settleToDrag: CGFloat = 0
  private var settleToSpread: CGFloat = 0
  private var settleTargetIndex = 0
  private var settlePhase = 0
  private var settleSteps = 0

  override init(frame: CGRect) {
    super.init(frame: frame)
    clipsToBounds = false
    backgroundColor = .clear
    heightAnchor.constraint(equalToConstant: deckHeight).isActive = true

    pan.addTarget(self, action: #selector(handlePan(_:)))
    pan.delegate = self
    pan.cancelsTouchesInView = true
    addGestureRecognizer(pan)

    tap.addTarget(self, action: #selector(deckTapped(_:)))
    tap.delegate = self
    addGestureRecognizer(tap)
  }

  required init?(coder: NSCoder) {
    fatalError("init(coder:) has not been implemented")
  }

  deinit {
    settleLink?.invalidate()
  }

  override func didMoveToWindow() {
    super.didMoveToWindow()
    if window == nil {
      stopSettle()
      dragX = 0
      spread = 0
      applyCardTransforms(drag: 0, spread: 0)
    }
  }

  var deckPan: UIPanGestureRecognizer { pan }

  var isStacked: Bool { cards.count > 1 }

  override func layoutSubviews() {
    super.layoutSubviews()
    let width = bounds.width
    guard width > 1 else { return }
    let top = (deckHeight - cardHeight) / 2
    for card in cards {
      if cards.count == 1 {
        card.transform = .identity
        card.frame = CGRect(x: 0, y: top, width: width, height: cardHeight)
      } else {
        card.bounds = CGRect(x: 0, y: 0, width: width, height: cardHeight)
        card.center = CGPoint(x: width / 2, y: deckHeight / 2)
      }
    }
    if !isSnapping {
      applyCardTransforms(drag: dragX, spread: spread)
    }
  }

  override func traitCollectionDidChange(_ previousTraitCollection: UITraitCollection?) {
    super.traitCollectionDidChange(previousTraitCollection)
    cards.forEach { $0.refreshTheme() }
  }

  // MARK: - Data

  func setOwners(_ newOwners: [VideoOwner]) {
    stopSettle()
    let previousMid = owners.indices.contains(currentIndex) ? owners[currentIndex].mid : 0
    let sameMids = owners.map { $0.mid } == newOwners.map { $0.mid }
    var merged = newOwners
    for index in merged.indices {
      if let old = owners.first(where: { $0.mid == merged[index].mid }) {
        if merged[index].name.isEmpty { merged[index].name = old.name }
        if merged[index].face.isEmpty { merged[index].face = old.face }
        if merged[index].follower == 0 { merged[index].follower = old.follower }
      }
    }
    owners = merged

    if sameMids, cards.count == owners.count {
      for (index, owner) in owners.enumerated() {
        cards[index].update(owner)
      }
      return
    }

    cards.forEach { $0.removeFromSuperview() }
    cards = owners.enumerated().map { index, owner in
      let card = OwnerCardView(owner: owner)
      card.onFollow = { [weak self] next in
        guard let self = self, self.owners.indices.contains(index) else { return }
        self.onFollow?(self.owners[index], next)
      }
      addSubview(card)
      return card
    }
    if let previous = owners.firstIndex(where: { $0.mid == previousMid }) {
      currentIndex = previous
    } else {
      currentIndex = 0
    }
    dragX = 0
    spread = 0
    refreshFollowStates()
    setNeedsLayout()
    layoutIfNeeded()
  }

  func updateOwner(_ owner: VideoOwner) {
    guard let index = owners.firstIndex(where: { $0.mid == owner.mid }) else { return }
    var merged = owner
    if merged.name.isEmpty { merged.name = owners[index].name }
    if merged.face.isEmpty { merged.face = owners[index].face }
    if merged.follower == 0 { merged.follower = owners[index].follower }
    owners[index] = merged
    cards[index].update(merged)
  }

  func setFollowState(mid: Int64, followed: Bool) {
    for card in cards where card.owner.mid == mid {
      card.setFollowing(followed)
    }
  }

  func setFollowBusy(mid: Int64, busy: Bool) {
    for card in cards where card.owner.mid == mid {
      card.setBusy(busy)
    }
  }

  private func refreshFollowStates() {
    for card in cards {
      if let cached = FollowStateStore.cached(mid: card.owner.mid) {
        card.setFollowing(cached)
      }
    }
  }

  // MARK: - Deck motion

  private var maxSteps: Int { max(1, cards.count / 2) }
  private var stepWidth: CGFloat {
    max(1, bounds.width) + queueGap
  }

  @objc private func handlePan(_ gesture: UIPanGestureRecognizer) {
    guard cards.count > 1 else { return }
    let limit = CGFloat(maxSteps) * stepWidth
    switch gesture.state {
    case .began:
      // A new touch takes over the release animation immediately. The deck
      // continues from its current on-screen position instead of waiting for
      // the previous snap to finish.
      stopSettle()
      panBaseDrag = dragX
      panBaseSpread = spread
      applyCardTransforms(drag: dragX, spread: spread)
    case .changed:
      let translation = gesture.translation(in: self).x
      dragX = max(-limit, min(limit, panBaseDrag + translation))
      // A longer ramp makes the stack-to-queue fan visible while the finger
      // moves; the front card itself always tracks the finger one-to-one.
      spread = max(panBaseSpread, fanProgress(abs(dragX)))
      applyCardTransforms(drag: dragX, spread: spread)
    case .ended, .cancelled:
      let velocity = gesture.velocity(in: self).x
      let projected = dragX + velocity * 0.16
      var steps = Int((-projected / stepWidth).rounded())
      steps = max(-maxSteps, min(maxSteps, steps))
      startSettle(steps: steps, velocity: velocity)
    default:
      break
    }
  }

  private func fanProgress(_ distance: CGFloat) -> CGFloat {
    let width = max(1, bounds.width)
    let ramp = max(140, width * 0.5)
    let t = max(0, min(1, distance / ramp))
    return t * t * (3 - 2 * t)
  }

  /// Release animation. It is driven by a display link so a new drag can stop
  /// it mid-flight and continue from the exact positions on screen.
  private func startSettle(steps: Int, velocity: CGFloat) {
    stopSettle()
    guard !cards.isEmpty else { return }
    settleSteps = steps
    settleTargetIndex = ((currentIndex + steps) % cards.count + cards.count) % cards.count
    isSnapping = true
    if steps == 0 {
      beginSettlePhase(
        phase: 0,
        fromDrag: dragX,
        fromSpread: spread,
        toDrag: 0,
        toSpread: 0,
        duration: 0.30)
    } else {
      beginSettlePhase(
        phase: 0,
        fromDrag: dragX,
        fromSpread: spread,
        toDrag: -CGFloat(steps) * stepWidth,
        toSpread: 1,
        duration: 0.22)
    }
  }

  private func beginSettlePhase(phase: Int, fromDrag: CGFloat,
                                fromSpread: CGFloat, toDrag: CGFloat,
                                toSpread: CGFloat, duration: CFTimeInterval) {
    settlePhase = phase
    settleFromDrag = fromDrag
    settleFromSpread = fromSpread
    settleToDrag = toDrag
    settleToSpread = toSpread
    settleDuration = duration
    settleStartTime = CACurrentMediaTime()
    let link = CADisplayLink(target: self, selector: #selector(settleTick(_:)))
    link.add(to: .main, forMode: .common)
    settleLink = link
  }

  @objc private func settleTick(_ link: CADisplayLink) {
    let elapsed = CACurrentMediaTime() - settleStartTime
    let t = max(0, min(1, elapsed / max(0.001, settleDuration)))
    let eased = 1 - pow(1 - t, 3)
    dragX = settleFromDrag + (settleToDrag - settleFromDrag) * eased
    spread = settleFromSpread + (settleToSpread - settleFromSpread) * eased
    applyCardTransforms(drag: dragX, spread: spread)
    if t >= 1 {
      link.invalidate()
      settleLink = nil
      finishSettlePhase()
    }
  }

  private func finishSettlePhase() {
    if settlePhase == 0, settleSteps != 0 {
      // Same visual position, new logical front card.
      currentIndex = settleTargetIndex
      dragX = 0
      spread = 1
      applyCardTransforms(drag: 0, spread: 1)
      beginSettlePhase(
        phase: 1,
        fromDrag: 0,
        fromSpread: 1,
        toDrag: 0,
        toSpread: 0,
        duration: 0.24)
      return
    }
    dragX = 0
    spread = 0
    isSnapping = false
    settleLink = nil
    applyCardTransforms(drag: 0, spread: 0)
    if settleSteps != 0 {
      UISelectionFeedbackGenerator().selectionChanged()
    }
  }

  private func stopSettle() {
    settleLink?.invalidate()
    settleLink = nil
    isSnapping = false
  }

  private func relativeOffset(index: Int, count: Int, drag: CGFloat) -> Int {
    var relative = (index - currentIndex + count) % count
    if relative > count / 2 {
      relative -= count
    } else if relative == count / 2, drag > 0 {
      relative -= count
    }
    return relative
  }

  private struct RestPose {
    let x: CGFloat
    let y: CGFloat
    let rotation: CGFloat
    let scale: CGFloat
  }

  private func restPose(depth: Int) -> RestPose {
    switch depth {
    case 1:
      return RestPose(x: 10, y: 8, rotation: 0.06, scale: 0.97)
    case 2:
      return RestPose(x: -12, y: 16, rotation: -0.075, scale: 0.945)
    default:
      return RestPose(x: 0, y: 0, rotation: 0, scale: 1)
    }
  }

  private func applyCardTransforms(drag: CGFloat, spread value: CGFloat) {
    let count = cards.count
    guard count > 0 else { return }
    if count == 1 {
      cards[0].transform = .identity
      cards[0].layer.zPosition = 100
      cards[0].isUserInteractionEnabled = true
      return
    }
    let width = max(1, bounds.width)
    let step = width + queueGap
    let spread = max(0, min(1, value))
    for (index, card) in cards.enumerated() {
      let relative = relativeOffset(index: index, count: count, drag: drag)
      let order = (index - currentIndex + count) % count
      let depth = min(2, order)
      let rest = restPose(depth: depth)
      let queueX = index == currentIndex
        ? drag
        : CGFloat(relative) * step + drag
      // The front card always follows the finger one-to-one; only the cards
      // behind it animate out of the scattered stack.
      let x = index == currentIndex
        ? drag
        : rest.x + (queueX - rest.x) * spread
      let y = rest.y * (1 - spread)
      let scale = rest.scale + (1 - rest.scale) * spread
      let dragTilt = index == currentIndex ? drag / width * 0.012 : 0
      let rotation = rest.rotation * (1 - spread) + dragTilt
      var transform = CGAffineTransform(translationX: x, y: y)
      transform = transform.rotated(by: rotation)
      transform = transform.scaledBy(x: scale, y: scale)
      card.transform = transform
      card.layer.zPosition = index == currentIndex ? 100 : CGFloat(100 - depth)
      card.isUserInteractionEnabled = index == currentIndex && !isSnapping
    }
  }

  @objc private func deckTapped(_ gesture: UITapGestureRecognizer) {
    guard !cards.isEmpty, !isSnapping,
          owners.indices.contains(currentIndex) else { return }
    let point = gesture.location(in: self)
    if let hit = hitTest(point, with: nil),
       cards[currentIndex].ownsFollowControl(hit) {
      return
    }
    let mid = owners[currentIndex].mid
    guard mid > 0 else { return }
    onOpenProfile?(mid)
  }

  override func gestureRecognizerShouldBegin(_ gestureRecognizer: UIGestureRecognizer) -> Bool {
    guard gestureRecognizer === pan else { return true }
    guard cards.count > 1 else { return false }
    let velocity = pan.velocity(in: self)
    return abs(velocity.x) > abs(velocity.y) * 1.15
  }

  func gestureRecognizer(_ gestureRecognizer: UIGestureRecognizer,
                         shouldReceive touch: UITouch) -> Bool {
    guard let touched = touch.view else { return true }
    // A tap on 关注/已关注 belongs to the button, but a horizontal drag that
    // starts there must still cycle the stacked cards. The pan cancels the
    // button touch once it recognizes, so following cannot fire by accident.
    if gestureRecognizer === tap,
       cards.contains(where: { $0.ownsFollowControl(touched) }) {
      return false
    }
    return true
  }
}

private final class OwnerCardView: UIView {
  private(set) var owner: VideoOwner
  private let hero = ProfileHeroBackground()
  private let ring = ProfileAvatarRing()
  private let avatar = UIImageView()
  private let nameLabel = UILabel()
  private let metaLabel = UILabel()
  private let followButton = UIButton(type: .custom)
  private var following = false
  private var busy = false
  var onFollow: ((Bool) -> Void)?

  init(owner: VideoOwner) {
    self.owner = owner
    super.init(frame: .zero)
    backgroundColor = .clear
    layer.cornerRadius = NativeTheme.cornerRadius
    layer.cornerCurve = .continuous
    clipsToBounds = false

    hero.translatesAutoresizingMaskIntoConstraints = false
    hero.showsBorder = false
    addSubview(hero)

    ring.isUserInteractionEnabled = false
    ring.translatesAutoresizingMaskIntoConstraints = false
    addSubview(ring)

    avatar.contentMode = .scaleAspectFill
    avatar.clipsToBounds = true
    avatar.layer.cornerRadius = 27
    avatar.layer.cornerCurve = .continuous
    avatar.backgroundColor = NativeTheme.tertiary.withAlphaComponent(0.2)
    avatar.translatesAutoresizingMaskIntoConstraints = false
    addSubview(avatar)

    nameLabel.font = UIFont.systemFont(ofSize: 18, weight: .bold)
    nameLabel.textColor = NativeTheme.foreground
    nameLabel.numberOfLines = 1
    nameLabel.lineBreakMode = .byTruncatingTail

    metaLabel.font = UIFont.monospacedDigitSystemFont(ofSize: 9.5, weight: .regular)
    metaLabel.textColor = NativeTheme.secondary
    metaLabel.numberOfLines = 1
    metaLabel.lineBreakMode = .byTruncatingTail

    let info = UIStackView(arrangedSubviews: [nameLabel, metaLabel])
    info.axis = .vertical
    info.alignment = .leading
    info.spacing = 2
    info.translatesAutoresizingMaskIntoConstraints = false
    addSubview(info)

    followButton.titleLabel?.font = UIFont.systemFont(ofSize: 11.5, weight: .bold)
    followButton.layer.cornerRadius = NativeTheme.cornerRadius
    followButton.layer.cornerCurve = .continuous
    followButton.layer.borderWidth = 0.5
    followButton.contentEdgeInsets = UIEdgeInsets(top: 0, left: 14, bottom: 0, right: 14)
    followButton.addTarget(self, action: #selector(followTapped), for: .touchUpInside)
    followButton.translatesAutoresizingMaskIntoConstraints = false
    addSubview(followButton)

    NSLayoutConstraint.activate([
      hero.leadingAnchor.constraint(equalTo: leadingAnchor),
      hero.trailingAnchor.constraint(equalTo: trailingAnchor),
      hero.topAnchor.constraint(equalTo: topAnchor),
      hero.bottomAnchor.constraint(equalTo: bottomAnchor),

      ring.leadingAnchor.constraint(equalTo: leadingAnchor, constant: 16),
      ring.centerYAnchor.constraint(equalTo: centerYAnchor),
      ring.widthAnchor.constraint(equalToConstant: 60),
      ring.heightAnchor.constraint(equalToConstant: 60),

      avatar.centerXAnchor.constraint(equalTo: ring.centerXAnchor),
      avatar.centerYAnchor.constraint(equalTo: ring.centerYAnchor),
      avatar.widthAnchor.constraint(equalToConstant: 54),
      avatar.heightAnchor.constraint(equalToConstant: 54),

      info.leadingAnchor.constraint(equalTo: ring.trailingAnchor, constant: 12),
      info.trailingAnchor.constraint(lessThanOrEqualTo: followButton.leadingAnchor,
                                     constant: -10),
      info.centerYAnchor.constraint(equalTo: centerYAnchor),

      followButton.trailingAnchor.constraint(equalTo: trailingAnchor, constant: -16),
      followButton.centerYAnchor.constraint(equalTo: centerYAnchor),
      followButton.heightAnchor.constraint(equalToConstant: 34),
    ])

    update(owner)
    refreshTheme()
    updateFollowStyle()
  }

  required init?(coder: NSCoder) {
    fatalError("init(coder:) has not been implemented")
  }

  func update(_ owner: VideoOwner) {
    self.owner = owner
    hero.follower = owner.follower
    ring.follower = owner.follower
    nameLabel.text = owner.name.isEmpty ? "UP 主" : owner.name
    metaLabel.text = metaText(owner)
    if !owner.face.isEmpty {
      ImageLoader.shared.load(owner.face, into: avatar, placeholder: nil)
    }
  }

  func setFollowing(_ value: Bool) {
    following = value
    updateFollowStyle()
  }

  func setBusy(_ value: Bool) {
    busy = value
    updateFollowStyle()
  }

  func ownsFollowControl(_ view: UIView) -> Bool {
    return view === followButton || view.isDescendant(of: followButton)
  }

  func refreshTheme() {
    updateFollowStyle()
  }

  private func metaText(_ owner: VideoOwner) -> String {
    if owner.mid > 0, owner.follower > 0 {
      return "UID \(owner.mid) · \(o11a1Count(owner.follower)) 粉丝"
    }
    if owner.mid > 0 {
      return "UID \(owner.mid)"
    }
    if owner.follower > 0 {
      return "\(o11a1Count(owner.follower)) 粉丝"
    }
    return ""
  }

  private func updateFollowStyle() {
    followButton.isEnabled = !busy
    followButton.alpha = busy ? 0.55 : (following ? 0.6 : 1)
    if following {
      followButton.setTitle("已关注", for: .normal)
      followButton.setTitleColor(NativeTheme.navBlue, for: .normal)
      followButton.backgroundColor = NativeTheme.navBlue.withAlphaComponent(0.12)
      followButton.layer.borderColor = NativeTheme.navBlue.withAlphaComponent(0.30).cgColor
    } else {
      followButton.setTitle("关注", for: .normal)
      followButton.setTitleColor(NativeTheme.foreground, for: .normal)
      followButton.backgroundColor = NativeTheme.foreground.withAlphaComponent(0.06)
      followButton.layer.borderColor = NativeTheme.hairline.cgColor
    }
  }

  @objc private func followTapped() {
    guard !busy else { return }
    onFollow?(!following)
  }
}
