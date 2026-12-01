import UIKit

/// Followed creators' latest videos and posts. Flat, content-first layout:
/// one quiet filter row, then a timeline of avatars, text, media and videos.
final class DynamicViewController: UIViewController, UITableViewDataSource, UITableViewDelegate {
  var onOpenVideo: ((VideoItem) -> Void)?
  var onLogin: (() -> Void)?

  private let filterBar = UIStackView()
  private var filterButtons: [UIButton] = []
  private let refreshButton = UIButton(type: .system)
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
  private var page = 1
  private var loading = false
  private var hasMore = true
  private var filter = "all"
  private var failed = false
  private var needsLogin = false
  private var requestToken = 0
  private var fillPasses = 0
  private var pendingRefresh = false

  private let filterNames = ["全部", "视频", "图文"]
  private let filterValues = ["all", "video", "image"]

  override func viewDidLoad() {
    super.viewDidLoad()
    view.backgroundColor = NativeTheme.background

    buildFilters()
    buildList()
    buildLoading()
    buildState()
    buildFooter()
    applyFilterStyle()
    reload()
  }

  override func viewDidLayoutSubviews() {
    super.viewDidLayoutSubviews()
    updateBottomInset()
    if table.tableFooterView === footer {
      footer.frame = CGRect(x: 0, y: 0, width: view.bounds.width, height: 44)
    }
  }

  override func viewSafeAreaInsetsDidChange() {
    super.viewSafeAreaInsetsDidChange()
    updateBottomInset()
  }

  private func updateBottomInset() {
    table.contentInset = UIEdgeInsets(top: 0, left: 0,
                                      bottom: 112 + view.safeAreaInsets.bottom,
                                      right: 0)
  }

  // MARK: - Chrome

  private func buildFilters() {
    filterBar.axis = .horizontal
    filterBar.spacing = 6
    filterBar.alignment = .center
    view.addSubview(filterBar)
    filterBar.translatesAutoresizingMaskIntoConstraints = false

    for index in 0..<filterValues.count {
      let button = UIButton(type: .custom)
      button.tag = index
      button.setTitle(filterNames[index], for: .normal)
      button.titleLabel?.font = UIFont.systemFont(ofSize: 12, weight: .semibold)
      button.contentEdgeInsets = UIEdgeInsets(top: 0, left: 14, bottom: 0, right: 14)
      button.layer.cornerRadius = 10
      button.layer.cornerCurve = .continuous
      button.heightAnchor.constraint(equalToConstant: 30).isActive = true
      button.addTarget(self, action: #selector(filterTapped(_:)), for: .touchUpInside)
      filterButtons.append(button)
      filterBar.addArrangedSubview(button)
    }

    let config = UIImage.SymbolConfiguration(pointSize: 13, weight: .semibold)
    refreshButton.setImage(UIImage(systemName: "arrow.clockwise", withConfiguration: config),
                           for: .normal)
    refreshButton.tintColor = NativeTheme.tertiary
    refreshButton.addTarget(self, action: #selector(refreshTapped), for: .touchUpInside)
    view.addSubview(refreshButton)
    refreshButton.translatesAutoresizingMaskIntoConstraints = false

    NSLayoutConstraint.activate([
      filterBar.leadingAnchor.constraint(equalTo: view.leadingAnchor, constant: 18),
      filterBar.topAnchor.constraint(equalTo: view.safeAreaLayoutGuide.topAnchor, constant: 12),
      refreshButton.trailingAnchor.constraint(equalTo: view.trailingAnchor, constant: -18),
      refreshButton.centerYAnchor.constraint(equalTo: filterBar.centerYAnchor),
      refreshButton.widthAnchor.constraint(equalToConstant: 30),
      refreshButton.heightAnchor.constraint(equalToConstant: 30),
    ])
  }

  private func buildList() {
    table.backgroundColor = .clear
    table.separatorStyle = .none
    table.dataSource = self
    table.delegate = self
    table.rowHeight = UITableView.automaticDimension
    table.estimatedRowHeight = 260
    table.register(DynamicPostCell.self, forCellReuseIdentifier: DynamicPostCell.reuseID)
    table.showsVerticalScrollIndicator = false
    table.contentInsetAdjustmentBehavior = .never
    table.backgroundView = nil
    refreshControl.tintColor = NativeTheme.navBlue
    refreshControl.addTarget(self, action: #selector(refreshPulled), for: .valueChanged)
    table.refreshControl = refreshControl
    view.addSubview(table)
    table.translatesAutoresizingMaskIntoConstraints = false
    NSLayoutConstraint.activate([
      table.leadingAnchor.constraint(equalTo: view.leadingAnchor),
      table.trailingAnchor.constraint(equalTo: view.trailingAnchor),
      table.topAnchor.constraint(equalTo: filterBar.bottomAnchor, constant: 8),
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

  private func applyFilterStyle() {
    for (index, button) in filterButtons.enumerated() {
      let active = filterValues[index] == filter
      button.backgroundColor = active ? NativeTheme.navSoft : .clear
      button.setTitleColor(active ? NativeTheme.navBlue : NativeTheme.secondary,
                           for: .normal)
    }
  }

  @objc private func filterTapped(_ sender: UIButton) {
    let index = sender.tag
    guard filterValues.indices.contains(index), filterValues[index] != filter else { return }
    filter = filterValues[index]
    applyFilterStyle()
    requestToken += 1
    loading = false
    pendingRefresh = false
    refreshControl.endRefreshing()
    items = []
    page = 1
    hasMore = true
    fillPasses = 0
    failed = false
    needsLogin = false
    table.reloadData()
    table.setContentOffset(.zero, animated: false)
    load(reset: true)
  }

  @objc private func refreshTapped() {
    guard !loading else { return }
    pendingRefresh = true
    resetAndLoad()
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
    page = 1
    hasMore = true
    fillPasses = 0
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
    page = 1
    hasMore = true
    fillPasses = 0
    failed = false
    needsLogin = false
    table.reloadData()
    load(reset: true)
  }

  private func load(reset: Bool) {
    guard !loading else { return }
    guard hasMore || reset else { return }
    let token = requestToken
    if reset {
      page = 1
      hasMore = true
    }
    loading = true
    updateState()
    updateFooter()
    BiliAPI.shared.dynamicTimeline(page: page, filter: filter) { [weak self] result in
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
        if reset {
          self.items = value.0
        } else {
          self.items.append(contentsOf: value.0)
        }
        self.hasMore = value.1
        self.page += 1
        self.table.reloadData()
        let filling = self.fillIfNeeded()
        if filling && self.items.isEmpty {
          self.loadingStack.isHidden = false
          self.stateStack.isHidden = true
          self.table.isHidden = true
          self.loadingSpinner.startAnimating()
        } else {
          self.updateState()
        }
      }
      if self.pendingRefresh {
        self.pendingRefresh = false
        self.refreshControl.endRefreshing()
      }
      self.updateFooter()
    }
  }

  @discardableResult
  private func fillIfNeeded() -> Bool {
    guard filter != "all", items.count < 8, hasMore, fillPasses < 6 else { return false }
    fillPasses += 1
    let token = requestToken
    DispatchQueue.main.asyncAfter(deadline: .now() + 0.12) { [weak self] in
      guard let self = self, token == self.requestToken else { return }
      guard !self.loading, self.hasMore else { return }
      self.load(reset: false)
    }
    return true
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
    refreshButton.isEnabled = !loading
    refreshButton.alpha = loading ? 0.35 : 1
  }

  @objc private func stateAction() {
    if needsLogin {
      onLogin?()
    } else if failed {
      reload()
    } else {
      refreshTapped()
    }
  }

  // MARK: - Table

  func tableView(_ tableView: UITableView, numberOfRowsInSection section: Int) -> Int {
    return items.count
  }

  func tableView(_ tableView: UITableView, cellForRowAt indexPath: IndexPath) -> UITableViewCell {
    let cell = tableView.dequeueReusableCell(
      withIdentifier: DynamicPostCell.reuseID, for: indexPath) as! DynamicPostCell
    let item = items[indexPath.row]
    cell.configure(item)
    cell.onVideo = { [weak self] video in
      self?.onOpenVideo?(video)
    }
    return cell
  }

  func scrollViewDidScroll(_ scrollView: UIScrollView) {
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

  private let avatar = UIImageView()
  private let author = UILabel()
  private let time = UILabel()
  private let text = UILabel()
  private let media = UIStackView()
  private let videoCard = UIView()
  private let videoCover = UIImageView()
  private let videoDuration = UILabel()
  private let videoTitle = UILabel()
  private let videoMeta = UILabel()
  private let likeIcon = UIImageView()
  private let likeLabel = UILabel()
  private let commentIcon = UIImageView()
  private let commentLabel = UILabel()
  private let separator = UIView()
  private var video: VideoItem?

  override init(style: UITableViewCell.CellStyle, reuseIdentifier: String?) {
    super.init(style: style, reuseIdentifier: reuseIdentifier)
    backgroundColor = .clear
    contentView.backgroundColor = .clear
    selectionStyle = .none

    avatar.contentMode = .scaleAspectFill
    avatar.clipsToBounds = true
    avatar.layer.cornerRadius = 17
    avatar.layer.cornerCurve = .continuous
    avatar.backgroundColor = NativeTheme.tertiary.withAlphaComponent(0.18)
    contentView.addSubview(avatar)
    avatar.translatesAutoresizingMaskIntoConstraints = false

    author.font = UIFont.systemFont(ofSize: 13, weight: .semibold)
    author.textColor = NativeTheme.foreground
    author.numberOfLines = 1
    time.font = NativeTheme.bodyFont(10)
    time.textColor = NativeTheme.tertiary

    let header = UIStackView(arrangedSubviews: [author, time])
    header.axis = .vertical
    header.spacing = 2
    header.alignment = .leading
    header.heightAnchor.constraint(equalToConstant: 34).isActive = true

    text.font = NativeTheme.bodyFont(14)
    text.textColor = NativeTheme.foreground
    text.numberOfLines = 0
    text.isHidden = true

    media.axis = .vertical
    media.spacing = 4
    media.alignment = .fill
    media.isHidden = true

    buildVideoCard()
    videoCard.isHidden = true
    let footer = buildFooter()

    let content = UIStackView(arrangedSubviews: [header, text, media, videoCard, footer])
    content.axis = .vertical
    content.spacing = 10
    content.alignment = .fill
    content.setCustomSpacing(8, after: header)
    contentView.addSubview(content)
    content.translatesAutoresizingMaskIntoConstraints = false

    separator.backgroundColor = NativeTheme.hairline
    contentView.addSubview(separator)
    separator.translatesAutoresizingMaskIntoConstraints = false

    NSLayoutConstraint.activate([
      avatar.leadingAnchor.constraint(equalTo: contentView.leadingAnchor, constant: 18),
      avatar.topAnchor.constraint(equalTo: contentView.topAnchor, constant: 16),
      avatar.widthAnchor.constraint(equalToConstant: 34),
      avatar.heightAnchor.constraint(equalToConstant: 34),

      content.leadingAnchor.constraint(equalTo: avatar.trailingAnchor, constant: 12),
      content.trailingAnchor.constraint(equalTo: contentView.trailingAnchor, constant: -18),
      content.topAnchor.constraint(equalTo: contentView.topAnchor, constant: 16),
      content.bottomAnchor.constraint(equalTo: contentView.bottomAnchor, constant: -16),

      separator.leadingAnchor.constraint(equalTo: avatar.trailingAnchor, constant: 12),
      separator.trailingAnchor.constraint(equalTo: contentView.trailingAnchor, constant: -18),
      separator.bottomAnchor.constraint(equalTo: contentView.bottomAnchor),
      separator.heightAnchor.constraint(equalToConstant: 0.5),
    ])
  }

  required init?(coder: NSCoder) {
    fatalError("init(coder:) has not been implemented")
  }

  private func buildVideoCard() {
    videoCard.backgroundColor = NativeTheme.surface
    videoCard.layer.cornerRadius = 12
    videoCard.layer.cornerCurve = .continuous
    videoCard.heightAnchor.constraint(equalToConstant: 82).isActive = true
    videoCard.addGestureRecognizer(
      UITapGestureRecognizer(target: self, action: #selector(videoTapped)))

    videoCover.contentMode = .scaleAspectFill
    videoCover.clipsToBounds = true
    videoCover.layer.cornerRadius = 8
    videoCover.layer.cornerCurve = .continuous
    videoCover.backgroundColor = NativeTheme.tertiary.withAlphaComponent(0.15)
    videoCover.isUserInteractionEnabled = false
    videoCard.addSubview(videoCover)

    videoDuration.font = UIFont.monospacedDigitSystemFont(ofSize: 9, weight: .semibold)
    videoDuration.textColor = .white
    videoDuration.textAlignment = .center
    videoDuration.backgroundColor = UIColor.black.withAlphaComponent(0.58)
    videoDuration.layer.cornerRadius = 4
    videoDuration.layer.cornerCurve = .continuous
    videoDuration.clipsToBounds = true
    videoDuration.isUserInteractionEnabled = false
    videoCard.addSubview(videoDuration)

    videoTitle.font = UIFont.systemFont(ofSize: 13, weight: .semibold)
    videoTitle.textColor = NativeTheme.foreground
    videoTitle.numberOfLines = 2
    videoTitle.isUserInteractionEnabled = false
    videoCard.addSubview(videoTitle)

    videoMeta.font = NativeTheme.bodyFont(10.5)
    videoMeta.textColor = NativeTheme.secondary
    videoMeta.numberOfLines = 1
    videoMeta.isUserInteractionEnabled = false
    videoCard.addSubview(videoMeta)

    [videoCover, videoDuration, videoTitle, videoMeta].forEach {
      $0.translatesAutoresizingMaskIntoConstraints = false
    }
    NSLayoutConstraint.activate([
      videoCover.leadingAnchor.constraint(equalTo: videoCard.leadingAnchor, constant: 8),
      videoCover.centerYAnchor.constraint(equalTo: videoCard.centerYAnchor),
      videoCover.widthAnchor.constraint(equalToConstant: 120),
      videoCover.heightAnchor.constraint(equalToConstant: 68),

      videoDuration.trailingAnchor.constraint(equalTo: videoCover.trailingAnchor, constant: -4),
      videoDuration.bottomAnchor.constraint(equalTo: videoCover.bottomAnchor, constant: -4),
      videoDuration.heightAnchor.constraint(equalToConstant: 15),
      videoDuration.widthAnchor.constraint(greaterThanOrEqualToConstant: 30),

      videoTitle.leadingAnchor.constraint(equalTo: videoCover.trailingAnchor, constant: 12),
      videoTitle.trailingAnchor.constraint(equalTo: videoCard.trailingAnchor, constant: -12),
      videoTitle.topAnchor.constraint(equalTo: videoCard.topAnchor, constant: 13),

      videoMeta.leadingAnchor.constraint(equalTo: videoTitle.leadingAnchor),
      videoMeta.trailingAnchor.constraint(equalTo: videoTitle.trailingAnchor),
      videoMeta.topAnchor.constraint(equalTo: videoTitle.bottomAnchor, constant: 5),
    ])
  }

  private func buildFooter() -> UIStackView {
    let footer = UIStackView()
    footer.axis = .horizontal
    footer.alignment = .center
    footer.spacing = 16

    let like = makeStat(iconView: likeIcon, label: likeLabel, symbol: "hand.thumbsup")
    let comment = makeStat(iconView: commentIcon, label: commentLabel, symbol: "bubble.left")
    footer.addArrangedSubview(like)
    footer.addArrangedSubview(comment)
    return footer
  }

  private func makeStat(iconView: UIImageView, label: UILabel,
                        symbol: String) -> UIView {
    let config = UIImage.SymbolConfiguration(pointSize: 11, weight: .medium)
    iconView.image = UIImage(systemName: symbol, withConfiguration: config)
    iconView.tintColor = NativeTheme.tertiary
    iconView.contentMode = .scaleAspectFit
    iconView.widthAnchor.constraint(equalToConstant: 13).isActive = true
    iconView.heightAnchor.constraint(equalToConstant: 13).isActive = true

    label.font = NativeTheme.numberFont(10.5)
    label.textColor = NativeTheme.tertiary
    label.textAlignment = .left

    let group = UIStackView(arrangedSubviews: [iconView, label])
    group.axis = .horizontal
    group.alignment = .center
    group.spacing = 4
    return group
  }

  override func prepareForReuse() {
    super.prepareForReuse()
    video = nil
    onVideo = nil
    avatar.image = nil
    videoCover.image = nil
    media.arrangedSubviews.forEach { $0.removeFromSuperview() }
  }

  func configure(_ item: DynamicItem) {
    author.text = item.author
    time.text = NativeTheme.timeAgo(item.time)
    ImageLoader.shared.load(item.avatar, into: avatar, placeholder: nil)

    if item.text.isEmpty {
      text.isHidden = true
    } else {
      text.isHidden = false
      let paragraph = NSMutableParagraphStyle()
      paragraph.minimumLineHeight = 22
      paragraph.maximumLineHeight = 22
      text.attributedText = NSAttributedString(
        string: item.text,
        attributes: [
          .font: NativeTheme.bodyFont(14),
          .foregroundColor: NativeTheme.foreground,
          .paragraphStyle: paragraph,
        ])
    }

    buildMedia(item.images)

    video = item.video
    if let video = item.video {
      videoCard.isHidden = false
      videoCover.image = nil
      ImageLoader.shared.load(video.pic, into: videoCover, placeholder: nil)
      videoTitle.text = video.title
      let parts = [
        video.playText.isEmpty ? nil : "\(video.playText) 播放",
        video.duration == "00:00" ? nil : video.duration,
      ].compactMap { $0 }
      videoMeta.text = parts.joined(separator: " · ")
      let hasDuration = video.duration != "00:00"
      videoDuration.isHidden = !hasDuration
      videoDuration.text = hasDuration ? " \(video.duration) " : ""
    } else {
      videoCard.isHidden = true
    }

    likeLabel.text = o11a1Count(Int64(item.likes))
    commentLabel.text = o11a1Count(Int64(item.comments))
    separator.backgroundColor = NativeTheme.hairline
  }

  private func buildMedia(_ images: [String]) {
    media.arrangedSubviews.forEach { $0.removeFromSuperview() }
    let urls = Array(images.prefix(9)).filter { !$0.isEmpty }
    media.isHidden = urls.isEmpty
    guard !urls.isEmpty else { return }

    let columns: Int
    if urls.count == 1 {
      columns = 1
    } else if urls.count == 2 || urls.count == 4 {
      columns = 2
    } else {
      columns = 3
    }
    let aspect: CGFloat = urls.count == 1 ? 0.625 : 1.0
    var index = 0
    while index < urls.count {
      let row = UIStackView()
      row.axis = .horizontal
      row.spacing = 4
      row.distribution = .fillEqually
      row.alignment = .fill
      for column in 0..<columns {
        if index + column < urls.count {
          let image = UIImageView()
          image.contentMode = .scaleAspectFill
          image.clipsToBounds = true
          image.layer.cornerRadius = 10
          image.layer.cornerCurve = .continuous
          image.backgroundColor = NativeTheme.tertiary.withAlphaComponent(0.14)
          image.heightAnchor.constraint(
            equalTo: image.widthAnchor, multiplier: aspect).isActive = true
          ImageLoader.shared.load(urls[index + column], into: image, placeholder: nil)
          row.addArrangedSubview(image)
        } else {
          row.addArrangedSubview(UIView())
        }
      }
      index += columns
      media.addArrangedSubview(row)
    }
  }

  @objc private func videoTapped() {
    guard let video = video else { return }
    onVideo?(video)
  }
}
