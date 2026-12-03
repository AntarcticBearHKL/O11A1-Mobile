import UIKit

/// Embedded original post shown under a forwarded dynamic.
final class DynamicSharedView: UIView {
  var onVideo: ((VideoItem) -> Void)?
  var onArticle: ((Int64, String) -> Void)?
  var onLink: ((String, String) -> Void)?

  private let avatar = UIImageView()
  private let author = UILabel()
  private let forwardTag = UILabel()
  private let text = UILabel()
  private let mediaScroll = UIScrollView()
  private let mediaStack = UIStackView()
  private let videoBox = UIView()
  private let videoCover = UIImageView()
  private let videoDuration = UILabel()
  private let videoTitle = UILabel()
  private let articleBox = UIView()
  private let articleCover = UIImageView()
  private let articleTag = UILabel()
  private let articleTitle = UILabel()
  private let emptyLabel = UILabel()

  private var video: VideoItem?
  private var articleId: Int64 = 0
  private var articleTitleText = ""
  private var linkURL = ""
  private var linkTitleText = ""

  override init(frame: CGRect) {
    super.init(frame: frame)
    backgroundColor = NativeTheme.surface
    layer.cornerRadius = 12
    layer.cornerCurve = .continuous
    clipsToBounds = true

    avatar.contentMode = .scaleAspectFill
    avatar.clipsToBounds = true
    avatar.layer.cornerRadius = 11
    avatar.layer.cornerCurve = .continuous
    avatar.backgroundColor = NativeTheme.tertiary.withAlphaComponent(0.14)
    avatar.widthAnchor.constraint(equalToConstant: 22).isActive = true
    avatar.heightAnchor.constraint(equalToConstant: 22).isActive = true

    author.font = UIFont.systemFont(ofSize: 13, weight: .semibold)
    author.textColor = NativeTheme.foreground.withAlphaComponent(0.82)
    author.numberOfLines = 1
    author.lineBreakMode = .byTruncatingTail
    author.setContentCompressionResistancePriority(.defaultLow, for: .horizontal)

    let spacer = UIView()
    spacer.setContentHuggingPriority(.defaultLow, for: .horizontal)
    spacer.setContentCompressionResistancePriority(.defaultLow, for: .horizontal)

    forwardTag.text = "原动态"
    forwardTag.font = UIFont.systemFont(ofSize: 10.5, weight: .semibold)
    forwardTag.textColor = NativeTheme.tertiary
    forwardTag.setContentHuggingPriority(.required, for: .horizontal)

    let header = UIStackView(arrangedSubviews: [avatar, author, spacer, forwardTag])
    header.axis = .horizontal
    header.alignment = .center
    header.spacing = 8

    text.font = NativeTheme.bodyFont(14)
    text.textColor = NativeTheme.foreground.withAlphaComponent(0.86)
    text.numberOfLines = 0
    text.isHidden = true

    mediaScroll.showsHorizontalScrollIndicator = false
    mediaScroll.alwaysBounceHorizontal = true
    mediaScroll.clipsToBounds = true
    mediaScroll.isHidden = true
    mediaScroll.heightAnchor.constraint(equalToConstant: 140).isActive = true
    mediaScroll.addSubview(mediaStack)
    mediaStack.axis = .horizontal
    mediaStack.spacing = 8
    mediaStack.alignment = .fill
    mediaStack.translatesAutoresizingMaskIntoConstraints = false
    NSLayoutConstraint.activate([
      mediaStack.leadingAnchor.constraint(
        equalTo: mediaScroll.contentLayoutGuide.leadingAnchor),
      mediaStack.trailingAnchor.constraint(
        equalTo: mediaScroll.contentLayoutGuide.trailingAnchor),
      mediaStack.topAnchor.constraint(
        equalTo: mediaScroll.contentLayoutGuide.topAnchor),
      mediaStack.bottomAnchor.constraint(
        equalTo: mediaScroll.contentLayoutGuide.bottomAnchor),
      mediaStack.heightAnchor.constraint(
        equalTo: mediaScroll.frameLayoutGuide.heightAnchor),
    ])

    buildVideoBox()
    videoBox.isHidden = true
    buildArticleBox()
    articleBox.isHidden = true

    emptyLabel.text = "原动态已失效"
    emptyLabel.font = UIFont.systemFont(ofSize: 13, weight: .regular)
    emptyLabel.textColor = NativeTheme.secondary
    emptyLabel.numberOfLines = 0
    emptyLabel.isHidden = true

    let stack = UIStackView(
      arrangedSubviews: [header, text, mediaScroll, videoBox, articleBox, emptyLabel])
    stack.axis = .vertical
    stack.spacing = 8
    stack.alignment = .fill
    addSubview(stack)
    stack.translatesAutoresizingMaskIntoConstraints = false
    NSLayoutConstraint.activate([
      stack.leadingAnchor.constraint(equalTo: leadingAnchor, constant: 10),
      stack.trailingAnchor.constraint(equalTo: trailingAnchor, constant: -10),
      stack.topAnchor.constraint(equalTo: topAnchor, constant: 10),
      stack.bottomAnchor.constraint(equalTo: bottomAnchor, constant: -10),
    ])
  }

  required init?(coder: NSCoder) {
    fatalError("init(coder:) has not been implemented")
  }

  func configure(_ shared: DynamicShared) {
    avatar.image = nil
    ImageLoader.shared.load(shared.avatar, into: avatar, placeholder: nil)
    author.text = shared.author

    if shared.text.isEmpty {
      text.isHidden = true
    } else {
      text.isHidden = false
      let paragraph = NSMutableParagraphStyle()
      paragraph.minimumLineHeight = 20
      paragraph.maximumLineHeight = 20
      text.attributedText = NSAttributedString(
        string: shared.text,
        attributes: [
          .font: NativeTheme.bodyFont(14),
          .foregroundColor: NativeTheme.foreground.withAlphaComponent(0.86),
          .paragraphStyle: paragraph,
        ])
    }

    buildMedia(shared.images)

    video = shared.video
    if let video = shared.video {
      videoBox.isHidden = false
      videoCover.image = nil
      ImageLoader.shared.load(video.pic, into: videoCover, placeholder: nil)
      videoTitle.attributedText = tightTitle(
        video.title, font: UIFont.systemFont(ofSize: 14, weight: .semibold),
        lineHeight: 16)
      videoTitle.isHidden = video.title.isEmpty
      let hasDuration = video.duration != "00:00"
      videoDuration.isHidden = !hasDuration
      videoDuration.text = hasDuration ? " \(video.duration) " : ""
    } else {
      videoBox.isHidden = true
    }

    articleId = shared.articleId
    articleTitleText = shared.articleTitle
    linkURL = shared.linkURL
    linkTitleText = shared.linkTitle
    if shared.kind == "article" || shared.articleId > 0 {
      linkURL = ""
      articleBox.isHidden = false
      articleTag.text = "专栏"
      articleTitle.attributedText = tightTitle(
        shared.articleTitle,
        font: UIFont.systemFont(ofSize: 13.5, weight: .semibold),
        lineHeight: 15.8)
      articleCover.image = nil
      ImageLoader.shared.load(shared.articleCover, into: articleCover, placeholder: nil)
    } else if !shared.linkTitle.isEmpty {
      articleBox.isHidden = false
      articleTag.text = shared.linkLabel.isEmpty ? "相关动态" : shared.linkLabel
      articleTitle.attributedText = tightTitle(
        shared.linkTitle,
        font: UIFont.systemFont(ofSize: 13.5, weight: .semibold),
        lineHeight: 15.8)
      articleCover.image = nil
      ImageLoader.shared.load(shared.linkCover, into: articleCover, placeholder: nil)
    } else {
      articleBox.isHidden = true
    }

    let hasContent = !shared.text.isEmpty || !shared.images.isEmpty ||
      shared.video != nil || !articleBox.isHidden
    emptyLabel.isHidden = hasContent
  }

  func configureUnavailable() {
    avatar.image = nil
    author.text = "原动态"
    text.isHidden = true
    mediaScroll.isHidden = true
    videoBox.isHidden = true
    articleBox.isHidden = true
    emptyLabel.isHidden = false
  }

  private func tightTitle(_ value: String, font: UIFont,
                          lineHeight: CGFloat) -> NSAttributedString {
    let paragraph = NSMutableParagraphStyle()
    paragraph.minimumLineHeight = lineHeight
    paragraph.maximumLineHeight = lineHeight
    return NSAttributedString(
      string: value,
      attributes: [
        .font: font,
        .foregroundColor: NativeTheme.foreground,
        .paragraphStyle: paragraph,
      ])
  }

  private func buildMedia(_ images: [String]) {
    mediaStack.arrangedSubviews.forEach { $0.removeFromSuperview() }
    let urls = Array(images.prefix(9)).filter { !$0.isEmpty }
    mediaScroll.isHidden = urls.isEmpty
    guard !urls.isEmpty else { return }
    mediaScroll.alwaysBounceHorizontal = urls.count > 1
    mediaScroll.contentOffset = .zero

    for url in urls {
      let image = UIImageView()
      image.contentMode = .scaleAspectFill
      image.clipsToBounds = true
      image.layer.cornerRadius = 8
      image.layer.cornerCurve = .continuous
      image.backgroundColor = NativeTheme.tertiary.withAlphaComponent(0.12)
      image.widthAnchor.constraint(equalToConstant: 140).isActive = true
      mediaStack.addArrangedSubview(image)
      ImageLoader.shared.load(url, into: image, placeholder: nil)
    }
  }

  private func buildVideoBox() {
    videoBox.addGestureRecognizer(
      UITapGestureRecognizer(target: self, action: #selector(videoTapped)))

    videoCover.contentMode = .scaleAspectFill
    videoCover.clipsToBounds = true
    videoCover.layer.cornerRadius = NativeTheme.videoCornerRadius
    videoCover.layer.cornerCurve = .continuous
    videoCover.backgroundColor = NativeTheme.tertiary.withAlphaComponent(0.12)
    videoCover.isUserInteractionEnabled = false
    videoBox.addSubview(videoCover)

    videoDuration.font = UIFont.monospacedDigitSystemFont(ofSize: 10, weight: .semibold)
    videoDuration.textColor = .white
    videoDuration.textAlignment = .center
    videoDuration.backgroundColor = UIColor.black.withAlphaComponent(0.58)
    videoDuration.layer.cornerRadius = 4
    videoDuration.layer.cornerCurve = .continuous
    videoDuration.clipsToBounds = true
    videoDuration.isUserInteractionEnabled = false
    videoBox.addSubview(videoDuration)

    videoTitle.font = UIFont.systemFont(ofSize: 14, weight: .semibold)
    videoTitle.textColor = NativeTheme.foreground
    videoTitle.numberOfLines = 2
    videoTitle.lineBreakMode = .byTruncatingTail
    videoTitle.isUserInteractionEnabled = false
    videoBox.addSubview(videoTitle)

    [videoCover, videoDuration, videoTitle].forEach {
      $0.translatesAutoresizingMaskIntoConstraints = false
    }
    NSLayoutConstraint.activate([
      videoCover.leadingAnchor.constraint(equalTo: videoBox.leadingAnchor),
      videoCover.trailingAnchor.constraint(equalTo: videoBox.trailingAnchor),
      videoCover.topAnchor.constraint(equalTo: videoBox.topAnchor),
      videoCover.heightAnchor.constraint(
        equalTo: videoCover.widthAnchor, multiplier: 9.0 / 16.0),

      videoDuration.trailingAnchor.constraint(equalTo: videoCover.trailingAnchor, constant: -4),
      videoDuration.bottomAnchor.constraint(equalTo: videoCover.bottomAnchor, constant: -4),
      videoDuration.heightAnchor.constraint(equalToConstant: 17),
      videoDuration.widthAnchor.constraint(greaterThanOrEqualToConstant: 34),

      videoTitle.leadingAnchor.constraint(equalTo: videoBox.leadingAnchor),
      videoTitle.trailingAnchor.constraint(equalTo: videoBox.trailingAnchor),
      videoTitle.topAnchor.constraint(equalTo: videoCover.bottomAnchor, constant: 6),
      videoTitle.bottomAnchor.constraint(equalTo: videoBox.bottomAnchor),
    ])
  }

  private func buildArticleBox() {
    articleBox.backgroundColor = NativeTheme.background
    articleBox.layer.cornerRadius = 8
    articleBox.layer.cornerCurve = .continuous
    articleBox.clipsToBounds = true
    articleBox.heightAnchor.constraint(equalToConstant: 68).isActive = true
    articleBox.addGestureRecognizer(
      UITapGestureRecognizer(target: self, action: #selector(articleTapped)))

    articleCover.contentMode = .scaleAspectFill
    articleCover.clipsToBounds = true
    articleCover.layer.cornerRadius = 8
    articleCover.layer.cornerCurve = .continuous
    articleCover.backgroundColor = NativeTheme.tertiary.withAlphaComponent(0.12)
    articleCover.isUserInteractionEnabled = false
    articleBox.addSubview(articleCover)

    articleTag.text = "专栏"
    articleTag.font = UIFont.systemFont(ofSize: 10.5, weight: .semibold)
    articleTag.textColor = NativeTheme.navBlue
    articleTitle.font = UIFont.systemFont(ofSize: 13.5, weight: .semibold)
    articleTitle.textColor = NativeTheme.foreground
    articleTitle.numberOfLines = 2
    articleTitle.lineBreakMode = .byTruncatingTail
    let copy = UIStackView(arrangedSubviews: [articleTag, articleTitle])
    copy.axis = .vertical
    copy.alignment = .leading
    copy.spacing = 2
    copy.isUserInteractionEnabled = false
    articleBox.addSubview(copy)

    [articleCover, copy].forEach { $0.translatesAutoresizingMaskIntoConstraints = false }
    NSLayoutConstraint.activate([
      articleCover.leadingAnchor.constraint(equalTo: articleBox.leadingAnchor, constant: 6),
      articleCover.centerYAnchor.constraint(equalTo: articleBox.centerYAnchor),
      articleCover.widthAnchor.constraint(equalToConstant: 96),
      articleCover.heightAnchor.constraint(equalToConstant: 60),

      copy.leadingAnchor.constraint(equalTo: articleCover.trailingAnchor, constant: 8),
      copy.trailingAnchor.constraint(equalTo: articleBox.trailingAnchor, constant: -8),
      copy.centerYAnchor.constraint(equalTo: articleBox.centerYAnchor),
    ])
  }

  @objc private func videoTapped() {
    guard let video = video else { return }
    Haptics.tap()
    onVideo?(video)
  }

  @objc private func articleTapped() {
    if !linkURL.isEmpty {
      onLink?(linkURL, linkTitleText)
    } else if articleId > 0 {
      onArticle?(articleId, articleTitleText)
    }
  }
}
