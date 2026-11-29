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
    if followers >= 5_000_000 {
      return OwnerTierColors(
        start: color(0.976, 0.867, 0.820),
        end: color(0.957, 0.757, 0.643),
        accent: color(0.820, 0.480, 0.340))
    }
    if followers >= 1_000_000 {
      return OwnerTierColors(
        start: color(0.984, 0.894, 0.827),
        end: color(0.965, 0.796, 0.690),
        accent: color(0.850, 0.550, 0.370))
    }
    if followers >= 500_000 {
      return OwnerTierColors(
        start: color(0.984, 0.918, 0.878),
        end: color(0.961, 0.835, 0.776),
        accent: color(0.830, 0.600, 0.450))
    }
    if followers >= 100_000 {
      return OwnerTierColors(
        start: color(0.976, 0.933, 0.937),
        end: color(0.949, 0.867, 0.878),
        accent: color(0.780, 0.560, 0.600))
    }
    if followers >= 10_000 {
      return OwnerTierColors(
        start: color(0.918, 0.949, 0.980),
        end: color(0.847, 0.898, 0.957),
        accent: color(0.520, 0.640, 0.780))
    }
    if followers >= 1_000 {
      return OwnerTierColors(
        start: color(0.933, 0.961, 0.941),
        end: color(0.855, 0.925, 0.886),
        accent: color(0.550, 0.700, 0.620))
    }
    return OwnerTierColors(
      start: color(0.965, 0.969, 0.976),
      end: color(0.918, 0.929, 0.945),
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
