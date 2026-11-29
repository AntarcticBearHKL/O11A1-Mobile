import UIKit

/// A deck of collaborator cards. At rest the cards are stacked; a horizontal
/// drag fans them into a row and the release rounds to the nearest owner.
final class OwnerDeckView: UIView, UIGestureRecognizerDelegate {
  var onOpenProfile: ((Int64) -> Void)?
  var onFollow: ((VideoOwner, Bool) -> Void)?

  private let header = UIStackView()
  private let collabIcon = UIImageView()
  private let collabLabel = UILabel()
  private let headerSpacer = UIView()
  private let hintLabel = UILabel()
  private let stage = UIView()
  private let pan = UIPanGestureRecognizer()
  private let tap = UITapGestureRecognizer()

  private var cards: [OwnerCardView] = []
  private(set) var owners: [VideoOwner] = []
  private var currentIndex = 0
  private var dragX: CGFloat = 0
  private var isSnapping = false
  private var stageHeight: NSLayoutConstraint!

  override init(frame: CGRect) {
    super.init(frame: frame)
    clipsToBounds = false
    backgroundColor = .clear

    collabIcon.image = UIImage(systemName: "person.2.fill")
    collabIcon.tintColor = NativeTheme.accent
    collabIcon.contentMode = .scaleAspectFit
    collabIcon.translatesAutoresizingMaskIntoConstraints = false
    NSLayoutConstraint.activate([
      collabIcon.widthAnchor.constraint(equalToConstant: 13),
      collabIcon.heightAnchor.constraint(equalToConstant: 13),
    ])

    collabLabel.font = UIFont.systemFont(ofSize: 11, weight: .bold)
    collabLabel.textColor = NativeTheme.accent
    collabLabel.numberOfLines = 1

    hintLabel.font = NativeTheme.numberFont(10)
    hintLabel.textColor = NativeTheme.tertiary
    hintLabel.textAlignment = .right
    hintLabel.numberOfLines = 1

    headerSpacer.setContentHuggingPriority(.defaultLow, for: .horizontal)
    headerSpacer.setContentCompressionResistancePriority(.defaultLow, for: .horizontal)

    header.axis = .horizontal
    header.alignment = .center
    header.spacing = 6
    header.addArrangedSubview(collabIcon)
    header.addArrangedSubview(collabLabel)
    header.addArrangedSubview(headerSpacer)
    header.addArrangedSubview(hintLabel)

    stage.backgroundColor = .clear
    stage.clipsToBounds = false
    stage.translatesAutoresizingMaskIntoConstraints = false
    stageHeight = stage.heightAnchor.constraint(equalToConstant: 108)
    stageHeight.isActive = true

    let content = UIStackView(arrangedSubviews: [header, stage])
    content.axis = .vertical
    content.alignment = .fill
    content.spacing = 6
    content.translatesAutoresizingMaskIntoConstraints = false
    addSubview(content)
    NSLayoutConstraint.activate([
      content.leadingAnchor.constraint(equalTo: leadingAnchor),
      content.trailingAnchor.constraint(equalTo: trailingAnchor),
      content.topAnchor.constraint(equalTo: topAnchor),
      content.bottomAnchor.constraint(equalTo: bottomAnchor),
    ])

    pan.addTarget(self, action: #selector(handlePan(_:)))
    pan.delegate = self
    pan.cancelsTouchesInView = true
    stage.addGestureRecognizer(pan)

    tap.addTarget(self, action: #selector(stageTapped(_:)))
    tap.delegate = self
    stage.addGestureRecognizer(tap)

    header.isHidden = true
  }

  required init?(coder: NSCoder) {
    fatalError("init(coder:) has not been implemented")
  }

  var deckPan: UIPanGestureRecognizer { pan }

  override var intrinsicContentSize: CGSize {
    let headerHeight: CGFloat = header.isHidden ? 0 : 13
    let spacing: CGFloat = header.isHidden ? 0 : 6
    return CGSize(width: UIView.noIntrinsicMetric,
                  height: headerHeight + spacing + stageHeight.constant)
  }

  override func layoutSubviews() {
    super.layoutSubviews()
    let width = stage.bounds.width
    guard width > 1 else { return }
    let height: CGFloat = 108
    for card in cards {
      card.bounds = CGRect(x: 0, y: 0, width: width, height: height)
      card.center = CGPoint(x: width / 2, y: height / 2)
    }
    if !isSnapping {
      applyCardTransforms(drag: dragX)
    }
  }

  override func traitCollectionDidChange(_ previousTraitCollection: UITraitCollection?) {
    super.traitCollectionDidChange(previousTraitCollection)
    cards.forEach { $0.refreshTheme() }
  }

  // MARK: - Data

  func setOwners(_ newOwners: [VideoOwner]) {
    let previousMid = owners.indices.contains(currentIndex) ? owners[currentIndex].mid : 0
    let sameMids = owners.map { $0.mid } == newOwners.map { $0.mid }
    var merged = newOwners
    for index in merged.indices {
      if let old = owners.first(where: { $0.mid == merged[index].mid }) {
        if merged[index].name.isEmpty { merged[index].name = old.name }
        if merged[index].face.isEmpty { merged[index].face = old.face }
        if merged[index].role.isEmpty { merged[index].role = old.role }
        if merged[index].follower == 0 { merged[index].follower = old.follower }
      }
    }
    owners = merged

    if sameMids, cards.count == owners.count {
      for (index, owner) in owners.enumerated() {
        cards[index].update(owner)
      }
      updateHeader()
      return
    }

    cards.forEach { $0.removeFromSuperview() }
    cards = owners.enumerated().map { index, owner in
      let card = OwnerCardView(owner: owner)
      card.onFollow = { [weak self] next in
        guard let self = self, self.owners.indices.contains(index) else { return }
        self.onFollow?(self.owners[index], next)
      }
      stage.addSubview(card)
      return card
    }
    if let previous = owners.firstIndex(where: { $0.mid == previousMid }) {
      currentIndex = previous
    } else {
      currentIndex = 0
    }
    dragX = 0
    updateHeader()
    refreshFollowStates()
    setNeedsLayout()
    layoutIfNeeded()
  }

  func updateOwner(_ owner: VideoOwner) {
    guard let index = owners.firstIndex(where: { $0.mid == owner.mid }) else { return }
    var merged = owner
    if merged.name.isEmpty { merged.name = owners[index].name }
    if merged.face.isEmpty { merged.face = owners[index].face }
    if merged.role.isEmpty { merged.role = owners[index].role }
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

  private func updateHeader() {
    let multi = owners.count > 1
    header.isHidden = !multi
    stageHeight.constant = multi ? 116 : 108
    invalidateIntrinsicContentSize()
    guard multi else { return }
    collabLabel.text = "联合投稿 · \(owners.count) 位 UP 主"
    hintLabel.text = "左右滑动  \(min(currentIndex + 1, owners.count))/\(owners.count)"
  }

  // MARK: - Deck motion

  @objc private func handlePan(_ gesture: UIPanGestureRecognizer) {
    guard !cards.isEmpty, !isSnapping else { return }
    let width = max(1, stage.bounds.width)
    switch gesture.state {
    case .began:
      dragX = 0
      applyCardTransforms(drag: dragX)
    case .changed:
      var translation = gesture.translation(in: stage).x
      if (currentIndex == 0 && translation > 0)
        || (currentIndex == cards.count - 1 && translation < 0) {
        translation *= 0.26
      }
      dragX = translation
      applyCardTransforms(drag: dragX)
    case .ended, .cancelled:
      let velocity = gesture.velocity(in: stage).x
      let projected = dragX + velocity * 0.16
      let steps = Int((-projected / width).rounded())
      let target = max(0, min(cards.count - 1, currentIndex + steps))
      snap(to: target, velocity: velocity)
    default:
      break
    }
  }

  private func snap(to target: Int, velocity: CGFloat) {
    let width = max(1, stage.bounds.width)
    let targetDrag = -CGFloat(target - currentIndex) * width
    let changed = target != currentIndex
    isSnapping = true
    UIView.animate(
      withDuration: 0.34,
      delay: 0,
      usingSpringWithDamping: 0.88,
      initialSpringVelocity: min(2.4, abs(velocity) / 900),
      options: [.allowUserInteraction, .beginFromCurrentState]
    ) {
      self.applyCardTransforms(drag: targetDrag)
    } completion: { _ in
      self.currentIndex = target
      self.dragX = 0
      self.isSnapping = false
      self.updateHeader()
      self.applyCardTransforms(drag: 0)
      if changed {
        UISelectionFeedbackGenerator().selectionChanged()
      }
    }
  }

  private func applyCardTransforms(drag: CGFloat) {
    let width = max(1, stage.bounds.width)
    let count = cards.count
    guard count > 0 else { return }
    let spread = min(1, abs(drag) / (width * 0.30))
    for (index, card) in cards.enumerated() {
      let relative = CGFloat(index - currentIndex)
      let rowX = relative * width + drag
      let x = index == currentIndex ? drag : rowX * spread
      let order = (index - currentIndex + count) % count
      let depth = min(2, order)
      let restScale = 1 - 0.030 * CGFloat(depth)
      let restY = 3.0 * CGFloat(depth)
      let scale = restScale + (1 - restScale) * spread
      let y = restY * (1 - spread)
      let rotation = index == currentIndex ? drag / width * 0.035 : 0
      var transform = CGAffineTransform(translationX: x, y: y)
      if rotation != 0 {
        transform = transform.rotated(by: rotation)
      }
      transform = transform.scaledBy(x: scale, y: scale)
      card.transform = transform
      card.layer.zPosition = index == currentIndex ? 100 : CGFloat(100 - depth)
      card.isUserInteractionEnabled = index == currentIndex
    }
  }

  @objc private func stageTapped(_ gesture: UITapGestureRecognizer) {
    guard !cards.isEmpty, !isSnapping,
          owners.indices.contains(currentIndex) else { return }
    let point = gesture.location(in: stage)
    if let hit = stage.hitTest(point, with: nil),
       cards[currentIndex].ownsFollowControl(hit) {
      return
    }
    let mid = owners[currentIndex].mid
    guard mid > 0 else { return }
    onOpenProfile?(mid)
  }

  override func gestureRecognizerShouldBegin(_ gestureRecognizer: UIGestureRecognizer) -> Bool {
    guard gestureRecognizer === pan else { return true }
    guard !isSnapping else { return false }
    let velocity = pan.velocity(in: stage)
    return abs(velocity.x) > abs(velocity.y) * 1.15
  }

  func gestureRecognizer(_ gestureRecognizer: UIGestureRecognizer,
                         shouldReceive touch: UITouch) -> Bool {
    guard let touched = touch.view else { return true }
    if cards.contains(where: { $0.ownsFollowControl(touched) }) {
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
    layer.shadowColor = UIColor.black.cgColor
    layer.shadowOpacity = 0.12
    layer.shadowRadius = 18
    layer.shadowOffset = CGSize(width: 0, height: 8)
    clipsToBounds = false

    hero.translatesAutoresizingMaskIntoConstraints = false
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
    layer.shadowColor = UIColor.black.cgColor
    updateFollowStyle()
  }

  private func metaText(_ owner: VideoOwner) -> String {
    var parts: [String] = []
    if !owner.role.isEmpty { parts.append(owner.role) }
    if owner.mid > 0 { parts.append("UID \(owner.mid)") }
    if owner.follower > 0 { parts.append("\(o11a1Count(owner.follower)) 粉丝") }
    return parts.joined(separator: " · ")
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
