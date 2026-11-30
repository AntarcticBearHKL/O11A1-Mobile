import UIKit

final class SettingsViewController: UIViewController, UITableViewDataSource, UITableViewDelegate {
  var embedded = false
  private let table = UITableView(frame: .zero, style: .insetGrouped)
  private let closeButton = UIButton(type: .system)
  private var account = AccountInfo()
  private var dismissHapticSent = false
  private let themes = AppTheme.allCases
  private let qualities: [(String, Int)] = [("1080P", 80), ("720P", 64), ("480P", 32)]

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

  func numberOfSections(in tableView: UITableView) -> Int { return 4 }

  func tableView(_ tableView: UITableView, numberOfRowsInSection section: Int) -> Int {
    switch section {
    case 0: return themes.count + 2
    case 1: return qualities.count
    case 2: return account.loggedIn ? 2 : 1
    default: return 2
    }
  }

  func tableView(_ tableView: UITableView, titleForHeaderInSection section: Int) -> String? {
    switch section {
    case 0: return "外观"
    case 1: return "默认清晰度"
    case 2: return "账号"
    default: return "关于"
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
    let cell = tableView.dequeueReusableCell(withIdentifier: "cell", for: indexPath)
    cell.backgroundColor = NativeTheme.foreground.withAlphaComponent(0.04)
    cell.textLabel?.textColor = NativeTheme.foreground
    cell.detailTextLabel?.textColor = NativeTheme.secondary
    switch indexPath.section {
    case 0:
      let theme = themes[indexPath.row]
      cell.textLabel?.text = theme.title
      cell.accessoryType = ThemeManager.shared.theme == theme ? .checkmark : .none
      cell.tintColor = NativeTheme.accent
    case 1:
      let quality = qualities[indexPath.row]
      cell.textLabel?.text = quality.0
      cell.accessoryType = ThemeManager.shared.quality == quality.1 ? .checkmark : .none
      cell.tintColor = NativeTheme.accent
    case 2:
      if account.loggedIn {
        if indexPath.row == 0 {
          cell.textLabel?.text = account.name.isEmpty ? "已登录" : account.name
          cell.accessoryType = .none
        } else {
          cell.textLabel?.text = "退出登录"
          cell.textLabel?.textColor = NativeTheme.accent
          cell.accessoryType = .none
        }
      } else {
        cell.textLabel?.text = "扫码登录"
        cell.textLabel?.textColor = NativeTheme.accent
        cell.accessoryType = .none
      }
    default:
      if indexPath.row == 0 {
        cell.textLabel?.text = "O11A1 0.5.0 (108)"
      } else {
        cell.textLabel?.text = "纯原生 · 无 WebView"
      }
      cell.accessoryType = .none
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
      ThemeManager.shared.quality = qualities[indexPath.row].1
      table.reloadData()
    case 2:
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
