import AVFoundation
import AVKit
import QuartzCore
import UIKit

struct VideoLoadStatus {
  enum Phase {
    case connecting
    case buffering
    case playing
    case idle
  }

  var phase: Phase
  var bytesPerSecond: Double

  var isActive: Bool {
    phase == .connecting || phase == .buffering
  }
}

final class VideoEngine: NSObject {
  let player = AVPlayer()
  let playerLayer: AVPlayerLayer
  private let traceName: String
  private var installStartedAt: TimeInterval = 0
  private var loggedPlaying = false

  var onTime: ((Double, Double) -> Void)?
  var onPlaying: ((Bool) -> Void)?
  var onReady: (() -> Void)?
  var onError: ((String) -> Void)?
  var onLoadStatus: ((VideoLoadStatus) -> Void)?
  var onEnd: (() -> Void)?
  var onPipStart: (() -> Void)?
  var onPipClose: (() -> Void)?
  var onPipRestore: (() -> Void)?

  private var timeObserver: Any?
  private var statusObservation: NSKeyValueObservation?
  private var bufferObservation: NSKeyValueObservation?
  private var keepUpObservation: NSKeyValueObservation?
  private var rateObservation: NSKeyValueObservation?
  private var loadWatchdog: DispatchWorkItem?
  private var lastBufferEmpty: Bool?
  private var lastKeepUp: Bool?
  private var endObserver: NSObjectProtocol?
  private var backgroundObserver: NSObjectProtocol?
  private var pipController: AVPictureInPictureController?
  private var pipDelegate: PictureInPictureDelegate?
  private var restoringProgrammatically = false
  private var backupURLs: [String] = []
  private var disableProxy = false
  private var audioPlayer: AVPlayer?
  private var audioItem: AVPlayerItem?
  private var audioStatusObservation: NSKeyValueObservation?
  private var audioBackupURLs: [String] = []
  private var wantsSeparateAudio = false
  private var wantsMuted = false
  private var loop = false
  private var shouldAutoplay = false
  private var userPaused = false
  private var startAt: Double = 0
  private(set) var isPreparingStart = false
  private var onPreparedForPlayback: (() -> Void)?
  private var headers: [String: String] = [:]
  private var restoringFromPip = false
  private var loadPhase: VideoLoadStatus.Phase = .idle
  private var speedTimer: Timer?
  private var lastBytes: Double = 0
  private var hasBytesSample = false
  private var lastSpeedSample: CFTimeInterval = 0
  private var smoothedSpeed: Double = 0

  init(name: String = "engine") {
    traceName = name
    playerLayer = AVPlayerLayer(player: player)
    playerLayer.videoGravity = .resizeAspect
    super.init()
    player.actionAtItemEnd = .none
    addPeriodicObserver()
    backgroundObserver = NotificationCenter.default.addObserver(
      forName: UIApplication.didEnterBackgroundNotification,
      object: nil,
      queue: .main
    ) { [weak self] _ in
      self?.startPipIfPossible()
    }
  }

  deinit {
    if let observer = timeObserver {
      player.removeTimeObserver(observer)
    }
    if let observer = endObserver {
      NotificationCenter.default.removeObserver(observer)
    }
    if let observer = backgroundObserver {
      NotificationCenter.default.removeObserver(observer)
    }
    statusObservation?.invalidate()
    bufferObservation?.invalidate()
    keepUpObservation?.invalidate()
    rateObservation?.invalidate()
    audioStatusObservation?.invalidate()
    speedTimer?.invalidate()
    loadWatchdog?.cancel()
  }

  var isPlaying: Bool {
    return player.timeControlStatus == .playing
  }

  var isUserPaused: Bool { userPaused }

  var currentTime: Double {
    let value = player.currentTime().seconds
    return value.isFinite ? value : 0
  }

  var duration: Double {
    let value = player.currentItem?.duration.seconds ?? 0
    return value.isFinite ? value : 0
  }

  var videoAspect: CGFloat {
    guard let size = player.currentItem?.presentationSize,
          size.width > 1, size.height > 1 else {
      return 16.0 / 9.0
    }
    return size.width / size.height
  }

  func load(
    url: String,
    backup: String = "",
    backups: [String] = [],
    audio: String = "",
    audioBackup: String = "",
    audioBackups: [String] = [],
    headers: [String: String],
    autoplay: Bool,
    muted: Bool,
    loop: Bool,
    startAt: Double = 0
  ) {
    self.headers = headers
    self.loop = loop
    self.shouldAutoplay = autoplay
    self.userPaused = false
    self.wantsMuted = muted
    self.startAt = max(0, startAt)
    // Direct AVURLAsset playback with the browser UA is the reliable path on
    // device; the resource-loader container is kept only as an explicit
    // fallback and must not delay or stall the first frame.
    self.disableProxy = true
    isPreparingStart = self.startAt > 0.01
    onPreparedForPlayback = nil
    var chain: [String] = []
    for value in ([backup] + backups) where !value.isEmpty && value != url
      && !chain.contains(value) {
      chain.append(value)
    }
    self.backupURLs = chain
    player.isMuted = muted
    if audio.isEmpty {
      teardownAudio()
    } else {
      installAudio(url: audio, backup: audioBackup, backups: audioBackups)
    }
    install(url: url)
  }

  private func mediaAsset(for mediaURL: URL, contentType: String) -> AVURLAsset {
    let path = mediaURL.path.lowercased()
    if !disableProxy,
       mediaURL.scheme == "http" || mediaURL.scheme == "https",
       path.hasSuffix(".m4s") {
      // AVURLAsset's header option is not honored on every DASH segment
      // request on newer iOS versions, which makes the CDN answer 403. The
      // resource loader adds Referer/User-Agent/Cookie to every byte range.
      // Progressive MP4 keeps the direct path because it already carries the
      // headers and avoids the resource-loader container quirks.
      return O11A1MediaLoader.shared.asset(
        for: mediaURL, headers: headers, contentType: contentType)
    }
    return AVURLAsset(url: mediaURL, options: [
      "AVURLAssetHTTPHeaderFieldsKey": headers,
      "AVURLAssetOutOfBandMIMETypeKey": contentType,
      "AVURLAssetAllowsExpensiveNetworkAccess": true,
      "AVURLAssetAllowsConstrainedNetworkAccess": true,
    ])
  }

  private func canFallbackFromProxy(_ url: String) -> Bool {
    guard !disableProxy, let mediaURL = URL(string: url),
          mediaURL.scheme == "http" || mediaURL.scheme == "https",
          mediaURL.path.lowercased().hasSuffix(".m4s") else { return false }
    return true
  }

  private func installAudio(
    url: String,
    backup: String,
    backups: [String]
  ) {
    guard let mediaURL = URL(string: url), !url.isEmpty else {
      teardownAudio()
      return
    }
    var chain: [String] = []
    for value in ([backup] + backups) where !value.isEmpty && value != url
      && !chain.contains(value) {
      chain.append(value)
    }
    audioBackupURLs = chain
    O11A1Trace.mark(
      "media", "\(traceName) audio install host=\(mediaURL.host ?? "?")")
    setupAudioItem(url: url)
  }

  /// Bilibili DASH delivers picture and sound as two independent fragmented
  /// MP4 tracks, which AVPlayer cannot merge. The video player stays muted and
  /// a second player carries the audio; both are kept on one timeline.
  private func setupAudioItem(url: String) {
    guard let mediaURL = URL(string: url), !url.isEmpty else { return }
    audioStatusObservation?.invalidate()
    let asset = mediaAsset(for: mediaURL, contentType: "audio/mp4")
    let item = AVPlayerItem(asset: asset)
    item.preferredForwardBufferDuration = 2
    audioItem = item
    let audio = audioPlayer ?? AVPlayer()
    audio.actionAtItemEnd = .none
    audioPlayer = audio
    audio.isMuted = wantsMuted
    wantsSeparateAudio = true
    player.isMuted = true
    audio.replaceCurrentItem(with: item)
    audioStatusObservation = item.observe(\.status, options: [.new, .initial]) {
      [weak self] observed, _ in
      guard let self = self else { return }
      if observed.status == .readyToPlay {
        DispatchQueue.main.async {
          guard self.audioPlayer?.currentItem === observed else { return }
          let target = self.player.currentTime()
          if target.seconds.isFinite, target.seconds > 0.05 {
            observed.seek(
              to: target,
              toleranceBefore: CMTime(seconds: 0.1, preferredTimescale: 600),
              toleranceAfter: CMTime(seconds: 0.1, preferredTimescale: 600),
              completionHandler: { _ in }
            )
          }
          if self.player.timeControlStatus == .playing {
            self.resumeAudio()
          }
        }
      } else if observed.status == .failed {
        DispatchQueue.main.async {
          guard self.audioPlayer?.currentItem === observed else { return }
          if self.canFallbackFromProxy(url) {
            self.disableProxy = true
            O11A1Trace.mark(
              "media", "\(self.traceName) audio proxy failed, retry direct")
            self.setupAudioItem(url: url)
            return
          }
          if !self.audioBackupURLs.isEmpty {
            let next = self.audioBackupURLs.removeFirst()
            O11A1Trace.mark(
              "media", "\(self.traceName) audio retry host=\(URL(string: next)?.host ?? "?")")
            self.setupAudioItem(url: next)
          } else {
            O11A1Trace.mark(
              "media",
              "\(self.traceName) audio failed: \(observed.error?.localizedDescription ?? "?")")
            self.wantsSeparateAudio = false
            self.audioPlayer?.replaceCurrentItem(with: nil)
            self.player.isMuted = self.wantsMuted
          }
        }
      }
    }
  }

  private func teardownAudio() {
    audioStatusObservation?.invalidate()
    audioStatusObservation = nil
    audioPlayer?.pause()
    audioPlayer?.replaceCurrentItem(with: nil)
    audioPlayer = nil
    audioItem = nil
    audioBackupURLs = []
    wantsSeparateAudio = false
    player.isMuted = wantsMuted
  }

  private func resumeAudio() {
    guard let audio = audioPlayer, let item = audio.currentItem,
          item.status == .readyToPlay else { return }
    audio.play()
    if player.rate > 0.01 {
      audio.rate = player.rate
    }
  }

  private func syncAudio(videoTime: Double) {
    guard let audio = audioPlayer, let item = audio.currentItem,
          item.status == .readyToPlay else { return }
    let playing = player.timeControlStatus == .playing
    if playing {
      if audio.timeControlStatus != .playing {
        resumeAudio()
      }
      let audioTime = audio.currentTime().seconds
      if audioTime.isFinite, abs(audioTime - videoTime) > 0.35 {
        audio.seek(
          to: CMTime(seconds: videoTime, preferredTimescale: 600),
          toleranceBefore: CMTime(seconds: 0.05, preferredTimescale: 600),
          toleranceAfter: CMTime(seconds: 0.05, preferredTimescale: 600),
          completionHandler: { _ in }
        )
      }
    } else if audio.timeControlStatus == .playing {
      audio.pause()
    }
  }

  private func install(url: String) {
    guard let mediaURL = URL(string: url), !url.isEmpty else {
      onError?("播放地址为空")
      return
    }
    statusObservation?.invalidate()
    bufferObservation?.invalidate()
    keepUpObservation?.invalidate()
    loadWatchdog?.cancel()
    loadWatchdog = nil
    if let observer = endObserver {
      NotificationCenter.default.removeObserver(observer)
      endObserver = nil
    }
    resetSpeed()
    publish(.buffering)
    installStartedAt = O11A1Trace.now
    loggedPlaying = false
    lastBufferEmpty = nil
    lastKeepUp = nil
    O11A1Trace.mark("media", "\(traceName) install host=\(mediaURL.host ?? "?") startAt=\(String(format: "%.1f", startAt))")
    let asset = mediaAsset(for: mediaURL, contentType: "video/mp4")
    let item = AVPlayerItem(asset: asset)
    item.preferredForwardBufferDuration = 2
    let watchdog = DispatchWorkItem { [weak self] in
      guard let self = self, self.player.currentItem === item,
            item.status != .readyToPlay else { return }
      O11A1Trace.mark("media", "\(self.traceName) load watchdog timeout")
      if self.canFallbackFromProxy(url) {
        self.disableProxy = true
        O11A1Trace.mark(
          "media", "\(self.traceName) proxy timeout, retry direct")
        self.install(url: url)
        return
      }
      if !self.backupURLs.isEmpty {
        let next = self.backupURLs.removeFirst()
        self.install(url: next)
      } else {
        self.isPreparingStart = false
        self.onPreparedForPlayback = nil
        self.onError?("连接超时，请重试")
      }
    }
    loadWatchdog = watchdog
    DispatchQueue.main.asyncAfter(deadline: .now() + 30, execute: watchdog)
    let diagnose = DispatchWorkItem { [weak self, weak item] in
      guard let self = self, let item = item,
            self.player.currentItem === item else { return }
      let error = item.error.map {
        "\(($0 as NSError).domain)/\(($0 as NSError).code) \($0.localizedDescription)"
      } ?? "-"
      let audio = self.audioItem.map {
        "\($0.status.rawValue)/\($0.error?.localizedDescription ?? "-")"
      } ?? "none"
      O11A1Trace.mark(
        "media",
        "\(self.traceName) diag item=\(item.status.rawValue) err=\(error) tcs=\(self.player.timeControlStatus.rawValue) wait=\(self.player.reasonForWaitingToPlay?.rawValue ?? "-") audio=\(audio)")
    }
    DispatchQueue.main.asyncAfter(deadline: .now() + 10, execute: diagnose)
    statusObservation = item.observe(\.status, options: [.new, .initial]) { [weak self] observed, _ in
      guard let self = self else { return }
      if observed.status == .readyToPlay {
        O11A1Trace.mark(
          "media",
          "\(self.traceName) ready duration=\(String(format: "%.1f", observed.duration.seconds)) \(O11A1Trace.since(self.installStartedAt))")
        self.loadWatchdog?.cancel()
        self.loadWatchdog = nil
        if let event = observed.accessLog()?.events.last {
          O11A1Trace.mark(
            "media",
            "\(self.traceName) accessLog bytes=\(event.numberOfBytesTransferred) bitrate=\(Int(event.observedBitrate)) server=\(event.serverAddress ?? "-")")
        }
        DispatchQueue.main.async {
          self.publish(.buffering)
          var start = self.startAt
          let duration = observed.duration.seconds
          if duration.isFinite, duration > 0 {
            start = min(start, max(0, duration - 0.5))
          }
          self.startAt = 0
          let finish = {
            guard self.player.currentItem === item else { return }
            self.isPreparingStart = false
            let prepared = self.onPreparedForPlayback
            self.onPreparedForPlayback = nil
            prepared?()
            self.onReady?()
            if self.userPaused {
              self.player.pause()
              self.publish(.idle)
            } else if self.shouldAutoplay {
              self.player.play()
            }
          }
          if start > 0 {
            self.player.seek(
              to: CMTime(seconds: start, preferredTimescale: 600),
              toleranceBefore: CMTime(seconds: 0.3, preferredTimescale: 600),
              toleranceAfter: CMTime(seconds: 0.3, preferredTimescale: 600)
            ) { _ in
              DispatchQueue.main.async(execute: finish)
            }
          } else {
            finish()
          }
        }
      } else if observed.status == .failed {
        let error = observed.error.map {
          "\(($0 as NSError).domain)/\(($0 as NSError).code) \($0.localizedDescription)"
        } ?? "?"
        O11A1Trace.mark(
          "media",
          "\(self.traceName) failed \(O11A1Trace.since(self.installStartedAt)) \(error)")
        if let event = observed.errorLog()?.events.last {
          O11A1Trace.mark(
            "media",
            "\(self.traceName) errorLog \(event.errorStatusCode) \(event.errorDomain) \(event.errorComment ?? "-")")
        }
        self.loadWatchdog?.cancel()
        self.loadWatchdog = nil
        DispatchQueue.main.async {
          self.publish(.idle)
          if self.canFallbackFromProxy(url) {
            self.disableProxy = true
            O11A1Trace.mark(
              "media", "\(self.traceName) proxy failed, retry direct")
            self.install(url: url)
            return
          }
          if !self.backupURLs.isEmpty {
            let next = self.backupURLs.removeFirst()
            O11A1Trace.mark("media", "\(self.traceName) retry backup host=\(URL(string: next)?.host ?? "?")")
            self.install(url: next)
          } else {
            self.isPreparingStart = false
            self.onPreparedForPlayback = nil
            self.onError?(observed.error?.localizedDescription ?? "播放失败")
          }
        }
      }
    }
    bufferObservation = item.observe(\.isPlaybackBufferEmpty, options: [.new]) {
      [weak self] observed, _ in
      DispatchQueue.main.async {
        guard let self = self, let current = self.player.currentItem,
              current === observed else { return }
        let empty = observed.isPlaybackBufferEmpty
        guard empty != self.lastBufferEmpty else { return }
        self.lastBufferEmpty = empty
        O11A1Trace.mark(
          "media",
          "\(self.traceName) bufferEmpty=\(empty) \(O11A1Trace.since(self.installStartedAt))")
      }
    }
    keepUpObservation = item.observe(\.isPlaybackLikelyToKeepUp, options: [.new]) {
      [weak self] observed, _ in
      DispatchQueue.main.async {
        guard let self = self, let current = self.player.currentItem,
              current === observed else { return }
        let keepUp = observed.isPlaybackLikelyToKeepUp
        guard keepUp != self.lastKeepUp else { return }
        self.lastKeepUp = keepUp
        O11A1Trace.mark(
          "media",
          "\(self.traceName) keepUp=\(keepUp) \(O11A1Trace.since(self.installStartedAt))")
      }
    }
    endObserver = NotificationCenter.default.addObserver(
      forName: .AVPlayerItemDidPlayToEndTime,
      object: item,
      queue: .main
    ) { [weak self] _ in
      guard let self = self else { return }
      if self.loop {
        self.player.seek(to: .zero)
        self.audioPlayer?.seek(to: .zero)
        self.player.play()
        self.resumeAudio()
      } else {
        self.audioPlayer?.pause()
        self.onEnd?()
      }
    }
    player.replaceCurrentItem(with: item)
    if shouldAutoplay, startAt <= 0.01 {
      player.playImmediately(atRate: 1)
    } else {
      // Never let AVPlayer run from zero while a resume seek is pending.
      player.pause()
    }
    player.isMuted = wantsSeparateAudio ? true : wantsMuted
    if !shouldAutoplay {
      player.pause()
    }
  }

  private func addPeriodicObserver() {
    let interval = CMTime(seconds: 0.25, preferredTimescale: 600)
    timeObserver = player.addPeriodicTimeObserver(forInterval: interval, queue: .main) { [weak self] time in
      guard let self = self else { return }
      let seconds = time.seconds.isFinite ? time.seconds : 0
      self.onTime?(seconds, self.duration)
      self.onPlaying?(self.player.timeControlStatus == .playing)
      self.syncAudio(videoTime: seconds)
    }
    rateObservation = player.observe(\.timeControlStatus, options: [.new]) { [weak self] player, _ in
      DispatchQueue.main.async {
        guard let self = self else { return }
        if player.timeControlStatus == .playing,
           player.currentItem?.status == .readyToPlay,
           !self.loggedPlaying {
          self.loggedPlaying = true
          O11A1Trace.mark(
            "media",
            "\(self.traceName) playbackStarted \(O11A1Trace.since(self.installStartedAt))")
        }
        self.onPlaying?(player.timeControlStatus == .playing)
        self.refreshLoadPhase()
      }
    }
  }

  func refreshLoadStatus() {
    refreshLoadPhase()
  }

  private func refreshLoadPhase() {
    guard let item = player.currentItem else {
      if loadPhase != .idle { publish(.idle) }
      return
    }
    switch player.timeControlStatus {
    case .playing:
      if loadPhase != .playing { publish(.playing) }
    case .waitingToPlayAtSpecifiedRate:
      publish(item.status == .readyToPlay ? .buffering : .connecting)
    case .paused:
      if item.status != .readyToPlay {
        if loadPhase != .connecting { publish(.connecting) }
      } else if loadPhase == .buffering || loadPhase == .connecting {
        publish(.idle)
      }
    @unknown default:
      break
    }
  }

  private func publish(_ phase: VideoLoadStatus.Phase) {
    loadPhase = phase
    if phase == .buffering {
      startSpeedTimer()
    } else {
      stopSpeedTimer()
    }
    let speed = phase == .buffering ? smoothedSpeed : 0
    onLoadStatus?(VideoLoadStatus(phase: phase, bytesPerSecond: speed))
  }

  private func resetSpeed() {
    stopSpeedTimer()
    lastBytes = 0
    hasBytesSample = false
    lastSpeedSample = 0
    smoothedSpeed = 0
  }

  private func startSpeedTimer() {
    guard speedTimer == nil else { return }
    let timer = Timer(timeInterval: 0.5, repeats: true) { [weak self] _ in
      self?.sampleSpeed()
    }
    RunLoop.main.add(timer, forMode: .common)
    speedTimer = timer
    sampleSpeed()
  }

  private func stopSpeedTimer() {
    speedTimer?.invalidate()
    speedTimer = nil
  }

  private func sampleSpeed() {
    guard loadPhase == .buffering, let item = player.currentItem else { return }
    let now = CACurrentMediaTime()
    var instant: Double = 0
    if let event = item.accessLog()?.events.last {
      let bytes = Double(event.numberOfBytesTransferred)
      if bytes > 0 {
        if hasBytesSample, now > lastSpeedSample, bytes >= lastBytes {
          instant = (bytes - lastBytes) / (now - lastSpeedSample)
        }
        lastBytes = bytes
        hasBytesSample = true
      }
      if instant <= 0, event.observedBitrate > 0 {
        instant = Double(event.observedBitrate) / 8.0
      }
    }
    lastSpeedSample = now
    if instant > 0 {
      smoothedSpeed = smoothedSpeed > 0
        ? smoothedSpeed * 0.62 + instant * 0.38
        : instant
    }
    onLoadStatus?(VideoLoadStatus(phase: loadPhase, bytesPerSecond: smoothedSpeed))
  }

  func play() {
    userPaused = false
    shouldAutoplay = true
    player.play()
    if audioPlayer?.currentItem?.status == .readyToPlay {
      audioPlayer?.play()
    }
  }

  /// Runs immediately when no resume seek is pending, otherwise after the
  /// initial seek has landed. Used by the handoff player so it never starts
  /// from zero before the saved position is applied.
  func whenPrepared(_ completion: @escaping () -> Void) {
    if isPreparingStart {
      onPreparedForPlayback = completion
    } else {
      completion()
    }
  }

  func pause() {
    userPaused = true
    shouldAutoplay = false
    player.pause()
    audioPlayer?.pause()
  }

  /// Freeze the picture for an interactive scrub without recording a user
  /// pause. The matching play() resumes exactly as playback was before.
  func pauseForSeek() {
    player.pause()
    audioPlayer?.pause()
  }

  func toggle() {
    if isPlaying { pause() } else { play() }
  }

  func seek(to seconds: Double, resume: Bool = true, tolerance: Double = 0,
            completion: (() -> Void)? = nil) {
    let target = CMTime(seconds: max(0, seconds), preferredTimescale: 600)
    let slack = CMTime(seconds: max(0, tolerance), preferredTimescale: 600)
    let wasPlaying = isPlaying || player.rate > 0.01
    player.seek(to: target, toleranceBefore: slack, toleranceAfter: slack) { [weak self] _ in
      guard let self = self else {
        completion?()
        return
      }
      if resume, wasPlaying {
        self.player.play()
        self.resumeAudio()
      }
      completion?()
    }
    audioPlayer?.seek(
      to: target,
      toleranceBefore: CMTime(seconds: 0.05, preferredTimescale: 600),
      toleranceAfter: CMTime(seconds: 0.05, preferredTimescale: 600),
      completionHandler: { _ in }
    )
  }

  func setRate(_ rate: Float) {
    let value = max(0.1, min(4.0, rate))
    if player.timeControlStatus == .playing || player.rate > 0.01 {
      player.rate = value
      if audioPlayer?.timeControlStatus == .playing {
        audioPlayer?.rate = value
      }
    }
  }

  func setLoop(_ value: Bool) {
    loop = value
  }

  func setMuted(_ muted: Bool) {
    wantsMuted = muted
    player.isMuted = wantsSeparateAudio ? true : muted
    audioPlayer?.isMuted = muted
  }

  func enablePiP() {
    guard AVPictureInPictureController.isPictureInPictureSupported(),
          pipController == nil else { return }
    guard let controller = AVPictureInPictureController(playerLayer: playerLayer) else { return }
    let delegate = PictureInPictureDelegate(engine: self)
    controller.delegate = delegate
    controller.canStartPictureInPictureAutomaticallyFromInline = true
    pipController = controller
    pipDelegate = delegate
  }

  func startPipIfPossible() {
    startPipNow()
  }

  @discardableResult
  func startPipNow(requirePlaying: Bool = true) -> Bool {
    guard let controller = pipController,
          !requirePlaying || isPlaying,
          !controller.isPictureInPictureActive,
          controller.isPictureInPicturePossible else { return false }
    controller.startPictureInPicture()
    return true
  }

  var isPipActive: Bool {
    return pipController?.isPictureInPictureActive ?? false
  }

  func stopPipForRestore() {
    guard let controller = pipController, controller.isPictureInPictureActive else { return }
    restoringProgrammatically = true
    controller.stopPictureInPicture()
  }

  func stopPip() {
    guard let controller = pipController, controller.isPictureInPictureActive else { return }
    controller.stopPictureInPicture()
  }

  func stop() {
    player.pause()
    player.replaceCurrentItem(with: nil)
    teardownAudio()
    shouldAutoplay = false
    isPreparingStart = false
    onPreparedForPlayback = nil
    resetSpeed()
    publish(.idle)
  }

  fileprivate func pipWillRestore() {
    restoringFromPip = true
    onPipRestore?()
  }

  fileprivate func pipDidStop() {
    if restoringProgrammatically {
      restoringProgrammatically = false
      onPipRestore?()
      return
    }
    let restoring = restoringFromPip
    restoringFromPip = false
    if restoring {
      onPipRestore?()
      return
    }
    DispatchQueue.main.asyncAfter(deadline: .now() + 0.2) { [weak self] in
      self?.onPipClose?()
    }
  }

  fileprivate func pipDidStart() {
    onPipStart?()
  }

  fileprivate func pipFailed(_ message: String) {
    onError?(message)
  }
}

private final class PictureInPictureDelegate: NSObject, AVPictureInPictureControllerDelegate {
  weak var engine: VideoEngine?

  init(engine: VideoEngine) {
    self.engine = engine
  }

  func pictureInPictureControllerDidStartPictureInPicture(_ pictureInPictureController: AVPictureInPictureController) {
    engine?.pipDidStart()
  }

  func pictureInPictureController(
    _ pictureInPictureController: AVPictureInPictureController,
    failedToStartPictureInPictureWithError error: Error
  ) {
    engine?.pipFailed(error.localizedDescription)
  }

  func pictureInPictureController(
    _ pictureInPictureController: AVPictureInPictureController,
    restoreUserInterfaceForPictureInPictureStopWithCompletionHandler completionHandler: @escaping (Bool) -> Void
  ) {
    engine?.pipWillRestore()
    completionHandler(true)
  }

  func pictureInPictureControllerDidStopPictureInPicture(_ pictureInPictureController: AVPictureInPictureController) {
    engine?.pipDidStop()
  }
}
