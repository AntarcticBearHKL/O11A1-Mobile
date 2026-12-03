import Foundation
import AVFoundation
import QuartzCore

/// Streams Bilibili DASH media through AVAssetResourceLoader so every request
/// carries the account's Referer/User-Agent/Cookie headers. AVURLAsset's
/// private header option is not applied to all DASH segment requests on newer
/// iOS builds, which makes the CDN answer 403; the resource loader path always
/// adds them. Bytes are forwarded as they arrive, not buffered in full.
final class O11A1MediaLoader: NSObject, AVAssetResourceLoaderDelegate, URLSessionDataDelegate {

  static let shared = O11A1MediaLoader()
  /// The player gets its own loader instance, session and serial callback
  /// queue. Sharing them with the feed previews let a storm of small preview
  /// callbacks delay the first player range by several seconds.
  static let priority = O11A1MediaLoader()

  private final class AssetInfo {
    let url: URL
    let headers: [String: String]
    let uti: String
    var loggedStatus = false
    let lock = NSLock()
    var total: Int64 = 0
    var cacheStart: Int64 = -1
    var cache = Data()
    var bytesPerSecond: Double = 0
    var lastBytesAt: CFTimeInterval = 0
    var receivedBytes: Double = 0

    init(url: URL, headers: [String: String], contentType: String) {
      self.url = url
      self.headers = headers
      // AVAssetResourceLoadingContentInformationRequest.contentType is a UTI,
      // not a MIME type. Supplying "video/mp4" here makes AVPlayer reject the
      // whole asset on device.
      self.uti = contentType.hasPrefix("audio")
        ? "public.mpeg-4-audio" : "public.mpeg-4"
    }

    func record(bytes: Int) {
      guard bytes > 0 else { return }
      lock.lock()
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
      lock.unlock()
    }
  }

  private final class RequestContext {
    let request: AVAssetResourceLoadingRequest
    let asset: AssetInfo
    var task: URLSessionDataTask?
    var range: String?
    var logged = false
    var finished = false
    var startedAt = CACurrentMediaTime()
    var firstDataLogged = false
    var windowStart: Int64 = -1
    var windowRequestedOffset: Int64 = 0
    var windowRequestedLength: Int64 = 0
    var buffer = Data()
    var parts: [URLSessionDataTask] = []
    var partIDs: [Int] = []
    var partData: [Int: Data] = [:]
    var partResponses: [Int: HTTPURLResponse] = [:]
    var partsExpected = 0
    var partsDone = 0
    var isParallel = false

    init(request: AVAssetResourceLoadingRequest, asset: AssetInfo) {
      self.request = request
      self.asset = asset
    }
  }

  private let callbackQueue = DispatchQueue(label: "o11a1.media.loader")
  private let lock = NSLock()
  private var assets: [String: AssetInfo] = [:]
  private var contexts: [Int: RequestContext] = [:]

  private lazy var delegateQueue: OperationQueue = {
    let queue = OperationQueue()
    queue.name = "o11a1.media.loader.session"
    queue.maxConcurrentOperationCount = 1
    queue.underlyingQueue = callbackQueue
    return queue
  }()

  private lazy var session: URLSession = {
    let config = URLSessionConfiguration.default
    config.timeoutIntervalForRequest = 30
    config.timeoutIntervalForResource = 3600
    config.requestCachePolicy = .reloadIgnoringLocalCacheData
    config.httpMaximumConnectionsPerHost = 6
    return URLSession(configuration: config, delegate: self, delegateQueue: delegateQueue)
  }()

  /// Two range requests run at once for every 1MB window. This is the
  /// multi-connection download the old local proxy promised, now inside the
  /// resource loader so it works without a local HTTP server.
  private lazy var parallelSession: URLSession = {
    let config = URLSessionConfiguration.default
    config.timeoutIntervalForRequest = 30
    config.timeoutIntervalForResource = 3600
    config.requestCachePolicy = .reloadIgnoringLocalCacheData
    config.httpMaximumConnectionsPerHost = 4
    return URLSession(configuration: config)
  }()

  /// The player must never queue behind feed-preview and preload media
  /// requests. A separate loader instance gives the active video its own
  /// connections and callback queue.

  func asset(for url: URL, headers: [String: String], contentType: String) -> AVURLAsset {
    let token = UUID().uuidString.replacingOccurrences(of: "-", with: "")
    lock.lock()
    assets[token] = AssetInfo(url: url, headers: headers,
                              contentType: contentType)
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
    asset.resourceLoader.setDelegate(self, queue: callbackQueue)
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

  /// Live download rate for the original media URL, used by the loading HUD
  /// while AVPlayer has not produced an access log entry yet.
  func speed(for url: String) -> Double? {
    guard !url.isEmpty else { return nil }
    lock.lock()
    let infos = assets.values.filter { $0.url.absoluteString == url }
    lock.unlock()
    var best: Double = 0
    for info in infos {
      info.lock.lock()
      best = max(best, info.bytesPerSecond)
      info.lock.unlock()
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
      info.lock.lock()
      total += info.receivedBytes
      info.lock.unlock()
    }
    return total
  }

  func resourceLoader(
    _ resourceLoader: AVAssetResourceLoader,
    shouldWaitForLoadingOfRequestedResource loadingRequest: AVAssetResourceLoadingRequest
  ) -> Bool {
    guard let assetInfo = assetInfo(for: loadingRequest.request.url) else { return false }
    var request = URLRequest(url: assetInfo.url)
    for (key, value) in assetInfo.headers {
      request.setValue(value, forHTTPHeaderField: key)
    }
    let windowSize: Int64 = 1024 * 1024
    var range = "bytes=0-\(windowSize - 1)"
    var windowStart: Int64 = 0
    var windowRequestedOffset: Int64 = 0
    var windowRequestedLength: Int64 = 0
    if let dataRequest = loadingRequest.dataRequest {
      let offset = max(0, dataRequest.requestedOffset)
      let length = Int64(max(0, dataRequest.requestedLength))
      windowRequestedOffset = offset
      windowRequestedLength = length
      if !dataRequest.requestsAllDataToEndOfResource, length > 0 {
        if assetInfo.cacheStart >= 0, offset >= assetInfo.cacheStart,
           offset + length <= assetInfo.cacheStart + Int64(assetInfo.cache.count) {
          let start = Int(offset - assetInfo.cacheStart)
          let slice = assetInfo.cache.subdata(in: start..<start + Int(length))
          dataRequest.respond(with: slice)
          loadingRequest.finishLoading()
          O11A1Trace.mark(
            "loader",
            "cache hit range=bytes=\(offset)-\(offset + length - 1)")
          return true
        }
        if length <= windowSize {
          windowStart = offset
          var end = offset + max(length, windowSize) - 1
          if assetInfo.total > 0 {
            end = min(end, assetInfo.total - 1)
          }
          range = "bytes=\(windowStart)-\(end)"
        } else {
          windowStart = -1
          range = "bytes=\(offset)-\(offset + length - 1)"
        }
      } else {
        // AVFoundation often asks for "everything from 0". Feeding it the
        // 1MB window already cached by the content-information request lets
        // it parse the moov at once instead of streaming the whole file.
        if assetInfo.cacheStart >= 0, offset >= assetInfo.cacheStart,
           offset < assetInfo.cacheStart + Int64(assetInfo.cache.count) {
          let start = Int(offset - assetInfo.cacheStart)
          let slice = assetInfo.cache.subdata(in: start..<assetInfo.cache.count)
          dataRequest.respond(with: slice)
          loadingRequest.finishLoading()
          O11A1Trace.mark(
            "loader",
            "cache stream range=bytes=\(offset)-\(assetInfo.cacheStart + Int64(assetInfo.cache.count) - 1)")
          return true
        }
        // Serve open-ended reads as bounded 1MB windows too. The old code
        // streamed the whole file through one connection, which is what made
        // AVFoundation read 10-25MB before readyToPlay.
        windowStart = offset
        var end = offset + windowSize - 1
        if assetInfo.total > 0 {
          end = min(end, assetInfo.total - 1)
        }
        range = "bytes=\(windowStart)-\(end)"
      }
    } else {
      windowStart = 0
      var end = windowSize - 1
      if assetInfo.total > 0 {
        end = min(end, assetInfo.total - 1)
      }
      range = "bytes=0-\(end)"
    }
    request.setValue(range, forHTTPHeaderField: "Range")
    if windowStart >= 0, let bounds = fetchBounds(range) {
      let context = RequestContext(request: loadingRequest, asset: assetInfo)
      context.range = range
      context.windowStart = windowStart
      context.windowRequestedOffset = windowRequestedOffset
      context.windowRequestedLength = windowRequestedLength
      startParallelFetch(context, url: assetInfo.url, headers: assetInfo.headers,
                         start: bounds.0, end: bounds.1)
      return true
    }
    let task = session.dataTask(with: request)
    let context = RequestContext(request: loadingRequest, asset: assetInfo)
    context.task = task
    context.range = range
    context.windowStart = windowStart
    context.windowRequestedOffset = windowRequestedOffset
    context.windowRequestedLength = windowRequestedLength
    contexts[task.taskIdentifier] = context
    O11A1Trace.mark(
      "loader", "req host=\(assetInfo.url.host ?? "?") range=\(range)")
    task.resume()
    return true
  }

  private func fetchBounds(_ range: String) -> (Int64, Int64)? {
    guard range.hasPrefix("bytes=") else { return nil }
    let spec = range.dropFirst(6)
      .split(separator: "-", maxSplits: 1, omittingEmptySubsequences: false)
    guard spec.count == 2,
          let start = Int64(spec[0]),
          let end = Int64(spec[1]),
          end >= start else { return nil }
    return (start, end)
  }

  private func startParallelFetch(
    _ context: RequestContext, url: URL, headers: [String: String],
    start: Int64, end: Int64
  ) {
    let total = end - start + 1
    let parts = total > 1 ? 2 : 1
    let partSize = max(1, total / Int64(parts))
    context.partsExpected = parts
    context.partsDone = 0
    context.isParallel = true
    for index in 0..<parts {
      let partStart = start + Int64(index) * partSize
      let partEnd = index == parts - 1
        ? end : min(end, partStart + partSize - 1)
      var request = URLRequest(url: url)
      for (key, value) in headers {
        request.setValue(value, forHTTPHeaderField: key)
      }
      request.setValue("bytes=\(partStart)-\(partEnd)", forHTTPHeaderField: "Range")
      let task = parallelSession.dataTask(with: request) {
        [weak self] data, response, error in
        guard let self = self else { return }
        self.callbackQueue.async {
          self.handlePart(context, index: index, data: data,
                          response: response as? HTTPURLResponse, error: error)
        }
      }
      context.parts.append(task)
      context.partIDs.append(task.taskIdentifier)
      contexts[task.taskIdentifier] = context
      task.resume()
    }
    O11A1Trace.mark(
      "loader",
      "parallel req host=\(url.host ?? "?") range=\(context.range) parts=\(parts)")
  }

  private func handlePart(
    _ context: RequestContext, index: Int, data: Data?,
    response: HTTPURLResponse?, error: Error?
  ) {
    guard !context.finished else { return }
    if let error = error {
      finish(context, error: error)
      return
    }
    guard let http = response,
          http.statusCode == 206 ||
            (http.statusCode == 200 && context.windowStart == 0) else {
      finish(context, error: NSError(
        domain: "O11A1MediaLoader",
        code: response?.statusCode ?? 0,
        userInfo: [NSLocalizedDescriptionKey: "parallel range failed"]))
      return
    }
    if let data = data { context.partData[index] = data }
    context.partResponses[index] = http
    context.partsDone += 1
    if context.partsDone >= context.partsExpected {
      finishParallel(context)
    }
  }

  private func finishParallel(_ context: RequestContext) {
    var combined = Data()
    for index in 0..<context.partsExpected {
      guard let data = context.partData[index] else {
        finish(context, error: NSError(
          domain: "O11A1MediaLoader", code: -1,
          userInfo: [NSLocalizedDescriptionKey: "parallel part missing"]))
        return
      }
      combined.append(data)
    }
    context.buffer = combined
    if let info = context.request.contentInformationRequest,
       let http = context.partResponses[0] {
      info.contentType = context.asset.uti
      var total = http.expectedContentLength
      if let value = http.value(forHTTPHeaderField: "Content-Range")?
        .split(separator: "/").last, let parsed = Int64(value) {
        total = parsed
      }
      if total > 0 {
        info.contentLength = total
        context.asset.total = total
      }
      info.isByteRangeAccessSupported = true
    }
    if context.windowStart >= 0, !combined.isEmpty {
      context.asset.cacheStart = context.windowStart
      context.asset.cache = combined
    }
    if let dataRequest = context.request.dataRequest {
      let requestedStart = Int(max(0, context.windowRequestedOffset - context.windowStart))
      let start = min(max(0, requestedStart), combined.count)
      let end: Int
      if context.windowRequestedLength > 0 {
        end = min(combined.count, start + Int(context.windowRequestedLength))
      } else {
        // Open-ended request: answer with this bounded window. AVFoundation
        // issues the next window instead of the loader reading the file.
        end = combined.count
      }
      if end > start {
        dataRequest.respond(with: combined.subdata(in: start..<end))
      }
    }
    finish(context)
  }

  func resourceLoader(
    _ resourceLoader: AVAssetResourceLoader,
    didCancel loadingRequest: AVAssetResourceLoadingRequest
  ) {
    guard let entry = contexts.first(where: { $0.value.request === loadingRequest }) else { return }
    entry.value.task?.cancel()
    entry.value.parts.forEach { $0.cancel() }
    for id in entry.value.partIDs {
      contexts.removeValue(forKey: id)
    }
    contexts.removeValue(forKey: entry.key)
  }

  func urlSession(
    _ session: URLSession,
    dataTask: URLSessionDataTask,
    didReceive response: URLResponse,
    completionHandler: @escaping (URLSession.ResponseDisposition) -> Void
  ) {
    guard let context = contexts[dataTask.taskIdentifier] else {
      completionHandler(.cancel)
      return
    }
    let http = response as? HTTPURLResponse
    let status = http?.statusCode ?? 0
    let elapsed = Int((CACurrentMediaTime() - context.startedAt) * 1000)
    O11A1Trace.mark(
      "loader",
      "resp host=\(context.asset.url.host ?? "?") range=\(context.range ?? "-") " +
      "status=\(status) total=\(response.expectedContentLength) \(elapsed)ms")
    if !context.asset.loggedStatus {
      context.asset.loggedStatus = true
      NSLog("[O11A1] media %@ status=%d range=%@ total=%lld",
            context.asset.url.host ?? "?", status, context.range ?? "-",
            response.expectedContentLength)
    }
    if status >= 400 {
      completionHandler(.cancel)
      finish(context, error: NSError(
        domain: "O11A1MediaLoader",
        code: status,
        userInfo: [NSLocalizedDescriptionKey: "media HTTP \(status)"]
      ))
      return
    }
    if status == 200, let dataRequest = context.request.dataRequest,
       dataRequest.requestedOffset > 0, !dataRequest.requestsAllDataToEndOfResource {
      completionHandler(.cancel)
      finish(context, error: NSError(
        domain: "O11A1MediaLoader",
        code: 200,
        userInfo: [NSLocalizedDescriptionKey: "server ignored byte range"]
      ))
      return
    }
    if let info = context.request.contentInformationRequest {
      info.contentType = context.asset.uti
      var total = response.expectedContentLength
      if let http = http,
         let value = http.value(forHTTPHeaderField: "Content-Range")?
           .split(separator: "/").last,
         let parsed = Int64(value) {
        total = parsed
      }
      if total > 0 {
        context.asset.total = total
        info.contentLength = total
      }
      let acceptsRanges = (http?.value(forHTTPHeaderField: "Accept-Ranges")?
        .lowercased().contains("bytes") ?? false) || status == 206
      info.isByteRangeAccessSupported = acceptsRanges
    }
    completionHandler(.allow)
  }

  func urlSession(
    _ session: URLSession,
    dataTask: URLSessionDataTask,
    didReceive data: Data
  ) {
    guard let context = contexts[dataTask.taskIdentifier] else { return }
    context.asset.record(bytes: data.count)
    if !context.firstDataLogged {
      context.firstDataLogged = true
      O11A1Trace.mark(
        "loader",
        "first data range=\(context.range ?? "-") bytes=\(data.count) " +
        "\(Int((CACurrentMediaTime() - context.startedAt) * 1000))ms")
    }
    if context.windowStart >= 0 {
      context.buffer.append(data)
    } else if let dataRequest = context.request.dataRequest {
      dataRequest.respond(with: data)
    }
  }

  func urlSession(
    _ session: URLSession,
    task: URLSessionTask,
    didCompleteWithError error: Error?
  ) {
    guard let context = contexts[task.taskIdentifier] else { return }
    finish(context, error: error)
  }

  func urlSession(
    _ session: URLSession,
    task: URLSessionTask,
    willPerformHTTPRedirection response: HTTPURLResponse,
    newRequest request: URLRequest,
    completionHandler: @escaping (URLRequest?) -> Void
  ) {
    guard let context = contexts[task.taskIdentifier] else {
      completionHandler(request)
      return
    }
    var updated = request
    for (key, value) in context.asset.headers {
      updated.setValue(value, forHTTPHeaderField: key)
    }
    if let range = context.range {
      updated.setValue(range, forHTTPHeaderField: "Range")
    }
    completionHandler(updated)
  }

  private func finish(_ context: RequestContext, error: Error? = nil) {
    guard !context.finished else { return }
    context.finished = true
    if let task = context.task {
      contexts.removeValue(forKey: task.taskIdentifier)
    }
    for id in context.partIDs {
      contexts.removeValue(forKey: id)
    }
    context.parts.forEach { $0.cancel() }
    O11A1Trace.mark(
      "loader",
      "done range=\(context.range ?? "-") " +
      "\(Int((CACurrentMediaTime() - context.startedAt) * 1000))ms " +
      "err=\(error?.localizedDescription ?? "-")")
    if let error = error {
      NSLog("[O11A1] media failed %@ %@", context.asset.url.host ?? "?", error.localizedDescription)
      context.request.finishLoading(with: error)
    } else {
      context.request.finishLoading()
    }
  }
}
