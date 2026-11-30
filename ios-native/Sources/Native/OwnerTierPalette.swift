import UIKit

/// Low-saturation gradients for uploader cards, ranked by follower count.
/// The lowest tier stays almost neutral; the top tiers move into warm apricot
/// and rose-gold, so the card itself signals the uploader's scale.
struct OwnerTierColors {
  let start: UIColor
  let end: UIColor
  let accent: UIColor
}

enum OwnerTierPalette {
  static func colors(for followers: Int64, dark: Bool) -> OwnerTierColors {
    let base = baseColors(for: max(0, followers))
    guard dark else { return base }
    return OwnerTierColors(
      start: blend(base.start, with: .black, amount: 0.80),
      end: blend(base.end, with: .black, amount: 0.86),
      accent: blend(base.accent, with: .black, amount: 0.30))
  }

  private static func baseColors(for followers: Int64) -> OwnerTierColors {
    if followers >= 30_000_000 {
      return OwnerTierColors(
        start: color(0.957, 0.816, 0.796),
        end: color(0.890, 0.608, 0.612),
        accent: color(0.675, 0.298, 0.357))
    }
    if followers >= 10_000_000 {
      return OwnerTierColors(
        start: color(0.973, 0.847, 0.863),
        end: color(0.929, 0.698, 0.753),
        accent: color(0.757, 0.404, 0.502))
    }
    if followers >= 5_000_000 {
      return OwnerTierColors(
        start: color(0.984, 0.878, 0.831),
        end: color(0.953, 0.718, 0.639),
        accent: color(0.824, 0.463, 0.361))
    }
    if followers >= 1_000_000 {
      return OwnerTierColors(
        start: color(0.984, 0.914, 0.827),
        end: color(0.961, 0.804, 0.635),
        accent: color(0.851, 0.604, 0.322))
    }
    if followers >= 100_000 {
      return OwnerTierColors(
        start: color(0.976, 0.929, 0.941),
        end: color(0.945, 0.847, 0.875),
        accent: color(0.769, 0.525, 0.592))
    }
    if followers >= 10_000 {
      return OwnerTierColors(
        start: color(0.914, 0.949, 0.984),
        end: color(0.835, 0.894, 0.957),
        accent: color(0.498, 0.624, 0.776))
    }
    if followers >= 1_000 {
      return OwnerTierColors(
        start: color(0.929, 0.961, 0.937),
        end: color(0.847, 0.925, 0.875),
        accent: color(0.525, 0.702, 0.604))
    }
    return OwnerTierColors(
      start: color(0.965, 0.969, 0.976),
      end: color(0.914, 0.929, 0.949),
      accent: color(0.640, 0.690, 0.750))
  }

  private static func color(_ red: CGFloat, _ green: CGFloat,
                            _ blue: CGFloat) -> UIColor {
    UIColor(red: red, green: green, blue: blue, alpha: 1)
  }

  private static func blend(_ from: UIColor, with to: UIColor,
                            amount: CGFloat) -> UIColor {
    var fr: CGFloat = 0, fg: CGFloat = 0, fb: CGFloat = 0, fa: CGFloat = 0
    var tr: CGFloat = 0, tg: CGFloat = 0, tb: CGFloat = 0, ta: CGFloat = 0
    from.getRed(&fr, green: &fg, blue: &fb, alpha: &fa)
    to.getRed(&tr, green: &tg, blue: &tb, alpha: &ta)
    let t = max(0, min(1, amount))
    return UIColor(red: fr + (tr - fr) * t,
                   green: fg + (tg - fg) * t,
                   blue: fb + (tb - fb) * t,
                   alpha: fa + (ta - fa) * t)
  }
}
