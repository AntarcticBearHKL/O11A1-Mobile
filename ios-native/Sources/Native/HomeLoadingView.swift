import UIKit

/// Flat, minimal line-drawing splash shown until the first home feed page is
/// ready. The Bilibili television outline draws itself in pink and the play
/// glyph follows in blue.
final class HomeLoadingView: UIView {
  private let bodyLayer = CAShapeLayer()
  private let antennaLayer = CAShapeLayer()
  private let playLayer = CAShapeLayer()
  private let wordmark = UILabel()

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
    bodyLayer.lineWidth = 3
    antennaLayer.strokeColor = NativeTheme.accent.cgColor
    antennaLayer.lineWidth = 3
    playLayer.strokeColor = UIColor(red: 0, green: 0.682, blue: 0.937, alpha: 1).cgColor
    playLayer.lineWidth = 3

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
    let top = bounds.midY - 58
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

    let play = UIBezierPath()
    play.move(to: CGPoint(x: cx - 8, y: tv.midY - 10))
    play.addLine(to: CGPoint(x: cx - 8, y: tv.midY + 10))
    play.addLine(to: CGPoint(x: cx + 11, y: tv.midY))
    play.close()
    playLayer.frame = bounds
    playLayer.path = play.cgPath

    wordmark.frame = CGRect(x: cx - 90, y: top + 96, width: 180, height: 18)
  }

  private func beginAnimations() {
    guard !finishing else { return }
    bodyLayer.strokeEnd = 1
    antennaLayer.strokeEnd = 1
    playLayer.strokeEnd = 1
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

    let playFill = CABasicAnimation(keyPath: "fillColor")
    playFill.fromValue = UIColor.clear.cgColor
    playFill.toValue = UIColor(red: 0, green: 0.682, blue: 0.937, alpha: 1).cgColor
    playFill.duration = 0.42
    playFill.beginTime = CACurrentMediaTime() + 0.54
    playFill.fillMode = .backwards
    playLayer.fillColor = UIColor(red: 0, green: 0.682, blue: 0.937, alpha: 1).cgColor
    playLayer.add(playFill, forKey: "fill")

    wordmark.alpha = 0
    UIView.animate(
      withDuration: 0.4,
      delay: 0.56,
      options: [.curveEaseOut]) {
        self.wordmark.alpha = 1
      }
  }
}
