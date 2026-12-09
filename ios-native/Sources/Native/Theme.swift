import UIKit

enum NativeTheme {
  static var background: UIColor {
    UIColor { trait in trait.userInterfaceStyle == .dark ? .black : .white }
  }

  static var surface: UIColor {
    UIColor { trait in
      trait.userInterfaceStyle == .dark
        ? UIColor(white: 0.07, alpha: 1)
        : UIColor(white: 0.95, alpha: 1)
    }
  }

  static var feedBackground: UIColor {
    UIColor { trait in
      trait.userInterfaceStyle == .dark
        ? .black
        : UIColor(white: 0.925, alpha: 1)
    }
  }

  static var feedCard: UIColor {
    UIColor { trait in
      trait.userInterfaceStyle == .dark
        ? UIColor(white: 0.10, alpha: 1)
        : .white
    }
  }

  static var foreground: UIColor {
    UIColor { trait in trait.userInterfaceStyle == .dark ? .white : .black }
  }

  static var secondary: UIColor {
    UIColor { trait in
      trait.userInterfaceStyle == .dark
        ? UIColor(red: 0.651, green: 0.651, blue: 0.671, alpha: 1)
        : UIColor(red: 0.431, green: 0.431, blue: 0.451, alpha: 1)
    }
  }

  static var tertiary: UIColor {
    UIColor { trait in
      trait.userInterfaceStyle == .dark
        ? UIColor(red: 0.424, green: 0.424, blue: 0.447, alpha: 1)
        : UIColor(red: 0.631, green: 0.631, blue: 0.651, alpha: 1)
    }
  }

  static var hairline: UIColor {
    UIColor { trait in
      trait.userInterfaceStyle == .dark
        ? UIColor(white: 1, alpha: 0.12)
        : UIColor(white: 0, alpha: 0.08)
    }
  }

  /// Comment rows sit close together; their divider needs a little more
  /// contrast than the hairline used by chrome and cards.
  static var commentSeparator: UIColor {
    UIColor { trait in
      trait.userInterfaceStyle == .dark
        ? UIColor(white: 1, alpha: 0.24)
        : UIColor(white: 0, alpha: 0.17)
    }
  }

  static var glass: UIColor {
    UIColor { trait in
      trait.userInterfaceStyle == .dark
        ? UIColor(white: 0.08, alpha: 0.72)
        : UIColor(white: 1, alpha: 0.72)
    }
  }

  static let accent = UIColor(red: 1.0, green: 0.36, blue: 0.46, alpha: 1)

  static var navBlue: UIColor {
    UIColor { trait in
      trait.userInterfaceStyle == .dark
        ? UIColor(red: 84.0 / 255.0, green: 167.0 / 255.0, blue: 1.0, alpha: 1)
        : UIColor(red: 0.0, green: 95.0 / 255.0, blue: 184.0 / 255.0, alpha: 1)
    }
  }

  /// High-contrast palette for the bottom toolbar labels and icons.
  static var tabActive: UIColor {
    UIColor { trait in
      trait.userInterfaceStyle == .dark
        ? UIColor(red: 112.0 / 255.0, green: 193.0 / 255.0, blue: 1.0, alpha: 1)
        : UIColor(red: 0.0, green: 82.0 / 255.0, blue: 168.0 / 255.0, alpha: 1)
    }
  }

  static var tabInactive: UIColor {
    UIColor { trait in
      trait.userInterfaceStyle == .dark
        ? UIColor(white: 0.86, alpha: 1)
        : UIColor(white: 0.24, alpha: 1)
    }
  }

  static var navSoft: UIColor {
    UIColor { trait in
      trait.userInterfaceStyle == .dark
        ? UIColor(red: 18.0 / 255.0, green: 37.0 / 255.0, blue: 63.0 / 255.0, alpha: 1)
        : UIColor(red: 220.0 / 255.0, green: 238.0 / 255.0, blue: 1.0, alpha: 1)
    }
  }

  static var navPill: UIColor {
    UIColor(red: 47.0 / 255.0, green: 124.0 / 255.0, blue: 246.0 / 255.0, alpha: 0.10)
  }
  static var sheetGlass: UIColor {
    UIColor { trait in
      trait.userInterfaceStyle == .dark
        ? UIColor(red: 8.0 / 255.0, green: 8.0 / 255.0, blue: 10.0 / 255.0, alpha: 0.94)
        : UIColor(white: 1.0, alpha: 0.84)
    }
  }

  static var barGlass: UIColor {
    UIColor { trait in
      trait.userInterfaceStyle == .dark
        ? UIColor(white: 0, alpha: 0.88)
        : UIColor(white: 1.0, alpha: 0.72)
    }
  }

  static var glassWhite: UIColor {
    UIColor { trait in
      trait.userInterfaceStyle == .dark
        ? UIColor(white: 0, alpha: 0.58)
        : UIColor(white: 1, alpha: 0.34)
    }
  }

  /// Flat frosted tint used by the search field; on a white page a white glass
  /// disappears, so light mode uses a faint smoke tint instead.
  static var inputGlass: UIColor {
    UIColor { trait in
      trait.userInterfaceStyle == .dark
        ? UIColor(white: 1, alpha: 0.08)
        : UIColor(white: 0, alpha: 0.055)
    }
  }

  static var barBorder: UIColor {
    UIColor { trait in
      trait.userInterfaceStyle == .dark
        ? UIColor(white: 1.0, alpha: 0.10)
        : UIColor(white: 1.0, alpha: 0.80)
    }
  }

  static var searchHeadTop: UIColor {
    UIColor { trait in
      trait.userInterfaceStyle == .dark
        ? UIColor(white: 0, alpha: 0.94)
        : UIColor(white: 1, alpha: 0.94)
    }
  }

  static var searchHeadBottom: UIColor {
    UIColor { trait in
      trait.userInterfaceStyle == .dark
        ? UIColor(white: 0, alpha: 0.78)
        : UIColor(white: 1, alpha: 0.78)
    }
  }

  static var sidebarTop: UIColor {
    UIColor { trait in
      trait.userInterfaceStyle == .dark
        ? UIColor(red: 18.0 / 255.0, green: 23.0 / 255.0, blue: 32.0 / 255.0, alpha: 0.74)
        : UIColor(red: 250.0 / 255.0, green: 250.0 / 255.0, blue: 252.0 / 255.0, alpha: 0.74)
    }
  }

  static var sidebarBottom: UIColor {
    UIColor { trait in
      trait.userInterfaceStyle == .dark
        ? UIColor(red: 10.0 / 255.0, green: 13.0 / 255.0, blue: 19.0 / 255.0, alpha: 0.88)
        : UIColor(red: 244.0 / 255.0, green: 245.0 / 255.0, blue: 249.0 / 255.0, alpha: 0.88)
    }
  }

  static var homeRowTop: UIColor {
    UIColor { trait in
      trait.userInterfaceStyle == .dark
        ? UIColor(red: 28.0 / 255.0, green: 30.0 / 255.0, blue: 37.0 / 255.0, alpha: 0.86)
        : UIColor(white: 1.0, alpha: 0.80)
    }
  }

  static var homeRowBottom: UIColor {
    UIColor { trait in
      trait.userInterfaceStyle == .dark
        ? UIColor(red: 17.0 / 255.0, green: 18.0 / 255.0, blue: 23.0 / 255.0, alpha: 0.76)
        : UIColor(white: 1.0, alpha: 0.58)
    }
  }

  static var homeRowLine: UIColor {
    UIColor { trait in
      trait.userInterfaceStyle == .dark
        ? UIColor(white: 1.0, alpha: 0.07)
        : UIColor(white: 1.0, alpha: 0.46)
    }
  }

  static let pipRose = UIColor(red: 1.0, green: 0.85, blue: 0.87, alpha: 1)
  static let likeBlue = UIColor(red: 0.30, green: 0.60, blue: 1.0, alpha: 1)
  static let warmOrange = UIColor(red: 1.0, green: 0.62, blue: 0.26, alpha: 1)
  static let hotPink = UIColor(red: 1.0, green: 0.36, blue: 0.54, alpha: 1)

  /// Soft macaron action colours for the video detail toolbar. Each hue keeps
  /// Bilibili's meaning (pink like, gold coin, warm star, blue share) while
  /// staying light enough to sit on both themes.
  static let likePastel = UIColor(red: 0.976, green: 0.624, blue: 0.718, alpha: 1)
  static let likePastelActive = UIColor(red: 0.929, green: 0.388, blue: 0.553, alpha: 1)
  static let coinPastel = UIColor(red: 0.980, green: 0.804, blue: 0.447, alpha: 1)
  static let coinPastelActive = UIColor(red: 0.902, green: 0.647, blue: 0.235, alpha: 1)
  static let favoritePastel = UIColor(red: 0.980, green: 0.678, blue: 0.502, alpha: 1)
  static let favoritePastelActive = UIColor(red: 0.910, green: 0.498, blue: 0.310, alpha: 1)
  static let sharePastel = UIColor(red: 0.545, green: 0.804, blue: 0.925, alpha: 1)
  static let sharePastelActive = UIColor(red: 0.302, green: 0.667, blue: 0.859, alpha: 1)

  static let cardRadius: CGFloat = 18
  /// The one radius used by rectangular surfaces across the app.
  static let cornerRadius: CGFloat = 18
  static let videoCornerRadius: CGFloat = 6
  static let toolbarInset: CGFloat = 12
  static let avatarSize: CGFloat = 50

  static func playCountColor(_ count: Int64) -> UIColor {
    UIColor { trait in
      let dark = trait.userInterfaceStyle == .dark
      if count >= 10_000_000 {
        return dark
          ? UIColor(red: 1.0, green: 133.0 / 255.0, blue: 120.0 / 255.0, alpha: 1)
          : UIColor(red: 211.0 / 255.0, green: 69.0 / 255.0, blue: 61.0 / 255.0, alpha: 1)
      }
      if count >= 1_000_000 {
        return dark
          ? UIColor(red: 1.0, green: 179.0 / 255.0, blue: 92.0 / 255.0, alpha: 1)
          : UIColor(red: 199.0 / 255.0, green: 119.0 / 255.0, blue: 0.0, alpha: 1)
      }
      if count >= 100_000 {
        return dark
          ? UIColor(red: 127.0 / 255.0, green: 182.0 / 255.0, blue: 1.0, alpha: 1)
          : UIColor(red: 47.0 / 255.0, green: 124.0 / 255.0, blue: 246.0 / 255.0, alpha: 1)
      }
      if count >= 10_000 {
        return dark
          ? UIColor(red: 106.0 / 255.0, green: 211.0 / 255.0, blue: 162.0 / 255.0, alpha: 1)
          : UIColor(red: 47.0 / 255.0, green: 138.0 / 255.0, blue: 90.0 / 255.0, alpha: 1)
      }
      return dark
        ? UIColor(red: 0.651, green: 0.651, blue: 0.671, alpha: 1)
        : UIColor(red: 0.431, green: 0.431, blue: 0.451, alpha: 1)
    }
  }

  static func freshness(_ raw: Int64) -> String {
    guard raw > 0 else { return "" }
    let seconds = raw > 100_000_000_000 ? raw / 1000 : raw
    let age = max(0, Int64(Date().timeIntervalSince1970) - seconds)
    let hour: Int64 = 3600
    let day: Int64 = 86400
    if age < hour { return "刚刚" }
    if age < day { return "\(age / hour)小时前" }
    if age < day * 7 { return "\(age / day)天前" }
    if age < day * 30 { return "\(age / (7 * day))周前" }
    if age < day * 90 { return "\(age / (30 * day))个月前" }
    if age < day * 365 { return "\(age / (90 * day))季度前" }
    return "\(age / (365 * day))年前"
  }

  /// Compact comment timestamp: minutes/hours/days/months only (m/h/d/m),
  /// no Chinese unit words. Kept separate from the feed's descriptive time.
  static func commentTime(_ raw: Int64) -> String {
    guard raw > 0 else { return "" }
    let seconds = raw > 100_000_000_000 ? raw / 1000 : raw
    let age = max(0, Int64(Date().timeIntervalSince1970) - seconds)
    if age < 3600 { return "\(max(1, age / 60))m" }
    if age < 86_400 { return "\(age / 3600)h" }
    if age < 86_400 * 30 { return "\(age / 86_400)d" }
    return "\(max(1, age / (86_400 * 30)))m"
  }

  static func timeAgo(_ raw: Int64) -> String {
    guard raw > 0 else { return "" }
    let seconds = raw > 100_000_000_000 ? raw / 1000 : raw
    let delta = max(0, Int64(Date().timeIntervalSince1970) - seconds)
    if delta < 60 { return "刚刚" }
    if delta < 3600 { return "\(delta / 60) 分钟前" }
    if delta < 86400 { return "\(delta / 3600) 小时前" }
    if delta < 86400 * 30 { return "\(delta / 86400) 天前" }
    let date = Date(timeIntervalSince1970: TimeInterval(seconds))
    let formatter = DateFormatter()
    formatter.dateFormat = "yyyy-MM-dd"
    return formatter.string(from: date)
  }

  static func freshnessColor(_ raw: Int64) -> UIColor {
    guard raw > 0 else { return UIColor(red: 0.54, green: 0.56, blue: 0.61, alpha: 1) }
    let seconds = raw > 100_000_000_000 ? raw / 1000 : raw
    let age = max(0, Int64(Date().timeIntervalSince1970) - seconds)
    let day: Int64 = 86400
    if age < day { return UIColor(red: 0.85, green: 0.47, blue: 0.38, alpha: 1) }
    if age < day * 7 { return UIColor(red: 0.79, green: 0.60, blue: 0.31, alpha: 1) }
    if age < day * 30 { return UIColor(red: 0.31, green: 0.60, blue: 0.51, alpha: 1) }
    if age < day * 90 { return UIColor(red: 0.36, green: 0.52, blue: 0.78, alpha: 1) }
    if age < day * 365 { return UIColor(red: 0.54, green: 0.47, blue: 0.72, alpha: 1) }
    return UIColor(red: 0.54, green: 0.56, blue: 0.61, alpha: 1)
  }

  private static let alibabaPuHuiTiRegular = "AlibabaPuHuiTi_3_55_Regular"
  private static let alibabaPuHuiTiMedium = "AlibabaPuHuiTi_3_65_Medium"
  private static let alibabaPuHuiTiBold = "AlibabaPuHuiTi_3_85_Bold"

  /// The app uses Alibaba PuHuiTi 3.0 everywhere. Weighted interface text
  /// resolves to 55 Regular, 65 Medium, or 85 Bold.
  static func font(_ size: CGFloat, weight: UIFont.Weight = .regular) -> UIFont {
    let name: String
    if weight.rawValue >= UIFont.Weight.semibold.rawValue {
      name = alibabaPuHuiTiBold
    } else if weight.rawValue >= UIFont.Weight.medium.rawValue {
      name = alibabaPuHuiTiMedium
    } else {
      name = alibabaPuHuiTiRegular
    }
    return UIFont(name: name, size: size)
      ?? UIFont.systemFont(ofSize: size, weight: weight)
  }

  static func titleFont(_ size: CGFloat = 16) -> UIFont {
    font(size, weight: .semibold)
  }

  static func bodyFont(_ size: CGFloat = 14) -> UIFont {
    font(size, weight: .regular)
  }

  static func numberFont(_ size: CGFloat = 12, weight: UIFont.Weight = .regular) -> UIFont {
    font(size, weight: weight)
  }

  static func glassView(cornerRadius: CGFloat) -> UIVisualEffectView {
    let view = UIVisualEffectView(effect: UIBlurEffect(style: .systemUltraThinMaterial))
    view.layer.cornerRadius = cornerRadius
    view.layer.cornerCurve = .continuous
    view.clipsToBounds = true
    return view
  }
}
