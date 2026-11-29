import UIKit

final class VideoLoadingView: UIView {
  private let blur = UIVisualEffectView(
    effect: UIBlurEffect(style: .systemUltraThinMaterial))
  private let spinner = UIActivityIndicatorView(style: .medium)
  private let label = UILabel()
  private var pendingShow: DispatchWorkItem?

  override init(frame: CGRect) {
    super.init(frame: frame)
    backgroundColor = .clear
    layer.cornerRadius = 8
    layer.cornerCurve = .continuous
    layer.borderWidth = 0.5
    clipsToBounds = true
    isHidden = true
    isUserInteractionEnabled = false

    blur.isUserInteractionEnabled = false
    addSubview(blur)

    label.font = UIFont.systemFont(ofSize: 12.5, weight: .medium)
    label.numberOfLines = 1

    let row = UIStackView(arrangedSubviews: [spinner, label])
    row.axis = .horizontal
    row.alignment = .center
    row.spacing = 7
    addSubview(row)

    [blur, row].forEach { $0.translatesAutoresizingMaskIntoConstraints = false }
    NSLayoutConstraint.activate([
      blur.leadingAnchor.constraint(equalTo: leadingAnchor),
      blur.trailingAnchor.constraint(equalTo: trailingAnchor),
      blur.topAnchor.constraint(equalTo: topAnchor),
      blur.bottomAnchor.constraint(equalTo: bottomAnchor),
      row.leadingAnchor.constraint(equalTo: leadingAnchor, constant: 14),
      row.trailingAnchor.constraint(equalTo: trailingAnchor, constant: -16),
      row.topAnchor.constraint(equalTo: topAnchor),
      row.bottomAnchor.constraint(equalTo: bottomAnchor),
      heightAnchor.constraint(equalToConstant: 46),
    ])

    spinner.color = NativeTheme.navBlue
    spinner.hidesWhenStopped = true
    label.textColor = NativeTheme.foreground
    applyChrome()
  }

  required init?(coder: NSCoder) {
    fatalError("init(coder:) has not been implemented")
  }

  override func traitCollectionDidChange(_ previousTraitCollection: UITraitCollection?) {
    super.traitCollectionDidChange(previousTraitCollection)
    applyChrome()
  }

  private func applyChrome() {
    blur.effect = UIBlurEffect(style: .systemUltraThinMaterial)
    blur.contentView.backgroundColor = NativeTheme.glassWhite
    layer.borderColor = NativeTheme.hairline.cgColor
    spinner.color = NativeTheme.navBlue
    label.textColor = NativeTheme.foreground
  }

  func apply(_ status: VideoLoadStatus) {
    guard status.isActive else {
      hide()
      return
    }
    let text: String
    switch status.phase {
    case .connecting:
      text = "正在连接"
    case .buffering:
      text = VideoLoadingView.speedText(status.bytesPerSecond)
    case .playing, .idle:
      hide()
      return
    }
    if isHidden {
      pendingShow?.cancel()
      let item = DispatchWorkItem { [weak self] in
        guard let self = self, self.isHidden else { return }
        self.show(text)
      }
      pendingShow = item
      DispatchQueue.main.asyncAfter(deadline: .now() + 0.12, execute: item)
    } else {
      setText(text)
    }
  }

  static func speedText(_ bytesPerSecond: Double) -> String {
    guard bytesPerSecond >= 1024 else { return "正在加载" }
    let megabytes = bytesPerSecond / 1_048_576
    if megabytes >= 1 {
      return String(format: "%.1f MB/s", megabytes)
    }
    return String(format: "%.0f KB/s", bytesPerSecond / 1024)
  }

  func show(_ text: String = "正在连接") {
    pendingShow?.cancel()
    pendingShow = nil
    label.text = text
    isHidden = false
    spinner.startAnimating()
  }

  func setText(_ text: String) {
    guard label.text != text else { return }
    label.text = text
  }

  func hide() {
    pendingShow?.cancel()
    pendingShow = nil
    isHidden = true
    spinner.stopAnimating()
  }
}
