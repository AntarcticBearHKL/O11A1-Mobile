import UIKit

/// Centered glass prompt shown while a clipboard share is being resolved.
final class ShareLoadingView: UIView {
  private let blur = UIVisualEffectView(effect: UIBlurEffect(style: .systemThinMaterial))
  private let spinner = UIActivityIndicatorView(style: .medium)
  private let label = UILabel()

  override init(frame: CGRect) {
    super.init(frame: frame)
    backgroundColor = .clear
    isUserInteractionEnabled = true
    isAccessibilityElement = true
    accessibilityLabel = "分享加载中"

    layer.shadowColor = UIColor.black.cgColor
    layer.shadowOpacity = 0.18
    layer.shadowRadius = 18
    layer.shadowOffset = CGSize(width: 0, height: 8)

    blur.layer.cornerRadius = NativeTheme.cornerRadius
    blur.layer.cornerCurve = .continuous
    blur.clipsToBounds = true
    addSubview(blur)
    blur.translatesAutoresizingMaskIntoConstraints = false
    NSLayoutConstraint.activate([
      blur.leadingAnchor.constraint(equalTo: leadingAnchor),
      blur.trailingAnchor.constraint(equalTo: trailingAnchor),
      blur.topAnchor.constraint(equalTo: topAnchor),
      blur.bottomAnchor.constraint(equalTo: bottomAnchor),
    ])

    spinner.style = .medium
    spinner.color = NativeTheme.secondary
    spinner.startAnimating()

    label.text = "分享加载中"
    label.font = NativeTheme.bodyFont(14)
    label.textColor = NativeTheme.foreground
    label.numberOfLines = 1

    let stack = UIStackView(arrangedSubviews: [spinner, label])
    stack.axis = .horizontal
    stack.alignment = .center
    stack.spacing = 10
    blur.contentView.addSubview(stack)
    stack.translatesAutoresizingMaskIntoConstraints = false
    NSLayoutConstraint.activate([
      stack.centerXAnchor.constraint(equalTo: blur.contentView.centerXAnchor),
      stack.centerYAnchor.constraint(equalTo: blur.contentView.centerYAnchor),
      stack.leadingAnchor.constraint(greaterThanOrEqualTo: blur.contentView.leadingAnchor,
                                     constant: 24),
      stack.trailingAnchor.constraint(lessThanOrEqualTo: blur.contentView.trailingAnchor,
                                      constant: -24),
    ])
  }

  required init?(coder: NSCoder) {
    fatalError("init(coder:) has not been implemented")
  }
}
