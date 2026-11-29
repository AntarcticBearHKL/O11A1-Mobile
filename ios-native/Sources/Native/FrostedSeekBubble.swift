import UIKit

/// The small time readout above the player's progress panel. It uses the same
/// frosted material as the panel itself and a deliberately small corner radius.
final class FrostedSeekBubble: UIView {
  private let blur = UIVisualEffectView(
    effect: UIBlurEffect(style: .systemUltraThinMaterialDark))
  private let tint = UIView()
  private let label = UILabel()

  override init(frame: CGRect) {
    super.init(frame: frame)
    backgroundColor = .clear
    isUserInteractionEnabled = false
    layer.cornerRadius = 5
    layer.cornerCurve = .continuous
    layer.borderWidth = 0.5
    clipsToBounds = true

    blur.isUserInteractionEnabled = false
    addSubview(blur)

    tint.isUserInteractionEnabled = false
    addSubview(tint)

    label.font = NativeTheme.numberFont(9)
    label.textColor = .white
    label.textAlignment = .center
    addSubview(label)

    [blur, tint, label].forEach { $0.translatesAutoresizingMaskIntoConstraints = false }
    NSLayoutConstraint.activate([
      blur.leadingAnchor.constraint(equalTo: leadingAnchor),
      blur.trailingAnchor.constraint(equalTo: trailingAnchor),
      blur.topAnchor.constraint(equalTo: topAnchor),
      blur.bottomAnchor.constraint(equalTo: bottomAnchor),
      tint.leadingAnchor.constraint(equalTo: leadingAnchor),
      tint.trailingAnchor.constraint(equalTo: trailingAnchor),
      tint.topAnchor.constraint(equalTo: topAnchor),
      tint.bottomAnchor.constraint(equalTo: bottomAnchor),
      label.leadingAnchor.constraint(equalTo: leadingAnchor, constant: 6),
      label.trailingAnchor.constraint(equalTo: trailingAnchor, constant: -6),
      label.topAnchor.constraint(equalTo: topAnchor, constant: 2),
      label.bottomAnchor.constraint(equalTo: bottomAnchor, constant: -2),
    ])
    apply(light: false)
  }

  required init?(coder: NSCoder) {
    fatalError("init(coder:) has not been implemented")
  }

  var text: String? {
    get { label.text }
    set { label.text = newValue }
  }

  func apply(light: Bool) {
    blur.effect = UIBlurEffect(
      style: light ? .systemUltraThinMaterialLight : .systemUltraThinMaterialDark)
    tint.backgroundColor = light
      ? UIColor(white: 1, alpha: 0.55)
      : UIColor(white: 0, alpha: 0.38)
    layer.borderColor = (light
      ? UIColor(white: 0, alpha: 0.08)
      : UIColor(white: 1, alpha: 0.14)).cgColor
    label.textColor = light ? UIColor(white: 0.08, alpha: 1) : .white
  }
}
