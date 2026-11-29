import UIKit

/// Flat, minimal line-drawing splash shown until the first home feed page is
/// ready. The Bilibili television outline draws itself in pink, the play glyph
/// in blue, and a thin pink/blue sweep runs underneath while data loads.
final class HomeLoadingView: UIView {
  private let bodyLayer = CAShapeLayer()
  private let antennaLayer = CAShapeLayer()
  private let playLayer = CAShapeLayer()
  private let trackLayer = CAShapeLayer()
  private let sweepLine = CALayer()
  private let sweepDot = CALayer()
  private let wordmark = UILabel()

  private var started = false
  private var pendingStart = false
  private var finishing = false
  private var lastLayoutSize: CGSize = .zero

  override init(frame: CGRect) {
    super.init(frame: frame)
    backgroundColor = NativeTheme.background
    isUserInteractionEnabled = true

    for layer in [bodyLayer, antennaLayer, playLayer, trackLayer] {
      layer.fillColor = UIColor.clear.cgColor
      layer.lineCap = .round
      layer.lineJoin = .round
      layer.strokeEnd = 0
      self.layer.addSublayer(layer)
    }
    bodyLayer.strokeColor = NativeTheme.accent.cgColor
    bodyLayer.lineWidth = 2
    antennaLayer.strokeColor = NativeTheme.accent.cgColor
    antennaLayer.lineWidth = 2
    playLayer.strokeColor = UIColor(red: 0, green: 0.682, blue: 0.937, alpha: 1).cgColor
    playLayer.lineWidth = 2
    trackLayer.strokeColor = NativeTheme.tertiary.withAlphaComponent(0.32).cgColor
    trackLayer.lineWidth = 1

    sweepLine.backgroundColor = NativeTheme.accent.cgColor
    sweepLine.cornerRadius = 1
    sweepLine.opacity = 0
    sweepDot.backgroundColor = UIColor(red: 0, green: 0.682, blue: 0.937, alpha: 1).cgColor
    sweepDot.cornerRadius = 2.5
    sweepDot.opacity = 0
    layer.addSublayer(sweepLine)
    layer.addSublayer(sweepDot)

    wordmark.text = "bilibili"
    wordmark.textAlignment = .center
    wordmark.alpha = 0
    wordmark.attributedText = NSAttributedString(
      string: "bilibili",
      attributes: [
        .font: UIFont.systemFont(ofSize: 12, weight: .medium),
        .foregroundColor: NativeTheme.secondary.withAlphaComponent(0.72),
        .kern: 1.4,
      ])
    addSubview(wordmark)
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
    sweepLine.removeAllAnimations()
    sweepDot.removeAllAnimations()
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
    trackLayer.strokeColor = NativeTheme.tertiary.withAlphaComponent(0.32).cgColor
    sweepLine.backgroundColor = NativeTheme.accent.cgColor
    wordmark.attributedText = NSAttributedString(
      string: "bilibili",
      attributes: [
        .font: UIFont.systemFont(ofSize: 12, weight: .medium),
        .foregroundColor: NativeTheme.secondary.withAlphaComponent(0.72),
        .kern: 1.4,
      ])
  }

  private func buildPaths() {
    let cx = bounds.midX
    let top = bounds.midY - 68
    let tv = CGRect(x: cx - 46, y: top + 18, width: 92, height: 60)
    let radius: CGFloat = 13

    bodyLayer.frame = bounds
    bodyLayer.path = UIBezierPath(roundedRect: tv, cornerRadius: radius).cgPath

    let antennas = UIBezierPath()
    antennas.move(to: CGPoint(x: cx - 8, y: tv.minY + 1))
    antennas.addLine(to: CGPoint(x: cx - 25, y: top + 1))
    antennas.move(to: CGPoint(x: cx + 8, y: tv.minY + 1))
    antennas.addLine(to: CGPoint(x: cx + 25, y: top + 1))
    antennaLayer.frame = bounds
    antennaLayer.path = antennas.cgPath

    let play = UIBezierPath()
    play.move(to: CGPoint(x: cx - 8, y: tv.midY - 10))
    play.addLine(to: CGPoint(x: cx - 8, y: tv.midY + 10))
    play.addLine(to: CGPoint(x: cx + 11, y: tv.midY))
    play.close()
    playLayer.frame = bounds
    playLayer.path = play.cgPath

    let trackWidth: CGFloat = 150
    let trackY = top + 126
    let track = UIBezierPath()
    track.move(to: CGPoint(x: cx - trackWidth / 2, y: trackY))
    track.addLine(to: CGPoint(x: cx + trackWidth / 2, y: trackY))
    trackLayer.frame = bounds
    trackLayer.path = track.cgPath

    sweepLine.frame = CGRect(
      x: cx - trackWidth / 2 - 8, y: trackY - 1, width: 44, height: 2)
    sweepDot.frame = CGRect(
      x: cx - trackWidth / 2 + 36, y: trackY - 2.5, width: 5, height: 5)
    sweepLine.opacity = 0
    sweepDot.opacity = 0

    wordmark.frame = CGRect(x: cx - 90, y: top + 96, width: 180, height: 18)
  }

  private func beginAnimations() {
    guard !finishing else { return }
    bodyLayer.strokeEnd = 1
    antennaLayer.strokeEnd = 1
    playLayer.strokeEnd = 1
    trackLayer.opacity = 1
    wordmark.alpha = 1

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

    let play = CABasicAnimation(keyPath: "strokeEnd")
    play.fromValue = 0
    play.toValue = 1
    play.duration = 0.42
    play.beginTime = CACurrentMediaTime() + 0.54
    play.fillMode = .backwards
    playLayer.add(play, forKey: "draw")

    let track = CABasicAnimation(keyPath: "opacity")
    track.fromValue = 0
    track.toValue = 1
    track.duration = 0.32
    track.beginTime = CACurrentMediaTime() + 0.2
    track.fillMode = .backwards
    trackLayer.add(track, forKey: "fade")

    wordmark.alpha = 0
    UIView.animate(
      withDuration: 0.4,
      delay: 0.56,
      options: [.curveEaseOut]) {
        self.wordmark.alpha = 1
      }

    startSweep()
  }

  private func startSweep() {
    guard !finishing else { return }
    let cx = bounds.midX
    let trackWidth: CGFloat = 150
    let from = cx - trackWidth / 2 - 46
    let to = cx + trackWidth / 2 + 46
    let duration = 1.35

    func sweep(_ layer: CALayer, from: CGFloat, to: CGFloat, delay: CFTimeInterval) {
      let move = CABasicAnimation(keyPath: "position.x")
      move.fromValue = from
      move.toValue = to
      move.duration = duration
      move.repeatCount = .infinity
      move.timingFunction = CAMediaTimingFunction(name: .linear)
      move.beginTime = CACurrentMediaTime() + delay
      layer.add(move, forKey: "sweep")
      layer.opacity = 1
    }

    sweep(sweepLine, from: from, to: to, delay: 0)
    sweep(sweepDot, from: from + 44, to: to + 44, delay: 0)
  }
}
