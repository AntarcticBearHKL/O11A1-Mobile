import Foundation
import CoreGraphics

enum PlaybackLoopMode: String, CaseIterable {
  case off
  case single
  case list

  var title: String {
    switch self {
    case .off: return "不循环"
    case .single: return "单个循环"
    case .list: return "列表循环"
    }
  }

  static var stored: PlaybackLoopMode {
    let raw = UserDefaults.standard.string(forKey: "o11a1.loopMode") ?? ""
    return PlaybackLoopMode(rawValue: raw) ?? .off
  }

  func store() {
    UserDefaults.standard.set(rawValue, forKey: "o11a1.loopMode")
  }

  static func from(title: String) -> PlaybackLoopMode {
    return allCases.first(where: { $0.title == title }) ?? .off
  }
}

enum PlaybackSettings {
  static let qualityOptions = [
    "最高", "4K", "1080P60", "1080P+", "1080P", "720P60", "720P", "480P", "360P",
  ]

  static func qualityName(_ qn: Int) -> String {
    switch qn {
    case 120: return "4K"
    case 116: return "1080P60"
    case 112: return "1080P+"
    case 80: return "1080P"
    case 74: return "720P60"
    case 64: return "720P"
    case 32: return "480P"
    case 16: return "360P"
    default: return "1080P"
    }
  }

  static func qualityValue(_ name: String) -> Int {
    switch name {
    case "4K": return 120
    case "1080P60": return 116
    case "1080P+": return 112
    case "1080P": return 80
    case "720P60": return 74
    case "720P": return 64
    case "480P": return 32
    case "360P": return 16
    default: return ThemeManager.shared.quality
    }
  }

  static func defaultQualityName() -> String {
    if let saved = UserDefaults.standard.string(forKey: "o11a1.defaultQuality"),
       !saved.isEmpty {
      return saved
    }
    return qualityName(ThemeManager.shared.quality)
  }

  static let loopOptions = PlaybackLoopMode.allCases.map { $0.title }
}

/// Global switch for the autoplaying preview inside the single-column feed.
/// Kept outside the player so the setting applies before any player exists.
enum FeedPreviewSettings {
  static let changed = Notification.Name("o11a1.feedPreview.changed")
  private static let key = "o11a1.feed.previewEnabled"

  static var enabled: Bool {
    get {
      if UserDefaults.standard.object(forKey: key) == nil { return true }
      return UserDefaults.standard.bool(forKey: key)
    }
    set {
      UserDefaults.standard.set(newValue, forKey: key)
      NotificationCenter.default.post(name: changed, object: nil)
    }
  }
}

/// Inverts the player's automatic landscape/portrait decision so a phone held
/// sideways but viewed in portrait stays portrait, and a phone held upright but
/// viewed sideways turns landscape.
enum SideLyingMode {
  static let changed = Notification.Name("o11a1.sideLying.changed")
  private static let key = "o11a1.sideLying"

  static var enabled: Bool {
    get { UserDefaults.standard.bool(forKey: key) }
    set {
      UserDefaults.standard.set(newValue, forKey: key)
      NotificationCenter.default.post(name: changed, object: nil)
    }
  }
}

/// Optional constant-speed cruise after a fast upward feed flick.
enum FrictionlessSettings {
  static let changed = Notification.Name("o11a1.frictionless.changed")
  private static let key = "o11a1.frictionlessFeed"
  private static let speedKey = "o11a1.frictionlessSpeed"
  /// The original 300 pt/s speed is now the 2x point, so 1x is 150 pt/s.
  static let baseCruiseSpeed: CGFloat = 150
  static let triggerVelocity: CGFloat = 900
  static let speedMin: CGFloat = 0.5
  static let speedMax: CGFloat = 3.0

  static var speedMultiplier: CGFloat {
    get {
      guard UserDefaults.standard.object(forKey: speedKey) != nil else { return 1 }
      let stored = CGFloat(UserDefaults.standard.double(forKey: speedKey))
      return min(speedMax, max(speedMin, stored))
    }
    set {
      let clamped = min(speedMax, max(speedMin, newValue))
      UserDefaults.standard.set(Double(clamped), forKey: speedKey)
      NotificationCenter.default.post(name: changed, object: nil)
    }
  }

  static var cruiseSpeed: CGFloat {
    return baseCruiseSpeed * speedMultiplier
  }

  static var enabled: Bool {
    get {
      if UserDefaults.standard.object(forKey: key) == nil { return false }
      return UserDefaults.standard.bool(forKey: key)
    }
    set {
      UserDefaults.standard.set(newValue, forKey: key)
      NotificationCenter.default.post(name: changed, object: nil)
    }
  }
}
