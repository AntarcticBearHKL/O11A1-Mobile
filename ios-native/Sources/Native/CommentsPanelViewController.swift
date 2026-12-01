import UIKit

final class CommentsPanelViewController: UIViewController, UITableViewDataSource,
  UITableViewDelegate, UIGestureRecognizerDelegate {
  var embedded = false
  var onSwipeLeft: (() -> Void)?
  var onSwipeRight: (() -> Void)?
  var onSwipeRightBegan: (() -> Void)?
  var onSwipeRightChanged: ((CGFloat) -> Void)?
  var onSwipeRightEnded: ((Bool) -> Void)?
  var onPullDown: ((CGFloat) -> Void)?
  var onPullDownEnded: ((Bool) -> Void)?
  var onScroll: ((CGFloat, CGFloat) -> Void)?
  private let aid: Int64
  private let card = UIView()
  private let blur = UIVisualEffectView(effect: UIBlurEffect(style: .systemUltraThinMaterial))
  private let tint = UIView()
  private let table = UITableView(frame: .zero, style: .plain)
  private let status = UILabel()
  private let headerTitle = UILabel()
  private let headerBar = UIView()
  private let headerBlur = UIVisualEffectView(effect: UIBlurEffect(style: .systemUltraThinMaterial))
  private let sortDock = UIView()
  private let sortBlur = UIVisualEffectView(effect: UIBlurEffect(style: .systemUltraThinMaterial))
  private let latestButton = UIButton(type: .custom)
  private let hotButton = UIButton(type: .custom)
  private var items: [CommentItem] = []
  private var page = 1
  private var sort = 1
  private var loading = false
  private var hasMore = true
  private var dismissPan: UIPanGestureRecognizer?
  private var embeddedSwipePan: UIPanGestureRecognizer?
  private var embeddedSwipeStartX: CGFloat = 0
  private var embeddedSwipeStarted = false
  private var horizontalSwipeSuppressedUntil: CFTimeInterval = 0
  private var pullDownPan: UIPanGestureRecognizer?
  private var pullDownArmed = false
  private var repliesCache: [Int64: [CommentItem]] = [:]
  private var replyVisibleCount: [Int64: Int] = [:]
  private var replyNextPage: [Int64: Int] = [:]
  private var replyHasMore: [Int64: Bool] = [:]
  private var replyServerMore: [Int64: Bool] = [:]
  private var replyExhausted: Set<Int64> = []
  private var expandedRoots: Set<Int64> = []
  private var pendingExpansionRoots: Set<Int64> = []
  private var loadingReplies: Set<Int64> = []
  private var suppressCommentSelection = false
  private var lastDockScrollPosition: CGFloat?
  private var rowHeightOverrides: [Int64: CGFloat] = [:]
  private var lastTableWidth: CGFloat = 0
  private lazy var sizingCell = PanelCommentCell(style: .default, reuseIdentifier: nil)

  init(aid: Int64) {
    self.aid = aid
    super.init(nibName: nil, bundle: nil)
    modalPresentationStyle = .overFullScreen
  }

  required init?(coder: NSCoder) {
    fatalError("init(coder:) has not been implemented")
  }

  override func viewDidLoad() {
    super.viewDidLoad()
    view.backgroundColor = .clear

    card.layer.cornerRadius = NativeTheme.cornerRadius
    card.layer.cornerCurve = .continuous
    card.clipsToBounds = true
    view.addSubview(card)
    card.translatesAutoresizingMaskIntoConstraints = false
    NSLayoutConstraint.activate([
      card.leadingAnchor.constraint(equalTo: view.leadingAnchor),
      card.trailingAnchor.constraint(equalTo: view.trailingAnchor),
      card.topAnchor.constraint(equalTo: view.topAnchor),
      card.bottomAnchor.constraint(equalTo: view.bottomAnchor),
    ])

    blur.clipsToBounds = true
    card.addSubview(blur)
    blur.translatesAutoresizingMaskIntoConstraints = false
    NSLayoutConstraint.activate([
      blur.leadingAnchor.constraint(equalTo: card.leadingAnchor),
      blur.trailingAnchor.constraint(equalTo: card.trailingAnchor),
      blur.topAnchor.constraint(equalTo: card.topAnchor),
      blur.bottomAnchor.constraint(equalTo: card.bottomAnchor),
    ])
    tint.isUserInteractionEnabled = false
    card.addSubview(tint)
    tint.translatesAutoresizingMaskIntoConstraints = false
    NSLayoutConstraint.activate([
      tint.leadingAnchor.constraint(equalTo: card.leadingAnchor),
      tint.trailingAnchor.constraint(equalTo: card.trailingAnchor),
      tint.topAnchor.constraint(equalTo: card.topAnchor),
      tint.bottomAnchor.constraint(equalTo: card.bottomAnchor),
    ])
    applyGlass()

    table.backgroundColor = .clear
    table.separatorStyle = .none
    table.allowsSelection = false
    table.dataSource = self
    table.delegate = self
    table.register(PanelCommentCell.self, forCellReuseIdentifier: PanelCommentCell.reuseID)
    // Every row has one exact height (measured once and cached). No estimated
    // heights means a reload can never show a wrong intermediate row height.
    table.estimatedRowHeight = 0
    table.rowHeight = 44
    table.showsVerticalScrollIndicator = false
    table.contentInsetAdjustmentBehavior = .never
    card.addSubview(table)
    table.translatesAutoresizingMaskIntoConstraints = false
    NSLayoutConstraint.activate([
      table.leadingAnchor.constraint(equalTo: card.leadingAnchor),
      table.trailingAnchor.constraint(equalTo: card.trailingAnchor),
      table.topAnchor.constraint(equalTo: card.topAnchor),
      table.bottomAnchor.constraint(equalTo: card.bottomAnchor),
    ])

    if embedded {
      headerBar.backgroundColor = .clear
      card.addSubview(headerBar)
      headerBar.translatesAutoresizingMaskIntoConstraints = false
      NSLayoutConstraint.activate([
        headerBar.leadingAnchor.constraint(equalTo: card.leadingAnchor),
        headerBar.trailingAnchor.constraint(equalTo: card.trailingAnchor),
        headerBar.topAnchor.constraint(equalTo: card.topAnchor),
        headerBar.heightAnchor.constraint(equalToConstant: 56),
      ])
      headerBlur.isUserInteractionEnabled = false
      headerBlur.contentView.backgroundColor = NativeTheme.glassWhite
      headerBar.addSubview(headerBlur)
      headerBlur.translatesAutoresizingMaskIntoConstraints = false
      NSLayoutConstraint.activate([
        headerBlur.leadingAnchor.constraint(equalTo: headerBar.leadingAnchor),
        headerBlur.trailingAnchor.constraint(equalTo: headerBar.trailingAnchor),
        headerBlur.topAnchor.constraint(equalTo: headerBar.topAnchor),
        headerBlur.bottomAnchor.constraint(equalTo: headerBar.bottomAnchor),
      ])
      let headerLine = UIView()
      headerLine.backgroundColor = NativeTheme.hairline
      headerLine.isUserInteractionEnabled = false
      headerBar.addSubview(headerLine)
      headerLine.translatesAutoresizingMaskIntoConstraints = false
      NSLayoutConstraint.activate([
        headerLine.leadingAnchor.constraint(equalTo: headerBar.leadingAnchor, constant: 18),
        headerLine.trailingAnchor.constraint(equalTo: headerBar.trailingAnchor, constant: -18),
        headerLine.bottomAnchor.constraint(equalTo: headerBar.bottomAnchor),
        headerLine.heightAnchor.constraint(equalToConstant: 0.5),
      ])
    }

    status.font = NativeTheme.bodyFont(13)
    status.textColor = NativeTheme.secondary
    status.textAlignment = .center
    status.numberOfLines = 0
    status.isHidden = true
    card.addSubview(status)
    status.translatesAutoresizingMaskIntoConstraints = false
    NSLayoutConstraint.activate([
      status.centerXAnchor.constraint(equalTo: card.centerXAnchor),
      status.centerYAnchor.constraint(equalTo: card.centerYAnchor),
      status.leadingAnchor.constraint(greaterThanOrEqualTo: card.leadingAnchor, constant: 32),
      status.trailingAnchor.constraint(lessThanOrEqualTo: card.trailingAnchor, constant: -32),
    ])

    sortDock.layer.cornerRadius = NativeTheme.cornerRadius
    sortDock.layer.cornerCurve = .continuous
    sortDock.layer.borderWidth = 1
    sortDock.layer.shadowColor = UIColor.black.cgColor
    sortDock.layer.shadowOpacity = 0.18
    sortDock.layer.shadowRadius = 17
    sortDock.layer.shadowOffset = CGSize(width: 0, height: 7)
    sortDock.clipsToBounds = false
    card.addSubview(sortDock)
    sortDock.translatesAutoresizingMaskIntoConstraints = false
    let sortHeight: CGFloat = embedded ? 36 : 52
    if embedded {
      NSLayoutConstraint.activate([
        sortDock.trailingAnchor.constraint(equalTo: card.trailingAnchor, constant: -14),
        sortDock.topAnchor.constraint(equalTo: card.topAnchor, constant: 10),
        sortDock.heightAnchor.constraint(equalToConstant: sortHeight),
      ])
      headerTitle.text = "评论"
      headerTitle.font = UIFont.systemFont(ofSize: 16, weight: .bold)
      headerTitle.textColor = NativeTheme.foreground
      card.addSubview(headerTitle)
      headerTitle.translatesAutoresizingMaskIntoConstraints = false
      NSLayoutConstraint.activate([
        headerTitle.leadingAnchor.constraint(equalTo: card.leadingAnchor, constant: 18),
        headerTitle.centerYAnchor.constraint(equalTo: sortDock.centerYAnchor),
      ])
    } else {
      NSLayoutConstraint.activate([
        sortDock.centerXAnchor.constraint(equalTo: card.centerXAnchor),
        sortDock.bottomAnchor.constraint(equalTo: card.safeAreaLayoutGuide.bottomAnchor, constant: -16),
        sortDock.heightAnchor.constraint(equalToConstant: sortHeight),
      ])
    }
    sortBlur.isUserInteractionEnabled = false
    sortBlur.layer.cornerRadius = NativeTheme.cornerRadius
    sortBlur.layer.cornerCurve = .continuous
    sortBlur.clipsToBounds = true
    sortDock.addSubview(sortBlur)
    sortBlur.translatesAutoresizingMaskIntoConstraints = false
    NSLayoutConstraint.activate([
      sortBlur.leadingAnchor.constraint(equalTo: sortDock.leadingAnchor),
      sortBlur.trailingAnchor.constraint(equalTo: sortDock.trailingAnchor),
      sortBlur.topAnchor.constraint(equalTo: sortDock.topAnchor),
      sortBlur.bottomAnchor.constraint(equalTo: sortDock.bottomAnchor),
    ])
    let sortButtonWidth: CGFloat = embedded ? 46 : 92
    let sortButtonHeight: CGFloat = embedded ? 30 : 42
    let sortFontSize: CGFloat = embedded ? 13 : 13.5
    let sortInset: CGFloat = embedded ? 6 : 22
    for (index, button) in [latestButton, hotButton].enumerated() {
      button.tag = index
      button.titleLabel?.font = UIFont.systemFont(ofSize: sortFontSize, weight: .bold)
      button.layer.cornerRadius = NativeTheme.cornerRadius
      button.layer.cornerCurve = .continuous
      button.contentEdgeInsets = UIEdgeInsets(top: 0, left: sortInset, bottom: 0, right: sortInset)
      button.widthAnchor.constraint(equalToConstant: sortButtonWidth).isActive = true
      button.heightAnchor.constraint(equalToConstant: sortButtonHeight).isActive = true
      button.addTarget(self, action: #selector(sortTapped(_:)), for: .touchUpInside)
      sortDock.addSubview(button)
      button.translatesAutoresizingMaskIntoConstraints = false
      button.centerYAnchor.constraint(equalTo: sortDock.centerYAnchor).isActive = true
      if index == 0 {
        button.leadingAnchor.constraint(equalTo: sortDock.leadingAnchor, constant: 5).isActive = true
      } else {
        button.leadingAnchor.constraint(equalTo: latestButton.trailingAnchor, constant: 3).isActive = true
        button.trailingAnchor.constraint(equalTo: sortDock.trailingAnchor, constant: -5).isActive = true
      }
    }
    latestButton.setTitle("最新", for: .normal)
    hotButton.setTitle("最热", for: .normal)
    updateSort()
    applyGlass()

    if !embedded {
      let pan = UIPanGestureRecognizer(target: self, action: #selector(handlePan(_:)))
      pan.delegate = self
      view.addGestureRecognizer(pan)
      dismissPan = pan
    } else {
      let swipe = UIPanGestureRecognizer(target: self, action: #selector(handleEmbeddedSwipe(_:)))
      swipe.delegate = self
      view.addGestureRecognizer(swipe)
      table.panGestureRecognizer.require(toFail: swipe)
      embeddedSwipePan = swipe

      let pull = UIPanGestureRecognizer(target: self, action: #selector(handlePullDown(_:)))
      pull.delegate = self
      view.addGestureRecognizer(pull)
      table.panGestureRecognizer.require(toFail: pull)
      pullDownPan = pull
    }

    load(reset: true)
  }

  private func updateInsets() {
    if embedded {
      table.contentInset = UIEdgeInsets(top: 58, left: 0,
                                        bottom: 96 + view.safeAreaInsets.bottom, right: 0)
    } else {
      table.contentInset = UIEdgeInsets(top: view.safeAreaInsets.top + 16, left: 0,
                                        bottom: 102 + view.safeAreaInsets.bottom, right: 0)
    }
  }

  override func viewDidLayoutSubviews() {
    super.viewDidLayoutSubviews()
    updateInsets()
    card.layer.cornerRadius = embedded ? 0 : NativeTheme.cornerRadius
    blur.layer.cornerRadius = embedded ? 0 : NativeTheme.cornerRadius
    tint.layer.cornerRadius = embedded ? 0 : NativeTheme.cornerRadius
    let width = table.bounds.width
    if width > 1, abs(width - lastTableWidth) > 0.5 {
      let anchor = scrollAnchor()
      lastTableWidth = width
      rowHeightOverrides.removeAll()
      CATransaction.begin()
      CATransaction.setDisableActions(true)
      UIView.performWithoutAnimation {
        self.table.reloadData()
        self.table.layoutIfNeeded()
        self.restoreScrollAnchor(anchor)
      }
      CATransaction.commit()
    }
  }

  override func viewSafeAreaInsetsDidChange() {
    super.viewSafeAreaInsetsDidChange()
    updateInsets()
  }

  override func traitCollectionDidChange(_ previousTraitCollection: UITraitCollection?) {
    super.traitCollectionDidChange(previousTraitCollection)
    applyGlass()
    updateSort()
  }

  private func applyGlass() {
    let light = traitCollection.userInterfaceStyle == .light
    blur.isHidden = true
    tint.backgroundColor = light
      ? NativeTheme.surface
      : UIColor(white: 0, alpha: 0.93)
    card.layer.borderWidth = 0.5
    card.layer.borderColor = NativeTheme.hairline.cgColor
    sortBlur.isHidden = true
    if embedded {
      sortDock.backgroundColor = .clear
      sortDock.layer.borderWidth = 0
      sortDock.layer.shadowOpacity = 0
    } else {
      sortDock.layer.borderWidth = 1
      sortDock.layer.borderColor = light
        ? UIColor(white: 0, alpha: 0.08).cgColor
        : UIColor(white: 1, alpha: 0.12).cgColor
      sortDock.layer.shadowOpacity = 0.18
      sortDock.backgroundColor = light
        ? NativeTheme.surface
        : UIColor(white: 0, alpha: 0.82)
    }
  }

  private func updateSort() {
    if embedded {
      for (index, button) in [latestButton, hotButton].enumerated() {
        let on = (index == 0 && sort == 0) || (index == 1 && sort == 1)
        button.backgroundColor = .clear
        button.setTitleColor(on ? NativeTheme.foreground : NativeTheme.secondary,
                             for: .normal)
        button.titleLabel?.font = UIFont.systemFont(ofSize: 13,
                                                    weight: on ? .bold : .medium)
      }
      return
    }
    let light = traitCollection.userInterfaceStyle == .light
    for (index, button) in [latestButton, hotButton].enumerated() {
      let on = (index == 0 && sort == 0) || (index == 1 && sort == 1)
      button.backgroundColor = on
        ? (light ? NativeTheme.foreground : NativeTheme.foreground)
        : .clear
      button.setTitleColor(on ? NativeTheme.background : NativeTheme.secondary, for: .normal)
      button.titleLabel?.font = UIFont.systemFont(ofSize: 13.5, weight: .bold)
    }
  }

  @objc private func sortTapped(_ sender: UIButton) {
    let newSort = sender.tag == 0 ? 0 : 1
    guard newSort != sort else { return }
    sort = newSort
    updateSort()
    load(reset: true)
  }

  private func load(reset: Bool) {
    guard !loading else { return }
    if reset {
      page = 1
      items = []
      hasMore = true
      rowHeightOverrides.removeAll()
      pendingExpansionRoots.removeAll()
      table.reloadData()
      status.text = "正在加载评论…"
      status.isHidden = false
    } else {
      guard hasMore else { return }
      if !items.isEmpty {
        status.isHidden = true
      }
    }
    loading = true
    let pageValue = page
    BiliAPI.shared.comments(aid: aid, page: pageValue, sort: sort) { [weak self] result in
      guard let self = self else { return }
      self.loading = false
      switch result {
      case .failure(let error):
        if self.items.isEmpty {
          self.status.text = error.localizedDescription
          self.status.isHidden = false
        }
      case .success(let values):
        self.items.append(contentsOf: values)
        self.page += 1
        if values.count < 20 {
          self.hasMore = false
        }
        if self.items.isEmpty {
          self.status.text = "还没有评论"
          self.status.isHidden = false
        } else {
          self.status.text = nil
          self.status.isHidden = true
        }
        self.table.reloadData()
      }
    }
  }

  func tableView(_ tableView: UITableView, numberOfRowsInSection section: Int) -> Int {
    return items.count
  }

  func tableView(_ tableView: UITableView, heightForRowAt indexPath: IndexPath) -> CGFloat {
    guard items.indices.contains(indexPath.row) else { return 44 }
    let item = items[indexPath.row]
    if let height = rowHeightOverrides[item.rpid] {
      return height
    }
    let width = table.bounds.width > 1 ? table.bounds.width : view.bounds.width
    guard width > 1 else { return 120 }
    let height = measuredCommentHeight(
      row: indexPath.row,
      expanded: expandedRoots.contains(item.rpid),
      width: width)
    rowHeightOverrides[item.rpid] = height
    return height
  }

  func tableView(_ tableView: UITableView, cellForRowAt indexPath: IndexPath) -> UITableViewCell {
    let cell = tableView.dequeueReusableCell(
      withIdentifier: PanelCommentCell.reuseID, for: indexPath) as! PanelCommentCell
    let item = items[indexPath.row]
    let expanded = expandedRoots.contains(item.rpid)
    let all = repliesCache[item.rpid] ?? []
    let count = min(max(0, replyVisibleCount[item.rpid] ?? 0), all.count)
    let visible = Array(all.prefix(count))
    let hasMore = replyHasMore[item.rpid] ?? (item.replies > count)
    cell.configure(
      item,
      replies: visible,
      expanded: expanded,
      loading: loadingReplies.contains(item.rpid),
      hasMoreReplies: hasMore,
      replyExhausted: replyExhausted.contains(item.rpid))
    cell.onToggleReplies = { [weak self] in
      guard let self = self else { return }
      UIImpactFeedbackGenerator(style: .light).impactOccurred()
      self.toggleReplies(item)
    }
    cell.onLoadMoreReplies = { [weak self] in
      guard let self = self else { return }
      self.loadMoreReplies(item)
    }
    return cell
  }

  func tableView(_ tableView: UITableView, willSelectRowAt indexPath: IndexPath) -> IndexPath? {
    guard items.indices.contains(indexPath.row) else { return nil }
    let item = items[indexPath.row]
    let hasReplies = item.replies > 0
      || !(repliesCache[item.rpid]?.isEmpty ?? true)
    return hasReplies ? indexPath : nil
  }

  func tableView(_ tableView: UITableView, didSelectRowAt indexPath: IndexPath) {
    tableView.deselectRow(at: indexPath, animated: false)
    guard !suppressCommentSelection, items.indices.contains(indexPath.row) else {
      return
    }
    UIImpactFeedbackGenerator(style: .light).impactOccurred()
    toggleReplies(items[indexPath.row])
  }

  private func toggleReplies(_ item: CommentItem) {
    let root = item.rpid
    guard root > 0 else { return }
    let cached = repliesCache[root]
    guard item.replies > 0 || !(cached?.isEmpty ?? true) else { return }
    if expandedRoots.contains(root) {
      expandedRoots.remove(root)
      reloadComment(root)
      return
    }
    if pendingExpansionRoots.contains(root) {
      // The first page is still on its way; ignore repeated taps so the row
      // expands exactly once when the replies are ready.
      return
    }
    let all = cached ?? []
    if all.isEmpty, item.replies > 0, (replyNextPage[root] ?? 1) == 1,
       !loadingReplies.contains(root) {
      // Fetch the first page before expanding. The row then grows exactly
      // once, with the real replies; there is no loading row that changes the
      // layout again a moment later.
      pendingExpansionRoots.insert(root)
      loadingReplies.insert(root)
      setReplyLoading(true, root: root)
      fetchReplyPage(root: root, page: 1, expandWhenLoaded: true)
      return
    }
    expandedRoots.insert(root)
    if replyVisibleCount[root] == nil {
      replyVisibleCount[root] = min(5, all.count)
    }
    if let count = replyVisibleCount[root] {
      replyHasMore[root] = count < all.count || replyServerMore[root] == true
        || (all.isEmpty && item.replies > 0)
    }
    reloadComment(root)
  }

  private func setReplyLoading(_ loading: Bool, root: Int64) {
    guard let index = items.firstIndex(where: { $0.rpid == root }),
          let cell = table.cellForRow(
            at: IndexPath(row: index, section: 0)) as? PanelCommentCell
    else { return }
    cell.setReplyLoading(loading)
  }

  private func loadMoreReplies(_ item: CommentItem) {
    let root = item.rpid
    guard root > 0, expandedRoots.contains(root),
          !loadingReplies.contains(root) else { return }
    let all = repliesCache[root] ?? []
    let count = replyVisibleCount[root] ?? 0
    if count < all.count {
      let next = min(all.count, count + 5)
      replyVisibleCount[root] = next
      let more = next < all.count || replyServerMore[root] == true
      replyHasMore[root] = more
      if !more {
        replyExhausted.insert(root)
      }
      UIImpactFeedbackGenerator(style: .light).impactOccurred()
      reloadComment(root)
      return
    }
    guard replyHasMore[root] == true else { return }
    loadingReplies.insert(root)
    replyHasMore[root] = true
    fetchReplyPage(root: root, page: replyNextPage[root] ?? 1)
  }

  private func fetchReplyPage(root: Int64, page: Int,
                              expandWhenLoaded: Bool = false) {
    BiliAPI.shared.commentReplies(aid: aid, root: root, page: page) { [weak self] result in
      guard let self = self else { return }
      self.loadingReplies.remove(root)
      self.setReplyLoading(false, root: root)
      switch result {
      case .failure:
        self.pendingExpansionRoots.remove(root)
        if self.repliesCache[root] == nil {
          self.repliesCache[root] = []
        }
        self.replyHasMore[root] = self.replyHasMore[root] ?? false
        self.reloadComment(root)
      case .success(let values):
        var existing = self.repliesCache[root] ?? []
        var ids = Set(existing.map { $0.rpid })
        for value in values where !ids.contains(value.rpid) {
          existing.append(value)
          ids.insert(value.rpid)
        }
        self.repliesCache[root] = existing
        self.replyNextPage[root] = page + 1
        self.replyServerMore[root] = values.count >= 20
        let previous = self.replyVisibleCount[root] ?? 0
        self.replyVisibleCount[root] = min(existing.count, previous + 5)
        let shown = self.replyVisibleCount[root] ?? 0
        let more = shown < existing.count || self.replyServerMore[root] == true
        self.replyHasMore[root] = more
        if !expandWhenLoaded && !more {
          self.replyExhausted.insert(root)
        }
        if expandWhenLoaded, self.pendingExpansionRoots.remove(root) != nil {
          // First page arrived: expand once, now that the real replies are
          // known. Nothing changes height a second time after this.
          self.expandedRoots.insert(root)
        }
        self.reloadComment(root)
      }
    }
  }

  private func reloadComment(_ root: Int64) {
    guard let index = items.firstIndex(where: { $0.rpid == root }) else { return }
    let indexPath = IndexPath(row: index, section: 0)
    guard table.numberOfRows(inSection: 0) > index else { return }
    let expanded = expandedRoots.contains(root)
    let width = max(1, table.bounds.width)
    // Freeze every row above the toggled comment before a row reload. Rows
    // that were never measured could otherwise be sized through a different
    // path during the same table pass, which made earlier comments and replies
    // appear to shrink.
    if index > 0 {
      for row in 0..<index {
        let entry = items[row]
        guard rowHeightOverrides[entry.rpid] == nil else { continue }
        rowHeightOverrides[entry.rpid] = measuredCommentHeight(
          row: row,
          expanded: expandedRoots.contains(entry.rpid),
          width: width)
      }
    }
    // Pin the topmost visible row before the height change. Everything above
    // the toggled comment keeps its height, so pinning that row keeps the
    // tapped comment (and the rest of the visible list) at the same spot.
    let anchor = scrollAnchor()
    let oldOffset = table.contentOffset.y
    let oldHeight = rowHeightOverrides[root]
      ?? table.rectForRow(at: indexPath).height
    let measuredHeight = measuredCommentHeight(row: index, expanded: expanded,
                                               width: width)
    // An expanded comment may grow while more replies arrive, but it must
    // never shrink on a load-more reload. Collapsing is the only path that is
    // allowed to reduce the height.
    let targetHeight = expanded ? max(oldHeight, measuredHeight) : measuredHeight
    rowHeightOverrides[root] = targetHeight
    // One synchronous reload with an explicit height: the cell is never laid
    // out through an estimated/self-sized intermediate height. Disabling the
    // Core Animation actions as well stops UIKit from implicitly animating the
    // row bounds, which used to look like the row's spacing grew and snapped
    // back before the list settled.
    var desiredOffset: CGFloat?
    CATransaction.begin()
    CATransaction.setDisableActions(true)
    UIView.performWithoutAnimation {
      self.table.reloadRows(at: [indexPath], with: .none)
      self.table.layoutIfNeeded()
      // Safety net: if the reused cell reports a slightly different fitting
      // height than the sizing cell, apply it now, before anything is drawn.
      if let cell = self.table.cellForRow(at: indexPath) as? PanelCommentCell {
        let fitted = cell.fittingHeight(width: width)
        let applied = expanded ? max(targetHeight, fitted) : fitted
        if abs(applied - targetHeight) > 0.5 {
          self.rowHeightOverrides[root] = applied
          self.table.reloadRows(at: [indexPath], with: .none)
          self.table.layoutIfNeeded()
        }
      }
      if let anchor = anchor {
        let minY = -self.table.adjustedContentInset.top
        let maxY = max(minY, self.table.contentSize.height
          - self.table.bounds.height + self.table.adjustedContentInset.bottom)
        if index >= anchor.index {
          // The tapped row is visible, so every row above it keeps its height.
          // Restore the exact offset instead of letting UIKit chase the new
          // content size; this is what made the list jump on load more.
          desiredOffset = min(maxY, max(minY, oldOffset))
        } else {
          let rowTop = self.table.rectForRow(
            at: IndexPath(row: anchor.index, section: 0)).minY
          desiredOffset = min(maxY, max(minY, rowTop - anchor.screenY))
        }
      } else {
        desiredOffset = oldOffset
      }
    }
    CATransaction.commit()
    if let target = desiredOffset {
      // Apply after the transaction: UIKit can otherwise adjust the offset
      // again when the row's committed height lands.
      table.setContentOffset(CGPoint(x: 0, y: target), animated: false)
      table.layoutIfNeeded()
    }
    if table.numberOfRows(inSection: 0) > index {
      O11A1Trace.mark(
        "comments",
        "reload root=\(root) expanded=\(expanded) row=\(index) h=\(Int(oldHeight))->\(Int(targetHeight)) offset=\(Int(table.contentOffset.y))")
    }
  }

  private struct ScrollAnchor {
    let index: Int
    let screenY: CGFloat
  }

  private func scrollAnchor() -> ScrollAnchor? {
    guard let index = table.indexPathsForVisibleRows?
      .map({ $0.row }).min(),
      items.indices.contains(index) else { return nil }
    let rowTop = table.rectForRow(at: IndexPath(row: index, section: 0)).minY
    return ScrollAnchor(index: index, screenY: rowTop - table.contentOffset.y)
  }

  private func restoreScrollAnchor(_ anchor: ScrollAnchor?) {
    guard let anchor = anchor,
          table.numberOfRows(inSection: 0) > anchor.index else { return }
    let rowTop = table.rectForRow(
      at: IndexPath(row: anchor.index, section: 0)).minY
    let minY = -table.adjustedContentInset.top
    let maxY = max(minY, table.contentSize.height
      - table.bounds.height + table.adjustedContentInset.bottom)
    let target = min(maxY, max(minY, rowTop - anchor.screenY))
    if abs(table.contentOffset.y - target) > 0.5 {
      table.setContentOffset(CGPoint(x: 0, y: target), animated: false)
    }
  }

  private func measuredCommentHeight(row: Int, expanded: Bool,
                                     width: CGFloat) -> CGFloat {
    let item = items[row]
    let all = repliesCache[item.rpid] ?? []
    let count = min(max(0, replyVisibleCount[item.rpid] ?? 0), all.count)
    let cell = sizingCell
    cell.measureOnly = true
    cell.prepareForReuse()
    cell.configure(item, replies: Array(all.prefix(count)),
                   expanded: expanded,
                   loading: loadingReplies.contains(item.rpid),
                   hasMoreReplies: replyHasMore[item.rpid]
                     ?? (item.replies > count),
                   replyExhausted: replyExhausted.contains(item.rpid))
    cell.frame = CGRect(x: 0, y: 0, width: width, height: 10)
    cell.contentView.frame = CGRect(x: 0, y: 0, width: width, height: 10)
    cell.setNeedsLayout()
    cell.layoutIfNeeded()
    return max(1, cell.fittingHeight(width: width))
  }

  func scrollViewDidScroll(_ scrollView: UIScrollView) {
    guard scrollView.contentSize.height > 0 else { return }
    if scrollView.isDragging {
      let position = scrollView.contentOffset.y + scrollView.contentInset.top
      if let last = lastDockScrollPosition {
        let delta = position - last
        if abs(delta) > 2 {
          onScroll?(delta, position)
        }
      }
      lastDockScrollPosition = position
    } else {
      lastDockScrollPosition = nil
    }
    guard hasMore, !loading else { return }
    if scrollView.contentOffset.y > scrollView.contentSize.height - scrollView.bounds.height * 2 {
      load(reset: false)
    }
  }

  @objc private func handlePan(_ gesture: UIPanGestureRecognizer) {
    let width = max(1, view.bounds.width)
    let reference = view.superview ?? view
    let translation = max(0, gesture.translation(in: reference).x)
    switch gesture.state {
    case .changed:
      view.transform = CGAffineTransform(translationX: translation, y: 0)
    case .ended, .cancelled:
      let velocity = gesture.velocity(in: view).x
      if translation > width * 0.24 || velocity > 350 {
        dismiss(animated: false)
      } else {
        UIView.animate(withDuration: 0.22) { self.view.transform = .identity }
      }
    default:
      break
    }
  }

  @objc private func handleEmbeddedSwipe(_ gesture: UIPanGestureRecognizer) {
    switch gesture.state {
    case .began:
      embeddedSwipeStarted = true
      table.isScrollEnabled = false
    case .ended, .cancelled:
      let wasStarted = embeddedSwipeStarted
      embeddedSwipeStarted = false
      table.isScrollEnabled = true
      guard wasStarted else { return }
      let translation = gesture.translation(in: view)
      let velocity = gesture.velocity(in: view)
      let horizontal = abs(translation.x) > abs(translation.y) * 1.25
        || abs(velocity.x) > abs(velocity.y) * 1.5
      guard horizontal,
            abs(translation.x) > 55 || abs(velocity.x) > 420 else { return }
      UIImpactFeedbackGenerator(style: .light).impactOccurred()
      if translation.x < 0 {
        onSwipeLeft?()
      } else {
        onSwipeRight?()
      }
    default:
      break
    }
  }

  func suppressHorizontalSwipe() {
    horizontalSwipeSuppressedUntil = CACurrentMediaTime() + 0.8
    if let pan = embeddedSwipePan, pan.state == .began || pan.state == .changed {
      pan.isEnabled = false
      pan.isEnabled = true
    }
  }

  @objc private func handlePullDown(_ gesture: UIPanGestureRecognizer) {
    let reference = view.superview ?? view
    let translation = max(0, gesture.translation(in: reference).y)
    let progress = min(1, translation / 240)
    switch gesture.state {
    case .changed:
      onPullDown?(progress)
    case .ended, .cancelled:
      let velocity = gesture.velocity(in: reference).y
      onPullDownEnded?(progress > 0.35 || velocity > 450)
    default:
      break
    }
  }

  func gestureRecognizer(_ gestureRecognizer: UIGestureRecognizer,
                         shouldReceive touch: UITouch) -> Bool {
    if gestureRecognizer === pullDownPan {
      let x = touch.location(in: view).x
      let width = max(1, view.bounds.width)
      pullDownArmed = x < width / 6.0 || x > width * 5.0 / 6.0
    }
    if gestureRecognizer === embeddedSwipePan {
      embeddedSwipeStartX = touch.location(in: view).x
    }
    return true
  }

  func gestureRecognizerShouldBegin(_ gestureRecognizer: UIGestureRecognizer) -> Bool {
    guard let pan = gestureRecognizer as? UIPanGestureRecognizer else { return true }
    if pan === pullDownPan {
      guard embedded, pullDownArmed else { return false }
      let velocity = pan.velocity(in: view)
      let translation = pan.translation(in: view)
      return (translation.y > 2 && abs(translation.y) > abs(translation.x) * 1.1)
        || (velocity.y > 60 && abs(velocity.y) > abs(velocity.x) * 1.1)
    }
    if pan === embeddedSwipePan {
      guard CACurrentMediaTime() >= horizontalSwipeSuppressedUntil else {
        return false
      }
      let velocity = pan.velocity(in: view)
      let translation = pan.translation(in: view)
      let horizontal = abs(translation.x) >= 8
        && abs(translation.x) > abs(translation.y) * 1.8
      let flick = abs(velocity.x) > 160
        && abs(velocity.x) > abs(velocity.y) * 2.0
      return horizontal || flick
    }
    guard pan === dismissPan else { return true }
    let velocity = pan.velocity(in: view)
    let translation = pan.translation(in: view)
    return abs(translation.x) > abs(translation.y) * 1.1
      || abs(velocity.x) > abs(velocity.y) * 1.1
  }

  func gestureRecognizer(_ gestureRecognizer: UIGestureRecognizer,
                         shouldRecognizeSimultaneouslyWith otherGestureRecognizer: UIGestureRecognizer) -> Bool {
    return false
  }
}

private final class PanelCommentCell: UITableViewCell {
  static let reuseID = "PanelCommentCell"

  private let avatar = UIImageView()
  private let name = UILabel()
  private let locationLabel = UILabel()
  private let likes = UILabel()
  private let repliesCount = UILabel()
  private let time = UILabel()
  private let replySpinner = UIActivityIndicatorView(style: .medium)
  private let message = CommentMessageLabel()
  private let imageStrip = CommentImageStrip()
  private let repliesStack = UIStackView()
  private let bodyStack = UIStackView()
  private let separator = UIView()
  private let tapDelegate = PanelCellTapDelegate()
  var onToggleReplies: (() -> Void)?
  var onLoadMoreReplies: (() -> Void)?
  var measureOnly = false

  override init(style: UITableViewCell.CellStyle, reuseIdentifier: String?) {
    super.init(style: style, reuseIdentifier: reuseIdentifier)
    backgroundColor = .clear
    contentView.backgroundColor = .clear
    contentView.clipsToBounds = true
    clipsToBounds = true
    selectionStyle = .none

    let tap = UITapGestureRecognizer(target: self, action: #selector(cellTapped))
    tap.delegate = tapDelegate
    tap.cancelsTouchesInView = false
    contentView.addGestureRecognizer(tap)

    avatar.contentMode = .scaleAspectFill
    avatar.clipsToBounds = true
    avatar.layer.cornerRadius = 19
    avatar.layer.cornerCurve = .continuous
    avatar.backgroundColor = NativeTheme.tertiary.withAlphaComponent(0.16)
    avatar.widthAnchor.constraint(equalToConstant: 38).isActive = true
    avatar.heightAnchor.constraint(equalToConstant: 38).isActive = true

    name.font = UIFont.systemFont(ofSize: 14, weight: .semibold)
    name.textColor = NativeTheme.foreground
    name.numberOfLines = 1
    name.lineBreakMode = .byTruncatingTail
    name.setContentCompressionResistancePriority(.defaultLow, for: .horizontal)
    name.setContentHuggingPriority(.defaultLow, for: .horizontal)

    locationLabel.font = UIFont.systemFont(ofSize: 10, weight: .medium)
    locationLabel.textColor = NativeTheme.tertiary
    locationLabel.numberOfLines = 1
    locationLabel.lineBreakMode = .byTruncatingTail
    locationLabel.setContentCompressionResistancePriority(.defaultLow, for: .horizontal)

    for metric in [likes, repliesCount] {
      metric.font = UIFont.monospacedDigitSystemFont(ofSize: 10.5, weight: .medium)
      metric.textAlignment = .left
      metric.numberOfLines = 1
      metric.lineBreakMode = .byTruncatingTail
      metric.setContentHuggingPriority(.required, for: .horizontal)
      metric.setContentCompressionResistancePriority(.required, for: .horizontal)
    }
    repliesCount.isHidden = true

    time.font = UIFont.monospacedDigitSystemFont(ofSize: 10.5, weight: .medium)
    time.textAlignment = .right
    time.numberOfLines = 1
    time.lineBreakMode = .byTruncatingTail
    time.setContentHuggingPriority(.required, for: .horizontal)
    time.setContentCompressionResistancePriority(.required, for: .horizontal)

    locationLabel.widthAnchor.constraint(equalToConstant: 46).isActive = true
    likes.widthAnchor.constraint(equalToConstant: 50).isActive = true
    repliesCount.widthAnchor.constraint(equalToConstant: 40).isActive = true
    time.widthAnchor.constraint(equalToConstant: 60).isActive = true
    let nameFloor = name.widthAnchor.constraint(greaterThanOrEqualToConstant: 28)
    nameFloor.priority = .defaultHigh
    nameFloor.isActive = true

    // One line: avatar, name, IP, likes, replies, publish time. Every item is
    // vertically centred; IP and the two counters keep fixed left-aligned
    // columns so rows line up across the panel.
    let titleRow = UIStackView(
      arrangedSubviews: [avatar, name, locationLabel, likes, repliesCount, time])
    titleRow.axis = .horizontal
    titleRow.alignment = .center
    titleRow.spacing = 8
    titleRow.distribution = .fill
    contentView.addSubview(titleRow)
    titleRow.translatesAutoresizingMaskIntoConstraints = false

    replySpinner.hidesWhenStopped = true
    replySpinner.color = NativeTheme.navBlue
    replySpinner.translatesAutoresizingMaskIntoConstraints = false
    contentView.addSubview(replySpinner)
    NSLayoutConstraint.activate([
      replySpinner.centerXAnchor.constraint(equalTo: repliesCount.centerXAnchor),
      replySpinner.centerYAnchor.constraint(equalTo: repliesCount.centerYAnchor),
    ])

    message.font = UIFont.systemFont(ofSize: 16.5, weight: .regular)
    message.textColor = NativeTheme.foreground.withAlphaComponent(0.9)
    message.textAlignment = .left
    message.numberOfLines = 0
    message.lineBreakMode = .byWordWrapping

    repliesStack.axis = .vertical
    repliesStack.spacing = 22
    repliesStack.isLayoutMarginsRelativeArrangement = true
    repliesStack.layoutMargins = UIEdgeInsets(top: 0, left: 40, bottom: 0, right: 0)
    repliesStack.isHidden = true

    bodyStack.axis = .vertical
    bodyStack.alignment = .fill
    bodyStack.spacing = 14

    let messageWrap = UIView()
    messageWrap.addSubview(message)
    message.translatesAutoresizingMaskIntoConstraints = false
    NSLayoutConstraint.activate([
      message.leadingAnchor.constraint(equalTo: messageWrap.leadingAnchor, constant: 6),
      message.trailingAnchor.constraint(equalTo: messageWrap.trailingAnchor, constant: -6),
      message.topAnchor.constraint(equalTo: messageWrap.topAnchor),
      message.bottomAnchor.constraint(equalTo: messageWrap.bottomAnchor),
    ])
    bodyStack.addArrangedSubview(messageWrap)
    bodyStack.addArrangedSubview(imageStrip)
    bodyStack.addArrangedSubview(repliesStack)
    contentView.addSubview(bodyStack)
    bodyStack.translatesAutoresizingMaskIntoConstraints = false

    separator.backgroundColor = NativeTheme.commentSeparator
    contentView.addSubview(separator)
    separator.translatesAutoresizingMaskIntoConstraints = false

    NSLayoutConstraint.activate([
      titleRow.leadingAnchor.constraint(equalTo: contentView.leadingAnchor, constant: 14),
      titleRow.trailingAnchor.constraint(equalTo: contentView.trailingAnchor, constant: -14),
      titleRow.topAnchor.constraint(equalTo: contentView.topAnchor, constant: 20),

      bodyStack.leadingAnchor.constraint(equalTo: contentView.leadingAnchor, constant: 14),
      bodyStack.trailingAnchor.constraint(equalTo: contentView.trailingAnchor, constant: -14),
      bodyStack.topAnchor.constraint(equalTo: titleRow.bottomAnchor, constant: 6),
      bodyStack.bottomAnchor.constraint(equalTo: contentView.bottomAnchor, constant: -20),

      separator.leadingAnchor.constraint(equalTo: contentView.leadingAnchor, constant: 14),
      separator.trailingAnchor.constraint(equalTo: contentView.trailingAnchor, constant: -14),
      separator.bottomAnchor.constraint(equalTo: contentView.bottomAnchor),
      separator.heightAnchor.constraint(equalToConstant: 0.75),
    ])
  }

  required init?(coder: NSCoder) {
    fatalError("init(coder:) has not been implemented")
  }

  override func prepareForReuse() {
    super.prepareForReuse()
    avatar.image = nil
    name.attributedText = nil
    locationLabel.attributedText = nil
    likes.attributedText = nil
    repliesCount.attributedText = nil
    repliesCount.isHidden = true
    time.attributedText = nil
    imageStrip.setImages([])
    repliesStack.arrangedSubviews.forEach { $0.removeFromSuperview() }
    onToggleReplies = nil
    onLoadMoreReplies = nil
    setReplyLoading(false)
  }

  @objc private func cellTapped() {
    guard !measureOnly else { return }
    onToggleReplies?()
  }

  func setReplyLoading(_ loading: Bool) {
    repliesCount.alpha = loading ? 0 : 1
    if loading {
      replySpinner.startAnimating()
    } else {
      replySpinner.stopAnimating()
    }
  }

  func configure(_ item: CommentItem, replies items: [CommentItem],
                 expanded: Bool, loading: Bool, hasMoreReplies: Bool,
                 replyExhausted: Bool) {
    let displayName = item.name.isEmpty ? "用户" : item.name
    name.attributedText = NSAttributedString(
      string: displayName,
      attributes: [
        .font: UIFont.systemFont(ofSize: 14, weight: .semibold),
        .foregroundColor: NativeTheme.foreground,
        .kern: 0.3,
      ])
    locationLabel.attributedText = locationMetric(item.location, size: 10)
    let timeText = NativeTheme.freshness(Int64(item.time))
    let timeTint = NativeTheme.freshnessColor(Int64(item.time))
    time.attributedText = timeMetric(timeText, tint: timeTint, size: 10.5)
    setMessage(item.message, emotes: item.emotes)
    imageStrip.setImages(item.images, loadImages: !measureOnly)

    likes.attributedText = metric(icon: "heart.fill",
                                  tint: NativeTheme.accent,
                                  value: item.likes,
                                  size: 10.5)
    let count = max(item.replies, items.count)
    repliesCount.isHidden = false
    repliesCount.attributedText = metric(icon: "bubble.left.fill",
                                         tint: NativeTheme.navBlue,
                                         value: count,
                                         size: 10.5)
    if !measureOnly {
      setReplyLoading(loading && !expanded)
    }
    separator.backgroundColor = NativeTheme.commentSeparator
    if !measureOnly {
      ImageLoader.shared.load(item.face, into: avatar)
    }

    repliesStack.arrangedSubviews.forEach { $0.removeFromSuperview() }
    repliesStack.isHidden = !expanded
    defer {
      // UIStackView caches its fitting size while hidden. Invalidate it before
      // the table measures the row again, otherwise the expanded replies can
      // be laid out over the comment above them.
      repliesStack.invalidateIntrinsicContentSize()
      bodyStack.invalidateIntrinsicContentSize()
      setNeedsLayout()
    }
    guard expanded else { return }
    if loading && items.isEmpty {
      let loadingLabel = UILabel()
      loadingLabel.text = "正在加载回复…"
      loadingLabel.font = UIFont.systemFont(ofSize: 13, weight: .regular)
      loadingLabel.textColor = NativeTheme.tertiary
      repliesStack.addArrangedSubview(loadingLabel)
      return
    }
    for reply in items {
      repliesStack.addArrangedSubview(makeReplyRow(reply))
    }
    if hasMoreReplies || replyExhausted {
      let showMore = hasMoreReplies
      let button = OutlineBorderButton(type: .system)
      button.setTitle(
        showMore ? (loading ? "加载中…" : "加载更多回复") : "没有更多回复",
        for: .normal)
      let titleColor = showMore ? NativeTheme.navBlue : NativeTheme.tertiary
      button.setTitleColor(titleColor, for: .normal)
      button.setTitleColor(titleColor, for: .disabled)
      button.titleLabel?.font = UIFont.systemFont(ofSize: 13, weight: .medium)
      button.backgroundColor = .clear
      button.layer.cornerRadius = 3.5
      button.layer.cornerCurve = .continuous
      button.clipsToBounds = true
      button.isEnabled = showMore && !loading
      button.addTarget(self, action: #selector(loadMoreRepliesTapped),
                       for: .touchUpInside)
      button.heightAnchor.constraint(equalToConstant: 48).isActive = true
      repliesStack.addArrangedSubview(button)
    }
  }

  @objc private func loadMoreRepliesTapped() {
    onLoadMoreReplies?()
  }

  /// Content height the expanded row needs at the table's width. Used when the
  /// table keeps the collapsed self-sized height after a reload.
  func fittingHeight(width: CGFloat) -> CGFloat {
    let size = contentView.systemLayoutSizeFitting(
      CGSize(width: max(1, width), height: 0),
      withHorizontalFittingPriority: .required,
      verticalFittingPriority: .fittingSizeLevel)
    return ceil(size.height)
  }

  private func setMessage(_ text: String, emotes: [String: String]) {
    message.configure(
      text: text,
      emotes: emotes,
      font: UIFont.systemFont(ofSize: 16.5, weight: .regular),
      color: NativeTheme.foreground.withAlphaComponent(0.9),
      lineHeight: 26,
      tracking: 0.1,
      emoteSize: 20,
      paragraphSpacing: 0,
      loadEmotes: !measureOnly
    )
  }

  private func locationMetric(_ raw: String, size: CGFloat) -> NSAttributedString {
    var location = raw.trimmingCharacters(in: .whitespacesAndNewlines)
    for prefix in ["IP属地：", "IP属地:", "IP：", "IP:"] {
      if location.hasPrefix(prefix) {
        location = String(location.dropFirst(prefix.count))
        break
      }
    }
    if location.isEmpty { location = "IP未知" }
    let result = NSMutableAttributedString(string: "")
    let configuration = UIImage.SymbolConfiguration(pointSize: 8.5, weight: .semibold)
    if let base = UIImage(systemName: "location.fill", withConfiguration: configuration) {
      let symbol = base.withTintColor(NativeTheme.tertiary, renderingMode: .alwaysOriginal)
      let attachment = NSTextAttachment()
      attachment.image = symbol
      attachment.bounds = CGRect(x: 0, y: -1.2,
                                 width: symbol.size.width,
                                 height: symbol.size.height)
      result.append(NSAttributedString(attachment: attachment))
    }
    result.append(NSAttributedString(
      string: " \(location)",
      attributes: [
        .font: UIFont.systemFont(ofSize: size, weight: .medium),
        .foregroundColor: NativeTheme.tertiary,
        .kern: 0.1,
      ]))
    return result
  }

  private func timeMetric(_ text: String, tint: UIColor,
                          size: CGFloat = 10.5) -> NSAttributedString {
    let result = NSMutableAttributedString(string: "")
    let configuration = UIImage.SymbolConfiguration(pointSize: 9.5, weight: .semibold)
    if let base = UIImage(systemName: "clock", withConfiguration: configuration) {
      let symbol = base.withTintColor(tint, renderingMode: .alwaysOriginal)
      let attachment = NSTextAttachment()
      attachment.image = symbol
      attachment.bounds = CGRect(x: 0, y: -1.2,
                                 width: symbol.size.width,
                                 height: symbol.size.height)
      result.append(NSAttributedString(attachment: attachment))
    }
    result.append(NSAttributedString(
      string: " \(text)",
      attributes: [
        .font: UIFont.monospacedDigitSystemFont(ofSize: size, weight: .medium),
        .foregroundColor: tint,
        .kern: 0.2,
      ]))
    return result
  }

  private func metric(icon: String, tint: UIColor, value: Int,
                      size: CGFloat = 10.5) -> NSAttributedString {
    let result = NSMutableAttributedString(string: "")
    let configuration = UIImage.SymbolConfiguration(pointSize: 9.5, weight: .semibold)
    if let base = UIImage(systemName: icon, withConfiguration: configuration) {
      let symbol = base.withTintColor(tint, renderingMode: .alwaysOriginal)
      let attachment = NSTextAttachment()
      attachment.image = symbol
      attachment.bounds = CGRect(x: 0, y: -1.2,
                                 width: symbol.size.width,
                                 height: symbol.size.height)
      result.append(NSAttributedString(attachment: attachment))
    }
    result.append(NSAttributedString(
      string: " \(o11a1Count(Int64(value)))",
      attributes: [
        .font: UIFont.monospacedDigitSystemFont(ofSize: size, weight: .medium),
        .foregroundColor: NativeTheme.tertiary,
        .kern: 0.1,
      ]))
    return result
  }

  private func makeReplyRow(_ item: CommentItem) -> UIView {
    let replyAvatar = UIImageView()
    replyAvatar.contentMode = .scaleAspectFill
    replyAvatar.clipsToBounds = true
    replyAvatar.layer.cornerRadius = 14
    replyAvatar.layer.cornerCurve = .continuous
    replyAvatar.backgroundColor = NativeTheme.tertiary.withAlphaComponent(0.16)
    replyAvatar.widthAnchor.constraint(equalToConstant: 28).isActive = true
    replyAvatar.heightAnchor.constraint(equalToConstant: 28).isActive = true
    if !measureOnly {
      ImageLoader.shared.load(item.face, into: replyAvatar)
    }

    let replyName = UILabel()
    replyName.attributedText = NSAttributedString(
      string: item.name.isEmpty ? "用户" : item.name,
      attributes: [
        .font: UIFont.systemFont(ofSize: 12.5, weight: .medium),
        .foregroundColor: NativeTheme.secondary,
        .kern: 0.2,
      ])
    replyName.numberOfLines = 1
    replyName.lineBreakMode = .byTruncatingTail
    replyName.setContentCompressionResistancePriority(.defaultLow, for: .horizontal)
    replyName.setContentHuggingPriority(.defaultLow, for: .horizontal)

    let replyLocation = UILabel()
    replyLocation.attributedText = locationMetric(item.location, size: 9.5)
    replyLocation.numberOfLines = 1
    replyLocation.lineBreakMode = .byTruncatingTail

    let replyLikes = UILabel()
    replyLikes.attributedText = metric(icon: "heart.fill",
                                       tint: NativeTheme.accent,
                                       value: item.likes,
                                       size: 10)
    replyLikes.textAlignment = .left
    replyLikes.numberOfLines = 1
    replyLikes.lineBreakMode = .byTruncatingTail

    let replyTime = UILabel()
    let timeText = NativeTheme.freshness(Int64(item.time))
    let timeTint = NativeTheme.freshnessColor(Int64(item.time))
    replyTime.attributedText = timeMetric(timeText, tint: timeTint, size: 10)
    replyTime.textAlignment = .right
    replyTime.numberOfLines = 1
    replyTime.lineBreakMode = .byTruncatingTail

    replyLocation.widthAnchor.constraint(equalToConstant: 46).isActive = true
    replyLikes.widthAnchor.constraint(equalToConstant: 46).isActive = true
    replyTime.widthAnchor.constraint(equalToConstant: 56).isActive = true
    let replyNameFloor = replyName.widthAnchor.constraint(
      greaterThanOrEqualToConstant: 24)
    replyNameFloor.priority = .defaultHigh
    replyNameFloor.isActive = true

    // Reply header and body share the same leading edge. The whole reply is
    // inset one level by repliesStack, so it reads as one indent from the
    // parent comment instead of two.
    let header = UIStackView(
      arrangedSubviews: [replyAvatar, replyName, replyLocation, replyLikes, replyTime])
    header.axis = .horizontal
    header.alignment = .center
    header.spacing = 8
    header.distribution = .fill

    let replyMessage = CommentMessageLabel()
    replyMessage.textAlignment = .left
    replyMessage.configure(
      text: item.message,
      emotes: item.emotes,
      font: UIFont.systemFont(ofSize: 15.5, weight: .regular),
      color: NativeTheme.foreground.withAlphaComponent(0.86),
      lineHeight: 26,
      tracking: 0.08,
      emoteSize: 19,
      paragraphSpacing: 0,
      loadEmotes: !measureOnly
    )

    let replyImages = CommentImageStrip()
    replyImages.setImages(item.images, compact: true, loadImages: !measureOnly)

    let row = UIStackView(arrangedSubviews: [header, replyMessage, replyImages])
    row.axis = .vertical
    row.alignment = .fill
    row.spacing = 8

    return row
  }
}

private final class OutlineBorderButton: UIButton {
  private let borderLayer = CAShapeLayer()

  override init(frame: CGRect) {
    super.init(frame: frame)
    borderLayer.fillColor = UIColor.clear.cgColor
    borderLayer.strokeColor = NativeTheme.navBlue
      .withAlphaComponent(0.55).cgColor
    borderLayer.lineWidth = 1
    layer.addSublayer(borderLayer)
  }

  required init?(coder: NSCoder) {
    fatalError("init(coder:) has not been implemented")
  }

  override func layoutSubviews() {
    super.layoutSubviews()
    borderLayer.frame = bounds
    borderLayer.strokeColor = (isEnabled ? NativeTheme.navBlue : NativeTheme.tertiary)
      .withAlphaComponent(0.55).cgColor
    let rect = bounds.insetBy(dx: 0.5, dy: 0.5)
    borderLayer.path = UIBezierPath(
      roundedRect: rect, cornerRadius: 3.25).cgPath
  }
}

private final class PanelCellTapDelegate: NSObject, UIGestureRecognizerDelegate {
  func gestureRecognizer(_ gestureRecognizer: UIGestureRecognizer,
                         shouldReceive touch: UITouch) -> Bool {
    var view = touch.view
    while let current = view {
      if current is UIControl {
        return false
      }
      if current is CommentImageStrip {
        // Only the picture tile owns the touch (it opens the viewer). Gaps,
        // spacers and the strip background remain part of the reply toggle.
        return !(touch.view is UIImageView)
      }
      view = current.superview
    }
    return true
  }
}
