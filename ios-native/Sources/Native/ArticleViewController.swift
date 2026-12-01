import UIKit
import WebKit

/// Dedicated page for a Bilibili article shared from the dynamic timeline.
final class ArticleViewController: UIViewController {
  private let pageURL: URL?
  private let articleTitle: String
  private let header = UIView()
  private let titleLabel = UILabel()
  private let backButton = UIButton(type: .system)
  private let webView = WKWebView()
  private let progress = UIProgressView(progressViewStyle: .bar)
  private var progressObservation: NSKeyValueObservation?

  init(cvid: Int64, title: String) {
    self.pageURL = cvid > 0
      ? URL(string: "https://www.bilibili.com/read/cv\(cvid)") : nil
    self.articleTitle = title
    super.init(nibName: nil, bundle: nil)
    modalPresentationStyle = .fullScreen
  }

  init(url: URL, title: String) {
    self.pageURL = url
    self.articleTitle = title
    super.init(nibName: nil, bundle: nil)
    modalPresentationStyle = .fullScreen
  }

  required init?(coder: NSCoder) {
    fatalError("init(coder:) has not been implemented")
  }

  override func viewDidLoad() {
    super.viewDidLoad()
    view.backgroundColor = NativeTheme.background

    header.backgroundColor = NativeTheme.background
    view.addSubview(header)
    header.translatesAutoresizingMaskIntoConstraints = false

    backButton.setImage(
      UIImage(systemName: "chevron.left",
              withConfiguration: UIImage.SymbolConfiguration(pointSize: 16, weight: .semibold)),
      for: .normal)
    backButton.tintColor = NativeTheme.foreground
    backButton.addTarget(self, action: #selector(closeTapped), for: .touchUpInside)
    header.addSubview(backButton)
    backButton.translatesAutoresizingMaskIntoConstraints = false

    titleLabel.text = articleTitle.isEmpty ? "专栏" : articleTitle
    titleLabel.font = UIFont.systemFont(ofSize: 16, weight: .bold)
    titleLabel.textColor = NativeTheme.foreground
    titleLabel.numberOfLines = 1
    titleLabel.lineBreakMode = .byTruncatingTail
    header.addSubview(titleLabel)
    titleLabel.translatesAutoresizingMaskIntoConstraints = false

    let line = UIView()
    line.backgroundColor = NativeTheme.hairline
    header.addSubview(line)
    line.translatesAutoresizingMaskIntoConstraints = false

    webView.customUserAgent = O11A1BiliClient.userAgent
    webView.allowsBackForwardNavigationGestures = true
    webView.backgroundColor = NativeTheme.background
    webView.scrollView.backgroundColor = NativeTheme.background
    webView.scrollView.contentInsetAdjustmentBehavior = .never
    view.addSubview(webView)
    webView.translatesAutoresizingMaskIntoConstraints = false

    progress.progressTintColor = NativeTheme.navBlue
    progress.trackTintColor = .clear
    view.addSubview(progress)
    progress.translatesAutoresizingMaskIntoConstraints = false

    NSLayoutConstraint.activate([
      header.leadingAnchor.constraint(equalTo: view.leadingAnchor),
      header.trailingAnchor.constraint(equalTo: view.trailingAnchor),
      header.topAnchor.constraint(equalTo: view.safeAreaLayoutGuide.topAnchor),
      header.heightAnchor.constraint(equalToConstant: 48),

      backButton.leadingAnchor.constraint(equalTo: header.leadingAnchor, constant: 8),
      backButton.centerYAnchor.constraint(equalTo: header.centerYAnchor),
      backButton.widthAnchor.constraint(equalToConstant: 36),
      backButton.heightAnchor.constraint(equalToConstant: 36),

      titleLabel.leadingAnchor.constraint(equalTo: backButton.trailingAnchor, constant: 4),
      titleLabel.trailingAnchor.constraint(equalTo: header.trailingAnchor, constant: -16),
      titleLabel.centerYAnchor.constraint(equalTo: header.centerYAnchor),

      line.leadingAnchor.constraint(equalTo: header.leadingAnchor),
      line.trailingAnchor.constraint(equalTo: header.trailingAnchor),
      line.bottomAnchor.constraint(equalTo: header.bottomAnchor),
      line.heightAnchor.constraint(equalToConstant: 0.5),

      webView.leadingAnchor.constraint(equalTo: view.leadingAnchor),
      webView.trailingAnchor.constraint(equalTo: view.trailingAnchor),
      webView.topAnchor.constraint(equalTo: header.bottomAnchor),
      webView.bottomAnchor.constraint(equalTo: view.bottomAnchor),

      progress.leadingAnchor.constraint(equalTo: view.leadingAnchor),
      progress.trailingAnchor.constraint(equalTo: view.trailingAnchor),
      progress.topAnchor.constraint(equalTo: header.bottomAnchor),
      progress.heightAnchor.constraint(equalToConstant: 2),
    ])

    if let url = pageURL {
      webView.load(URLRequest(url: url))
    }
    progressObservation = webView.observe(\.estimatedProgress, options: [.new]) {
      [weak self] webView, _ in
      guard let self = self else { return }
      let value = Float(webView.estimatedProgress)
      self.progress.setProgress(value, animated: true)
      self.progress.isHidden = value >= 0.999
    }
  }

  @objc private func closeTapped() {
    dismiss(animated: true)
  }
}
