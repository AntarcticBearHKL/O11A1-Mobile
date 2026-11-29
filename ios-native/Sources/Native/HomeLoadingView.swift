import UIKit

/// Flat, minimal line-drawing splash shown until the first home feed page is
/// ready. The Bilibili television outline draws itself in pink, then the solid
/// blue play glyph pops in as one piece.
final class HomeLoadingView: UIView {
  private let bodyLayer = CAShapeLayer()
  private let antennaLayer = CAShapeLayer()
  private let playLayer = CAShapeLayer()

  private var started = false
  private var pendingStart = false
  private var finishing = false
  private var lastLayoutSize: CGSize = .zero

  override init(frame: CGRect) {
    super.init(frame: frame)
    backgroundColor = NativeTheme.background
    isUserInteractionEnabled = true

    for layer in [bodyLayer, antennaLayer, playLayer] {
      layer.fillColor = UIColor.clear.cgColor
      layer.lineCap = .round
      layer.lineJoin = .round
      layer.strokeEnd = 0
      self.layer.addSublayer(layer)
    }
    bodyLayer.strokeColor = NativeTheme.accent.cgColor
    bodyLayer.lineWidth = 6
    antennaLayer.strokeColor = NativeTheme.accent.cgColor
    antennaLayer.lineWidth = 6
    playLayer.fillColor = UIColor(red: 0, green: 0.682, blue: 0.937, alpha: 1).cgColor
    playLayer.lineWidth = 0
    playLayer.opacity = 0
  }

  required init?(coder: NSCoder) {
    fatalError("init(coder:) has not been implemented")
  }

  func start() {
    guard !started, !finishing else { return }
    started = true
    if bounds.width < 2 || bounds.height < 2 {
      pendingStart = true
      return
    }
    beginAnimations()
  }

  func finish(completion: @escaping () -> Void) {
    guard !finishing else { return }
    finishing = true
    pendingStart = false
    UIView.animate(
      withDuration: 0.26,
      delay: 0,
      options: [.curveEaseInOut, .beginFromCurrentState]) {
        self.alpha = 0
        self.transform = CGAffineTransform(scaleX: 0.985, y: 0.985)
      } completion: { _ in
        completion()
      }
  }

  override func layoutSubviews() {
    super.layoutSubviews()
    let size = bounds.size
    guard size.width > 2, size.height > 2 else { return }
    if size != lastLayoutSize {
      lastLayoutSize = size
      buildPaths()
      if pendingStart {
        pendingStart = false
        beginAnimations()
      }
    }
  }

  override func traitCollectionDidChange(_ previousTraitCollection: UITraitCollection?) {
    super.traitCollectionDidChange(previousTraitCollection)
    backgroundColor = NativeTheme.background
    bodyLayer.strokeColor = NativeTheme.accent.cgColor
    antennaLayer.strokeColor = NativeTheme.accent.cgColor
  }

  private func buildPaths() {
    let cx = bounds.midX
    let top = bounds.midY - 40
    let tv = CGRect(x: cx - 46, y: top + 18, width: 92, height: 60)
    let radius: CGFloat = 13

    bodyLayer.frame = bounds
    bodyLayer.path = UIBezierPath(roundedRect: tv, cornerRadius: radius).cgPath

    let antennas = UIBezierPath()
    antennas.move(to: CGPoint(x: cx - 8, y: tv.minY))
    antennas.addLine(to: CGPoint(x: cx - 25, y: top + 1))
    antennas.move(to: CGPoint(x: cx + 8, y: tv.minY))
    antennas.addLine(to: CGPoint(x: cx + 25, y: top + 1))
    antennaLayer.frame = bounds
    antennaLayer.path = antennas.cgPath

    let playRect = CGRect(
      x: cx - 8, y: tv.midY - 10, width: 19, height: 20)
    let play = UIBezierPath()
    play.move(to: CGPoint(x: 0, y: 0))
    play.addLine(to: CGPoint(x: 0, y: playRect.height))
    play.addLine(to: CGPoint(x: playRect.width, y: playRect.height / 2))
    play.close()
    playLayer.frame = playRect
    playLayer.path = play.cgPath
  }

  private func beginAnimations() {
    guard !finishing else { return }
    bodyLayer.strokeEnd = 1
    antennaLayer.strokeEnd = 1

    let body = CABasicAnimation(keyPath: "strokeEnd")
    body.fromValue = 0
    body.toValue = 1
    body.duration = 0.78
    body.timingFunction = CAMediaTimingFunction(name: .easeInEaseOut)
    bodyLayer.add(body, forKey: "draw")

    let antennas = CABasicAnimation(keyPath: "strokeEnd")
    antennas.fromValue = 0
    antennas.toValue = 1
    antennas.duration = 0.34
    antennas.beginTime = CACurrentMediaTime() + 0.26
    antennas.fillMode = .backwards
    antennaLayer.add(antennas, forKey: "draw")

    // The solid play glyph arrives as a whole: a quick spring pop with a
    // short fade, no outline drawing.
    let popStart = CACurrentMediaTime() + 0.56
    let pop = CASpringAnimation(keyPath: "transform.scale")
    pop.fromValue = 0.55
    pop.toValue = 1
    pop.mass = 1
    pop.stiffness = 300
    pop.damping = 20
    pop.initialVelocity = 0
    pop.duration = pop.settlingDuration
    pop.beginTime = popStart
    pop.fillMode = .backwards
    playLayer.add(pop, forKey: "pop")

    let fade = CABasicAnimation(keyPath: "opacity")
    fade.fromValue = 0
    fade.toValue = 1
    fade.duration = 0.16
    fade.beginTime = popStart
    fade.fillMode = .backwards
    playLayer.opacity = 1
    playLayer.add(fade, forKey: "fade")
  }
}
