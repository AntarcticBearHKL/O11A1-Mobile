import Foundation
import AVFoundation
import QuartzCore

/// Serves Bilibili media to AVPlayer through AVAssetResourceLoader.
///
/// AVPlayer asks for arbitrary byte ranges: often the tail first to find the
/// index, then the head, then the area around the playhead. This loader keeps
/// a 1MB block cache per asset and answers every request with exactly the
/// bytes AVPlayer asked for. Missing blocks are downloaded with parallel HTTP
/// range requests. Open-ended requests stream block by block until EOF or
/// cancellation; `finishLoading()` is only called when the whole request is
/// complete. That is the difference from the old windowed version, which
/// finished an open-ended request after one window and made AVPlayer read the
/// file sequentially.
final class O11A1MediaLoader: NSObject, AVAssetResourceLoaderDelegate, URLSessionTaskDelegate {

  static let shared = O11A1MediaLoader()
  /// Kept for old call sites. Preview, preload, player and upgrade now share
  /// one block cache and one global connection budget.
  static let priority = shared

  private let blockSize: Int64 = 1024 * 1024
  private let maxConnections = 6
  private let stateQueue = DispatchQueue(label: "o11a1.media.loader.state")
  private let scheduleQueue = DispatchQueue(label: "o11a1.media.loader.schedule")
  private let lock = NSLock()

  private final class AssetInfo {
    let url: URL
    let headers: [String: String]
    let uti: String
    private var priorityValue: Int
    var total: Int64 = 0
    var blocks: [Int64: Data] = [:]
    var inflight: [Int64: [(Result<Data, Error>) -> Void]] = [:]
    var bytesPerSecond: Double = 0
    var lastBytesAt: CFTimeInterval = 0
    var receivedBytes: Double = 0
    let statLock = NSLock()

    init(url: URL, headers: [String: String], contentType: String, priority: Int) {
      self.url = url
      self.headers = headers
      self.priorityValue = priority
      // AVAssetResourceLoadingContentInformationRequest.contentType is a UTI,
      // not a MIME type.
      self.uti = contentType.hasPrefix("audio")
        ? "public.mpeg-4-audio" : "public.mpeg-4"
    }

    var priority: Int {
      statLock.lock()
      defer { statLock.unlock() }
      return priorityValue
    }

    /// 0 is the current/player asset, 1 is preload. An asset that becomes
    /// current is promoted and never demoted again.
    func promote(to value: Int) {
      statLock.lock()
      priorityValue = min(priorityValue, value)
      statLock.unlock()
    }

    func record(bytes: Int) {
      guard bytes > 0 else { return }
      statLock.lock()
      let now = CACurrentMediaTime()
      if lastBytesAt > 0 {
        let elapsed = now - lastBytesAt
        if elapsed > 0.04 {
          let instant = Double(bytes) / elapsed
          bytesPerSecond = bytesPerSecond > 0
            ? bytesPerSecond * 0.6 + instant * 0.4 : instant
        }
      }
      lastBytesAt = now
      receivedBytes += Double(bytes)
      statLock.unlock()
    }
  }

  private final class RequestContext {
    let request: AVAssetResourceLoadingRequest
    let asset: AssetInfo
    var range = ""
    var startedAt = CACurrentMediaTime()
    var finished = false
    var cancelled = false
    var infoDone = true
    var dataDone = true
    var respondedBytes = 0

    init(request: AVAssetResourceLoadingRequest, asset: AssetInfo) {
      self.request = request
      self.asset = asset
    }
  }

  /// Lets a task's completion handler read the task without capturing the
  /// variable that is being initialized by that handler.
  private final class TaskBox {
    var task: URLSessionDataTask?
  }

  private var assets: [String: AssetInfo] = [:]
  private var assetByURL: [String: String] = [:]
  private var requests: [ObjectIdentifier: RequestContext] = [:]
  private var taskMeta: [Int: (headers: [String: String], range: String?)] = [:]

  private var activeParts = 0
  private var pendingHigh: [() -> Void] = []
  private var pendingLow: [() -> Void] = []

  private lazy var session: URLSession = {
    let config = URLSessionConfiguration.default
    // A silent socket fails this request after 25s; there is no total-time
    // watchdog that kills a healthy, progressing transfer.
    config.timeoutIntervalForRequest = 25
    config.timeoutIntervalForResource = 3600
    config.requestCachePolicy = .reloadIgnoringLocalCacheData
    config.httpMaximumConnectionsPerHost = 6
    return URLSession(configuration: config, delegate: self, delegateQueue: nil)
  }()

  func asset(
    for url: URL,
    headers: [String: String],
    contentType: String,
    priority: Int = 0
  ) -> AVURLAsset {
    // One cache entry per original URL. Recreating a player for a video that
    // was just on screen reuses every block that has already been downloaded.
    let key = url.absoluteString
    lock.lock()
    let token: String
    if let existing = assetByURL[key], let info = assets[existing] {
      token = existing
      info.promote(to: priority)
    } else {
      token = UUID().uuidString.replacingOccurrences(of: "-", with: "")
      assets[token] = AssetInfo(
        url: url, headers: headers, contentType: contentType, priority: priority)
      assetByURL[key] = token
    }
    lock.unlock()
    var components = URLComponents()
    components.scheme = "o11a1media"
    components.host = "asset"
    let ext = contentType.hasPrefix("audio") ? "m4a" : "mp4"
    components.path = "/\(token).\(ext)"
    guard let customURL = components.url else {
      return AVURLAsset(url: url)
    }
    let asset = AVURLAsset(url: customURL, options: [
      "AVURLAssetOutOfBandMIMETypeKey": contentType,
    ])
    asset.resourceLoader.setDelegate(self, queue: stateQueue)
    return asset
  }

  private func assetInfo(for url: URL?) -> AssetInfo? {
    guard let url = url, url.scheme == "o11a1media" else { return nil }
    let token = url.deletingPathExtension().lastPathComponent
    guard !token.isEmpty else { return nil }
    lock.lock()
    defer { lock.unlock() }
    return assets[token]
  }

  func speed(for url: String) -> Double? {
    guard !url.isEmpty else { return nil }
    lock.lock()
    let infos = assets.values.filter { $0.url.absoluteString == url }
    lock.unlock()
    var best: Double = 0
    for info in infos {
      info.statLock.lock()
      best = max(best, info.bytesPerSecond)
      info.statLock.unlock()
    }
    return best > 0 ? best : nil
  }

  func bytes(for url: String) -> Double {
    guard !url.isEmpty else { return 0 }
    lock.lock()
    let infos = assets.values.filter { $0.url.absoluteString == url }
    lock.unlock()
    var total: Double = 0
    for info in infos {
      info.statLock.lock()
      total += info.receivedBytes
      info.statLock.unlock()
    }
    return total
  }

  // MARK: - AVAssetResourceLoaderDelegate

  func resourceLoader(
    _ resourceLoader: AVAssetResourceLoader,
    shouldWaitForLoadingOfRequestedResource loadingRequest: AVAssetResourceLoadingRequest
  ) -> Bool {
    guard let info = assetInfo(for: loadingRequest.request.url) else { return false }
    let context = RequestContext(request: loadingRequest, asset: info)
    requests[ObjectIdentifier(loadingRequest)] = context
    begin(context)
    return true
  }

  func resourceLoader(
    _ resourceLoader: AVAssetResourceLoader,
    didCancel loadingRequest: AVAssetResourceLoadingRequest
  ) {
    guard let context = requests.removeValue(
      forKey: ObjectIdentifier(loadingRequest)) else { return }
    context.cancelled = true
  }

  private func begin(_ context: RequestContext) {
    let request = context.request
    context.infoDone = request.contentInformationRequest == nil
    context.dataDone = request.dataRequest == nil
    O11A1Trace.mark(
      "loader",
      "begin info=\(request.contentInformationRequest != nil) " +
      "data=\(request.dataRequest != nil) " +
      "off=\(request.dataRequest?.requestedOffset ?? -1) " +
      "len=\(request.dataRequest?.requestedLength ?? -1) " +
      "open=\(request.dataRequest?.requestsAllDataToEndOfResource ?? false)")
    if let infoRequest = request.contentInformationRequest {
      loadContentInfo(context, infoRequest)
    }
    if let dataRequest = request.dataRequest {
      serveData(context, dataRequest)
    }
    if context.infoDone, context.dataDone { finish(context) }
  }

  private func maybeFinish(_ context: RequestContext) {
    guard !context.finished, context.infoDone, context.dataDone else { return }
    finish(context)
  }

  private func completeData(_ context: RequestContext) {
    context.dataDone = true
    maybeFinish(context)
  }

  // MARK: - Content information

  private func loadContentInfo(
    _ context: RequestContext,
    _ infoRequest: AVAssetResourceLoadingContentInformationRequest
  ) {
    let info = context.asset
    if info.total > 0 {
      infoRequest.contentType = info.uti
      infoRequest.contentLength = info.total
      infoRequest.isByteRangeAccessSupported = true
      context.infoDone = true
      maybeFinish(context)
      return
    }
    // Ask for the headers first. A HEAD response gives the real total without
    // priming AVPlayer with the first megabyte, which otherwise makes it read
    // the whole file sequentially instead of jumping to the index.
    var head = makeRequest(info)
    head.httpMethod = "HEAD"
    context.range = "HEAD (info)"
    schedulePart(priority: info.priority) { [weak self] in
      guard let self = self else { return }
      let box = TaskBox()
      box.task = self.session.dataTask(with: head) {
        [weak self] _, response, error in
        guard let self = self else { return }
        if let task = box.task { self.unregister(task) }
        self.partFinished()
        self.stateQueue.async {
          guard !context.cancelled, !context.finished else { return }
          if let http = response as? HTTPURLResponse,
             http.statusCode < 400, http.expectedContentLength > 0 {
            let total = http.expectedContentLength
            O11A1Trace.mark(
              "loader",
              "info head status=\(http.statusCode) total=\(total) " +
              "ranges=\(http.value(forHTTPHeaderField: "Accept-Ranges") ?? "-")")
            info.total = total
            infoRequest.contentType = info.uti
            infoRequest.contentLength = total
            infoRequest.isByteRangeAccessSupported = true
            context.infoDone = true
            self.maybeFinish(context)
            return
          }
          O11A1Trace.mark(
            "loader",
            "info head failed status=\((response as? HTTPURLResponse)?.statusCode ?? 0) " +
            "err=\(error?.localizedDescription ?? "-"); fallback block 0")
          self.loadContentInfoFromBlock(context, infoRequest)
        }
      }
      if let task = box.task {
        self.register(
          task: task, headers: info.headers,
          range: head.value(forHTTPHeaderField: "Range"))
        task.resume()
      }
    }
  }

  private func loadContentInfoFromBlock(
    _ context: RequestContext,
    _ infoRequest: AVAssetResourceLoadingContentInformationRequest
  ) {
    let info = context.asset
    context.range = "block 0 (info)"
    fetchBlock(info, index: 0) { [weak self] result in
      guard let self = self else { return }
      guard !context.cancelled, !context.finished else { return }
      switch result {
      case .failure(let error):
        if context.request.dataRequest == nil {
          self.finish(context, error: error)
        } else {
          context.infoDone = true
          self.maybeFinish(context)
        }
      case .success(let data):
        O11A1Trace.mark(
          "loader",
          "info block=\(data.count) total=\(info.total) " +
          "hasData=\(context.request.dataRequest != nil)")
        if info.total > 0 {
          infoRequest.contentType = info.uti
          infoRequest.contentLength = info.total
          infoRequest.isByteRangeAccessSupported = true
          context.infoDone = true
          self.maybeFinish(context)
        } else {
          self.finish(context, error: NSError(
            domain: "O11A1MediaLoader", code: -14,
            userInfo: [NSLocalizedDescriptionKey: "media total unknown"]))
        }
      }
    }
  }

  // MARK: - Data requests

  private func serveData(
    _ context: RequestContext,
    _ dataRequest: AVAssetResourceLoadingDataRequest
  ) {
    let offset = max(0, dataRequest.requestedOffset)
    let length = Int64(max(0, dataRequest.requestedLength))
    let openEnded = dataRequest.requestsAllDataToEndOfResource || length <= 0
    if openEnded {
      stream(context, dataRequest, from: offset)
    } else {
      fetchRange(
        context, dataRequest, from: offset,
        to: offset + length - 1)
    }
  }

  /// Serve `bytes=A-` as one continuous response. AVPlayer keeps this request
  /// open and cancels it when it has what it needs.
  private func stream(
    _ context: RequestContext,
    _ dataRequest: AVAssetResourceLoadingDataRequest,
    from start: Int64
  ) {
    let info = context.asset
    var next = start

    func step() {
      guard !context.cancelled, !context.finished else { return }
      if info.total > 0, next >= info.total {
        completeData(context)
        return
      }
      let index = next / blockSize
      fetchBlock(info, index: index) { result in
        // fetchBlock calls back on stateQueue.
        guard !context.cancelled, !context.finished else { return }
        switch result {
        case .failure(let error):
          self.finish(context, error: error)
        case .success(let data):
          let blockStart = index * self.blockSize
          let begin = Int(next - blockStart)
          if data.isEmpty || begin < 0 || begin >= data.count {
            self.completeData(context)
            return
          }
          let slice = data.subdata(in: begin..<data.count)
          if !slice.isEmpty {
            context.respondedBytes += slice.count
            dataRequest.respond(with: slice)
          }
          next = blockStart + Int64(data.count)
          if data.count < Int(self.blockSize) {
            self.completeData(context)
          } else {
            self.stateQueue.async { step() }
          }
        }
      }
    }
    stateQueue.async { step() }
  }

  /// Serve a bounded `bytes=A-B` in one response after its blocks are ready.
  private func fetchRange(
    _ context: RequestContext,
    _ dataRequest: AVAssetResourceLoadingDataRequest,
    from: Int64,
    to: Int64
  ) {
    let info = context.asset
    var end = to
    if info.total > 0 { end = min(end, info.total - 1) }
    guard end >= from else {
      completeData(context)
      return
    }
    let first = from / blockSize
    let last = end / blockSize
    let group = DispatchGroup()
    var blocks: [Int64: Data] = [:]
    var failure: Error?

    for index in first...last {
      group.enter()
      fetchBlock(info, index: index) { result in
        switch result {
        case .success(let data):
          blocks[index] = data
        case .failure(let error):
          if failure == nil { failure = error }
        }
        group.leave()
      }
    }
    group.notify(queue: stateQueue) {
      guard !context.cancelled, !context.finished else { return }
      if let error = failure {
        self.finish(context, error: error)
        return
      }
      var output = Data()
      for index in first...last {
        guard let data = blocks[index] else {
          self.finish(context, error: NSError(
            domain: "O11A1MediaLoader", code: -10,
            userInfo: [NSLocalizedDescriptionKey: "block missing"]))
          return
        }
        let blockStart = index * self.blockSize
        let sliceStart = max(from, blockStart)
        let sliceEnd = min(end, blockStart + Int64(data.count) - 1)
        if sliceEnd >= sliceStart, !data.isEmpty {
          let start = Int(sliceStart - blockStart)
          let sliceFinish = Int(sliceEnd - blockStart) + 1
          output.append(data.subdata(in: start..<sliceFinish))
        }
      }
      if output.isEmpty {
        self.completeData(context)
        return
      }
      context.respondedBytes += output.count
      dataRequest.respond(with: output)
      self.completeData(context)
    }
  }

  // MARK: - Block cache

  private func fetchBlock(
    _ info: AssetInfo,
    index: Int64,
    completion: @escaping (Result<Data, Error>) -> Void
  ) {
    if let data = info.blocks[index] {
      completion(.success(data))
      return
    }
    if var waiters = info.inflight[index] {
      waiters.append(completion)
      info.inflight[index] = waiters
      return
    }
    let start = index * blockSize
    if info.total > 0, start >= info.total {
      completion(.success(Data()))
      return
    }
    info.inflight[index] = [completion]
    var end = start + blockSize - 1
    if info.total > 0 { end = min(end, info.total - 1) }
    fetchBlockParts(info, index: index, start: start, end: end)
  }

  private func fetchBlockParts(
    _ info: AssetInfo,
    index: Int64,
    start: Int64,
    end: Int64
  ) {
    let total = end - start + 1
    let parts = total > 1 ? 2 : 1
    let partSize = max(1, total / Int64(parts))
    let group = DispatchGroup()
    let partLock = NSLock()
    var data: [Int: Data] = [:]
    var failure: Error?

    for part in 0..<parts {
      let partStart = start + Int64(part) * partSize
      let partEnd = part == parts - 1
        ? end : min(end, partStart + partSize - 1)
      group.enter()
      startPart(info, start: partStart, end: partEnd) { result in
        partLock.lock()
        switch result {
        case .success(let value):
          data[part] = value
        case .failure(let error):
          if failure == nil { failure = error }
        }
        partLock.unlock()
        group.leave()
      }
    }
    group.notify(queue: stateQueue) {
      if let failure = failure {
        self.completeBlock(info, index: index, result: .failure(failure))
        return
      }
      var combined = Data()
      for part in 0..<parts {
        guard let value = data[part] else {
          self.completeBlock(info, index: index, result: .failure(NSError(
            domain: "O11A1MediaLoader", code: -11,
            userInfo: [NSLocalizedDescriptionKey: "part missing"])))
          return
        }
        combined.append(value)
      }
      self.completeBlock(info, index: index, result: .success(combined))
    }
  }

  private func completeBlock(
    _ info: AssetInfo,
    index: Int64,
    result: Result<Data, Error>
  ) {
    let waiters = info.inflight.removeValue(forKey: index) ?? []
    if case .success(let data) = result {
      info.blocks[index] = data
    }
    for waiter in waiters { waiter(result) }
  }

  // MARK: - HTTP

  private func makeRequest(_ info: AssetInfo) -> URLRequest {
    var request = URLRequest(url: info.url)
    request.httpMethod = "GET"
    for (key, value) in info.headers {
      request.setValue(value, forHTTPHeaderField: key)
    }
    request.setValue("identity", forHTTPHeaderField: "Accept-Encoding")
    return request
  }

  private func startPart(
    _ info: AssetInfo,
    start: Int64,
    end: Int64,
    completion: @escaping (Result<Data, Error>) -> Void
  ) {
    schedulePart(priority: info.priority) { [weak self] in
      guard let self = self else {
        completion(.failure(NSError(
          domain: "O11A1MediaLoader", code: -12,
          userInfo: [NSLocalizedDescriptionKey: "loader gone"])))
        return
      }
      var request = self.makeRequest(info)
      request.setValue(
        "bytes=\(start)-\(end)", forHTTPHeaderField: "Range")
      let box = TaskBox()
      box.task = self.session.dataTask(with: request) {
        [weak self] data, response, error in
        guard let self = self else { return }
        if let task = box.task { self.unregister(task) }
        self.partFinished()
        if let error = error {
          completion(.failure(error))
          return
        }
        guard let http = response as? HTTPURLResponse else {
          completion(.failure(NSError(
            domain: "O11A1MediaLoader", code: -13,
            userInfo: [NSLocalizedDescriptionKey: "no HTTP response"])))
          return
        }
        guard http.statusCode == 206 || http.statusCode == 200 else {
          completion(.failure(NSError(
            domain: "O11A1MediaLoader", code: http.statusCode,
            userInfo: [NSLocalizedDescriptionKey: "media HTTP \(http.statusCode)"])))
          return
        }
        guard http.statusCode != 200 || start == 0 else {
          completion(.failure(NSError(
            domain: "O11A1MediaLoader", code: 200,
            userInfo: [NSLocalizedDescriptionKey: "server ignored byte range"])))
          return
        }
        if let range = http.value(forHTTPHeaderField: "Content-Range"),
           let value = range.split(separator: "/").last,
           let parsed = Int64(value), parsed > 0 {
          self.stateQueue.async {
            if info.total <= 0 { info.total = parsed }
          }
        }
        if info.total <= 0, start == 0 {
          O11A1Trace.mark(
            "loader",
            "part first status=\(http.statusCode) " +
            "cr=\(http.value(forHTTPHeaderField: "Content-Range") ?? "-") " +
            "expected=\(http.expectedContentLength)")
        }
        var payload = data ?? Data()
        if http.statusCode == 200 {
          let expected = Int(end - start + 1)
          if payload.count > expected {
            payload = Data(payload.prefix(expected))
          }
        }
        info.record(bytes: payload.count)
        completion(.success(payload))
      }
      if let task = box.task {
        self.register(
          task: task, headers: info.headers,
          range: request.value(forHTTPHeaderField: "Range"))
        task.resume()
      }
    }
  }

  private func schedulePart(
    priority: Int,
    _ start: @escaping () -> Void
  ) {
    scheduleQueue.async {
      if self.activeParts < self.maxConnections {
        self.activeParts += 1
        start()
      } else if priority > 0 {
        self.pendingLow.append(start)
      } else {
        self.pendingHigh.append(start)
      }
    }
  }

  private func partFinished() {
    scheduleQueue.async {
      if let next = self.pendingHigh.first {
        self.pendingHigh.removeFirst()
        next()
      } else if let next = self.pendingLow.first {
        self.pendingLow.removeFirst()
        next()
      } else {
        self.activeParts -= 1
      }
    }
  }

  private func register(
    task: URLSessionTask,
    headers: [String: String],
    range: String?
  ) {
    lock.lock()
    taskMeta[task.taskIdentifier] = (headers, range)
    lock.unlock()
  }

  private func unregister(_ task: URLSessionTask) {
    lock.lock()
    taskMeta.removeValue(forKey: task.taskIdentifier)
    lock.unlock()
  }

  func urlSession(
    _ session: URLSession,
    task: URLSessionTask,
    willPerformHTTPRedirection response: HTTPURLResponse,
    newRequest request: URLRequest,
    completionHandler: @escaping (URLRequest?) -> Void
  ) {
    lock.lock()
    let meta = taskMeta[task.taskIdentifier]
    lock.unlock()
    guard let meta = meta else {
      completionHandler(request)
      return
    }
    var updated = request
    for (key, value) in meta.headers {
      updated.setValue(value, forHTTPHeaderField: key)
    }
    if let range = meta.range {
      updated.setValue(range, forHTTPHeaderField: "Range")
    }
    completionHandler(updated)
  }

  // MARK: - Finish

  private func finish(_ context: RequestContext, error: Error? = nil) {
    guard !context.finished else { return }
    context.finished = true
    requests.removeValue(forKey: ObjectIdentifier(context.request))
    let elapsed = Int((CACurrentMediaTime() - context.startedAt) * 1000)
    O11A1Trace.mark(
      "loader",
      "done range=\(context.range.isEmpty ? "-" : context.range) " +
      "\(elapsed)ms total=\(context.asset.total) " +
      "sent=\(context.respondedBytes) " +
      "err=\(error?.localizedDescription ?? "-")")
    if context.cancelled { return }
    if let error = error {
      NSLog(
        "[O11A1] media failed %@ %@",
        context.asset.url.host ?? "?", error.localizedDescription)
      context.request.finishLoading(with: error)
    } else {
      context.request.finishLoading()
    }
  }
}
