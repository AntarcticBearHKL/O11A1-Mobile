import UIKit

/// The soft uploader-card surface. When a follower count is known the fill is
/// a low-saturation gradient from near-neutral to warm, ranked by audience
/// size; otherwise the original accent/warm glow treatment is kept.
final class ProfileHeroBackground: UIView {
  var follower: Int64? {
    didSet {
      if follower != oldValue { setNeedsDisplay() }
    }
  }

  /// The uploader card and the account card in the settings page are flat
  /// surfaces without an outline; profiles keep the hairline.
  var showsBorder = true {
    didSet {
      layer.borderWidth = showsBorder ? 0.5 : 0
      layer.borderColor = (showsBorder ? NativeTheme.hairline : .clear).cgColor
      setNeedsDisplay()
    }
  }

  override init(frame: CGRect) {
    super.init(frame: frame)
    backgroundColor = .clear
    isOpaque = false
    clipsToBounds = true
    layer.cornerRadius = NativeTheme.cornerRadius
    layer.cornerCurve = .continuous
    layer.borderWidth = 0.5
    layer.borderColor = NativeTheme.hairline.cgColor
  }

  required init?(coder: NSCoder) {
    fatalError("init(coder:) has not been implemented")
  }

  override func traitCollectionDidChange(_ previousTraitCollection: UITraitCollection?) {
    super.traitCollectionDidChange(previousTraitCollection)
    layer.borderColor = (showsBorder ? NativeTheme.hairline : .clear).cgColor
    setNeedsDisplay()
  }

  override func draw(_ rect: CGRect) {
    guard let context = UIGraphicsGetCurrentContext() else { return }
    let path = UIBezierPath(roundedRect: bounds, cornerRadius: NativeTheme.cornerRadius)
    context.saveGState()
    path.addClip()

    let dark = traitCollection.userInterfaceStyle == .dark
    let span = max(bounds.width, bounds.height)
    if let follower = follower {
      let colors = OwnerTierPalette.colors(for: follower, dark: dark)
      let cfColors = [colors.start.cgColor, colors.end.cgColor] as CFArray
      if let gradient = CGGradient(colorsSpace: CGColorSpaceCreateDeviceRGB(),
                                   colors: cfColors, locations: [0, 1]) {
        context.drawLinearGradient(
          gradient,
          start: CGPoint(x: bounds.minX, y: bounds.minY),
          end: CGPoint(x: bounds.maxX, y: bounds.maxY),
          options: [])
      }
      drawGlow(context,
               center: CGPoint(x: bounds.width * 0.10, y: -bounds.height * 0.18),
               radius: span * 0.82,
               color: colors.accent.withAlphaComponent(dark ? 0.24 : 0.15))
      drawGlow(context,
               center: CGPoint(x: bounds.width * 0.92, y: bounds.height * 1.08),
               radius: span * 0.58,
               color: colors.accent.withAlphaComponent(dark ? 0.14 : 0.10))
    } else {
      NativeTheme.surface.setFill()
      path.fill()
      drawGlow(context,
               center: CGPoint(x: bounds.width * 0.08, y: -bounds.height * 0.35),
               radius: span * 0.8,
               color: NativeTheme.accent.withAlphaComponent(0.16))
      drawGlow(context,
               center: CGPoint(x: bounds.width * 1.02, y: bounds.height * 1.15),
               radius: span * 0.65,
               color: NativeTheme.warmOrange.withAlphaComponent(0.12))
    }
    context.restoreGState()
    if showsBorder {
      NativeTheme.hairline.setStroke()
      path.lineWidth = 0.5
      path.stroke()
    }
  }

  private func drawGlow(_ context: CGContext, center: CGPoint, radius: CGFloat,
                        color: UIColor) {
    let colors = [color.cgColor, color.withAlphaComponent(0).cgColor] as CFArray
    guard let gradient = CGGradient(colorsSpace: CGColorSpaceCreateDeviceRGB(),
                                    colors: colors, locations: [0, 1]) else { return }
    context.saveGState()
    context.drawRadialGradient(gradient, startCenter: center, startRadius: 0,
                               endCenter: center, endRadius: radius, options: [])
    context.restoreGState()
  }
}

/// The gradient ring around a profile avatar, following the same follower
/// palette as the card behind it.
final class ProfileAvatarRing: UIView {
  private let gradient = CAGradientLayer()

  var follower: Int64? {
    didSet {
      if follower != oldValue { refreshColors() }
    }
  }

  override init(frame: CGRect) {
    super.init(frame: frame)
    backgroundColor = .clear
    clipsToBounds = true
    gradient.startPoint = CGPoint(x: 0, y: 0)
    gradient.endPoint = CGPoint(x: 1, y: 1)
    layer.addSublayer(gradient)
    refreshColors()
  }

  required init?(coder: NSCoder) {
    fatalError("init(coder:) has not been implemented")
  }

  override func layoutSubviews() {
    super.layoutSubviews()
    CATransaction.begin()
    CATransaction.setDisableActions(true)
    gradient.frame = bounds
    layer.cornerRadius = bounds.width / 2
    CATransaction.commit()
  }

  override func traitCollectionDidChange(_ previousTraitCollection: UITraitCollection?) {
    super.traitCollectionDidChange(previousTraitCollection)
    refreshColors()
  }

  private func refreshColors() {
    if let follower = follower {
      let dark = traitCollection.userInterfaceStyle == .dark
      let colors = OwnerTierPalette.colors(for: follower, dark: dark)
      gradient.colors = [colors.accent.cgColor, colors.end.cgColor]
    } else {
      gradient.colors = [NativeTheme.accent.cgColor,
                         NativeTheme.warmOrange.cgColor]
    }
  }
}
