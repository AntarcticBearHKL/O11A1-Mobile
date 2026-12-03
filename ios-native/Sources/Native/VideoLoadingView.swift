import UIKit

final class VideoLoadingView: UIView {
  var onRetry: (() -> Void)?

  private let blur = UIVisualEffectView(
    effect: UIBlurEffect(style: .systemUltraThinMaterial))
  private let spinner = UIActivityIndicatorView(style: .medium)
  private let errorIcon = UIImageView()
  private let label = UILabel()
  private let detailLabel = UILabel()
  private var pendingShow: DispatchWorkItem?
  private var errorMode = false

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
    label.preferredMaxLayoutWidth = 240

    detailLabel.font = UIFont.monospacedDigitSystemFont(ofSize: 10.5, weight: .regular)
    detailLabel.numberOfLines = 0
    detailLabel.preferredMaxLayoutWidth = 300
    detailLabel.isHidden = true

    errorIcon.contentMode = .scaleAspectFit
    errorIcon.isHidden = true
    errorIcon.image = UIImage(
      systemName: "exclamationmark.triangle.fill",
      withConfiguration: UIImage.SymbolConfiguration(pointSize: 12, weight: .semibold))

    let row = UIStackView(arrangedSubviews: [spinner, errorIcon, label])
    row.axis = .horizontal
    row.alignment = .center
    row.spacing = 7
    row.translatesAutoresizingMaskIntoConstraints = false

    let stack = UIStackView(arrangedSubviews: [row, detailLabel])
    stack.axis = .vertical
    stack.alignment = .fill
    stack.spacing = 2
    addSubview(stack)

    [blur, stack, errorIcon, label, detailLabel].forEach {
      $0.translatesAutoresizingMaskIntoConstraints = false
    }
    NSLayoutConstraint.activate([
      blur.leadingAnchor.constraint(equalTo: leadingAnchor),
      blur.trailingAnchor.constraint(equalTo: trailingAnchor),
      blur.topAnchor.constraint(equalTo: topAnchor),
      blur.bottomAnchor.constraint(equalTo: bottomAnchor),
      stack.leadingAnchor.constraint(equalTo: leadingAnchor, constant: 14),
      stack.trailingAnchor.constraint(equalTo: trailingAnchor, constant: -16),
      stack.topAnchor.constraint(equalTo: topAnchor, constant: 10),
      stack.bottomAnchor.constraint(equalTo: bottomAnchor, constant: -10),
      heightAnchor.constraint(greaterThanOrEqualToConstant: 46),
      errorIcon.widthAnchor.constraint(equalToConstant: 15),
      errorIcon.heightAnchor.constraint(equalToConstant: 15),
      label.widthAnchor.constraint(lessThanOrEqualToConstant: 240),
      detailLabel.widthAnchor.constraint(lessThanOrEqualToConstant: 300),
    ])

    spinner.color = NativeTheme.navBlue
    spinner.hidesWhenStopped = true
    label.textColor = NativeTheme.foreground
    detailLabel.textColor = NativeTheme.secondary
    let tap = UITapGestureRecognizer(target: self, action: #selector(retryTapped))
    tap.cancelsTouchesInView = true
    addGestureRecognizer(tap)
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
    errorIcon.tintColor = NativeTheme.pipRose
    label.textColor = NativeTheme.foreground
    detailLabel.textColor = NativeTheme.secondary
  }

  func apply(_ status: VideoLoadStatus) {
    guard !errorMode else { return }
    guard status.isActive else {
      hide()
      return
    }
    let text: String
    switch status.phase {
    case .connecting:
      text = "正在连接视频服务器…"
    case .buffering:
      text = "正在缓冲 · \(VideoLoadingView.speedText(status.bytesPerSecond))"
    case .preparing:
      text = "正在准备起播…"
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

  func apply(_ info: VideoLoadInfo) {
    guard !errorMode else { return }
    pendingShow?.cancel()
    pendingShow = nil
    spinner.isHidden = false
    spinner.startAnimating()
    errorIcon.isHidden = true
    label.numberOfLines = 1
    label.textAlignment = .left
    label.text = info.stage.isEmpty ? info.headline : info.stage
    var lines: [String] = []
    if !info.headline.isEmpty { lines.append(info.headline) }
    let detail = info.detail
    if !detail.isEmpty { lines.append(detail) }
    detailLabel.numberOfLines = 0
    detailLabel.textAlignment = .left
    detailLabel.text = lines.joined(separator: "\n")
    detailLabel.isHidden = lines.isEmpty
    isUserInteractionEnabled = false
    isHidden = false
  }

  static func speedText(_ bytesPerSecond: Double) -> String {
    guard bytesPerSecond >= 1024 else { return "正在加载" }
    let megabytes = bytesPerSecond / 1_048_576
    if megabytes >= 1 {
      return String(format: "%.1f MB/s", megabytes)
    }
    return String(format: "%.0f KB/s", bytesPerSecond / 1024)
  }

  func show(_ text: String = "正在连接", detail: String? = nil) {
    pendingShow?.cancel()
    pendingShow = nil
    errorMode = false
    spinner.isHidden = false
    spinner.startAnimating()
    errorIcon.isHidden = true
    label.numberOfLines = 1
    label.textAlignment = .left
    label.text = text
    detailLabel.numberOfLines = 0
    detailLabel.textAlignment = .left
    detailLabel.text = detail
    detailLabel.isHidden = (detail ?? "").isEmpty
    isUserInteractionEnabled = false
    isHidden = false
  }

  func showError(_ text: String) {
    pendingShow?.cancel()
    pendingShow = nil
    errorMode = true
    spinner.stopAnimating()
    spinner.isHidden = true
    errorIcon.isHidden = false
    label.numberOfLines = 0
    label.textAlignment = .center
    label.text = text
    detailLabel.text = nil
    detailLabel.isHidden = true
    isUserInteractionEnabled = true
    isHidden = false
    accessibilityLabel = text
    accessibilityTraits = .button
    applyChrome()
  }

  @objc private func retryTapped() {
    guard errorMode else { return }
    onRetry?()
  }

  func setText(_ text: String) {
    guard !errorMode, label.text != text else { return }
    label.text = text
  }

  func hide() {
    pendingShow?.cancel()
    pendingShow = nil
    errorMode = false
    isHidden = true
    spinner.stopAnimating()
    spinner.isHidden = false
    errorIcon.isHidden = true
    label.numberOfLines = 1
    label.textAlignment = .left
    detailLabel.text = nil
    detailLabel.isHidden = true
    isUserInteractionEnabled = false
    accessibilityTraits = .staticText
  }
}
