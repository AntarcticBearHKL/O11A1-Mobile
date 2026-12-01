import UIKit

/// Followed creators' timeline. Chrome is deliberately absent: the list runs
/// under one soft top blur, and the whole page is a flat stack of posts split
/// by the same dividers used by comments.
final class DynamicViewController: UIViewController, UITableViewDataSource,
  UITableViewDelegate {
  var onOpenVideo: ((VideoItem) -> Void)?
  var onOpenComments: ((DynamicItem) -> Void)?
  var onProfile: ((Int64) -> Void)?
  var onOpenArticle: ((Int64, String) -> Void)?
  var onOpenLink: ((String, String) -> Void)?
  var onLogin: (() -> Void)?
  var onToolbar: ((Bool) -> Void)?

  private let table = UITableView(frame: .zero, style: .plain)
  private let refreshControl = UIRefreshControl()

  private let loadingStack = UIStackView()
  private let loadingSpinner = UIActivityIndicatorView(style: .medium)
  private let loadingLabel = UILabel()

  private let stateStack = UIStackView()
  private let stateIconWrap = UIView()
  private let stateIcon = UIImageView()
  private let stateTitle = UILabel()
  private let stateDetail = UILabel()
  private let stateButton = UIButton(type: .system)

  private let footer = UIView()
  private let footerSpinner = UIActivityIndicatorView(style: .medium)

  private var items: [DynamicItem] = []
  private var offset = ""
  private var loading = false
  private var hasMore = true
  private var failed = false
  private var needsLogin = false
  private var requestToken = 0
  private var pendingRefresh = false

  private var lastScrollY: CGFloat = 0
  private var toolbarHidden = false
  private var lastToolbarChange: CFTimeInterval = 0
  private let sizingCell = DynamicPostCell(style: .default, reuseIdentifier: nil)
  private var heightCache: [String: CGFloat] = [:]
  private var heightCacheWidth: CGFloat = 0

  override func viewDidLoad() {
    super.viewDidLoad()
    view.backgroundColor = NativeTheme.background

    buildList()
    buildLoading()
    buildState()
    buildFooter()
    reload()
  }

  override func viewWillAppear(_ animated: Bool) {
    super.viewWillAppear(animated)
    toolbarHidden = false
    onToolbar?(false)
  }

  override func viewDidLayoutSubviews() {
    super.viewDidLayoutSubviews()
    updateInsets()
    if table.tableFooterView === footer {
      footer.frame = CGRect(x: 0, y: 0, width: view.bounds.width, height: 44)
    }
  }

  override func viewSafeAreaInsetsDidChange() {
    super.viewSafeAreaInsetsDidChange()
    updateInsets()
  }

  private func updateInsets() {
    table.contentInset = UIEdgeInsets(top: view.safeAreaInsets.top + 12,
                                      left: 0,
                                      bottom: 112 + view.safeAreaInsets.bottom,
                                      right: 0)
    table.verticalScrollIndicatorInsets.top = view.safeAreaInsets.top
  }

  private func buildList() {
    table.backgroundColor = .clear
    table.separatorStyle = .none
    table.dataSource = self
    table.delegate = self
    table.sectionHeaderHeight = 0
    table.sectionFooterHeight = 0
    if #available(iOS 15.0, *) {
      table.sectionHeaderTopPadding = 0
    }
    table.rowHeight = UITableView.automaticDimension
    table.estimatedRowHeight = 700
    table.register(DynamicPostCell.self, forCellReuseIdentifier: DynamicPostCell.reuseID)
    table.showsVerticalScrollIndicator = false
    table.contentInsetAdjustmentBehavior = .never
    table.allowsSelection = false
    table.backgroundView = nil
    refreshControl.tintColor = NativeTheme.navBlue
    refreshControl.addTarget(self, action: #selector(refreshPulled), for: .valueChanged)
    table.refreshControl = refreshControl
    view.addSubview(table)
    table.translatesAutoresizingMaskIntoConstraints = false
    NSLayoutConstraint.activate([
      table.leadingAnchor.constraint(equalTo: view.leadingAnchor),
      table.trailingAnchor.constraint(equalTo: view.trailingAnchor),
      table.topAnchor.constraint(equalTo: view.topAnchor),
      table.bottomAnchor.constraint(equalTo: view.bottomAnchor),
    ])
  }

  private func buildLoading() {
    loadingSpinner.color = NativeTheme.secondary
    loadingLabel.text = "正在同步关注动态…"
    loadingLabel.font = NativeTheme.bodyFont(12)
    loadingLabel.textColor = NativeTheme.secondary
    loadingStack.axis = .vertical
    loadingStack.alignment = .center
    loadingStack.spacing = 10
    loadingStack.addArrangedSubview(loadingSpinner)
    loadingStack.addArrangedSubview(loadingLabel)
    loadingStack.isHidden = true
    view.addSubview(loadingStack)
    loadingStack.translatesAutoresizingMaskIntoConstraints = false
    NSLayoutConstraint.activate([
      loadingStack.centerXAnchor.constraint(equalTo: view.centerXAnchor),
      loadingStack.centerYAnchor.constraint(equalTo: view.centerYAnchor, constant: -16),
    ])
  }

  private func buildState() {
    stateIconWrap.backgroundColor = NativeTheme.navSoft
    stateIconWrap.layer.cornerRadius = 28
    stateIconWrap.layer.cornerCurve = .continuous
    stateIcon.contentMode = .scaleAspectFit
    stateIcon.tintColor = NativeTheme.navBlue
    stateIconWrap.addSubview(stateIcon)
    stateIconWrap.translatesAutoresizingMaskIntoConstraints = false
    stateIcon.translatesAutoresizingMaskIntoConstraints = false
    NSLayoutConstraint.activate([
      stateIconWrap.widthAnchor.constraint(equalToConstant: 56),
      stateIconWrap.heightAnchor.constraint(equalToConstant: 56),
      stateIcon.centerXAnchor.constraint(equalTo: stateIconWrap.centerXAnchor),
      stateIcon.centerYAnchor.constraint(equalTo: stateIconWrap.centerYAnchor),
      stateIcon.widthAnchor.constraint(equalToConstant: 24),
      stateIcon.heightAnchor.constraint(equalToConstant: 24),
    ])

    stateTitle.font = UIFont.systemFont(ofSize: 16, weight: .bold)
    stateTitle.textColor = NativeTheme.foreground
    stateTitle.textAlignment = .center
    stateDetail.font = NativeTheme.bodyFont(13)
    stateDetail.textColor = NativeTheme.secondary
    stateDetail.numberOfLines = 0
    stateDetail.textAlignment = .center

    stateButton.titleLabel?.font = UIFont.systemFont(ofSize: 12, weight: .bold)
    stateButton.setTitleColor(NativeTheme.navBlue, for: .normal)
    stateButton.backgroundColor = NativeTheme.navSoft
    stateButton.layer.cornerRadius = 10
    stateButton.layer.cornerCurve = .continuous
    stateButton.contentEdgeInsets = UIEdgeInsets(top: 0, left: 18, bottom: 0, right: 18)
    stateButton.heightAnchor.constraint(equalToConstant: 36).isActive = true
    stateButton.addTarget(self, action: #selector(stateAction), for: .touchUpInside)

    stateStack.axis = .vertical
    stateStack.alignment = .center
    stateStack.spacing = 8
    stateStack.addArrangedSubview(stateIconWrap)
    stateStack.addArrangedSubview(stateTitle)
    stateStack.addArrangedSubview(stateDetail)
    stateStack.addArrangedSubview(stateButton)
    stateStack.setCustomSpacing(16, after: stateIconWrap)
    stateStack.setCustomSpacing(18, after: stateDetail)
    stateStack.isHidden = true
    view.addSubview(stateStack)
    stateStack.translatesAutoresizingMaskIntoConstraints = false
    NSLayoutConstraint.activate([
      stateStack.centerXAnchor.constraint(equalTo: view.centerXAnchor),
      stateStack.centerYAnchor.constraint(equalTo: view.centerYAnchor, constant: -12),
      stateStack.leadingAnchor.constraint(greaterThanOrEqualTo: view.leadingAnchor, constant: 40),
      stateStack.trailingAnchor.constraint(lessThanOrEqualTo: view.trailingAnchor, constant: -40),
    ])
  }

  private func buildFooter() {
    footerSpinner.color = NativeTheme.secondary
    footer.addSubview(footerSpinner)
    footerSpinner.translatesAutoresizingMaskIntoConstraints = false
    NSLayoutConstraint.activate([
      footerSpinner.centerXAnchor.constraint(equalTo: footer.centerXAnchor),
      footerSpinner.centerYAnchor.constraint(equalTo: footer.centerYAnchor),
    ])
  }

  @objc private func refreshPulled() {
    guard !loading else {
      refreshControl.endRefreshing()
      return
    }
    pendingRefresh = true
    resetAndLoad()
  }

  private func resetAndLoad() {
    requestToken += 1
    offset = ""
    hasMore = true
    failed = false
    needsLogin = false
    load(reset: true)
  }

  // MARK: - Data

  func reload() {
    requestToken += 1
    loading = false
    pendingRefresh = false
    refreshControl.endRefreshing()
    items = []
    offset = ""
    hasMore = true
    failed = false
    needsLogin = false
    heightCache.removeAll()
    table.reloadData()
    load(reset: true)
  }

  private func load(reset: Bool) {
    guard !loading else { return }
    guard hasMore || reset else { return }
    let token = requestToken
    if reset {
      offset = ""
      hasMore = true
      heightCache.removeAll()
    }
    let requestOffset = reset ? "" : offset
    loading = true
    updateState()
    updateFooter()
    BiliAPI.shared.dynamicTimeline(offset: requestOffset, filter: "all") { [weak self] result in
      guard let self = self, token == self.requestToken else { return }
      self.loading = false
      switch result {
      case .failure(let error):
        self.failed = true
        if self.items.isEmpty {
          let message = error.localizedDescription
          self.needsLogin = message.contains("登录") ||
            message.lowercased().contains("login")
          self.showState(
            title: self.needsLogin ? "登录后查看关注动态" : "动态加载失败",
            detail: self.needsLogin ? "登录后同步关注 UP 主的新视频和动态。" : message,
            action: self.needsLogin ? "去登录" : "重试",
            icon: self.needsLogin ? "person.crop.circle" : "arrow.clockwise.circle")
        }
      case .success(let value):
        self.failed = false
        self.needsLogin = false
        var seen = Set(self.items.map { $0.id })
        if reset {
          self.items = []
          seen = []
        }
        for row in value.0 where !row.id.isEmpty && !seen.contains(row.id) {
          self.items.append(row)
          seen.insert(row.id)
        }
        self.offset = value.2
        self.hasMore = value.1 && !value.2.isEmpty && value.2 != requestOffset
        self.table.reloadData()
        self.updateState()
      }
      if self.pendingRefresh {
        self.pendingRefresh = false
        self.refreshControl.endRefreshing()
      }
      self.updateFooter()
    }
  }

  private func updateState() {
    let empty = items.isEmpty
    loadingStack.isHidden = !(empty && loading)
    table.isHidden = empty && !loading
    if empty && loading {
      stateStack.isHidden = true
      loadingSpinner.startAnimating()
      return
    }
    loadingSpinner.stopAnimating()
    guard empty else {
      stateStack.isHidden = true
      return
    }
    if failed || needsLogin {
      return
    }
    showState(title: "还没有新动态",
              detail: "关注 UP 主更新后，新视频和动态会按时间出现在这里。",
              action: "刷新", icon: "person.2")
  }

  private func showState(title: String, detail: String, action: String?, icon: String) {
    stateTitle.text = title
    stateDetail.text = detail
    stateButton.isHidden = action == nil
    stateButton.setTitle(action, for: .normal)
    stateIcon.image = UIImage(systemName: icon)
      ?? UIImage(systemName: "sparkles")
    stateStack.isHidden = false
    loadingStack.isHidden = true
    loadingSpinner.stopAnimating()
    table.isHidden = true
  }

  private func updateFooter() {
    if loading && !items.isEmpty {
      footer.frame = CGRect(x: 0, y: 0, width: view.bounds.width, height: 44)
      table.tableFooterView = footer
      footerSpinner.startAnimating()
    } else {
      table.tableFooterView = nil
      footerSpinner.stopAnimating()
    }
  }

  @objc private func stateAction() {
    if needsLogin {
      onLogin?()
    } else if failed {
      reload()
    } else {
      resetAndLoad()
    }
  }

  // MARK: - Table

  func tableView(_ tableView: UITableView, numberOfRowsInSection section: Int) -> Int {
    return items.count
  }

  func tableView(_ tableView: UITableView, heightForRowAt indexPath: IndexPath) -> CGFloat {
    guard items.indices.contains(indexPath.row) else { return 44 }
    let width = table.bounds.width > 1 ? table.bounds.width : view.bounds.width
    guard width > 1 else { return 330 }
    if abs(width - heightCacheWidth) > 0.5 {
      heightCache.removeAll()
      heightCacheWidth = width
    }
    let item = items[indexPath.row]
    let key = "\(indexPath.row)-\(item.id)-\(Int(width.rounded()))"
    if let cached = heightCache[key] { return cached }

    let cell = sizingCell
    cell.measureOnly = true
    cell.configure(item, showsTopSeparator: indexPath.row != 0)
    cell.bounds = CGRect(x: 0, y: 0, width: width, height: 0)
    cell.contentView.bounds = cell.bounds
    cell.setNeedsLayout()
    cell.layoutIfNeeded()
    let size = cell.contentView.systemLayoutSizeFitting(
      CGSize(width: width, height: UIView.layoutFittingCompressedSize.height),
      withHorizontalFittingPriority: .required,
      verticalFittingPriority: .fittingSizeLevel)
    let height = max(44, ceil(size.height))
    heightCache[key] = height
    return height
  }

  func tableView(_ tableView: UITableView, cellForRowAt indexPath: IndexPath) -> UITableViewCell {
    let cell = tableView.dequeueReusableCell(
      withIdentifier: DynamicPostCell.reuseID, for: indexPath) as! DynamicPostCell
    let item = items[indexPath.row]
    cell.configure(item, showsTopSeparator: indexPath.row != 0)
    cell.onVideo = { [weak self] video in
      self?.onOpenVideo?(video)
    }
    cell.onProfile = { [weak self] mid in
      self?.onProfile?(mid)
    }
    cell.onArticle = { [weak self] cvid, title in
      self?.onOpenArticle?(cvid, title)
    }
    cell.onLink = { [weak self] url, title in
      self?.onOpenLink?(url, title)
    }
    cell.onOpen = { [weak self] in
      guard let self = self else { return }
      if let video = item.video {
        self.onOpenVideo?(video)
      } else {
        self.onOpenComments?(item)
      }
    }
    return cell
  }

  func scrollViewDidScroll(_ scrollView: UIScrollView) {
    // Toolbar follows the scroll direction and returns at the top of the list.
    let y = scrollView.contentOffset.y + scrollView.contentInset.top
    let delta = y - lastScrollY
    lastScrollY = y
    let now = CACurrentMediaTime()
    if y <= 6 {
      if toolbarHidden {
        toolbarHidden = false
        onToolbar?(false)
      }
    } else if delta > 3, !toolbarHidden, now - lastToolbarChange > 0.2 {
      toolbarHidden = true
      lastToolbarChange = now
      onToolbar?(true)
    } else if delta < -1, now - lastToolbarChange > 0.12 {
      toolbarHidden = false
      lastToolbarChange = now
      onToolbar?(false)
    }
    guard !loading, hasMore, !items.isEmpty else { return }
    guard scrollView.contentSize.height > 0 else { return }
    if scrollView.contentOffset.y > scrollView.contentSize.height - scrollView.bounds.height * 1.6 {
      load(reset: false)
    }
  }
}

final class DynamicPostCell: UITableViewCell {
  static let reuseID = "DynamicPostCell"

  var onVideo: ((VideoItem) -> Void)?
  var onProfile: ((Int64) -> Void)?
  var onArticle: ((Int64, String) -> Void)?
  var onLink: ((String, String) -> Void)?
  var onOpen: (() -> Void)?
  var measureOnly = false

  private let avatar = UIImageView()
  private let author = UILabel()
  private let time = UILabel()
  private let text = UILabel()
  private let mediaScroll = UIScrollView()
  private let mediaStack = UIStackView()
  private let videoCard = UIView()
  private let videoCover = UIImageView()
  private let videoDuration = UILabel()
  private let videoTitle = UILabel()
  private let articleCard = UIView()
  private let articleCover = UIImageView()
  private let articleTitle = UILabel()
  private let articleTag = UILabel()
  private let likeIcon = UIImageView()
  private let likeLabel = UILabel()
  private let commentIcon = UIImageView()
  private let commentLabel = UILabel()
  private let separator = UIView()
  private var video: VideoItem?
  private var profileMid: Int64 = 0
  private var articleId: Int64 = 0
  private var articleTitleText = ""
  private var linkURL = ""
  private var linkTitleText = ""

  override init(style: UITableViewCell.CellStyle, reuseIdentifier: String?) {
    super.init(style: style, reuseIdentifier: reuseIdentifier)
    backgroundColor = .clear
    contentView.backgroundColor = .clear
    contentView.clipsToBounds = true
    clipsToBounds = true
    selectionStyle = .none

    avatar.contentMode = .scaleAspectFill
    avatar.clipsToBounds = true
    avatar.layer.cornerRadius = 21
    avatar.layer.cornerCurve = .continuous
    avatar.backgroundColor = NativeTheme.tertiary.withAlphaComponent(0.14)
    avatar.widthAnchor.constraint(equalToConstant: 42).isActive = true
    avatar.heightAnchor.constraint(equalToConstant: 42).isActive = true
    avatar.isUserInteractionEnabled = true
    avatar.addGestureRecognizer(
      UITapGestureRecognizer(target: self, action: #selector(avatarTapped)))

    author.font = UIFont.systemFont(ofSize: 14, weight: .semibold)
    author.textColor = NativeTheme.foreground
    author.numberOfLines = 1
    author.lineBreakMode = .byTruncatingTail
    author.setContentCompressionResistancePriority(.defaultLow, for: .horizontal)
    time.font = UIFont.monospacedDigitSystemFont(ofSize: 11, weight: .medium)
    time.textColor = NativeTheme.tertiary
    time.textAlignment = .right
    time.setContentHuggingPriority(.required, for: .horizontal)
    time.setContentCompressionResistancePriority(.required, for: .horizontal)

    let owner = UIStackView(arrangedSubviews: [avatar, author])
    owner.axis = .horizontal
    owner.alignment = .center
    owner.spacing = 10
    owner.setContentHuggingPriority(.defaultLow, for: .horizontal)

    // Taller title row: avatar and name on the left, publish time on the right.
    let header = UIStackView(arrangedSubviews: [owner, time])
    header.axis = .horizontal
    header.alignment = .center
    header.spacing = 12
    header.heightAnchor.constraint(equalToConstant: 54).isActive = true

    text.font = NativeTheme.bodyFont(15)
    text.textColor = NativeTheme.foreground.withAlphaComponent(0.92)
    text.numberOfLines = 0
    text.isHidden = true

    // Full-bleed horizontal image rail. Cards are taller than the old grid
    // and can slide past both screen edges.
    mediaScroll.showsHorizontalScrollIndicator = false
    mediaScroll.alwaysBounceHorizontal = true
    mediaScroll.clipsToBounds = true
    mediaScroll.isHidden = true
    mediaScroll.contentInset = UIEdgeInsets(top: 0, left: 6, bottom: 0, right: 6)
    mediaScroll.heightAnchor.constraint(equalToConstant: 380).isActive = true
    mediaScroll.addSubview(mediaStack)
    mediaStack.axis = .horizontal
    mediaStack.spacing = 10
    mediaStack.alignment = .fill
    mediaStack.translatesAutoresizingMaskIntoConstraints = false
    NSLayoutConstraint.activate([
      mediaStack.leadingAnchor.constraint(
        equalTo: mediaScroll.contentLayoutGuide.leadingAnchor),
      mediaStack.trailingAnchor.constraint(
        equalTo: mediaScroll.contentLayoutGuide.trailingAnchor),
      mediaStack.topAnchor.constraint(
        equalTo: mediaScroll.contentLayoutGuide.topAnchor),
      mediaStack.bottomAnchor.constraint(
        equalTo: mediaScroll.contentLayoutGuide.bottomAnchor),
      mediaStack.heightAnchor.constraint(
        equalTo: mediaScroll.frameLayoutGuide.heightAnchor),
    ])

    buildVideoCard()
    videoCard.isHidden = true
    buildArticleCard()
    articleCard.isHidden = true
    let footer = buildFooter()

    let top = UIStackView(arrangedSubviews: [header, text])
    top.axis = .vertical
    top.spacing = 12
    top.isLayoutMarginsRelativeArrangement = true
    top.directionalLayoutMargins = NSDirectionalEdgeInsets(
      top: 10, leading: 6, bottom: 0, trailing: 6)

    let bottom = UIStackView(arrangedSubviews: [videoCard, articleCard, footer])
    bottom.axis = .vertical
    bottom.spacing = 12
    bottom.isLayoutMarginsRelativeArrangement = true
    bottom.directionalLayoutMargins = NSDirectionalEdgeInsets(
      top: 0, leading: 6, bottom: 10, trailing: 6)

    let content = UIStackView(arrangedSubviews: [top, mediaScroll, bottom])
    content.axis = .vertical
    content.spacing = 12
    content.alignment = .fill
    contentView.addSubview(content)
    content.translatesAutoresizingMaskIntoConstraints = false

    separator.backgroundColor = NativeTheme.commentSeparator
    contentView.addSubview(separator)
    separator.translatesAutoresizingMaskIntoConstraints = false

    NSLayoutConstraint.activate([
      content.leadingAnchor.constraint(equalTo: contentView.leadingAnchor),
      content.trailingAnchor.constraint(equalTo: contentView.trailingAnchor),
      content.topAnchor.constraint(equalTo: contentView.topAnchor),
      content.bottomAnchor.constraint(equalTo: contentView.bottomAnchor),

      // Divider belongs to the top of every post; the first row hides it.
      separator.leadingAnchor.constraint(equalTo: contentView.leadingAnchor, constant: 6),
      separator.trailingAnchor.constraint(equalTo: contentView.trailingAnchor, constant: -6),
      separator.topAnchor.constraint(equalTo: contentView.topAnchor),
      separator.heightAnchor.constraint(equalToConstant: 0.75),
    ])

    let tap = UITapGestureRecognizer(target: self, action: #selector(cellTapped))
    tap.delegate = self
    tap.cancelsTouchesInView = false
    contentView.addGestureRecognizer(tap)
  }

  required init?(coder: NSCoder) {
    fatalError("init(coder:) has not been implemented")
  }

  private func buildVideoCard() {
    // Full-width cover with the video title underneath.
    videoCard.backgroundColor = .clear
    videoCard.clipsToBounds = false
    videoCard.addGestureRecognizer(
      UITapGestureRecognizer(target: self, action: #selector(videoTapped)))

    videoCover.contentMode = .scaleAspectFill
    videoCover.clipsToBounds = true
    videoCover.layer.cornerRadius = NativeTheme.videoCornerRadius
    videoCover.layer.cornerCurve = .continuous
    videoCover.backgroundColor = NativeTheme.tertiary.withAlphaComponent(0.12)
    videoCover.isUserInteractionEnabled = false
    videoCard.addSubview(videoCover)

    videoDuration.font = UIFont.monospacedDigitSystemFont(ofSize: 10, weight: .semibold)
    videoDuration.textColor = .white
    videoDuration.textAlignment = .center
    videoDuration.backgroundColor = UIColor.black.withAlphaComponent(0.58)
    videoDuration.layer.cornerRadius = 4
    videoDuration.layer.cornerCurve = .continuous
    videoDuration.clipsToBounds = true
    videoDuration.isUserInteractionEnabled = false
    videoCard.addSubview(videoDuration)

    videoTitle.font = UIFont.systemFont(ofSize: 14.5, weight: .semibold)
    videoTitle.textColor = NativeTheme.foreground
    videoTitle.numberOfLines = 2
    videoTitle.lineBreakMode = .byTruncatingTail
    videoTitle.isUserInteractionEnabled = false
    videoCard.addSubview(videoTitle)

    [videoCover, videoDuration, videoTitle].forEach {
      $0.translatesAutoresizingMaskIntoConstraints = false
    }
    NSLayoutConstraint.activate([
      videoCover.leadingAnchor.constraint(equalTo: videoCard.leadingAnchor),
      videoCover.trailingAnchor.constraint(equalTo: videoCard.trailingAnchor),
      videoCover.topAnchor.constraint(equalTo: videoCard.topAnchor),
      videoCover.heightAnchor.constraint(
        equalTo: videoCover.widthAnchor, multiplier: 9.0 / 16.0),

      videoDuration.trailingAnchor.constraint(equalTo: videoCover.trailingAnchor, constant: -4),
      videoDuration.bottomAnchor.constraint(equalTo: videoCover.bottomAnchor, constant: -4),
      videoDuration.heightAnchor.constraint(equalToConstant: 17),
      videoDuration.widthAnchor.constraint(greaterThanOrEqualToConstant: 34),

      videoTitle.leadingAnchor.constraint(equalTo: videoCard.leadingAnchor),
      videoTitle.trailingAnchor.constraint(equalTo: videoCard.trailingAnchor),
      videoTitle.topAnchor.constraint(equalTo: videoCover.bottomAnchor, constant: 8),
      videoTitle.bottomAnchor.constraint(equalTo: videoCard.bottomAnchor, constant: -8),
    ])
  }

  private func buildArticleCard() {
    articleCard.backgroundColor = NativeTheme.surface
    articleCard.layer.cornerRadius = NativeTheme.videoCornerRadius
    articleCard.layer.cornerCurve = .continuous
    articleCard.clipsToBounds = true
    articleCard.heightAnchor.constraint(equalToConstant: 84).isActive = true
    articleCard.addGestureRecognizer(
      UITapGestureRecognizer(target: self, action: #selector(articleTapped)))

    articleCover.contentMode = .scaleAspectFill
    articleCover.clipsToBounds = true
    articleCover.layer.cornerRadius = NativeTheme.videoCornerRadius
    articleCover.layer.cornerCurve = .continuous
    articleCover.backgroundColor = NativeTheme.tertiary.withAlphaComponent(0.12)
    articleCover.isUserInteractionEnabled = false
    articleCard.addSubview(articleCover)

    articleTag.text = "专栏"
    articleTag.font = UIFont.systemFont(ofSize: 10.5, weight: .semibold)
    articleTag.textColor = NativeTheme.navBlue
    articleTitle.font = UIFont.systemFont(ofSize: 14.5, weight: .semibold)
    articleTitle.textColor = NativeTheme.foreground
    articleTitle.numberOfLines = 2
    articleTitle.lineBreakMode = .byTruncatingTail
    let copy = UIStackView(arrangedSubviews: [articleTag, articleTitle])
    copy.axis = .vertical
    copy.alignment = .leading
    copy.spacing = 3
    copy.isUserInteractionEnabled = false
    articleCard.addSubview(copy)

    [articleCover, copy].forEach { $0.translatesAutoresizingMaskIntoConstraints = false }
    NSLayoutConstraint.activate([
      articleCover.leadingAnchor.constraint(equalTo: articleCard.leadingAnchor, constant: 8),
      articleCover.centerYAnchor.constraint(equalTo: articleCard.centerYAnchor),
      articleCover.widthAnchor.constraint(equalToConstant: 116),
      articleCover.heightAnchor.constraint(equalToConstant: 68),

      copy.leadingAnchor.constraint(equalTo: articleCover.trailingAnchor, constant: 10),
      copy.trailingAnchor.constraint(equalTo: articleCard.trailingAnchor, constant: -10),
      copy.centerYAnchor.constraint(equalTo: articleCard.centerYAnchor),
    ])
  }

  private func buildFooter() -> UIStackView {
    let footer = UIStackView()
    footer.axis = .horizontal
    footer.alignment = .center
    footer.spacing = 18

    let like = makeStat(iconView: likeIcon, label: likeLabel, symbol: "hand.thumbsup")
    let comment = makeStat(iconView: commentIcon, label: commentLabel, symbol: "bubble.left")
    footer.addArrangedSubview(like)
    footer.addArrangedSubview(comment)
    return footer
  }

  private func makeStat(iconView: UIImageView, label: UILabel,
                        symbol: String) -> UIView {
    let config = UIImage.SymbolConfiguration(pointSize: 12, weight: .medium)
    iconView.image = UIImage(systemName: symbol, withConfiguration: config)
    iconView.tintColor = NativeTheme.tertiary
    iconView.contentMode = .scaleAspectFit
    iconView.widthAnchor.constraint(equalToConstant: 14).isActive = true
    iconView.heightAnchor.constraint(equalToConstant: 14).isActive = true

    label.font = NativeTheme.numberFont(11)
    label.textColor = NativeTheme.tertiary
    label.textAlignment = .left

    let group = UIStackView(arrangedSubviews: [iconView, label])
    group.axis = .horizontal
    group.alignment = .center
    group.spacing = 5
    return group
  }

  override func prepareForReuse() {
    super.prepareForReuse()
    video = nil
    onVideo = nil
    onOpen = nil
    onProfile = nil
    onArticle = nil
    onLink = nil
    profileMid = 0
    articleId = 0
    articleTitleText = ""
    linkURL = ""
    linkTitleText = ""
    videoTitle.text = nil
    articleCard.isHidden = true
    articleCover.image = nil
    avatar.image = nil
    videoCover.image = nil
    mediaScroll.contentOffset = CGPoint(x: -6, y: 0)
    mediaStack.arrangedSubviews.forEach { $0.removeFromSuperview() }
  }

  func configure(_ item: DynamicItem, showsTopSeparator: Bool) {
    profileMid = item.mid
    author.text = item.author
    time.text = NativeTheme.freshness(item.time)
    time.textColor = NativeTheme.freshnessColor(item.time)
    if !measureOnly {
      ImageLoader.shared.load(item.avatar, into: avatar, placeholder: nil)
    }

    if item.text.isEmpty {
      text.isHidden = true
    } else {
      text.isHidden = false
      let paragraph = NSMutableParagraphStyle()
      paragraph.minimumLineHeight = 25
      paragraph.maximumLineHeight = 25
      text.attributedText = NSAttributedString(
        string: item.text,
        attributes: [
          .font: NativeTheme.bodyFont(15),
          .foregroundColor: NativeTheme.foreground.withAlphaComponent(0.92),
          .paragraphStyle: paragraph,
        ])
    }

    buildMedia(item.images)

    video = item.video
    if let video = item.video {
      videoCard.isHidden = false
      videoCover.image = nil
      if !measureOnly {
        ImageLoader.shared.load(video.pic, into: videoCover, placeholder: nil)
      }
      videoTitle.text = video.title
      videoTitle.isHidden = video.title.isEmpty
      let hasDuration = video.duration != "00:00"
      videoDuration.isHidden = !hasDuration
      videoDuration.text = hasDuration ? " \(video.duration) " : ""
    } else {
      videoCard.isHidden = true
    }

    articleId = item.articleId
    articleTitleText = item.articleTitle
    linkURL = item.linkURL
    linkTitleText = item.linkTitle
    if item.kind == "article" {
      linkURL = ""
      articleCard.isHidden = false
      articleTag.text = "专栏"
      articleTitle.text = item.articleTitle
      articleCover.image = nil
      if !measureOnly {
        ImageLoader.shared.load(item.articleCover, into: articleCover, placeholder: nil)
      }
    } else if !item.linkTitle.isEmpty {
      articleCard.isHidden = false
      articleTag.text = item.linkLabel.isEmpty ? "相关动态" : item.linkLabel
      articleTitle.text = item.linkTitle
      articleCover.image = nil
      if !measureOnly {
        ImageLoader.shared.load(item.linkCover, into: articleCover, placeholder: nil)
      }
    } else {
      articleCard.isHidden = true
    }

    likeLabel.text = o11a1Count(Int64(item.likes))
    commentLabel.text = o11a1Count(Int64(item.comments))
    separator.backgroundColor = NativeTheme.commentSeparator
    separator.isHidden = !showsTopSeparator
  }

  private func buildMedia(_ images: [String]) {
    mediaStack.arrangedSubviews.forEach { $0.removeFromSuperview() }
    let urls = Array(images.prefix(9)).filter { !$0.isEmpty }
    mediaScroll.isHidden = urls.isEmpty
    guard !urls.isEmpty else { return }
    mediaScroll.alwaysBounceHorizontal = urls.count > 1
    mediaScroll.contentOffset = CGPoint(x: -6, y: 0)

    for url in urls {
      let image = UIImageView()
      image.contentMode = .scaleAspectFill
      image.clipsToBounds = true
      image.layer.cornerRadius = 12
      image.layer.cornerCurve = .continuous
      image.backgroundColor = NativeTheme.tertiary.withAlphaComponent(0.12)
      mediaStack.addArrangedSubview(image)

      if urls.count == 1 {
        image.widthAnchor.constraint(
          equalTo: contentView.widthAnchor, constant: -12).isActive = true
      } else {
        image.widthAnchor.constraint(
          lessThanOrEqualTo: contentView.widthAnchor, constant: -24).isActive = true
        image.widthAnchor.constraint(lessThanOrEqualToConstant: 380).isActive = true
        let preferred = image.widthAnchor.constraint(equalToConstant: 380)
        preferred.priority = .defaultHigh
        preferred.isActive = true
      }
      if !measureOnly {
        ImageLoader.shared.load(url, into: image, placeholder: nil)
      }
    }
  }

  @objc private func cellTapped() {
    onOpen?()
  }

  @objc private func avatarTapped() {
    guard profileMid > 0 else { return }
    onProfile?(profileMid)
  }

  @objc private func articleTapped() {
    if !linkURL.isEmpty {
      onLink?(linkURL, linkTitleText)
      return
    }
    guard articleId > 0 else { return }
    onArticle?(articleId, articleTitleText)
  }

  @objc private func videoTapped() {
    guard let video = video else { return }
    onVideo?(video)
  }

  override func gestureRecognizer(_ gestureRecognizer: UIGestureRecognizer,
                                  shouldReceive touch: UITouch) -> Bool {
    if touch.view?.isDescendant(of: videoCard) == true { return false }
    if touch.view?.isDescendant(of: articleCard) == true { return false }
    if touch.view?.isDescendant(of: avatar) == true { return false }
    var view = touch.view
    while let current = view {
      if current is UIControl { return false }
      view = current.superview
    }
    return true
  }
}
