import UIKit

/// Multi-select favorite folder drawer. Every row toggles immediately; the
/// new-folder action opens a centered text-input alert.
final class FavoriteFolderSheetViewController: UIViewController,
  UIGestureRecognizerDelegate, UIScrollViewDelegate {
  var aid: Int64 = 0
  var initialFolders: [FavoriteFolder] = []
  var onToggle: ((FavoriteFolder, Bool, @escaping (Bool) -> Void) -> Void)?
  var onClose: (() -> Void)?

  private let drawerRadius: CGFloat = 8
  private let scrim = UIView()
  private let card = UIView()
  private let scroll = UIScrollView()
  private let body = UIStackView()
  private let status = UILabel()
  private var scrollHeight: NSLayoutConstraint?
  private var closePan: UIPanGestureRecognizer?
  private var folders: [FavoriteFolder] = []
  private var busy = Set<Int64>()
  private var loading = false
  private var loadError: String?

  private let alertScrim = UIView()
  private let alertCard = UIView()
  private let alertTitle = UILabel()
  private let nameField = UITextField()
  private let alertError = UILabel()
  private let cancelButton = UIButton(type: .system)
  private let createButton = UIButton(type: .system)
  private var alertCenterY: NSLayoutConstraint?
  private var creating = false

  override func viewDidLoad() {
    super.viewDidLoad()
    view.backgroundColor = .clear

    scrim.backgroundColor = UIColor.black.withAlphaComponent(0.36)
    scrim.addGestureRecognizer(UITapGestureRecognizer(
      target: self, action: #selector(closeTapped)))
    view.addSubview(scrim)
    scrim.translatesAutoresizingMaskIntoConstraints = false
    NSLayoutConstraint.activate([
      scrim.leadingAnchor.constraint(equalTo: view.leadingAnchor),
      scrim.trailingAnchor.constraint(equalTo: view.trailingAnchor),
      scrim.topAnchor.constraint(equalTo: view.topAnchor),
      scrim.bottomAnchor.constraint(equalTo: view.bottomAnchor),
    ])

    card.backgroundColor = NativeTheme.background
    card.layer.cornerRadius = drawerRadius
    card.layer.cornerCurve = .continuous
    card.layer.maskedCorners = [.layerMinXMinYCorner, .layerMaxXMinYCorner]
    card.layer.borderWidth = 0.5
    card.layer.borderColor = NativeTheme.hairline.cgColor
    card.clipsToBounds = true
    view.addSubview(card)
    card.translatesAutoresizingMaskIntoConstraints = false
    let cardWidth = card.widthAnchor.constraint(equalTo: view.widthAnchor)
    cardWidth.priority = UILayoutPriority(999)
    cardWidth.isActive = true
    NSLayoutConstraint.activate([
      card.leadingAnchor.constraint(greaterThanOrEqualTo: view.leadingAnchor),
      card.trailingAnchor.constraint(lessThanOrEqualTo: view.trailingAnchor),
      card.centerXAnchor.constraint(equalTo: view.centerXAnchor),
      card.widthAnchor.constraint(lessThanOrEqualToConstant: 560),
      card.bottomAnchor.constraint(equalTo: view.bottomAnchor),
      card.topAnchor.constraint(greaterThanOrEqualTo: view.safeAreaLayoutGuide.topAnchor,
                                constant: 24),
    ])

    scroll.alwaysBounceVertical = true
    scroll.showsVerticalScrollIndicator = false
    scroll.delegate = self
    card.addSubview(scroll)
    scroll.translatesAutoresizingMaskIntoConstraints = false

    body.axis = .vertical
    body.spacing = 6
    body.alignment = .fill
    scroll.addSubview(body)
    body.translatesAutoresizingMaskIntoConstraints = false

    status.font = UIFont.systemFont(ofSize: 12, weight: .regular)
    status.textColor = NativeTheme.tertiary
    status.textAlignment = .center
    status.numberOfLines = 0
    status.heightAnchor.constraint(equalToConstant: 56).isActive = true

    scrollHeight = scroll.heightAnchor.constraint(equalToConstant: 100)
    NSLayoutConstraint.activate([
      scroll.leadingAnchor.constraint(equalTo: card.leadingAnchor),
      scroll.trailingAnchor.constraint(equalTo: card.trailingAnchor),
      scroll.topAnchor.constraint(equalTo: card.topAnchor, constant: 12),
      scrollHeight!,

      body.leadingAnchor.constraint(equalTo: scroll.contentLayoutGuide.leadingAnchor,
                                    constant: 12),
      body.trailingAnchor.constraint(equalTo: scroll.contentLayoutGuide.trailingAnchor,
                                     constant: -12),
      body.topAnchor.constraint(equalTo: scroll.contentLayoutGuide.topAnchor),
      body.bottomAnchor.constraint(equalTo: scroll.contentLayoutGuide.bottomAnchor),
      body.widthAnchor.constraint(equalTo: scroll.frameLayoutGuide.widthAnchor, constant: -24),
    ])
    scroll.bottomAnchor.constraint(
      equalTo: card.safeAreaLayoutGuide.bottomAnchor, constant: -12).isActive = true

    let pan = UIPanGestureRecognizer(target: self, action: #selector(handlePan(_:)))
    pan.delegate = self
    card.addGestureRecognizer(pan)
    closePan = pan

    setupCreateAlert()
    folders = initialFolders
    rebuild()
    loadFolders()

    NotificationCenter.default.addObserver(
      self, selector: #selector(keyboardChanged(_:)),
      name: UIResponder.keyboardWillChangeFrameNotification, object: nil)
  }

  deinit {
    NotificationCenter.default.removeObserver(self)
  }

  override func viewWillAppear(_ animated: Bool) {
    super.viewWillAppear(animated)
    card.transform = CGAffineTransform(translationX: 0, y: 700)
    scrim.alpha = 0
  }

  override func viewDidAppear(_ animated: Bool) {
    super.viewDidAppear(animated)
    view.layoutIfNeeded()
    UIView.animate(withDuration: 0.28, delay: 0,
                   options: [.curveEaseOut]) {
      self.card.transform = .identity
      self.scrim.alpha = 1
    }
  }

  override func viewDidLayoutSubviews() {
    super.viewDidLayoutSubviews()
    let width = max(1, card.bounds.width - 24)
    let fitting = body.systemLayoutSizeFitting(
      CGSize(width: width, height: UIView.layoutFittingCompressedSize.height),
      withHorizontalFittingPriority: .required,
      verticalFittingPriority: .fittingSizeLevel)
    scrollHeight?.constant = min(max(fitting.height, 44), view.bounds.height * 0.62)
    card.backgroundColor = NativeTheme.background
    card.layer.borderColor = NativeTheme.hairline.cgColor
    alertCard.backgroundColor = NativeTheme.background
    alertCard.layer.borderColor = NativeTheme.hairline.cgColor
  }

  // MARK: - Folders

  private func loadFolders() {
    guard !loading else { return }
    loading = true
    loadError = nil
    if folders.isEmpty { rebuild() }
    BiliAPI.shared.favoriteFolders(aid: aid) { [weak self] result in
      guard let self = self else { return }
      self.loading = false
      switch result {
      case .success(let list):
        self.loadError = nil
        self.folders = list
      case .failure(let error):
        self.loadError = error.localizedDescription
      }
      self.rebuild()
    }
  }

  private func rebuild() {
    body.arrangedSubviews.forEach { $0.removeFromSuperview() }
    if folders.isEmpty {
      status.text = loading ? "正在加载收藏夹…" : (loadError ?? "还没有收藏夹")
      status.textColor = loadError == nil ? NativeTheme.tertiary : NativeTheme.secondary
      body.addArrangedSubview(status)
    } else {
      for folder in folders {
        body.addArrangedSubview(folderRow(folder))
      }
    }
    body.addArrangedSubview(newFolderRow())
    view.setNeedsLayout()
  }

  private func folderRow(_ folder: FavoriteFolder) -> FavoriteFolderRowButton {
    let row = FavoriteFolderRowButton(folder: folder)
    row.addAction(UIAction { [weak self, weak row] _ in
      guard let self = self, let row = row else { return }
      self.toggle(row.folder, row: row)
    }, for: .touchUpInside)
    return row
  }

  private func toggle(_ folder: FavoriteFolder, row: FavoriteFolderRowButton) {
    guard !busy.contains(folder.id), let onToggle = onToggle else { return }
    let next = !folder.faved
    busy.insert(folder.id)
    row.setBusy(true)
    onToggle(folder, next) { [weak self, weak row] ok in
      guard let self = self else { return }
      self.busy.remove(folder.id)
      row?.setBusy(false)
      guard ok, var current = row?.folder else { return }
      current.faved = next
      current.count = max(0, current.count + (next ? 1 : -1))
      row?.apply(current)
      if let index = self.folders.firstIndex(where: { $0.id == current.id }) {
        self.folders[index] = current
      }
    }
  }

  private func newFolderRow() -> UIView {
    let row = UIButton(type: .custom)
    row.heightAnchor.constraint(equalToConstant: 56).isActive = true
    row.setTitle("新建收藏夹", for: .normal)
    row.setTitleColor(NativeTheme.navBlue, for: .normal)
    row.titleLabel?.font = UIFont.systemFont(ofSize: 14.5, weight: .semibold)
    row.backgroundColor = NativeTheme.foreground.withAlphaComponent(0.05)
    row.layer.cornerRadius = 6
    row.layer.cornerCurve = .continuous
    row.addAction(UIAction { [weak self] _ in
      self?.showCreateAlert()
    }, for: .touchUpInside)
    return row
  }

  // MARK: - Create folder alert

  private func setupCreateAlert() {
    alertScrim.backgroundColor = UIColor.black.withAlphaComponent(0.28)
    alertScrim.alpha = 0
    alertScrim.isHidden = true
    alertScrim.addGestureRecognizer(UITapGestureRecognizer(
      target: self, action: #selector(cancelCreate)))
    view.addSubview(alertScrim)
    alertScrim.translatesAutoresizingMaskIntoConstraints = false
    NSLayoutConstraint.activate([
      alertScrim.leadingAnchor.constraint(equalTo: view.leadingAnchor),
      alertScrim.trailingAnchor.constraint(equalTo: view.trailingAnchor),
      alertScrim.topAnchor.constraint(equalTo: view.topAnchor),
      alertScrim.bottomAnchor.constraint(equalTo: view.bottomAnchor),
    ])

    alertCard.backgroundColor = NativeTheme.background
    alertCard.layer.cornerRadius = 12
    alertCard.layer.cornerCurve = .continuous
    alertCard.layer.borderWidth = 0.5
    alertCard.layer.borderColor = NativeTheme.hairline.cgColor
    alertCard.layer.shadowColor = UIColor.black.cgColor
    alertCard.layer.shadowOpacity = 0.18
    alertCard.layer.shadowRadius = 22
    alertCard.layer.shadowOffset = CGSize(width: 0, height: 8)
    alertCard.alpha = 0
    alertCard.isHidden = true
    view.addSubview(alertCard)
    alertCard.translatesAutoresizingMaskIntoConstraints = false

    let content = UIStackView()
    content.axis = .vertical
    content.spacing = 12
    content.alignment = .fill
    content.isLayoutMarginsRelativeArrangement = true
    content.layoutMargins = UIEdgeInsets(top: 18, left: 18, bottom: 18, right: 18)
    alertCard.addSubview(content)
    content.translatesAutoresizingMaskIntoConstraints = false
    NSLayoutConstraint.activate([
      content.leadingAnchor.constraint(equalTo: alertCard.leadingAnchor),
      content.trailingAnchor.constraint(equalTo: alertCard.trailingAnchor),
      content.topAnchor.constraint(equalTo: alertCard.topAnchor),
      content.bottomAnchor.constraint(equalTo: alertCard.bottomAnchor),
    ])

    alertTitle.text = "新建收藏夹"
    alertTitle.font = UIFont.systemFont(ofSize: 16, weight: .bold)
    alertTitle.textColor = NativeTheme.foreground
    alertTitle.textAlignment = .center
    content.addArrangedSubview(alertTitle)

    nameField.placeholder = "收藏夹名称"
    nameField.font = UIFont.systemFont(ofSize: 14, weight: .regular)
    nameField.textColor = NativeTheme.foreground
    nameField.backgroundColor = NativeTheme.surface
    nameField.layer.cornerRadius = 8
    nameField.layer.cornerCurve = .continuous
    nameField.layer.borderWidth = 0.5
    nameField.layer.borderColor = NativeTheme.hairline.cgColor
    nameField.leftView = UIView(frame: CGRect(x: 0, y: 0, width: 12, height: 1))
    nameField.leftViewMode = .always
    nameField.returnKeyType = .done
    nameField.addTarget(self, action: #selector(nameChanged), for: .editingChanged)
    nameField.heightAnchor.constraint(equalToConstant: 42).isActive = true
    content.addArrangedSubview(nameField)

    alertError.font = UIFont.systemFont(ofSize: 11, weight: .regular)
    alertError.textColor = .systemRed
    alertError.numberOfLines = 0
    alertError.isHidden = true
    content.addArrangedSubview(alertError)

    let buttons = UIStackView()
    buttons.axis = .horizontal
    buttons.spacing = 8
    buttons.distribution = .fillEqually
    content.addArrangedSubview(buttons)

    cancelButton.setTitle("取消", for: .normal)
    cancelButton.setTitleColor(NativeTheme.foreground, for: .normal)
    cancelButton.titleLabel?.font = UIFont.systemFont(ofSize: 14, weight: .semibold)
    cancelButton.backgroundColor = NativeTheme.foreground.withAlphaComponent(0.05)
    cancelButton.layer.cornerRadius = 6
    cancelButton.layer.cornerCurve = .continuous
    cancelButton.heightAnchor.constraint(equalToConstant: 44).isActive = true
    cancelButton.addTarget(self, action: #selector(cancelCreate), for: .touchUpInside)
    buttons.addArrangedSubview(cancelButton)

    createButton.setTitle("创建", for: .normal)
    createButton.setTitleColor(NativeTheme.navBlue, for: .normal)
    createButton.titleLabel?.font = UIFont.systemFont(ofSize: 14, weight: .semibold)
    createButton.backgroundColor = NativeTheme.navSoft
    createButton.layer.cornerRadius = 6
    createButton.layer.cornerCurve = .continuous
    createButton.heightAnchor.constraint(equalToConstant: 44).isActive = true
    createButton.addTarget(self, action: #selector(createTapped), for: .touchUpInside)
    buttons.addArrangedSubview(createButton)

    let width = alertCard.widthAnchor.constraint(equalToConstant: 300)
    width.priority = UILayoutPriority(750)
    NSLayoutConstraint.activate([
      alertCard.centerXAnchor.constraint(equalTo: view.centerXAnchor),
      alertCard.leadingAnchor.constraint(greaterThanOrEqualTo: view.leadingAnchor,
                                         constant: 24),
      alertCard.trailingAnchor.constraint(lessThanOrEqualTo: view.trailingAnchor,
                                          constant: -24),
      width,
    ])
    alertCenterY = alertCard.centerYAnchor.constraint(equalTo: view.centerYAnchor)
    alertCenterY?.isActive = true
    updateCreateEnabled()
  }

  private func showCreateAlert() {
    alertError.isHidden = true
    nameField.text = ""
    updateCreateEnabled()
    alertScrim.isHidden = false
    alertCard.isHidden = false
    alertScrim.alpha = 0
    alertCard.alpha = 0
    alertCard.transform = CGAffineTransform(scaleX: 0.92, y: 0.92)
    UIView.animate(withDuration: 0.2, delay: 0,
                   options: [.curveEaseOut]) {
      self.alertScrim.alpha = 1
      self.alertCard.alpha = 1
      self.alertCard.transform = .identity
    }
    nameField.becomeFirstResponder()
  }

  @objc private func cancelCreate() {
    nameField.resignFirstResponder()
    UIView.animate(withDuration: 0.16, delay: 0,
                   options: [.curveEaseIn]) {
      self.alertScrim.alpha = 0
      self.alertCard.alpha = 0
      self.alertCard.transform = CGAffineTransform(scaleX: 0.96, y: 0.96)
    } completion: { _ in
      self.alertScrim.isHidden = true
      self.alertCard.isHidden = true
    }
  }

  @objc private func nameChanged() {
    updateCreateEnabled()
  }

  private func updateCreateEnabled() {
    let name = nameField.text?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
    createButton.isEnabled = !creating && !name.isEmpty
    createButton.alpha = createButton.isEnabled ? 1 : 0.45
  }

  @objc private func createTapped() {
    let name = nameField.text?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
    guard !name.isEmpty else {
      alertError.text = "请输入收藏夹名称"
      alertError.isHidden = false
      return
    }
    guard !creating else { return }
    creating = true
    alertError.isHidden = true
    updateCreateEnabled()
    createButton.setTitle("创建中…", for: .normal)
    BiliAPI.shared.createFavoriteFolder(title: name) { [weak self] result in
      guard let self = self else { return }
      self.creating = false
      self.createButton.setTitle("创建", for: .normal)
      self.updateCreateEnabled()
      switch result {
      case .failure(let error):
        self.alertError.text = error.localizedDescription
        self.alertError.isHidden = false
      case .success(let folder):
        self.cancelCreate()
        var created = folder
        created.faved = false
        self.folders.append(created)
        self.rebuild()
        self.activate(created)
      }
    }
  }

  private func activate(_ folder: FavoriteFolder) {
    guard let onToggle = onToggle else { return }
    onToggle(folder, true) { [weak self] ok in
      guard let self = self, ok else { return }
      if let index = self.folders.firstIndex(where: { $0.id == folder.id }) {
        self.folders[index].faved = true
        self.folders[index].count = max(1, self.folders[index].count + 1)
      }
      self.rebuild()
    }
  }

  // MARK: - Keyboard

  @objc private func keyboardChanged(_ note: Notification) {
    guard alertCard.isHidden == false,
          let frame = note.userInfo?[UIResponder.keyboardFrameEndUserInfoKey] as? CGRect
    else { return }
    let overlap = max(0, view.bounds.maxY - frame.minY)
    alertCenterY?.constant = overlap > 0 ? -(overlap / 2) : 0
    UIView.animate(withDuration: 0.24) {
      self.view.layoutIfNeeded()
    }
  }

  // MARK: - Close

  func scrollViewWillEndDragging(_ scrollView: UIScrollView,
                                 withVelocity velocity: CGPoint,
                                 targetContentOffset: UnsafeMutablePointer<CGPoint>) {
    guard scrollView === scroll, alertCard.isHidden else { return }
    let pull = max(0, -scrollView.contentOffset.y)
    if pull > 80 || (pull > 10 && velocity.y > 0.5) {
      closeTapped()
    }
  }

  func scrollViewDidEndDragging(_ scrollView: UIScrollView,
                                willDecelerate decelerate: Bool) {
    guard scrollView === scroll, alertCard.isHidden, !decelerate else { return }
    if max(0, -scrollView.contentOffset.y) > 60 {
      closeTapped()
    }
  }

  @objc private func closeTapped() {
    if !alertCard.isHidden {
      cancelCreate()
      return
    }
    onClose?()
    guard let pan = closePan else {
      dismiss(animated: true)
      return
    }
    pan.isEnabled = false
    UIView.animate(withDuration: 0.22, delay: 0,
                   options: [.curveEaseIn]) {
      self.card.transform = CGAffineTransform(
        translationX: 0, y: max(300, self.card.bounds.height))
      self.scrim.alpha = 0
    } completion: { _ in
      self.dismiss(animated: false)
    }
  }

  @objc private func handlePan(_ gesture: UIPanGestureRecognizer) {
    guard alertCard.isHidden else { return }
    let translation = max(0, gesture.translation(in: view).y)
    switch gesture.state {
    case .changed:
      card.transform = CGAffineTransform(translationX: 0, y: translation)
      scrim.alpha = 1 - min(0.7, translation / max(1, view.bounds.height))
    case .ended, .cancelled:
      if translation > 90 || gesture.velocity(in: view).y > 600 {
        closeTapped()
      } else {
        UIView.animate(withDuration: 0.2) {
          self.card.transform = .identity
          self.scrim.alpha = 1
        }
      }
    default:
      break
    }
  }

  func gestureRecognizerShouldBegin(_ gestureRecognizer: UIGestureRecognizer) -> Bool {
    guard let pan = gestureRecognizer as? UIPanGestureRecognizer,
          pan === closePan else { return true }
    let velocity = pan.velocity(in: view)
    return velocity.y > 0 && abs(velocity.y) > abs(velocity.x)
  }

  func gestureRecognizer(_ gestureRecognizer: UIGestureRecognizer,
                         shouldReceive touch: UITouch) -> Bool {
    if gestureRecognizer === closePan,
       touch.view?.isDescendant(of: scroll) == true {
      return false
    }
    return true
  }
}

private final class FavoriteFolderRowButton: UIButton {
  var folder: FavoriteFolder
  private let nameLabel = UILabel()
  private let countLabel = UILabel()
  private let check = UIImageView()

  init(folder: FavoriteFolder) {
    self.folder = folder
    super.init(frame: .zero)
    layer.cornerRadius = 6
    layer.cornerCurve = .continuous
    heightAnchor.constraint(equalToConstant: 64).isActive = true

    nameLabel.font = UIFont.systemFont(ofSize: 15, weight: .medium)
    nameLabel.numberOfLines = 1
    nameLabel.isUserInteractionEnabled = false
    addSubview(nameLabel)
    nameLabel.translatesAutoresizingMaskIntoConstraints = false

    countLabel.font = UIFont.systemFont(ofSize: 11, weight: .regular)
    countLabel.textColor = NativeTheme.tertiary
    countLabel.numberOfLines = 1
    countLabel.isUserInteractionEnabled = false
    addSubview(countLabel)
    countLabel.translatesAutoresizingMaskIntoConstraints = false

    check.contentMode = .scaleAspectFit
    check.isUserInteractionEnabled = false
    addSubview(check)
    check.translatesAutoresizingMaskIntoConstraints = false

    NSLayoutConstraint.activate([
      nameLabel.leadingAnchor.constraint(equalTo: leadingAnchor, constant: 14),
      nameLabel.topAnchor.constraint(equalTo: topAnchor, constant: 12),
      nameLabel.trailingAnchor.constraint(lessThanOrEqualTo: check.leadingAnchor,
                                          constant: -8),
      countLabel.leadingAnchor.constraint(equalTo: nameLabel.leadingAnchor),
      countLabel.topAnchor.constraint(equalTo: nameLabel.bottomAnchor, constant: 3),
      countLabel.trailingAnchor.constraint(lessThanOrEqualTo: check.leadingAnchor,
                                           constant: -8),
      check.trailingAnchor.constraint(equalTo: trailingAnchor, constant: -14),
      check.centerYAnchor.constraint(equalTo: centerYAnchor),
      check.widthAnchor.constraint(equalToConstant: 22),
      check.heightAnchor.constraint(equalToConstant: 22),
    ])
    apply(folder)
  }

  required init?(coder: NSCoder) {
    fatalError("init(coder:) has not been implemented")
  }

  func apply(_ value: FavoriteFolder) {
    folder = value
    nameLabel.text = value.title
    nameLabel.textColor = value.faved ? NativeTheme.navBlue : NativeTheme.foreground
    countLabel.text = "\(value.count) 个内容"
    backgroundColor = value.faved
      ? NativeTheme.navSoft
      : NativeTheme.foreground.withAlphaComponent(0.05)
    let config = UIImage.SymbolConfiguration(pointSize: 19, weight: .semibold)
    check.image = UIImage(systemName: value.faved ? "checkmark.circle.fill" : "circle",
                          withConfiguration: config)
    check.tintColor = value.faved ? NativeTheme.navBlue : NativeTheme.tertiary
    accessibilityLabel = value.title
    accessibilityValue = value.faved ? "已收藏" : "未收藏"
  }

  func setBusy(_ value: Bool) {
    isEnabled = !value
    alpha = value ? 0.55 : 1
  }
}
