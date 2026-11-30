import UIKit

final class SettingsViewController: UIViewController, UITableViewDataSource, UITableViewDelegate {
  var embedded = false
  private let table = UITableView(frame: .zero, style: .insetGrouped)
  private let closeButton = UIButton(type: .system)
  private var account = AccountInfo()
  private var dismissHapticSent = false
  private let themes = AppTheme.allCases
  private let qualities: [(String, Int)] = [
    ("4K", 120), ("1080P60", 116), ("1080P+", 112), ("1080P", 80),
    ("720P60", 74), ("720P", 64), ("480P", 32), ("360P", 16),
  ]
  private let feedLayouts = ["单列大卡", "双列瀑布"]

  override func viewDidLoad() {
    super.viewDidLoad()
    view.backgroundColor = NativeTheme.background
    navigationItem.title = "设置"
    if !embedded {
      navigationItem.rightBarButtonItem = UIBarButtonItem(
        image: UIImage(systemName: "xmark"),
        style: .plain,
        target: self,
        action: #selector(close)
      )
    }

    table.backgroundColor = .clear
    table.dataSource = self
    table.delegate = self
    table.register(UITableViewCell.self, forCellReuseIdentifier: "cell")
    if embedded {
      table.contentInset.bottom = 120
    }
    view.addSubview(table)
    table.translatesAutoresizingMaskIntoConstraints = false
    NSLayoutConstraint.activate([
      table.leadingAnchor.constraint(equalTo: view.leadingAnchor),
      table.trailingAnchor.constraint(equalTo: view.trailingAnchor),
      table.topAnchor.constraint(equalTo: view.topAnchor),
      table.bottomAnchor.constraint(equalTo: view.bottomAnchor),
    ])
    NotificationCenter.default.addObserver(
      self, selector: #selector(frictionlessChanged),
      name: FrictionlessSettings.changed, object: nil)
    NotificationCenter.default.addObserver(
      self, selector: #selector(externalSettingsChanged),
      name: FeedPreviewSettings.changed, object: nil)
    NotificationCenter.default.addObserver(
      self, selector: #selector(externalSettingsChanged),
      name: HomeFeedLayout.changed, object: nil)
    BiliAPI.shared.account { [weak self] info in
      self?.account = info
      self?.table.reloadData()
    }
  }

  deinit {
    NotificationCenter.default.removeObserver(self)
  }

  @objc private func frictionlessChanged() {
    DispatchQueue.main.async { [weak self] in
      self?.table.reloadData()
    }
  }

  @objc private func externalSettingsChanged() {
    DispatchQueue.main.async { [weak self] in
      self?.table.reloadData()
    }
  }

  @objc private func close() {
    if !dismissHapticSent {
      dismissHapticSent = true
      UIImpactFeedbackGenerator(style: .medium).impactOccurred()
    }
    dismiss(animated: true)
  }

  override func viewWillDisappear(_ animated: Bool) {
    super.viewWillDisappear(animated)
    if !dismissHapticSent,
       isBeingDismissed || navigationController?.isBeingDismissed == true {
      dismissHapticSent = true
      UIImpactFeedbackGenerator(style: .medium).impactOccurred()
    }
  }

  override func viewWillAppear(_ animated: Bool) {
    super.viewWillAppear(animated)
    dismissHapticSent = false
  }

  @objc private func frictionlessSwitchChanged(_ sender: UISwitch) {
    FrictionlessSettings.enabled = sender.isOn
  }

  func numberOfSections(in tableView: UITableView) -> Int { return 6 }

  func tableView(_ tableView: UITableView, numberOfRowsInSection section: Int) -> Int {
    switch section {
    case 0: return themes.count + 2
    case 1: return qualities.count + 1
    case 2: return 2
    case 3: return 1
    case 4: return 1
    case 5: return account.loggedIn ? 2 : 1
    default: return 0
    }
  }

  func tableView(_ tableView: UITableView, titleForHeaderInSection section: Int) -> String? {
    switch section {
    case 0: return "外观"
    case 1: return "播放"
    case 2: return "播放列表"
    case 3: return "弹幕"
    case 4: return "侧躺模式"
    case 5: return "账号"
    default: return nil
    }
  }

  func tableView(_ tableView: UITableView, cellForRowAt indexPath: IndexPath) -> UITableViewCell {
    if indexPath.section == 0, indexPath.row == themes.count {
      let switchCell = tableView.dequeueReusableCell(withIdentifier: "switchCell")
        ?? UITableViewCell(style: .default, reuseIdentifier: "switchCell")
      switchCell.backgroundColor = NativeTheme.foreground.withAlphaComponent(0.04)
      switchCell.textLabel?.textColor = NativeTheme.foreground
      switchCell.textLabel?.text = "无摩擦模式"
      switchCell.selectionStyle = .none
      let toggle = UISwitch()
      toggle.isOn = FrictionlessSettings.enabled
      toggle.onTintColor = NativeTheme.navBlue
      toggle.addTarget(self, action: #selector(frictionlessSwitchChanged(_:)),
                       for: .valueChanged)
      switchCell.accessoryView = toggle
      return switchCell
    }
    if indexPath.section == 0, indexPath.row == themes.count + 1 {
      let speedCell = tableView.dequeueReusableCell(withIdentifier: "speedCell")
        ?? UITableViewCell(style: .value1, reuseIdentifier: "speedCell")
      speedCell.backgroundColor = NativeTheme.foreground.withAlphaComponent(0.04)
      speedCell.textLabel?.textColor = NativeTheme.foreground
      speedCell.textLabel?.text = "自动滚动速度"
      speedCell.detailTextLabel?.textColor = NativeTheme.secondary
      speedCell.detailTextLabel?.text = String(
        format: "%.1f×", FrictionlessSettings.speedMultiplier)
      speedCell.accessoryType = .disclosureIndicator
      speedCell.tintColor = NativeTheme.accent
      speedCell.selectionStyle = .default
      return speedCell
    }
    if indexPath.section == 4, indexPath.row == 0 {
      let switchCell = tableView.dequeueReusableCell(withIdentifier: "sideLyingSwitchCell")
        ?? UITableViewCell(style: .subtitle, reuseIdentifier: "sideLyingSwitchCell")
      switchCell.backgroundColor = NativeTheme.foreground.withAlphaComponent(0.04)
      switchCell.textLabel?.textColor = NativeTheme.foreground
      switchCell.detailTextLabel?.textColor = NativeTheme.secondary
      switchCell.textLabel?.text = "反转横竖屏判定"
      switchCell.detailTextLabel?.text = "横屏手机按竖屏显示，竖屏手机按横屏显示"
      switchCell.selectionStyle = .none
      let toggle = UISwitch()
      toggle.isOn = SideLyingMode.enabled
      toggle.onTintColor = NativeTheme.navBlue
      toggle.addTarget(self, action: #selector(sideLyingSwitchChanged(_:)),
                       for: .valueChanged)
      switchCell.accessoryView = toggle
      return switchCell
    }
    if indexPath.section == 2, indexPath.row == 1 {
      let switchCell = tableView.dequeueReusableCell(withIdentifier: "previewSwitchCell")
        ?? UITableViewCell(style: .subtitle, reuseIdentifier: "previewSwitchCell")
      switchCell.backgroundColor = NativeTheme.foreground.withAlphaComponent(0.04)
      switchCell.textLabel?.textColor = NativeTheme.foreground
      switchCell.detailTextLabel?.textColor = NativeTheme.secondary
      switchCell.textLabel?.text = "自动播放预览"
      switchCell.detailTextLabel?.text = "单列信息流自动播放"
      switchCell.selectionStyle = .none
      let toggle = UISwitch()
      toggle.isOn = FeedPreviewSettings.enabled
      toggle.onTintColor = NativeTheme.navBlue
      toggle.addTarget(self, action: #selector(previewSwitchChanged(_:)),
                       for: .valueChanged)
      switchCell.accessoryView = toggle
      return switchCell
    }
    let needsDetail = (indexPath.section == 1 && indexPath.row == qualities.count)
      || (indexPath.section == 2 && indexPath.row == 0)
      || (indexPath.section == 3 && indexPath.row == 0)
    let cell: UITableViewCell
    if needsDetail {
      cell = tableView.dequeueReusableCell(withIdentifier: "detailCell")
        ?? UITableViewCell(style: .value1, reuseIdentifier: "detailCell")
    } else {
      cell = tableView.dequeueReusableCell(withIdentifier: "cell", for: indexPath)
    }
    cell.backgroundColor = NativeTheme.foreground.withAlphaComponent(0.04)
    cell.textLabel?.textColor = NativeTheme.foreground
    cell.textLabel?.text = nil
    cell.detailTextLabel?.text = nil
    cell.detailTextLabel?.textColor = NativeTheme.secondary
    cell.accessoryType = .none
    cell.accessoryView = nil
    cell.selectionStyle = .default
    switch indexPath.section {
    case 0:
      let theme = themes[indexPath.row]
      cell.textLabel?.text = theme.title
      cell.accessoryType = ThemeManager.shared.theme == theme ? .checkmark : .none
      cell.tintColor = NativeTheme.accent
    case 1:
      if indexPath.row < qualities.count {
        let quality = qualities[indexPath.row]
        cell.textLabel?.text = quality.0
        cell.accessoryType = ThemeManager.shared.quality == quality.1 ? .checkmark : .none
        cell.tintColor = NativeTheme.accent
      } else {
        cell.textLabel?.text = "循环模式"
        cell.detailTextLabel?.text = PlaybackLoopMode.stored.title
        cell.accessoryType = .disclosureIndicator
        cell.tintColor = NativeTheme.accent
      }
    case 2:
      cell.textLabel?.text = "首页布局"
      cell.detailTextLabel?.text = HomeFeedLayout.isGrid
        ? feedLayouts[1] : feedLayouts[0]
      cell.accessoryType = .disclosureIndicator
      cell.tintColor = NativeTheme.accent
    case 3:
      cell.textLabel?.text = "弹幕设置"
      cell.detailTextLabel?.text = "显示 · 字号 · 速度 · 区域"
      cell.accessoryType = .disclosureIndicator
      cell.tintColor = NativeTheme.accent
    case 5:
      if account.loggedIn {
        if indexPath.row == 0 {
          cell.textLabel?.text = account.name.isEmpty ? "已登录" : account.name
        } else {
          cell.textLabel?.text = "退出登录"
          cell.textLabel?.textColor = NativeTheme.accent
        }
      } else {
        cell.textLabel?.text = "扫码登录"
        cell.textLabel?.textColor = NativeTheme.accent
      }
    default:
      break
    }
    return cell
  }

  func tableView(_ tableView: UITableView, didSelectRowAt indexPath: IndexPath) {
    tableView.deselectRow(at: indexPath, animated: true)
    switch indexPath.section {
    case 0:
      if indexPath.row < themes.count {
        ThemeManager.shared.theme = themes[indexPath.row]
        table.reloadData()
      } else if indexPath.row == themes.count + 1 {
        showFrictionlessSpeed()
      }
    case 1:
      if indexPath.row < qualities.count {
        let quality = qualities[indexPath.row]
        ThemeManager.shared.quality = quality.1
        UserDefaults.standard.set(quality.0, forKey: "o11a1.defaultQuality")
        table.reloadData()
      } else {
        showLoopSettings()
      }
    case 2:
      if indexPath.row == 0 {
        showLayoutSettings()
      }
    case 3:
      showDanmakuSettings()
    case 5:
      if account.loggedIn && indexPath.row == 1 {
        BiliAPI.shared.logout()
        account = AccountInfo()
        table.reloadData()
      } else if !account.loggedIn {
        showLogin()
      }
    default:
      break
    }
  }

  @objc private func previewSwitchChanged(_ sender: UISwitch) {
    FeedPreviewSettings.enabled = sender.isOn
  }

  @objc private func sideLyingSwitchChanged(_ sender: UISwitch) {
    SideLyingMode.enabled = sender.isOn
  }

  private func showLoopSettings() {
    let sheet = SettingsSheetViewController(
      title: "循环模式",
      rows: [
        .gridChoices(
          label: "循环模式",
          options: PlaybackSettings.loopOptions,
          selected: PlaybackLoopMode.stored.title,
          columns: 3) { [weak self] value in
            PlaybackLoopMode.from(title: value).store()
            self?.table.reloadData()
          },
      ])
    present(sheet, animated: false)
  }

  private func showLayoutSettings() {
    let sheet = SettingsSheetViewController(
      title: "播放列表",
      rows: [
        .gridChoices(
          label: "首页布局",
          options: feedLayouts,
          selected: HomeFeedLayout.isGrid ? feedLayouts[1] : feedLayouts[0],
          columns: 2) { [weak self] value in
            HomeFeedLayout.isGrid = value == "双列瀑布"
            NotificationCenter.default.post(name: HomeFeedLayout.changed, object: nil)
            self?.table.reloadData()
          },
      ])
    present(sheet, animated: false)
  }

  private func showDanmakuSettings() {
    let defaults = UserDefaults.standard
    let rows: [SettingsSheetRow] = [
      .toggle(label: "弹幕显示", detail: nil,
              isOn: storedBool("danmaku_enabled", true)) { value in
        defaults.set(value, forKey: "danmaku_enabled")
      },
      .slider(label: "不透明度", min: 0, max: 100,
              value: storedFloat("danmaku_opacity", 88),
              unit: "%", step: 1, format: nil) { value in
        defaults.set(value, forKey: "danmaku_opacity")
      },
      .slider(label: "字号", min: 50, max: 150,
              value: storedFloat("danmaku_size", 100),
              unit: "%", step: 1, format: nil) { value in
        defaults.set(value, forKey: "danmaku_size")
      },
      .slider(label: "速度", min: 50, max: 200,
              value: storedFloat("danmaku_speed", 100),
              unit: "", step: 1,
              format: { String(format: "%.1f×", Double($0) / 100.0) }) { value in
        defaults.set(value, forKey: "danmaku_speed")
      },
      .slider(label: "显示区域", min: DanmakuSettings.areaMinimum,
              max: DanmakuSettings.areaMaximum,
              value: DanmakuSettings.areaPercent(),
              unit: "%", step: DanmakuSettings.areaStep,
              format: nil) { value in
        DanmakuSettings.setAreaPercent(value)
      },
      .toggle(label: "分布密度", detail: nil,
              isOn: storedBool("danmaku_density", true)) { value in
        defaults.set(value, forKey: "danmaku_density")
      },
    ]
    present(SettingsSheetViewController(title: "弹幕", rows: rows), animated: false)
  }

  private func storedFloat(_ key: String, _ fallback: Float) -> Float {
    let defaults = UserDefaults.standard
    if defaults.object(forKey: key) == nil { return fallback }
    return defaults.float(forKey: key)
  }

  private func storedBool(_ key: String, _ fallback: Bool) -> Bool {
    let defaults = UserDefaults.standard
    if defaults.object(forKey: key) == nil { return fallback }
    return defaults.bool(forKey: key)
  }

  private func showLogin() {
    let login = LoginViewController()
    login.modalPresentationStyle = .formSheet
    login.onLogin = { [weak self] in
      self?.loadAccount()
    }
    present(login, animated: true)
  }

  private func showFrictionlessSpeed() {
    let sheet = SettingsSheetViewController(
      title: "自动滚动速度",
      rows: [
        .value(label: "1× 基准", value: "150 点/秒"),
        .slider(
          label: "速度",
          min: Float(FrictionlessSettings.speedMin),
          max: Float(FrictionlessSettings.speedMax),
          value: Float(FrictionlessSettings.speedMultiplier),
          unit: "×",
          step: 0.1,
          format: { String(format: "%.1f×", $0) }) { value in
          FrictionlessSettings.speedMultiplier = CGFloat(value)
        },
      ])
    present(sheet, animated: false)
  }

  private func loadAccount() {
    BiliAPI.shared.account { [weak self] info in
      self?.account = info
      self?.table.reloadData()
    }
  }
}
