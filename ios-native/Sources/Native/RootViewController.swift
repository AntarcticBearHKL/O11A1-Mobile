import UIKit

final class RootViewController: UIViewController, UIGestureRecognizerDelegate {
  private let mainHost = UIView()
  private let contentView = UIView()
  private let tabBar = GlassTabBar()
  private let searchButton = UIButton(type: .system)
  private let avatarButton = UIButton(type: .system)
  private let topAvatar = UIImageView()
  private var currentChild: UIViewController?
  private var player: PlayerViewController?
  private var playerCoversHome: Bool {
    guard let player = player else { return false }
    return !player.isMiniWindow && !player.isSystemPip
  }
  private var upProfile: UpProfileViewController?
  private var profileCoveredByPlayer = false
  private var resumePlayerAfterProfile = false
  private var feed: FeedViewController?
  private var following: VideoListViewController?
  private var dynamic: DynamicViewController?
  private var messages: MessagesViewController?
  private var fish: AIViewController?
  private var moduleCache: [String: UIViewController] = [:]
  private var currentEntryID = "recommend"
  private var allowsHomeSearchSwipe: Bool {
    if messages != nil { return false }
    if currentChild is MessagesViewController { return false }
    return !["settings", "fish", "live", "messages", "history"]
      .contains(currentEntryID)
  }
  private var homeSearch: SearchViewController?
  private var homeSearchOpen = false
  private var homeSearchPan: UIPanGestureRecognizer?
  private var homeSearchStartX: CGFloat = 0
  private var homeSearchEntryDirection: CGFloat = 1
  private var homeSearchDirection: CGFloat = 1
  private var sidebar: SidebarView?
  private var sidebarProgress: CGFloat = 0
  private var sidebarDragStartProgress: CGFloat = 0
  private var sidebarEdgePan: UIScreenEdgePanGestureRecognizer?
  private var sidebarClosePan: UIPanGestureRecognizer?
  private var myController: MyViewController?
  private var feedScrollingAtEdgeTouch = false
  private var orientationObserver: NSObjectProtocol?
  private var testFlowTriggered = false
  private var homeLoadingView: HomeLoadingView?
  private var feedDidLoad = false

  override var preferredStatusBarStyle: UIStatusBarStyle {
    return traitCollection.userInterfaceStyle == .dark ? .lightContent : .darkContent
  }

  override var prefersHomeIndicatorAutoHidden: Bool { true }

  override var supportedInterfaceOrientations: UIInterfaceOrientationMask {
    if let player = player, !player.isMiniWindow, !player.isSystemPip {
      return .allButUpsideDown
    }
    return .portrait
  }

  override var prefersStatusBarHidden: Bool {
    return false
  }

  override var childForStatusBarStyle: UIViewController? {
    if let player = player, player.isMiniWindow || player.isSystemPip { return nil }
    if profileCoveredByPlayer, let player = player { return player }
    return upProfile ?? player
  }

  override var childForStatusBarHidden: UIViewController? {
    if let player = player, player.isMiniWindow || player.isSystemPip { return nil }
    if profileCoveredByPlayer, let player = player { return player }
    return upProfile ?? player
  }

  private func setPlayerOrientation(_ landscape: Bool) {
    if #available(iOS 16.0, *) {
      setNeedsUpdateOfSupportedInterfaceOrientations()
      if let scene = view.window?.windowScene {
        scene.requestGeometryUpdate(
          .iOS(interfaceOrientations: landscape ? .landscapeRight : .portrait))
      }
    } else {
      UIViewController.attemptRotationToDeviceOrientation()
    }
  }

  override func viewDidLoad() {
    super.viewDidLoad()
    if ProcessInfo.processInfo.environment["O11A1_HOME_GRID"] == "1" {
      HomeFeedLayout.testGrid = true
    }
    view.backgroundColor = NativeTheme.background
    ThemeManager.shared.apply()
    UIApplication.shared.isIdleTimerDisabled = true

    mainHost.backgroundColor = NativeTheme.background
    view.addSubview(mainHost)
    mainHost.translatesAutoresizingMaskIntoConstraints = false
    NSLayoutConstraint.activate([
      mainHost.leadingAnchor.constraint(equalTo: view.leadingAnchor),
      mainHost.trailingAnchor.constraint(equalTo: view.trailingAnchor),
      mainHost.topAnchor.constraint(equalTo: view.topAnchor),
      mainHost.bottomAnchor.constraint(equalTo: view.bottomAnchor),
    ])

    contentView.backgroundColor = NativeTheme.background
    mainHost.addSubview(contentView)
    contentView.translatesAutoresizingMaskIntoConstraints = false
    NSLayoutConstraint.activate([
      contentView.leadingAnchor.constraint(equalTo: mainHost.leadingAnchor),
      contentView.trailingAnchor.constraint(equalTo: mainHost.trailingAnchor),
      contentView.topAnchor.constraint(equalTo: mainHost.topAnchor),
      contentView.bottomAnchor.constraint(equalTo: mainHost.bottomAnchor),
    ])

    tabBar.onSelect = { [weak self] id in
      self?.selectEntry(id)
    }
    tabBar.onReselect = { [weak self] id in
      self?.reselectEntry(id)
    }
    mainHost.addSubview(tabBar)
    tabBar.translatesAutoresizingMaskIntoConstraints = false
    NSLayoutConstraint.activate([
      tabBar.leadingAnchor.constraint(equalTo: mainHost.leadingAnchor, constant: 12),
      tabBar.trailingAnchor.constraint(equalTo: mainHost.trailingAnchor, constant: -12),
      tabBar.bottomAnchor.constraint(equalTo: mainHost.bottomAnchor, constant: -24),
    ])

    // The floating search/avatar buttons above the feed were removed by request.


    let edge = UIScreenEdgePanGestureRecognizer(
      target: self, action: #selector(handleSidebarEdge(_:)))
    edge.edges = .left
    edge.delegate = self
    edge.isEnabled = false
    view.addGestureRecognizer(edge)
    sidebarEdgePan = edge

    let closePan = UIPanGestureRecognizer(
      target: self, action: #selector(handleSidebarCloseDrag(_:)))
    closePan.delegate = self
    closePan.cancelsTouchesInView = true
    view.addGestureRecognizer(closePan)
    sidebarClosePan = closePan

    let searchEdge = UIPanGestureRecognizer(
      target: self, action: #selector(handleHomeSearchEdge(_:)))
    searchEdge.delegate = self
    // Once the edge swipe is recognised nothing underneath may also receive
    // the touch (previously the card tap opened the video at the same time).
    searchEdge.cancelsTouchesInView = true
    view.addGestureRecognizer(searchEdge)
    homeSearchPan = searchEdge
    NotificationCenter.default.addObserver(
      self, selector: #selector(sideLyingModeChanged),
      name: SideLyingMode.changed, object: nil)

    BiliAPI.shared.client.prewarm()
    if BiliAPI.shared.isLoggedIn {
      BiliAPI.shared.history(page: 1) { result in
        if case .success(let items) = result {
          WatchProgressStore.shared.mergeHistory(items)
        }
      }
    }
    selectEntry("recommend")
    showHomeLoading()
  }

  override func viewDidAppear(_ animated: Bool) {
    super.viewDidAppear(animated)
    ThemeManager.shared.apply()
    ClipboardShareWatcher.shared.onOpen = { [weak self] target in
      self?.openShared(target)
    }
    ClipboardShareWatcher.shared.start()
    guard !testFlowTriggered else { return }
    testFlowTriggered = true
    let flow = ProcessInfo.processInfo.environment["O11A1_TEST_FLOW"] ?? ""
    switch flow {
    case "player", "player-detail", "player-comments", "player-related",
         "player-landscape", "player-portrait", "player-controls", "player-panel", "player-up",
         "player-danmaku", "player-stage-comments", "player-mini", "player-paused",
         "player-owner-deck", "player-side-lying":
      if flow == "player-side-lying" {
        SideLyingMode.enabled = true
      }
      DispatchQueue.main.asyncAfter(deadline: .now() + 2.0) { [weak self] in
        self?.feed?.openFirstForTest()
      }
      if flow == "player-side-lying" {
        // Simulated device held upright; side-lying mode must ask the
        // interface to go landscape instead.
        DispatchQueue.main.asyncAfter(deadline: .now() + 6.0) { [weak self] in
          self?.requestPlayerOrientation(for: .portrait)
        }
      }
    case "feed-scroll", "feed-grid-scroll":
      DispatchQueue.main.asyncAfter(deadline: .now() + 2.0) { [weak self] in
        self?.feed?.runScrollTest(steps: 18)
      }
    case "frictionless":
      DispatchQueue.main.asyncAfter(deadline: .now() + 2.5) { [weak self] in
        self?.feed?.testStartFrictionless()
      }
    case "comments-images":
      DispatchQueue.main.asyncAfter(deadline: .now() + 2.0) { [weak self] in
        let panel = CommentsPanelViewController(aid: 117676869491009)
        panel.modalPresentationStyle = .overFullScreen
        self?.present(panel, animated: false)
      }
    case "comments-replies":
      DispatchQueue.main.asyncAfter(deadline: .now() + 2.0) { [weak self] in
        let panel = CommentsPanelViewController(aid: 0)
        panel.testMode = true
        panel.modalPresentationStyle = .overFullScreen
        self?.present(panel, animated: false)
        DispatchQueue.main.asyncAfter(deadline: .now() + 1.0) {
          panel.testShowSyntheticReplies()
        }
      }
    case "comments-replies-loop":
      DispatchQueue.main.asyncAfter(deadline: .now() + 2.0) { [weak self] in
        let panel = CommentsPanelViewController(aid: 0)
        panel.testMode = true
        panel.modalPresentationStyle = .overFullScreen
        self?.present(panel, animated: false)
        DispatchQueue.main.asyncAfter(deadline: .now() + 1.0) {
          panel.testShowSyntheticReplies()
          DispatchQueue.main.asyncAfter(deadline: .now() + 2.5) {
            panel.testToggleFirstReplies()
          }
          DispatchQueue.main.asyncAfter(deadline: .now() + 4.5) {
            panel.testToggleFirstReplies()
          }
        }
      }
    case "my":
      DispatchQueue.main.asyncAfter(deadline: .now() + 2.0) { [weak self] in
        self?.openMy()
      }
    case "modules":
      DispatchQueue.main.asyncAfter(deadline: .now() + 2.0) { [weak self] in
        guard let self = self else { return }
        self.presentModule(from: self, mode: .hot, target: 0, title: "热门")
      }
    case "fish":
      DispatchQueue.main.asyncAfter(deadline: .now() + 1.0) { [weak self] in
        self?.selectEntry("fish")
      }
    case "toolbar":
      DispatchQueue.main.asyncAfter(deadline: .now() + 2.5) { [weak self] in
        self?.tabBar.setExpanded(true, animated: true)
      }
    case "settings-tab":
      DispatchQueue.main.asyncAfter(deadline: .now() + 2.5) { [weak self] in
        self?.selectEntry("settings")
      }
    case "history-tab":
      DispatchQueue.main.asyncAfter(deadline: .now() + 2.5) { [weak self] in
        self?.selectEntry("history")
      }
    case "search":
      DispatchQueue.main.asyncAfter(deadline: .now() + 2.0) { [weak self] in
        guard let self = self else { return }
        self.selectEntry("recommend")
        self.openHomeSearch(from: 1)
      }
    case "search-results":
      DispatchQueue.main.asyncAfter(deadline: .now() + 2.0) { [weak self] in
        guard let self = self else { return }
        self.selectEntry("recommend")
        self.openHomeSearch(from: 1)
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.6) {
          self.homeSearch?.testSearch("原神")
        }
      }
    case "search-player-return":
      // Reproduces the old stuck-toolbar path: search open, a player opens on
      // top of it, then both are dismissed.
      DispatchQueue.main.asyncAfter(deadline: .now() + 2.0) { [weak self] in
        guard let self = self else { return }
        self.openHomeSearch(from: 1)
        DispatchQueue.main.asyncAfter(deadline: .now() + 1.0) {
          self.feed?.openFirstForTest()
          DispatchQueue.main.asyncAfter(deadline: .now() + 2.0) {
            self.closePlayer()
            DispatchQueue.main.asyncAfter(deadline: .now() + 1.0) {
              self.closeHomeSearch(animated: false)
            }
          }
        }
      }
    case "player-bvid":
      let bvid = ProcessInfo.processInfo.environment["O11A1_TEST_BVID"] ?? ""
      let second = ProcessInfo.processInfo.environment["O11A1_TEST_BVID2"] ?? ""
      DispatchQueue.main.asyncAfter(deadline: .now() + 2.0) { [weak self] in
        guard let self = self, !bvid.isEmpty else { return }
        var target = BiliShareTarget()
        target.bvid = bvid
        self.openShared(target)
        if !second.isEmpty {
          DispatchQueue.main.asyncAfter(deadline: .now() + 8.0) { [weak self] in
            guard let self = self else { return }
            var next = BiliShareTarget()
            next.bvid = second
            self.openShared(next)
          }
        }
      }
    case "preview-off":
      FeedPreviewSettings.enabled = false
    case "preview-on":
      FeedPreviewSettings.enabled = true
    case "preview-single-off":
      HomeFeedLayout.isGrid = false
      NotificationCenter.default.post(name: HomeFeedLayout.changed, object: nil)
      FeedPreviewSettings.enabled = false
    case "preview-restore":
      FeedPreviewSettings.enabled = true
      HomeFeedLayout.isGrid = true
      NotificationCenter.default.post(name: HomeFeedLayout.changed, object: nil)
    case "login":
      DispatchQueue.main.asyncAfter(deadline: .now() + 2.0) { [weak self] in
        guard let self = self else { return }
        let login = LoginViewController()
        login.modalPresentationStyle = .formSheet
        self.present(login, animated: true)
      }
    default:
      break
    }
  }

  override func traitCollectionDidChange(_ previousTraitCollection: UITraitCollection?) {
    super.traitCollectionDidChange(previousTraitCollection)
    setNeedsStatusBarAppearanceUpdate()
    tabBar.setNeedsDisplay()
  }

  override func viewDidLayoutSubviews() {
    super.viewDidLayoutSubviews()
    let searchPath = UIBezierPath(
      roundedRect: searchButton.bounds, cornerRadius: 12).cgPath
    searchButton.layer.shadowPath = searchPath
    let avatarPath = UIBezierPath(
      roundedRect: avatarButton.bounds, cornerRadius: 12).cgPath
    avatarButton.layer.shadowPath = avatarPath
  }

  private func showHomeLoading() {
    guard homeLoadingView == nil, !feedDidLoad else { return }
    let loading = HomeLoadingView()
    loading.translatesAutoresizingMaskIntoConstraints = false
    view.addSubview(loading)
    NSLayoutConstraint.activate([
      loading.leadingAnchor.constraint(equalTo: view.leadingAnchor),
      loading.trailingAnchor.constraint(equalTo: view.trailingAnchor),
      loading.topAnchor.constraint(equalTo: view.topAnchor),
      loading.bottomAnchor.constraint(equalTo: view.bottomAnchor),
    ])
    view.bringSubviewToFront(loading)
    tabBar.setHidden(true, animated: false)
    homeLoadingView = loading
    loading.start()
  }

  private func handleInitialFeedLoaded() {
    feedDidLoad = true
    guard let loading = homeLoadingView else { return }
    homeLoadingView = nil
    loading.finish { [weak self, weak loading] in
      loading?.removeFromSuperview()
      guard let self = self else { return }
      let chromeHidden = self.playerCoversHome || self.homeSearchOpen
      self.tabBar.setHidden(chromeHidden, animated: false)
    }
  }

  private func makeFeed() -> FeedViewController {
    if let feed = feed { return feed }
    let controller = FeedViewController()
    controller.onOpen = { [weak self] item, cell in
      self?.openPlayer(item, from: cell)
    }
    controller.onOpenPreview = { [weak self] item, cell, preview in
      self?.openPlayer(item, from: cell, preview: preview)
    }
    controller.onProfile = { [weak self] mid in
      self?.openProfile(mid)
    }
    controller.onSearchOpen = { [weak self] item in
      self?.openPlayer(item, from: nil)
    }
    controller.onSearchUser = { [weak self] mid in
      self?.openProfile(mid)
    }
    controller.onSearchSeason = { [weak self] seasonId, title in
      guard let self = self, seasonId > 0 else { return }
      self.presentModule(from: self, mode: .season, target: seasonId,
                         title: title.isEmpty ? "番剧" : title)
    }
    controller.onSeason = { [weak self] item in
      guard let self = self else { return }
      let title = item.title.isEmpty ? "番剧" : item.title
      self.presentModule(from: self, mode: .season, target: item.seasonId, title: title)
    }
    controller.onSidebar = { [weak self] in
      self?.openMy()
    }
    controller.onSidebarPanBegan = {}
    controller.onSidebarPanChanged = { _ in }
    controller.onSidebarPanEnded = { [weak self] translation, velocity in
      guard let self = self else { return }
      let width = max(1, self.view.bounds.width)
      if translation > width * 0.22 || velocity > 350 {
        self.openMy()
      } else {
        self.feed?.resumePreview()
      }
    }
    controller.onToolbar = { [weak self] hidden in
      self?.setTopChromeHidden(hidden, animated: true)
    }
    if let module = HomeModules.currentDef, module.source != "recommend" {
      controller.initialSource = (module.source, module.name)
    }
    controller.onInitialLoadFinished = { [weak self] in
      self?.handleInitialFeedLoaded()
    }
    feed = controller
    return controller
  }

  private func selectEntry(_ id: String) {
    tabBar.selectEntry(id, notify: false)
    showEntry(id)
  }

  private func reselectEntry(_ id: String) {
    guard id == currentEntryID else { return }
    if let scroll = currentChild?.view as? UIScrollView {
      scroll.setContentOffset(CGPoint(x: 0, y: -scroll.adjustedContentInset.top),
                              animated: true)
    }
  }

  private func showEntry(_ id: String) {
    feed?.setToolbarHidden(false)
    tabBar.setHidden(false, animated: false)
    searchButton.isHidden = false
    avatarButton.isHidden = false
    setTopChromeHidden(false, animated: true)
    if id != "recommend" {
      feed?.suspendPreview()
    } else {
      feed?.resumePreview()
    }
    currentEntryID = id
    let controller = controller(for: id)
    DispatchQueue.main.asyncAfter(deadline: .now() + 0.08) { [weak self] in
      guard let self = self, self.currentEntryID == id else { return }
      self.showChild(controller)
    }
  }

  private func controller(for id: String) -> UIViewController {
    switch id {
    case "recommend":
      return makeFeed()
    case "dynamic":
      if dynamic == nil {
        let list = DynamicViewController()
        list.onOpenVideo = { [weak self] item in self?.openPlayer(item, from: nil) }
        list.onLogin = { [weak self, weak list] in
          guard let self = self else { return }
          let login = LoginViewController()
          login.modalPresentationStyle = .formSheet
          login.onLogin = { [weak list] in list?.reload() }
          self.present(login, animated: true)
        }
        dynamic = list
      }
      return dynamic!
    case "fish":
      if fish == nil { fish = AIViewController() }
      return fish!
    default:
      if let cached = moduleCache[id] { return cached }
      let controller = makeModule(id)
      moduleCache[id] = controller
      return controller
    }
  }

  private func makeModule(_ id: String) -> UIViewController {
    switch id {
    case "favorites":
      let list = VideoListViewController(mode: .favorites, title: "收藏")
      list.onOpen = { [weak self] item, cell in self?.openPlayer(item, from: cell) }
      return list
    case "live":
      let grid = MediaGridViewController(kind: .live)
      grid.embedded = true
      grid.onSelect = { [weak self] item in
        self?.openPlayer(item, from: nil)
      }
      return grid
    case "bangumi":
      let grid = MediaGridViewController(kind: .bangumi)
      grid.embedded = true
      grid.onSelect = { [weak self] item in
        self?.openPlayer(item, from: nil)
      }
      return grid
    case "messages":
      let list = MessagesViewController()
      list.onLogin = { [weak self, weak list] in
        guard let self = self else { return }
        let login = LoginViewController()
        login.modalPresentationStyle = .formSheet
        login.onLogin = { [weak list] in list?.reload() }
        self.present(login, animated: true)
      }
      return list
    case "history":
      let list = ModuleListViewController(mode: .history, targetId: 0, title: "历史")
      list.embedded = true
      list.onSelect = { [weak self] item in
        self?.openPlayer(item, from: nil)
      }
      list.onLogin = { [weak self, weak list] in
        guard let self = self else { return }
        let login = LoginViewController()
        login.modalPresentationStyle = .formSheet
        login.onLogin = { [weak list] in list?.reload() }
        self.present(login, animated: true)
      }
      return list
    case "settings":
      let settings = SettingsViewController()
      settings.embedded = true
      let nav = UINavigationController(rootViewController: settings)
      nav.navigationBar.prefersLargeTitles = false
      nav.navigationBar.tintColor = NativeTheme.foreground
      return nav
    default:
      return makeFeed()
    }
  }

  private func installHomeSearchDependency(in root: UIView) {
    guard let pan = homeSearchPan else { return }
    if let scroll = root as? UIScrollView {
      scroll.panGestureRecognizer.require(toFail: pan)
    }
    for child in root.subviews {
      installHomeSearchDependency(in: child)
    }
  }

  private func showChild(_ controller: UIViewController) {
    if currentChild === controller {
      return
    }
    currentChild?.willMove(toParent: nil)
    currentChild?.view.removeFromSuperview()
    currentChild?.removeFromParent()
    addChild(controller)
    controller.view.frame = contentView.bounds
    controller.view.autoresizingMask = [.flexibleWidth, .flexibleHeight]
    contentView.addSubview(controller.view)
    controller.didMove(toParent: self)
    currentChild = controller
    installHomeSearchDependency(in: controller.view)
    mainHost.bringSubviewToFront(tabBar)
    mainHost.bringSubviewToFront(searchButton)
    mainHost.bringSubviewToFront(avatarButton)
  }

  private func openPlayer(_ item: VideoItem, from source: UIView?,
                          startAt: Double = 0,
                          preview: PreviewHandoff? = nil) {
    O11A1Trace.mark(
      "open", "player bvid=\(item.bvid) cid=\(item.cid) room=\(item.roomId) start=\(String(format: "%.1f", startAt)) existing=\(player != nil) preview=\(preview != nil)")
    // The player owns its edge gestures. While it is open (or opening) the
    // home search pan must not compete with close/seek swipes.
    homeSearchPan?.isEnabled = false
    UIImpactFeedbackGenerator(style: .light).impactOccurred()
    if let presented = presentedViewController {
      presented.dismiss(animated: false)
    }
    if let existing = player {
      if existing.isSystemPip {
        existing.restoreFromSystemPiP()
      }
      if existing.isMiniWindow {
        existing.exitMiniWindow()
      }
      existing.play(item, startAt: startAt)
      view.bringSubviewToFront(existing.view)
      if upProfile != nil {
        profileCoveredByPlayer = true
        setNeedsStatusBarAppearanceUpdate()
      }
      return
    }
    guard player == nil else { return }
    feed?.suspendPreview()
    let sourceView = (source as? HomeCardCell)?.mediaHost
      ?? (source as? MiniVideoCardView)?.mediaHost
      ?? source
    let controller = PlayerViewController(
      item: item, sourceView: sourceView, preview: preview)
    controller.pendingStartSeconds = startAt
    controller.onClose = { [weak self] in
      self?.closePlayer()
    }
    controller.onProfile = { [weak self] mid in
      self?.openProfile(mid, pausePlayer: true)
    }
    controller.onMinimize = { [weak self] in
      self?.playerDidMinimize()
    }
    controller.onExpand = { [weak self] in
      self?.playerDidExpand()
    }
    addChild(controller)
    controller.view.frame = view.bounds
    controller.view.autoresizingMask = [.flexibleWidth, .flexibleHeight]
    view.addSubview(controller.view)
    controller.didMove(toParent: self)
    player = controller
    tabBar.setHidden(true, animated: false)
    searchButton.isHidden = true
    avatarButton.isHidden = true
    if upProfile != nil {
      profileCoveredByPlayer = true
    }
    controller.start()
    let warmBvid = item.bvid
    if !warmBvid.isEmpty {
      DispatchQueue.main.asyncAfter(deadline: .now() + 1.2) {
        BiliAPI.shared.prefetchVideoInfo(bvid: warmBvid)
        BiliAPI.shared.prefetchRelated(warmBvid)
      }
    }
    if #available(iOS 16.0, *) {
      setNeedsUpdateOfSupportedInterfaceOrientations()
    } else {
      UIViewController.attemptRotationToDeviceOrientation()
    }
    beginOrientationTracking()
    requestPlayerOrientation(for: UIDevice.current.orientation)
    setNeedsStatusBarAppearanceUpdate()
    let flow = ProcessInfo.processInfo.environment["O11A1_TEST_FLOW"] ?? ""
    if flow.hasPrefix("player-") {
      DispatchQueue.main.asyncAfter(deadline: .now() + 4.0) { [weak controller] in
        switch flow {
        case "player-detail": controller?.testOpenDetail()
        case "player-owner-deck": controller?.testOwnerDeck()
        case "player-comments": controller?.testOpenComments()
        case "player-related": controller?.testOpenRelated()
        case "player-landscape": controller?.testLandscape()
        case "player-portrait": controller?.testPortrait()
        case "player-controls": controller?.testShowControls(hold: true)
        case "player-panel": controller?.testShowControls(hold: true)
        case "player-up": controller?.testOpenProfile()
        case "player-danmaku": controller?.testOpenDanmakuSettings()
        case "player-stage-comments": controller?.testCommentsStage()
        case "player-mini": controller?.testMinimize()
        case "player-paused": controller?.testPause()
        default: break
        }
      }
      if flow == "player-panel" {
        DispatchQueue.main.asyncAfter(deadline: .now() + 6.0) { [weak controller] in
          controller?.testHideControls()
        }
      }
    }
  }

  private func setTopChromeHidden(_ hidden: Bool, animated: Bool) {
    // Scroll-driven visibility must never override a full-screen player or the
    // home search overlay. A minimized player still leaves the home toolbar up.
    let hide = hidden || homeSearchOpen || playerCoversHome
    tabBar.setHidden(hide, animated: animated)
    let alpha: CGFloat = hide ? 0 : 1
    if animated {
      UIView.animate(withDuration: 0.35, delay: 0,
                     options: [.allowUserInteraction, .beginFromCurrentState]) {
        self.searchButton.alpha = alpha
        self.avatarButton.alpha = alpha
      }
    } else {
      searchButton.alpha = alpha
      avatarButton.alpha = alpha
    }
  }

  private func playerDidMinimize() {
    if homeSearchOpen {
      tabBar.setHidden(true, animated: false)
      searchButton.isHidden = true
      avatarButton.isHidden = true
      setNeedsStatusBarAppearanceUpdate()
      return
    }
    tabBar.setHidden(false, animated: false)
    searchButton.isHidden = false
    avatarButton.isHidden = false
    feed?.setToolbarHidden(false)
    setTopChromeHidden(false, animated: true)
    setNeedsStatusBarAppearanceUpdate()
  }

  private func playerDidExpand() {
    tabBar.setHidden(true, animated: false)
    searchButton.isHidden = true
    avatarButton.isHidden = true
    setNeedsStatusBarAppearanceUpdate()
  }

  private func closePlayer() {
    guard let controller = player else { return }
    controller.willMove(toParent: nil)
    controller.view.removeFromSuperview()
    controller.removeFromParent()
    player = nil
    profileCoveredByPlayer = false
    endOrientationTracking()
    DispatchQueue.main.asyncAfter(deadline: .now() + 0.35) { [weak self] in
      guard let self = self, self.player == nil,
            self.presentedViewController == nil else { return }
      self.homeSearchPan?.isEnabled = true
    }
    if homeSearchOpen {
      tabBar.setHidden(true, animated: false)
      searchButton.isHidden = true
      avatarButton.isHidden = true
      if let search = homeSearch {
        search.view.frame = view.bounds
        search.view.transform = .identity
        view.bringSubviewToFront(search.view)
      }
    } else {
      tabBar.setHidden(false, animated: false)
      searchButton.isHidden = false
      avatarButton.isHidden = false
      feed?.setToolbarHidden(false)
      setTopChromeHidden(false, animated: true)
    }
    setPlayerOrientation(false)
    setNeedsStatusBarAppearanceUpdate()
    DispatchQueue.main.asyncAfter(deadline: .now() + 0.18) { [weak self] in
      guard let self = self, self.player == nil else { return }
      if self.homeSearchOpen { return }
      self.feed?.resumePreview()
    }
  }

  private func beginOrientationTracking() {
    guard orientationObserver == nil else { return }
    UIDevice.current.beginGeneratingDeviceOrientationNotifications()
    orientationObserver = NotificationCenter.default.addObserver(
      forName: UIDevice.orientationDidChangeNotification,
      object: nil,
      queue: .main
    ) { [weak self] _ in
      guard let self = self, self.player != nil else { return }
      self.requestPlayerOrientation(for: UIDevice.current.orientation)
    }
  }

  private func endOrientationTracking() {
    if let observer = orientationObserver {
      NotificationCenter.default.removeObserver(observer)
      orientationObserver = nil
    }
    UIDevice.current.endGeneratingDeviceOrientationNotifications()
  }

  private func requestPlayerOrientation(for device: UIDeviceOrientation) {
    guard let mask = playerInterfaceMask(for: device) else { return }
    if #available(iOS 16.0, *) {
      view.window?.windowScene?.requestGeometryUpdate(
        .iOS(interfaceOrientations: mask))
    } else {
      UIViewController.attemptRotationToDeviceOrientation()
    }
  }

  private func playerInterfaceMask(
    for device: UIDeviceOrientation
  ) -> UIInterfaceOrientationMask? {
    let sideLying = SideLyingMode.enabled
    O11A1Trace.mark(
      "orientation",
      "device=\(device.rawValue) sideLying=\(sideLying)")
    switch device {
    case .portrait:
      return sideLying ? .landscapeRight : .portrait
    case .portraitUpsideDown:
      return sideLying ? .landscapeLeft : .portrait
    case .landscapeLeft:
      return sideLying ? .portrait : .landscapeRight
    case .landscapeRight:
      return sideLying ? .portrait : .landscapeLeft
    default:
      return nil
    }
  }

  @objc private func sideLyingModeChanged() {
    guard playerCoversHome else { return }
    requestPlayerOrientation(for: UIDevice.current.orientation)
  }

  private func openProfile(_ mid: Int64, pausePlayer: Bool = false) {
    guard mid > 0, upProfile == nil else { return }
    if pausePlayer, let player = player,
       !player.isMiniWindow, !player.isSystemPip {
      resumePlayerAfterProfile = player.pauseForProfile()
    } else {
      resumePlayerAfterProfile = false
    }
    let page = UpProfileViewController(mid: mid)
    page.onClose = { [weak self] in self?.closeProfile() }
    page.onCloseDirection = { [weak self] direction in
      self?.closeProfile(direction: direction)
    }
    page.onOpenVideo = { [weak self] item, source in
      self?.openPlayer(item, from: source)
    }
    addChild(page)
    page.view.frame = view.bounds
    page.view.autoresizingMask = [.flexibleWidth, .flexibleHeight]
    view.addSubview(page.view)
    page.didMove(toParent: self)
    upProfile = page
    profileCoveredByPlayer = false
    page.view.transform = CGAffineTransform(translationX: view.bounds.width, y: 0)
    UIView.animate(withDuration: 0.38, delay: 0,
                   usingSpringWithDamping: 0.94, initialSpringVelocity: 0.2,
                   options: [.curveEaseOut]) {
      page.view.transform = .identity
    }
    setNeedsStatusBarAppearanceUpdate()
  }

  private func closeProfile(direction: CGFloat = 1) {
    guard let page = upProfile else { return }
    upProfile = nil
    profileCoveredByPlayer = false
    setNeedsStatusBarAppearanceUpdate()
    page.willMove(toParent: nil)
    UIView.animate(withDuration: 0.30, delay: 0,
                   options: [.curveEaseIn, .beginFromCurrentState]) {
      page.view.transform = CGAffineTransform(
        translationX: self.view.bounds.width * direction, y: 0)
    } completion: { _ in
      page.view.removeFromSuperview()
      page.removeFromParent()
      let shouldResume = self.resumePlayerAfterProfile
      self.resumePlayerAfterProfile = false
      if let player = self.player {
        if shouldResume {
          player.resumeAfterProfile()
        }
      } else {
        self.feed?.resumePreviewAfterProfile()
      }
    }
  }

  @discardableResult
  private func ensureSidebar() -> SidebarView {
    if let sidebar = sidebar { return sidebar }
    let view = SidebarView()
    view.onHome = { [weak self] in
      self?.selectEntry("recommend")
    }
    view.onModule = { [weak self] mode, title in
      guard let self = self else { return }
      if mode == .messages {
        self.selectEntry("messages")
      } else {
        self.presentModule(from: self, mode: mode, target: 0, title: title)
      }
    }
    view.onMy = { [weak self] in
      self?.openMy()
    }
    view.onSearch = { [weak self] in
      guard let self = self else { return }
      self.selectEntry("recommend")
      self.openHomeSearch(from: 1)
    }
    view.onClose = { [weak self] in
      guard let self = self else { return }
      self.sidebarProgress = 0
      self.animateRecede(to: 0)
    }
    sidebar = view
    return view
  }

  private func setSidebarProgress(_ value: CGFloat) {
    let p = max(0, min(1, value))
    sidebarProgress = p
    sidebar?.setProgress(p)
    setRecedeProgress(p)
  }

  private func setRecedeProgress(_ p: CGFloat) {
    let progress = max(0, min(1, p))
    mainHost.layer.masksToBounds = progress > 0
    mainHost.layer.cornerRadius = NativeTheme.cornerRadius * progress
    let scale = 1 - 0.10 * progress
    let dx = view.bounds.width * 0.10 * progress
    let dy = -view.bounds.height * 0.5 * (1 - scale)
    mainHost.transform = CGAffineTransform(translationX: dx, y: dy)
      .scaledBy(x: scale, y: scale)
  }

  private func animateRecede(to p: CGFloat) {
    UIView.animate(withDuration: 0.34, delay: 0,
                   usingSpringWithDamping: 1, initialSpringVelocity: 0,
                   options: [.curveEaseOut]) {
      self.setRecedeProgress(p)
    }
  }

  private func prepareSidebarForDrag() {
    let sidebar = ensureSidebar()
    sidebar.prepare(in: view)
    view.bringSubviewToFront(sidebar)
    setSidebarProgress(0)
  }

  private func finishSidebarOpen() {
    guard let sidebar = sidebar, sidebar.superview != nil else { return }
    sidebar.animateOpen()
    sidebarProgress = 1
    animateRecede(to: 1)
  }

  private func finishSidebarClose() {
    guard let sidebar = sidebar, sidebar.superview != nil else { return }
    sidebarProgress = 0
    sidebar.close()
  }

  private func openSidebar() {
    if let sidebar = sidebar, sidebar.superview != nil { return }
    prepareSidebarForDrag()
    finishSidebarOpen()
  }

  @objc private func handleSidebarEdge(_ gesture: UIScreenEdgePanGestureRecognizer) {
    let translation = gesture.translation(in: view)
    let width = max(1, view.bounds.width)
    switch gesture.state {
    case .began:
      guard sidebar?.superview == nil,
            feed?.isSearchOpen() != true else { return }
      prepareSidebarForDrag()
    case .changed:
      guard sidebar?.superview != nil else { return }
      setSidebarProgress(max(0, translation.x) / (width * 0.50))
    case .ended, .cancelled:
      guard sidebar?.superview != nil else { return }
      let velocity = gesture.velocity(in: view).x
      let progress = max(0, translation.x) / (width * 0.50)
      if translation.x > 0 && (progress > 0.35 || velocity > 500) {
        finishSidebarOpen()
      } else {
        finishSidebarClose()
      }
    default:
      break
    }
  }

  @objc private func handleSidebarCloseDrag(_ gesture: UIPanGestureRecognizer) {
    let width = max(1, view.bounds.width)
    switch gesture.state {
    case .began:
      guard sidebar?.superview != nil else { return }
      sidebarDragStartProgress = sidebarProgress
    case .changed:
      guard sidebar?.superview != nil else { return }
      let translation = gesture.translation(in: view).x
      setSidebarProgress(sidebarDragStartProgress + translation / (width * 0.50))
    case .ended, .cancelled:
      guard sidebar?.superview != nil else { return }
      let velocity = gesture.velocity(in: view).x
      if sidebarProgress < 0.65 || velocity < -500 {
        finishSidebarClose()
      } else {
        finishSidebarOpen()
      }
    default:
      break
    }
  }

  func gestureRecognizer(_ gestureRecognizer: UIGestureRecognizer,
                         shouldReceive touch: UITouch) -> Bool {
    if gestureRecognizer === sidebarEdgePan {
      feedScrollingAtEdgeTouch = feed?.isFeedScrolling() ?? false
    }
    if gestureRecognizer === homeSearchPan {
      if homeSearchOpen || player != nil || presentedViewController != nil {
        return false
      }
      guard allowsHomeSearchSwipe else { return false }
      if touch.view?.isDescendant(of: tabBar) == true { return false }
      if touch.view?.isDescendant(of: searchButton) == true { return false }
      if touch.view?.isDescendant(of: avatarButton) == true { return false }
      homeSearchStartX = touch.location(in: view).x
    }
    return true
  }

  func gestureRecognizerShouldBegin(_ gestureRecognizer: UIGestureRecognizer) -> Bool {
    if gestureRecognizer === homeSearchPan {
      guard !homeSearchOpen, allowsHomeSearchSwipe, player == nil,
            presentedViewController == nil,
            sidebar?.superview == nil, myController == nil,
            upProfile == nil,
            let pan = gestureRecognizer as? UIPanGestureRecognizer else {
        return false
      }
      let width = max(1, view.bounds.width)
      let translation = pan.translation(in: view)
      let velocity = pan.velocity(in: view)
      let horizontal = abs(translation.x) > abs(translation.y) * 1.25
        || abs(velocity.x) > abs(velocity.y) * 1.5
      guard horizontal else { return false }
      if homeSearchStartX < width / 6.0 {
        guard translation.x > 1 || velocity.x > 1 else { return false }
        feed?.suppressCardTapForEdgeSwipe()
        return true
      }
      if homeSearchStartX > width * 5.0 / 6.0 {
        guard translation.x < -1 || velocity.x < -1 else { return false }
        feed?.suppressCardTapForEdgeSwipe()
        return true
      }
      return false
    }
    if gestureRecognizer === sidebarEdgePan {
      guard player == nil, presentedViewController == nil,
            feed?.isSearchOpen() != true, sidebar?.superview == nil,
            !feedScrollingAtEdgeTouch else { return false }
      return true
    }
    if gestureRecognizer === sidebarClosePan {
      guard sidebar?.superview != nil else { return false }
      let velocity = (gestureRecognizer as? UIPanGestureRecognizer)?.velocity(in: view) ?? .zero
      let translation = (gestureRecognizer as? UIPanGestureRecognizer)?.translation(in: view) ?? .zero
      let movingLeft = velocity.x < -1 || translation.x < -1
      return movingLeft && (abs(translation.x) > abs(translation.y) * 1.1
        || abs(velocity.x) > abs(velocity.y) * 1.1)
    }
    return true
  }

  @objc private func handleHomeSearchEdge(_ gesture: UIPanGestureRecognizer) {
    guard gesture.state == .ended || gesture.state == .cancelled else { return }
    let width = max(1, view.bounds.width)
    let translation = gesture.translation(in: view).x
    let velocity = gesture.velocity(in: view).x
    let fromLeft = homeSearchStartX < width / 6.0
    let fromRight = homeSearchStartX > width * 5.0 / 6.0
    guard fromLeft || fromRight else { return }
    let distance = fromLeft ? translation : -translation
    let speed = fromLeft ? velocity : -velocity
    guard distance > 55 || speed > 420 else { return }
    openHomeSearch(from: fromLeft ? -1 : 1)
  }

  private func ensureHomeSearch() -> SearchViewController {
    if let search = homeSearch { return search }
    let search = SearchViewController()
    search.onClose = { [weak self] in self?.closeHomeSearch(animated: true) }
    search.onInteractiveClose = { [weak self] progress, direction in
      guard let self = self else { return }
      self.homeSearchDirection = direction
      self.updateHomeSearchProgress(progress)
    }
    search.onCloseSettled = { [weak self] shouldClose, direction in
      guard let self = self else { return }
      self.homeSearchDirection = direction
      if shouldClose {
        self.closeHomeSearch(animated: true)
      } else {
        self.settleHomeSearch(open: true)
      }
    }
    search.onOpenVideo = { [weak self] item in
      self?.openPlayer(item, from: nil)
    }
    search.onOpenUser = { [weak self] mid in
      self?.openProfile(mid)
    }
    search.onOpenSeason = { [weak self] seasonId, title in
      guard let self = self else { return }
      self.presentModule(from: self, mode: .season, target: seasonId,
                         title: title.isEmpty ? "番剧" : title)
    }
    addChild(search)
    search.view.frame = view.bounds
    search.view.autoresizingMask = [.flexibleWidth, .flexibleHeight]
    view.addSubview(search.view)
    search.didMove(toParent: self)
    search.view.isHidden = true
    homeSearch = search
    return search
  }

  private func openHomeSearch(from side: CGFloat) {
    guard !homeSearchOpen, player == nil,
          myController == nil, upProfile == nil,
          sidebar?.superview == nil else { return }
    let search = ensureHomeSearch()
    homeSearchOpen = true
    homeSearchEntryDirection = side
    homeSearchDirection = side
    search.view.isHidden = false
    search.view.frame = view.bounds
    search.view.transform = CGAffineTransform(
      translationX: max(1, view.bounds.width) * side, y: 0)
    view.bringSubviewToFront(search.view)
    tabBar.setExpanded(false, animated: false)
    tabBar.setHidden(true, animated: false)
    searchButton.isHidden = true
    avatarButton.isHidden = true
    feed?.setToolbarHidden(true)
    feed?.suspendPreview()
    UIImpactFeedbackGenerator(style: .light).impactOccurred()
    UIView.animate(withDuration: 0.30, delay: 0,
                   usingSpringWithDamping: 0.9, initialSpringVelocity: 0,
                   options: [.curveEaseOut, .allowUserInteraction]) {
      search.view.transform = .identity
    } completion: { _ in
      search.focusNow()
    }
  }

  private func updateHomeSearchProgress(_ value: CGFloat) {
    guard let search = homeSearch else { return }
    let progress = max(0, min(1, value))
    search.view.isHidden = false
    search.view.transform = CGAffineTransform(
      translationX: max(1, view.bounds.width) * (1 - progress) * homeSearchDirection,
      y: 0)
  }

  private func settleHomeSearch(open: Bool) {
    guard let search = homeSearch else { return }
    if open {
      homeSearchOpen = true
      UIView.animate(withDuration: 0.26, delay: 0,
                     options: [.curveEaseOut, .allowUserInteraction]) {
        search.view.transform = .identity
      }
    } else {
      closeHomeSearch(animated: true)
    }
  }

  private func closeHomeSearch(animated: Bool) {
    guard homeSearchOpen, let search = homeSearch else { return }
    homeSearchOpen = false
    search.resignKeyboard()
    let finish = { [weak self, weak search] in
      guard let self = self, let search = search else { return }
      search.view.isHidden = true
      search.view.transform = .identity
      search.reset()
      guard !self.playerCoversHome else { return }
      self.searchButton.isHidden = false
      self.avatarButton.isHidden = false
      self.setTopChromeHidden(false, animated: false)
      if self.currentChild is FeedViewController {
        self.feed?.setToolbarHidden(false)
        self.feed?.resumePreview()
      }
    }
    if animated {
      UIView.animate(withDuration: 0.24, delay: 0,
                     options: [.curveEaseIn, .beginFromCurrentState]) {
        search.view.transform = CGAffineTransform(
          translationX: max(1, self.view.bounds.width) * self.homeSearchDirection,
          y: 0)
      } completion: { _ in finish() }
    } else {
      finish()
    }
  }

  private func openMessages() {
    guard messages == nil else { return }
    let controller = MessagesViewController()
    controller.onLogin = { [weak self, weak controller] in
      guard let self = self else { return }
      let login = LoginViewController()
      login.modalPresentationStyle = .formSheet
      login.onLogin = { [weak controller] in controller?.reload() }
      self.present(login, animated: true)
    }
    controller.onClose = { [weak self] in self?.closeMessages() }
    addChild(controller)
    controller.view.frame = contentView.bounds
    controller.view.autoresizingMask = [.flexibleWidth, .flexibleHeight]
    contentView.addSubview(controller.view)
    controller.didMove(toParent: self)
    messages = controller
    mainHost.bringSubviewToFront(tabBar)
    mainHost.bringSubviewToFront(searchButton)
    mainHost.bringSubviewToFront(avatarButton)
  }

  private func closeMessages() {
    guard let controller = messages else { return }
    controller.willMove(toParent: nil)
    controller.view.removeFromSuperview()
    controller.removeFromParent()
    messages = nil
  }

  private func openShared(_ target: BiliShareTarget) {
    if target.part <= 1, !target.bvid.isEmpty,
       let cached = feed?.cachedItem(bvid: target.bvid) {
      openPlayer(cached, from: nil, startAt: target.startSeconds)
      return
    }
    let apply: ([String: Any]) -> Void = { [weak self] json in
      guard let self = self else { return }
      var dict = json
      if let stat = json["stat"] as? [String: Any] {
        dict["play"] = o11a1Int64(stat["view"])
        dict["playText"] = o11a1Count(o11a1Int64(stat["view"]))
      }
      if let pages = json["pages"] as? [[String: Any]],
         target.part > 1, target.part <= pages.count {
        dict["cid"] = pages[target.part - 1]["cid"]
      }
      let item = VideoItem(json: dict)
      guard !item.bvid.isEmpty else { return }
      DispatchQueue.main.async {
        self.openPlayer(item, from: nil, startAt: target.startSeconds)
      }
    }
    let fallback: () -> Void = { [weak self] in
      guard let self = self, !target.bvid.isEmpty else { return }
      var item = VideoItem()
      item.bvid = target.bvid
      item.aid = target.aid
      item.title = target.bvid
      item.owner = "B站视频"
      item.kind = "video"
      DispatchQueue.main.async {
        self.openPlayer(item, from: nil, startAt: target.startSeconds)
      }
    }
    if !target.bvid.isEmpty {
      BiliAPI.shared.videoInfo(target.bvid) { result in
        switch result {
        case .success(let json): apply(json)
        case .failure: fallback()
        }
      }
    } else if target.aid > 0 {
      BiliAPI.shared.videoInfo(aid: target.aid) { result in
        switch result {
        case .success(let json): apply(json)
        case .failure: break
        }
      }
    }
  }

  @objc private func openSearchFromTop() {
    selectEntry("recommend")
    openHomeSearch(from: 1)
  }

  private func loadTopAvatar() {
    BiliAPI.shared.account { [weak self] info in
      guard let self = self, !info.face.isEmpty else { return }
      ImageLoader.shared.load(info.face, into: self.topAvatar)
      self.topAvatar.isHidden = false
      self.avatarButton.setImage(nil, for: .normal)
    }
  }

  @objc private func openMy() {
    guard myController == nil else { return }
    if let feed = feed, currentChild === feed {
      feed.suspendPreview()
    }
    let my = makeMyController()
    addChild(my)
    my.view.frame = view.bounds
    my.view.autoresizingMask = [.flexibleWidth, .flexibleHeight]
    view.addSubview(my.view)
    my.didMove(toParent: self)
    myController = my
    my.view.transform = CGAffineTransform(translationX: -view.bounds.width, y: 0)
    setRecedeProgress(0)
    finishMyOpen()
  }

  private func makeMyController() -> MyViewController {
    let my = MyViewController()
    my.onClose = { [weak self] in self?.removeMyController() }
    my.onFish = { [weak self] in
      self?.closeMy { [weak self] in self?.selectEntry("fish") }
    }
    my.onOpenModule = { [weak self, weak my] mode, target, title in
      guard let self = self, let my = my else { return }
      self.presentModule(from: my, mode: mode, target: target, title: title)
    }
    return my
  }

  private func beginMyDrag() {
    guard myController == nil else { return }
    UIImpactFeedbackGenerator(style: .light).impactOccurred()
    if let feed = feed, currentChild === feed {
      feed.suspendPreview()
    }
    let my = makeMyController()
    addChild(my)
    my.view.frame = view.bounds
    my.view.autoresizingMask = [.flexibleWidth, .flexibleHeight]
    view.addSubview(my.view)
    my.didMove(toParent: self)
    myController = my
    my.view.transform = CGAffineTransform(translationX: -view.bounds.width, y: 0)
    setRecedeProgress(0)
  }

  private func setMyProgress(_ value: CGFloat) {
    guard let my = myController else { return }
    let p = max(0, min(1, value))
    let width = max(1, view.bounds.width)
    my.view.transform = CGAffineTransform(
      translationX: -width * (1 - p), y: 0)
  }

  private func finishMyOpen() {
    guard let my = myController else { return }
    UIView.animate(withDuration: 0.34, delay: 0,
                   usingSpringWithDamping: 0.9,
                   initialSpringVelocity: 0.25,
                   options: [.beginFromCurrentState, .allowUserInteraction]) {
      my.view.transform = .identity
    }
  }

  private func closeMy(then action: @escaping () -> Void) {
    guard let my = myController else {
      action()
      return
    }
    myController = nil
    UIView.animate(withDuration: 0.24, delay: 0,
                   options: [.curveEaseIn, .beginFromCurrentState]) {
      my.view.transform = CGAffineTransform(
        translationX: -self.view.bounds.width, y: 0)
    } completion: { _ in
      my.willMove(toParent: nil)
      my.view.removeFromSuperview()
      my.removeFromParent()
      if let feed = self.feed, self.currentChild === feed {
        feed.resumePreview()
      }
      action()
    }
  }

  private func removeMyController() {
    guard let my = myController else { return }
    myController = nil
    my.willMove(toParent: nil)
    my.view.removeFromSuperview()
    my.removeFromParent()
    if let feed = feed, currentChild === feed {
      feed.resumePreview()
    }
    animateRecede(to: 0)
  }

  private func presentModule(from host: UIViewController,
                             mode: ModuleListViewController.Mode,
                             target: Int64,
                             title: String) {
    if mode == .live || mode == .bangumi {
      let grid = MediaGridViewController(kind: mode == .live ? .live : .bangumi)
      grid.modalPresentationStyle = .fullScreen
      grid.onClose = { [weak grid] in grid?.dismiss(animated: true) }
      grid.onSelect = { [weak self, weak grid] item in
        guard let self = self, let grid = grid else { return }
        self.openModuleItem(item, from: grid)
      }
      host.present(grid, animated: true)
      return
    }
    let module = ModuleListViewController(mode: mode, targetId: target, title: title)
    module.modalPresentationStyle = .fullScreen
    module.onClose = { [weak module] in
      module?.dismiss(animated: true)
    }
    module.onLogin = { [weak module] in
      let login = LoginViewController()
      login.modalPresentationStyle = .formSheet
      login.onLogin = { [weak module] in module?.reload() }
      module?.present(login, animated: true)
    }
    module.onSelect = { [weak self, weak module] item in
      guard let self = self, let module = module else { return }
      self.openModuleItem(item, from: module)
    }
    host.present(module, animated: true)
  }

  private func openModuleItem(_ item: VideoItem, from host: UIViewController) {
    if item.kind == "season", item.seasonId > 0 {
      presentModule(from: host, mode: .season, target: item.seasonId, title: item.title)
      return
    }
    let player = PlayerViewController(item: item, sourceView: nil)
    player.modalPresentationStyle = .overFullScreen
    player.onClose = { [weak player] in player?.dismiss(animated: false) }
    host.present(player, animated: false)
  }

}
